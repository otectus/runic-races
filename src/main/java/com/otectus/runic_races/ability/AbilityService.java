package com.otectus.runic_races.ability;

import com.otectus.runic_races.common.state.RaceStateTracker;
import com.otectus.runic_races.diagnostics.RRMetrics;
import com.otectus.runic_races.event.RacialEventHandler;
import com.otectus.runic_races.integration.IntegrationManager;
import com.otectus.runic_races.network.AbilitySnapshot;
import com.otectus.runic_races.network.NetworkHandler;
import com.otectus.runic_races.presentation.PresentationScheduler;
import com.otectus.runic_races.presentation.RunicPresentation;
import com.otectus.runic_races.presentation.SignatureKey;
import com.otectus.runic_races.util.OriginsPowerHelper;
import com.otectus.runic_races.util.RaceHelper;
import io.github.edwinmindcraft.apoli.api.component.IPowerContainer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityTeleportEvent;

import java.util.*;

/**
 * One bounded session per participating online player. Durable cooldowns are separate from casts.
 * Identity transitions are atomic via {@link #reconcileIdentity(ServerPlayer)} (RR-005).
 */
public final class AbilityService {
    public static final String SAVE_KEY = "runic_races:expansion_cooldowns";
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    /** Connection-scoped input latches kept separate from sessions so idle session pruning never resets sequence protection (RR-026). */
    private static final Map<UUID, InputLatch> INPUT_LATCHES = new HashMap<>();
    /** Tracks last observed race for all online players, including non-service races without a Session (RR-005). */
    private static final Map<UUID, String> LAST_KNOWN_RACE = new HashMap<>();
    private static final Map<UUID, WardLedger> WARDS = new HashMap<>();
    private static final Map<UUID, Long> RECOVERY_ALLOWANCE = new HashMap<>();
    private static final Map<UUID, Long> CONTROL_ALLOWANCE = new HashMap<>();
    private static final UUID SPEED = UUID.fromString("77170000-4e15-4000-a000-000000000001");
    private static final UUID ATTACK = UUID.fromString("77170000-4e15-4000-a000-000000000002");
    private static final UUID FOOTING = UUID.fromString("77170000-4e15-4000-a000-000000000003");
    private static final UUID SWIM = UUID.fromString("77170000-4e15-4000-a000-000000000004");

    public static final class Session {
        public UUID generation = UUID.randomUUID();
        public final CooldownLedger cooldowns = new CooldownLedger();
        public AbilityTuning tuning;
        /** Null until first identity attach so initial login preserves loaded Tide Elf dryTicks. */
        public String race;
        public long until, lastFeed = -1000, lastDeny = -1000, aggressorAt;
        public boolean prepared, cold, dry, inSun, groundedMovement, waterMovement;
        public int charges, stationary, dryTicks, wetTicks, moveTicks, windup;
        public float restored, offered;
        public UUID target, aggressor;
        public Vec3 anchor, direction, previous;
        public RecoveryField field;
        public Map<String, Double> traits = Map.of();
        public AbilitySnapshot lastSnapshot;
        public long lastSnapshotTick = -100;
        public boolean dirtySave;
        // Cached last-written situational modifier values to avoid redundant attribute lookups/writes.
        double cachedSpeed, cachedAttack, cachedFooting, cachedSwim;
        boolean modifiersSynced;

        public boolean live(long now) { return tuning != null && until > now; }
        public double trait(String name) { return traits.getOrDefault(name, 0.0); }
    }

    private AbilityService() {}

    public static long now(ServerPlayer p) { return Integer.toUnsignedLong(p.server.getTickCount()); }
    public static Session session(ServerPlayer p) { return SESSIONS.get(p.getUUID()); }
    public static WardLedger wards(LivingEntity e) { return WARDS.computeIfAbsent(e.getUUID(), k -> new WardLedger()); }
    public static WardLedger existingWards(LivingEntity e) { return WARDS.get(e.getUUID()); }
    public static int sessionCount() { return SESSIONS.size(); }
    public static int wardCount() { return WARDS.size(); }

    public static boolean withdrawn(ServerPlayer p) {
        Session s = session(p);
        return s != null && s.tuning != null && s.tuning.kind() == AbilityKind.CHELON && s.live(now(p))
                && RaceHelper.isRace(p, "chelon") && hasAbility(p, AbilityKind.CHELON);
    }

    public static boolean hasAbility(ServerPlayer p, AbilityKind kind) { return resolve(p, kind) != null; }

    public static AbilityTuning resolve(net.minecraft.world.entity.player.Player p, AbilityKind kind) {
        var container = IPowerContainer.get(p).orElse(null);
        if (container == null) return null;
        var holder = container.getPower(new ResourceLocation("runic_races", kind.path() + "_active_ability"));
        if (holder == null || !holder.isBound() || !holder.value().isActive(p)) return null;
        return holder.value().getConfiguration() instanceof AbilityTuning tuning && tuning.kind() == kind ? tuning : null;
    }

    private static Map<String, Double> traits(ServerPlayer p) {
        Map<String, Double> out = new HashMap<>();
        for (var holder : IPowerContainer.getPowers(p, com.otectus.runic_races.registry.ModPowerFactories.RACIAL_TRAITS.get()))
            if (holder.isBound() && holder.value().isActive(p))
                holder.value().getConfiguration().values().forEach((k, v) -> out.merge(k, v, Math::max));
        return out.isEmpty() ? Map.of() : Map.copyOf(out);
    }

    private static Session create(ServerPlayer p) {
        Session s = new Session();
        CompoundTag saved = p.getPersistentData().getCompound(SAVE_KEY);
        if (!saved.isEmpty()) {
            Map<String, Integer> cooldowns = new HashMap<>();
            for (AbilityKind kind : AbilityKind.values()) cooldowns.put(kind.cooldownId(), saved.getInt(kind.cooldownId()));
            s.cooldowns.restore(cooldowns);
            s.dryTicks = Math.min(1200, Math.max(0, saved.getInt("tide_dry_ticks")));
        }
        return s;
    }

