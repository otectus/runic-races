package com.otectus.runic_races.presentation;

import java.util.Locale;

/**
 * Family-specific HUD accent colors. Used by the cooldown overlay to tint
 * icon frames and by the state-rune overlay to color active state glyphs.
 *
 * Palette chosen to match the existing command-layer conventions:
 * Human gold, Elven magenta, Dwarven slate, Bestial green, Faeborne teal,
 * Undead purple, Draconic red, Orcish burnt war-ochre, Goblinoid brass-lime.
 *
 * NOTE: each constant name must equal the family id upper-cased — {@link #forFamily}
 * resolves via {@code valueOf(family.toUpperCase())}.
 */
public enum FamilyAccent {
    HUMAN(0xFFD4A235, 0xFF7A5E1A, 1.0f),
    ELVEN(0xFFD966D9, 0xFF6A2D6A, 1.15f),
    DWARVEN(0xFF8899AA, 0xFF364450, 0.8f),
    BESTIAL(0xFF66C266, 0xFF26612A, 0.95f),
    FAEBORNE(0xFF55E0C0, 0xFF1E5A4C, 1.25f),
    UNDEAD(0xFF9B59D9, 0xFF3F1E6A, 0.7f),
    DRACONIC(0xFFD94A2B, 0xFF6A1F10, 0.85f),
    ORCISH(0xFFD87A2E, 0xFF633210, 0.78f),
    GOBLINOID(0xFFA8CF38, 0xFF475914, 1.20f),
    UNKNOWN(0xFFCCCCCC, 0xFF555555, 1.0f);

    private final int accentColor;
    private final int frameShadow;
    private final float readyPitch;

    FamilyAccent(int accentColor, int frameShadow, float readyPitch) {
        this.accentColor = accentColor;
        this.frameShadow = frameShadow;
        this.readyPitch = readyPitch;
    }

    /**
     * Pitch multiplier for the ability-ready HUD ding, so each family's ding is
     * subtly recognizable (fae high and bright, undead low and hollow).
     */
    public float readyPitch() {
        return readyPitch;
    }

    /** Fully-opaque ARGB accent color. */
    public int accent() {
        return accentColor;
    }

    /** Darker variant for frame shadows / pressed states. */
    public int shadow() {
        return frameShadow;
    }

    /** Accent with the given alpha channel (0-255) applied. */
    public int withAlpha(int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        return (clamped << 24) | (accentColor & 0x00FFFFFF);
    }

    public static FamilyAccent forFamily(String family) {
        if (family == null) return UNKNOWN;
        try {
            return valueOf(family.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return UNKNOWN;
        }
    }
}
