package com.otectus.runic_races.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.config.RRClientConfig;
import com.otectus.runic_races.presentation.FamilyAccent;
import com.otectus.runic_races.registry.ModSounds;
import com.otectus.runic_races.util.RaceHelper;
import io.github.apace100.origins.OriginsClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import java.util.*;

/**
 * Unified racial HUD overlay (RR-014, RR-015, RR-022): renders ability cooldown slots,
 * active status lines ({@link ExpansionClient}), and the {@link StateRuneOverlay} strip in
 * a single measured composite layout.
 *
 * <p>Holds zero strong {@link Player} or {@code Level} references; tracks primitive entity ID
 * and clears transient state on logout, level unload, player replacement, and resource reload.
 */
public class RacialCooldownOverlay implements IGuiOverlay {

    private static final int ICON = 16;
    private static final int TEXTURE_SIZE = 64;
    private static final int FRAME = 1;
    private static final int SLOT = ICON + FRAME * 2;        // 18
    private static final int ROW_SPACING = 4;
    private static final int TEXT_GAP = 4;
    private static final int READY_TEXT_RGB = 0x9BE0A2;
    private static final int COOLDOWN_TEXT_RGB = 0xBBBBBB;
    private static final int NAME_TEXT_RGB = 0xDDDDDD;
    private static final int FLASH_TICKS = 6;
    private static final int DENY_TICKS = 12;

    private static final Map<ResourceLocation, Long> DENY_UNTIL = new HashMap<>();
    private static volatile boolean dirty = false;
    private static RacialCooldownOverlay activeInstance = null;

    /** Force an immediate HUD refresh on packet or race change. */
    public static void markDirty() {
        dirty = true;
    }

    /** Pulse the given ability slot red for {@link #DENY_TICKS} ticks (pressed while on cooldown). */
    public static void triggerDenyPulse(ResourceLocation resourceId) {
        net.minecraft.client.multiplayer.ClientLevel level = Minecraft.getInstance().level;
        if (level == null || resourceId == null) return;
        DENY_UNTIL.put(resourceId, level.getGameTime() + DENY_TICKS);
    }

    /** Clears all transient per-world/per-session HUD state even if the overlay never renders (RR-015). */
    public static void resetAll() {
        DENY_UNTIL.clear();
        dirty = true;
        RacialCooldownOverlay inst = activeInstance;
        if (inst != null) {
            inst.resetSession();
        }
    }

    /** Clears resource-pack-dependent caches (texture presence, translated widths) on client reload (RR-015). */
    public static void onResourceReload() {
        RacialCooldownOverlay inst = activeInstance;
        if (inst != null) {
            inst.textureExists.clear();
        }
        ExpansionClient.invalidateLineCache();
        StateRuneOverlay.invalidateCache();
        dirty = true;
    }

    // Primitive entity identity — never holds a strong Player or Level reference (RR-015).
    private int lastPlayerEntityId = -1;
    private String cachedRace = null;
    private long lastRaceCheck = -1;
    private long lastResourceCheck = -1;
    private boolean debugLogged = false;
    private boolean prevReadyGlowEnabled = true;
    private boolean prevReadySoundEnabled = true;

    private final Map<ResourceLocation, ResourceState> resourceCache = new HashMap<>();
    private final Map<ResourceLocation, Boolean> wasReady = new HashMap<>();
    private final Map<ResourceLocation, Long> flashUntil = new HashMap<>();
    private final Map<ResourceLocation, Boolean> textureExists = new HashMap<>();

    public RacialCooldownOverlay() {
        activeInstance = this;
    }

    private void resetSession() {
        lastPlayerEntityId = -1;
        cachedRace = null;
        lastRaceCheck = -1;
        lastResourceCheck = -1;
        debugLogged = false;
        resourceCache.clear();
        wasReady.clear();
        flashUntil.clear();
        DENY_UNTIL.clear();
    }

    private record ResourceState(int value, int max) {
        float readyProgress() {
            return max > 0 ? 1.0f - ((float) value / max) : 1.0f;
        }
        boolean isReady() { return value <= 0; }
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        if (!RRClientConfig.HUD_ENABLED.get()) return;

        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || player.isSpectator() || mc.options.hideGui) return;

