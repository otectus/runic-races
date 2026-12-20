package com.otectus.runic_races.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.ability.AbilityFeedback;
import com.otectus.runic_races.ability.AbilityService;
import com.otectus.runic_races.ability.RacialDamageSource;
import com.otectus.runic_races.ability.RacialTargetEvent;
import com.otectus.runic_races.ability.TargetPolicy;
import com.otectus.runic_races.diagnostics.RRMetrics;
import com.otectus.runic_races.util.Hostility;
import com.otectus.runic_races.util.RaceHelper;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import io.github.edwinmindcraft.apoli.api.power.factory.EntityAction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Custom Apoli entity action: apply debuffs, fire, damage, and knockback to hostile threats
 * within {@code radius} blocks and clear line of sight (RR-021).
 *
 * <p>Control effects (Slowness, Blindness, Weakness, Levitation, Mining Fatigue, Nausea,
 * knockback) are grouped per target through {@link AbilityService#controlEffects} so sibling
 * riders share one permission/PvP/boss check and one 60-tick player reapplication window.
 * Damage-over-time (Poison, Wither, fire) and reveal (Glowing) stay separate from control.
 */
public class AfflictHostilesAction extends EntityAction<AfflictHostilesAction.Configuration> {

    private static final Set<String> WARNED_EFFECTS = ConcurrentHashMap.newKeySet();
    private static final Set<String> WARNED_LARGE_RADIUS = ConcurrentHashMap.newKeySet();

    public static void clearWarnings() {
        WARNED_EFFECTS.clear();
        WARNED_LARGE_RADIUS.clear();
    }

    public record EffectSpec(String effect, int durationTicks, int amplifier) {
        private static final Codec<String> EFFECT_ID_CODEC = Codec.STRING.comapFlatMap(raw -> {
            ResourceLocation rl = ResourceLocation.tryParse(raw);
            if (rl == null) {
                return DataResult.error(() -> "Invalid effect resource id '" + raw + "'");
            }
            if (ForgeRegistries.MOB_EFFECTS != null && !ForgeRegistries.MOB_EFFECTS.isEmpty()
                    && !ForgeRegistries.MOB_EFFECTS.containsKey(rl)) {
                return DataResult.error(() -> "Unknown mob effect registry id '" + rl + "'");
            }
            return DataResult.success(rl.toString());
        }, s -> s);

        public static final Codec<EffectSpec> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        EFFECT_ID_CODEC.fieldOf("effect").forGetter(EffectSpec::effect),
                        Codec.intRange(1, 72000).optionalFieldOf("duration_ticks", 100).forGetter(EffectSpec::durationTicks),
                        Codec.intRange(0, 255).optionalFieldOf("amplifier", 0).forGetter(EffectSpec::amplifier)
                ).apply(instance, EffectSpec::new)
        );
    }

    public record Configuration(
            double radius,
            List<EffectSpec> effects,
            int setOnFireSeconds,
            float damage,
            double knockback
    ) implements IDynamicFeatureConfiguration {
        private static final Codec<Double> RADIUS_CODEC = Codec.DOUBLE.comapFlatMap(
                r -> (Double.isFinite(r) && r >= 0.0 && r <= 128.0)
                        ? DataResult.success(r)
                        : DataResult.error(() -> "afflict_hostiles: radius must be finite in [0.0, 128.0], got " + r),
                r -> r
        );
        private static final Codec<Float> DAMAGE_CODEC = Codec.FLOAT.comapFlatMap(
                d -> (Float.isFinite(d) && d >= 0.0f && d <= 100.0f)
                        ? DataResult.success(d)
                        : DataResult.error(() -> "afflict_hostiles: damage must be finite in [0.0, 100.0], got " + d),
                d -> d
        );
        private static final Codec<Double> KNOCKBACK_CODEC = Codec.DOUBLE.comapFlatMap(
                k -> (Double.isFinite(k) && k >= 0.0 && k <= 5.0)
                        ? DataResult.success(k)
                        : DataResult.error(() -> "afflict_hostiles: knockback must be finite in [0.0, 5.0], got " + k),
                k -> k
        );
        private static final Codec<List<EffectSpec>> EFFECTS_CODEC = EffectSpec.CODEC.listOf().comapFlatMap(
                list -> list.size() <= 16
                        ? DataResult.success(List.copyOf(list))
                        : DataResult.error(() -> "afflict_hostiles: effects list size " + list.size() + " exceeds maximum 16"),
                list -> list
        );

        public static final Codec<Configuration> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        RADIUS_CODEC.optionalFieldOf("radius", 6.0).forGetter(Configuration::radius),
                        EFFECTS_CODEC.optionalFieldOf("effects", List.of()).forGetter(Configuration::effects),
                        Codec.intRange(0, 600).optionalFieldOf("set_on_fire_seconds", 0).forGetter(Configuration::setOnFireSeconds),
                        DAMAGE_CODEC.optionalFieldOf("damage", 0.0f).forGetter(Configuration::damage),
                        KNOCKBACK_CODEC.optionalFieldOf("knockback", 0.0).forGetter(Configuration::knockback)
                ).apply(instance, Configuration::new)
        );
    }

    public AfflictHostilesAction() {
        super(Configuration.CODEC);
    }

    @Override
    public void execute(Configuration config, Entity entity) {
        if (!(entity instanceof LivingEntity caster)) return;
        if (!(caster.level() instanceof ServerLevel level)) return;

        if (config.radius() > 32.0 && WARNED_LARGE_RADIUS.add(String.valueOf(config.radius()))) {
            RunicRacesMod.LOGGER.warn("[RunicRaces] afflict_hostiles uses a large scan radius ({} blocks); prefer <= 32 blocks for server performance", config.radius());
        }

        ServerPlayer serverCaster = caster instanceof ServerPlayer sp ? sp : null;
        AABB box = caster.getBoundingBox().inflate(config.radius());
        double radiusSquared = config.radius() * config.radius();
        List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != caster && e.isAlive() && !e.isSpectator()
                        && e.distanceToSqr(caster) <= radiusSquared
                        && (serverCaster != null ? TargetPolicy.threat(serverCaster, e) : Hostility.isThreatTo(caster, e)));
        RRMetrics.add(RRMetrics.Counter.CANDIDATES_SCANNED, nearby.size());
        if (nearby.isEmpty()) return;

        List<EffectSpec> specs = config.effects();
        MobEffect[] resolved = new MobEffect[specs.size()];
        for (int i = 0; i < resolved.length; i++) {
            resolved[i] = resolveEffect(specs.get(i).effect());
        }
        String race = serverCaster != null ? RaceHelper.getRaceName(serverCaster).orElse("") : "";

        for (LivingEntity target : nearby) {
            // Require clear line of sight for damaging pulses and harmful debuffs (RR-021).
            if (!TargetPolicy.visible(caster, target)) continue;

            boolean afflicted = false;

            // If damage is configured, commit damage first and require accepted health/absorption loss
            // before applying riders or knockback (RR-021).
            if (config.damage() > 0.0f) {
                float before = target.getHealth() + target.getAbsorptionAmount();
                boolean hurt = target.hurt(new RacialDamageSource(caster, false), config.damage());
                float after = target.getHealth() + target.getAbsorptionAmount();
                if (!hurt || after >= before) {
                    continue;
                }
                afflicted = true;
            }

            // Partition effects into grouped control vs non-control (DoT / reveal).
            List<MobEffectInstance> controlList = null;
            for (int i = 0; i < resolved.length; i++) {
                MobEffect eff = resolved[i];
                if (eff == null) continue;
                EffectSpec spec = specs.get(i);
                MobEffectInstance inst = new MobEffectInstance(eff, spec.durationTicks(), spec.amplifier(), false, true);
                if (isControlEffect(eff)) {
                    if (controlList == null) controlList = new ArrayList<>(4);
                    controlList.add(inst);
                } else {
                    // Reveal (Glowing) and DoT (Poison, Wither) remain separate from crowd control.
                    afflicted |= target.addEffect(inst, caster);
                }
            }

            if (config.setOnFireSeconds() > 0) {
                int previousFire = target.getRemainingFireTicks();
                target.setSecondsOnFire(config.setOnFireSeconds());
                afflicted |= target.getRemainingFireTicks() > previousFire;
            }

            boolean wantsKnockback = config.knockback() > 0.0 && target.isAlive();
            if (controlList != null || wantsKnockback) {
                if (serverCaster != null) {
                    if (controlList != null) {
                        boolean controlOk = AbilityService.controlEffects(serverCaster, target, controlList, false);
                        afflicted |= controlOk;
                        if (wantsKnockback && controlOk) {
                            applyKnockback(caster, target, config.knockback());
                        }
                    } else if (TargetPolicy.control(serverCaster, target)
                            && RacialTargetEvent.allowed(serverCaster, target, RacialTargetEvent.Action.CONTROL)) {
                        applyKnockback(caster, target, config.knockback());
                        afflicted = true;
                    }
                } else {
                    if (controlList != null) {
                        for (MobEffectInstance inst : controlList) afflicted |= target.addEffect(inst, caster);
                    }
                    if (wantsKnockback) {
                        applyKnockback(caster, target, config.knockback());
                        afflicted = true;
                    }
                }
            }

            if (afflicted && serverCaster != null) {
                AbilityFeedback.affliction(serverCaster, target, race);
            }
        }
    }

    public static boolean isControlEffect(MobEffect effect) {
        return effect == MobEffects.MOVEMENT_SLOWDOWN
                || effect == MobEffects.BLINDNESS
                || effect == MobEffects.DARKNESS
                || effect == MobEffects.WEAKNESS
                || effect == MobEffects.LEVITATION
                || effect == MobEffects.DIG_SLOWDOWN
                || effect == MobEffects.CONFUSION;
    }

    private static void applyKnockback(LivingEntity caster, LivingEntity target, double strength) {
        double dx = caster.getX() - target.getX();
        double dz = caster.getZ() - target.getZ();
        if (dx * dx + dz * dz < 1.0e-6) dx = 0.01;
        target.knockback(strength, dx, dz);
    }

    private static MobEffect resolveEffect(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        MobEffect effect = rl == null ? null : ForgeRegistries.MOB_EFFECTS.getValue(rl);
        if (effect == null && WARNED_EFFECTS.add(id)) {
            RunicRacesMod.LOGGER.warn("[RunicRaces] afflict_hostiles references unknown effect '{}' — skipping", id);
        }
        return effect;
    }
}
