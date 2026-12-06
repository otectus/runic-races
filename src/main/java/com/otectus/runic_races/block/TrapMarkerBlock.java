package com.otectus.runic_races.block;

import com.otectus.runic_races.registry.ModBlockEntities;
import com.otectus.runic_races.util.Hostility;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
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
 * Low-profile "trap marker" block placed by the Arachnid's Web Snare. Has an
 * extremely thin collision / visual shape so it can be dropped onto any floor
 * without being obtrusive. When a non-owner {@link LivingEntity} steps on it,
 * the trap triggers: damage + slowness, sfx, particles, then self-destructs.
 *
 * Owner identity and expiry are tracked on the block entity (NBT-persisted
 * via {@link TrapMarkerBlockEntity}).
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
        // entityInside (the pressure-plate pattern) rather than stepOn: with an empty
        // collision shape this block is never an entity's supporting block, so stepOn
        // would never fire. The block removes itself on trigger, so no re-entry dedup
        // is needed.
        if (level.isClientSide) return;
        if (!(level instanceof ServerLevel server)) return;
        if (!(entity instanceof LivingEntity victim)) return;

        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof TrapMarkerBlockEntity trap)) return;

        UUID owner = trap.getOwnerUuid();
        if (owner != null && victim.getUUID().equals(owner)) return;
        if (victim instanceof Player player && player.isCreative()) return;

        // Same ally/PvP rules as every other offensive racial effect.
        Player ownerPlayer = owner == null ? null : level.getPlayerByUUID(owner);
        if (ownerPlayer != null && Hostility.isProtectedAlly(ownerPlayer, victim)) return;

        if (TrapMarkerBlockEntity.KIND_BLAST.equals(trap.getKind())) {
            boolean threat = ownerPlayer != null
                    ? Hostility.isThreatTo(ownerPlayer, victim)
                    : victim instanceof net.minecraft.world.entity.monster.Enemy;
            if (!threat) return;

            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 1));
            victim.setSecondsOnFire(4);
            victim.hurt(ownerPlayer != null
                    ? new com.otectus.runic_races.ability.RacialDamageSource(ownerPlayer, false)
                    : level.damageSources().generic(), 6.0f);

            server.playSound(null, pos, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 0.6f, 1.3f);
            server.playSound(null, pos, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.BLOCKS, 0.8f, 1.2f);
            double density = com.otectus.runic_races.config.RRServerConfig.SIGNATURE_PARTICLE_DENSITY.get();
            int embers = com.otectus.runic_races.presentation.ParticleBudget.scale(16, density, 1);
            int smoke = com.otectus.runic_races.presentation.ParticleBudget.scale(10, density, 1);
            if (embers > 0) {
                server.sendParticles(com.otectus.runic_races.registry.ModParticles.EMBER_SCALE.get(),
                        victim.getX(), victim.getY() + 0.5, victim.getZ(), embers, 0.45, 0.35, 0.45, 0.06);
            }
            if (smoke > 0) {
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                        victim.getX(), victim.getY() + 0.5, victim.getZ(), smoke, 0.35, 0.35, 0.35, 0.04);
            }
            level.removeBlock(pos, false);
            return;
        }

        // Trigger.
        victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 2));
        victim.hurt(ownerPlayer != null
                ? level.damageSources().playerAttack(ownerPlayer)
                : level.damageSources().generic(), 4.0f);

        server.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 0.8f, 1.6f);
        server.playSound(null, pos, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 0.4f, 1.8f);
        if (ownerPlayer instanceof net.minecraft.server.level.ServerPlayer caster) {
            com.otectus.runic_races.ability.AbilityFeedback.snare(caster, victim);
        } else {
            int count = com.otectus.runic_races.presentation.ParticleBudget.scale(24,
                    com.otectus.runic_races.config.RRServerConfig.SIGNATURE_PARTICLE_DENSITY.get(), 1);
            if (count > 0) server.sendParticles(com.otectus.runic_races.registry.ModParticles.WEB_STRAND.get(),
                    victim.getX(), victim.getY() + 0.5, victim.getZ(), count, 0.4, 0.4, 0.4, 0.02);
        }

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
