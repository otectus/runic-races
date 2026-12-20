package com.otectus.runic_races.integration.pehkui;

/**
 * Jump and fall corrections for races whose Pehkui {@code base} scale also scales their motion.
 *
 * <p>Pehkui multiplies every self-moved displacement by {@code pehkui:motion}, which carries
 * {@code pehkui:base} and therefore {@code runic_races:race_scale}, while the launch speed from
 * {@code LivingEntity.getJumpPower()} is only multiplied by {@code pehkui:jump_height}. A race at
 * scale {@code s} therefore peaks at {@code s} times vanilla's 1.25 blocks, and {@code pehkui:falling}
 * (which divides by motion) counts every descent as {@code 1/s} times longer.
 *
 * <p>Pure arithmetic with no Minecraft or Pehkui types, so it is unit-tested without either. The constants
 * mirror Minecraft 1.20.1 and Pehkui 3.8.2 exactly, float literals included.
 */
public final class ScaleCompensation {
    /** {@code LivingEntity.getJumpPower()} with a 1.0 block jump factor and no Jump Boost. */
    public static final float VANILLA_JUMP_POWER = 0.42F;
    /** Default {@code forge:entity_gravity}, subtracted from the vertical velocity every tick. */
    public static final double GRAVITY = 0.08;
    /** Vertical air drag after gravity in {@code LivingEntity.travel}: the float literal {@code 0.98F}, widened. */
    public static final double DRAG = 0.98F;
    /**
     * {@code LivingEntity.aiStep} zeroes velocity components below this. Pehkui re-applies that step for a
     * motion scale below 1 with {@code 0.003 * scale}, from the velocity before vanilla's zeroing.
     */
    public static final double MIN_VELOCITY = 0.003;
    private static final int BISECTION_STEPS = 48;
    private static final int MAX_TICKS = 4096;
    private static final java.util.concurrent.ConcurrentHashMap<Integer, Float> JUMP_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private ScaleCompensation() {}

    /**
     * World-space height of the apex reached from {@code launchVelocity} when every tick's displacement is
     * multiplied by {@code motionScale}: the discrete integration vanilla runs (move by the velocity, then
     * subtract gravity and apply drag), not the continuous v²/2g estimate.
     */
    public static double jumpApex(double launchVelocity, double motionScale) {
        double floor = motionScale < 1.0 ? MIN_VELOCITY * motionScale : MIN_VELOCITY;
        double height = 0.0;
        double velocity = launchVelocity;
        for (int tick = 0; tick < MAX_TICKS && velocity > 0.0; tick++) {
            height += velocity * motionScale;
            velocity = (velocity - GRAVITY) * DRAG;
            if (Math.abs(velocity) < floor) velocity = 0.0;
        }
        return height;
    }

    /** Apex of a race at {@code raceScale} launching with {@code VANILLA_JUMP_POWER × multiplier}, in Pehkui's float arithmetic. */
    public static double scaledApex(float raceScale, double multiplier) {
        float launch = VANILLA_JUMP_POWER * (float) multiplier;
        return jumpApex(launch, raceScale);
    }

    /**
     * Multiplier for {@code pehkui:jump_height} that makes a race at {@code raceScale} (below 1.0) peak at the
     * same world height as an unscaled player. Solved by bisection on {@link #jumpApex}; it lies between the
     * inverse-square-root estimate (height is roughly quadratic in launch speed) and the plain inverse the
     * removed velocity hack used, because drag makes height grow slower than the square of the launch speed:
     * 1.22 at 0.70 and 1.56 at 0.45. The apex is linear in the motion scale, so another mod's {@code base} or
     * {@code motion} contribution keeps its exact proportional effect on top. Returns 1 for 1.0 scale and
     * taller, and for invalid scales.
     */
    public static float jumpMultiplier(float raceScale) {
        if (!Float.isFinite(raceScale) || !(raceScale > 0.0f) || raceScale >= 1.0f) return 1.0f;
        int key = Float.floatToIntBits(raceScale);
        Float cached = JUMP_CACHE.get(key);
        if (cached != null) return cached;
        double target = jumpApex(VANILLA_JUMP_POWER, 1.0);
        double low = 1.0, high = 1.0 / raceScale;
        for (int i = 0; i < BISECTION_STEPS; i++) {
            double mid = (low + high) / 2.0;
            if (scaledApex(raceScale, mid) < target) low = mid; else high = mid;
        }
        float solved = (float) high;
        if (JUMP_CACHE.size() < 256) {
            JUMP_CACHE.putIfAbsent(key, solved);
        }
        return solved;
    }

    /**
     * Multiplier for {@code pehkui:falling} that cancels the {@code 1/raceScale} a shrunken race's motion
     * contributes to it, so a descent counts its true length again. Growth is left alone: Pehkui's shorter
     * fall accounting for tall races is unchanged. Returns 1 for invalid scales.
     */
    public static float fallMultiplier(float raceScale) {
        return raceScale > 0.0f && raceScale < 1.0f ? raceScale : 1.0f;
    }
}
