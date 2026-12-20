package com.otectus.runic_races.client;

import com.otectus.runic_races.config.RRClientConfig;

/**
 * Pure, Minecraft-free HUD layout and cooldown-seconds formatting helper (RR-014).
 *
 * <p>Positions the cooldown block (ability slots + status lines) and the state-rune strip
 * (including pulse/fresh-label extents) as a single composite layout so they never intersect,
 * always maintain at least 4 scaled pixels of separation, stack toward screen center, apply
 * user offsets once, and clamp within the safe viewport region reserving vanilla HUD bars
 * and optional user safe margins.
 */
public final class RacialHudLayout {

    /** Minimum unscaled separation between the cooldown block and state-rune strip (scaled by HUD scale). */
    public static final int SECTION_GAP = 4;
    public static final int EDGE_PADDING = 6;
    /** Vanilla hotbar + health/armor/food/breath/mount band height reserved for ABOVE_HOTBAR. */
    public static final int HOTBAR_RESERVE_BOTTOM = 54;

    public record SafeInsets(int top, int bottom, int left, int right) {
        public static final SafeInsets ZERO = new SafeInsets(0, 0, 0, 0);
    }

    /**
     * Screen-space origin (already offset and clamped) plus unscaled local coordinates inside
     * the pose-scaled HUD space for both the cooldown section and the state-rune section.
     */
    public record CompositePlacement(
            int originX,
            int originY,
            int cooldownLocalX,
            int cooldownLocalY,
            int runeLocalX,
            int runeLocalY,
            boolean labelAboveRunes,
            boolean rightAlignRunes,
            int compositeUnscaledW,
            int compositeUnscaledH,
            int scaledW,
            int scaledH
    ) {}

    private RacialHudLayout() {}

    /**
     * Ceiling seconds display for positive remaining ticks (RR-014 #2):
     * {@code 0 -> 0}, {@code 1..20 -> 1}, {@code 21..40 -> 2}.
     */
    public static int displaySeconds(int ticks) {
        return ticks <= 0 ? 0 : (ticks + 19) / 20;
    }

    /**
     * Computes one unified composite placement for the cooldown block and optional state-rune strip.
     *
     * @param hasRunes      whether at least one state rune is currently active
     * @param cooldownW     unscaled width of the cooldown + status-lines rectangle
     * @param cooldownH     unscaled height of the cooldown + status-lines rectangle
     * @param runeW         unscaled width of the rune strip (0 when {@code !hasRunes})
     * @param runeH         unscaled height of the rune strip (0 when {@code !hasRunes})
     * @param runeLabelH    extra vertical extent reserved for the fading fresh-rune label (0 if none)
     */
    public static CompositePlacement compute(
            RRClientConfig.HudAnchor anchor,
            int screenWidth,
            int screenHeight,
            float scale,
            int offsetX,
            int offsetY,
            SafeInsets extraMargins,
            int cooldownW,
            int cooldownH,
            boolean hasRunes,
            int runeW,
            int runeH,
            int runeLabelH
    ) {
        float safeScale = Math.max(0.5f, scale);
        SafeInsets margins = extraMargins == null ? SafeInsets.ZERO : extraMargins;
        int gap = Math.max(SECTION_GAP, (int) Math.ceil(4.0f / safeScale));

        int effRuneW = hasRunes ? Math.max(0, runeW) : 0;
        int effRuneH = hasRunes ? Math.max(0, runeH) : 0;
        int effLabelH = hasRunes ? Math.max(0, runeLabelH) : 0;

        boolean topAnchored = anchor == RRClientConfig.HudAnchor.TOP_LEFT
                || anchor == RRClientConfig.HudAnchor.TOP_RIGHT;
        boolean rightAligned = anchor == RRClientConfig.HudAnchor.TOP_RIGHT
                || anchor == RRClientConfig.HudAnchor.BOTTOM_RIGHT
                || anchor == RRClientConfig.HudAnchor.ABOVE_HOTBAR;

        int compositeW = Math.max(cooldownW, effRuneW);
        int cooldownLocalX = rightAligned ? Math.max(0, compositeW - cooldownW) : 0;
        int runeLocalX = rightAligned ? Math.max(0, compositeW - effRuneW) : 0;

        int cooldownLocalY;
        int runeLocalY;
        int compositeH;
        boolean labelAboveRunes;

        if (!hasRunes || effRuneH <= 0) {
            cooldownLocalY = 0;
            runeLocalY = 0;
            compositeH = cooldownH;
            labelAboveRunes = !topAnchored;
        } else if (topAnchored) {
            // Stack downward toward screen center: cooldowns on top, gap, runes below, label below runes.
            cooldownLocalY = 0;
            runeLocalY = cooldownH + gap;
            compositeH = runeLocalY + effRuneH + effLabelH;
            labelAboveRunes = false;
        } else {
            // Stack upward toward screen center: label above runes, runes on top, gap, cooldowns below.
            runeLocalY = effLabelH;
            cooldownLocalY = runeLocalY + effRuneH + gap;
            compositeH = cooldownLocalY + cooldownH;
            labelAboveRunes = true;
        }

        int scaledW = (int) Math.ceil(compositeW * safeScale);
        int scaledH = (int) Math.ceil(compositeH * safeScale);

        int safeLeft = EDGE_PADDING + Math.max(0, margins.left());
        int safeRight = Math.max(safeLeft, screenWidth - EDGE_PADDING - Math.max(0, margins.right()));
        int safeTop = EDGE_PADDING + Math.max(0, margins.top());
        int bottomReserve = anchor == RRClientConfig.HudAnchor.ABOVE_HOTBAR
                ? HOTBAR_RESERVE_BOTTOM
                : EDGE_PADDING;
        int safeBottom = Math.max(safeTop, screenHeight - bottomReserve - Math.max(0, margins.bottom()));

        int rawX;
        int rawY;
        switch (anchor) {
            case TOP_LEFT -> {
                rawX = safeLeft;
                rawY = safeTop;
            }
            case TOP_RIGHT -> {
                rawX = safeRight - scaledW;
                rawY = safeTop;
            }
            case BOTTOM_LEFT -> {
                rawX = safeLeft;
                rawY = safeBottom - scaledH;
            }
            case BOTTOM_RIGHT -> {
                rawX = safeRight - scaledW;
                rawY = safeBottom - scaledH;
            }
            default -> { // ABOVE_HOTBAR: right side above hotbar/armor/breath band
                rawX = screenWidth - scaledW - Math.max(10, EDGE_PADDING + Math.max(0, margins.right()));
                rawY = safeBottom - scaledH;
            }
        }

        // Apply user offsets ONCE to the composite block, then clamp inside the safe viewport.
        int maxOriginX = Math.max(safeLeft, safeRight - scaledW);
        int maxOriginY = Math.max(safeTop, safeBottom - scaledH);
        int clampedX = clamp(rawX + offsetX, safeLeft, maxOriginX);
        int clampedY = clamp(rawY + offsetY, safeTop, maxOriginY);

        return new CompositePlacement(
                clampedX, clampedY,
                cooldownLocalX, cooldownLocalY,
                runeLocalX, runeLocalY,
                labelAboveRunes, rightAligned,
                compositeW, compositeH,
                scaledW, scaledH
        );
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
