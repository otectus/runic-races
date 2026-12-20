package com.otectus.runic_races.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.runic_races.presentation.ProcDebounce;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import io.github.edwinmindcraft.apoli.api.power.configuration.ConfiguredEntityAction;
import io.github.edwinmindcraft.apoli.api.power.factory.EntityAction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Success-aware wrapper around {@link SummonMinionAction#trySummon} (RR-008).
 *
 * <p>Executes {@code success_action} (presentation + cooldown) only when at least one servant
 * spawns in a valid position; otherwise executes {@code denial_action} (debounced) without
 * consuming cooldown.
 */
public class CheckedSummonMinionAction extends EntityAction<CheckedSummonMinionAction.Configuration> {

    public record Configuration(
            String entity,
            int count,
            int durationTicks,
            double radius,
            Holder<ConfiguredEntityAction<?, ?>> successAction,
            Holder<ConfiguredEntityAction<?, ?>> denialAction
    ) implements IDynamicFeatureConfiguration {
        public static final Codec<Configuration> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        SummonMinionAction.ENTITY_CODEC.fieldOf("entity").forGetter(Configuration::entity),
                        Codec.intRange(1, 8).optionalFieldOf("count", 1).forGetter(Configuration::count),
                        Codec.intRange(1, 72000).optionalFieldOf("duration_ticks", 1200).forGetter(Configuration::durationTicks),
                        SummonMinionAction.RADIUS_CODEC.optionalFieldOf("radius", 2.5).forGetter(Configuration::radius),
                        ConfiguredEntityAction.required("success_action").forGetter(Configuration::successAction),
                        ConfiguredEntityAction.optional("denial_action").forGetter(Configuration::denialAction)
                ).apply(instance, Configuration::new)
        );
    }

    public CheckedSummonMinionAction() {
        super(Configuration.CODEC);
    }

    @Override
    public void execute(Configuration config, Entity entity) {
        if (!(entity instanceof ServerPlayer player)) return;
        int spawned = SummonMinionAction.trySummon(player, config.entity(), config.count(), config.durationTicks(), config.radius());
        if (spawned > 0) {
            ConfiguredEntityAction.execute(config.successAction(), player);
        } else if (config.denialAction() != null && config.denialAction().isBound()
                && ProcDebounce.tryAcquire(player, "summon_deny", 20)) {
            ConfiguredEntityAction.execute(config.denialAction(), player);
        }
    }
}
