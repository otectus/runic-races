package com.otectus.runic_races.integration.pehkui;

import com.otectus.runic_races.race.RaceDefinition;
import com.otectus.runic_races.race.RaceRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The launch multiplier is checked against the same discrete integration vanilla runs (per-tick gravity 0.08
 * and drag 0.98F on the velocity, every displacement multiplied by Pehkui's motion scale, Pehkui's scaled
 * velocity floor), not the v²/2g estimate the inverse-square-root rule comes from.
 */
class ScaleCompensationTest {

    /** Vanilla's standing jump apex, as measured in-game for years. */
    private static final double VANILLA_APEX = 1.2522;
    private static final float JUMP_BOOST_I = 0.1f;
    private static final float JUMP_BOOST_II = 0.2f;
    private static final float HONEY_JUMP_FACTOR = 0.5f;

    /** {@code LivingEntity.calculateFallDamage} without Jump Boost: {@code ceil(distance - 3)} on a float distance. */
    private static int fallDamage(double countedDistance) {
        return Math.max(0, (int) Math.ceil((float) countedDistance - 3.0F));
    }

    @Test
    void vanillaJumpPeaksAtTheKnownHeight() {
        assertEquals(VANILLA_APEX, ScaleCompensation.jumpApex(ScaleCompensation.VANILLA_JUMP_POWER, 1.0), 0.001);
    }

    @Test
    void nativeScaledJumpsFallShortOfOneBlockForShortRaces() {
        // Pehkui alone: a 0.70 dwarf peaks at 0.88 blocks, a 0.45 Sprite at 0.56. Neither clears a ledge.
        assertEquals(0.70 * VANILLA_APEX, ScaleCompensation.scaledApex(0.70f, 1.0), 0.002);
        assertEquals(0.45 * VANILLA_APEX, ScaleCompensation.scaledApex(0.45f, 1.0), 0.002);
        assertTrue(ScaleCompensation.scaledApex(0.79f, 1.0) < 1.0, "a 0.79 race should still fall short of a block");
    }

    @Test
    void compensatedJumpsPeakAtVanillaHeightAcrossTheRaceEnvelope() {
        double target = ScaleCompensation.jumpApex(ScaleCompensation.VANILLA_JUMP_POWER, 1.0);
        for (int percent = 40; percent < 100; percent++) {
            float scale = percent / 100f;
            float multiplier = ScaleCompensation.jumpMultiplier(scale);
            assertEquals(target, ScaleCompensation.scaledApex(scale, multiplier), 0.002, "apex at scale " + scale);
            assertTrue(multiplier > 1f && multiplier < 1f / scale, "multiplier " + multiplier + " out of (1, 1/s) at " + scale);
            assertTrue(multiplier >= 1 / Math.sqrt(scale) - 1e-6,
                    "drag means the exact multiplier sits above the inverse-square-root estimate at " + scale);
        }
    }

    @Test
    void knownMultipliersMatchTheDocumentedValues() {
        assertEquals(1.221f, ScaleCompensation.jumpMultiplier(0.70f), 0.001f);
        assertEquals(1.561f, ScaleCompensation.jumpMultiplier(0.45f), 0.001f);
        assertEquals(1.0f, ScaleCompensation.jumpMultiplier(1.0f));
        assertEquals(1.0f, ScaleCompensation.jumpMultiplier(1.30f));
        assertEquals(1.0f, ScaleCompensation.jumpMultiplier(0f));
        assertEquals(1.0f, ScaleCompensation.jumpMultiplier(Float.NaN));
    }

    @Test
    void theRemovedServerHandlerRelaunchedShortRacesToAboutTwoBlocks() {
        // 1.7.2's LivingJumpEvent handler ran on the server: handleMovePlayer calls jumpFromGround when a
        // client reports leaving the ground. It divided the server's 0.42 launch by the scale and set
        // hurtMarked, so the server sent that velocity back and overwrote the client's own jump one tick in.
        // Best case, the player climbs one scaled tick at 0.42 and then launches again at 0.42 / scale.
        double dwarf = relaunchedApex(0.70f);
        double sprite = relaunchedApex(0.45f);
        assertTrue(dwarf > 1.9 && dwarf < 2.0, "a 0.70 dwarf's two launches peaked at " + dwarf);
        assertTrue(sprite > 2.5, "a 0.45 Sprite's two launches peaked at " + sprite);
        // Pehkui's falling (1 / motion) then counted the landing 1/scale times longer.
        assertEquals(0, fallDamage(dwarf / 0.70f), "the dwarf's level landing");
        assertEquals(2, fallDamage((dwarf + 1) / 0.70f), "the dwarf's jump down one block");
        assertEquals(3, fallDamage(sprite / 0.45f), "the Sprite's level landing");
        // It boosted the body-only 1.7.0 races by their registry scale too, though Pehkui does not scale their motion.
        float launch = ScaleCompensation.VANILLA_JUMP_POWER;
        double mossOne = launch + ScaleCompensation.jumpApex(launch / (double) 0.70f, 1.0);
        assertTrue(mossOne > 2.7, "a body-only 0.70 race's two launches peaked at " + mossOne);
        // Even applied at the launch itself, a plain inverse overshoots.
        assertTrue(ScaleCompensation.scaledApex(0.70f, 1 / 0.70) > 1.6, "0.70 would have peaked above 1.6 blocks");
        assertTrue(ScaleCompensation.scaledApex(0.45f, 1 / 0.45) > 2.3, "0.45 would have peaked above 2.3 blocks");
    }

