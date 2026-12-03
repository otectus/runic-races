package com.otectus.runic_races.gametest;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.ability.AbilityService;
import com.otectus.runic_races.config.RRServerConfig;
import com.otectus.runic_races.integration.IntegrationManager;
import com.otectus.runic_races.integration.pehkui.PehkuiIntegration;
import com.otectus.runic_races.integration.pehkui.ScaleCompensation;
import com.otectus.runic_races.race.RaceRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import virtuoel.pehkui.api.PehkuiConfig;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;

import java.util.List;
import java.util.Map;

/**
 * Loaded only for the Pehkui runtime matrix, keeping the required-only runtime independent. Expectations are derived
 * from the live settings, so the same probe checks every combination of {@code movement.smallRaceJumpCompensation}
 * and Pehkui's {@code scaledMotion} it is run under.
 */
public final class MovementProbe {
    private static final double VANILLA_APEX = MovementGameTests.VANILLA_APEX;
    private static final String RESIZE_PENDING = "runic_races:resize_pending";

    private static ScaleType owned(String path) {
        return ScaleRegistries.SCALE_TYPES.get(new ResourceLocation("runic_races", path));
    }

    private static float scale(ServerPlayer p, ScaleType type) {
        return type.getScaleData(p).getScale();
    }

    private static boolean near(double value, double expected) {
        return Math.abs(value - expected) < 0.001;
    }

    /** What the next entity tick does for every scale: drop the per-tick cache so a same-tick read sees external changes. */
    private static void refresh(ServerPlayer p) {
        for (ScaleType type : ScaleRegistries.SCALE_TYPES.values()) type.getScaleData(p).tick();
    }

    private static boolean toggle() {
        return RRServerConfig.SMALL_RACE_JUMP_COMPENSATION.get();
    }

    private static boolean scaledMotion() {
        return PehkuiConfig.COMMON.scaledMotion.get();
    }

    /** The owned race_jump value: the multiplier the applied shrink needs whenever the server toggle asks for it. */
    private static float ownedJump(float appliedRaceScale) {
        return toggle() ? ScaleCompensation.jumpMultiplier(appliedRaceScale) : 1f;
    }

    /** The effective jump_height factor: the owned value, applied only while this side scales motion. */
    private static float effectiveJump(float appliedRaceScale) {
        return effectiveJump(toggle(), appliedRaceScale);
    }

    /** The effective jump_height factor for a sync run with an explicit compensation setting. */
    private static float effectiveJump(boolean compensate, float appliedRaceScale) {
        return compensate && scaledMotion() ? ScaleCompensation.jumpMultiplier(appliedRaceScale) : 1f;
    }

    /** Where a race at {@code motion} on BASE should peak under the live settings. */
    private static double expectedApex(float motion) {
        if (!scaledMotion()) return VANILLA_APEX;
        return motion < 1f && toggle() ? VANILLA_APEX : motion * VANILLA_APEX;
    }

    private static PehkuiIntegration adapter() {
        return (PehkuiIntegration) IntegrationManager.getLoadedIntegrations().stream()
                .filter(i -> i.getName().equals("Pehkui")).findFirst().orElseThrow();
    }

    public static void serverJump(GameTestHelper h) {
        for (String race : List.of("iron_one", "sprite", "moss_one", "primian")) {
            ExpansionGameTests.TestPlayer p = MovementGameTests.player(h, race);
            float jumpHeight = scale(p, ScaleTypes.JUMP_HEIGHT);
            double launch = MovementGameTests.serverJump(p);
            h.assertTrue(!p.hurtMarked, race + ": the server's jump asked for a velocity packet");
            h.assertTrue(launch == (double) (0.42F * jumpHeight),
                    race + ": the server's jump velocity " + launch + " is not Pehkui's " + (0.42F * jumpHeight));
            AbilityService.clear(p, true);
        }
    }

