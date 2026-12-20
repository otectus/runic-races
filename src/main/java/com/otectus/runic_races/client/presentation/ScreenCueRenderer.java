package com.otectus.runic_races.client.presentation;

import com.mojang.blaze3d.systems.RenderSystem;
import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.config.RRClientConfig;
import com.otectus.runic_races.presentation.CueType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumMap;
import java.util.Map;

/**
 * Client-side renderer for {@link CueType} screen overlays (RR-015, RR-030).
 *
 * <p>Honors independent {@code screenCues}, {@code screenCueIntensity}, {@code simpleCues},
 * {@code heavyEffects}, {@code cameraShake}, and {@code fovEffects}. Clears active cues on
 * logout, client-level unload, and local player replacement so no flash, shake, or FOV kick
 * carries across worlds.
 */
@Mod.EventBusSubscriber(modid = RunicRacesMod.MOD_ID, value = Dist.CLIENT)
public final class ScreenCueRenderer {

    private static final Map<CueType, ActiveCue> ACTIVE = new EnumMap<>(CueType.class);
    private static int lastPlayerEntityId = -1;

    private static final ResourceLocation VIGNETTE_TEX =
            new ResourceLocation(RunicRacesMod.MOD_ID, "textures/gui/overlay/vignette_radial.png");
    private static final ResourceLocation RIME_TEX =
            new ResourceLocation(RunicRacesMod.MOD_ID, "textures/gui/overlay/frost_rime.png");
    private static final ResourceLocation HAZE_TEX =
            new ResourceLocation(RunicRacesMod.MOD_ID, "textures/gui/overlay/heat_haze.png");

    private ScreenCueRenderer() {}

    /** Clears all active screen cues, camera shake, and FOV kicks (RR-015). */
    public static void reset() {
        ACTIVE.clear();
        lastPlayerEntityId = -1;
    }

    public static void enqueue(CueType cue, int durationTicks) {
        if (cue == null || durationTicks <= 0) return;
        float intensity = RRClientConfig.SCREEN_CUE_INTENSITY.get().floatValue();
        if (intensity <= 0f) return;

        // Shake and FOV kicks read ACTIVE even when overlay drawing is off, unless disabled individually.
        boolean needsEntry = RRClientConfig.SCREEN_CUES_ENABLED.get()
                || (cue == CueType.SHAKE && RRClientConfig.CAMERA_SHAKE_ENABLED.get())
                || (RRClientConfig.FOV_EFFECTS_ENABLED.get() && hasFovContribution(cue));
        if (!needsEntry) return;

        ACTIVE.put(cue, new ActiveCue(durationTicks, durationTicks));
        spawnHeavyFlourish(cue, intensity);
    }

    private static boolean hasFovContribution(CueType cue) {
        return cue == CueType.HEAT_SHIMMER || cue == CueType.WIND_STREAK
                || cue == CueType.SHAKE || cue == CueType.FREEZE_FRAME;
    }

