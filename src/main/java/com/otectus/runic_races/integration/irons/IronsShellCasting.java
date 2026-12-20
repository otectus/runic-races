package com.otectus.runic_races.integration.irons;

import com.otectus.runic_races.ability.AbilityService;
import com.otectus.runic_races.ability.ShellCasting;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.network.casting.CancelCastPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public final class IronsShellCasting {
    private static boolean registered = false;

    public static synchronized void register() throws ReflectiveOperationException {
        if (registered) return;
        // Preflight expected event & cancel packet signatures before registering.
        SpellPreCastEvent.class.getMethod("getEntity");
        SpellPreCastEvent.class.getMethod("setCanceled", boolean.class);
        CancelCastPacket.class.getMethod("cancelCast", ServerPlayer.class, boolean.class);
        MinecraftForge.EVENT_BUS.register(new IronsShellCasting());
        ShellCasting.addInterrupter("irons_spellbooks", p -> CancelCastPacket.cancelCast(p, true));
        registered = true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void cast(SpellPreCastEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && AbilityService.withdrawn(p)) {
            event.setCanceled(true);
        }
    }
}