    public static void shortRaces(GameTestHelper h) {
        RunicRacesMod.LOGGER.info("[RunicRaces] MovementProbe runs with smallRaceJumpCompensation={} and Pehkui scaledMotion={}",
                toggle(), scaledMotion());
        for (String race : List.of("iron_one", "deep_one", "faerie", "sprite", "feline")) {
            ExpansionGameTests.TestPlayer p = MovementGameTests.player(h, race);
            float raceScale = RaceRegistry.getScale(race);
            h.assertTrue(near(scale(p, ScaleTypes.BASE), raceScale), race + " base scale " + scale(p, ScaleTypes.BASE));
            h.assertTrue(near(scale(p, ScaleTypes.MOTION), raceScale), race + " motion scale " + scale(p, ScaleTypes.MOTION));
            h.assertTrue(near(scale(p, owned("race_jump")), ownedJump(raceScale)),
                    race + " race_jump " + scale(p, owned("race_jump")) + " expected " + ownedJump(raceScale));
            h.assertTrue(near(scale(p, ScaleTypes.JUMP_HEIGHT), effectiveJump(raceScale)),
                    race + " jump_height " + scale(p, ScaleTypes.JUMP_HEIGHT) + " expected " + effectiveJump(raceScale));
            // Exactly 1: a whole-block drop must not round up to an extra point of damage.
            h.assertTrue(scale(p, ScaleTypes.FALLING) == 1.0f, race + " falling scale is not exactly 1: " + scale(p, ScaleTypes.FALLING));

            double apex = MovementGameTests.jump(p);
            double expected = expectedApex(raceScale);
            h.assertTrue(Math.abs(apex - expected) < 0.03, race + " apex " + apex + " expected " + expected);
            h.assertTrue(p.getHealth() == p.getMaxHealth(), race + " hurt itself landing a level jump");
            h.assertTrue(MovementGameTests.jumpOntoLedge(p) == (expected > 1.0),
                    race + (expected > 1.0 ? " cannot jump onto" : " jumped onto") + " a one-block step with a " + apex + " apex");
            h.assertTrue(MovementGameTests.hop(p, 5) == 5, race + " did not land five held-jump hops");
            h.assertTrue(p.getHealth() == p.getMaxHealth(), race + " hurt itself hopping on level ground");
            float stepDown = MovementGameTests.jumpOffLedge(p);
            h.assertTrue(!Float.isNaN(stepDown), race + " never came down off the one-block ledge");
            h.assertTrue(stepDown == 0, race + " lost " + stepDown + " health jumping off a one-block ledge");
            if (race.equals("iron_one") || race.equals("deep_one") || race.equals("faerie")) {
                // Sprite (wings) and Feline (Nine Lives) change fall damage by power; measure vanilla's numbers on the others.
                h.assertTrue(MovementGameTests.drop(p, 1) == 0, race + " hurt by a one-block drop");
                h.assertTrue(MovementGameTests.drop(p, 2.5) == 0, race + " hurt by a 2.5-block drop");
                h.assertTrue(MovementGameTests.drop(p, 4) == 1, race + " four-block drop damage is not 1");
                h.assertTrue(MovementGameTests.drop(p, 6) == 3, race + " six-block drop damage is not 3");
                h.assertTrue(MovementGameTests.drop(p, 10) == 7, race + " ten-block drop damage is not 7");
            }
            AbilityService.clear(p, true);
        }
    }

    public static void unchangedRaces(GameTestHelper h) {
        for (String race : List.of("moss_one", "primian")) { // a body-only 0.70 dwarf and an unscaled human
            ExpansionGameTests.TestPlayer p = MovementGameTests.player(h, race);
            h.assertTrue(near(scale(p, ScaleTypes.MOTION), 1), race + " motion scaled: " + scale(p, ScaleTypes.MOTION));
            h.assertTrue(near(scale(p, owned("race_jump")), 1), race + " got an owned jump boost: " + scale(p, owned("race_jump")));
            h.assertTrue(near(scale(p, ScaleTypes.JUMP_HEIGHT), 1), race + " got a jump boost: " + scale(p, ScaleTypes.JUMP_HEIGHT));
            h.assertTrue(near(scale(p, ScaleTypes.FALLING), 1), race + " falling scale changed: " + scale(p, ScaleTypes.FALLING));
            if (race.equals("moss_one")) {
                h.assertTrue(Math.abs(p.getBbHeight() - 1.8 * 0.70) < 0.02, "moss_one body-only height not applied: " + p.getBbHeight());
            }
            double apex = MovementGameTests.jump(p);
            h.assertTrue(Math.abs(apex - VANILLA_APEX) < 0.02, race + " apex " + apex);
            h.assertTrue(MovementGameTests.jumpOntoLedge(p), race + " cannot jump onto a one-block step");
            h.assertTrue(MovementGameTests.drop(p, 4) == 1, race + " four-block drop damage is not 1");
            AbilityService.clear(p, true);
        }
        ExpansionGameTests.TestPlayer tall = MovementGameTests.player(h, "terra_drake"); // 1.30 on BASE: Pehkui's native behavior, untouched
        h.assertTrue(near(scale(tall, ScaleTypes.JUMP_HEIGHT), 1), "tall race got a jump change: " + scale(tall, ScaleTypes.JUMP_HEIGHT));
        h.assertTrue(near(scale(tall, ScaleTypes.FALLING), 1 / 1.30), "tall race fall scale changed: " + scale(tall, ScaleTypes.FALLING));
        double apex = MovementGameTests.jump(tall);
        h.assertTrue(Math.abs(apex - expectedApex(1.30f)) < 0.03, "tall race apex changed: " + apex);
        AbilityService.clear(tall, true);
    }

