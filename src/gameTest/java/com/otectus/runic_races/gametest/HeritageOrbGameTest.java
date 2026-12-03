package com.otectus.runic_races.gametest;

import com.mojang.authlib.GameProfile;
import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.race.RaceRegistry;
import com.otectus.runic_races.registry.ModItems;
import com.otectus.runic_races.util.RaceHelper;
import io.github.edwinmindcraft.origins.api.OriginsAPI;
import io.github.edwinmindcraft.origins.api.capabilities.IOriginContainer;
import io.github.edwinmindcraft.origins.api.origin.Origin;
import io.github.edwinmindcraft.origins.api.origin.OriginLayer;
import io.github.edwinmindcraft.origins.api.registry.OriginsDynamicRegistries;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Heritage Orb (1.7.3): refused mid-selection, empties exactly the family and race layers (any
 * other active layer, such as a class layer, keeps its origin), consumed in survival, kept in creative.
 */
@GameTestHolder("runic_races")
@PrefixGameTestTemplate(false)
public final class HeritageOrbGameTest {

    /** A server player whose connection swallows packets, so the orb's sends have somewhere to go. */
    private static final class Quiet extends ServerPlayer {
        Quiet(ServerLevel level, String name) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), name));
            connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) {}
                @Override public void send(Packet<?> packet, PacketSendListener listener) {}
            };
        }
    }

    private static ResourceKey<Origin> origin(String path) {
        return ResourceKey.create(OriginsDynamicRegistries.ORIGINS_REGISTRY, new ResourceLocation(RunicRacesMod.MOD_ID, path));
    }

    private static Quiet player(GameTestHelper h, String name, boolean withRace) {
        Quiet p = new Quiet(h.getLevel(), name);
        IOriginContainer origins = IOriginContainer.get(p).orElseThrow(() -> new AssertionError("Origins capability absent"));
        origins.setOrigin(RaceHelper.FAMILY_LAYER, origin("family_" + RaceRegistry.getFamily("primian")));
        if (withRace) origins.setOrigin(RaceHelper.RACE_LAYER, origin("primian"));
        // Any other active layer (a pack's or another mod's) gets an origin too, to prove it is left alone.
        for (Holder.Reference<OriginLayer> layer : OriginsAPI.getActiveLayers()) {
            if (origins.hasOrigin(layer) || layer.key().equals(RaceHelper.RACE_LAYER)) continue;
            for (Holder<Origin> option : layer.value().origins(p)) {
                if (option.unwrapKey().isPresent() && option.value().isChoosable()) {
                    origins.setOrigin(layer.key(), option.unwrapKey().get());
                    break;
                }
            }
        }
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.HERITAGE_ORB.get()));
        return p;
    }

    private static void use(Quiet p) {
        p.getMainHandItem().use(p.level(), p, InteractionHand.MAIN_HAND);
    }

    @GameTest(templateNamespace = "runic_races", template = "empty")
    public static void refusedMidSelection(GameTestHelper h) {
        Quiet p = player(h, "orb_mid", false);
        use(p);
        IOriginContainer origins = IOriginContainer.get(p).orElseThrow(AssertionError::new);
        h.assertTrue(p.getMainHandItem().getCount() == 1, "an orb used before a race is chosen must not be consumed");
        h.assertTrue(origins.hasOrigin(RaceHelper.FAMILY_LAYER), "a refused orb must not clear the heritage");
        h.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty")
    public static void clearsExactlyHeritageAndRace(GameTestHelper h) {
        Quiet p = player(h, "orb_clear", true);
        p.setGameMode(GameType.SURVIVAL);
        IOriginContainer origins = IOriginContainer.get(p).orElseThrow(AssertionError::new);
        Map<ResourceKey<OriginLayer>, ResourceKey<Origin>> others = new HashMap<>(origins.getOrigins());
        others.remove(RaceHelper.FAMILY_LAYER);
        others.remove(RaceHelper.RACE_LAYER);
        use(p);
        h.assertTrue(!origins.hasOrigin(RaceHelper.FAMILY_LAYER), "the heritage must be cleared");
        h.assertTrue(!origins.hasOrigin(RaceHelper.RACE_LAYER), "the race must be cleared");
        for (Map.Entry<ResourceKey<OriginLayer>, ResourceKey<Origin>> entry : others.entrySet()) {
            h.assertTrue(entry.getValue().equals(origins.getOrigin(entry.getKey())),
                    "layer " + entry.getKey().location() + " must be left alone");
        }
        h.assertTrue(p.getMainHandItem().isEmpty(), "the orb must be consumed in survival");
        h.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty")
    public static void keptInCreative(GameTestHelper h) {
        Quiet p = player(h, "orb_creative", true);
        p.setGameMode(GameType.CREATIVE);
        use(p);
        h.assertTrue(p.getMainHandItem().getCount() == 1, "the orb must be kept in creative");
        h.succeed();
    }
}
