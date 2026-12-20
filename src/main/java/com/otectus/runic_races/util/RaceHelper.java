package com.otectus.runic_races.util;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.race.RaceRegistry;
import io.github.edwinmindcraft.origins.api.capabilities.IOriginContainer;
import io.github.edwinmindcraft.origins.api.origin.Origin;
import io.github.edwinmindcraft.origins.api.origin.OriginLayer;
import io.github.edwinmindcraft.origins.api.registry.OriginsDynamicRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Utility for checking a player's race/origin across all integration systems.
 * Scale, family, and other metadata are delegated to {@link RaceRegistry}.
 */
public class RaceHelper {

    private record RaceMemo(long tick, boolean client, ResourceLocation raceId) {}

    private static final Map<UUID, RaceMemo> SERVER_MEMO = new ConcurrentHashMap<>();
    private static final Map<UUID, RaceMemo> CLIENT_MEMO = new ConcurrentHashMap<>();

    /** The two selection layers this mod registers (family heritage, then race). */
    public static final ResourceKey<OriginLayer> FAMILY_LAYER = ResourceKey.create(
            OriginsDynamicRegistries.LAYERS_REGISTRY, new ResourceLocation(RunicRacesMod.MOD_ID, "family"));
    public static final ResourceKey<OriginLayer> RACE_LAYER = ResourceKey.create(
            OriginsDynamicRegistries.LAYERS_REGISTRY, new ResourceLocation(RunicRacesMod.MOD_ID, "race"));

    /** Origins' sentinel for "no origin chosen on this layer". */
    public static final ResourceKey<Origin> EMPTY_ORIGIN = ResourceKey.create(
            OriginsDynamicRegistries.ORIGINS_REGISTRY, new ResourceLocation("origins", "empty"));

    public static float getRaceScale(String raceName) {
        if (raceName == null) return 1.0f;
        return RaceRegistry.getScale(raceName);
    }

    /** Get the player's current race ID (memoized within the current game tick). */
    public static Optional<ResourceLocation> getRaceId(Player player) {
        long tick = player.level().getGameTime();
        boolean client = player.level().isClientSide();
        UUID id = player.getUUID();

        Map<UUID, RaceMemo> memos = client ? CLIENT_MEMO : SERVER_MEMO;
        RaceMemo memo = memos.get(id);
        if (memo != null && memo.tick() == tick) {
            return Optional.ofNullable(memo.raceId());
        }

        ResourceLocation resolved = resolveRaceId(player);
        memos.put(id, new RaceMemo(tick, client, resolved));
        return Optional.ofNullable(resolved);
    }

    /**
     * Authoritative fresh resolution bypassing the within-tick memo (RR-005).
     * Refreshes the side-specific memo with the resolved value.
     */
    public static Optional<ResourceLocation> getRaceIdFresh(Player player) {
        long tick = player.level().getGameTime();
        boolean client = player.level().isClientSide();
        ResourceLocation resolved = resolveRaceId(player);
        (client ? CLIENT_MEMO : SERVER_MEMO).put(player.getUUID(), new RaceMemo(tick, client, resolved));
        return Optional.ofNullable(resolved);
    }

    public static Optional<String> getRaceNameFresh(Player player) {
        return getRaceIdFresh(player).map(ResourceLocation::getPath);
    }

    /**
     * Uncached Origins capability resolve — returns null if the player has no recognized Runic race.
     *
     * <p>RR-005 contract: reads {@link #RACE_LAYER} explicitly and accepts recognized local races only.
     * When {@link #RACE_LAYER} is present on the container but explicitly empty (e.g. during selection
     * or after a Heritage Orb clear), never falls back to other layers. Fallback to other layers is
     * permitted only for migrated saves where {@link #RACE_LAYER} is genuinely absent from the map.
     */
    private static ResourceLocation resolveRaceId(Player player) {
        try {
            IOriginContainer container = IOriginContainer.get(player).orElse(null);
            if (container == null) return null;

            Map<ResourceKey<OriginLayer>, ResourceKey<Origin>> origins = container.getOrigins();
            if (origins.containsKey(RACE_LAYER)) {
                ResourceKey<Origin> raceOrigin = container.getOrigin(RACE_LAYER);
                if (raceOrigin == null || EMPTY_ORIGIN.equals(raceOrigin)) {
                    return null;
                }
                ResourceLocation loc = raceOrigin.location();
                if (RunicRacesMod.MOD_ID.equals(loc.getNamespace())
                        && RaceRegistry.get(loc.getPath()).isPresent()) {
                    return loc;
                }
                return null;
            }

            // Fallback strictly for migrated/custom saves where runic_races:race layer itself is absent.
            for (ResourceKey<Origin> origin : origins.values()) {
                if (origin == null || EMPTY_ORIGIN.equals(origin)) continue;
                ResourceLocation loc = origin.location();
                if (RunicRacesMod.MOD_ID.equals(loc.getNamespace())
                        && !loc.getPath().startsWith("family_")
                        && RaceRegistry.get(loc.getPath()).isPresent()) {
                    return loc;
                }
            }
        } catch (Exception e) {
            RunicRacesMod.debug("[RunicRaces] Could not resolve race for {}: {}", player.getName().getString(), e.getMessage());
        }
        return null;
    }

    /** Drop memoized race on both sides (legacy helper). */
    public static void invalidate(UUID playerId) {
        SERVER_MEMO.remove(playerId);
        CLIENT_MEMO.remove(playerId);
    }

    /** Drop server-side memo for one player. */
    public static void invalidateServer(UUID playerId) {
        SERVER_MEMO.remove(playerId);
    }

    /** Drop client-side memo for one player (e.g. remote player leaves tracking). */
    public static void invalidateClient(UUID playerId) {
        CLIENT_MEMO.remove(playerId);
    }

    /** Drop server-side memos only (server stopping). */
    public static void clearServer() {
        SERVER_MEMO.clear();
    }

    /** Drop client-side memos only (client disconnect / level unload — never touches integrated server). */
    public static void clearClient() {
        CLIENT_MEMO.clear();
    }

    /** Drop every memoized race on both sides. */
    public static void clearAll() {
        SERVER_MEMO.clear();
        CLIENT_MEMO.clear();
    }

    public static int serverMemoCount() {
        return SERVER_MEMO.size();
    }

    public static int clientMemoCount() {
        return CLIENT_MEMO.size();
    }

    public static Optional<String> getRaceName(Player player) {
        return getRaceId(player).map(ResourceLocation::getPath);
    }

    public static boolean isRace(Player player, String raceName) {
        return getRaceName(player).map(name -> name.equals(raceName)).orElse(false);
    }

    public static boolean isFamily(Player player, String family) {
        return getRaceName(player).map(name -> getRaceFamily(name).equals(family)).orElse(false);
    }

    public static String getRaceFamily(String raceName) {
        return RaceRegistry.getFamily(raceName);
    }
}
