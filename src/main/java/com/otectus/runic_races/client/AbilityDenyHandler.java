package com.otectus.runic_races.client;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.client.state.ClientCooldownReader;
import com.otectus.runic_races.registry.ModSounds;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * Client-only "ability not ready" cue using the shared primary-active key mapping (RR-016).
 */
@Mod.EventBusSubscriber(modid = RunicRacesMod.MOD_ID, value = Dist.CLIENT)
public final class AbilityDenyHandler {

    private static final int DEBOUNCE_TICKS = 10;
    private static long lastDenyGameTime = -DEBOUNCE_TICKS;

    private AbilityDenyHandler() {}

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        KeyMapping key = RRKeyBindings.primaryActiveKey();
        if (key != null && key.matches(event.getKey(), event.getScanCode())) {
            onPrimaryActivePressed();
        }
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        KeyMapping key = RRKeyBindings.primaryActiveKey();
        if (key != null && key.matchesMouse(event.getButton())) {
            onPrimaryActivePressed();
        }
    }

    private static void onPrimaryActivePressed() {
        if (ExpansionClient.secondStage()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null || !mc.isWindowActive()) return;

        long gameTime = player.level().getGameTime();
        if (gameTime < lastDenyGameTime + DEBOUNCE_TICKS) return;

        String race = RaceHelper.getRaceName(player).orElse(null);
        if (race == null) return;

        AbilityIconRegistry.getPrimaryActive(race).ifPresent(ability ->
                ClientCooldownReader.read(player, ability.resourceId()).ifPresent(state -> {
                    if (!state.isReady()) {
                        lastDenyGameTime = gameTime;
                        RacialCooldownOverlay.triggerDenyPulse(ability.resourceId());
                        mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.ABILITY_DENY.get(), 1.0f, 0.7f));
                    }
                }));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        lastDenyGameTime = -DEBOUNCE_TICKS;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            lastDenyGameTime = -DEBOUNCE_TICKS;
        }
    }
}
