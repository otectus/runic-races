package com.otectus.runic_races.client;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.client.particle.RunicParticle;
import com.otectus.runic_races.client.render.WingModel;
import com.otectus.runic_races.client.render.WingRenderLayer;
import com.otectus.runic_races.config.RRClientConfig;
import com.otectus.runic_races.registry.ModEntities;
import com.otectus.runic_races.registry.ModParticles;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.ZombieRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

@Mod.EventBusSubscriber(modid = RunicRacesMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ClientEvents {

    @SubscribeEvent
    public static void onConfigLoading(ModConfigEvent.Loading event) {
        RRClientConfig.applyPendingMigration(event.getConfig());
    }

    @SubscribeEvent
    public static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) rm -> {
            RacialCooldownOverlay.onResourceReload();
        });
    }

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        var root = ModList.get().getModFileById(RunicRacesMod.MOD_ID).getFile()
                .findResource("builtin_packs", "pixel_abilities");
        event.addRepositorySource(consumer -> {
            Pack pack = Pack.readMetaAndCreate("runic_races_pixel_abilities",
                    Component.translatable("pack.runic_races.pixel_abilities.title"), false,
                    id -> new PathPackResources(id, root, true), PackType.CLIENT_RESOURCES,
                    Pack.Position.TOP, PackSource.create(PackSource.BUILT_IN::decorate, false));
            if (pack != null) consumer.accept(pack);
        });
    }

    @SubscribeEvent
    public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
        // Unified composite HUD (cooldown slots + status lines + state runes) — RR-014.
        event.registerAbove(
                VanillaGuiOverlay.HOTBAR.id(),
                "racial_cooldowns",
                new RacialCooldownOverlay()
        );
        RunicRacesMod.LOGGER.info("[RunicRaces] Registered unified racial HUD overlay (cooldowns + status + state runes)");
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(RRKeyBindings.FLAP);
        event.register(RRKeyBindings.CANCEL_GLIDE);
        RunicRacesMod.LOGGER.info("[RunicRaces] Registered flight keybinds (flap, cancel_glide — both unbound by default)");
    }

    @SubscribeEvent
    public static void onRegisterLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(WingRenderLayer.WING_MODEL_LAYER, WingModel::createLayer);
        RunicRacesMod.LOGGER.info("[RunicRaces] Registered wing model layer definition");
    }

    @SubscribeEvent
    public static void onRegisterParticleProviders(net.minecraftforge.client.event.RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.RUNE_GLYPH.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.RUNE));
        event.registerSpriteSet(ModParticles.SOUL_WISP.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.WISP));
        event.registerSpriteSet(ModParticles.FAE_SPARKLE.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.SPARKLE));
        event.registerSpriteSet(ModParticles.EMBER_SCALE.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.EMBER));
        event.registerSpriteSet(ModParticles.FROST_MOTE.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.MOTE));
        event.registerSpriteSet(ModParticles.VENOM_DRIP.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.DRIP));
        event.registerSpriteSet(ModParticles.WEB_STRAND.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.STRAND));
        event.registerSpriteSet(ModParticles.LEAF_PETAL.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.LEAF));
        event.registerSpriteSet(ModParticles.FEATHER_DOWN.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.LEAF));
        event.registerSpriteSet(ModParticles.SHADOW_WISP.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.SHADE));
        event.registerSpriteSet(ModParticles.FOXFIRE.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.FOXFIRE));
        event.registerSpriteSet(ModParticles.ARCANE_GLINT.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.SPARKLE));
        event.registerSpriteSet(ModParticles.BONE_CHIP.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.CHIP));
        event.registerSpriteSet(ModParticles.MIRROR_SHARD.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.SHARD));
        event.registerSpriteSet(ModParticles.MOON_SLIVER.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.MOTE));
        event.registerSpriteSet(ModParticles.ROCK_CHIP.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.CHIP));
        event.registerSpriteSet(ModParticles.POLLEN_MOTE.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.LEAF));
        event.registerSpriteSet(ModParticles.GALE_STREAK.get(), s -> new RunicParticle.Provider(s, RunicParticle.Behavior.STREAK));
        RunicRacesMod.LOGGER.info("[RunicRaces] Registered {} custom particle providers", 18);
    }

    @SubscribeEvent
    public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.GRAVE_SERVANT.get(), ZombieRenderer::new);
    }

    @SuppressWarnings("unchecked")
    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        EntityModelSet modelSet = event.getEntityModels();
        for (String skin : event.getSkins()) {
            LivingEntityRenderer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> renderer =
                    (LivingEntityRenderer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>)
                            (LivingEntityRenderer<?, ?>) event.getSkin(skin);
            if (renderer != null) {
                renderer.addLayer(new WingRenderLayer(renderer, modelSet));
            }
        }
        RunicRacesMod.LOGGER.info("[RunicRaces] Added wing render layer to all player skins");
    }
}