    public static void save(ServerPlayer p) {
        Session s = session(p);
        if (s == null) return;
        CompoundTag tag = new CompoundTag();
        s.cooldowns.forEach((kind, remaining) -> {
            if (remaining > 0) tag.putInt(kind.cooldownId(), remaining);
        });
        if (s.dryTicks > 0) {
            tag.putInt("tide_dry_ticks", s.dryTicks);
        }
        if (tag.isEmpty()) {
            p.getPersistentData().remove(SAVE_KEY);
        } else {
            p.getPersistentData().put(SAVE_KEY, tag);
        }
        s.dirtySave = false;
    }

    /**
     * Single authoritative server-thread identity transition handler (RR-005).
     *
     * <p>Reads the selected race fresh (never falling back while the race layer is explicitly empty),
     * atomically cancels casts, queued beats, reveals, arrows, owned wards, situational modifiers,
     * environmental samples, stationary credit, and stale state flags when identity changes, rotates
     * generation once, preserves durable cooldown debt (and Tide Elf dryness across legitimate relogs),
     * reconciles integrations immediately, and sends a fresh snapshot (or explicit empty snapshot).
     */
    public static Session reconcileIdentity(ServerPlayer p) {
        String race = RaceHelper.getRaceNameFresh(p).orElse("");
        AbilityKind kind = AbilityKind.forRace(race).orElse(null);
        boolean hasTraits = IPowerContainer.hasPower(p, com.otectus.runic_races.registry.ModPowerFactories.RACIAL_TRAITS.get());
        Session s = SESSIONS.get(p.getUUID());

        if (s == null) {
            boolean hasSaved = p.getPersistentData().contains(SAVE_KEY);
            if (kind == null && !hasTraits && !hasSaved) {
                // Non-service race with no session; still detect transitions and run full cleanup + reconciliation.
                String prev = LAST_KNOWN_RACE.put(p.getUUID(), race);
                if (prev != null && !prev.equals(race)) {
                    PresentationScheduler.cancel(p.getUUID());
                    AbilityEvents.clearTransient(p.getUUID());
                    if ("reaper".equals(prev)) RacialEventHandler.clearReaperDeathRecord(p);
                    if ("valen".equals(prev)) RacialEventHandler.clearValenState(p);
                    RaceStateTracker.clear(p);
                    LegacyCooldownLedger.reconcileOnTransition(p);
                    IntegrationManager.onIdentityTransition(p);
                    syncRecipientWard(p);
                } else {
                    LegacyCooldownLedger.reconcileOnTransition(p);
                }
                return null;
            }
            s = create(p);
            SESSIONS.put(p.getUUID(), s);
        }

        if (s.race == null) {
            String prev = LAST_KNOWN_RACE.put(p.getUUID(), race);
            if (prev != null && !prev.equals(race)) {
                PresentationScheduler.cancel(p.getUUID());
                AbilityEvents.clearTransient(p.getUUID());
                if ("reaper".equals(prev)) RacialEventHandler.clearReaperDeathRecord(p);
                if ("valen".equals(prev)) RacialEventHandler.clearValenState(p);
                RaceStateTracker.clear(p);
                IntegrationManager.onIdentityTransition(p);
            }
            // Initial session attach (login/respawn): keep loaded Tide Elf dryTicks if still tide_elf.
            s.race = race;
            if (!"tide_elf".equals(race)) {
                s.dryTicks = 0;
                s.dry = false;
            }
            s.tuning = kind == null ? null : resolve(p, kind);
            s.traits = traits(p);
            LegacyCooldownLedger.reconcileOnTransition(p);
            sync(p, s, true);
            return s;
        }

        if (!race.equals(s.race)) {
            String previousRace = s.race;
            LAST_KNOWN_RACE.put(p.getUUID(), race);
            // Cancel all transient casts, owned wards, queued beats, reveals, trails, pending breaks, and modifiers.
            clearCastInternal(p, s, true);
            PresentationScheduler.cancel(p.getUUID());
            AbilityEvents.clearTransient(p.getUUID());
            if ("reaper".equals(previousRace)) {
                RacialEventHandler.clearReaperDeathRecord(p);
            }
            if ("valen".equals(previousRace)) {
                RacialEventHandler.clearValenState(p);
            }

            // Reset environmental samples, stationary count, prior position, and snapshot baseline.
            s.cold = false;
            s.dry = false;
            s.inSun = false;
            s.wetTicks = 0;
            if (!"tide_elf".equals(race)) {
                s.dryTicks = 0;
            }
            s.stationary = 0;
            s.previous = null;
            s.lastSnapshot = null;
            s.modifiersSynced = false;
            s.generation = UUID.randomUUID();

            // Clear prior flags without firing stop banners for the new race.
            RaceStateTracker.clear(p);

            s.race = race;
            s.tuning = kind == null ? null : resolve(p, kind);
            s.traits = traits(p);
            s.dirtySave = true;

            LegacyCooldownLedger.reconcileOnTransition(p);
            IntegrationManager.onIdentityTransition(p);
            save(p);
            sync(p, s, true);
        }
        return s;
    }

