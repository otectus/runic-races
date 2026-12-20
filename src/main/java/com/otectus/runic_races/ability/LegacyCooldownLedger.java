package com.otectus.runic_races.ability;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.util.OriginsPowerHelper;
import io.github.edwinmindcraft.apoli.api.component.IPowerContainer;
import io.github.edwinmindcraft.apoli.api.power.configuration.ConfiguredPower;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Durable cooldown debt ledger for the 53 non-service (A-path, flap, and Nine Lives) timers (RR-005).
 *
 * <p>Origins clears a power's resource value when an origin is removed on race switch. This ledger
 * preserves positive debt across switches, deaths, and relogs, ticks down absent timers while online
 * (pausing offline), and restores {@code max(saved, held)} immediately when a power is regained.
 * While a timer's owning power is currently held, Apoli's {@code cooldown_decay} remains the single
 * decrementing authority (no double-decrement). Never stores the 17 J-path mirror timers.
 */
public final class LegacyCooldownLedger {

    public static final String SAVE_KEY = "runic_races:legacy_cooldowns";
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_BOUND = 72000;

    /** The 53 non-service RR timer paths (47 A-path primaries + 5 flaps + feline nine_lives). */
    private static final Set<String> ALLOWED_TIMERS;

    static {
        Set<String> serviceIds = new HashSet<>();
        for (AbilityKind kind : AbilityKind.values()) {
            serviceIds.add(kind.path() + "_cooldown_timer");
        }
        Set<String> allowed = new HashSet<>();
        // 47 A-path primaries
        for (String path : new String[]{
                "primian/stroke_of_fortune", "celeron/messengers_dash", "magi/arcane_overflow",
                "valen/unbreakable_stand", "high_elf/arcane_reflex", "dark_elf/shadowmeld",
                "moon_elf/moonlit_veil", "blood_elf/blood_frenzy", "ice_elf/frostbind",
                "deep_one/tremorsense", "forge_one/forge_blessing", "frost_one/glacial_resolve",
                "iron_one/shield_wall", "sky_one/mountain_leap", "runic_one/rune_of_warding",
                "arachnid/web_snare", "avian/wind_burst", "canine/howl_of_the_pack",
                "feline/pounce", "kitsune/foxfire_illusion", "serpen/shed_skin",
                "changeling/mirror_shift", "dryad/verdant_bloom", "sprite/phase_shift",
                "nymph/sirens_charm", "faerie/faerie_bargain", "zombie/undying_hunger",
                "skeleton/conscript_the_dead", "wraith/spectral_phase", "demon/infernal_wrath",
                "reaper/soul_harvest", "fire_drake/dragonfire_breath", "ice_drake/frost_breath",
                "sea_serpen/tidal_breath", "terra_drake/seismic_breath", "volt_drake/lightning_breath",
                "wind_wyrm/galeforce_breath",
                // 10 heritage primaries
                "bloodtusk/savage_cleave", "ashmaw/cinder_slam", "grimseer/ancestral_drums",
                "direfang/harriers_lunge", "craghide/warlords_bastion", "sparkfinger/rigged_charge",
                "gloomskulk/smoke_skitter", "mirecap/noxious_flask", "goldtooth/plunderers_gambit",
                "hobgoblin/cohort_command",
                // 5 flap timers + Feline Nine Lives
                "avian/skyborne_flap", "sprite/gossamer_wings_flap", "faerie/pixie_flight_flap",
                "zephyr/airborne_essence_flap", "wind_wyrm/skylord_flap",
                "feline/nine_lives"
        }) {
            String full = path + "_cooldown_timer";
            if (!serviceIds.contains(full)) {
                allowed.add(full);
            }
        }
        ALLOWED_TIMERS = Collections.unmodifiableSet(allowed);
    }

