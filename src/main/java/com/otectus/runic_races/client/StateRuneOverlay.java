package com.otectus.runic_races.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.client.state.ClientRaceState;
import com.otectus.runic_races.common.state.RaceStateFlags;
import com.otectus.runic_races.config.RRClientConfig;
import com.otectus.runic_races.presentation.FamilyAccent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * State-rune strip component rendered inside the unified {@link RacialCooldownOverlay}
 * composite layout (RR-014). Displays one 12×12 glyph per active {@link RaceStateFlags} bit
 * with race-specific effect tooltips (RR-013), cached active rune lists (RR-027), full opacity
 * scaling, and deterministic reset on world/race/logout transitions (RR-015).
 */
public final class StateRuneOverlay {

    public static final int RUNE_SIZE = 12;
    public static final int RUNE_GAP = 2;

    // Rune-pulse animation: brief grow-and-shrink when a flag first turns on.
    private static final int PULSE_TICKS = 6;
    private static final float PULSE_MAX_SCALE = 0.4f;
    private static final long PULSE_SENTINEL = Long.MIN_VALUE;

    // Fade-in/out label shown when a rune first lights.
    private static final int LABEL_TICKS = 50;
    private static final int LABEL_FADE_IN = 5;
    private static final int LABEL_FADE_OUT = 12;

    private static final Map<RaceStateFlags, ResourceLocation> RUNE_TEXTURES =
            new EnumMap<>(RaceStateFlags.class);

    static {
        for (RaceStateFlags flag : RaceStateFlags.values()) {
            RUNE_TEXTURES.put(flag, new ResourceLocation(
                    RunicRacesMod.MOD_ID,
                    "textures/gui/rune/" + flag.name().toLowerCase(Locale.ROOT) + ".png"));
        }
    }

    private record RuneDef(RaceStateFlags flag, int color, String defaultTooltipKey) {}

    private static final List<RuneDef> DEFS = List.of(
            new RuneDef(RaceStateFlags.BIOME_HOME,         0xFF66C266, "tooltip.runic_races.state.home_biome"),
            new RuneDef(RaceStateFlags.BIOME_HOSTILE,      0xFFD94A2B, "tooltip.runic_races.state.hostile_biome"),
            new RuneDef(RaceStateFlags.NIGHT_EMPOWERED,    0xFF9B59D9, "tooltip.runic_races.state.night_empowered"),
            new RuneDef(RaceStateFlags.TIGHT_SPACE,        0xFF8899AA, "tooltip.runic_races.state.tight_space"),
            new RuneDef(RaceStateFlags.SUNLIGHT_BURNING,   0xFFFFCC33, "tooltip.runic_races.state.sunlight_burn"),
            new RuneDef(RaceStateFlags.FIRE_VULNERABLE,    0xFFFF7733, "tooltip.runic_races.state.fire_vulnerable"),
            new RuneDef(RaceStateFlags.ADAPTATION_ACTIVE,  0xFFD4A235, "tooltip.runic_races.state.adapting"),
            new RuneDef(RaceStateFlags.OPEN_SKY,           0xFF6688CC, "tooltip.runic_races.state.open_sky"),
            new RuneDef(RaceStateFlags.SUBMERGED_WEAK,     0xFF3399DD, "tooltip.runic_races.state.submerged_weak"),
            new RuneDef(RaceStateFlags.DRY_SLUGGISH,       0xFFC2A366, "tooltip.runic_races.state.dry_sluggish"),
            new RuneDef(RaceStateFlags.RAVENOUS,           0xFFCC7722, "tooltip.runic_races.state.ravenous"),
            new RuneDef(RaceStateFlags.COLD_IRON_GRIP,     0xFFAAB6C2, "tooltip.runic_races.state.cold_iron")
    );

    public record ActiveRune(RaceStateFlags flag, int color, Component label) {}

    public record MeasuredRunes(List<ActiveRune> runes, int stripWidth, int stripHeight,
                                ActiveRune freshest, float freshestAlpha, int labelHeight, int totalWidth) {
        public static final MeasuredRunes EMPTY = new MeasuredRunes(List.of(), 0, 0, null, 0f, 0, 0);
        public boolean isEmpty() { return runes.isEmpty(); }
    }

    private static final StateRuneOverlay SHARED = new StateRuneOverlay();

    private int lastFlags = 0;
    private final long[] pulseStart = new long[RaceStateFlags.values().length];

    // Cached active rune list keyed by (flags, race, locale) (RR-027).
    private int cachedFlags = -1;
    private String cachedRace = "";
    private String cachedLocale = "";
    private List<ActiveRune> cachedActive = List.of();

    public StateRuneOverlay() {
        Arrays.fill(pulseStart, PULSE_SENTINEL);
    }

    public static StateRuneOverlay shared() {
        return SHARED;
    }

