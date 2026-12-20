package com.otectus.runic_races.ability;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies RR-023 codec validation rules shared by {@link AbilityTuning} and {@link RacialTraits}:
 * exact per-kind parameter sets, extra-key rejection, finite bounds, whole counts/intervals,
 * movement speed cap <= 0.75 blocks/tick, cooldown >= duration, and gill pair bounds.
 */
class CodecHardeningTest {

    @Test
    void abilityTuningAcceptsValidFixturesAndRejectsInvalidOnes() {
        // Valid Bovine tuning: windup=6 + move_ticks=10 <= duration=16, range=5 <= 10 * 0.75
        assertTrue(TuningValidation.validateAbility(AbilityKind.BOVINE, 600, 16,
                Map.of("range", 5.0, "windup", 6.0, "move_ticks", 10.0, "damage", 6.0)).isEmpty());

        // Extra unrelated key rejected
        assertTrue(TuningValidation.validateAbility(AbilityKind.BOVINE, 600, 16,
                Map.of("range", 5.0, "windup", 6.0, "move_ticks", 10.0, "damage", 6.0, "bonus", 1.0)).isPresent());

        // Movement speed > 0.75 blocks/tick rejected (8.0 / 10 = 0.8)
        assertTrue(TuningValidation.validateAbility(AbilityKind.BOVINE, 600, 16,
                Map.of("range", 8.0, "windup", 6.0, "move_ticks", 10.0, "damage", 6.0)).isPresent());

        // windup + move_ticks > duration rejected
        assertTrue(TuningValidation.validateAbility(AbilityKind.BOVINE, 600, 12,
                Map.of("range", 5.0, "windup", 6.0, "move_ticks", 10.0, "damage", 6.0)).isPresent());

        // Fractional whole-tick field rejected
        assertTrue(TuningValidation.validateAbility(AbilityKind.BOVINE, 600, 16,
                Map.of("range", 5.0, "windup", 5.5, "move_ticks", 10.0, "damage", 6.0)).isPresent());

        // Cooldown < duration rejected
        assertTrue(TuningValidation.validateAbility(AbilityKind.COLOSSAN, 80, 100,
                Map.of("bonus", 3.0, "min_charge", 0.9)).isPresent());

        // Non-finite parameter rejected
        assertTrue(TuningValidation.validateAbility(AbilityKind.COLOSSAN, 700, 100,
                Map.of("bonus", Double.NaN, "min_charge", 0.9)).isPresent());

        // Wailer requires windup >= 1 and windup < duration
        assertTrue(TuningValidation.validateAbility(AbilityKind.WAILER, 800, 10,
                Map.of("windup", 10.0, "range", 6.0, "angle", 35.0, "targets", 6.0,
                        "damage", 2.0, "effect_ticks", 80.0, "speed", 0.3)).isPresent());
        assertTrue(TuningValidation.validateAbility(AbilityKind.WAILER, 800, 11,
                Map.of("windup", 10.0, "range", 6.0, "angle", 35.0, "targets", 6.0,
                        "damage", 2.0, "effect_ticks", 80.0, "speed", 0.3)).isEmpty());
    }

    @Test
    void racialTraitsEnforcesIntegerKeysAndGillBounds() {
        assertTrue(TuningValidation.validateTraits(
                Map.of("dry_after", 1200.0, "wet_refresh", 20.0, "dry_slow", 0.08)).isEmpty());
        // wet_refresh > dry_after rejected
        assertTrue(TuningValidation.validateTraits(
                Map.of("dry_after", 100.0, "wet_refresh", 200.0)).isPresent());
        // dry_after > 1200 rejected
        assertTrue(TuningValidation.validateTraits(
                Map.of("dry_after", 2000.0, "wet_refresh", 20.0)).isPresent());
        // Fractional integer count rejected
        assertTrue(TuningValidation.validateTraits(
                Map.of("sense_targets", 2.5)).isPresent());
        // Unknown key rejected
        assertTrue(TuningValidation.validateTraits(
                Map.of("unknown_trait", 1.0)).isPresent());
        // Negative value rejected
        assertTrue(TuningValidation.validateTraits(
                Map.of("physical_extra", -0.1)).isPresent());
    }
}
