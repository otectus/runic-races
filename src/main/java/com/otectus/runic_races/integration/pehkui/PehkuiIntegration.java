package com.otectus.runic_races.integration.pehkui;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.ability.AbilityKind;
import com.otectus.runic_races.config.RRServerConfig;
import com.otectus.runic_races.event.RacialEventHandler;
import com.otectus.runic_races.integration.ModIntegration;
import com.otectus.runic_races.race.RaceRegistry;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import virtuoel.pehkui.api.PehkuiConfig;
import virtuoel.pehkui.api.ScaleData;
import virtuoel.pehkui.api.ScaleOperations;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;
import virtuoel.pehkui.api.TypedScaleModifier;

/**
 * Optional body scaling; existing races retain BASE behavior, additions change geometry without racial reach.
 *
 * <p>Everything here rides on Pehkui's own synchronized scale data, so the client and the server evaluate the
 * same numbers and no velocity packet is ever forced for a jump:
 * <ul>
 *   <li>{@code runic_races:race_scale} multiplies {@code pehkui:base} (the original roster: size, reach, motion);</li>
 *   <li>{@code runic_races:race_body_size} multiplies {@code pehkui:width} and {@code height} only (the 1.7.0 races);</li>
 *   <li>{@code runic_races:race_jump} multiplies {@code pehkui:jump_height}: the launch compensation that keeps a
 *       motion-scaled race's jump at vanilla height ({@link ScaleCompensation#jumpMultiplier}), computed from the
 *       {@code race_scale} actually in effect so a deferred resize keeps a matching jump. Each side applies it
 *       only while its own Pehkui {@code scaledMotion} is on, the same setting that decides whether that side
 *       scales the motion it compensates;</li>
 *   <li>a modifier on {@code pehkui:falling} cancels the {@code 1/race_scale} a shrunken race's motion would
 *       otherwise add to every fall distance ({@link ScaleCompensation#fallMultiplier}).</li>
 * </ul>
 */
public class PehkuiIntegration implements ModIntegration {
    private static final float SCALE_EPSILON = 0.001f;
    private static final int RESIZE_PROTECTION_TICKS = 40;
    private static final String RESIZE_PENDING = "runic_races:resize_pending";
    private static ScaleType RACE_SCALE_TYPE;
    private static ScaleType EXPANSION_SIZE_TYPE;
    private static ScaleType RACE_JUMP_TYPE;

    @Override
    public void init() {
        registerScaleTypes();
    }

    /** Registry and dimension callbacks must exist on remote clients before scale packets arrive. */
    public static synchronized void registerScaleTypes() {
        if (RACE_SCALE_TYPE != null) return;
        // Register a custom ScaleType so racial scaling doesn't clobber BASE
        RACE_SCALE_TYPE = ScaleType.Builder.create()
                .defaultBaseScale(1.0f)
                .build();
        ScaleRegistries.register(ScaleRegistries.SCALE_TYPES, id("race_scale"), RACE_SCALE_TYPE);

        // Link our type into BASE via a multiplicative modifier
        TypedScaleModifier raceModifier = new TypedScaleModifier(() -> RACE_SCALE_TYPE, ScaleOperations.MULTIPLY);
        ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS, id("race_scale_modifier"), raceModifier);
        ScaleTypes.BASE.getDefaultBaseValueModifiers().add(raceModifier);

