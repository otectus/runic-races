package com.otectus.runic_races.config;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * Client-only configuration for the Runic Races HUD and presentation layer.
 * Registered via {@code ModConfig.Type.CLIENT} — exists on physical clients only.
 */
public class RRClientConfig {

    public enum HudAnchor {
        ABOVE_HOTBAR,
        TOP_LEFT,
        TOP_RIGHT,
        BOTTOM_LEFT,
        BOTTOM_RIGHT
    }

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue HUD_ENABLED;
    public static final ForgeConfigSpec.EnumValue<HudAnchor> HUD_ANCHOR;
    public static final ForgeConfigSpec.IntValue HUD_OFFSET_X;
    public static final ForgeConfigSpec.IntValue HUD_OFFSET_Y;
    public static final ForgeConfigSpec.IntValue HUD_SAFE_MARGIN_TOP;
    public static final ForgeConfigSpec.IntValue HUD_SAFE_MARGIN_BOTTOM;
    public static final ForgeConfigSpec.IntValue HUD_SAFE_MARGIN_LEFT;
    public static final ForgeConfigSpec.IntValue HUD_SAFE_MARGIN_RIGHT;
    public static final ForgeConfigSpec.DoubleValue HUD_SCALE;
    public static final ForgeConfigSpec.DoubleValue HUD_OPACITY;
    public static final ForgeConfigSpec.BooleanValue HUD_MINIMAL_MODE;
    public static final ForgeConfigSpec.BooleanValue HUD_SHOW_NAMES;
    public static final ForgeConfigSpec.BooleanValue HUD_READY_GLOW;
    public static final ForgeConfigSpec.BooleanValue HUD_READY_SOUND;
    public static final ForgeConfigSpec.BooleanValue AMBIENT_STATE_PARTICLES;
    public static final ForgeConfigSpec.BooleanValue SCREEN_CUES_ENABLED;
    public static final ForgeConfigSpec.BooleanValue STATE_RUNE_PULSE;
    public static final ForgeConfigSpec.DoubleValue AMBIENT_PARTICLE_DENSITY;
    public static final ForgeConfigSpec.BooleanValue WINGS_ENABLED;
    public static final ForgeConfigSpec.BooleanValue WINGS_ON_OTHER_PLAYERS;
    public static final ForgeConfigSpec.BooleanValue WINGS_REDUCED_MOTION;
    public static final ForgeConfigSpec.BooleanValue WINGS_GLIDE_TRAILS;
    public static final ForgeConfigSpec.BooleanValue SIMPLE_CUES;
    public static final ForgeConfigSpec.BooleanValue FOV_EFFECTS_ENABLED;
    public static final ForgeConfigSpec.BooleanValue CAMERA_SHAKE_ENABLED;
    public static final ForgeConfigSpec.DoubleValue SCREEN_CUE_INTENSITY;
    public static final ForgeConfigSpec.BooleanValue HEAVY_EFFECTS_ENABLED;

    private static volatile boolean pendingMigrateReadySoundSilent = false;
    private static final Pattern READY_GLOW_FALSE = Pattern.compile("(?m)^\\s*readyGlow\\s*=\\s*false\\s*(#.*)?$");
    private static final Pattern READY_SOUND_KEY = Pattern.compile("(?m)^\\s*readySound\\s*=");

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("Racial cooldown HUD overlay").push("hud");

        HUD_ENABLED = builder
                .comment("Show the racial cooldown/state HUD at all.")
                .define("enabled", true);

        HUD_ANCHOR = builder
                .comment("Screen anchor the HUD attaches to.",
                        "Values: ABOVE_HOTBAR, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT")
                .defineEnum("anchor", HudAnchor.ABOVE_HOTBAR);

        HUD_OFFSET_X = builder
                .comment("Horizontal offset from the anchor, in pixels.")
                .defineInRange("offsetX", 0, -400, 400);

        HUD_OFFSET_Y = builder
                .comment("Vertical offset from the anchor, in pixels.")
                .defineInRange("offsetY", 0, -400, 400);

        HUD_SAFE_MARGIN_TOP = builder
                .comment("Optional extra safe margin along the top screen edge (in pixels) for mod HUD bars.")
                .defineInRange("safeMarginTop", 0, 0, 200);

        HUD_SAFE_MARGIN_BOTTOM = builder
                .comment("Optional extra safe margin along the bottom screen edge (in pixels) for mod HUD bars.")
                .defineInRange("safeMarginBottom", 0, 0, 200);

        HUD_SAFE_MARGIN_LEFT = builder
                .comment("Optional extra safe margin along the left screen edge (in pixels) for mod HUD bars.")
                .defineInRange("safeMarginLeft", 0, 0, 200);

        HUD_SAFE_MARGIN_RIGHT = builder
                .comment("Optional extra safe margin along the right screen edge (in pixels) for mod HUD bars.")
                .defineInRange("safeMarginRight", 0, 0, 200);

        HUD_SCALE = builder
                .comment("Uniform scale multiplier for the HUD (1.0 = default).")
                .defineInRange("scale", 1.0, 0.5, 3.0);

        HUD_OPACITY = builder
                .comment("Opacity of the HUD (0.0 = invisible, 1.0 = solid).")
                .defineInRange("opacity", 1.0, 0.0, 1.0);