    private static final Map<UUID, Map<String, Integer>> ONLINE = new HashMap<>();
    /** Last observed set of held A-path timers per online player; distinguishes initial load from live race switch. */
    private static final Map<UUID, Set<String>> HELD_TIMERS = new HashMap<>();

    private LegacyCooldownLedger() {}

    public static Set<String> allowedTimerPaths() {
        return ALLOWED_TIMERS;
    }

    public static boolean isAllowed(String timerPath) {
        return ALLOWED_TIMERS.contains(timerPath);
    }

    /** Load persisted A-path debts for a player if present. */
    public static void load(ServerPlayer player) {
        CompoundTag root = player.getPersistentData().getCompound(SAVE_KEY);
        if (root.isEmpty()) return;
        CompoundTag timers = root.contains("timers") ? root.getCompound("timers") : root;
        Map<String, Integer> map = new LinkedHashMap<>();
        for (String key : timers.getAllKeys()) {
            if (!ALLOWED_TIMERS.contains(key)) continue;
            int val = Math.max(0, Math.min(MAX_BOUND, timers.getInt(key)));
            if (val > 0) map.put(key, val);
        }
        if (!map.isEmpty()) {
            ONLINE.put(player.getUUID(), map);
            restoreHeldTimers(player, map);
        }
    }

    /** Record an explicit positive change on a held A-path timer immediately. */
    public static void record(ServerPlayer player, ResourceLocation powerId, int value) {
        if (!RunicRacesMod.MOD_ID.equals(powerId.getNamespace())) return;
        String path = powerId.getPath();
        if (!ALLOWED_TIMERS.contains(path)) return;
        int clamped = Math.max(0, Math.min(MAX_BOUND, value));
        Map<String, Integer> map = ONLINE.get(player.getUUID());
        if (clamped <= 0) {
            if (map != null) {
                map.remove(path);
                if (map.isEmpty()) ONLINE.remove(player.getUUID());
            }
            return;
        }
        if (map == null) {
            map = new LinkedHashMap<>();
            ONLINE.put(player.getUUID(), map);
        }
        map.put(path, clamped);
    }

    /**
     * Reconcile held Apoli timers against saved debt on identity transition or login:
     * <ul>
     *   <li>Initial attach ({@code prevHeld == null}): restores {@code max(saved, held)} so both
     *       Apoli's serialized NBT and our ledger NBT are honored.</li>
     *   <li>Live race switch ({@code prevHeld != null}, timer newly gained): restores the exact
     *       ledger debt {@code saved} (even if Apoli's in-memory {@code PowerContainer.powerData}
     *       still holds a stale pre-switch value that already ticked down while unheld).</li>
     * </ul>
     */
    public static void reconcileOnTransition(ServerPlayer player) {
        UUID uuid = player.getUUID();
        Map<String, Integer> map = ONLINE.get(uuid);
        if (map == null && !HELD_TIMERS.containsKey(uuid)) {
            load(player);
            map = ONLINE.get(uuid);
        }
        IPowerContainer container = IPowerContainer.get(player).orElse(null);
        if (container == null) return;
        Set<String> prevHeld = HELD_TIMERS.get(uuid);
        Set<String> nowHeld = new HashSet<>(4);
        boolean dirty = false;
        for (Holder<ConfiguredPower<?, ?>> holder : container.getPowers()) {
            if (holder == null || !holder.isBound()) continue;
            Optional<ResourceKey<ConfiguredPower<?, ?>>> keyOpt = holder.unwrapKey();
            if (keyOpt.isEmpty()) continue;
            ResourceLocation id = keyOpt.get().location();
            if (!RunicRacesMod.MOD_ID.equals(id.getNamespace())) continue;
            String path = id.getPath();
            if (!ALLOWED_TIMERS.contains(path)) continue;
            nowHeld.add(path);
            OptionalInt valOpt = holder.value().getValue(player);
            if (valOpt.isEmpty()) continue;
            int held = Math.max(0, Math.min(MAX_BOUND, valOpt.getAsInt()));
            int saved = map == null ? 0 : map.getOrDefault(path, 0);
            int max = holder.value().getMaximum(player).orElse(MAX_BOUND);
            boolean newlyGainedInSession = prevHeld != null && !prevHeld.contains(path);
            int target = newlyGainedInSession
                    ? Math.min(max, saved)
                    : Math.min(max, Math.max(held, saved));
            if (target != held) {
                OriginsPowerHelper.assignResource(player, id, target, true);
                map = ONLINE.get(uuid);
            }
            if (target > 0) {
                if (map == null) {
                    map = new LinkedHashMap<>();
                    ONLINE.put(uuid, map);
                }
                Integer prior = map.put(path, target);
                if (prior == null || prior != target) dirty = true;
            } else if (map != null && map.remove(path) != null) {
                dirty = true;
            }
        }
        HELD_TIMERS.put(uuid, nowHeld);
        if (map != null && map.isEmpty()) ONLINE.remove(uuid);
        if (dirty) save(player);
    }

