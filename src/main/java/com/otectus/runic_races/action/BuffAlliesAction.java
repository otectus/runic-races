package com.otectus.runic_races.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.ability.RacialTargetEvent;
import com.otectus.runic_races.ability.TargetPolicy;
import com.otectus.runic_races.diagnostics.RRMetrics;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import io.github.edwinmindcraft.apoli.api.power.factory.EntityAction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Custom Apoli entity action: apply a list of beneficial status effects to the
 * caster (if {@code include_self}) and nearby allied entities within {@code radius}
 * blocks and clear sight, respecting {@link TargetPolicy#support} and
 * {@link RacialTargetEvent.Action#SUPPORT} (RR-021).
 */
public class BuffAlliesAction extends EntityAction<BuffAlliesAction.Configuration> {

    private static final Set<String> WARNED_EFFECTS = ConcurrentHashMap.newKeySet();
    private static final Set<String> WARNED_LARGE_RADIUS = ConcurrentHashMap.newKeySet();

    public static void clearWarnings() {
        WARNED_EFFECTS.clear();
        WARNED_LARGE_RADIUS.clear();
    }

    public record Configuration(
            double radius,
            List<AfflictHostilesAction.EffectSpec> effects,
            boolean includeSelf,
            boolean playersOnly
    ) implements IDynamicFeatureConfiguration {
        private static final Codec<Double> RADIUS_CODEC = Codec.DOUBLE.comapFlatMap(
                r -> (Double.isFinite(r) && r >= 0.0 && r <= 128.0)
                        ? DataResult.success(r)
                        : DataResult.error(() -> "buff_allies: radius must be finite in [0.0, 128.0], got " + r),
                r -> r
        );
        private static final Codec<List<AfflictHostilesAction.EffectSpec>> EFFECTS_CODEC =
                AfflictHostilesAction.EffectSpec.CODEC.listOf().comapFlatMap(
                        list -> list.size() <= 16
                                ? DataResult.success(List.copyOf(list))
                                : DataResult.error(() -> "buff_allies: effects list size " + list.size() + " exceeds maximum 16"),
                        list -> list
                );
        public static final Codec<Configuration> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        RADIUS_CODEC.optionalFieldOf("radius", 8.0).forGetter(Configuration::radius),
                        EFFECTS_CODEC.optionalFieldOf("effects", List.of()).forGetter(Configuration::effects),
                        Codec.BOOL.optionalFieldOf("include_self", true).forGetter(Configuration::includeSelf),
                        Codec.BOOL.optionalFieldOf("players_only", true).forGetter(Configuration::playersOnly)
                ).apply(instance, Configuration::new)
        );
    }

    public BuffAlliesAction() {
        super(Configuration.CODEC);
    }

    @Override
    public void execute(Configuration config, Entity entity) {
        if (!(entity instanceof ServerPlayer caster)) return;
        if (!(caster.level() instanceof ServerLevel level)) return;

        List<AfflictHostilesAction.EffectSpec> specs = config.effects();
        if (specs.isEmpty()) return;

        MobEffect[] effects = new MobEffect[specs.size()];
        for (int i = 0; i < effects.length; i++) {
            effects[i] = resolveEffect(specs.get(i).effect());
        }

        if (config.includeSelf()) {
            if (RacialTargetEvent.allowed(caster, caster, RacialTargetEvent.Action.SUPPORT)) {
                applyEffects(caster, specs, effects);
            } else {
                RRMetrics.add(RRMetrics.Counter.CANCELLATIONS);
            }
        }

        if (config.radius() > 32.0 && WARNED_LARGE_RADIUS.add(String.valueOf(config.radius()))) {
            RunicRacesMod.LOGGER.warn("[RunicRaces] buff_allies uses a large scan radius ({} blocks); prefer <= 32 blocks for server performance", config.radius());
        }

        double radiusSquared = config.radius() * config.radius();
        AABB box = caster.getBoundingBox().inflate(config.radius());
        List<LivingEntity> allies = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != caster && e.isAlive() && !e.isSpectator()
                        && (!config.playersOnly() || e instanceof Player)
                        && e.distanceToSqr(caster) <= radiusSquared
                        && TargetPolicy.support(caster, e));
        RRMetrics.add(RRMetrics.Counter.CANDIDATES_SCANNED, allies.size());

        for (LivingEntity ally : allies) {
            // Require clear sight and cancelable support event before buffing allies (RR-021).
            if (!TargetPolicy.visible(caster, ally)) continue;
            if (!RacialTargetEvent.allowed(caster, ally, RacialTargetEvent.Action.SUPPORT)) {
                RRMetrics.add(RRMetrics.Counter.CANCELLATIONS);
                continue;
            }
            applyEffects(ally, specs, effects);
        }
    }

    private static void applyEffects(LivingEntity target, List<AfflictHostilesAction.EffectSpec> specs, MobEffect[] effects) {
        for (int i = 0; i < effects.length; i++) {
            if (effects[i] != null) {
                AfflictHostilesAction.EffectSpec spec = specs.get(i);
                target.addEffect(new MobEffectInstance(effects[i], spec.durationTicks(), spec.amplifier(), false, true));
            }
        }
    }

    private static MobEffect resolveEffect(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        MobEffect effect = rl == null ? null : ForgeRegistries.MOB_EFFECTS.getValue(rl);
        if (effect == null && WARNED_EFFECTS.add(id)) {
            RunicRacesMod.LOGGER.warn("[RunicRaces] buff_allies references unknown effect '{}' — skipping", id);
        }
        return effect;
    }
}
