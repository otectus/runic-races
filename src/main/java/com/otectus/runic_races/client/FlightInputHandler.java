package com.otectus.runic_races.client;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.flight.FlightConfig;
import com.otectus.runic_races.network.FlightCancelPacket;
import com.otectus.runic_races.network.FlightFlapPacket;
import com.otectus.runic_races.network.NetworkHandler;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client-side input handler for racial flight controls (RR-016).
 *
 * <p>Uses the same authoritative eligibility check as the server and wing renderer. Clears the
 * jump double-tap buffer whenever screens open, window focus drops, equipment changes, keybinds
 * change, the player dismounts/lands, or racial flight is inactive. Glide-only races can fold
 * wings without ever emitting a flap packet.
 */
@Mod.EventBusSubscriber(modid = RunicRacesMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class FlightInputHandler {

    private static final int DOUBLE_TAP_WINDOW = 4; // ticks

    private static boolean wasJumpDown = false;
    private static boolean requireJumpRelease = false;
    private static boolean pendingFlap = false;
    private static int pendingFlapCountdown = 0;
    private static boolean lastFlapBound = false;
    private static ItemStack lastChestItem = ItemStack.EMPTY;

    public static void reset() {
        wasJumpDown = false;
        requireJumpRelease = false;
        pendingFlap = false;
        pendingFlapCountdown = 0;
        lastFlapBound = false;
        lastChestItem = ItemStack.EMPTY;
    }

    private static void clearBuffer() {
        pendingFlap = false;
        pendingFlapCountdown = 0;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            reset();
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            reset();
            return;
        }

        // Drain dedicated keybind clicks every tick so queued presses don't leak into later glides.
        boolean dedicatedFlapPressed = false;
        boolean dedicatedCancelPressed = false;
        while (RRKeyBindings.FLAP.consumeClick()) dedicatedFlapPressed = true;
        while (RRKeyBindings.CANCEL_GLIDE.consumeClick()) dedicatedCancelPressed = true;

        // Clear buffer immediately on open GUI or lost window focus, and require physical release after.
        if (mc.screen != null || !mc.isWindowActive()) {
            clearBuffer();
            requireJumpRelease = true;
            wasJumpDown = false;
            return;
        }

        // Detect rebinding or chest-slot equipment change (e.g. equipping/removing Elytra) mid-buffer.
        boolean flapBound = RRKeyBindings.flapIsBound();
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (flapBound != lastFlapBound || !ItemStack.isSameItem(chest, lastChestItem)) {
            clearBuffer();
            lastFlapBound = flapBound;
            lastChestItem = chest.isEmpty() ? ItemStack.EMPTY : chest.copy();
        }

        boolean isJumpDown = mc.options.keyJump.isDown();
        if (requireJumpRelease) {
            if (!isJumpDown) {
                requireJumpRelease = false;
                wasJumpDown = false;
            }
            return;
        }

        // Authoritative eligibility check: blocks equipped elytra, non-RR flight, mounts, water, sleep, etc.
        if (!player.isFallFlying() || !FlightConfig.canUseRacialFlightControls(player)) {
            clearBuffer();
            wasJumpDown = isJumpDown;
            return;
        }

        String race = RaceHelper.getRaceName(player).orElse(null);
        boolean canFlap = FlightConfig.forRace(race).isPresent();

        // Dedicated cancel always takes priority over flap.
        if (dedicatedCancelPressed) {
            clearBuffer();
            wasJumpDown = isJumpDown;
            NetworkHandler.sendToServer(new FlightCancelPacket());
            return;
        }
        if (dedicatedFlapPressed) {
            clearBuffer();
            wasJumpDown = isJumpDown;
            if (canFlap) {
                NetworkHandler.sendToServer(new FlightFlapPacket());
            }
            return;
        }

        // Fallback: jump-override only while FLAP is unbound.
        if (flapBound) {
            clearBuffer();
            wasJumpDown = isJumpDown;
            return;
        }

        boolean justPressed = isJumpDown && !wasJumpDown;
        wasJumpDown = isJumpDown;

        if (justPressed) {
            if (pendingFlap && pendingFlapCountdown > 0) {
                // Second press within 4-tick window -> cancel glide (works for both flappers & glide-only).
                clearBuffer();
                NetworkHandler.sendToServer(new FlightCancelPacket());
                return;
            } else {
                pendingFlap = true;
                pendingFlapCountdown = DOUBLE_TAP_WINDOW;
            }
        }

        if (pendingFlap) {
            pendingFlapCountdown--;
            if (pendingFlapCountdown <= 0) {
                pendingFlap = false;
                if (canFlap) {
                    NetworkHandler.sendToServer(new FlightFlapPacket());
                }
            }
        }
    }
}
