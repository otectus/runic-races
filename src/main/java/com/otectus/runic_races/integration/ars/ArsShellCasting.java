package com.otectus.runic_races.integration.ars;

import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.otectus.runic_races.ability.AbilityService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public final class ArsShellCasting {
    private static boolean registered = false;

    public static synchronized void register() throws ReflectiveOperationException {
        if (registered) return;
        // Preflight expected event methods before registering on the Forge bus.
        SpellCastEvent.class.getMethod("getEntity");
        SpellCastEvent.class.getMethod("setCanceled", boolean.class);
        MinecraftForge.EVENT_BUS.register(new ArsShellCasting());
        registered = true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void cast(SpellCastEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && AbilityService.withdrawn(p)) {
            event.setCanceled(true);
        }
    }
}