    private static void restoreHeldTimers(ServerPlayer player, Map<String, Integer> map) {
        IPowerContainer container = IPowerContainer.get(player).orElse(null);
        if (container == null) return;
        for (Map.Entry<String, Integer> entry : map.entrySet()) {
            ResourceLocation id = new ResourceLocation(RunicRacesMod.MOD_ID, entry.getKey());
            if (!container.hasPower(id)) continue;
            var holder = container.getPower(id);
            if (holder == null || !holder.isBound()) continue;
            ConfiguredPower<?, ?> power = holder.value();
            int held = power.getValue(player).orElse(0);
            int max = power.getMaximum(player).orElse(MAX_BOUND);
            int target = Math.min(max, Math.max(held, entry.getValue()));
            if (target > held) {
                OriginsPowerHelper.assignResource(player, id, target, true);
            }
        }
    }

    /**
     * Called once per server tick per online player.
     * - Captures positive values from held A-path timers (Apoli's cooldown_decay decrements them).
     * - Decrements timers that are NOT currently held by 1 tick (online-only decay).
     */
    public static void tick(ServerPlayer player) {
        UUID uuid = player.getUUID();
        IPowerContainer container = IPowerContainer.get(player).orElse(null);
        Map<String, Integer> map = ONLINE.get(uuid);
        Set<String> prevHeld = HELD_TIMERS.get(uuid);

        // Capture held positive timers every 5 ticks (faster than 10-tick decay, catches activation promptly).
        Set<String> heldPaths = null;
        if (container != null && (player.tickCount % 5 == 0 || map != null)) {
            heldPaths = new HashSet<>(4);
            for (Holder<ConfiguredPower<?, ?>> holder : container.getPowers()) {
                if (holder == null || !holder.isBound()) continue;
                Optional<ResourceKey<ConfiguredPower<?, ?>>> keyOpt = holder.unwrapKey();
                if (keyOpt.isEmpty()) continue;
                ResourceLocation id = keyOpt.get().location();
                if (!RunicRacesMod.MOD_ID.equals(id.getNamespace())) continue;
                String path = id.getPath();
                if (!ALLOWED_TIMERS.contains(path)) continue;
                heldPaths.add(path);
                OptionalInt valOpt = holder.value().getValue(player);
                if (valOpt.isEmpty()) continue;
                int held = Math.max(0, Math.min(MAX_BOUND, valOpt.getAsInt()));
                int saved = map == null ? 0 : map.getOrDefault(path, 0);
                boolean newlyGainedInSession = prevHeld != null && !prevHeld.contains(path);
                if (newlyGainedInSession) {
                    int max = holder.value().getMaximum(player).orElse(MAX_BOUND);
                    int restored = Math.min(max, saved);
                    if (restored != held) {
                        OriginsPowerHelper.assignResource(player, id, restored, true);
                        map = ONLINE.get(uuid);
                    }
                    if (restored > 0) {
                        if (map == null) {
                            map = new LinkedHashMap<>();
                            ONLINE.put(uuid, map);
                        }
                        map.put(path, restored);
                    } else if (map != null) {
                        map.remove(path);
                    }
                } else if (saved > held && held == 0) {
                    int max = holder.value().getMaximum(player).orElse(MAX_BOUND);
                    int restored = Math.min(max, saved);
                    OriginsPowerHelper.assignResource(player, id, restored, true);
                    map = ONLINE.get(uuid);
                    if (map == null) {
                        map = new LinkedHashMap<>();
                        ONLINE.put(uuid, map);
                    }
                    map.put(path, restored);
                } else if (held > 0) {
                    if (map == null) {
                        map = new LinkedHashMap<>();
                        ONLINE.put(uuid, map);
                    }
                    map.put(path, held);
                } else if (map != null) {
                    map.remove(path);
                }
            }
            HELD_TIMERS.put(uuid, heldPaths);
        }

        if (map == null) return;

        // Decrement ONLY absent timers (sole decrementing authority while unheld).
        Iterator<Map.Entry<String, Integer>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Integer> e = it.next();
            if (heldPaths != null && heldPaths.contains(e.getKey())) continue;
            int next = e.getValue() - 1;
            if (next <= 0) it.remove();
            else e.setValue(next);
        }