        long gameTime = player.level().getGameTime();
        int entityId = player.getId();

        if (entityId != lastPlayerEntityId) {
            resetSession();
            lastPlayerEntityId = entityId;
            StateRuneOverlay.resetAll();
        }

        boolean refreshNow = dirty;
        if (refreshNow || gameTime != lastRaceCheck || cachedRace == null) {
            String newRace = RaceHelper.getRaceName(player).orElse(null);
            if (!Objects.equals(newRace, cachedRace)) {
                resourceCache.clear();
                wasReady.clear();
                flashUntil.clear();
                DENY_UNTIL.clear();
                StateRuneOverlay.resetAll();
                refreshNow = true;
            }
            cachedRace = newRace;
            lastRaceCheck = gameTime;
        }
        if (cachedRace == null) return;

        List<AbilityIconRegistry.AbilityIcon> abilities = AbilityIconRegistry.getForRace(cachedRace);
        if (abilities.isEmpty()) {
            if (!debugLogged) {
                RunicRacesMod.LOGGER.warn("[RunicRaces] CooldownOverlay: no abilities for race '{}' — HUD will not render", cachedRace);
                debugLogged = true;
            }
            return;
        }
        if (!debugLogged) {
            RunicRacesMod.LOGGER.info("[RunicRaces] CooldownOverlay: race='{}', abilities={}, rendering enabled", cachedRace, abilities.size());
            debugLogged = true;
        }

        if (refreshNow || lastResourceCheck < 0 || gameTime - lastResourceCheck > 4) {
            updateResourceCache(player, abilities);
            lastResourceCheck = gameTime;
            dirty = false;
        }

        boolean readyGlow = RRClientConfig.HUD_READY_GLOW.get();
        boolean readySound = RRClientConfig.HUD_READY_SOUND.get();
        updateReadyTransitions(abilities, gameTime, readyGlow, readySound);

        float scale = (float) (double) RRClientConfig.HUD_SCALE.get();
        float opacity = (float) (double) RRClientConfig.HUD_OPACITY.get();
        if (opacity <= 0.01f) return;

        boolean minimal = RRClientConfig.HUD_MINIMAL_MODE.get();
        boolean showNames = RRClientConfig.HUD_SHOW_NAMES.get() && !minimal;

        Font font = mc.font;
        FamilyAccent accent = FamilyAccent.forFamily(RaceHelper.getRaceFamily(cachedRace));

        // Measure runes first so the unified composite layout reserves exact space with >=4px separation.
        StateRuneOverlay.MeasuredRunes measuredRunes =
                StateRuneOverlay.shared().measure(font, cachedRace, gameTime, partialTick);

        int maxUsableUnscaledW = Math.max(64, (int) ((screenWidth - 20) / Math.max(0.5f, scale)));
        int maxNameWidth = Math.max(48, maxUsableUnscaledW - SLOT - TEXT_GAP);

        int rowHeight = (showNames ? Math.max(SLOT, (SLOT - font.lineHeight) / 2 + 2 * font.lineHeight + 1) : SLOT) + ROW_SPACING;
        List<Component> extraLines = ExpansionClient.lines(maxUsableUnscaledW);

        int textWidth = 28;
        boolean secondStageActive = ExpansionClient.secondStage();
        for (AbilityIconRegistry.AbilityIcon ability : abilities) {
            ResourceState st = resourceCache.get(ability.resourceId());
            if (st != null && !st.isReady()) {
                int secs = RacialHudLayout.displaySeconds(st.value());
                Component cdText = formatCooldownOrRepress(ability, secs, secondStageActive, minimal);
                textWidth = Math.max(textWidth, font.width(cdText));
            } else if (!minimal) {
                Component hint = resolveKeyHint(ability);
                if (hint != null) textWidth = Math.max(textWidth, font.width(hint));
            }
            if (showNames) {
                int nameW = Math.min(maxNameWidth, font.width(ability.displayName()));
                textWidth = Math.max(textWidth, nameW);
            }
        }
        int extraWidth = 0;
        for (Component line : extraLines) {
            extraWidth = Math.max(extraWidth, font.width(line));
        }