    /**
     * Client-only theatrical extra for mythic cues, strictly gated on {@code heavyEffects},
     * {@code screenCues}, {@code screenCueIntensity > 0}, and {@code ambient.particleDensity > 0} (RR-030).
     */
    private static void spawnHeavyFlourish(CueType cue, float intensity) {
        if (!RRClientConfig.HEAVY_EFFECTS_ENABLED.get()) return;
        if (!RRClientConfig.SCREEN_CUES_ENABLED.get()) return;
        if (RRClientConfig.SIMPLE_CUES.get()) return;
        double density = RRClientConfig.AMBIENT_PARTICLE_DENSITY.get();
        if (intensity <= 0f || density <= 0.0) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        net.minecraft.core.particles.ParticleOptions particle = switch (cue) {
            case LIFE_RUNE_FLASH -> com.otectus.runic_races.registry.ModParticles.FAE_SPARKLE.get();
            case VIGNETTE_PULSE -> com.otectus.runic_races.registry.ModParticles.SOUL_WISP.get();
            default -> null;
        };
        if (particle == null) return;

        int count = Math.max(4, Math.min(24, (int) Math.round(24 * Math.min(1.0, density) * intensity)));
        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();
        for (int i = 0; i < count; i++) {
            double frac = i / (double) count;
            double angle = frac * Math.PI * 4;
            double radius = 0.9;
            mc.level.addParticle(particle,
                    px + Math.cos(angle) * radius,
                    py + 0.1 + frac * 2.2,
                    pz + Math.sin(angle) * radius,
                    0, 0.02, 0);
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            reset();
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            if (!ACTIVE.isEmpty()) reset();
            return;
        }
        int id = mc.player.getId();
        if (lastPlayerEntityId >= 0 && id != lastPlayerEntityId) {
            ACTIVE.clear();
        }
        lastPlayerEntityId = id;

        ACTIVE.entrySet().removeIf(e -> {
            e.getValue().ticksRemaining--;
            return e.getValue().ticksRemaining <= 0;
        });
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (ACTIVE.isEmpty() || Minecraft.getInstance().level == null) return;
        if (!RRClientConfig.SCREEN_CUES_ENABLED.get()) return;
        float intensity = RRClientConfig.SCREEN_CUE_INTENSITY.get().floatValue();
        if (intensity <= 0f) return;

        GuiGraphics graphics = event.getGuiGraphics();
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        for (Map.Entry<CueType, ActiveCue> e : ACTIVE.entrySet()) {
            ActiveCue cue = e.getValue();
            float progress = 1.0f - ((float) cue.ticksRemaining / (float) cue.totalTicks);
            drawCue(graphics, e.getKey(), w, h, progress, intensity);
        }

        RenderSystem.disableBlend();
    }

