package com.otectus.runic_races.integration.pehkui;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.ability.AbilityKind;
import com.otectus.runic_races.config.RRServerConfig;
import com.otectus.runic_races.event.RacialEventHandler;
import com.otectus.runic_races.integration.ModIntegration;
import com.otectus.runic_races.race.RaceDefinition;
import com.otectus.runic_races.race.RaceRegistry;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import virtuoel.pehkui.api.PehkuiConfig;
import virtuoel.pehkui.api.ScaleData;
import virtuoel.pehkui.api.ScaleOperations;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;
import virtuoel.pehkui.api.TypedScaleModifier;

/**
 * Optional body scaling; existing races retain BASE behavior, additions change geometry without racial reach.
 */
public class PehkuiIntegration implements ModIntegration {
    private static final float SCALE_EPSILON = 0.001f;
    private static final int RESIZE_PROTECTION_TICKS = 40;
    public static final String RESIZE_PENDING = "runic_races:resize_pending";
    private static ScaleType RACE_SCALE_TYPE;
    private static ScaleType EXPANSION_SIZE_TYPE;
    private static ScaleType RACE_JUMP_TYPE;
    private static boolean registrationAttempted = false;
    private static volatile boolean ready = false;
    private static volatile boolean mutatedRegistries = false;

    @Override
    public void init() {
        registerScaleTypes();
        if (!ready) {
            throw new IllegalStateException("Pehkui scale types are not available (version=" + pehkuiVersion() + ")");
        }
        // Precompute jump compensation multipliers for all registered scales once.
        for (RaceDefinition race : RaceRegistry.allRaces()) {
            ScaleCompensation.jumpMultiplier(race.scale());
        }
    }

    public static boolean isReady() {
        return ready;
    }

    private static String pehkuiVersion() {
        return ModList.get().getModContainerById("pehkui")
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("unknown");
    }

    /**
     * Preflight every Pehkui API member before mutating any registry so an incompatible Pehkui
     * build cannot leave half-registered scale types or modifiers.
     */
    private static void preflightApi() throws ReflectiveOperationException {
        ScaleType.Builder.class.getMethod("create");
        ScaleType.Builder.class.getMethod("defaultBaseScale", float.class);
        ScaleType.Builder.class.getMethod("build");
        ScaleRegistries.class.getField("SCALE_TYPES");
        ScaleRegistries.class.getField("SCALE_MODIFIERS");
        ScaleTypes.class.getField("BASE");
        ScaleTypes.class.getField("WIDTH");
        ScaleTypes.class.getField("HEIGHT");
        ScaleTypes.class.getField("FALLING");
        ScaleTypes.class.getField("JUMP_HEIGHT");
        ScaleOperations.class.getField("MULTIPLY");
        if (ScaleTypes.BASE == null || ScaleTypes.WIDTH == null || ScaleTypes.HEIGHT == null
                || ScaleTypes.FALLING == null || ScaleTypes.JUMP_HEIGHT == null) {
            throw new IllegalStateException("Pehkui ScaleTypes not initialized");
        }
    }

