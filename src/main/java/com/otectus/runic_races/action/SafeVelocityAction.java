package com.otectus.runic_races.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.runic_races.ability.AbilityService;
import com.otectus.runic_races.presentation.ProcDebounce;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import io.github.edwinmindcraft.apoli.api.power.configuration.ConfiguredEntityAction;
import io.github.edwinmindcraft.apoli.api.power.factory.EntityAction;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Server-side movement precondition wrapper for the eight legacy {@code origins:add_velocity}
 * primaries (RR-021 #3).
 *
 * <p>Rejects passengers, sleepers, spectators, dead, and Shellfast-withdrawn players BEFORE any
 * resource debit, effect, velocity impulse, or cooldown write occurs. Leaves the cooldown ready
 * on failure and emits a debounced translated denial.
 */
public class SafeVelocityAction extends EntityAction<SafeVelocityAction.Configuration> {

    public record Configuration(
            Holder<ConfiguredEntityAction<?, ?>> successAction,
            Holder<ConfiguredEntityAction<?, ?>> denialAction
    ) implements IDynamicFeatureConfiguration {
        public static final Codec<Configuration> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        ConfiguredEntityAction.required("success_action").forGetter(Configuration::successAction),
                        ConfiguredEntityAction.optional("denial_action").forGetter(Configuration::denialAction)
                ).apply(instance, Configuration::new)
        );
    }

    public SafeVelocityAction() {
        super(Configuration.CODEC);
    }

    public static boolean canMove(ServerPlayer player) {
        return player.isAlive()
                && !player.isSpectator()
                && !player.isPassenger()
                && !player.isSleeping()
                && !AbilityService.withdrawn(player);
    }

    @Override
    public void execute(Configuration config, Entity entity) {
        if (!(entity instanceof ServerPlayer player)) return;
        if (!canMove(player)) {
            if (ProcDebounce.tryAcquire(player, "move_deny", 20)) {
                if (config.denialAction() != null && config.denialAction().isBound()) {
                    ConfiguredEntityAction.execute(config.denialAction(), player);
                } else {
                    player.displayClientMessage(Component.translatable("message.runic_races.denied.busy"), true);
                }
            }
            return;
        }
        ConfiguredEntityAction.execute(config.successAction(), player);
    }
}