    public static void input(ServerPlayer p, long sequence, boolean down) {
        InputLatch latch = INPUT_LATCHES.computeIfAbsent(p.getUUID(), k -> new InputLatch());
        if (!latch.accept(sequence, down, now(p))) return;

        Session s = reconcileIdentity(p);
        String race = RaceHelper.getRaceName(p).orElse("");
        AbilityKind kind = AbilityKind.forRace(race).orElse(null);
        AbilityTuning tuning = kind == null ? null : resolve(p, kind);
        if (s == null || tuning == null || !p.isAlive() || p.isSpectator() || p.isSleeping()) return;
        if (!Objects.equals(tuning, s.tuning)) {
            clearCast(p, s);
            s.tuning = tuning;
            s.traits = traits(p);
        }

        long now = now(p);
        if (kind == AbilityKind.ASTRAL_ELF && s.anchor != null && s.live(now)) {
            recall(p, s);
            sync(p, s, true);
            return;
        }
        if (kind == AbilityKind.CHELON && s.live(now)) {
            AbilityFeedback.wardEnd(p, p, WardLedger.Kind.SHELL);
            clearCast(p, s);
            sync(p, s, true);
            return;
        }
        if (s.cooldowns.getOrDefault(kind, 0) > 0) { deny(p, s, "cooldown"); return; }
        if (p.isPassenger() || p.isUsingItem() || s.moveTicks > 0 || s.windup > 0) { deny(p, s, "busy"); return; }
        if ((kind == AbilityKind.BOVINE || kind == AbilityKind.MOSS_ONE || kind == AbilityKind.ASTRAL_ELF)
                && (!p.onGround() || RacialEnvironment.water(p))) { deny(p, s, "grounded"); return; }
        if (kind == AbilityKind.SAURIAN && s.stationary < tuning.ticks("stationary_ticks")) { deny(p, s, "stationary"); return; }
        if (kind == AbilityKind.WYVERNKIN && (RacialEnvironment.water(p) || !(p.onGround() || p.isFallFlying()))) { deny(p, s, "glide_or_ground"); return; }
        if (kind == AbilityKind.TIDE_ELF && !RacialEnvironment.water(p) && !p.onGround()) { deny(p, s, "water_or_ground"); return; }
        if (kind == AbilityKind.ASTRAL_ELF && !SafeMovement.safe(p, p.position(), true)) { deny(p, s, "unsafe_anchor"); return; }
        if (kind == AbilityKind.MOSS_ONE && !SafeMovement.safe(p, p.position(), true)) { deny(p, s, "grounded"); return; }

        // Pre-commit compatibility and support-event checks (RR-004, RR-011) so vetoed casts never charge cooldown.
        if (kind == AbilityKind.CHELON) {
            if (!ShellCasting.canEnforceAllPresentProviders()) { deny(p, s, "shell_compat"); return; }
            if (!RacialTargetEvent.allowed(p, p, RacialTargetEvent.Action.SUPPORT)) {
                RRMetrics.add(RRMetrics.Counter.CANCELLATIONS);
                deny(p, s, "vetoed");
                return;
            }
        }
        if (kind == AbilityKind.CRYSTAL_ONE && !RacialTargetEvent.allowed(p, p, RacialTargetEvent.Action.SUPPORT)) {
            RRMetrics.add(RRMetrics.Counter.CANCELLATIONS);
            deny(p, s, "vetoed");
            return;
        }
        List<LivingEntity> dawnRecipients = null;
        if (kind == AbilityKind.AURORAN) {
            dawnRecipients = collectDawnRecipients(p, tuning);
            if (dawnRecipients.isEmpty()) {
                deny(p, s, "vetoed");
                return;
            }
        }

        LivingEntity aggressor = null;
        if (kind == AbilityKind.RETURNED) {
            aggressor = entity(p, s.aggressor);
            if (aggressor == null || now - s.aggressorAt > tuning.ticks("recency_ticks")
                    || !TargetPolicy.aimed(p, aggressor) || p.distanceToSqr(aggressor) > Math.pow(tuning.number("range"), 2)
                    || !TargetPolicy.visible(p, aggressor)) {
                deny(p, s, "aggressor");
                return;
            }
        }

        // Commit activation
        s.prepared = false;
        s.charges = tuning.ticks("charges");
        s.restored = 0;
        s.offered = 0;
        s.lastFeed = now - 1200;
        s.cooldowns.put(kind, tuning.cooldownTicks());
        s.dirtySave = true;

        // Movement & windup spells are driven by explicit step/windup counters (RR-006)
        // with an independent safety ceiling one tick past the maximum possible work.
        if (kind == AbilityKind.TIDE_ELF || kind == AbilityKind.BOVINE
                || kind == AbilityKind.ZEPHYR || kind == AbilityKind.WYVERNKIN) {
            int wind = tuning.ticks("windup");
            int moves = Math.max(1, tuning.ticks("move_ticks"));
            s.windup = wind;
            s.moveTicks = moves;
            s.until = now + wind + moves + 2;
        } else if (kind == AbilityKind.WAILER) {
            int wind = Math.max(1, tuning.ticks("windup"));
            s.windup = wind;
            s.until = now + wind + 2;
        } else {
            s.until = now + tuning.durationTicks();
        }

        switch (kind) {
            case COLOSSAN, GROVE_ELF, SAURIAN -> s.prepared = true;
            case RETURNED -> { s.prepared = true; s.target = aggressor.getUUID(); }
            case AURORAN -> {
                for (LivingEntity recipient : dawnRecipients) {
                    grant(p, recipient, WardLedger.Kind.DAWN, tuning, now, true);
                }
            }
            case CRYSTAL_ONE -> grant(p, p, WardLedger.Kind.PRISM, tuning, now, true);
            case CHELON -> {
                p.stopUsingItem();
                p.setSprinting(false);
                ShellCasting.interrupt(p);
                grant(p, p, WardLedger.Kind.SHELL, tuning, now, true);
            }
            case SCALEHEIR -> {
                grant(p, p, WardLedger.Kind.DOMINION, tuning, now, false);
                for (LivingEntity e : TargetPolicy.nearby(p, p.position(), tuning.number("range"),
                        e -> TargetPolicy.threat(p, e) && TargetPolicy.visible(p, e), tuning.ticks("targets"))) {
                    control(p, e, MobEffects.WEAKNESS, tuning.ticks("effect_ticks"), 0, false);
                }
            }
            case ASTRAL_ELF -> s.anchor = p.position();
            case MOUNTAIN_ONE, NIGHTBORN -> { }
            case MOSS_ONE -> s.field = new RecoveryField(p, tuning, now);
            case WAILER -> { /* windup already set */ }
            case TIDE_ELF, BOVINE, ZEPHYR, WYVERNKIN -> {
                boolean water = kind == AbilityKind.TIDE_ELF && RacialEnvironment.water(p);
                boolean airborne = kind == AbilityKind.WYVERNKIN && p.isFallFlying();
                s.waterMovement = water;
                s.groundedMovement = kind == AbilityKind.BOVINE
                        || (kind == AbilityKind.TIDE_ELF && !water)
                        || (kind == AbilityKind.WYVERNKIN && !airborne);
                Vec3 look = p.getLookAngle();
                if (!water) {
                    look = new Vec3(look.x, airborne ? Math.min(0, Math.max(-0.25, look.y)) : 0, look.z);
                }
                if (look.lengthSqr() < 0.01) {
                    look = new Vec3(-Math.sin(Math.toRadians(p.getYRot())), 0, Math.cos(Math.toRadians(p.getYRot())));
                }
                double range = ((kind == AbilityKind.TIDE_ELF && !water) || (kind == AbilityKind.WYVERNKIN && !airborne))
                        ? tuning.number("land_range") : tuning.number("range");
                s.direction = look.normalize().scale(Math.min(AbilityTuning.MAX_MOVE_SPEED_PER_TICK, range / s.moveTicks));
            }
        }
        RunicPresentation.fire(p, SignatureKey.valueOf(kind.name() + "_ACTIVE"));
        save(p);
        sync(p, s, true);
    }

