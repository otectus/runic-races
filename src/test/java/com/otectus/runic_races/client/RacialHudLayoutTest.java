package com.otectus.runic_races.client;

import com.otectus.runic_races.config.RRClientConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies RR-014 HUD geometry, ceiling seconds formatting, and legacy readySound config migration.
 */
class RacialHudLayoutTest {

    @Test
    void ceilingSecondsFormattingMatchesContract() {
        assertEquals(0, RacialHudLayout.displaySeconds(0));
        assertEquals(0, RacialHudLayout.displaySeconds(-5));
        assertEquals(1, RacialHudLayout.displaySeconds(1));
        assertEquals(1, RacialHudLayout.displaySeconds(19));
        assertEquals(1, RacialHudLayout.displaySeconds(20));
        assertEquals(2, RacialHudLayout.displaySeconds(21));
        assertEquals(2, RacialHudLayout.displaySeconds(40));
        assertEquals(3, RacialHudLayout.displaySeconds(41));
    }

    @Test
    void noIntersectionAcrossAllAnchorsScalesRowsAndViewports() {
        int[][] viewports = {{320, 240}, {427, 240}, {640, 360}, {960, 540}, {1280, 720}};
        float[] scales = {0.5f, 1.0f, 1.5f, 2.0f};
        int[] rowHeights = {18, 40, 62}; // 1 row, 2 rows, 2 rows + status lines
        int[] offsets = {-40, 0, 40};

        for (RRClientConfig.HudAnchor anchor : RRClientConfig.HudAnchor.values()) {
            for (int[] vp : viewports) {
                for (float scale : scales) {
                    for (int cdH : rowHeights) {
                        for (int ox : offsets) {
                            RacialHudLayout.CompositePlacement p = RacialHudLayout.compute(
                                    anchor, vp[0], vp[1], scale, ox, ox,
                                    new RacialHudLayout.SafeInsets(4, 4, 4, 4),
                                    90, cdH, true, 54, 12, 11);

                            // Screen-space bounding boxes of cooldown section and state-rune strip.
                            float cdTop = p.originY() + p.cooldownLocalY() * scale;
                            float cdBot = cdTop + cdH * scale;
                            float runeTop = p.originY() + p.runeLocalY() * scale;
                            float runeBot = runeTop + 12 * scale;

                            // Must never intersect and must maintain >= 4 scaled px separation.
                            float verticalGap = cdTop >= runeBot ? (cdTop - runeBot) : (runeTop - cdBot);
                            assertTrue(verticalGap >= 3.99f,
                                    "Overlap or tight gap (" + verticalGap + "px) for anchor=" + anchor
                                            + " vp=" + vp[0] + "x" + vp[1] + " scale=" + scale + " cdH=" + cdH);

                            // Composite origin stays within safe viewport bounds.
                            assertTrue(p.originX() >= RacialHudLayout.EDGE_PADDING + 4,
                                    "Clipped left edge for " + anchor);
                            assertTrue(p.originY() >= RacialHudLayout.EDGE_PADDING + 4,
                                    "Clipped top edge for " + anchor);
                        }
                    }
                }
            }
        }
    }

    @Test
    void legacyReadyGlowOffWithoutReadySoundMigratesSilent() {
        String legacySilent = "[hud]\n\treadyGlow = false\n";
        String legacyLoud = "[hud]\n\treadyGlow = true\n";
        String alreadyExplicit = "[hud]\n\treadyGlow = false\n\treadySound = true\n";

        assertTrue(RRClientConfig.shouldMigrateReadySoundSilent(legacySilent));
        assertFalse(RRClientConfig.shouldMigrateReadySoundSilent(legacyLoud));
        assertFalse(RRClientConfig.shouldMigrateReadySoundSilent(alreadyExplicit));
        assertFalse(RRClientConfig.shouldMigrateReadySoundSilent(""));
    }
}