    /** Every vanilla modifier is measured on an unscaled player and on a short race; they must agree when compensated. */
    public static void vanillaModifiers(GameTestHelper h) {
        ExpansionGameTests.TestPlayer reference = MovementGameTests.player(h, "primian");
        ExpansionGameTests.TestPlayer dwarf = MovementGameTests.player(h, "iron_one");
        List<ServerPlayer> both = List.of(reference, dwarf);

        for (ServerPlayer p : both) p.addEffect(new MobEffectInstance(MobEffects.JUMP, 1000, 0));
        double referenceBoosted = MovementGameTests.jump(reference);
        double dwarfBoosted = MovementGameTests.jump(dwarf);
        h.assertTrue(referenceBoosted > 1.6, "Jump Boost I reference apex " + referenceBoosted);
        double expectedBoosted = expectedApex(0.70f) / VANILLA_APEX * referenceBoosted;
        h.assertTrue(Math.abs(dwarfBoosted - expectedBoosted) < 0.06, "Jump Boost I apex " + dwarfBoosted + " expected about " + expectedBoosted);
        h.assertTrue(MovementGameTests.drop(reference, 4) == MovementGameTests.drop(dwarf, 4), "Jump Boost's forgiven block differs");
        for (ServerPlayer p : both) p.removeEffect(MobEffects.JUMP);

        ItemStack boots = new ItemStack(Items.LEATHER_BOOTS);
        EnchantmentHelper.setEnchantments(Map.of(Enchantments.FALL_PROTECTION, 4), boots);
        for (ServerPlayer p : both) p.setItemSlot(EquipmentSlot.FEET, boots.copy());
        float referenceFeathered = MovementGameTests.drop(reference, 10);
        float dwarfFeathered = MovementGameTests.drop(dwarf, 10);
        h.assertTrue(referenceFeathered > 0 && referenceFeathered < 7, "Feather Falling IV reference damage " + referenceFeathered);
        h.assertTrue(Math.abs(referenceFeathered - dwarfFeathered) < 0.01, "Feather Falling IV: " + dwarfFeathered + " vs " + referenceFeathered);
        for (ServerPlayer p : both) p.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);

