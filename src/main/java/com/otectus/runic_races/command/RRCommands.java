package com.otectus.runic_races.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.common.state.RaceStateFlags;
import com.otectus.runic_races.common.state.RaceStateTracker;
import com.otectus.runic_races.diagnostics.RRMetrics;
import com.otectus.runic_races.race.RaceDefinition;
import com.otectus.runic_races.race.RaceRegistry;
import com.otectus.runic_races.util.RaceHelper;
import io.github.edwinmindcraft.apoli.api.ApoliAPI;
import io.github.edwinmindcraft.apoli.api.component.IPowerContainer;
import io.github.edwinmindcraft.apoli.api.power.configuration.ConfiguredPower;
import io.github.edwinmindcraft.origins.api.OriginsAPI;
import io.github.edwinmindcraft.origins.api.origin.Origin;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.StringJoiner;
import java.util.TreeMap;

public class RRCommands {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("runicraces")
                .requires(source -> source.hasPermission(0))
                .then(Commands.literal("info")
                        .executes(RRCommands::infoSelf)
                        .then(Commands.argument("player", EntityArgument.player())
                                .requires(source -> source.hasPermission(2))
                                .executes(RRCommands::infoOther)))
                .then(Commands.literal("list")
                        .executes(RRCommands::listRaces))
                .then(Commands.literal("debug")
                        .requires(source -> source.hasPermission(2))
                        .executes(RRCommands::debug))
                .then(Commands.literal("validate")
                        .requires(source -> source.hasPermission(2))
                        .executes(RRCommands::validate))
                .then(Commands.literal("state")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(RRCommands::state)))
                .then(Commands.literal("diagnostics")
                        .requires(source -> source.hasPermission(2))
                        .executes(RRCommands::diagnostics)
                        .then(Commands.literal("reset")
                                .executes(RRCommands::resetDiagnostics)))
        );
    }

    /**
     * Aggregated server-cost counters since the last reset, plus the size of every
     * per-player structure Runic Races owns (all return to zero once every player leaves).
     */
    private static int diagnostics(CommandContext<CommandSourceStack> context) {
        double seconds = RRMetrics.windowSeconds();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(java.util.Locale.ROOT, "Runic Races diagnostics — %.1f s window\n", seconds));
        for (RRMetrics.Counter counter : RRMetrics.Counter.values()) {
            long value = RRMetrics.get(counter);
            sb.append(String.format(java.util.Locale.ROOT, "  %s: %d (%.2f/s)\n", counter.label(), value, value / seconds));
        }
        sb.append("Owned state: race-state players=").append(RaceStateTracker.trackedCount())
                .append(", race memos=").append(RaceHelper.serverMemoCount())
                .append(", ability sessions=").append(com.otectus.runic_races.ability.AbilityService.sessionCount())
                .append(", active wards=").append(com.otectus.runic_races.ability.AbilityService.wardCount())
                .append(", legacy cooldown players=").append(com.otectus.runic_races.ability.LegacyCooldownLedger.trackedCount())
                .append(", pending breaks=").append(com.otectus.runic_races.ability.AbilityEvents.pendingBreakCount())
                .append(", proc debounce players=").append(com.otectus.runic_races.presentation.ProcDebounce.trackedCount())
                .append(", flap guards=").append(com.otectus.runic_races.flight.FlightServerHandler.trackedCount())
                .append(", queued beats=").append(com.otectus.runic_races.presentation.PresentationScheduler.queuedBeats())
                .append(", pending cooldown syncs=").append(com.otectus.runic_races.network.CooldownSync.pendingCount());
        context.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    private static int resetDiagnostics(CommandContext<CommandSourceStack> context) {
        RRMetrics.reset();
        context.getSource().sendSuccess(() -> Component.literal("Runic Races diagnostics counters reset."), true);
        return 1;
    }

    private static int infoSelf(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) {
            context.getSource().sendFailure(Component.literal("This command must be run by a player."));
            return 0;
        }
        return showRaceInfo(context, player);
    }

    private static int infoOther(CommandContext<CommandSourceStack> context) {
        try {
            ServerPlayer player = EntityArgument.getPlayer(context, "player");
            return showRaceInfo(context, player);
        } catch (Exception e) {
            context.getSource().sendFailure(Component.literal("Player not found."));
            return 0;
        }
    }

    private static int showRaceInfo(CommandContext<CommandSourceStack> context, ServerPlayer player) {
        String raceId = RaceHelper.getRaceId(player).map(Object::toString).orElse("none selected");
        context.getSource().sendSuccess(() ->
                Component.literal(player.getName().getString() + "'s race: " + raceId), false);
        var session = com.otectus.runic_races.ability.AbilityService.session(player);
        if (session != null && session.tuning != null) {
            var snapshot = com.otectus.runic_races.network.AbilitySnapshot.of(player, session);
            String detail = "Ability: " + session.tuning.kind().path() + " | cooldown " + snapshot.cooldown() + "/" + snapshot.maximum()
                    + " ticks | state " + (snapshot.state().isEmpty() ? "ready" : snapshot.state())
                    + " | active " + snapshot.activeTicks() + " ticks | charges " + snapshot.charges() + " | guard " + snapshot.guard() + " HP"
                    + "\nEnvironment: dry=" + snapshot.dry() + ", cold=" + snapshot.cold() + ", sun=" + snapshot.sunlight()
                    + "\nEffective tuning: " + session.tuning.parameters();
            context.getSource().sendSuccess(() -> Component.literal(detail), false);
        }
        return 1;
    }

    private static final Map<String, String> FAMILY_COLORS = Map.of(
            "human", "\u00A7e",
            "elven", "\u00A7d",
            "dwarven", "\u00A78",
            "bestial", "\u00A7a",
            "faeborne", "\u00A7b",
            "undead", "\u00A75",
            "draconic", "\u00A7c",
            "orcish", "\u00A76",
            "goblinoid", "\u00A72"
    );

    private static int listRaces(CommandContext<CommandSourceStack> context) {
        StringBuilder sb = new StringBuilder();
        sb.append("\u00A76\u00A7lRunic Races \u00A7r\u00A77\u2014 ")
                .append(RaceRegistry.raceCount())
                .append(" races across ")
                .append(RaceRegistry.allFamilies().size())
                .append(" families\n");

        for (String family : RaceRegistry.allFamilies()) {
            String color = FAMILY_COLORS.getOrDefault(family, "\u00A7f");
            String familyDisplay = family.substring(0, 1).toUpperCase() + family.substring(1);
            sb.append(color).append(familyDisplay).append(":\u00A7r ");

            List<RaceDefinition> races = RaceRegistry.racesInFamily(family);
            StringJoiner joiner = new StringJoiner(", ");
            for (RaceDefinition race : races) {
                joiner.add(race.displayName());
            }
            sb.append(joiner).append("\n");
        }

        String message = sb.toString().stripTrailing();
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private static int debug(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) {
            context.getSource().sendFailure(Component.literal("This command must be run by a player."));
            return 0;
        }

        context.getSource().sendSuccess(() -> Component.literal(
                "§6[RunicRaces Debug]§r\n" +
                "Health: " + String.format("%.1f", player.getHealth()) + "/" + String.format("%.1f", player.getMaxHealth()) + "\n" +
                "Armor: " + player.getArmorValue() + "\n" +
                "Speed: " + String.format("%.4f", player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)) + "\n" +
                "Attack: " + String.format("%.2f", player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)) + "\n" +
                "Attack Speed: " + String.format("%.2f", player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED)) + "\n" +
                "Knockback Resist: " + String.format("%.2f", player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE)) + "\n" +
                "Luck: " + String.format("%.2f", player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.LUCK))
        ), false);
        return 1;
    }

    // === /runicraces validate ===

    /**
     * Server-side data validation for pack authors: checks every race in {@link RaceRegistry}
     * against the Origins/Apoli dynamic registries. Runs fine from the console (no player needed).
     */
    private static int validate(CommandContext<CommandSourceStack> context) {
        MinecraftServer server = context.getSource().getServer();

        // Origins and Apoli expose datapack registries through Calio.
        Registry<Origin> origins = OriginsAPI.getOriginsRegistry(server);
        // Apoli's configured-power dynamic registry, for dangling-power-id checks.
        Registry<ConfiguredPower<?, ?>> powers = ApoliAPI.getPowers(server);

        StringBuilder report = new StringBuilder("§6[RunicRaces Validate]§r\n");
        int passed = 0;
        int failed = 0;
        List<String> warnings = new ArrayList<>();

        for (RaceDefinition race : RaceRegistry.allRaces()) {
            List<String> problems = new ArrayList<>();
            ResourceLocation originId = new ResourceLocation(RunicRacesMod.MOD_ID, race.name());

            Origin origin = origins.get(originId);
            if (origin == null) {
                problems.add("origin " + originId + " not registered");
            } else {
                // Preferred source of truth: the power list on the registry entry itself.
                List<ResourceLocation> powerIds = new ArrayList<>();
                java.util.Set<ResourceLocation> uniquePowerIds = new java.util.LinkedHashSet<>();
                int inlinePowers = 0;
                for (HolderSet<ConfiguredPower<?, ?>> set : origin.getPowers()) {
                    for (Holder<ConfiguredPower<?, ?>> holder : set) {
                        Optional<ResourceKey<ConfiguredPower<?, ?>>> key = holder.unwrapKey();
                        if (key.isPresent()) {
                            ResourceLocation loc = key.get().location();
                            powerIds.add(loc);
                            if (!uniquePowerIds.add(loc)) {
                                problems.add("duplicate power holder " + loc);
                            }
                        } else {
                            inlinePowers++; // direct/inline holder — present by construction
                        }
                    }
                }
                int total = powerIds.size() + inlinePowers;
                if (total != 3) {
                    problems.add("expected 3 powers, origin lists " + total);
                }
                for (ResourceLocation powerId : powerIds) {
                    if (!powers.containsKey(powerId)) {
                        problems.add("dangling power " + powerId + " (not in Apoli power registry)");
                    }
                }
                // Verify the primary active bundle has a bound cooldown_timer and expected active child factory.
                if (!powerIds.isEmpty()) {
                    ResourceLocation activeBundle = powerIds.get(0);
                    ResourceLocation timerId = new ResourceLocation(activeBundle.getNamespace(),
                            activeBundle.getPath() + "_cooldown_timer");
                    ResourceLocation activeChildId = new ResourceLocation(activeBundle.getNamespace(),
                            activeBundle.getPath() + "_active_ability");
                    if (!powers.containsKey(timerId)) {
                        problems.add("missing bound cooldown resource " + timerId);
                    }
                    ConfiguredPower<?, ?> activeChild = powers.get(activeChildId);
                    if (activeChild == null) {
                        problems.add("missing bound active child " + activeChildId);
                    } else {
                        boolean isExpansion = com.otectus.runic_races.ability.AbilityKind.forRace(race.name()).isPresent();
                        boolean hasRacialAbility = activeChild.getConfiguration() instanceof com.otectus.runic_races.ability.AbilityTuning;
                        if (isExpansion && !hasRacialAbility) {
                            problems.add("expected runic_races:racial_ability factory on " + activeChildId);
                        } else if (!isExpansion && hasRacialAbility) {
                            problems.add("unexpected runic_races:racial_ability factory on A-path " + activeChildId);
                        }
                    }
                }
            }

            if (problems.isEmpty()) {
                passed++;
                report.append("§a✓§r ").append(race.name()).append("\n");
            } else {
                failed++;
                report.append("§c✗ ").append(race.name()).append("§r — ")
                        .append(String.join("; ", problems)).append("\n");
            }
        }

        // Check for optional cross-pack additions inside runic_races:race layer as informational warnings.
        for (ResourceLocation id : origins.keySet()) {
            if (RunicRacesMod.MOD_ID.equals(id.getNamespace())) {
                String path = id.getPath();
                if (!path.startsWith("family_") && RaceRegistry.get(path).isEmpty()) {
                    warnings.add("additional origin in runic_races namespace not in RaceRegistry: " + id);
                }
            }
        }

        report.append("§7Totals: ").append(passed).append(" passed, ")
                .append(failed).append(" failed, ")
                .append(RaceRegistry.raceCount()).append(" races checked.");
        for (String warning : warnings) {
            report.append("\n§e⚠ ").append(warning).append("§r");
        }

        // Resource-gating posture: fail-open with the backing mod absent means every
        // mana/stamina gate reads infinite — costs are free. Ops should see that here,
        // not discover it from players.
        if (!com.otectus.runic_races.config.RRServerConfig.FAIL_CLOSED_WHEN_RESOURCE_MOD_MISSING.get()) {
            if (!com.otectus.runic_races.util.ManaHelper.isAvailable()) {
                report.append("\n§e⚠ fail-open + Iron's Spellbooks absent: mana-gated costs are FREE.§r");
            }
            if (!com.otectus.runic_races.util.StaminaHelper.isAvailable()) {
                report.append("\n§e⚠ fail-open + Feather's absent: stamina-gated costs are FREE.§r");
            }
        }

        String message = report.toString();
        if (failed > 0) {
            context.getSource().sendFailure(Component.literal(message));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    // === /runicraces state <player> ===

    /** Mirrors RacialEventHandler.REAPER_REVIVAL_CD_TICKS (30 minutes). */
    private static final int REAPER_REVIVAL_CD_TICKS = 36000;

    private static int state(CommandContext<CommandSourceStack> context) {
        try {
            ServerPlayer player = EntityArgument.getPlayer(context, "player");
            return showState(context, player);
        } catch (Exception e) {
            context.getSource().sendFailure(Component.literal("Player not found."));
            return 0;
        }
    }

    private static int showState(CommandContext<CommandSourceStack> context, ServerPlayer player) {
        StringBuilder sb = new StringBuilder();
        sb.append("§6[RunicRaces State] §r").append(player.getName().getString()).append("\n");

        // Race + family
        Optional<ResourceLocation> raceId = RaceHelper.getRaceId(player);
        String raceName = raceId.map(ResourceLocation::getPath).orElse(null);
        sb.append("Race: ").append(raceId.map(Object::toString).orElse("none selected"));
        if (raceName != null) {
            sb.append(" (family: ").append(RaceRegistry.getFamily(raceName)).append(")");
        }
        sb.append("\n");

        // Transient state flags (bitfield)
        int flags = RaceStateTracker.get(player);
        StringJoiner flagNames = new StringJoiner(", ");
        for (RaceStateFlags flag : RaceStateFlags.values()) {
            if (flag.isSet(flags)) {
                flagNames.add(flag.name());
            }
        }
        sb.append("State flags (0x").append(Integer.toHexString(flags)).append("): ")
                .append(flags == 0 ? "none" : flagNames.toString()).append("\n");

        // Persistent data
        CompoundTag data = player.getPersistentData();
        sb.append("Adaptation stacks: ").append(data.getInt("runic_races:human_adapt_stacks")).append("\n");
        if (data.contains("runic_races:revenant_revival_cd")) {
            long stampedAt = data.getLong("runic_races:revenant_revival_cd");
            long elapsed = player.level().getGameTime() - stampedAt;
            long remaining = Math.max(0, REAPER_REVIVAL_CD_TICKS - elapsed);
            sb.append("Reaper revival cooldown: ").append(remaining).append(" ticks remaining (")
                    .append(remaining / 20).append("s)\n");
        }
        if (data.contains("runic_races:last_synced_race")) {
            sb.append("Last synced race: ").append(data.getString("runic_races:last_synced_race")).append("\n");
        }

        // All runic_races cooldown resources currently on the player's Apoli power container.
        Map<String, String> cooldowns = new TreeMap<>();
        IPowerContainer container = IPowerContainer.get(player).orElse(null);
        if (container != null) {
            for (Holder<ConfiguredPower<?, ?>> holder : container.getPowers()) {
                if (holder == null || !holder.isBound()) {
                    continue;
                }
                Optional<ResourceKey<ConfiguredPower<?, ?>>> key = holder.unwrapKey();
                if (key.isEmpty()) {
                    continue;
                }
                ResourceLocation id = key.get().location();
                if (!RunicRacesMod.MOD_ID.equals(id.getNamespace()) || !id.getPath().endsWith("_cooldown_timer")) {
                    continue;
                }
                OptionalInt value = holder.value().getValue(player);
                cooldowns.put(id.getPath(), value.isPresent() ? String.valueOf(value.getAsInt()) : "<no value>");
            }
        }
        sb.append("Cooldown resources:");
        if (cooldowns.isEmpty()) {
            sb.append(" none");
        } else {
            for (Map.Entry<String, String> entry : cooldowns.entrySet()) {
                sb.append("\n  ").append(entry.getKey()).append(": ").append(entry.getValue());
            }
        }

        String message = sb.toString().stripTrailing();
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }
}
