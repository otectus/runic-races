package com.otectus.runic_races.item;

import com.otectus.runic_races.util.RaceHelper;
import io.github.edwinmindcraft.origins.api.capabilities.IOriginContainer;
import io.github.edwinmindcraft.origins.common.OriginsCommon;
import io.github.edwinmindcraft.origins.common.network.S2COpenOriginScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The Heritage Orb: re-opens heritage and race selection and nothing else.
 *
 * <p>Origins' own Orb of Origin empties every active layer at once, which would also reset a class
 * chosen on a later layer (RunicClasses' {@code runicclasses:class}). This orb mirrors that item step
 * for step on the family and race layers only: empty both, re-check auto-choosing layers, send the
 * container sync and Origins' {@code S2COpenOriginScreen}, then synchronise. The client opens every
 * active layer without an origin, which is heritage then race, and Origins' normal confirm path does
 * the rest. Sending the open-screen packet is valid here, unlike from the Back button, because no screen
 * is open while an item is being used.
 *
 * <p>Refused unless heritage and race are both chosen, so it can never be spent mid-selection.
 * Consumed on use unless the player is in creative, like Origins' orb.
 */
public class HeritageOrbItem extends Item {

    public HeritageOrbItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        IOriginContainer container = IOriginContainer.get(serverPlayer).resolve().orElse(null);
        if (container == null || !container.hasOrigin(RaceHelper.FAMILY_LAYER) || !container.hasOrigin(RaceHelper.RACE_LAYER)) {
            serverPlayer.displayClientMessage(Component.translatable("message.runic_races.heritage_orb.incomplete")
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }
        container.setOrigin(RaceHelper.FAMILY_LAYER, RaceHelper.EMPTY_ORIGIN);
        container.setOrigin(RaceHelper.RACE_LAYER, RaceHelper.EMPTY_ORIGIN);
        RaceHelper.invalidateServer(serverPlayer.getUUID());
        com.otectus.runic_races.ability.AbilityService.reconcileIdentity(serverPlayer);
        container.checkAutoChoosingLayers(false);
        PacketDistributor.PacketTarget target = PacketDistributor.PLAYER.with(() -> serverPlayer);
        OriginsCommon.CHANNEL.send(target, container.getSynchronizationPacket());
        OriginsCommon.CHANNEL.send(target, new S2COpenOriginScreen(false));
        container.synchronize();
        if (!player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.runic_races.heritage_orb.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
