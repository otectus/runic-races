package com.otectus.runic_races.integration.curios;

import com.google.common.collect.ImmutableMultimap;
import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.config.RRServerConfig;
import com.otectus.runic_races.integration.ModIntegration;
import com.otectus.runic_races.race.RaceDefinition;
import com.otectus.runic_races.race.RaceRegistry;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Optional Curios slot grants use its Multimap inventory API and retain unrelated modifiers and stacks. */
public class CuriosIntegration implements ModIntegration {

    public static final String CURIOS_RETRY_KEY = "runic_races:curios_slot_retry";
    private static final int MAX_RETRIES = 5;

    @Override
    public void init() {
        RunicRacesMod.LOGGER.info("[RunicRaces] Curios integration initialized — slot grants active");
    }

    @Override
    public String getName() {
        return "Curios";
    }

    @Override
    public void syncPlayer(ServerPlayer player) {
        applySlotGrants(player);
    }

    private void applySlotGrants(ServerPlayer player) {
        String race = RaceHelper.getRaceName(player).orElse(null);

        Map<UUID, RaceDefinition.SlotGrant> desired = new HashMap<>();
        if (race != null && RRServerConfig.CURIOS_INTEGRATION.get()) {
            for (RaceDefinition.SlotGrant grant : RaceRegistry.getSlotGrantList(race)) {
                desired.put(grant.uuid(), grant);
            }
        }

        CuriosApi.getCuriosInventory(player).ifPresent(inventory -> {
            boolean changed = false;
            boolean deferred = false;
            Set<ICurioStacksHandler> updated = new HashSet<>();

            for (RaceDefinition.SlotGrant grant : RaceRegistry.allSlotGrants()) {
                ICurioStacksHandler stacks = inventory.getStacksHandler(grant.slotId()).orElse(null);
                if (stacks == null) continue;
                AttributeModifier old = stacks.getModifiers().get(grant.uuid());
                RaceDefinition.SlotGrant wanted = desired.get(grant.uuid());
                if (wanted != null && old != null && old.getAmount() == wanted.amount()
                        && old.getOperation() == AttributeModifier.Operation.ADDITION) {
                    continue;
                }
                if (old == null && wanted == null) {
                    continue;
                }

                // Only the Multimap forms exist in every Curios API we meet (native Curios 5.x and Accessories compat).
                if (old != null && wanted == null) {
                    // Snapshot the modifier we are removing so we can restore it if invalid-stack recovery fails.
                    try {
                        inventory.removeSlotModifiers(ImmutableMultimap.of(grant.slotId(),
                                new AttributeModifier(grant.uuid(), "", 0, AttributeModifier.Operation.ADDITION)));
                        changed = true;
                        updated.add(stacks);
                    } catch (RuntimeException e) {
                        deferred = true;
                        deferRemoval(player, grant.slotId(), e);
                    }
                } else {
                    if (old != null) {
                        inventory.removeSlotModifiers(ImmutableMultimap.of(grant.slotId(),
                                new AttributeModifier(grant.uuid(), "", 0, AttributeModifier.Operation.ADDITION)));
                        changed = true;
                    }
                    if (wanted != null) {
                        inventory.addTransientSlotModifiers(ImmutableMultimap.of(wanted.slotId(),
                                new AttributeModifier(wanted.uuid(), "Runic Races " + wanted.slotId(),
                                        wanted.amount(), AttributeModifier.Operation.ADDITION)));
                        changed = true;
                    }
                    updated.add(stacks);
                }
            }

            if (changed) {
                try {
                    updated.forEach(ICurioStacksHandler::update);
                    inventory.handleInvalidStacks();
                } catch (RuntimeException e) {
                    // Never silently discard occupied stacks if a third-party compat layer fails invalid-stack drainage.
                    deferred = true;
                    deferRemoval(player, "curios", e);
                }
            }

            if (!deferred) {
                player.getPersistentData().remove(CURIOS_RETRY_KEY);
            }
        });
    }

    private static void deferRemoval(ServerPlayer player, String slotId, RuntimeException cause) {
        int retries = player.getPersistentData().getInt(CURIOS_RETRY_KEY);
        if (retries < MAX_RETRIES) {
            player.getPersistentData().putInt(CURIOS_RETRY_KEY, retries + 1);
        }
        if (retries == 0) {
            player.displayClientMessage(Component.translatable("message.runic_races.curios_slot_occupied"), true);
            RunicRacesMod.LOGGER.warn(
                    "[RunicRaces] Deferred Curios '{}' slot removal for {} to protect occupied items: {}",
                    slotId, player.getGameProfile().getName(), cause.getMessage());
        }
    }
}