        // pehkui:falling divides by motion, and motion carries base and therefore race_scale, so a shrunken
        // race counted every descent as 1/scale times longer. Multiplying falling by the shrink again cancels
        // exactly that contribution; external base, motion and falling values still pass through, and races
        // at 1.0 or taller keep Pehkui's native accounting. The priority runs this ahead of Pehkui's motion
        // divisor (512), so the float result is s / s = 1 exactly rather than a rounded 1/s times s.
        TypedScaleModifier fallModifier = new TypedScaleModifier(() -> RACE_SCALE_TYPE,
                (falling, race) -> falling * ScaleCompensation.fallMultiplier((float) race), 1024.0F);
        ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS, id("race_fall_modifier"), fallModifier);
        ScaleTypes.FALLING.getDefaultBaseValueModifiers().add(fallModifier);

        RACE_SCALE_TYPE.getScaleChangedEvent().add(data -> {
            if (data.getEntity() == null) return;
            ScaleTypes.BASE.getScaleData(data.getEntity()).onUpdate();
            ScaleTypes.FALLING.getScaleData(data.getEntity()).onUpdate();
        });

        // Expansion size changes geometry only. BASE also affects reach, motion and other
        // Pehkui mechanics; preserve the old races' established BASE behavior separately.
        EXPANSION_SIZE_TYPE = ScaleType.Builder.create().defaultBaseScale(1.0f).build();
        ScaleRegistries.register(ScaleRegistries.SCALE_TYPES, id("race_body_size"), EXPANSION_SIZE_TYPE);
        TypedScaleModifier body = new TypedScaleModifier(() -> EXPANSION_SIZE_TYPE, ScaleOperations.MULTIPLY);
        ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS, id("race_body_modifier"), body);
        ScaleTypes.WIDTH.getDefaultBaseValueModifiers().add(body);
        ScaleTypes.HEIGHT.getDefaultBaseValueModifiers().add(body);
        EXPANSION_SIZE_TYPE.getScaleChangedEvent().add(data -> {
            if (data.getEntity() == null) return;
            ScaleTypes.WIDTH.getScaleData(data.getEntity()).onUpdate();
            ScaleTypes.HEIGHT.getScaleData(data.getEntity()).onUpdate();
        });

        // Launch compensation rides on Pehkui's own jump_height, which multiplies LivingEntity.getJumpPower()
        // on both sides, so a client predicts exactly the jump the server accounts for. Pehkui's common config
        // is not synchronized and can reload at runtime, so scaledMotion is read live on each side instead of
        // being baked into the synchronized value: a side that does not scale motion never gets the boost.
        RACE_JUMP_TYPE = ScaleType.Builder.create().defaultBaseScale(1.0f).build();
        ScaleRegistries.register(ScaleRegistries.SCALE_TYPES, id("race_jump"), RACE_JUMP_TYPE);
        TypedScaleModifier jumpModifier = new TypedScaleModifier(() -> RACE_JUMP_TYPE,
                (jump, compensation) -> compensation == 1.0 || !motionIsScaled() ? jump : jump * compensation);
        ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS, id("race_jump_modifier"), jumpModifier);
        ScaleTypes.JUMP_HEIGHT.getDefaultBaseValueModifiers().add(jumpModifier);
        RACE_JUMP_TYPE.getScaleChangedEvent().add(data -> {
            if (data.getEntity() != null) ScaleTypes.JUMP_HEIGHT.getScaleData(data.getEntity()).onUpdate();
        });

        RunicRacesMod.LOGGER.info("[RunicRaces] Pehkui integration initialized — custom race_scale type registered with {} race scales",
                RaceRegistry.raceCount());
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(RunicRacesMod.MOD_ID, path);
    }

    @Override
    public String getName() {
        return "Pehkui";
    }

    @Override
    public void syncPlayer(ServerPlayer player) {
        sync(player, RRServerConfig.PEHKUI_INTEGRATION.get(), RRServerConfig.SMALL_RACE_JUMP_COMPENSATION.get());
    }

    /**
     * Applies the owned scales for the player's current race under explicit settings. The adapter runs whether or
     * not the integration is enabled: disabled, it returns every owned value to 1 (and keeps retrying a return to
     * normal size that walls block) instead of freezing the old scale. Both corrections stay paired with the
     * shrink actually applied: while a blocked return keeps a player small, so do the matching jump and fall.
     */
    public void sync(ServerPlayer player, boolean integrationEnabled, boolean jumpCompensation) {
        String race = RaceHelper.getRaceName(player).orElse(null);
        // No race (origin cleared / non-runic origin picked) or integration toggled off
        // mid-session → return the player to baseline instead of freezing the old scale.
        float scale = (race == null || !integrationEnabled) ? 1.0f : RaceHelper.getRaceScale(race);

        try {
            ScaleData scaleData = RACE_SCALE_TYPE.getScaleData(player);
            ScaleData bodyData = EXPANSION_SIZE_TYPE.getScaleData(player);
            boolean expansion = AbilityKind.forRace(race == null ? "" : race).isPresent();
            applyBodySize(player, race, scale, scaleData, bodyData, expansion ? 1 : scale, expansion ? scale : 1);
            // The launch compensation follows the race_scale actually in effect: a deferred resize keeps the
            // old one, and with it the jump that matches the body the player still has.
            applyJumpCompensation(player, scaleData.getBaseScale(), jumpCompensation);
        } catch (Exception e) {
            RunicRacesMod.LOGGER.error("[RunicRaces] Failed to set Pehkui scale for {}: {}",
                    player.getName().getString(), e.getMessage());
        }
    }

    /**
     * Sizes the body. Only an actual change resets the fall and arms contact protection; an unchanged or
     * deferred one touches neither.
     */
    private static void applyBodySize(ServerPlayer player, String race, float scale, ScaleData scaleData,
                                      ScaleData bodyData, float baseTarget, float bodyTarget) {
        float oldBase = scaleData.getBaseScale(), oldBody = bodyData.getBaseScale();
        float currentScale = oldBase * oldBody;
        if (Math.abs(oldBase - baseTarget) <= SCALE_EPSILON && Math.abs(oldBody - bodyTarget) <= SCALE_EPSILON) {
            player.getPersistentData().remove(RESIZE_PENDING);
            return;
        }

        EntityDimensions previousDimensions = player.getDimensions(player.getPose());
        boolean growing = scale > currentScale + SCALE_EPSILON;

        Vec3 previousPosition = player.position();
        if (growing) {
            // Check before mutating scale. Refreshing dimensions can move the entity;
            // repeated grow/rollback/teleport attempts used to pin players near walls.
            float ratio = scale / currentScale;
            AABB destination = EntityDimensions.scalable(previousDimensions.width * ratio,
                    previousDimensions.height * ratio).makeBoundingBox(previousPosition);
            if (!player.level().getWorldBorder().isWithinBounds(destination)
                    || destination.minY < player.level().getMinBuildHeight()
                    || destination.maxY > player.level().getMaxBuildHeight()
                    || !player.level().noCollision(player, destination.deflate(1.0e-7))) {
                if (!player.getPersistentData().getBoolean(RESIZE_PENDING))
                    player.displayClientMessage(Component.translatable("message.runic_races.resize_waiting"), true);
                player.getPersistentData().putBoolean(RESIZE_PENDING, true);
                return;
            }
        }
        scaleData.setScale(baseTarget);
        bodyData.setScale(bodyTarget);
        // Keep the feet fixed after the automatic dimension callbacks. The full
        // destination was checked above; no relocation search may cross a wall.
        player.setPos(previousPosition.x, previousPosition.y, previousPosition.z);
        player.fallDistance = 0.0f;
        player.getPersistentData().remove(RESIZE_PENDING);
        RacialEventHandler.markResizeProtection(player, RESIZE_PROTECTION_TICKS);

        EntityDimensions currentDimensions = player.getDimensions(player.getPose());
        RunicRacesMod.debug(
                "[RunicRaces] Set Pehkui scale for {} ({}) from {} to {} ({}x{} -> {}x{})",
                player.getName().getString(),
                race == null ? "<no race>" : race,
                currentScale,
                scale,
                previousDimensions.width,
                previousDimensions.height,
                currentDimensions.width,
                currentDimensions.height
        );
    }

    private static void applyJumpCompensation(ServerPlayer player, float appliedRaceScale, boolean compensate) {
        float target = compensate ? ScaleCompensation.jumpMultiplier(appliedRaceScale) : 1.0f;
        ScaleData jumpData = RACE_JUMP_TYPE.getScaleData(player);
        if (Math.abs(jumpData.getBaseScale() - target) <= SCALE_EPSILON) return;
        // Pehkui synchronizes the new value itself. A launch change is not a resize: no fall reset, no protection.
        jumpData.setScale(target);
        RunicRacesMod.debug("[RunicRaces] Set Pehkui jump compensation for {} to {} (applied race scale {})",
                player.getName().getString(), target, appliedRaceScale);
    }

    /**
     * This side's Pehkui {@code scaledMotion} common setting; with motion unscaled there is nothing to compensate.
     * An unreadable config falls back to Pehkui's default, on.
     */
    private static boolean motionIsScaled() {
        try {
            return PehkuiConfig.COMMON.scaledMotion.get();
        } catch (RuntimeException e) {
            return true;
        }
    }
}