    private static List<LivingEntity> collectDawnRecipients(ServerPlayer p, AbilityTuning tuning) {
        List<LivingEntity> recipients = new ArrayList<>();
        if (RacialTargetEvent.allowed(p, p, RacialTargetEvent.Action.SUPPORT)) {
            recipients.add(p);
        } else {
            RRMetrics.add(RRMetrics.Counter.CANCELLATIONS);
        }
        int guestLimit = Math.max(0, tuning.ticks("targets") - 1);
        if (guestLimit > 0) {
            double range = tuning.number("range");
            double rangeSq = range * range;
            List<LivingEntity> candidates = p.level().getEntitiesOfClass(
                    LivingEntity.class,
                    p.getBoundingBox().inflate(range),
                    e -> e != p && e.isAlive() && !e.isSpectator()
                            && e.distanceToSqr(p) <= rangeSq
                            && TargetPolicy.support(p, e));
            RRMetrics.add(RRMetrics.Counter.CANDIDATES_SCANNED, candidates.size());
            candidates.sort(Comparator.<LivingEntity>comparingDouble(e -> e.getHealth() / Math.max(1.0f, e.getMaxHealth()))
                    .thenComparingDouble(p::distanceToSqr)
                    .thenComparing(LivingEntity::getUUID));
            int added = 0;
            for (LivingEntity e : candidates) {
                if (added >= guestLimit) break;
                if (!TargetPolicy.visible(p, e)) continue;
                if (!RacialTargetEvent.allowed(p, e, RacialTargetEvent.Action.SUPPORT)) {
                    RRMetrics.add(RRMetrics.Counter.CANCELLATIONS);
                    continue;
                }
                recipients.add(e);
                added++;
            }
        }
        return recipients;
    }

    private static boolean grant(ServerPlayer owner, LivingEntity recipient, WardLedger.Kind kind,
                                 AbilityTuning tuning, long now, boolean alreadyPermitted) {
        if (!alreadyPermitted && !RacialTargetEvent.allowed(owner, recipient, RacialTargetEvent.Action.SUPPORT)) {
            RRMetrics.add(RRMetrics.Counter.CANCELLATIONS);
            return false;
        }
        WardLedger ledger = wards(recipient);
        long expiresAt = now + tuning.durationTicks();
        float amount = tuning.amount("budget");
        WardLedger.OfferResult outcome = ledger.offer(
                new WardLedger.Ward(kind, owner.getUUID(), expiresAt, amount, tuning.amount("prevent_fraction")),
                now);
        // Only announce and emit feedback when the ward was actually accepted or replaced (RR-011).
        if (outcome == WardLedger.OfferResult.IGNORED) {
            return false;
        }
        AbilityFeedback.ward(owner, recipient, kind);
        if (recipient instanceof ServerPlayer ally && ally != owner) {
            int durationSec = Math.max(1, (tuning.durationTicks() + 19) / 20);
            String formattedHp = amount == Math.rint(amount)
                    ? String.valueOf((int) amount)
                    : String.format(Locale.ROOT, "%.1f", amount);
            ally.displayClientMessage(
                    Component.translatable("message.runic_races.ward_received", formattedHp, durationSec), true);
            syncRecipientWard(ally);
        }
        return true;
    }

    /** Push updated snapshot to any online player (including non-service races) whose ward changed or expired. */
    public static void syncRecipientWard(ServerPlayer player) {
        Session s = session(player);
        if (s != null) {
            sync(player, s, true);
        } else {
            AbilitySnapshot snap = AbilitySnapshot.of(player, null);
            sendSnapshot(player, snap);
        }
    }

    private static void recall(ServerPlayer p, Session s) {
        Vec3 anchor = s.anchor;
        if (p.isPassenger() || p.isSleeping() || anchor.distanceToSqr(p.position()) > Math.pow(s.tuning.number("range"), 2)
                || !SafeMovement.safe(p, anchor, true)
                || !TargetPolicy.visible(p, p.getEyePosition(), anchor.add(0, p.getEyeHeight(), 0))) {
            deny(p, s, "blocked_recall");
            return;
        }
        var teleport = new EntityTeleportEvent.EnderEntity(p, anchor.x, anchor.y, anchor.z);
        if (MinecraftForge.EVENT_BUS.post(teleport)) { deny(p, s, "blocked_recall"); return; }
        if (teleport.getTargetX() != anchor.x || teleport.getTargetY() != anchor.y || teleport.getTargetZ() != anchor.z) {
            deny(p, s, "blocked_recall"); return;
        }
        Vec3 departure = p.position();
        p.connection.teleport(anchor.x, anchor.y, anchor.z, p.getYRot(), p.getXRot());
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        AbilityFeedback.recall(p, departure, anchor);
        s.anchor = null;
        s.until = 0;
    }

