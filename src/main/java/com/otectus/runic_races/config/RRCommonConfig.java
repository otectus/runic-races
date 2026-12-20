package com.otectus.runic_races.config;

import net.minecraftforge.common.ForgeConfigSpec;

public class RRCommonConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue DEBUG_LOGGING;
    public static final ForgeConfigSpec.BooleanValue DISABLE_DEFAULT_ORIGIN_LAYER;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("General settings").push("general");
        DEBUG_LOGGING = builder
                .comment("Enable debug logging for race power application")
                .define("debugLogging", false);
        builder.pop();

        builder.comment("Origins layer compatibility").push("origins");
        DISABLE_DEFAULT_ORIGIN_LAYER = builder
                .comment("When true (default), the built-in runic_races_clean_two_layer datapack is marked required,",
                        "hiding the vanilla origins:origin layer so players only see the Runic Races Heritage and Race screens.",
                        "Origin add-ons that register into the default layer will be hidden, and a server-start warning names them.",
                        "Set false to let other Origins mods coexist (and for existing worlds, after setting false, run",
                        "/datapack disable \"runic_races_clean_two_layer\"). To add custom races into Runic Races families,",
                        "see examples/datapacks/runic_races_extra_races/ and docs/PACK_AUTHORS.md.")
                .define("disableDefaultOriginLayer", true);
        builder.pop();

        SPEC = builder.build();
    }
}
