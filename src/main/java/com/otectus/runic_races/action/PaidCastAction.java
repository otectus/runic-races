package com.otectus.runic_races.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.runic_races.presentation.ProcDebounce;
import com.otectus.runic_races.util.ManaHelper;
import com.otectus.runic_races.util.OriginsPowerHelper;
import com.otectus.runic_races.util.StaminaHelper;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import io.github.edwinmindcraft.apoli.api.power.configuration.ConfiguredEntityAction;
import io.github.edwinmindcraft.apoli.api.power.factory.EntityAction;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Optional;

/**
 * Transactional server-owned paid ability activation wrapper (RR-009).
 *
 * <p>Validates the player, optional cooldown resource readiness, and provider health BEFORE
 * committing a single atomic debit. Only genuine provider absence grants the shipped free
 * fallback; a present-but-incompatible provider fails closed with a localized denial. On
 * refusal, zero gameplay effects, zero debit, and zero cooldown are applied.
 */
public class PaidCastAction extends EntityAction<PaidCastAction.Configuration> {

    public enum SpendResult {
        /** Provider present and debit succeeded. */
        SPENT,
        /** Provider mod is not installed — shipped free fallback applies. */
        ABSENT,
        /** Provider present and healthy, but player lacks sufficient mana/stamina. */
        INSUFFICIENT,
        /** Provider mod is installed, but its API failed reflection/linkage — fail closed. */
        INCOMPATIBLE,
        /** Provider refused the debit after positive read or threw a transient error. */
        FAILED
    }

    public record Configuration(
            String resource,
            double amount,
            Optional<String> cooldownResource,
            Holder<ConfiguredEntityAction<?, ?>> successAction,
            Holder<ConfiguredEntityAction<?, ?>> denialAction
    ) implements IDynamicFeatureConfiguration {
        private static final Codec<String> RESOURCE_CODEC = Codec.STRING.comapFlatMap(
                s -> ("mana".equals(s) || "stamina".equals(s))
                        ? DataResult.success(s)
                        : DataResult.error(() -> "paid_cast: resource must be 'mana' or 'stamina', got '" + s + "'"),
                s -> s
        );
        private static final Codec<Double> AMOUNT_CODEC = Codec.DOUBLE.comapFlatMap(
                v -> (Double.isFinite(v) && v > 0.0 && v <= 10000.0)
                        ? DataResult.success(v)
                        : DataResult.error(() -> "paid_cast: amount must be finite and > 0, got " + v),
                v -> v
        );
        public static final Codec<Configuration> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        RESOURCE_CODEC.fieldOf("resource").forGetter(Configuration::resource),
                        AMOUNT_CODEC.fieldOf("amount").forGetter(Configuration::amount),
                        Codec.STRING.optionalFieldOf("cooldown_resource").forGetter(Configuration::cooldownResource),
                        ConfiguredEntityAction.required("success_action").forGetter(Configuration::successAction),
                        ConfiguredEntityAction.optional("denial_action").forGetter(Configuration::denialAction)
                ).apply(instance, Configuration::new)
        );
    }

    public PaidCastAction() {
        super(Configuration.CODEC);
    }

    @Override
    public void execute(Configuration config, Entity entity) {
        if (!(entity instanceof ServerPlayer player)) return;
        if (!player.isAlive() || player.isSpectator()) return;

        // Re-verify held cooldown resource readiness on the server before attempting debit.
        if (config.cooldownResource().isPresent()) {
            ResourceLocation cdId = ResourceLocation.tryParse(config.cooldownResource().get());
            if (cdId == null || !OriginsPowerHelper.isResourceReady(player, cdId)) {
                return;
            }
        }

        SpendResult result = switch (config.resource()) {
            case "mana" -> ManaHelper.trySpendMana(player, (float) config.amount());
            case "stamina" -> StaminaHelper.trySpendStamina(player, (int) Math.round(config.amount()));
            default -> SpendResult.FAILED;
        };

        switch (result) {
            case SPENT, ABSENT -> ConfiguredEntityAction.execute(config.successAction(), player);
            case INCOMPATIBLE -> {
                if (ProcDebounce.tryAcquire(player, "paid_deny", 20)) {
                    player.displayClientMessage(
                            Component.translatable("message.runic_races.denied.provider_incompatible")
                                    .withStyle(ChatFormatting.RED, ChatFormatting.BOLD),
                            true);
                }
            }
            case INSUFFICIENT, FAILED -> {
                if (ProcDebounce.tryAcquire(player, "paid_deny", 20)
                        && config.denialAction() != null && config.denialAction().isBound()) {
                    ConfiguredEntityAction.execute(config.denialAction(), player);
                }
            }
        }
    }
}