    public static void tick(ServerPlayer p) {
        Session s = reconcileIdentity(p);
        if (s == null) return;

        boolean hadCooldowns = !s.cooldowns.isEmpty();
        s.cooldowns.tick();
        if (hadCooldowns) s.dirtySave = true;

        AbilityKind kind = AbilityKind.forRace(s.race).orElse(null);
        boolean hasTraits = IPowerContainer.hasPower(p, com.otectus.runic_races.registry.ModPowerFactories.RACIAL_TRAITS.get());
        if (p.tickCount % 10 == 0 || (kind != null && s.tuning == null) || (hasTraits && s.traits.isEmpty())) {
            AbilityTuning current = kind == null ? null : resolve(p, kind);
            if (!Objects.equals(current, s.tuning)) clearCast(p, s);
            s.tuning = current;
            s.traits = traits(p);
        }

        if (!p.isAlive()) {
            clearCast(p, s);
            if (s.dirtySave) save(p);
            return;
        }

        long now = now(p);
        if (s.previous != null && p.position().distanceToSqr(s.previous) < 0.0001 && !p.isPassenger()
                && !p.isSprinting() && !p.horizontalCollision && p.getDeltaMovement().horizontalDistanceSqr() < 0.0001) {
            s.stationary = Math.min(100, s.stationary + 1);
        } else {
            s.stationary = 0;
        }

        Vec3 movement = s.previous == null ? Vec3.ZERO : p.position().subtract(s.previous);
        if (kind == AbilityKind.CHELON && s.live(now) && movement.horizontalDistance() > .043) {
            if (movement.lengthSqr() > 64) clearCast(p, s);
            else {
                double ratio = .043 / movement.horizontalDistance();
                Vec3 limited = new Vec3(s.previous.x + movement.x * ratio, p.getY(), s.previous.z + movement.z * ratio);
                if (SafeMovement.safe(p, limited, false))
                    p.connection.teleport(limited.x, limited.y, limited.z, p.getYRot(), p.getXRot());
                movement = p.position().subtract(s.previous);
            }
        }
        s.previous = p.position();

        boolean wasActive = s.until > 0;
        if (s.until > 0 && !s.live(now) && s.field == null) clearCast(p, s);
        if (s.live(now) && (p.isPassenger() || p.isSleeping())) clearCast(p, s);

        if (s.live(now)) {
            if (s.target != null && (entity(p, s.target) == null || !TargetPolicy.aimed(p, entity(p, s.target)))) {
                s.target = null;
                s.prepared = false;
                s.until = 0;
            }
            if (s.windup > 0) {
                s.windup--;
                if (s.windup == 0 && kind == AbilityKind.WAILER) {
                    cry(p, s);
                    s.until = 0;
                }
            } else if (s.moveTicks > 0 && s.direction != null) {
                boolean attack = kind == AbilityKind.BOVINE || kind == AbilityKind.WYVERNKIN;
                Vec3 departure = p.position();
                SafeMovement.Step step = (s.waterMovement && !RacialEnvironment.water(p))
                        ? new SafeMovement.Step(true, null)
                        : SafeMovement.advance(p, s.direction, attack, s.groundedMovement);
                if (p.tickCount % 2 == 0) AbilityFeedback.movement(p, departure, p.position(), kind);
                s.moveTicks--;
                if (step.contact() != null && TargetPolicy.aimed(p, step.contact())) {
                    LivingEntity hit = step.contact();
                    if (DamageHooks.deal(p, hit, s.tuning.amount("damage"), false) > 0) {
                        if (kind == AbilityKind.WYVERNKIN) {
                            hit.addEffect(new MobEffectInstance(MobEffects.POISON, s.tuning.ticks("effect_ticks"), 0), p);
                        } else {
                            control(p, hit, null, 0, 0, true);
                        }
                        AbilityFeedback.impact(p, hit.getBoundingBox().getCenter(), kind);
                    }
                }
                if (step.stopped() || s.moveTicks <= 0) {
                    s.moveTicks = 0;
                    s.direction = null;
                    s.until = 0;
                }
            }
            if (kind == AbilityKind.CHELON) {
                p.stopUsingItem();
                p.setSprinting(false);
                ShellCasting.interrupt(p);
                Vec3 velocity = p.getDeltaMovement();
                double horizontal = velocity.horizontalDistance();
                if (horizontal > 0.02) {
                    p.setDeltaMovement(velocity.x * 0.02 / horizontal, velocity.y, velocity.z * 0.02 / horizontal);
                }
                WardLedger ledger = existingWards(p);
                if (ledger == null || ledger.remaining(WardLedger.Kind.SHELL, now) <= 0) clearCast(p, s);
            }
            if (s.anchor != null && p.tickCount % 10 == 0) AbilityFeedback.anchor(p, s.anchor);
        }

        if (s.field != null && !s.field.tick(p, now, RECOVERY_ALLOWANCE)) {
            s.field = null;
            s.until = 0;
        }
        if (s.field != null && p.tickCount % 10 == 0 && s.tuning != null) {
            AbilityFeedback.field(p, s.field.center(), s.tuning.number("radius"));
        }

        boolean wasDry = s.dry;
        updateGills(p, s, kind);

        boolean wasCold = s.cold;
        boolean wasSun = s.inSun;
        if (p.tickCount % 10 == 0) {
            s.cold = kind == AbilityKind.SAURIAN && RacialEnvironment.cold(p);
            s.inSun = kind == AbilityKind.NIGHTBORN && RacialEnvironment.sunlight(p);
        }

        modifiers(p, s, movement);

        // Staggered phase for periodic cosmetic enemy sense cues (RR-026).
        int stagger = Math.floorMod(p.getId(), 20);
        if (p.tickCount % 20 == stagger) {
            if (kind == AbilityKind.WAILER) {
                for (LivingEntity e : TargetPolicy.nearby(p, p.position(), Math.min(8, s.trait("sense_range")),
                        e -> TargetPolicy.threat(p, e) && e.getHealth() < e.getMaxHealth() * 0.5 && TargetPolicy.visible(p, e),
                        (int) Math.min(3, s.trait("sense_targets")))) {
                    ownerCue(p, e.getBoundingBox().getCenter(), "deathwatch");
                }
            } else if (s.trait("sense_range") > 0) {
                for (LivingEntity e : TargetPolicy.nearby(p, p.position(), Math.min(8, s.trait("sense_range")),
                        e -> TargetPolicy.threat(p, e) && TargetPolicy.visible(p, e),
                        (int) Math.min(3, Math.max(1, s.trait("sense_targets"))))) {
                    ownerCue(p, e.getBoundingBox().getCenter(), "reveal");
                }
            }
        }

        // Save dirty state on bounded 20-tick interval (RR-026).
        if (s.dirtySave && p.tickCount % 20 == 0) {
            save(p);
        }

        boolean cooldownFinished = hadCooldowns && s.cooldowns.isEmpty();
        boolean stateEdge = (wasActive && s.until == 0) || s.dry != wasDry || s.cold != wasCold || s.inSun != wasSun || cooldownFinished;
        if (stateEdge || p.tickCount % 20 == 0) {
            sync(p, s, stateEdge);
        }

        // Prune idle sessions once debt, traits, field, and durable gill state no longer need ticking (RR-026).
        if (kind == null && !hasTraits && s.traits.isEmpty() && s.cooldowns.isEmpty()
                && s.field == null && s.dryTicks == 0 && !s.live(now)) {
            save(p);
            SESSIONS.remove(p.getUUID());
        }
    }