        for (ServerPlayer p : both) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 2000, 0));
        float referenceSlow = MovementGameTests.drop(reference, 10);
        float dwarfSlow = MovementGameTests.drop(dwarf, 10);
        h.assertTrue(referenceSlow == 0 && dwarfSlow == 0, "Slow Falling: " + dwarfSlow + " vs " + referenceSlow);
        for (ServerPlayer p : both) p.removeEffect(MobEffects.SLOW_FALLING);

        for (ServerPlayer p : both) {
            String name = p.getName().getString();
            BlockPos below = p.blockPosition().below();
            double x = p.getX(), standing = p.getY(), z = p.getZ();
            p.level().setBlock(below, Blocks.SLIME_BLOCK.defaultBlockState(), 3);
            h.assertTrue(MovementGameTests.drop(p, 10) == 0, "slime block hurt " + name);
            h.assertTrue(p.getDeltaMovement().y > 0.05, "slime block did not bounce " + name + ": " + p.getDeltaMovement().y);
            p.level().setBlock(below, Blocks.HONEY_BLOCK.defaultBlockState(), 3);
            p.setPos(x, standing, z);
            h.assertTrue(MovementGameTests.drop(p, 10) == 2, "honey block damage is not 2 for " + name);
            // Last for this player: only an entity tick clears the in-water state the landing leaves behind.
            p.level().setBlock(below, Blocks.WATER.defaultBlockState(), 3);
            p.setPos(x, standing, z);
            h.assertTrue(MovementGameTests.drop(p, 10) == 0, "one block of water did not break a ten-block fall for " + name);
            h.assertTrue(p.isInWater(), "the ten-block fall never reached the water for " + name);
            p.level().setBlock(below, Blocks.STONE.defaultBlockState(), 3);
        }
        for (ServerPlayer p : both) AbilityService.clear(p, true);
    }

    public static void externalContributions(GameTestHelper h) {
        PehkuiIntegration pehkui = adapter();
        ExpansionGameTests.TestPlayer p = MovementGameTests.player(h, "iron_one");
        float jump = effectiveJump(0.70f);
        ScaleTypes.JUMP_HEIGHT.getScaleData(p).setScale(1.5f);
        ScaleTypes.FALLING.getScaleData(p).setScale(2.0f);
        ScaleTypes.BASE.getScaleData(p).setScale(1.1f);
        refresh(p);
        IntegrationManager.syncPlayer(p);
        refresh(p);
        h.assertTrue(near(scale(p, ScaleTypes.JUMP_HEIGHT), 1.5f * jump), "external jump_height overwritten: " + scale(p, ScaleTypes.JUMP_HEIGHT));
        h.assertTrue(near(scale(p, ScaleTypes.MOTION), 0.70f * 1.1f), "external base lost from motion: " + scale(p, ScaleTypes.MOTION));
        // 2.0 external falling ÷ 1.1 external base (Pehkui's own accounting), with only the race's 0.70 cancelled
        h.assertTrue(near(scale(p, ScaleTypes.FALLING), 2.0 / 1.1), "external falling/base contributions not preserved: " + scale(p, ScaleTypes.FALLING));

        // Each setting flip touches only the owned values. A launch-only change is not a resize.
        p.fallDistance = 3f;
        pehkui.sync(p, true, false);
        refresh(p);
        h.assertTrue(p.fallDistance == 3f && !p.getPersistentData().contains(MovementGameTests.RESIZE_PROTECTION),
                "a launch-only change reset the fall (" + p.fallDistance + ") or armed resize protection");
        p.fallDistance = 0;
        h.assertTrue(near(scale(p, ScaleTypes.JUMP_HEIGHT), 1.5f) && near(scale(p, ScaleTypes.FALLING), 2.0 / 1.1)
                        && near(scale(p, ScaleTypes.MOTION), 0.70f * 1.1f),
                "jump toggle off disturbed external values: jump " + scale(p, ScaleTypes.JUMP_HEIGHT) + " fall " + scale(p, ScaleTypes.FALLING));
        pehkui.sync(p, false, true);
        refresh(p);
        p.getPersistentData().remove(MovementGameTests.RESIZE_PROTECTION);
        h.assertTrue(near(scale(p, owned("race_scale")), 1) && near(scale(p, owned("race_jump")), 1),
                "integration off kept owned scales: race " + scale(p, owned("race_scale")) + " jump " + scale(p, owned("race_jump")));
        h.assertTrue(near(scale(p, ScaleTypes.JUMP_HEIGHT), 1.5f) && near(scale(p, ScaleTypes.BASE), 1.1f)
                        && near(scale(p, ScaleTypes.FALLING), 2.0 / 1.1),
                "integration off disturbed external values: jump " + scale(p, ScaleTypes.JUMP_HEIGHT) + " base " + scale(p, ScaleTypes.BASE));
        pehkui.sync(p, true, true);
        refresh(p);
        p.getPersistentData().remove(MovementGameTests.RESIZE_PROTECTION);
        h.assertTrue(near(scale(p, ScaleTypes.JUMP_HEIGHT), 1.5f * effectiveJump(true, 0.70f)) && near(scale(p, ScaleTypes.MOTION), 0.70f * 1.1f),
                "re-enabling did not restore the race over external values: jump " + scale(p, ScaleTypes.JUMP_HEIGHT));
        IntegrationManager.syncPlayer(p);
        refresh(p);

        MovementGameTests.setRace(p, "primian");
        refresh(p);
        h.assertTrue(near(scale(p, owned("race_scale")), 1) && near(scale(p, owned("race_jump")), 1), "owned scales not cleared on race change");
        h.assertTrue(near(scale(p, ScaleTypes.JUMP_HEIGHT), 1.5f), "external jump_height lost on race change: " + scale(p, ScaleTypes.JUMP_HEIGHT));
        h.assertTrue(near(scale(p, ScaleTypes.FALLING), 2.0 / 1.1), "external falling lost on race change: " + scale(p, ScaleTypes.FALLING));
        h.assertTrue(near(scale(p, ScaleTypes.BASE), 1.1f), "external base lost on race change: " + scale(p, ScaleTypes.BASE));
        ScaleTypes.JUMP_HEIGHT.getScaleData(p).setScale(1);
        ScaleTypes.FALLING.getScaleData(p).setScale(1);
        ScaleTypes.BASE.getScaleData(p).setScale(1);
        AbilityService.clear(p, true);
    }

    public static void stableResync(GameTestHelper h) {
        ExpansionGameTests.TestPlayer p = MovementGameTests.player(h, "iron_one");
        float raceBefore = scale(p, owned("race_scale"));
        float jumpBefore = scale(p, owned("race_jump"));
        p.fallDistance = 5f;
        // The same entity seen again: a relog restores the owned scales from NBT (the login sync is this call;
        // Forge's own login listeners need a real network channel), a dimension change or End return keeps them,
        // and an unchanged config reload re-syncs nobody. None of it may reset a fall or re-arm protection.
        IntegrationManager.syncPlayer(p);
        IntegrationManager.syncPlayer(p);
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(p, Level.OVERWORLD, Level.OVERWORLD));
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(p, true));
        IntegrationManager.onServerConfigReloaded(h.getLevel().getServer());
        h.assertTrue(p.fallDistance == 5f, "a stable re-sync reset a real fall: " + p.fallDistance);
        h.assertTrue(!p.getPersistentData().contains(MovementGameTests.RESIZE_PROTECTION), "a stable re-sync re-armed resize protection");
        h.assertTrue(scale(p, owned("race_scale")) == raceBefore, "a stable re-sync changed the race scale");
        h.assertTrue(scale(p, owned("race_jump")) == jumpBefore, "a stable re-sync changed the jump compensation");
        AbilityService.clear(p, true);
    }

    public static void deferredGrowth(GameTestHelper h) {
        ExpansionGameTests.TestPlayer p = MovementGameTests.player(h, "sprite");
        float smallJump = ownedJump(0.45f);
        h.assertTrue(near(scale(p, owned("race_jump")), smallJump), "sprite jump compensation " + scale(p, owned("race_jump")));
        BlockPos ceiling = p.blockPosition().above(); // one block of headroom: a 0.81-tall Sprite fits, a 1.98-tall Valen does not
        p.level().setBlock(ceiling, Blocks.STONE.defaultBlockState(), 3);
        MovementGameTests.setRace(p, "valen");
        h.assertTrue(p.getPersistentData().getBoolean(RESIZE_PENDING), "growth under a ceiling was not deferred");
        h.assertTrue(near(scale(p, owned("race_scale")), 0.45f), "deferred growth changed race_scale: " + scale(p, owned("race_scale")));
        h.assertTrue(near(scale(p, owned("race_jump")), smallJump), "deferred growth lost the jump matching the body still in effect: " + scale(p, owned("race_jump")));
        h.assertTrue(near(scale(p, ScaleTypes.JUMP_HEIGHT), effectiveJump(0.45f)), "jump_height does not follow the applied race scale: " + scale(p, ScaleTypes.JUMP_HEIGHT));
        // The per-second retry keeps the pending flag while the adapter is loaded and the ceiling stays.
        p.tickCount = 20;
        MinecraftForge.EVENT_BUS.post(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p));
        h.assertTrue(p.getPersistentData().getBoolean(RESIZE_PENDING), "retry under a ceiling dropped the pending resize");
        h.assertTrue(near(scale(p, owned("race_jump")), smallJump), "retry under a ceiling changed the jump compensation");
        p.level().setBlock(ceiling, Blocks.AIR.defaultBlockState(), 3);
        IntegrationManager.syncPlayer(p);
        h.assertTrue(!p.getPersistentData().getBoolean(RESIZE_PENDING), "growth did not resume once there was room");
        h.assertTrue(near(scale(p, owned("race_scale")), 1.10f), "valen scale not applied after the ceiling went: " + scale(p, owned("race_scale")));
        h.assertTrue(near(scale(p, owned("race_jump")), 1), "a 1.10 race kept a jump boost: " + scale(p, owned("race_jump")));
        AbilityService.clear(p, true);
    }

    public static void disabledAdapter(GameTestHelper h) {
        PehkuiIntegration pehkui = adapter();
        h.assertTrue(IntegrationManager.isIntegrationLoaded("Pehkui"), "Pehkui adapter not reported loaded");
        h.assertTrue(IntegrationManager.isIntegrationActive("Pehkui") == RRServerConfig.PEHKUI_INTEGRATION.get(),
                "Pehkui activation does not follow its live config toggle");

        // Integration off: every owned effect goes with the shrink, external values and the body stay vanilla.
        ExpansionGameTests.TestPlayer p = MovementGameTests.player(h, "iron_one");
        ScaleTypes.JUMP_HEIGHT.getScaleData(p).setScale(1.5f);
        pehkui.sync(p, false, true);
        refresh(p);
        h.assertTrue(near(scale(p, owned("race_scale")), 1) && near(scale(p, owned("race_jump")), 1) && near(scale(p, owned("race_body_size")), 1),
                "disabled adapter kept owned scales");
        h.assertTrue(near(scale(p, ScaleTypes.JUMP_HEIGHT), 1.5f) && near(scale(p, ScaleTypes.FALLING), 1) && Math.abs(p.getBbHeight() - 1.8) < 0.02,
                "disabled adapter left physics or size changed: jump " + scale(p, ScaleTypes.JUMP_HEIGHT) + " fall " + scale(p, ScaleTypes.FALLING) + " height " + p.getBbHeight());
        ScaleTypes.JUMP_HEIGHT.getScaleData(p).setScale(1);
        p.getPersistentData().remove(MovementGameTests.RESIZE_PROTECTION);

        // Jump compensation off alone: the body stays, the launch boost goes, the fall correction stays.
        pehkui.sync(p, true, false);
        refresh(p);
        p.getPersistentData().remove(MovementGameTests.RESIZE_PROTECTION);
        h.assertTrue(near(scale(p, owned("race_scale")), 0.70f) && near(scale(p, ScaleTypes.JUMP_HEIGHT), 1) && scale(p, ScaleTypes.FALLING) == 1.0f,
                "jump toggle off: race " + scale(p, owned("race_scale")) + " jump " + scale(p, ScaleTypes.JUMP_HEIGHT) + " fall " + scale(p, ScaleTypes.FALLING));
        double apex = MovementGameTests.jump(p);
        double nativeApex = scaledMotion() ? 0.70 * VANILLA_APEX : VANILLA_APEX;
        h.assertTrue(Math.abs(apex - nativeApex) < 0.03, "native apex expected about " + nativeApex + ": " + apex);
        h.assertTrue(MovementGameTests.drop(p, 4) == 1, "fall correction lost with the jump toggle off");
        AbilityService.clear(p, true);

        // Integration off with the return to normal size blocked: nothing is forced and the retry flag stays. The
        // jump and fall corrections stay paired with the shrink still applied, until the growth lands.
        ExpansionGameTests.TestPlayer small = MovementGameTests.player(h, "sprite");
        BlockPos ceiling = small.blockPosition().above();
        small.level().setBlock(ceiling, Blocks.STONE.defaultBlockState(), 3);
        pehkui.sync(small, false, true);
        h.assertTrue(small.getPersistentData().getBoolean(RESIZE_PENDING), "blocked return to normal size was not deferred");
        h.assertTrue(near(scale(small, owned("race_scale")), 0.45f), "blocked return changed the size anyway");
        h.assertTrue(near(scale(small, owned("race_jump")), ScaleCompensation.jumpMultiplier(0.45f)),
                "a still-small player lost the jump matching its applied shrink: " + scale(small, owned("race_jump")));
        h.assertTrue(scale(small, ScaleTypes.FALLING) == 1.0f, "a still-small player lost the fall correction: " + scale(small, ScaleTypes.FALLING));
        pehkui.sync(small, false, false);
        h.assertTrue(near(scale(small, owned("race_jump")), 1), "the jump toggle off kept a boost while blocked: " + scale(small, owned("race_jump")));
        small.level().setBlock(ceiling, Blocks.AIR.defaultBlockState(), 3);
        pehkui.sync(small, false, true);
        h.assertTrue(!small.getPersistentData().getBoolean(RESIZE_PENDING) && near(scale(small, owned("race_scale")), 1)
                        && near(scale(small, owned("race_jump")), 1),
                "return to normal size did not complete once there was room");
        AbilityService.clear(small, true);
    }
}