    private static void blitTinted(GuiGraphics graphics, ResourceLocation tex,
                                   int w, int h, int rgb, float alpha) {
        RenderSystem.setShaderColor(
                ((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, alpha);
        graphics.blit(tex, 0, 0, w, h, 0f, 0f, 256, 256, 256, 256);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    /** Restrained flat edge frame for simpleCues accessibility mode (RR-030). */
    private static void edgeIndicator(GuiGraphics graphics, int w, int h, int rgb, float alpha, int edgeDiv) {
        int a = Math.max(0, Math.min(255, (int) (alpha * 255)));
        if (a <= 0) return;
        int color = (a << 24) | (rgb & 0x00FFFFFF);
        int edge = Math.max(3, Math.min(18, Math.min(w, h) / Math.max(8, edgeDiv)));
        graphics.fill(0, 0, w, edge, color);
        graphics.fill(0, h - edge, w, h, color);
        graphics.fill(0, edge, edge, h - edge, color);
        graphics.fill(w - edge, edge, w, h - edge, color);
    }

    private static void vignette(GuiGraphics graphics, int w, int h, int rgb, float alpha, int edgeDiv) {
        if (!RRClientConfig.SIMPLE_CUES.get()) {
            blitTinted(graphics, VIGNETTE_TEX, w, h, rgb, alpha);
            return;
        }
        edgeIndicator(graphics, w, h, rgb, alpha * 0.75f, edgeDiv * 3);
    }

    private static void drawCue(GuiGraphics graphics, CueType cue, int w, int h, float progress, float intensity) {
        boolean simple = RRClientConfig.SIMPLE_CUES.get();
        switch (cue) {
            case FREEZE_FRAME -> {
                float alpha = clamp((1.0f - progress) * 0.5f * intensity);
                if (simple) {
                    // Restrained edge indicator — no full-screen white burst in simpleCues mode (RR-030).
                    edgeIndicator(graphics, w, h, 0xFFFFFF, alpha * 0.7f, 24);
                } else {
                    int color = (int) (alpha * 255) << 24 | 0xFFFFFF;
                    graphics.fill(0, 0, w, h, color);
                }
            }
            case HEARTBEAT_FLASH -> {
                float pulse = (float) Math.sin(progress * Math.PI);
                vignette(graphics, w, h, 0xAA0000, clamp(pulse * 0.6f * intensity), 6);
            }
            case VIGNETTE_PULSE -> {
                float pulse = (float) Math.sin(progress * Math.PI);
                vignette(graphics, w, h, 0x220033, clamp(pulse * 0.45f * intensity), 4);
            }
            case HEAT_SHIMMER -> {
                float alpha = clamp((1.0f - progress) * 0.3f * intensity);
                if (simple) {
                    edgeIndicator(graphics, w, h, 0xFF5500, alpha * 0.85f, 22);
                    break;
                }
                blitTinted(graphics, VIGNETTE_TEX, w, h, 0xFF4400, alpha * 0.5f);
                long time = Minecraft.getInstance().level != null
                        ? Minecraft.getInstance().level.getGameTime() : 0L;
                RenderSystem.setShaderColor(1f, 0.45f, 0.2f, alpha * 0.8f);
                for (int strip = 0; strip < 3; strip++) {
                    int stripH = h / 5;
                    int y = h / 3 + strip * stripH + stripH / 2;
                    int xOff = (int) (Math.sin((time + strip * 7) * 0.35 + strip * 2.1) * 6);
                    float vScroll = (time * 3 + strip * 40) % 256;
                    graphics.blit(HAZE_TEX, xOff - 8, y, w + 16, stripH, 0f, vScroll, 64, 64, 64, 256);
                }
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            }
            case SHAKE -> {
                // Handled by CameraShakeHandler via shakeAmplitude01().
            }
            case LIFE_RUNE_FLASH -> {
                float pulse = (float) Math.sin(progress * Math.PI);
                float alpha = clamp(pulse * 0.55f * intensity);
                if (simple) {
                    edgeIndicator(graphics, w, h, 0xFFDD55, alpha * 0.75f, 20);
                } else {
                    int color = (int) (alpha * 255) << 24 | 0xFFDD55;
                    int size = Math.min(w, h) / 4;
                    int cx = w / 2 - size / 2;
                    int cy = h / 2 - size / 2;
                    graphics.fill(cx, cy, cx + size, cy + size, color);
                }
            }
            case MOON_GLOW -> {
                float pulse = (float) Math.sin(progress * Math.PI);
                vignette(graphics, w, h, 0xCFE0FF, clamp(pulse * 0.40f * intensity), 5);
            }
            case FROST_RIME -> {
                float pulse = (float) Math.sin(progress * Math.PI);
                float alpha = clamp(pulse * 0.55f * intensity);
                if (simple) {
                    edgeIndicator(graphics, w, h, 0xA9E8FF, clamp(pulse * 0.45f * intensity), 20);
                } else {
                    blitTinted(graphics, RIME_TEX, w, h, 0xA9E8FF, alpha);
                }
            }
            case WIND_STREAK -> {
                float alpha = clamp((1.0f - progress) * 0.45f * intensity);
                if (simple) {
                    edgeIndicator(graphics, w, h, 0xE8F4FF, alpha * 0.65f, 28);
                    break;
                }
                int color = (int) (alpha * 255) << 24 | 0xE8F4FF;
                int band = Math.max(2, h / 90);
                int edgeWidth = w / 4;
                for (int i = 0; i < 5; i++) {
                    int y = h / 6 + i * h / 8;
                    int len = edgeWidth - i * (edgeWidth / 7);
                    graphics.fill(0, y, len, y + band, color);
                    graphics.fill(w - len, h - y - band, w, h - y, color);
                }
            }
        }
    }

    public static float shakeAmplitude01() {
        ActiveCue cue = ACTIVE.get(CueType.SHAKE);
        if (cue == null || cue.totalTicks <= 0) return 0f;
        return clamp((float) cue.ticksRemaining / (float) cue.totalTicks);
    }

    public static float fovKickDelta() {
        float delta = 0f;
        delta += kick(CueType.HEAT_SHIMMER, 0.04f);
        delta += kick(CueType.WIND_STREAK, 0.03f);
        delta += kick(CueType.SHAKE, -0.03f);
        delta += kick(CueType.FREEZE_FRAME, -0.05f);
        return Mth.clamp(delta, -0.06f, 0.06f);
    }

    private static float kick(CueType cue, float magnitude) {
        ActiveCue active = ACTIVE.get(cue);
        if (active == null || active.totalTicks <= 0) return 0f;
        float remaining = clamp((float) active.ticksRemaining / (float) active.totalTicks);
        return magnitude * remaining * remaining;
    }

    private static float clamp(float v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    private static final class ActiveCue {
        final int totalTicks;
        int ticksRemaining;

        ActiveCue(int totalTicks, int ticksRemaining) {
            this.totalTicks = totalTicks;
            this.ticksRemaining = ticksRemaining;
        }
    }
}
