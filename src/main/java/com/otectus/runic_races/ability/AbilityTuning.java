package com.otectus.runic_races.ability;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Validated, bounded datapack inputs. No TOML duplicate of individual kit values. */
public record AbilityTuning(AbilityKind kind, int cooldownTicks, int durationTicks,
                            Map<String, Double> parameters) implements IDynamicFeatureConfiguration {
    public static final double MAX_MOVE_SPEED_PER_TICK = 0.75;

    private static final Set<String> KEYS = Set.of("damage", "bonus", "fraction", "budget", "range",
            "land_range", "radius", "targets", "charges", "windup", "move_ticks", "interval",
            "effect_ticks", "angle", "speed", "healing", "final_cap", "stationary_ticks", "min_charge",
            "recency_ticks", "prevent_fraction", "reply_damage", "reply_range");

    private static final List<String> INTEGER_KEYS = List.of(
            "targets", "charges", "windup", "move_ticks", "interval",
            "effect_ticks", "stationary_ticks", "recency_ticks");

    private static final List<String> POSITIVE_INTEGER_KEYS = List.of(
            "targets", "charges", "move_ticks", "interval");

    private static final Codec<AbilityKind> KIND = Codec.STRING.comapFlatMap(
            s -> AbilityKind.forRace(s).map(DataResult::success)
                    .orElseGet(() -> DataResult.error(() -> "Unknown racial ability: " + s)),
            AbilityKind::race);

    private static final Codec<Map<String, Double>> PARAMETERS = Codec.unboundedMap(Codec.STRING, Codec.DOUBLE)
            .comapFlatMap(values -> TuningValidation.validateAbilityParameters(values)
                    .<DataResult<Map<String, Double>>>map(err -> DataResult.error(() -> err))
                    .orElseGet(() -> DataResult.success(Map.copyOf(values))), values -> values);

    public static final Codec<AbilityTuning> CODEC = RecordCodecBuilder.<AbilityTuning>mapCodec(i -> i.group(
            KIND.fieldOf("kind").forGetter(AbilityTuning::kind),
            Codec.intRange(10, 72000).fieldOf("cooldown_ticks").forGetter(AbilityTuning::cooldownTicks),
            Codec.intRange(1, 1200).fieldOf("duration_ticks").forGetter(AbilityTuning::durationTicks),
            PARAMETERS.fieldOf("parameters").forGetter(AbilityTuning::parameters)
    ).apply(i, AbilityTuning::new)).flatXmap(AbilityTuning::validate, DataResult::success).codec();

    public static Set<String> requiredKeys(AbilityKind kind) {
        return TuningValidation.requiredAbilityKeys(kind);
    }

    private DataResult<AbilityTuning> validate() {
        return TuningValidation.validateAbility(kind, cooldownTicks, durationTicks, parameters)
                .<DataResult<AbilityTuning>>map(err -> DataResult.error(() -> err))
                .orElseGet(() -> DataResult.success(this));
    }

    private static double limit(String key) {
        return switch (key) {
            case "fraction", "prevent_fraction", "min_charge", "speed" -> 1;
            case "targets" -> 6;
            case "charges" -> 10;
            case "range", "land_range", "radius", "reply_range" -> 16;
            case "angle" -> 60;
            case "windup", "move_ticks", "stationary_ticks" -> 100;
            case "interval", "effect_ticks", "recency_ticks" -> 1200;
            default -> 40;
        };
    }

    public double number(String key) { return parameters.getOrDefault(key, 0.0); }
    public float amount(String key) { return (float) number(key); }
    public int ticks(String key) { return (int) number(key); }
}
