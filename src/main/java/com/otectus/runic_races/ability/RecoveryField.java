package com.otectus.runic_races.ability;

import com.otectus.runic_races.diagnostics.RRMetrics;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Moss One Mycelial Respite recovery patch (RR-010).
 *
 * <p>No blocks or entities are created. The owner holds at most one field and three lifetime
 * recipient ledgers (owner reserved + up to two admitted guests). Guests consume a slot ONLY
 * when they actually receive positive healing or a poison cleanse. Healing and poison-cleanse
 * accounting remain independent so a healed ally poisoned later is still cleansed once.
 */
public final class RecoveryField {
    private static final class Recipient {
        float offered;
        float restored;
        boolean cleansed;
    }

    private final Vec3 center;
    private final ResourceKey<Level> dimension;
    private final AbilityTuning tuning;
    private final long expires;
    private long nextPulse;
    private final Map<UUID, Recipient> recipients = new LinkedHashMap<>();

    public RecoveryField(ServerPlayer owner, AbilityTuning tuning, long now) {
        this.center = owner.position();
        this.dimension = owner.level().dimension();
        this.tuning = tuning;
        this.expires = now + tuning.durationTicks();
        this.nextPulse = now + Math.max(1, tuning.ticks("interval"));
        // Owner slot is always reserved.
        this.recipients.put(owner.getUUID(), new Recipient());
    }

    public Vec3 center() { return center; }

    public int admittedCount() { return recipients.size(); }

    public boolean tick(ServerPlayer owner, long now, Map<UUID, Long> allowance) {
        if (now > expires
                || !owner.isAlive()
                || owner.level().dimension() != dimension
                || !RaceHelper.isRace(owner, "moss_one")
                || !owner.level().hasChunkAt(BlockPos.containing(center))) {
            return false;
        }
        if (now < nextPulse) return true;
        nextPulse += Math.max(1, tuning.ticks("interval"));

        double radius = tuning.number("radius");
        double radiusSq = radius * radius;
        Vec3 sightOrigin = center.add(0, 0.5, 0);

        List<LivingEntity> rawCandidates = owner.level().getEntitiesOfClass(
                LivingEntity.class,
                new AABB(center, center).inflate(radius),
                e -> e.isAlive() && !e.isSpectator()
                        && e.distanceToSqr(center) <= radiusSq
                        && TargetPolicy.support(owner, e)
        );
        RRMetrics.add(RRMetrics.Counter.CANDIDATES_SCANNED, rawCandidates.size());

        // Deterministic priority: health ratio ascending, distance ascending, UUID tie-breaker.
        rawCandidates.sort(Comparator.<LivingEntity>comparingDouble(e -> e.getHealth() / Math.max(1.0f, e.getMaxHealth()))
                .thenComparingDouble(e -> e.distanceToSqr(center))
                .thenComparing(LivingEntity::getUUID));

        int maxRecipients = tuning.ticks("targets");
        float budgetCap = tuning.amount("budget");
        float finalCap = tuning.amount("final_cap");
        float perPulseOffer = tuning.amount("healing");
        int interval = Math.max(40, tuning.ticks("interval"));

        for (LivingEntity e : rawCandidates) {
            UUID id = e.getUUID();
            Recipient existing = recipients.get(id);
            if (existing == null && recipients.size() >= maxRecipients) {
                continue;
            }
            if (allowance.getOrDefault(id, 0L) > now) {
                continue;
            }

            float prevOffered = existing == null ? 0.0f : existing.offered;
            float prevRestored = existing == null ? 0.0f : existing.restored;
            boolean prevCleansed = existing != null && existing.cleansed;

            boolean needsHeal = e.getHealth() < e.getMaxHealth()
                    && prevOffered < budgetCap
                    && prevRestored < finalCap;
            boolean needsCleanse = !prevCleansed && e.hasEffect(MobEffects.POISON);

            // Ineligible (healthy + unpoisoned, or exhausted budget) allies never consume a slot.
            if (!needsHeal && !needsCleanse) continue;

            // Cheap eligibility filters run before sight raycast and Forge event check.
            if (!TargetPolicy.visible(owner, sightOrigin, e.getBoundingBox().getCenter())) continue;
            if (!RacialTargetEvent.allowed(owner, e, RacialTargetEvent.Action.SUPPORT)) {
                RRMetrics.add(RRMetrics.Counter.CANCELLATIONS);
                continue;
            }

            float offer = 0.0f;
            float restored = 0.0f;
            if (needsHeal) {
                offer = Math.min(perPulseOffer, budgetCap - prevOffered);
                restored = HealingBudget.heal(e, offer, finalCap - prevRestored);
            }
            boolean removed = needsCleanse && e.removeEffect(MobEffects.POISON);

            if (restored <= 0.0f && !removed) continue;

            // Admit guest only after delivering actual healing or poison removal.
            Recipient r = existing != null ? existing : new Recipient();
            if (existing == null) {
                recipients.put(id, r);
            }
            if (restored > 0.0f) {
                r.offered += offer;
                r.restored += restored;
            }
            if (removed) {
                r.cleansed = true;
            }
            allowance.put(id, now + interval);
            AbilityFeedback.healing(owner, e, AbilityKind.MOSS_ONE);
        }
        return now < expires;
    }
}
