package com.otectus.runic_races.ability;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure, Apoli/Minecraft-free validation rules shared by {@link AbilityTuning}, {@link RacialTraits},
 * and JUnit codec tests (RR-023). Returns {@link Optional#empty()} when valid, or an error string.
 */
public final class TuningValidation {

    public static final double MAX_MOVE_SPEED_PER_TICK = 0.75;

    public static final Set<String> ABILITY_KEYS = Set.of("damage", "bonus", "fraction", "budget", "range",
            "land_range", "radius", "targets", "charges", "windup", "move_ticks", "interval",
            "effect_ticks", "angle", "speed", "healing", "final_cap", "stationary_ticks", "min_charge",
            "recency_ticks", "prevent_fraction", "reply_damage", "reply_range");

    private static final List<String> ABILITY_INT_KEYS = List.of(
            "targets", "charges", "windup", "move_ticks", "interval",
            "effect_ticks", "stationary_ticks", "recency_ticks");

    private static final List<String> ABILITY_POS_INT_KEYS = List.of(
            "targets", "charges", "move_ticks", "interval");

    public static final Set<String> TRAIT_KEYS = Set.of("magic_reduction", "physical_extra", "projectile_extra",
            "explosion_extra", "fire_extra", "fall_reduction", "forest_speed", "swim_speed", "dry_after",
            "wet_refresh", "dry_slow", "stone_knockback", "extra_air", "cold_attack_slow", "cold_freeze_extra",
            "night_speed", "night_food", "sun_extra", "low_health_knockback", "food_bonus", "saturation_bonus",
            "sense_range", "sense_targets", "sprint_speed");

    private static final Set<String> TRAIT_INT_KEYS = Set.of(
            "dry_after", "wet_refresh", "extra_air", "night_food", "food_bonus", "sense_targets");

    private TuningValidation() {}

    public static Set<String> requiredAbilityKeys(AbilityKind kind) {
        return switch (kind) {
            case COLOSSAN -> Set.of("bonus", "min_charge");
            case AURORAN -> Set.of("budget", "prevent_fraction", "range", "targets");
            case SCALEHEIR -> Set.of("budget", "prevent_fraction", "range", "targets", "effect_ticks");
            case GROVE_ELF -> Set.of("fraction", "bonus", "effect_ticks");
            case TIDE_ELF -> Set.of("range", "land_range", "move_ticks");
            case ASTRAL_ELF -> Set.of("range");
            case MOUNTAIN_ONE -> Set.of("fraction", "charges");
            case MOSS_ONE -> Set.of("radius", "targets", "interval", "healing", "budget", "final_cap");
            case CRYSTAL_ONE -> Set.of("budget", "prevent_fraction", "reply_damage", "reply_range");
            case BOVINE -> Set.of("range", "windup", "move_ticks", "damage");
            case SAURIAN -> Set.of("stationary_ticks", "bonus", "min_charge", "effect_ticks");
            case CHELON -> Set.of("budget", "prevent_fraction");
            case ZEPHYR -> Set.of("range", "move_ticks");
            case NIGHTBORN -> Set.of("speed", "charges", "interval", "fraction", "healing", "budget", "final_cap", "min_charge");
            case RETURNED -> Set.of("bonus", "speed", "recency_ticks", "range", "min_charge");
            case WAILER -> Set.of("windup", "range", "angle", "targets", "damage", "effect_ticks", "speed");
            case WYVERNKIN -> Set.of("range", "land_range", "move_ticks", "damage", "effect_ticks");
        };
    }

    public static double abilityLimit(String key) {
        return switch (key) {
            case "fraction", "prevent_fraction", "min_charge", "speed" -> 1;
            case "targets" -> 6;
            case "charges" -> 10;
            case "range", "land_range", "radius", "reply_range" -> 16;
            case "angle" -> 60;
            case "windup", "move_ticks", "stationary_ticks" -> 100;
            case "interval", "effect_ticks" -> 200;
            case "recency_ticks" -> 1200;
            default -> 20;
        };
    }

    public static double traitLimit(String key) {
        return switch (key) {
            case "dry_after", "wet_refresh", "extra_air" -> 1200;
            case "night_food" -> 20;
            case "food_bonus", "saturation_bonus", "sense_range" -> 8;
            case "sense_targets" -> 3;
            default -> 1;
        };
    }

    public static Optional<String> validateAbilityParameters(Map<String, Double> values) {
        if (values == null) return Optional.of("Null racial ability parameters");
        if (values.size() > ABILITY_KEYS.size()) {
            return Optional.of("Too many racial ability parameters: " + values.keySet());
        }
        for (Map.Entry<String, Double> entry : values.entrySet()) {
            String key = entry.getKey();
            Double raw = entry.getValue();
            if (!ABILITY_KEYS.contains(key)) {
                return Optional.of("Unknown racial ability parameter '" + key + "'");
            }
            if (raw == null || !Double.isFinite(raw) || raw < 0.0 || raw > abilityLimit(key)) {
                return Optional.of("Out-of-range racial ability parameter '" + key + "'=" + raw);
            }
        }
        return Optional.empty();
    }

    public static Optional<String> validateAbility(AbilityKind kind, int cooldownTicks, int durationTicks,
                                                   Map<String, Double> parameters) {
        if (kind == null) return Optional.of("Null AbilityKind");
        if (cooldownTicks < 10 || cooldownTicks > 72000) {
            return Optional.of("racial_ability (" + kind.race() + "): cooldown_ticks out of [10,72000]: " + cooldownTicks);
        }
        if (durationTicks < 1 || durationTicks > 1200) {
            return Optional.of("racial_ability (" + kind.race() + "): duration_ticks out of [1,1200]: " + durationTicks);
        }
        Optional<String> paramErr = validateAbilityParameters(parameters);
        if (paramErr.isPresent()) return paramErr;

        Set<String> expected = requiredAbilityKeys(kind);
        if (!parameters.keySet().equals(expected)) {
            return Optional.of("racial_ability (" + kind.race() + "): expected exact parameter keys "
                    + expected + ", got " + parameters.keySet());
        }
        if (cooldownTicks < durationTicks) {
            return Optional.of("racial_ability (" + kind.race() + "): cooldown_ticks (" + cooldownTicks
                    + ") must be >= duration_ticks (" + durationTicks + ")");
        }
        for (String key : ABILITY_INT_KEYS) {
            if (parameters.containsKey(key)) {
                double v = parameters.get(key);
                if (v != Math.rint(v)) {
                    return Optional.of("racial_ability (" + kind.race() + "): parameter '" + key
                            + "' must be a whole number, got " + v);
                }
            }
        }
        for (String key : ABILITY_POS_INT_KEYS) {
            if (parameters.containsKey(key) && parameters.get(key) < 1.0) {
                return Optional.of("racial_ability (" + kind.race() + "): parameter '" + key + "' must be >= 1");
            }
        }
        if (parameters.containsKey("move_ticks")) {
            int move = (int) Math.round(parameters.get("move_ticks"));
            int wind = (int) Math.round(parameters.getOrDefault("windup", 0.0));
            if (wind + move > durationTicks) {
                return Optional.of("racial_ability (" + kind.race() + "): windup (" + wind
                        + ") + move_ticks (" + move + ") exceeds duration_ticks (" + durationTicks + ")");
            }
            double maxRange = Math.max(parameters.getOrDefault("range", 0.0), parameters.getOrDefault("land_range", 0.0));
            if (maxRange > move * MAX_MOVE_SPEED_PER_TICK + 1.0e-9) {
                return Optional.of("racial_ability (" + kind.race() + "): movement range " + maxRange
                        + " exceeds runtime cap " + (move * MAX_MOVE_SPEED_PER_TICK));
            }
        }
        if (kind == AbilityKind.WAILER) {
            int wind = (int) Math.round(parameters.getOrDefault("windup", 0.0));
            if (wind < 1 || durationTicks <= wind) {
                return Optional.of("racial_ability (wailer): windup (" + wind
                        + ") must be >= 1 and strictly less than duration_ticks (" + durationTicks + ")");
            }
        }
        if (parameters.containsKey("interval") && (int) Math.round(parameters.get("interval")) > durationTicks) {
            return Optional.of("racial_ability (" + kind.race() + "): interval exceeds duration_ticks");
        }
        return Optional.empty();
    }

    public static Optional<String> validateTraits(Map<String, Double> m) {
        if (m == null) return Optional.of("racial_traits: null values");
        if (m.size() > TRAIT_KEYS.size()) {
            return Optional.of("racial_traits: too many keys " + m.keySet());
        }
        for (Map.Entry<String, Double> e : m.entrySet()) {
            String key = e.getKey();
            Double raw = e.getValue();
            if (!TRAIT_KEYS.contains(key)) {
                return Optional.of("racial_traits: unknown trait key '" + key + "'");
            }
            if (raw == null || !Double.isFinite(raw) || raw < 0.0 || raw > traitLimit(key)) {
                return Optional.of("racial_traits: out-of-range value for '" + key + "'=" + raw);
            }
            if (TRAIT_INT_KEYS.contains(key) && raw != Math.rint(raw)) {
                return Optional.of("racial_traits: trait '" + key + "' must be a whole number, got " + raw);
            }
        }
        if (m.containsKey("dry_after") || m.containsKey("wet_refresh")) {
            Double dryAfter = m.get("dry_after");
            Double wetRefresh = m.get("wet_refresh");
            if (dryAfter == null || wetRefresh == null
                    || wetRefresh <= 0.0 || dryAfter < wetRefresh || dryAfter > 1200.0) {
                return Optional.of("racial_traits: gill pair requires 0 < wet_refresh <= dry_after <= 1200");
            }
        }
        return Optional.empty();
    }
}