    /** Clears all transient pulse timers and cached rune entries (RR-015). */
    public static void resetAll() {
        SHARED.reset();
    }

    /** Invalidates cached translated labels on client resource/language reload (RR-015). */
    public static void invalidateCache() {
        SHARED.cachedFlags = -1;
        SHARED.cachedLocale = "";
        SHARED.cachedActive = List.of();
    }

    public void reset() {
        lastFlags = 0;
        Arrays.fill(pulseStart, PULSE_SENTINEL);
        cachedFlags = -1;
        cachedRace = "";
        cachedLocale = "";
        cachedActive = List.of();
    }

    /** Resolves race-specific tooltip keys for flags shared across distinct mechanics (RR-013). */
    public static String tooltipKeyFor(RaceStateFlags flag, String raceName) {
        if (flag == RaceStateFlags.SUBMERGED_WEAK && raceName != null) {
            return switch (raceName) {
                case "ashmaw" -> "tooltip.runic_races.state.submerged_weak.ashmaw";
                case "forge_one" -> "tooltip.runic_races.state.submerged_weak.forge_one";
                case "volt_drake" -> "tooltip.runic_races.state.submerged_weak.volt_drake";
                default -> "tooltip.runic_races.state.submerged_weak";
            };
        }
        if (flag == RaceStateFlags.OPEN_SKY && raceName != null) {
            return switch (raceName) {
                case "gloomskulk" -> "tooltip.runic_races.state.open_sky.gloomskulk";
                case "volt_drake" -> "tooltip.runic_races.state.open_sky.volt_drake";
                default -> "tooltip.runic_races.state.open_sky";
            };
        }
        for (RuneDef def : DEFS) {
            if (def.flag() == flag) return def.defaultTooltipKey();
        }
        return "tooltip.runic_races.state.home_biome";
    }

    /**
     * Advances pulse timers and measures the active rune strip + optional fresh-rune label.
     * Always called before layout so the unified composite layout reserves exact space.
     */
    public MeasuredRunes measure(Font font, String raceName, long gameTime, float partialTick) {
        int flags = ClientRaceState.get();
        boolean pulseEnabled = RRClientConfig.STATE_RUNE_PULSE.get();
        if (pulseEnabled && flags != lastFlags) {
            for (RaceStateFlags f : RaceStateFlags.values()) {
                if (f.isSet(flags) && !f.isSet(lastFlags)) {
                    pulseStart[f.ordinal()] = gameTime;
                } else if (!f.isSet(flags)) {
                    pulseStart[f.ordinal()] = PULSE_SENTINEL;
                }
            }
        } else if (!pulseEnabled) {
            Arrays.fill(pulseStart, PULSE_SENTINEL);
        }
        lastFlags = flags;

        if (flags == 0) {
            cachedFlags = 0;
            cachedActive = List.of();
            return MeasuredRunes.EMPTY;
        }

        String raceKey = raceName == null ? "" : raceName;
        String locale = Minecraft.getInstance().getLanguageManager().getSelected();
        if (flags != cachedFlags || !raceKey.equals(cachedRace) || !locale.equals(cachedLocale)) {
            List<ActiveRune> built = new ArrayList<>(4);
            for (RuneDef def : DEFS) {
                if (def.flag().isSet(flags)) {
                    built.add(new ActiveRune(def.flag(), def.color(),
                            Component.translatable(tooltipKeyFor(def.flag(), raceKey))));
                }
            }
            cachedFlags = flags;
            cachedRace = raceKey;
            cachedLocale = locale;
            cachedActive = built.isEmpty() ? List.of() : List.copyOf(built);
        }

        if (cachedActive.isEmpty()) return MeasuredRunes.EMPTY;

        int stripWidth = cachedActive.size() * (RUNE_SIZE + RUNE_GAP) - RUNE_GAP;
        ActiveRune freshest = null;
        float freshestAlpha = 0f;
        int labelHeight = 0;
        int totalWidth = stripWidth;

        if (pulseEnabled) {
            long freshestStart = Long.MIN_VALUE;
            for (ActiveRune rune : cachedActive) {
                long start = pulseStart[rune.flag().ordinal()];
                if (start == PULSE_SENTINEL) continue;
                float age = (gameTime - start) + partialTick;
                if (age >= 0 && age < LABEL_TICKS && start > freshestStart) {
                    freshest = rune;
                    freshestStart = start;
                }
            }
            if (freshest != null) {
                float age = (gameTime - freshestStart) + partialTick;
                float alpha;
                if (age < LABEL_FADE_IN) {
                    alpha = age / LABEL_FADE_IN;
                } else if (age > LABEL_TICKS - LABEL_FADE_OUT) {
                    alpha = (LABEL_TICKS - age) / LABEL_FADE_OUT;
                } else {
                    alpha = 1.0f;
                }
                if (alpha >= 0.1f) {
                    freshestAlpha = alpha;
                    labelHeight = font.lineHeight + 2;
                    totalWidth = Math.max(stripWidth, font.width(freshest.label()));
                } else {
                    freshest = null;
                }
            }
        }

        return new MeasuredRunes(cachedActive, stripWidth, RUNE_SIZE, freshest, freshestAlpha, labelHeight, totalWidth);
    }