        if (map.isEmpty()) {
            ONLINE.remove(player.getUUID());
            if (player.getPersistentData().contains(SAVE_KEY)) {
                player.getPersistentData().remove(SAVE_KEY);
            }
        }
    }

    public static void save(ServerPlayer player) {
        Map<String, Integer> map = ONLINE.get(player.getUUID());
        if (map == null || map.isEmpty()) {
            player.getPersistentData().remove(SAVE_KEY);
            return;
        }
        CompoundTag timers = new CompoundTag();
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (e.getValue() > 0 && ALLOWED_TIMERS.contains(e.getKey())) {
                timers.putInt(e.getKey(), Math.min(MAX_BOUND, e.getValue()));
            }
        }
        if (timers.isEmpty()) {
            player.getPersistentData().remove(SAVE_KEY);
            return;
        }
        CompoundTag root = new CompoundTag();
        root.putInt("version", SCHEMA_VERSION);
        root.put("timers", timers);
        player.getPersistentData().put(SAVE_KEY, root);
    }

    public static void copyOnClone(ServerPlayer oldPlayer, ServerPlayer newPlayer) {
        save(oldPlayer);
        if (oldPlayer.getPersistentData().contains(SAVE_KEY)) {
            newPlayer.getPersistentData().put(SAVE_KEY, oldPlayer.getPersistentData().getCompound(SAVE_KEY).copy());
        }
        Map<String, Integer> oldMap = ONLINE.remove(oldPlayer.getUUID());
        HELD_TIMERS.remove(oldPlayer.getUUID());
        if (oldMap != null && !oldMap.isEmpty()) {
            ONLINE.put(newPlayer.getUUID(), new LinkedHashMap<>(oldMap));
        }
    }

    public static void onLogout(ServerPlayer player) {
        save(player);
        ONLINE.remove(player.getUUID());
        HELD_TIMERS.remove(player.getUUID());
    }

    public static void clearAll() {
        ONLINE.clear();
        HELD_TIMERS.clear();
    }

    public static int trackedCount() {
        return ONLINE.size();
    }

    /** Pure map helper for unit testing without a server instance. */
    static void tickOfflineMap(Map<String, Integer> debt, Set<String> held) {
        Iterator<Map.Entry<String, Integer>> it = debt.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Integer> e = it.next();
            if (held.contains(e.getKey())) continue;
            int next = e.getValue() - 1;
            if (next <= 0) it.remove();
            else e.setValue(next);
        }
    }
}