        int cooldownW = Math.max(SLOT + TEXT_GAP + textWidth, extraWidth);
        int cooldownH = abilities.size() * rowHeight - ROW_SPACING
                + (extraLines.isEmpty() ? 0 : ROW_SPACING + 3 + extraLines.size() * 11);

        RacialHudLayout.SafeInsets safeInsets = new RacialHudLayout.SafeInsets(
                RRClientConfig.HUD_SAFE_MARGIN_TOP.get(),
                RRClientConfig.HUD_SAFE_MARGIN_BOTTOM.get(),
                RRClientConfig.HUD_SAFE_MARGIN_LEFT.get(),
                RRClientConfig.HUD_SAFE_MARGIN_RIGHT.get()
        );

        RacialHudLayout.CompositePlacement layout = RacialHudLayout.compute(
                RRClientConfig.HUD_ANCHOR.get(),
                screenWidth, screenHeight, scale,
                RRClientConfig.HUD_OFFSET_X.get(),
                RRClientConfig.HUD_OFFSET_Y.get(),
                safeInsets,
                cooldownW, cooldownH,
                !measuredRunes.isEmpty(),
                measuredRunes.stripWidth(),
                measuredRunes.stripHeight(),
                measuredRunes.labelHeight()
        );

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        graphics.pose().pushPose();
        graphics.pose().translate(layout.originX(), layout.originY(), 0);
        graphics.pose().scale(scale, scale, 1.0f);

        // 1. State runes section (positioned outside cooldown block with >=4 scaled px separation).
        if (!measuredRunes.isEmpty()) {
            StateRuneOverlay.shared().renderMeasured(
                    graphics, font, measuredRunes,
                    layout.runeLocalX(), layout.runeLocalY(),
                    layout.labelAboveRunes(), layout.rightAlignRunes(),
                    maxUsableUnscaledW, opacity, accent, gameTime, partialTick
            );
        }

        // 2. Cooldown slots section.
        int cdX = layout.cooldownLocalX();
        int cdY = layout.cooldownLocalY();
        for (int i = 0; i < abilities.size(); i++) {
            AbilityIconRegistry.AbilityIcon ability = abilities.get(i);
            ResourceState state = resourceCache.get(ability.resourceId());
            int rowY = cdY + i * rowHeight;
            renderSlot(graphics, font, ability, state, cdX, rowY, opacity, minimal, showNames,
                    readyGlow, secondStageActive, maxNameWidth, gameTime);
        }

        // 3. Status lines (ExpansionClient) below the ability slots.
        if (!extraLines.isEmpty()) {
            ExpansionClient.render(graphics, cdX, cdY + abilities.size() * rowHeight + 3, opacity, extraLines);
        }