    /** Registry and dimension callbacks must exist on remote clients before scale packets arrive. */
    public static synchronized void registerScaleTypes() {
        if (ready) return;
        if (registrationAttempted) {
            if (mutatedRegistries) {
                throw new IllegalStateException("Refusing to retry partially registered Pehkui scale graph (pehkui="
                        + pehkuiVersion() + ")");
            }
            return;
        }
        registrationAttempted = true;

        try {
            preflightApi();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            RunicRacesMod.LOGGER.error(
                    "[RunicRaces] Pehkui preflight failed for version {} — racial scaling disabled cleanly without mutating registries",
                    pehkuiVersion(), e);
            return;
        }

        try {
            mutatedRegistries = true;
            // Register a custom ScaleType so racial scaling doesn't clobber BASE
            RACE_SCALE_TYPE = ScaleType.Builder.create()
                    .defaultBaseScale(1.0f)
                    .build();
            ScaleRegistries.register(ScaleRegistries.SCALE_TYPES, id("race_scale"), RACE_SCALE_TYPE);

            // Link our type into BASE via a multiplicative modifier
            TypedScaleModifier raceModifier = new TypedScaleModifier(() -> RACE_SCALE_TYPE, ScaleOperations.MULTIPLY);
            ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS, id("race_scale_modifier"), raceModifier);
            ScaleTypes.BASE.getDefaultBaseValueModifiers().add(raceModifier);

            TypedScaleModifier fallModifier = new TypedScaleModifier(() -> RACE_SCALE_TYPE,
                    (falling, race) -> falling * ScaleCompensation.fallMultiplier((float) race), 1024.0F);
            ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS, id("race_fall_modifier"), fallModifier);
            ScaleTypes.FALLING.getDefaultBaseValueModifiers().add(fallModifier);

            RACE_SCALE_TYPE.getScaleChangedEvent().add(data -> {
                if (data.getEntity() == null) return;
                ScaleTypes.BASE.getScaleData(data.getEntity()).onUpdate();
                ScaleTypes.FALLING.getScaleData(data.getEntity()).onUpdate();
            });

            // Expansion size changes geometry only.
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

