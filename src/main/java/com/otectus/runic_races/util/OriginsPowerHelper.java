package com.otectus.runic_races.util;

import com.otectus.runic_races.RunicRacesMod;
import io.github.edwinmindcraft.apoli.api.component.IPowerContainer;
import io.github.edwinmindcraft.apoli.api.power.configuration.ConfiguredPower;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.OptionalInt;

/**
 * Shared utilities for reading/writing Origins power resource values via Apoli API.
 */
public final class OriginsPowerHelper {

    private OriginsPowerHelper() {}

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static boolean isResourceReady(ServerPlayer player, ResourceLocation powerId) {
        IPowerContainer container = IPowerContainer.get(player).orElse(null);
        if (container == null || !container.hasPower(powerId)) {
            RunicRacesMod.debug("[RunicRaces] isResourceReady fail-closed: power {} not found for {}",
                    powerId, player.getName().getString());
            return false;
        }

        Holder holder = container.getPower(powerId);
        if (holder == null || !holder.isBound()) {
            RunicRacesMod.debug("[RunicRaces] isResourceReady fail-closed: holder unbound for power {} on {}",
                    powerId, player.getName().getString());
            return false;
        }

        ConfiguredPower configuredPower = (ConfiguredPower) holder.value();
        OptionalInt value = configuredPower.getValue(player);
        if (value.isEmpty()) {
            // Fail closed, consistent with the container/holder guards above: a resource
            // power whose value provider is misconfigured should not read as "ready".
            RunicRacesMod.debug("[RunicRaces] isResourceReady fail-closed: power {} has no value for {}",
                    powerId, player.getName().getString());
            return false;
        }
        return value.getAsInt() <= 0;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void setResourceValue(ServerPlayer player, ResourceLocation powerId, int value) {
        assignResource(player, powerId, value, true);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void assignResource(ServerPlayer player, ResourceLocation powerId, int value, boolean sync) {
        IPowerContainer container = IPowerContainer.get(player).orElse(null);
        if (container == null || !container.hasPower(powerId)) {
            return;
        }

        Holder holder = container.getPower(powerId);
        if (holder == null || !holder.isBound()) {
            return;
        }

        ConfiguredPower configuredPower = (ConfiguredPower) holder.value();
        configuredPower.assign(player, value);
        com.otectus.runic_races.ability.LegacyCooldownLedger.record(player, powerId, value);
        if (sync) container.sync();
    }
}