    private static void updateGills(ServerPlayer p, Session s, AbilityKind kind) {
        double dryAfter = s.trait("dry_after");
        if (kind != AbilityKind.TIDE_ELF || dryAfter <= 0) {
            s.wetTicks = 0;
            s.dry = false;
            return;
        }
        int prevDry = s.dryTicks;
        if (RacialEnvironment.rain(p)) {
            s.dryTicks = 0;
            s.wetTicks = 0;
        } else if (RacialEnvironment.water(p)) {
            s.wetTicks = Math.min(1200, s.wetTicks + 1);
            if (s.wetTicks >= s.trait("wet_refresh")) s.dryTicks = 0;
        } else {
            s.wetTicks = 0;
            s.dryTicks = Math.min(1200, s.dryTicks + 1);
        }
        if (s.dryTicks != prevDry && (s.dryTicks == 0 || s.dryTicks % 20 == 0)) {
            s.dirtySave = true;
        }
        s.dry = s.dryTicks >= dryAfter;
    }

    static void refreshGillsFromDrink(ServerPlayer p, Session s) {
        s.wetTicks = 0;
        s.dryTicks = 0;
        s.dry = false;
        s.dirtySave = true;
        modifiers(p, s, Vec3.ZERO);
        sync(p, s, true);
    }

    private static void modifiers(ServerPlayer p, Session s, Vec3 movement) {
        AbilityKind kind = s.tuning == null ? null : s.tuning.kind();
        double speed = 0, attack = 0, kb = 0;
        if (kind == AbilityKind.GROVE_ELF && p.onGround() && p.level().getBiome(p.blockPosition()).is(RacialTags.GROVE)) {
            speed += s.trait("forest_speed");
        }
        if (s.dry) speed -= s.trait("dry_slow");
        if (s.cold) attack -= s.trait("cold_attack_slow");
        if (kind == AbilityKind.MOUNTAIN_ONE && RacialEnvironment.stoneFooting(p)) kb += s.trait("stone_knockback");
        if (s.trait("sprint_speed") > 0 && p.onGround() && p.isSprinting()) speed += s.trait("sprint_speed");
        if (s.trait("low_health_knockback") > 0 && p.getHealth() < p.getMaxHealth() * 0.5) kb += s.trait("low_health_knockback");
        if (s.trait("night_speed") > 0 && RacialEnvironment.night(p) && p.getFoodData().getFoodLevel() >= s.trait("night_food")) {
            speed += s.trait("night_speed");
        }
        if (s.live(now(p))) {
            if (kind == AbilityKind.NIGHTBORN) speed += s.tuning.number("speed");
            if (kind == AbilityKind.WAILER && s.windup > 0) speed -= s.tuning.number("speed");
            if (kind == AbilityKind.RETURNED && s.target != null && p.onGround()) {
                LivingEntity target = entity(p, s.target);
                if (target != null && movement.horizontalDistanceSqr() > 0.0001
                        && movement.normalize().dot(target.position().subtract(p.position()).normalize()) > 0.5) {
                    speed += s.tuning.number("speed");
                }
            }
            if (kind == AbilityKind.CHELON) speed = -0.80;
        }
        double swim = s.trait("swim_speed");

        // Fast-path: check cached amounts and verify periodically against external removal (RR-026).
        boolean verify = !s.modifiersSynced || p.tickCount % 20 == 0;
        if (verify || speed != s.cachedSpeed) {
            modifier(p, Attributes.MOVEMENT_SPEED, SPEED, speed, AttributeModifier.Operation.MULTIPLY_TOTAL);
            s.cachedSpeed = speed;
        }
        if (verify || attack != s.cachedAttack) {
            modifier(p, Attributes.ATTACK_SPEED, ATTACK, attack, AttributeModifier.Operation.MULTIPLY_TOTAL);
            s.cachedAttack = attack;
        }
        if (verify || kb != s.cachedFooting) {
            modifier(p, Attributes.KNOCKBACK_RESISTANCE, FOOTING, kb, AttributeModifier.Operation.ADDITION);
            s.cachedFooting = kb;
        }
        if (verify || swim != s.cachedSwim) {
            modifier(p, ForgeMod.SWIM_SPEED.get(), SWIM, swim, AttributeModifier.Operation.MULTIPLY_TOTAL);
            s.cachedSwim = swim;
        }
        s.modifiersSynced = true;
    }

