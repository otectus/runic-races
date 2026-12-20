package com.otectus.runic_races.ability;

import com.otectus.runic_races.diagnostics.RRMetrics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/** Full-body swept steps of at most 0.20 blocks. Geometry is checked before every movement (RR-006). */
public final class SafeMovement {
    public record Step(boolean stopped, LivingEntity contact) {}

    private SafeMovement() {}

    public static boolean safe(ServerPlayer p, Vec3 position, boolean support) {
        return safe(p, position, support, true);
    }

    private static boolean safe(ServerPlayer p, Vec3 position, boolean support, boolean entities) {
        AABB box = p.getBoundingBox().move(position.subtract(p.position())).deflate(0.001);
        if (box.minY < p.level().getMinBuildHeight() || box.maxY > p.level().getMaxBuildHeight()
                || !p.level().getWorldBorder().isWithinBounds(box)) {
            return false;
        }
        for (BlockPos pos : BlockPos.betweenClosed(
                BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (!p.level().hasChunkAt(pos)) return false;
            var block = p.level().getBlockState(pos);
            if (block.getFluidState().is(FluidTags.LAVA)
                    || block.is(Blocks.FIRE)
                    || block.is(Blocks.SOUL_FIRE)) {
                return false;
            }
        }
        if (entities ? !p.level().noCollision(p, box) : p.level().getBlockCollisions(p, box).iterator().hasNext()) {
            return false;
        }
        return !support || p.level().getBlockCollisions(p, box.move(0, -0.12, 0)).iterator().hasNext();
    }

    public static Step advance(ServerPlayer p, Vec3 displacement, boolean stopAtEntities) {
        return advance(p, displacement, stopAtEntities, false);
    }

    public static Step advance(ServerPlayer p, Vec3 displacement, boolean stopAtEntities, boolean support) {
        double length = displacement.length();
        // Match AbilityTuning.MAX_MOVE_SPEED_PER_TICK (0.75 blocks/tick) strictly.
        if (!Double.isFinite(length) || length > AbilityTuning.MAX_MOVE_SPEED_PER_TICK + 1.0e-6) {
            return new Step(true, null);
        }
        int steps = Math.max(1, (int) Math.ceil(length / 0.20));
        Vec3 delta = displacement.scale(1.0 / steps);
        Vec3 destination = p.position();
        for (int i = 0; i < steps; i++) {
            Vec3 next = destination.add(delta);
            if (!safe(p, next, support, !stopAtEntities)) {
                relocate(p, destination);
                return new Step(true, null);
            }
            if (stopAtEntities) {
                AABB currentBox = p.getBoundingBox().move(destination.subtract(p.position()));
                AABB sweep = currentBox.expandTowards(delta).inflate(0.03);
                List<LivingEntity> candidates = p.level().getEntitiesOfClass(
                        LivingEntity.class, sweep, e -> e != p && e.isAlive() && !e.isSpectator());
                RRMetrics.add(RRMetrics.Counter.CANDIDATES_SCANNED, candidates.size());
                LivingEntity contact = earliestSweptContact(currentBox, destination, delta, candidates);
                if (contact != null) {
                    relocate(p, destination);
                    return new Step(true, contact);
                }
            }
            destination = next;
        }
        relocate(p, destination);
        return new Step(false, null);
    }

    /**
     * Resolve earliest swept contact using ray/Minkowski intersection distance along {@code delta},
     * breaking exact ties by UUID for deterministic ordering (RR-006).
     */
    private static LivingEntity earliestSweptContact(AABB moverBox, Vec3 start, Vec3 delta, List<LivingEntity> candidates) {
        if (candidates.isEmpty()) return null;
        double halfW = (moverBox.maxX - moverBox.minX) * 0.5 + 0.03;
        double halfH = (moverBox.maxY - moverBox.minY) * 0.5 + 0.03;
        double halfD = (moverBox.maxZ - moverBox.minZ) * 0.5 + 0.03;
        Vec3 fromCenter = moverBox.getCenter();
        Vec3 toCenter = fromCenter.add(delta);

        LivingEntity best = null;
        double bestDistSq = Double.POSITIVE_INFINITY;
        for (LivingEntity candidate : candidates) {
            AABB expanded = candidate.getBoundingBox().inflate(halfW, halfH, halfD);
            double distSq;
            if (expanded.contains(fromCenter)) {
                distSq = 0.0;
            } else {
                Optional<Vec3> hit = expanded.clip(fromCenter, toCenter);
                distSq = hit.map(pt -> pt.distanceToSqr(fromCenter))
                        .orElseGet(() -> candidate.position().distanceToSqr(start));
            }
            if (best == null || distSq < bestDistSq - 1.0e-9
                    || (Math.abs(distSq - bestDistSq) <= 1.0e-9 && candidate.getUUID().compareTo(best.getUUID()) < 0)) {
                best = candidate;
                bestDistSq = distSq;
            }
        }
        return best;
    }

    private static void relocate(ServerPlayer p, Vec3 destination) {
        p.setDeltaMovement(Vec3.ZERO);
        if (destination.distanceToSqr(p.position()) > 1.0e-8) {
            p.connection.teleport(destination.x, destination.y, destination.z, p.getYRot(), p.getXRot());
        }
        p.hurtMarked = true;
    }
}
