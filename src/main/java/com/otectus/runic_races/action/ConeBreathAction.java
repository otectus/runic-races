package com.otectus.runic_races.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.runic_races.ability.AbilityService;
import com.otectus.runic_races.ability.RacialDamageSource;
import com.otectus.runic_races.ability.TargetPolicy;
import com.otectus.runic_races.config.RRServerConfig;
import com.otectus.runic_races.diagnostics.RRMetrics;
import com.otectus.runic_races.network.NetworkHandler;
import com.otectus.runic_races.network.S2CBreathVfxPacket;
import com.otectus.runic_races.registry.ModParticles;
import com.otectus.runic_races.util.Hostility;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import io.github.edwinmindcraft.apoli.api.power.factory.EntityAction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;

/**
 * Custom Apoli entity action: forward-cone draconic breath weapon (RR-021).
 *
 * <p>Physical cone hits unprotected neutral mobs and legal threats within sight, while
 * protecting allies, pets, spectators, and PvP-off players. Ordinary legal damage runs
 * independent of {@code racialPvpControl}; control riders (Slowness, Mining Fatigue,
 * Levitation, knockback) route through {@link AbilityService#controlEffects}.
 */
public class ConeBreathAction extends EntityAction<ConeBreathAction.Configuration> {

    public enum Element {
        FIRE, FROST, WATER, EARTH, SHOCK, WIND;

        public static Element fromString(String s) {
            if (s == null) return FIRE;
            try {
                return valueOf(s.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return FIRE;
            }
        }

        public String serialName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final Codec<Element> ELEMENT_CODEC = Codec.STRING.comapFlatMap(s -> {
        try { return DataResult.success(Element.valueOf(s.toUpperCase(Locale.ROOT))); }
        catch (IllegalArgumentException ex) { return DataResult.error(() -> "Unknown breath element: " + s); }
    }, Element::serialName);

    public record Configuration(
            double range,
            double halfAngleDegrees,
            float damage,
            int fireSeconds,
            Element element
    ) implements IDynamicFeatureConfiguration {
        public static final Codec<Configuration> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        Codec.doubleRange(0.5, 16).optionalFieldOf("range", 6.0).forGetter(Configuration::range),
                        Codec.doubleRange(1, 60).optionalFieldOf("half_angle_degrees", 25.0).forGetter(Configuration::halfAngleDegrees),
                        Codec.floatRange(0, 40).optionalFieldOf("damage", 8.0f).forGetter(Configuration::damage),
                        Codec.intRange(0, 30).optionalFieldOf("fire_seconds", 5).forGetter(Configuration::fireSeconds),
                        ELEMENT_CODEC.optionalFieldOf("element", Element.FIRE).forGetter(Configuration::element)
                ).apply(instance, Configuration::new)
        );
    }

    public ConeBreathAction() {
        super(Configuration.CODEC);
    }

    @Override
    public void execute(Configuration config, Entity entity) {
        if (!(entity instanceof LivingEntity caster)) return;
        if (!(entity.level() instanceof ServerLevel level)) return;

        Vec3 origin = caster.getEyePosition();
        Vec3 look = caster.getLookAngle().normalize();
        double range = config.range();
        double halfAngleCos = Math.cos(Math.toRadians(config.halfAngleDegrees()));

        ParticleOptions secondary = secondaryParticle(config.element());

        double density = RRServerConfig.BREATH_PARTICLE_DENSITY.get();
        boolean skipSecondary = density < 0.5;
        if (density > 0) {
            NetworkHandler.sendNear(level, origin, 64,
                    new S2CBreathVfxPacket(caster.getId(),
                            level.dimension().location(), config.element(), origin, look,
                            range, config.halfAngleDegrees(), density));
        }

        ServerPlayer serverCaster = caster instanceof ServerPlayer sp ? sp : null;
        AABB box = new AABB(origin, origin.add(look.scale(range)))
                .inflate(range * Math.sin(Math.toRadians(config.halfAngleDegrees())) + 1.0);
        // Physical cone: hits unprotected neutral/hostile targets, never teammates, pets, spectators, or PvP-off players.
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != caster && e.isAlive() && !e.isSpectator()
                        && (serverCaster != null ? TargetPolicy.aimed(serverCaster, e) : !Hostility.isProtectedAlly(caster, e)));
        RRMetrics.add(RRMetrics.Counter.CANDIDATES_SCANNED, candidates.size());