        graphics.pose().popPose();
        RenderSystem.disableBlend();
    }

    private Component formatCooldownOrRepress(AbilityIconRegistry.AbilityIcon ability, int secs,
                                              boolean secondStageActive, boolean minimal) {
        Component secsComp = Component.translatable("hud.runic_races.seconds", secs);
        if (!minimal && secondStageActive && ability.activation() == AbilityIconRegistry.Activation.PRIMARY) {
            Component hint = resolveKeyHint(ability);
            if (hint != null) {
                return Component.empty().append(secsComp).append(" · ").append(hint);
            }
        }
        return secsComp;
    }

    private void renderSlot(GuiGraphics graphics, Font font, AbilityIconRegistry.AbilityIcon ability,
                            ResourceState state, int x, int y, float opacity, boolean minimal,
                            boolean showNames, boolean readyGlow, boolean secondStageActive,
                            int maxNameWidth, long gameTime) {
        FamilyAccent accent = ability.accent();
        // Unknown (null) stays pending — never displays as ready before server hydration.
        boolean known = state != null;
        boolean ready = known && state.isReady();
        int alphaByte = Math.max(0, Math.min(255, (int) (opacity * 255))) & 0xFF;

        float pulse = readyGlow && ready ? 0.75f + 0.25f * (float) Math.sin(gameTime * 0.15) : 1.0f;
        int frameAlpha = Math.max(0, Math.min(255, (int) (alphaByte * pulse))) & 0xFF;

        drawFrame(graphics, x, y, accent, frameAlpha);

        int ix = x + FRAME;
        int iy = y + FRAME;
        RenderSystem.enableBlend();
        if (hasTexture(ability.texture())) {
            graphics.setColor(1f, 1f, 1f, opacity);
            graphics.blit(ability.texture(), ix, iy, ICON, ICON, 0f, 0f,
                    TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE);
            graphics.setColor(1f, 1f, 1f, 1f);
        } else {
            graphics.renderItem(ability.icon(), ix, iy);
        }

        // Vertical clock-wipe cooldown mask — scaled by HUD opacity (RR-014 #2).
        int maskAlpha = Math.max(0, Math.min(255, (int) (0xCC * opacity)));
        int depletedOverlay = (maskAlpha << 24);
        if (known && !ready) {
            float progress = state.readyProgress();
            int maskHeight = Math.max(0, (int) ((1.0f - progress) * ICON));
            if (maskHeight > 0 && maskAlpha > 0) {
                graphics.fill(ix, iy, ix + ICON, iy + maskHeight, depletedOverlay);
            }
        } else if (!known && maskAlpha > 0) {
            graphics.fill(ix, iy, ix + ICON, iy + ICON, depletedOverlay);
        }

        // Ready transition flash — strictly gated on HUD_READY_GLOW (RR-014 #3).
        if (readyGlow) {
            Long flashEnd = flashUntil.get(ability.resourceId());
            long flashLeft = flashEnd == null ? 0L : flashEnd - gameTime;
            if (flashLeft > 0) {
                float flashAlpha = (flashLeft / (float) FLASH_TICKS) * 0.7f * opacity;
                int fa = Math.max(0, Math.min(255, (int) (flashAlpha * 255)));
                if (fa > 0) {
                    graphics.fill(ix, iy, ix + ICON, iy + ICON, (fa << 24) | 0xFFFFFF);
                }
            }
        }

        // Deny pulse (red overlay: pressed while on cooldown), scaled by opacity.
        Long denyEnd = DENY_UNTIL.get(ability.resourceId());
        long denyLeft = denyEnd == null ? 0L : denyEnd - gameTime;
        if (denyLeft > 0) {
            float denyAlpha = (denyLeft / (float) DENY_TICKS) * 0.6f * opacity;
            int da = Math.max(0, Math.min(255, (int) (denyAlpha * 255)));
            if (da > 0) {
                graphics.fill(ix, iy, ix + ICON, iy + ICON, (da << 24) | 0xFF3333);
            }
        }

        // Side text: ceiling seconds remaining / re-press hint / key hint — always opacity-scaled.
        if (alphaByte > 4) {
            int textX = x + SLOT + TEXT_GAP;
            int textY = y + (SLOT - font.lineHeight) / 2;
            if (known && !ready) {
                int secondsRemaining = RacialHudLayout.displaySeconds(state.value());
                Component cdText = formatCooldownOrRepress(ability, secondsRemaining, secondStageActive, minimal);
                int textColor = (secondStageActive && !minimal && ability.activation() == AbilityIconRegistry.Activation.PRIMARY)
                        ? ((alphaByte << 24) | READY_TEXT_RGB)
                        : ((alphaByte << 24) | COOLDOWN_TEXT_RGB);
                graphics.drawString(font, cdText, textX, textY, textColor, false);
            } else if (ready && !minimal) {
                Component keyHint = resolveKeyHint(ability);
                if (keyHint != null) {
                    graphics.drawString(font, keyHint, textX, textY, (alphaByte << 24) | READY_TEXT_RGB, false);
                }
            }

            // Translated ability name label (learning mode) — truncated if narrow so cooldown/key never hides.
            if (showNames) {
                Component label = ability.displayName();
                if (font.width(label) > maxNameWidth) {
                    label = Component.literal(font.plainSubstrByWidth(label.getString(), Math.max(16, maxNameWidth - 6)) + "…");
                }
                graphics.drawString(font, label, textX, textY + font.lineHeight + 1,
                        (alphaByte << 24) | NAME_TEXT_RGB, false);
            }
        }
    }

    private boolean hasTexture(ResourceLocation texture) {
        if (texture == null) return false;
        Boolean cached = textureExists.get(texture);
        if (cached != null) return cached;
        boolean present = Minecraft.getInstance().getResourceManager().getResource(texture).isPresent();
        textureExists.put(texture, present);
        return present;
    }

    private void drawFrame(GuiGraphics graphics, int x, int y, FamilyAccent accent, int alpha) {
        int accentArgb = (alpha << 24) | (accent.accent() & 0x00FFFFFF);
        int shadowArgb = (Math.max(0, alpha - 60) << 24) | (accent.shadow() & 0x00FFFFFF);
        int outer = SLOT;
        graphics.fill(x + 1, y + outer - 1, x + outer, y + outer, shadowArgb);
        graphics.fill(x + outer - 1, y + 1, x + outer, y + outer, shadowArgb);
        graphics.fill(x, y, x + outer, y + 1, accentArgb);
        graphics.fill(x, y, x + 1, y + outer, accentArgb);
        graphics.fill(x + outer - 1, y, x + outer, y + outer - 1, accentArgb);
        graphics.fill(x, y + outer - 1, x + outer - 1, y + outer, accentArgb);
    }

    private Component resolveKeyHint(AbilityIconRegistry.AbilityIcon ability) {
        KeyMapping key = switch (ability.activation()) {
            case PRIMARY -> OriginsClient.usePrimaryActivePowerKeybind;
            case FLAP -> RRKeyBindings.flapIsBound() ? RRKeyBindings.FLAP : Minecraft.getInstance().options.keyJump;
            case PASSIVE -> null;
        };
        return key == null || key.isUnbound() ? null : key.getTranslatedKeyMessage();
    }

    /**
     * Evaluates genuine cooldown->ready transitions with independent {@code readyGlow} and
     * {@code readySound} controls (RR-014 #3). Disabling glow immediately discards pending flashes;
     * re-enabling either control resynchronizes {@code wasReady} without replaying stale transitions.
     */
    private void updateReadyTransitions(List<AbilityIconRegistry.AbilityIcon> abilities, long gameTime,
                                        boolean readyGlow, boolean readySound) {
        if (!readyGlow) {
            flashUntil.clear();
        }
        boolean glowReenabled = readyGlow && !prevReadyGlowEnabled;
        boolean soundReenabled = readySound && !prevReadySoundEnabled;
        prevReadyGlowEnabled = readyGlow;
        prevReadySoundEnabled = readySound;

        for (AbilityIconRegistry.AbilityIcon ability : abilities) {
            ResourceLocation id = ability.resourceId();
            ResourceState state = resourceCache.get(id);
            if (state == null) continue;
            boolean nowReady = state.isReady();
            boolean prevReady = wasReady.getOrDefault(id, nowReady);
            if (nowReady && !prevReady) {
                if (readyGlow && !glowReenabled) {
                    flashUntil.put(id, gameTime + FLASH_TICKS);
                }
                if (readySound && !soundReenabled) {
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                            ModSounds.ABILITY_READY.get(),
                            ability.accent().readyPitch(), 0.6f));
                }
            }
            wasReady.put(id, nowReady);
        }
    }

    private void updateResourceCache(Player player, List<AbilityIconRegistry.AbilityIcon> abilities) {
        for (AbilityIconRegistry.AbilityIcon ability : abilities) {
            ResourceLocation resId = ability.resourceId();
            com.otectus.runic_races.client.state.ClientCooldownReader.read(player, resId).ifPresentOrElse(
                    s -> resourceCache.put(resId, new ResourceState(s.value(), s.max())),
                    () -> resourceCache.remove(resId));
        }
    }
}
