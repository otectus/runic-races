package com.otectus.runic_races.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.util.Hostility;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import io.github.edwinmindcraft.apoli.api.power.factory.EntityAction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Custom Apoli entity action: apply a list of status effects (and optionally fire)
 * to hostile mobs within {@code radius} blocks of the caster. Hostility is decided
 * by {@link Hostility#isThreatTo} (shared with {@link GlowHostilesAction} and the
 * tremor ping) — monsters, or mobs aggroed at the caster — so party members, pets,
 * villagers, and passive animals are never afflicted.
 * <p>
 * This replaces {@code origins:area_of_effect} for the mod's offensive AoE actives,
 * whose living-only filter debuffed allies alongside enemies.
 * <p>
 * JSON usage:
 * <pre>
 * {
 *   "type": "runic_races:afflict_hostiles",
 *   "radius": 6.0,
 *   "effects": [
 *     {"effect": "minecraft:slowness", "duration_ticks": 80, "amplifier": 1}
 *   ],
 *   "set_on_fire_seconds": 0
 * }
 * </pre>
 */
public class AfflictHostilesAction extends EntityAction<AfflictHostilesAction.Configuration> {

    private static final Set<String> WARNED_EFFECTS = ConcurrentHashMap.newKeySet();

    public record EffectSpec(String effect, int durationTicks, int amplifier) {
        public static final Codec<EffectSpec> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        Codec.STRING.fieldOf("effect").forGetter(EffectSpec::effect),
                        Codec.INT.optionalFieldOf("duration_ticks", 100).forGetter(EffectSpec::durationTicks),
                        Codec.INT.optionalFieldOf("amplifier", 0).forGetter(EffectSpec::amplifier)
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
        public static final Codec<Configuration> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        Codec.doubleRange(0.0, 128.0).optionalFieldOf("radius", 6.0).forGetter(Configuration::radius),
                        EffectSpec.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(Configuration::effects),
                        Codec.INT.optionalFieldOf("set_on_fire_seconds", 0).forGetter(Configuration::setOnFireSeconds),
                        Codec.floatRange(0.0f, 100.0f).optionalFieldOf("damage", 0.0f).forGetter(Configuration::damage),
                        Codec.doubleRange(0.0, 5.0).optionalFieldOf("knockback", 0.0).forGetter(Configuration::knockback)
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

        AABB box = caster.getBoundingBox().inflate(config.radius());
        double radiusSquared = config.radius() * config.radius();
        List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != caster && e.isAlive() && e.distanceToSqr(caster) <= radiusSquared
                        && Hostility.isThreatTo(caster, e));

        if (nearby.isEmpty()) return;

        // Resolve each configured effect once per cast, not once per target. Every target
        // still gets its own (mutable) MobEffectInstance, in the configured order.
        List<EffectSpec> specs = config.effects();
        MobEffect[] effects = new MobEffect[specs.size()];
        for (int i = 0; i < effects.length; i++) {
            effects[i] = resolveEffect(specs.get(i).effect());
        }
        String race = caster instanceof net.minecraft.server.level.ServerPlayer player
                ? com.otectus.runic_races.util.RaceHelper.getRaceName(player).orElse("") : "";

        for (LivingEntity target : nearby) {
            boolean afflicted = false;
            for (int i = 0; i < effects.length; i++) {
                if (effects[i] != null) {
                    EffectSpec spec = specs.get(i);
                    afflicted |= target.addEffect(new MobEffectInstance(effects[i], spec.durationTicks(), spec.amplifier(), false, true));
                }
            }
            if (config.setOnFireSeconds() > 0) {
                int previousFire = target.getRemainingFireTicks();
                target.setSecondsOnFire(config.setOnFireSeconds());
                afflicted |= target.getRemainingFireTicks() > previousFire;
            }
            if (config.damage() > 0.0f) {
                // Racial provenance: an AoE must not count as a direct melee swing (venom,
                // lifesteal and prepared-strike riders key off playerAttack sources).
                afflicted |= target.hurt(new com.otectus.runic_races.ability.RacialDamageSource(caster, false), config.damage());
            }
            if (config.knockback() > 0.0 && target.isAlive()) {
                double dx = caster.getX() - target.getX();
                double dz = caster.getZ() - target.getZ();
                if (dx * dx + dz * dz < 1.0e-6) {
                    dx = 0.01;
                }
                target.knockback(config.knockback(), dx, dz);
                afflicted = true;
            }
            if (afflicted && caster instanceof net.minecraft.server.level.ServerPlayer player)
                com.otectus.runic_races.ability.AbilityFeedback.affliction(player, target, race);
        }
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
