package com.otectus.runic_races.client;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.ability.AbilityKind;
import com.otectus.runic_races.client.state.ClientCooldownReader;
import com.otectus.runic_races.config.RRClientConfig;
import com.otectus.runic_races.network.AbilityInputPacket;
import com.otectus.runic_races.network.AbilitySnapshot;
import com.otectus.runic_races.network.NetworkHandler;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

@Mod.EventBusSubscriber(modid = RunicRacesMod.MOD_ID, value = Dist.CLIENT)
public final class ExpansionClient {
    private static AbilitySnapshot snapshot;
    private static int receivedTick;
    private static int lastPlayerEntityId = -1;
    private static long sequence;
    private static boolean down;
    private static boolean requireRelease;

    // Formatted status-line cache (RR-027) — keyed by displayed state, seconds, identity, width, and locale.
    private static String cachedLineKey = "";
    private static List<Component> cachedLines = List.of();

    private ExpansionClient() {}

    public static void receive(AbilitySnapshot state) {
        snapshot = state;
        var p = Minecraft.getInstance().player;
        receivedTick = p == null ? 0 : p.tickCount;
        lastPlayerEntityId = p == null ? -1 : p.getId();
        invalidateLineCache();
        RacialCooldownOverlay.markDirty();
    }

    public static void invalidateLineCache() {
        cachedLineKey = "";
        cachedLines = List.of();
    }

    /** Clears transient snapshot/cache on level unload or player replacement without resetting connection sequence (RR-015). */
    public static void resetForLevelChange() {
        snapshot = null;
        receivedTick = 0;
        lastPlayerEntityId = -1;
        down = false;
        requireRelease = true;
        invalidateLineCache();
    }

    public static boolean secondStage() {
        if (snapshot == null || remaining() <= 0) return false;
        var p = Minecraft.getInstance().player;
        if (p == null) return false;
        String currentRace = RaceHelper.getRaceName(p).orElse("");
        if (!currentRace.equals(snapshot.race())) return false;
        return ("astral_elf".equals(currentRace) && "anchor".equals(snapshot.state()))
                || ("chelon".equals(currentRace) && "shell".equals(snapshot.state()));
    }

    private static int elapsed() {
        var p = Minecraft.getInstance().player;
        if (p == null || (lastPlayerEntityId >= 0 && p.getId() != lastPlayerEntityId)) return 0;
        return Math.max(0, p.tickCount - receivedTick);
    }

    private static int remaining() {
        return snapshot == null ? 0 : Math.max(0, snapshot.activeTicks() - elapsed());
    }

    public static Optional<ClientCooldownReader.CooldownState> cooldown(ResourceLocation id) {
        if (snapshot == null || snapshot.race().isEmpty() || snapshot.maximum() <= 0) return Optional.empty();
        var p = Minecraft.getInstance().player;
        if (p == null || !snapshot.race().equals(RaceHelper.getRaceName(p).orElse(""))) return Optional.empty();
        return AbilityKind.forRace(snapshot.race())
                .filter(k -> k.cooldownId().equals(id.toString()))
                .map(k -> new ClientCooldownReader.CooldownState(Math.max(0, snapshot.cooldown() - elapsed()), snapshot.maximum()));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null) return;

        // Detect local player replacement (respawn/dimension switch) and drop stale snapshot.
        if (lastPlayerEntityId >= 0 && player.getId() != lastPlayerEntityId) {
            resetForLevelChange();
            lastPlayerEntityId = player.getId();
        }

        boolean eligible = mc.screen == null && mc.isWindowActive()
                && AbilityKind.forRace(RaceHelper.getRaceName(player).orElse("")).isPresent();

        KeyMapping primary = RRKeyBindings.primaryActiveKey();
        boolean physicalDown = primary != null && primary.isDown();

        if (!mc.isWindowActive() || mc.screen != null) {
            if (down) {
                down = false;
                NetworkHandler.sendToServer(new AbilityInputPacket(++sequence, false));
            }
            requireRelease = true;
            return;
        }

        if (requireRelease) {
            if (!physicalDown) {
                requireRelease = false;
            }
            return;
        }

        boolean next = eligible && physicalDown;
        if (next != down) {
            down = next;
            NetworkHandler.sendToServer(new AbilityInputPacket(++sequence, down));
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        snapshot = null;
        receivedTick = 0;
        lastPlayerEntityId = -1;
        sequence = 0;
        down = false;
        requireRelease = false;
        invalidateLineCache();
    }