    private static void modifier(ServerPlayer p, Attribute attribute, UUID id, double amount, AttributeModifier.Operation operation) {
        AttributeInstance instance = p.getAttribute(attribute);
        if (instance == null) return;
        AttributeModifier old = instance.getModifier(id);
        if (amount == 0.0) {
            if (old != null) {
                instance.removeModifier(id);
                RRMetrics.add(RRMetrics.Counter.MODIFIER_WRITES);
            }
            return;
        }
        if (old != null && old.getAmount() == amount && old.getOperation() == operation) return;
        if (old != null) instance.removeModifier(id);
        instance.addTransientModifier(new AttributeModifier(id, "Runic Races situational trait", amount, operation));
        RRMetrics.add(RRMetrics.Counter.MODIFIER_WRITES, old == null ? 1 : 2);
    }

    private static void cry(ServerPlayer p, Session s) {
        AbilityFeedback.cry(p, s.tuning.number("range"), s.tuning.number("angle"));
        Vec3 look = p.getLookAngle();
        double cosine = Math.cos(Math.toRadians(s.tuning.number("angle")));
        for (LivingEntity e : TargetPolicy.nearby(p, p.position(), s.tuning.number("range"),
                e -> TargetPolicy.threat(p, e) && TargetPolicy.visible(p, e)
                        && e.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize().dot(look) >= cosine,
                s.tuning.ticks("targets"))) {
            if (DamageHooks.deal(p, e, s.tuning.amount("damage"), false) > 0) {
                control(p, e, MobEffects.WEAKNESS, s.tuning.ticks("effect_ticks"), 0, true);
                AbilityFeedback.impact(p, e.getBoundingBox().getCenter(), AbilityKind.WAILER);
            }
        }
    }

    /**
     * Unified control application for both service kits and legacy A-path actions (RR-021).
     * Respects boss control-resistant tag, PvP control toggle, cancelable control event,
     * half duration on players, and shared minimum 60-tick reapplication guard.
     */
    public static boolean control(ServerPlayer p, LivingEntity e, MobEffect effect, int duration, int amplifier, boolean knockback) {
        return controlEffects(p, e, effect == null ? List.of() : List.of(new MobEffectInstance(effect, duration, amplifier)), knockback);
    }

    /**
     * Apply a grouped set of control effects (and optional knockback) from a single cast so sibling
     * riders share one permission check and one player control-allowance window (RR-021).
     */
    public static boolean controlEffects(ServerPlayer p, LivingEntity e, List<MobEffectInstance> effects, boolean knockback) {
        if (!TargetPolicy.control(p, e)) return false;
        if (!RacialTargetEvent.allowed(p, e, RacialTargetEvent.Action.CONTROL)) {
            RRMetrics.add(RRMetrics.Counter.CANCELLATIONS);
            return false;
        }
        long now = now(p);
        boolean isPlayer = e instanceof net.minecraft.world.entity.player.Player;
        if (isPlayer && CONTROL_ALLOWANCE.getOrDefault(e.getUUID(), 0L) > now) {
            return false;
        }

        int maxAppliedDuration = 0;
        boolean applied = false;
        for (MobEffectInstance raw : effects) {
            int dur = isPlayer ? Math.max(1, raw.getDuration() / 2) : raw.getDuration();
            maxAppliedDuration = Math.max(maxAppliedDuration, dur);
            applied |= e.addEffect(new MobEffectInstance(raw.getEffect(), dur, raw.getAmplifier(),
                    raw.isAmbient(), raw.isVisible(), raw.showIcon()), p);
        }
        if (knockback && e.isAlive()) {
            Vec3 d = e.position().subtract(p.position());
            double dx = -d.x;
            double dz = -d.z;
            if (dx * dx + dz * dz < 1.0e-6) dx = 0.01;
            e.knockback(0.4, dx, dz);
            applied = true;
        }
        if (isPlayer && (applied || knockback)) {
            CONTROL_ALLOWANCE.put(e.getUUID(), now + Math.max(60, maxAppliedDuration + 20));
        }
        return applied;
    }

    public static LivingEntity entity(ServerPlayer p, UUID id) {
        if (id == null) return null;
        Entity e = p.serverLevel().getEntity(id);
        return e instanceof LivingEntity living && living.isAlive() ? living : null;
    }

    public static void deny(ServerPlayer p, Session s, String reason) {
        if (now(p) - s.lastDeny < 20) return;
        s.lastDeny = now(p);
        p.displayClientMessage(Component.translatable("message.runic_races.denied." + reason), true);
    }

    public static void ownerCue(ServerPlayer p, Vec3 position, String kind) {
        if (com.otectus.runic_races.config.RRServerConfig.SIGNATURE_PARTICLE_DENSITY.get() <= 0) return;
        p.serverLevel().sendParticles(p, switch (kind) {
            case "recovery" -> ParticleTypes.SPORE_BLOSSOM_AIR;
            case "deathwatch" -> ParticleTypes.SOUL;
            default -> ParticleTypes.END_ROD;
        }, false, position.x, position.y, position.z, 1, 0.06, 0.06, 0.06, 0);
    }

    /** Clears active cast state without resetting persistent identity/environmental state. */
    public static void clearCast(ServerPlayer p, Session s) {
        clearCastInternal(p, s, false);
    }

