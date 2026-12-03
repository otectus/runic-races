package com.otectus.runic_races.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("runic_races")
@PrefixGameTestTemplate(false)
public final class ValidationCommandGameTest {
    @GameTest(templateNamespace = "runic_races", template = "empty")
    public static void validateReadsTheLoadedOriginsRegistry(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var source = server.createCommandSourceStack().withSuppressedOutput();
        int result = server.getCommands().performPrefixedCommand(source, "runicraces validate");
        helper.assertTrue(result == 1, "Validation did not resolve the loaded Origins and Apoli registries");
        helper.succeed();
    }
}
