package com.otectus.runic_races.ability;

import com.otectus.runic_races.config.RRServerConfig;
import com.otectus.runic_races.diagnostics.RRMetrics;
import com.otectus.runic_races.race.RaceRegistry;
import com.otectus.runic_races.util.Hostility;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.function.Predicate;

public final class TargetPolicy {
    private TargetPolicy() {}

    public static boolean aimed(ServerPlayer caster, LivingEntity target) {
        return target.isAlive() && permitted(caster, target);
    }

    /** Permission checks remain meaningful after an accepted lethal health write. */
    public static boolean permitted(ServerPlayer caster, LivingEntity target) {
        if (caster == target || target.isInvulnerable() || target.isSpectator()
                || target instanceof ArmorStand || Hostility.isProtectedAlly(caster, target)) return false;
        if (target instanceof Player other && (!caster.server.isPvpAllowed() || !caster.canHarmPlayer(other))) return false;
        return target.level() == caster.level();
    }

    public static boolean threat(ServerPlayer caster, LivingEntity target) {
        return aimed(caster, target) && (Hostility.isThreatTo(caster, target)
                || target instanceof Player && RRServerConfig.RACIAL_PVP_CONTROL.get());
    }

    public static boolean support(ServerPlayer caster, LivingEntity target) {
        if (!target.isAlive() || target.isSpectator() || target.level() != caster.level()) return false;
        if (target == caster || target.isAlliedTo(caster)) return true;
        if (target instanceof OwnableEntity owned && owned.getOwnerUUID() != null) {
            if (owned.getOwnerUUID().equals(caster.getUUID())) return true;
            var owner = caster.server.getPlayerList().getPlayer(owned.getOwnerUUID());
            return owner != null && owner.isAlliedTo(caster);
        }
        return false;
    }

    public static boolean canBleed(ServerPlayer caster, LivingEntity target) {
        return permitted(caster, target) && !(target instanceof AbstractVillager)
                && !(target instanceof OwnableEntity) && !target.getType().is(RacialTags.CANNOT_BLEED)
                && target.getMobType() != MobType.UNDEAD
                && !(target instanceof Player p && RaceHelper.getRaceName(p)
                .map(r -> "undead".equals(RaceRegistry.getFamily(r))).orElse(false));
    }

    public static boolean control(ServerPlayer caster, LivingEntity target) {
        return aimed(caster, target) && !target.getType().is(RacialTags.CONTROL_RESISTANT)
                && (!(target instanceof Player) || RRServerConfig.RACIAL_PVP_CONTROL.get());
    }

    public static boolean visible(LivingEntity viewer, LivingEntity target) {
        return visible(viewer, viewer.getEyePosition(), target.getBoundingBox().getCenter());
    }

    public static boolean visible(LivingEntity viewer, Vec3 from, Vec3 to) {
        RRMetrics.add(RRMetrics.Counter.LOS_RAYCASTS);
        return viewer.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer))
                .getType() == HitResult.Type.MISS;
    }

    /**
     * Bounded nearest selection with deterministic (distanceToSqr, UUID) ordering (RR-026).
     * Cheap distance/entity checks run before sorting, and the caller's predicate (including any
     * line-of-sight test) is evaluated in nearest-first order stopping as soon as {@code limit}
     * matches are collected — matching a full-sort oracle while avoiding unnecessary raycasts.
     */
    public static List<LivingEntity> nearby(ServerPlayer caster, Vec3 center, double radius,
                                            Predicate<LivingEntity> predicate, int limit) {
        int cap = Math.min(6, Math.max(0, limit));
        if (cap == 0 || radius <= 0) return List.of();
        double radiusSq = radius * radius;
        List<LivingEntity> candidates = caster.level().getEntitiesOfClass(
                LivingEntity.class,
                new AABB(center, center).inflate(radius),
                e -> e != caster && e.isAlive() && !e.isSpectator() && e.distanceToSqr(center) <= radiusSq);
        RRMetrics.add(RRMetrics.Counter.CANDIDATES_SCANNED, candidates.size());
        if (candidates.isEmpty()) return List.of();

        candidates.sort(Comparator.<LivingEntity>comparingDouble(e -> e.distanceToSqr(center))
                .thenComparing(Entity::getUUID));

        List<LivingEntity> result = new ArrayList<>(cap);
        for (LivingEntity candidate : candidates) {
            if (predicate.test(candidate)) {
                result.add(candidate);
                if (result.size() >= cap) break;
            }
        }
        return result;
    }
}