    private static void clearCastInternal(ServerPlayer p, Session s, boolean identityChange) {
        boolean hadActive = s.until > 0 || s.prepared || s.charges > 0 || s.anchor != null || s.target != null
                || s.direction != null || s.moveTicks > 0 || s.windup > 0 || s.field != null;
        s.until = 0;
        s.prepared = false;
        s.charges = 0;
        s.anchor = null;
        s.target = null;
        s.aggressor = null;
        s.aggressorAt = 0;
        s.direction = null;
        s.moveTicks = 0;
        s.windup = 0;
        s.field = null;
        s.groundedMovement = false;
        s.waterMovement = false;
        if (hadActive || identityChange) {
            s.generation = UUID.randomUUID();
        }
        // Remove wards owned by this player (and notify affected online recipients).
        List<UUID> affectedRecipients = null;
        for (Map.Entry<UUID, WardLedger> entry : WARDS.entrySet()) {
            if (entry.getValue().removeOwner(p.getUUID())) {
                if (affectedRecipients == null) affectedRecipients = new ArrayList<>(4);
                affectedRecipients.add(entry.getKey());
            }
        }
        if (affectedRecipients != null && p.server != null) {
            for (UUID recipientId : affectedRecipients) {
                if (recipientId.equals(p.getUUID())) continue;
                ServerPlayer recipient = p.server.getPlayerList().getPlayer(recipientId);
                if (recipient != null) syncRecipientWard(recipient);
            }
        }
        if (identityChange) {
            modifier(p, Attributes.MOVEMENT_SPEED, SPEED, 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
            modifier(p, Attributes.ATTACK_SPEED, ATTACK, 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
            modifier(p, Attributes.KNOCKBACK_RESISTANCE, FOOTING, 0, AttributeModifier.Operation.ADDITION);
            modifier(p, ForgeMod.SWIM_SPEED.get(), SWIM, 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
            s.cachedSpeed = 0;
            s.cachedAttack = 0;
            s.cachedFooting = 0;
            s.cachedSwim = 0;
            s.modifiersSynced = false;
        }
    }

    public static void clear(ServerPlayer p, boolean logout) {
        Session s = session(p);
        if (s != null) {
            save(p);
            clearCastInternal(p, s, true);
            s.lastSnapshot = null;
            if (!logout) sync(p, s, true);
        }
        WARDS.remove(p.getUUID());
        if (logout) {
            SESSIONS.remove(p.getUUID());
            INPUT_LATCHES.remove(p.getUUID());
            LAST_KNOWN_RACE.remove(p.getUUID());
        }
    }

    public static void serverTick(MinecraftServer server, long now) {
        List<UUID> expiredRecipients = null;
        Iterator<Map.Entry<UUID, WardLedger>> it = WARDS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, WardLedger> entry = it.next();
            if (entry.getValue().expire(now)) {
                if (expiredRecipients == null) expiredRecipients = new ArrayList<>(4);
                expiredRecipients.add(entry.getKey());
            }
            if (entry.getValue().isEmpty()) it.remove();
        }
        if (expiredRecipients != null && server != null) {
            for (UUID id : expiredRecipients) {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) syncRecipientWard(player);
            }
        }
        RECOVERY_ALLOWANCE.values().removeIf(t -> t <= now);
        CONTROL_ALLOWANCE.values().removeIf(t -> t <= now);
    }

    /** Backwards-compatible overload for callers/tests without server reference. */
    public static void serverTick(long now) {
        serverTick(null, now);
    }

    public static void stop() {
        SESSIONS.clear();
        INPUT_LATCHES.clear();
        LAST_KNOWN_RACE.clear();
        WARDS.clear();
        RECOVERY_ALLOWANCE.clear();
        CONTROL_ALLOWANCE.clear();
        LegacyCooldownLedger.clearAll();
        DamageHooks.clear();
        AbilityFeedback.clear();
    }

    public static void reload(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            RaceHelper.invalidateServer(p.getUUID());
            PresentationScheduler.cancel(p.getUUID());
            Session s = session(p);
            if (s != null) {
                // Clear tuning and traits BEFORE syncing (RR-005).
                clearCastInternal(p, s, true);
                s.tuning = null;
                s.traits = Map.of();
                s.lastSnapshot = null;
                String race = RaceHelper.getRaceNameFresh(p).orElse("");
                s.race = race;
                AbilityKind kind = AbilityKind.forRace(race).orElse(null);
                s.tuning = kind == null ? null : resolve(p, kind);
                s.traits = traits(p);
                sync(p, s, true);
            } else {
                syncRecipientWard(p);
            }
        }
    }

    public static void sync(ServerPlayer p, Session s) {
        sync(p, s, true);
    }

    public static void sync(ServerPlayer p, Session s, boolean force) {
        if (s.tuning != null) {
            OriginsPowerHelper.assignResource(p,
                    new ResourceLocation(s.tuning.kind().cooldownId()),
                    s.cooldowns.getOrDefault(s.tuning.kind(), 0), false);
        }
        AbilitySnapshot snapshot = AbilitySnapshot.of(p, s);
        long now = now(p);
        // Send immediate state transitions and periodic corrections during countdown; avoid redundant unchanged frames (RR-026).
        if (!snapshot.equals(s.lastSnapshot)) {
            if (!force && s.lastSnapshot != null
                    && snapshot.race().equals(s.lastSnapshot.race())
                    && snapshot.state().equals(s.lastSnapshot.state())
                    && snapshot.charges() == s.lastSnapshot.charges()
                    && Float.compare(snapshot.guard(), s.lastSnapshot.guard()) == 0
                    && snapshot.targetId() == s.lastSnapshot.targetId()
                    && snapshot.dry() == s.lastSnapshot.dry()
                    && snapshot.cold() == s.lastSnapshot.cold()
                    && snapshot.sunlight() == s.lastSnapshot.sunlight()
                    && snapshot.cooldown() > 0 && snapshot.activeTicks() == 0
                    && now - s.lastSnapshotTick < 20) {
                return;
            }
            sendSnapshot(p, snapshot);
            s.lastSnapshot = snapshot;
            s.lastSnapshotTick = now;
        }
    }

    private static void sendSnapshot(ServerPlayer p, AbilitySnapshot snapshot) {
        NetworkHandler.sendToPlayer(p, snapshot);
        RRMetrics.add(RRMetrics.Counter.SNAPSHOT_PACKETS);
        RRMetrics.add(RRMetrics.Counter.SNAPSHOT_BYTES,
                24 + snapshot.race().length() + snapshot.state().length());
    }
}
