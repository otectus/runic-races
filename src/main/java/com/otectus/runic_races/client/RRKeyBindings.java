package com.otectus.runic_races.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.apace100.origins.OriginsClient;
import net.minecraft.client.KeyMapping;

/**
 * Dedicated Runic Races keybinds and shared access to Origins' primary-active mapping (RR-016).
 */
public final class RRKeyBindings {

    public static final String CATEGORY = "key.categories.runic_races";

    public static final KeyMapping FLAP = new KeyMapping(
            "key.runic_races.flap",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY
    );

    public static final KeyMapping CANCEL_GLIDE = new KeyMapping(
            "key.runic_races.cancel_glide",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY
    );

    public static boolean flapIsBound() {
        return !FLAP.isUnbound();
    }

    public static boolean cancelIsBound() {
        return !CANCEL_GLIDE.isUnbound();
    }

    /** Shared primary-active key mapping (keyboard or mouse; null/unbound when unassigned). */
    public static KeyMapping primaryActiveKey() {
        KeyMapping key = OriginsClient.usePrimaryActivePowerKeybind;
        return (key == null || key.isUnbound()) ? null : key;
    }

    private RRKeyBindings() {}
}