        HUD_MINIMAL_MODE = builder
                .comment("Minimal mode: hide key-hint microtext and ability names while keeping the cooldown clock-wipe mask and remaining seconds.")
                .define("minimalMode", false);

        HUD_SHOW_NAMES = builder
                .comment("Show ability names under icons (learning mode). Ignored when minimalMode is true.")
                .define("showNames", false);

        HUD_READY_GLOW = builder
                .comment("Pulse icon alpha when ready and draw a brief white flash on the cooldown->ready transition (visual only; audio uses hud.readySound).")
                .define("readyGlow", true);

        HUD_READY_SOUND = builder
                .comment("Play the family-pitched ready chime when an ability finishes cooling down (independent of hud.readyGlow).")
                .define("readySound", true);

        builder.pop();

        builder.comment("Ambient state effects").push("ambient");
        AMBIENT_STATE_PARTICLES = builder
                .comment("Spawn subtle ambient particles when passive states are active (home biome, night empowered, etc.).")
                .define("stateParticles", true);
        SCREEN_CUES_ENABLED = builder
                .comment("Render screen-overlay cues (vignettes, freeze-flash) for signature moments.")
                .define("screenCues", true);
        STATE_RUNE_PULSE = builder
                .comment("Briefly pulse a state rune when its flag turns on, drawing the eye to new conditions.")
                .define("stateRunePulse", true);
        AMBIENT_PARTICLE_DENSITY = builder
                .comment("Density multiplier for ambient/cosmetic client particles (0.0 = none, 1.0 = default, 2.0 = double).")
                .defineInRange("particleDensity", 1.0, 0.0, 2.0);
        builder.pop();

        builder.comment("Racial wing rendering").push("wings");
        WINGS_ENABLED = builder
                .comment("Render racial wings at all. Disable if wings conflict with cape/back cosmetics from other mods.")
                .define("enabled", true);
        WINGS_ON_OTHER_PLAYERS = builder
                .comment("Render other players' racial wings (multiplayer). Disable for performance on crowded servers.")
                .define("showOnOtherPlayers", true);
        WINGS_REDUCED_MOTION = builder
                .comment("Reduced motion / accessibility: disables wind buffeting, idle flutter, and walk sway.",
                        "Wings still change pose with player state (fold, glide, flap) but stop micro-animating.")
                .define("reducedMotion", false);
        WINGS_GLIDE_TRAILS = builder
                .comment("Per-race wingtip particle trails while gliding, plus a landing dust puff.",
                        "Density follows ambient.particleDensity.")
                .define("glideTrails", true);
        builder.pop();

        builder.comment("Screen effects and accessibility").push("effects");
        CAMERA_SHAKE_ENABLED = builder
                .comment("Allow signature moments to shake the camera. Disable for motion sensitivity.")
                .define("cameraShake", true);
        SCREEN_CUE_INTENSITY = builder
                .comment("Intensity multiplier for screen-overlay cues, camera shake, and FOV effects (0.0 = off, 1.0 = full).")
                .defineInRange("screenCueIntensity", 1.0, 0.0, 1.0);
        HEAVY_EFFECTS_ENABLED = builder
                .comment("Render the extra client-side flourish on mythic moments (revival spirals, dense signature bursts).",
                        "Core gameplay-readable VFX always render; this only gates the theatrical extras.")
                .define("heavyEffects", true);
        SIMPLE_CUES = builder
                .comment("Draw screen cues as restrained flat edge indicators instead of textured radial",
                        "vignettes / rime / heat-haze overlays or large screen bursts. Accessibility / low-distraction option.")
                .define("simpleCues", false);
        FOV_EFFECTS_ENABLED = builder
                .comment("Allow signature moments to nudge the field of view (breath push-out, impact punch-in).",
                        "Total FOV change is clamped to +/-6% and also scales with screenCueIntensity.")
                .define("fovEffects", true);
        builder.pop();

        SPEC = builder.build();
    }

    /**
     * Pure migration predicate (RR-014): returns true iff an existing config explicitly disabled
     * {@code readyGlow} before {@code readySound} existed, so silence is preserved on upgrade.
     */
    public static boolean shouldMigrateReadySoundSilent(String rawToml) {
        if (rawToml == null || rawToml.isEmpty()) return false;
        return READY_GLOW_FALSE.matcher(rawToml).find() && !READY_SOUND_KEY.matcher(rawToml).find();
    }

    /**
     * Inspects an existing client config file before Forge corrects/populates defaults so that
     * {@code readyGlow = false} without {@code readySound} migrates to {@code readySound = false}.
     */
    public static void detectLegacyReadySoundSilent(Path configDir) {
        if (configDir == null) return;
        Path file = configDir.resolve("runic_races").resolve("runic_races-client.toml");
        if (!Files.isRegularFile(file)) return;
        try {
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            pendingMigrateReadySoundSilent = shouldMigrateReadySoundSilent(raw);
        } catch (Exception ignored) {
            pendingMigrateReadySoundSilent = false;
        }
    }

    /** Applies the one-time legacy readySound migration once Forge loads the client config. */
    public static void applyPendingMigration(ModConfig config) {
        if (config == null || config.getSpec() != SPEC) return;
        if (pendingMigrateReadySoundSilent) {
            pendingMigrateReadySoundSilent = false;
            HUD_READY_SOUND.set(false);
            HUD_READY_SOUND.save();
        }
    }

    private RRClientConfig() {}
}
