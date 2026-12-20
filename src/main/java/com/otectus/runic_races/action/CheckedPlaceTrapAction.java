package com.otectus.runic_races.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.runic_races.block.TrapMarkerBlockEntity;
import com.otectus.runic_races.presentation.ProcDebounce;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import io.github.edwinmindcraft.apoli.api.power.configuration.ConfiguredEntityAction;
import io.github.edwinmindcraft.apoli.api.power.factory.EntityAction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Success-aware wrapper around {@link PlaceTrapAction#tryPlace} (RR-008).
 *
 * <p>Executes {@code success_action} only when trap placement actually succeeds, and
 * {@code denial_action} (debounced) when placement is blocked by terrain, fluids, or claims.
 */
public class CheckedPlaceTrapAction extends EntityAction<CheckedPlaceTrapAction.Configuration> {

    public record Configuration(
            int durationTicks,
            String kind,
            Holder<ConfiguredEntityAction<?, ?>> successAction,
            Holder<ConfiguredEntityAction<?, ?>> denialAction
    ) implements IDynamicFeatureConfiguration {
        public static final Codec<Configuration> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        Codec.intRange(1, 72000).optionalFieldOf("duration_ticks", TrapMarkerBlockEntity.DEFAULT_DURATION_TICKS)
                                .forGetter(Configuration::durationTicks),
                        PlaceTrapAction.KIND_CODEC.optionalFieldOf("kind", TrapMarkerBlockEntity.KIND_WEB)
                                .forGetter(Configuration::kind),
                        ConfiguredEntityAction.optional("success_action").forGetter(Configuration::successAction),
                        ConfiguredEntityAction.optional("denial_action").forGetter(Configuration::denialAction)
                ).apply(instance, Configuration::new)
        );
    }

    public CheckedPlaceTrapAction() {
        super(Configuration.CODEC);
    }

    @Override
    public void execute(Configuration config, Entity entity) {
        if (!(entity instanceof ServerPlayer player)) return;
        if (PlaceTrapAction.tryPlace(player, config.durationTicks(), config.kind())) {
            if (config.successAction() != null && config.successAction().isBound()) {
                ConfiguredEntityAction.execute(config.successAction(), player);
            }
        } else if (config.denialAction() != null && config.denialAction().isBound()
                && ProcDebounce.tryAcquire(player, "trap_deny_" + config.kind(), 20)) {
            ConfiguredEntityAction.execute(config.denialAction(), player);
        }
    }
}
