package com.otectus.runic_races.block;

import com.otectus.runic_races.ability.AbilityFeedback;
import com.otectus.runic_races.ability.AbilityService;
import com.otectus.runic_races.ability.RacialDamageSource;
import com.otectus.runic_races.ability.TargetPolicy;
import com.otectus.runic_races.config.RRServerConfig;
import com.otectus.runic_races.presentation.ParticleBudget;
import com.otectus.runic_races.registry.ModBlockEntities;
import com.otectus.runic_races.registry.ModParticles;
import com.otectus.runic_races.util.Hostility;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Low-profile trap marker block placed by Arachnid (web) or Sparkfinger (blast) (RR-008).
 *
 * <p>Validates absolute expiry, owner UUID, same-level presence, alive status, and matching race
 * at contact time. Invalid or expired traps disarm silently without dealing damage or debuffs.
 * Uses {@link RacialDamageSource} for both trap kinds and routes Slowness through
 * {@link AbilityService#control} (RR-021).
 */
public class TrapMarkerBlock extends BaseEntityBlock {

    private static final VoxelShape SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 1.0, 16.0);

    public TrapMarkerBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide) return;
        if (!(level instanceof ServerLevel server)) return;
        if (!(entity instanceof LivingEntity victim)) return;

        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof TrapMarkerBlockEntity trap)) return;
        if (trap.isTriggered()) return;

        // 1. Recheck absolute expiry at contact time (e.g. immediately after chunk reload).
        if (trap.getExpiresAt() <= 0 || server.getGameTime() >= trap.getExpiresAt()) {
            disarm(level, pos, trap);
            return;
        }

        // 2. Recheck owner UUID, same level, alive status, and matching race without scanning other dimensions.
        UUID ownerId = trap.getOwnerUuid();
        Entity ownerEntity = ownerId == null ? null : server.getEntity(ownerId);
        if (!(ownerEntity instanceof ServerPlayer ownerPlayer)
                || !ownerPlayer.isAlive()
                || ownerPlayer.level() != server) {
            disarm(level, pos, trap);
            return;
        }

        boolean isBlast = TrapMarkerBlockEntity.KIND_BLAST.equals(trap.getKind());
        String requiredRace = isBlast ? "sparkfinger" : "arachnid";
        if (!RaceHelper.isRace(ownerPlayer, requiredRace)) {
            disarm(level, pos, trap);
            return;
        }

        // 3. Reject self, spectators, creative players, protected allies, and PvP-prohibited players.
        if (victim == ownerPlayer || !victim.isAlive() || victim.isSpectator()) return;
        if (victim instanceof Player player && player.isCreative()) return;
        if (!TargetPolicy.aimed(ownerPlayer, victim)) return;

        if (isBlast) {
            // Blast trap is strictly hostile-only.
            if (!Hostility.isThreatTo(ownerPlayer, victim)) return;
        } else {
            // Web trap triggers on eligible threats or legal PvP opponents.
            boolean legalPvp = victim instanceof Player other
                    && ownerPlayer.server.isPvpAllowed()
                    && ownerPlayer.canHarmPlayer(other);
            if (!Hostility.isThreatTo(ownerPlayer, victim) && !legalPvp) return;
        }

        // 4. Latch and remove BEFORE applying damage so re-entry/recursion can never double-trigger.
        trap.markTriggered();
        level.removeBlock(pos, false);

        float damage = isBlast ? 6.0f : 4.0f;
        float before = victim.getHealth() + victim.getAbsorptionAmount();
        boolean hurt = victim.hurt(new RacialDamageSource(ownerPlayer, false), damage);
        float after = victim.getHealth() + victim.getAbsorptionAmount();
        boolean accepted = hurt && after < before;

        if (isBlast) {
            if (accepted) {
                victim.setSecondsOnFire(4);
                AbilityService.control(ownerPlayer, victim, MobEffects.MOVEMENT_SLOWDOWN, 80, 1, false);
            }
            server.playSound(null, pos, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 0.6f, 1.3f);
            server.playSound(null, pos, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.BLOCKS, 0.8f, 1.2f);
            double density = RRServerConfig.SIGNATURE_PARTICLE_DENSITY.get();
            int embers = ParticleBudget.scale(16, density, 1);
            int smoke = ParticleBudget.scale(10, density, 1);
            if (embers > 0) {
                server.sendParticles(ModParticles.EMBER_SCALE.get(),
                        victim.getX(), victim.getY() + 0.5, victim.getZ(), embers, 0.45, 0.35, 0.45, 0.06);
            }
            if (smoke > 0) {
                server.sendParticles(ParticleTypes.SMOKE,
                        victim.getX(), victim.getY() + 0.5, victim.getZ(), smoke, 0.35, 0.35, 0.35, 0.04);
            }
        } else {
            if (accepted) {
                AbilityService.control(ownerPlayer, victim, MobEffects.MOVEMENT_SLOWDOWN, 100, 2, false);
            }
            server.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 0.8f, 1.6f);
            server.playSound(null, pos, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 0.4f, 1.8f);
            AbilityFeedback.snare(ownerPlayer, victim);
        }
    }

    private static void disarm(Level level, BlockPos pos, TrapMarkerBlockEntity trap) {
        trap.markTriggered();
        level.removeBlock(pos, false);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TrapMarkerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, ModBlockEntities.TRAP_MARKER.get(),
                (lvl, pos, st, be) -> be.serverTick((ServerLevel) lvl, pos));
    }
}