        DamageSource source = new RacialDamageSource(caster, false);
        int impactBursts = 0;
        for (LivingEntity target : candidates) {
            Vec3 toTarget = target.position().add(0, target.getBbHeight() * 0.5, 0).subtract(origin);
            double dist = toTarget.length();
            if (dist > range || dist < 1.0e-3) continue;

            double cosAngle = toTarget.normalize().dot(look);
            if (cosAngle < halfAngleCos) continue;
            if (!TargetPolicy.visible(caster, target)) continue;

            float before = target.getHealth() + target.getAbsorptionAmount();
            if (!target.hurt(source, config.damage()) || target.getHealth() + target.getAbsorptionAmount() >= before) {
                continue;
            }
            applyElementRider(serverCaster, caster, config.element(), target, look, config.fireSeconds());

            if (!skipSecondary && impactBursts < 4) {
                impactBursts++;
                level.sendParticles(secondary,
                        target.getX(), target.getY(0.5), target.getZ(),
                        Math.max(1, (int) Math.round(3 * density)),
                        target.getBbWidth() * 0.3, target.getBbHeight() * 0.3, target.getBbWidth() * 0.3,
                        0.05);
            }
        }
    }

    private static ParticleOptions secondaryParticle(Element element) {
        return switch (element) {
            case FIRE -> ModParticles.EMBER_SCALE.get();
            case FROST -> ModParticles.FROST_MOTE.get();
            case WATER -> ParticleTypes.SPLASH;
            case EARTH -> ModParticles.ROCK_CHIP.get();
            case SHOCK -> ParticleTypes.CRIT;
            case WIND -> ParticleTypes.POOF;
        };
    }

    private static void applyElementRider(ServerPlayer serverCaster, LivingEntity caster,
                                          Element element, LivingEntity target, Vec3 look, int fireSeconds) {
        switch (element) {
            case FIRE -> {
                if (fireSeconds > 0) target.setSecondsOnFire(fireSeconds);
            }
            case FROST -> {
                target.setTicksFrozen(target.getTicksFrozen() + 140);
                applyControl(serverCaster, caster, target, List.of(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 2)), 0.0, look);
            }
            case WATER -> applyControl(serverCaster, caster, target,
                    List.of(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1)), 0.6, look);
            case EARTH -> applyControl(serverCaster, caster, target,
                    List.of(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 120, 2),
                            new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 2)), 0.0, look);
            case SHOCK -> {
                // Glowing reveal is independent of crowd control; Slowness IV routes through control policy.
                target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80, 0), caster);
                applyControl(serverCaster, caster, target, List.of(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 4)), 0.0, look);
            }
            case WIND -> applyControl(serverCaster, caster, target,
                    List.of(new MobEffectInstance(MobEffects.LEVITATION, 30, 0)), 1.0, look);
        }
    }

    private static void applyControl(ServerPlayer serverCaster, LivingEntity caster, LivingEntity target,
                                     List<MobEffectInstance> effects, double knockback, Vec3 look) {
        if (serverCaster != null) {
            boolean applied = AbilityService.controlEffects(serverCaster, target, effects, false);
            if (applied && knockback > 0.0 && target.isAlive()) {
                target.knockback(knockback, -look.x, -look.z);
            }
        } else {
            for (MobEffectInstance inst : effects) target.addEffect(inst, caster);
            if (knockback > 0.0 && target.isAlive()) target.knockback(knockback, -look.x, -look.z);
        }
    }
}