    @SubscribeEvent
    public static void levelUnload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) {
            resetForLevelChange();
        }
    }

    @SubscribeEvent
    public static void mining(PlayerEvent.BreakSpeed e) {
        var p = e.getEntity();
        if (!p.level().isClientSide || e.getPosition().isEmpty()) return;
        String race = RaceHelper.getRaceName(p).orElse("");
        boolean live = snapshot != null && snapshot.race().equals(race) && remaining() > 0;
        if (live && "shell".equals(snapshot.state())) { e.setCanceled(true); return; }
        if (!e.getState().canHarvestBlock(p.level(), e.getPosition().get(), p)) return;
        if (race.equals("tide_elf") && p.isEyeInFluid(FluidTags.WATER)
                && !EnchantmentHelper.hasAquaAffinity(p)) {
            e.setNewSpeed(e.getNewSpeed() * 5);
        }
        if (race.equals("mountain_one") && live && snapshot.charges() > 0
                && e.getState().is(com.otectus.runic_races.ability.RacialTags.QUARRY)
                && e.getState().getDestroySpeed(p.level(), e.getPosition().get()) >= 0) {
            var tuning = com.otectus.runic_races.ability.AbilityService.resolve(p, AbilityKind.MOUNTAIN_ONE);
            if (tuning != null) e.setNewSpeed(e.getNewSpeed() * (1 + tuning.amount("fraction")));
        }
    }

    public static List<Component> lines() {
        return lines(maxStatusWidth());
    }

    public static List<Component> lines(int maxWidth) {
        if (snapshot == null || snapshot.state().isEmpty() && !snapshot.dry() && !snapshot.cold() && !snapshot.sunlight()) {
            return List.of();
        }
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null) return List.of();
        String currentRace = RaceHelper.getRaceName(player).orElse("");
        if (!snapshot.race().isEmpty() && !snapshot.race().equals(currentRace)) {
            return List.of();
        }

        int rem = remaining();
        int remSeconds = rem > 0 ? (rem + 19) / 20 : 0;
        String targetName = "";
        if (snapshot.targetId() >= 0 && mc.level != null && rem > 0) {
            var target = mc.level.getEntity(snapshot.targetId());
            if (target != null) targetName = target.getDisplayName().getString();
        }
        String locale = mc.getLanguageManager().getSelected();
        int guardTenths = Math.round(snapshot.guard() * 10f);
        String key = currentRace + "|" + snapshot.state() + "|" + remSeconds + "|" + snapshot.charges()
                + "|" + guardTenths + "|" + snapshot.dry() + "|" + snapshot.cold() + "|" + snapshot.sunlight()
                + "|" + targetName + "|" + maxWidth + "|" + locale;
        if (key.equals(cachedLineKey)) {
            return cachedLines;
        }

        List<Component> result = new ArrayList<>();
        if (!snapshot.state().isEmpty() && (rem > 0 || snapshot.guard() > 0)) {
            Component base = Component.translatable("hud.runic_races.state." + snapshot.state());
            if (snapshot.guard() > 0) {
                String hp = String.format(Locale.ROOT, "%.1f", snapshot.guard());
                base = remSeconds > 0
                        ? Component.translatable("hud.runic_races.format.state_guard_time", base, hp, remSeconds)
                        : Component.translatable("hud.runic_races.format.state_guard", base, hp);
            } else if (snapshot.charges() > 0) {
                base = remSeconds > 0
                        ? Component.translatable("hud.runic_races.format.state_charges_time", base, snapshot.charges(), remSeconds)
                        : Component.translatable("hud.runic_races.format.state_charges", base, snapshot.charges());
            } else if (remSeconds > 0) {
                base = Component.translatable("hud.runic_races.format.state_time", base, remSeconds);
            }
            result.add(base);
        }
        if (snapshot.dry()) result.add(Component.translatable("hud.runic_races.dry"));
        if (snapshot.cold()) result.add(Component.translatable("hud.runic_races.cold"));
        if (snapshot.sunlight()) result.add(Component.translatable("hud.runic_races.sunlight"));
        if (!targetName.isEmpty()) {
            result.add(Component.translatable("hud.runic_races.pursuit_target", targetName));
        }

        int width = Math.max(48, maxWidth);
        List<Component> wrapped = new ArrayList<>();
        for (Component line : result) {
            for (var part : mc.font.getSplitter().splitLines(line, width, Style.EMPTY)) {
                wrapped.add(Component.literal(part.getString()));
            }
        }
        cachedLineKey = key;
        cachedLines = List.copyOf(wrapped);
        return cachedLines;
    }

    private static int maxStatusWidth() {
        var mc = Minecraft.getInstance();
        double scale = Math.max(0.5, RRClientConfig.HUD_SCALE.get());
        return Math.max(48, (int) ((mc.getWindow().getGuiScaledWidth() - 20) / scale));
    }

    public static void render(GuiGraphics g, int x, int y, float opacity, List<Component> lines) {
        int alpha = Math.max(0, Math.min(255, (int) (opacity * 255)));
        if (alpha <= 4) return;
        var font = Minecraft.getInstance().font;
        int color = (alpha << 24) | 0xD7E8E1;
        for (Component line : lines) {
            g.drawString(font, line, x, y, color, true);
            y += 11;
        }
    }

    public static void render(GuiGraphics g, int y, float opacity, List<Component> lines) {
        render(g, 0, y, opacity, lines);
    }

    @SubscribeEvent
    public static void waterFog(ViewportEvent.RenderFog e) {
        var p = Minecraft.getInstance().player;
        if (p == null || !RaceHelper.isRace(p, "tide_elf") || e.getCamera().getFluidInCamera() != FogType.WATER
                || p.hasEffect(MobEffects.BLINDNESS) || p.hasEffect(MobEffects.DARKNESS)) return;
        e.setFarPlaneDistance(Math.max(e.getFarPlaneDistance(), 32));
        e.setCanceled(true);
    }
}