    /** The 1.7.2 sequence: one client tick at the vanilla launch, then the server's {@code 0.42 / scale}. */
    private static double relaunchedApex(float scale) {
        float launch = ScaleCompensation.VANILLA_JUMP_POWER;
        return (double) launch * scale + ScaleCompensation.jumpApex(launch / (double) scale, scale);
    }

    @Test
    void theFallCorrectionIsWhatKeepsAStepDownHarmless() {
        for (float scale : new float[]{0.45f, 0.50f, 0.68f, 0.70f}) {
            double stepDown = ScaleCompensation.scaledApex(scale, ScaleCompensation.jumpMultiplier(scale)) + 1.0;
            assertTrue(fallDamage(stepDown / scale) > 0, "uncorrected falling should hurt a jump down one block at " + scale);
            double corrected = pehkuiFalling(scale);
            assertEquals(0, fallDamage(stepDown * corrected), "corrected jump down one block at " + scale);
            assertEquals(0, fallDamage(2.0 * corrected), "corrected two-block drop at " + scale);
            assertEquals(1, fallDamage(4.0 * corrected), "corrected four-block drop at " + scale);
            assertEquals(3, fallDamage(6.0 * corrected), "corrected six-block drop at " + scale);
            assertEquals(7, fallDamage(10.0 * corrected), "corrected ten-block drop at " + scale);
        }
    }

    @Test
    void fallingCancelsExactlyForEveryShrunkenRace() {
        // Float exactness matters at whole-block drops: 4 × 1.0000001 would round up to a second point of damage.
        for (RaceDefinition race : RaceRegistry.allRaces()) {
            if (race.scale() < 1f) {
                assertEquals(1.0f, pehkuiFalling(race.scale()), race.name() + " at " + race.scale());
            }
        }
    }

    /**
     * {@code pehkui:falling} for an otherwise unscaled player, in Pehkui's float steps: the racial modifier runs
     * first (priority 1024), then the motion divisor (512) divides by motion, which is base, which is race_scale.
     */
    private static float pehkuiFalling(float raceScale) {
        float motion = (float) (1.0 * (float) (1.0 * raceScale));
        float falling = (float) (1.0 * ScaleCompensation.fallMultiplier(raceScale));
        return (float) (falling / (double) motion);
    }

    @Test
    void externalMotionKeepsItsProportionalEffect() {
        // The apex is linear in the motion scale, so compensating only the race leaves another mod's base or
        // motion contribution (here 1.1) acting exactly as it would on an unscaled player.
        for (float scale : new float[]{0.45f, 0.70f}) {
            float multiplier = ScaleCompensation.jumpMultiplier(scale);
            double launch = ScaleCompensation.VANILLA_JUMP_POWER * multiplier;
            assertEquals(1.1 * VANILLA_APEX, ScaleCompensation.jumpApex(launch, 1.1 * scale), 0.003, "external 1.1 at " + scale);
        }
    }

    @Test
    void everyRegisteredRaceGetsABoundedMultiplier() {
        for (RaceDefinition race : RaceRegistry.allRaces()) {
            float multiplier = ScaleCompensation.jumpMultiplier(race.scale());
            if (race.scale() >= 1f) {
                assertEquals(1f, multiplier, race.name() + " at " + race.scale() + " must not be boosted");
            } else {
                assertTrue(multiplier > 1f && multiplier <= 1.6f, race.name() + " multiplier " + multiplier);
            }
        }
    }

    @Test
    void jumpBoostAndHoneyStayCloseToTheirVanillaHeights() {
        // Pehkui multiplies the whole getJumpPower(), Jump Boost and the block jump factor included, so a
        // multiplier solved for the plain jump is not exact for other launches: within a centimetre for
        // Jump Boost I and II, two for honey's halved jump.
        float[][] cases = {{1f, JUMP_BOOST_I}, {1f, JUMP_BOOST_II}, {HONEY_JUMP_FACTOR, 0f}};
        for (float[] c : cases) {
            float power = ScaleCompensation.VANILLA_JUMP_POWER * c[0] + c[1];
            double vanilla = ScaleCompensation.jumpApex(power, 1.0);
            for (float scale : new float[]{0.45f, 0.50f, 0.70f, 0.90f}) {
                float multiplier = ScaleCompensation.jumpMultiplier(scale);
                double compensated = ScaleCompensation.jumpApex(power * multiplier, scale);
                assertEquals(vanilla, compensated, 0.025, "factor " + c[0] + " boost " + c[1] + " at scale " + scale);
            }
        }
    }

    @Test
    void fallMultiplierCancelsOnlyShrink() {
        assertEquals(0.70f, ScaleCompensation.fallMultiplier(0.70f));
        assertEquals(0.45f, ScaleCompensation.fallMultiplier(0.45f));
        assertEquals(1f, ScaleCompensation.fallMultiplier(1.0f));
        assertEquals(1f, ScaleCompensation.fallMultiplier(1.30f), "tall races keep Pehkui's native fall accounting");
        assertEquals(1f, ScaleCompensation.fallMultiplier(0f));
        assertEquals(1f, ScaleCompensation.fallMultiplier(Float.NaN));
    }
}
