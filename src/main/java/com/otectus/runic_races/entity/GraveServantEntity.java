package com.otectus.runic_races.entity;

import com.otectus.runic_races.action.SummonMinionAction;
import com.otectus.runic_races.registry.ModParticles;
import com.otectus.runic_races.util.Hostility;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.UUID;

/**
 * Short-lived Grave Servant minion summoned by Skeleton's Conscript the Dead (RR-008).
 *
 * <p>Checks expiry BEFORE running AI each tick, prevents targeting the owner, players, pets,
 * allied mobs, or other Grave Servants, and discards itself rather than leaving a persistent orphan.
 */
public class GraveServantEntity extends Zombie {

    public GraveServantEntity(EntityType<? extends Zombie> type, Level level) {
        super(type, level);
        setCanPickUpLoot(false);
        setPersistenceRequired();
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, false));
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 1.0));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0f));
        this.goalSelector.addGoal(6, new RandomLookAroundGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Monster.class, true,
                this::isValidServantTarget));
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Zombie.createAttributes()
                .add(Attributes.MAX_HEALTH, 30.0)
                .add(Attributes.ATTACK_DAMAGE, 6.0)
                .add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.ARMOR, 4.0);
    }

    @Override
    public boolean isSunBurnTick() {
        return false; // Grave servants do not burn in daylight.
    }

    @Override
    public boolean isPreventingPlayerRest(Player player) {
        return false;
    }

    private boolean isValidServantTarget(LivingEntity target) {
        if (target == null || !target.isAlive()) return false;
        if (isOwner(target) || target instanceof Player || target instanceof GraveServantEntity) return false;
        if (target instanceof OwnableEntity owned && owned.getOwnerUUID() != null) return false;
        if (target instanceof TamableAnimal pet && pet.isTame()) return false;
        if (target instanceof AbstractHorse horse && horse.isTamed()) return false;
        LivingEntity owner = resolveOwnerInLevel();
        if (owner != null && Hostility.isProtectedAlly(owner, target)) return false;
        return true;
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        if (!isValidServantTarget(target)) return false;
        return super.canAttack(target);
    }

    @Override
    public void setTarget(LivingEntity target) {
        if (target != null && !isValidServantTarget(target)) {
            super.setTarget(null);
            return;
        }
        super.setTarget(target);
    }

    @Override
    public void aiStep() {
        // Check expiry and ownership BEFORE AI executes so an expired servant never swings (RR-008).
        if (!level().isClientSide) {
            CompoundTag data = getPersistentData();
            if (!data.contains(SummonMinionAction.EXPIRY_TAG) || !data.hasUUID(SummonMinionAction.OWNER_UUID_TAG)) {
                discard();
                return;
            }
            long expiresAt = data.getLong(SummonMinionAction.EXPIRY_TAG);
            if (level().getGameTime() >= expiresAt) {
                if (level() instanceof ServerLevel server) {
                    server.sendParticles(ParticleTypes.SOUL,
                            getX(), getY() + 0.6, getZ(),
                            20, 0.4, 0.6, 0.4, 0.05);
                }
                discard();
                return;
            }
            // Clear target if it became invalid/allied.
            LivingEntity currentTarget = getTarget();
            if (currentTarget != null && !isValidServantTarget(currentTarget)) {
                super.setTarget(null);
            }
        }

        super.aiStep();

        if (!level().isClientSide && tickCount % 20 == 0 && level() instanceof ServerLevel server) {
            server.sendParticles(ModParticles.SOUL_WISP.get(),
                    getX(), getY() + 1.4, getZ(),
                    2, 0.25, 0.3, 0.25, 0.01);
        }
    }

    private LivingEntity resolveOwnerInLevel() {
        if (!(level() instanceof ServerLevel server)) return null;
        CompoundTag data = getPersistentData();
        if (!data.hasUUID(SummonMinionAction.OWNER_UUID_TAG)) return null;
        Entity e = server.getEntity(data.getUUID(SummonMinionAction.OWNER_UUID_TAG));
        return e instanceof LivingEntity living && living.isAlive() ? living : null;
    }

    private boolean isOwner(LivingEntity entity) {
        CompoundTag data = getPersistentData();
        if (!data.hasUUID(SummonMinionAction.OWNER_UUID_TAG)) return false;
        UUID ownerId = data.getUUID(SummonMinionAction.OWNER_UUID_TAG);
        return entity.getUUID().equals(ownerId);
    }
}