            RACE_JUMP_TYPE = ScaleType.Builder.create().defaultBaseScale(1.0f).build();
            ScaleRegistries.register(ScaleRegistries.SCALE_TYPES, id("race_jump"), RACE_JUMP_TYPE);
            TypedScaleModifier jumpModifier = new TypedScaleModifier(() -> RACE_JUMP_TYPE,
                    (jump, compensation) -> compensation == 1.0 || !motionIsScaled() ? jump : jump * compensation);
            ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS, id("race_jump_modifier"), jumpModifier);
            ScaleTypes.JUMP_HEIGHT.getDefaultBaseValueModifiers().add(jumpModifier);
            RACE_JUMP_TYPE.getScaleChangedEvent().add(data -> {
                if (data.getEntity() != null) ScaleTypes.JUMP_HEIGHT.getScaleData(data.getEntity()).onUpdate();
            });

            ready = true;
            RunicRacesMod.LOGGER.info("[RunicRaces] Pehkui integration initialized (version {}) — {} race scales ready",
                    pehkuiVersion(), RaceRegistry.raceCount());
        } catch (Exception | LinkageError e) {
            ready = false;
            throw new IllegalStateException("Pehkui scale registration failed mid-mutation for version "
                    + pehkuiVersion() + "; aborting to avoid inconsistent client/server registries", e);
        }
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
        if (!ready) return;
        sync(player, RRServerConfig.PEHKUI_INTEGRATION.get(), RRServerConfig.SMALL_RACE_JUMP_COMPENSATION.get());
    }

    public void sync(ServerPlayer player, boolean integrationEnabled, boolean jumpCompensation) {
        if (!ready) return;
        String race = RaceHelper.getRaceName(player).orElse(null);
        float scale = (race == null || !integrationEnabled) ? 1.0f : RaceHelper.getRaceScale(race);

        try {
            ScaleData scaleData = RACE_SCALE_TYPE.getScaleData(player);
            ScaleData bodyData = EXPANSION_SIZE_TYPE.getScaleData(player);
            boolean expansion = race != null && integrationEnabled && AbilityKind.forRace(race).isPresent();
            applyBodySize(player, race, scale, scaleData, bodyData, expansion ? 1.0f : scale, expansion ? scale : 1.0f);
            applyJumpCompensation(player, scaleData.getBaseScale(), jumpCompensation);
        } catch (Exception e) {
            RunicRacesMod.LOGGER.error("[RunicRaces] Failed to set Pehkui scale for {}: {}",
                    player.getName().getString(), e.getMessage());
        }
    }

    private static void applyBodySize(ServerPlayer player, String race, float scale, ScaleData scaleData,
                                      ScaleData bodyData, float baseTarget, float bodyTarget) {
        float oldBase = scaleData.getBaseScale();
        float oldBody = bodyData.getBaseScale();
        float currentScale = oldBase * oldBody;
        if (Math.abs(oldBase - baseTarget) <= SCALE_EPSILON && Math.abs(oldBody - bodyTarget) <= SCALE_EPSILON) {
            player.getPersistentData().remove(RESIZE_PENDING);
            return;
        }

        EntityDimensions previousDimensions = player.getDimensions(player.getPose());
        EntityDimensions standingDimensions = player.getDimensions(Pose.STANDING);
        boolean growing = scale > currentScale + SCALE_EPSILON;

        Vec3 previousPosition = player.position();
        if (growing) {
            float ratio = scale / Math.max(0.05f, currentScale);
            // Check both the current pose and eventual standing dimensions (e.g. crawling/swimming/mounted)
            // so growing under a low roof waits until open space is reached.
            float checkWidth = Math.max(previousDimensions.width, standingDimensions.width) * ratio;
            float checkHeight = Math.max(previousDimensions.height, standingDimensions.height) * ratio;
            AABB destination = EntityDimensions.scalable(checkWidth, checkHeight).makeBoundingBox(previousPosition);
            if (!isDestinationClearAndLoaded(player, destination)) {
                if (!player.getPersistentData().getBoolean(RESIZE_PENDING)) {
                    player.displayClientMessage(Component.translatable("message.runic_races.resize_waiting"), true);
                }
                player.getPersistentData().putBoolean(RESIZE_PENDING, true);
                return;
            }
        }

        // Reduce the shrinking component first when swapping between BASE and body channels
        // so the combined scale never momentarily overshoots into walls.
        if (baseTarget < oldBase - SCALE_EPSILON) {
            if (Math.abs(oldBase - baseTarget) > SCALE_EPSILON) scaleData.setScale(baseTarget);
            if (Math.abs(oldBody - bodyTarget) > SCALE_EPSILON) bodyData.setScale(bodyTarget);
        } else {
            if (Math.abs(oldBody - bodyTarget) > SCALE_EPSILON) bodyData.setScale(bodyTarget);
            if (Math.abs(oldBase - baseTarget) > SCALE_EPSILON) scaleData.setScale(baseTarget);
        }

        player.setPos(previousPosition.x, previousPosition.y, previousPosition.z);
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

    private static boolean isDestinationClearAndLoaded(ServerPlayer player, AABB destination) {
        if (!player.level().getWorldBorder().isWithinBounds(destination)
                || destination.minY < player.level().getMinBuildHeight()
                || destination.maxY > player.level().getMaxBuildHeight()) {
            return false;
        }
        AABB check = destination.deflate(1.0e-7);
        BlockPos min = BlockPos.containing(check.minX, check.minY, check.minZ);
        BlockPos max = BlockPos.containing(check.maxX, check.maxY, check.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!player.level().hasChunkAt(pos)) return false;
        }
        return player.level().noCollision(player, check);
    }

    private static void applyJumpCompensation(ServerPlayer player, float appliedRaceScale, boolean compensate) {
        float target = compensate ? ScaleCompensation.jumpMultiplier(appliedRaceScale) : 1.0f;
        ScaleData jumpData = RACE_JUMP_TYPE.getScaleData(player);
        if (Math.abs(jumpData.getBaseScale() - target) <= SCALE_EPSILON) return;
        jumpData.setScale(target);
        RunicRacesMod.debug("[RunicRaces] Set Pehkui jump compensation for {} to {} (applied race scale {})",
                player.getName().getString(), target, appliedRaceScale);
    }

    private static boolean motionIsScaled() {
        try {
            return PehkuiConfig.COMMON.scaledMotion.get();
        } catch (RuntimeException e) {
            return true;
        }
    }
}
