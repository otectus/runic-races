package com.otectus.runic_races.ability;

import com.otectus.runic_races.RunicRacesMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Optional spell-casting restrictions for Chelon's Shellfast (RR-004).
 *
 * <p>Gameplay restrictions are independent of optional racial-affinity toggles.
 * Every provider is preflighted, registered at most once, and isolated from
 * linkage or runtime invocation failures. If a present spell provider cannot
 * enforce Shellfast, Shellfast refuses to activate before charging cooldown.
 */
public final class ShellCasting {
    private static final Map<String, Consumer<ServerPlayer>> INTERRUPTERS = new LinkedHashMap<>();
    private static final Set<String> REGISTERED_PROVIDERS = ConcurrentHashMap.newKeySet();
    private static final Set<String> FAILED_PROVIDERS = ConcurrentHashMap.newKeySet();
    private static boolean initialized = false;

    private ShellCasting() {}

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        load("ars_nouveau", "ars.ArsShellCasting");
        load("irons_spellbooks", "irons.IronsShellCasting");
    }

    private static void load(String mod, String implementation) {
        if (!ModList.get().isLoaded(mod)) return;
        if (REGISTERED_PROVIDERS.contains(mod)) return;
        try {
            Class<?> cls = Class.forName("com.otectus.runic_races.integration." + implementation);
            cls.getMethod("register").invoke(null);
            REGISTERED_PROVIDERS.add(mod);
            RunicRacesMod.LOGGER.info("[RunicRaces] Shellfast casting restriction installed for {}", mod);
        } catch (Exception | LinkageError e) {
            FAILED_PROVIDERS.add(mod);
            RunicRacesMod.LOGGER.error(
                    "[RunicRaces] Shellfast casting restriction could not be installed for present mod '{}'; "
                            + "Shellfast will refuse to activate until compatibility is resolved",
                    mod, e);
        }
    }

    public static synchronized void addInterrupter(String modId, Consumer<ServerPlayer> interrupter) {
        INTERRUPTERS.put(modId, interrupter);
    }

    /** Backwards-compatible overload for callers without explicit mod id. */
    public static synchronized void addInterrupter(Consumer<ServerPlayer> interrupter) {
        INTERRUPTERS.put("interrupter_" + INTERRUPTERS.size(), interrupter);
    }

    /**
     * Returns true iff every present spell provider has an intact Shellfast restriction.
     * Absent providers require no enforcement and always return true.
     */
    public static boolean canEnforceAllPresentProviders() {
        if (ModList.get().isLoaded("ars_nouveau")
                && (!REGISTERED_PROVIDERS.contains("ars_nouveau") || FAILED_PROVIDERS.contains("ars_nouveau"))) {
            return false;
        }
        if (ModList.get().isLoaded("irons_spellbooks")
                && (!REGISTERED_PROVIDERS.contains("irons_spellbooks") || FAILED_PROVIDERS.contains("irons_spellbooks"))) {
            return false;
        }
        return FAILED_PROVIDERS.isEmpty();
    }

    public static void interrupt(ServerPlayer p) {
        for (Map.Entry<String, Consumer<ServerPlayer>> entry : INTERRUPTERS.entrySet()) {
            String mod = entry.getKey();
            if (FAILED_PROVIDERS.contains(mod)) continue;
            try {
                entry.getValue().accept(p);
            } catch (Exception | LinkageError e) {
                if (FAILED_PROVIDERS.add(mod)) {
                    RunicRacesMod.LOGGER.error(
                            "[RunicRaces] Shellfast cast interruption failed for '{}'; disabling this interrupter and marking Shellfast incompatible",
                            mod, e);
                }
            }
        }
    }

    /** Package-private helper for unit/GameTest verification of failed provider behavior. */
    static void markProviderFailedForTest(String mod, boolean failed) {
        if (failed) FAILED_PROVIDERS.add(mod);
        else FAILED_PROVIDERS.remove(mod);
    }
}
