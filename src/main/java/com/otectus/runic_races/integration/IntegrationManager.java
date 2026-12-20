package com.otectus.runic_races.integration;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.config.RRServerConfig;
import com.otectus.runic_races.diagnostics.RRMetrics;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Manages optional mod integrations using reflection-based loading.
 * Integration classes that reference mod-specific types are only loaded
 * when their target mod is present, preventing NoClassDefFoundError.
 */
public class IntegrationManager {

    private static final String LAST_SYNCED_RACE = "runic_races:last_synced_race";
    private static final String RESIZE_PENDING = "runic_races:resize_pending";
    private static final String CURIOS_RETRY = "runic_races:curios_slot_retry";

    private record Adapter(ModIntegration integration, BooleanSupplier enabled, Supplier<String> settings) {}

    private static final List<Adapter> adapters = new ArrayList<>();
    private static final Map<String, String> syncedSettings = new HashMap<>();
    private static final Set<String> incompatible = new HashSet<>();
    private static final Map<String, String> incompatibleReasons = new HashMap<>();
    private static boolean registered = false;

    /** Common setup runs on dedicated servers and clients; no SERVER config may be read here. */
    public static void registerCommonTypes() {
        if (!ModList.get().isLoaded("pehkui")) return;
        try {
            Class.forName("com.otectus.runic_races.integration.pehkui.PehkuiIntegration")
                    .getMethod("registerScaleTypes").invoke(null);
        } catch (java.lang.reflect.InvocationTargetException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof Error && !(cause instanceof LinkageError)) {
                throw (Error) cause;
            }
            markIncompatible("Pehkui", "common scale registration failed: " + cause.getMessage(), cause);
        } catch (Exception | LinkageError e) {
            markIncompatible("Pehkui", "common scale registration failed: " + e.getMessage(), e);
        }
    }

    /** Called at every server start, after that world's server config has loaded. */
    public static void init() {
        if (!registered) {
            registered = true;
            com.otectus.runic_races.ability.ShellCasting.init();
            RunicRacesMod.LOGGER.info("[RunicRaces] Initializing integration manager...");

            tryLoad("ars_nouveau", "Ars Nouveau",
                    "com.otectus.runic_races.integration.ars.ArsNouveauIntegration",
                    () -> RRServerConfig.ARS_NOUVEAU_INTEGRATION.get());

            tryLoad("irons_spellbooks", "Iron's Spellbooks",
                    "com.otectus.runic_races.integration.irons.IronsSpellsIntegration",
                    () -> RRServerConfig.IRONS_SPELLS_INTEGRATION.get());

            tryLoad("curios", "Curios",
                    "com.otectus.runic_races.integration.curios.CuriosIntegration",
                    () -> RRServerConfig.CURIOS_INTEGRATION.get());

            tryLoad("apotheosis", "Apotheosis",
                    "com.otectus.runic_races.integration.apotheosis.ApotheosisIntegration",
                    () -> RRServerConfig.APOTHEOSIS_INTEGRATION.get(),
                    () -> "apotheosis=" + RRServerConfig.APOTHEOSIS_INTEGRATION.get()
                            + " additiveLuck=" + RRServerConfig.APOTHEOSIS_ADDITIVE_PASSIVE_LUCK.get());

            tryLoad("pehkui", "Pehkui",
                    "com.otectus.runic_races.integration.pehkui.PehkuiIntegration",
                    () -> RRServerConfig.PEHKUI_INTEGRATION.get(),
                    () -> "pehkui=" + RRServerConfig.PEHKUI_INTEGRATION.get()
                            + " smallRaceJumpCompensation=" + RRServerConfig.SMALL_RACE_JUMP_COMPENSATION.get());

            tryLoad("feathers", "Feather's Mod",
                    "com.otectus.runic_races.integration.feathers.FeathersIntegration",
                    () -> RRServerConfig.FEATHERS_INTEGRATION.get());

            MinecraftForge.EVENT_BUS.register(new SyncHandler());
        }

        syncedSettings.clear();
        int active = 0;
        for (Adapter adapter : adapters) {
            boolean enabled = !incompatible.contains(adapter.integration().getName())
                    && adapter.enabled().getAsBoolean();
            syncedSettings.put(adapter.integration().getName(), adapter.settings().get());
            if (enabled) {
                active++;
            } else {
                RunicRacesMod.LOGGER.info("[RunicRaces] {} integration disabled or incompatible", adapter.integration().getName());
            }
        }
        RunicRacesMod.LOGGER.info("[RunicRaces] {} integrations active ({} adapters loaded)", active, adapters.size());

        logMissingGatingMods();
    }

    public static void onServerConfigReloaded(MinecraftServer server) {
        if (!registered) return;
        List<ModIntegration> changed = new ArrayList<>();
        for (Adapter adapter : adapters) {
            String name = adapter.integration().getName();
            String settings = adapter.settings().get();
            String previous = syncedSettings.put(name, settings);
            if (previous == null || !previous.equals(settings)) {
                changed.add(adapter.integration());
                RunicRacesMod.LOGGER.info("[RunicRaces] {} integration settings changed by config reload: {} -> {}", name, previous, settings);
            }
        }
        if (changed.isEmpty()) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            for (ModIntegration integration : changed) {
                syncOne(integration, player);
            }
        }
    }

    private static void logMissingGatingMods() {
        List<String> missing = new ArrayList<>();
        if (!ModList.get().isLoaded("irons_spellbooks")) missing.add("Iron's Spellbooks (mana gating)");
        if (!ModList.get().isLoaded("feathers")) missing.add("Feather's Mod (stamina gating)");

        if (missing.isEmpty()) return;

        boolean failClosed = RRServerConfig.FAIL_CLOSED_WHEN_RESOURCE_MOD_MISSING.get();
        String posture = failClosed ? "failClosed=true -> gated powers disabled" : "failClosed=false -> gated powers FREE";

        if (failClosed) {
            RunicRacesMod.LOGGER.info("[RunicRaces] Resource gating mods not present ({}): {}",
                    posture, String.join(", ", missing));
        } else {
            RunicRacesMod.LOGGER.warn("[RunicRaces] Resource gating mods not present ({}): {}. " +
                            "Flip 'failClosedWhenResourceModMissing' in runic_races-server.toml for predictable standalone behavior.",
                    posture, String.join(", ", missing));
        }
    }

    private static void tryLoad(String modId, String modName, String className, BooleanSupplier configEnabled) {
        tryLoad(modId, modName, className, configEnabled, () -> String.valueOf(configEnabled.getAsBoolean()));
    }

    private static void tryLoad(String modId, String modName, String className, BooleanSupplier configEnabled,
                                Supplier<String> settings) {
        if (!ModList.get().isLoaded(modId)) {
            RunicRacesMod.debug("[RunicRaces] {} not present, skipping integration", modName);
            return;
        }
        if (incompatible.contains(modName)) {
            RunicRacesMod.debug("[RunicRaces] {} already marked incompatible, skipping load", modName);
            return;
        }
        try {
            Class<?> clazz = Class.forName(className);
            ModIntegration integration = (ModIntegration) clazz.getDeclaredConstructor().newInstance();
            integration.init();
            // Publish adapter only after init() succeeds.
            adapters.add(new Adapter(integration, configEnabled, settings));
            RunicRacesMod.LOGGER.info("[RunicRaces] {} integration loaded successfully", modName);
        } catch (Exception | LinkageError e) {
            markIncompatible(modName, "init failed: " + e.getMessage(), e);
        }
    }

    private static void markIncompatible(String modName, String reason, Throwable cause) {
        if (incompatible.add(modName)) {
            incompatibleReasons.put(modName, reason);
            RunicRacesMod.LOGGER.error("[RunicRaces] {} integration disabled ({})", modName, reason, cause);
        }
    }

    public static List<ModIntegration> getLoadedIntegrations() {
        List<ModIntegration> loaded = new ArrayList<>(adapters.size());
        for (Adapter adapter : adapters) loaded.add(adapter.integration());
        return loaded;
    }

    public static boolean isIntegrationLoaded(String name) {
        for (Adapter adapter : adapters) {
            if (adapter.integration().getName().equals(name)) return !incompatible.contains(name);
        }
        return false;
    }

    public static boolean isIntegrationActive(String name) {
        for (Adapter adapter : adapters) {
            if (adapter.integration().getName().equals(name)) {
                return !incompatible.contains(name) && adapter.enabled().getAsBoolean();
            }
        }
        return false;
    }

    public static boolean isIntegrationIncompatible(String name) {
        return incompatible.contains(name);
    }

    public static String getIncompatibleReason(String name) {
        return incompatibleReasons.get(name);
    }

    public static void syncPlayer(ServerPlayer player) {
        for (Adapter adapter : adapters) {
            syncOne(adapter.integration(), player);
        }

        String raceId = RaceHelper.getRaceId(player).map(Object::toString).orElse("");
        player.getPersistentData().putString(LAST_SYNCED_RACE, raceId);
    }

    /** Reconcile a single named adapter (e.g. Pehkui pending resize retry without replaying every adapter). */
    public static void syncSingleAdapter(String name, ServerPlayer player) {
        for (Adapter adapter : adapters) {
            if (adapter.integration().getName().equals(name)) {
                syncOne(adapter.integration(), player);
                return;
            }
        }
    }

    /**
     * Authoritative edge reconciliation called immediately when an identity transition is detected
     * on the server thread (RR-005), rather than waiting up to 20 ticks for polling.
     */
    public static void onIdentityTransition(ServerPlayer player) {
        syncPlayer(player);
    }

    private static void syncOne(ModIntegration integration, ServerPlayer player) {
        if (incompatible.contains(integration.getName())) return;
        try {
            integration.syncPlayer(player);
            RRMetrics.add(RRMetrics.Counter.INTEGRATION_SYNCS);
        } catch (LinkageError e) {
            markIncompatible(integration.getName(),
                    "API-incompatible installed mod: " + e.getMessage(), e);
        } catch (Exception e) {
            RunicRacesMod.LOGGER.error("[RunicRaces] Failed to sync {} for {}: {}",
                    integration.getName(), player.getGameProfile().getName(), e.getMessage());
        }
    }

    private static class SyncHandler {

        @SubscribeEvent
        public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                syncPlayer(player);
            }
        }

        @SubscribeEvent
        public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                syncPlayer(player);
            }
        }

        @SubscribeEvent
        public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                syncPlayer(player);
            }
        }

        @SubscribeEvent
        public void onPlayerTick(TickEvent.PlayerTickEvent event) {
            if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
                return;
            }
            if (player.tickCount % 20 != 0) {
                return;
            }

            net.minecraft.resources.ResourceLocation raceId = RaceHelper.getRaceId(player).orElse(null);
            String currentRace = raceId == null ? "" : raceId.toString();
            String lastSyncedRace = player.getPersistentData().getString(LAST_SYNCED_RACE);
            boolean resizePending = player.getPersistentData().getBoolean(RESIZE_PENDING);
            boolean curiosPending = player.getPersistentData().getInt(CURIOS_RETRY) > 0;

            if (resizePending && !isIntegrationLoaded("Pehkui")) {
                player.getPersistentData().remove(RESIZE_PENDING);
                resizePending = false;
            }
            if (curiosPending && !isIntegrationLoaded("Curios")) {
                player.getPersistentData().remove(CURIOS_RETRY);
                curiosPending = false;
            }

            if (!currentRace.equals(lastSyncedRace)) {
                // RaceStateTracker.clear is owned solely by AbilityService.reconcileIdentity (RR-005).
                syncPlayer(player);
            } else {
                // Retry only the specific pending adapter instead of replaying every integration (RR-024).
                if (resizePending) {
                    RRMetrics.add(RRMetrics.Counter.RESIZE_RETRIES);
                    syncSingleAdapter("Pehkui", player);
                }
                if (curiosPending) {
                    syncSingleAdapter("Curios", player);
                }
            }
        }
    }
}