    /** Renders the measured rune strip at {@code (x, y)} inside the already-scaled pose. */
    public void renderMeasured(GuiGraphics graphics, Font font, MeasuredRunes measured,
                               int x, int y, boolean labelAbove, boolean rightAlign,
                               int maxLabelWidth, float opacity, FamilyAccent accent,
                               long gameTime, float partialTick) {
        if (measured.isEmpty() || opacity <= 0.01f) return;
        int alphaByte = Math.max(0, Math.min(255, (int) (opacity * 255))) & 0xFF;
        if (alphaByte <= 4) return;

        int cursorX = x;
        for (ActiveRune rune : measured.runes()) {
            float pulse = pulseScale(rune.flag(), gameTime, partialTick);
            if (pulse != 1.0f) {
                float cx = cursorX + RUNE_SIZE / 2.0f;
                float cy = y + RUNE_SIZE / 2.0f;
                graphics.pose().pushPose();
                graphics.pose().translate(cx, cy, 0);
                graphics.pose().scale(pulse, pulse, 1.0f);
                graphics.pose().translate(-cx, -cy, 0);
                drawRune(graphics, font, cursorX, y, rune, alphaByte, accent);
                graphics.pose().popPose();
            } else {
                drawRune(graphics, font, cursorX, y, rune, alphaByte, accent);
            }
            cursorX += RUNE_SIZE + RUNE_GAP;
        }

        if (measured.freshest() != null && measured.freshestAlpha() >= 0.1f) {
            int labelAlpha = Math.max(0, Math.min(255, (int) (measured.freshestAlpha() * opacity * 255)));
            if (labelAlpha > 4) {
                Component label = measured.freshest().label();
                if (maxLabelWidth > 0 && font.width(label) > maxLabelWidth) {
                    label = Component.literal(font.plainSubstrByWidth(label.getString(), Math.max(16, maxLabelWidth - 6)) + "…");
                }
                int labelW = font.width(label);
                int lx = rightAlign ? (x + measured.stripWidth() - labelW) : x;
                int ly = labelAbove ? (y - font.lineHeight - 2) : (y + RUNE_SIZE + 2);
                int color = (labelAlpha << 24) | (measured.freshest().color() & 0x00FFFFFF);
                graphics.drawString(font, label, lx, ly, color, true);
            }
        }
    }

    private float pulseScale(RaceStateFlags flag, long gameTime, float partialTick) {
        long start = pulseStart[flag.ordinal()];
        if (start == PULSE_SENTINEL) return 1.0f;
        float t = (gameTime - start) + partialTick;
        if (t < 0 || t >= PULSE_TICKS) return 1.0f;
        return 1.0f + PULSE_MAX_SCALE * (float) Math.sin((t / PULSE_TICKS) * Math.PI);
    }

    private void drawRune(GuiGraphics graphics, Font font, int x, int y, ActiveRune rune,
                          int alpha, FamilyAccent accent) {
        int backing = ((alpha * 2 / 3) << 24);
        graphics.fill(x + 1, y + 1, x + RUNE_SIZE - 1, y + RUNE_SIZE - 1, backing);

        int borderColor = accent.withAlpha(alpha);
        graphics.fill(x, y, x + RUNE_SIZE, y + 1, borderColor);
        graphics.fill(x, y + RUNE_SIZE - 1, x + RUNE_SIZE, y + RUNE_SIZE, borderColor);
        graphics.fill(x, y, x + 1, y + RUNE_SIZE, borderColor);
        graphics.fill(x + RUNE_SIZE - 1, y, x + RUNE_SIZE, y + RUNE_SIZE, borderColor);

        int rgb = rune.color();
        RenderSystem.setShaderColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f,
                (rgb & 0xFF) / 255f, alpha / 255f);
        graphics.blit(RUNE_TEXTURES.get(rune.flag()), x + 1, y + 1,
                RUNE_SIZE - 2, RUNE_SIZE - 2, 0f, 0f, 16, 16, 16, 16);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

        if (rune.flag() == RaceStateFlags.ADAPTATION_ACTIVE) {
            int stacks = ClientRaceState.getAdaptationStacks();
            if (stacks > 0) {
                String count = Integer.toString(stacks);
                int gx = x + (RUNE_SIZE - font.width(count)) / 2 + 1;
                int gy = y + 2;
                graphics.drawString(font, count, gx, gy, (alpha << 24) | 0xFFFFFF, false);
            }
        }
    }
}
