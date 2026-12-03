package com.otectus.runic_races.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = ForgeGui.class, remap = false)
public abstract class AirHudMixin {
    @Shadow public abstract Minecraft getMinecraft();

    @ModifyConstant(method = "renderAir", constant = @Constant(intValue = 300), require = 1)
    private int runic$refillThreshold(int vanillaCapacity) {
        return getMinecraft().getCameraEntity() instanceof Player player ? player.getMaxAirSupply() : vanillaCapacity;
    }

    @ModifyConstant(method = "renderAir", constant = @Constant(doubleValue = 300.0), require = 2)
    private double runic$bubbleCapacity(double vanillaCapacity) {
        return runic$refillThreshold((int) vanillaCapacity);
    }
}
