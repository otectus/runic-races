package com.otectus.runic_races.gametest;

import com.otectus.runic_races.ability.*;
import com.otectus.runic_races.block.TrapMarkerBlockEntity;
import com.otectus.runic_races.common.state.RaceStateFlags;
import com.otectus.runic_races.common.state.RaceStateTracker;
import com.otectus.runic_races.event.RacialEventHandler;
import com.otectus.runic_races.network.AbilitySnapshot;
import com.otectus.runic_races.race.RaceRegistry;
import com.otectus.runic_races.registry.ModBlocks;
import com.otectus.runic_races.util.RaceHelper;
import io.github.edwinmindcraft.apoli.api.component.IPowerContainer;
import io.github.edwinmindcraft.apoli.api.power.configuration.ConfiguredPower;
import io.github.edwinmindcraft.origins.api.capabilities.IOriginContainer;
import io.github.edwinmindcraft.origins.api.registry.OriginsDynamicRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Targeted v1.7.6 regression GameTests exercising RR-005 through RR-021 on a real Forge + Origins server.
 */
@GameTestHolder("runic_races")
@PrefixGameTestTemplate(false)
public final class HardeningGameTests {

    private static ConfiguredPower<?, ?> power(ServerPlayer p, String path) {
        IPowerContainer c = IPowerContainer.get(p).orElseThrow(() -> new AssertionError("Missing power container"));
        var h = c.getPower(new ResourceLocation("runic_races", path));
        if (h == null || !h.isBound()) throw new AssertionError("Missing power runic_races:" + path);
        return h.value();
    }

    private static void switchRace(ServerPlayer p, String race) {
        IOriginContainer origins = IOriginContainer.get(p).orElseThrow(() -> new AssertionError("Origins capability absent"));
        origins.setOrigin(RaceHelper.FAMILY_LAYER, ResourceKey.create(OriginsDynamicRegistries.ORIGINS_REGISTRY,
                new ResourceLocation("runic_races", "family_" + RaceRegistry.getFamily(race))));
        origins.setOrigin(RaceHelper.RACE_LAYER, ResourceKey.create(OriginsDynamicRegistries.ORIGINS_REGISTRY,
                new ResourceLocation("runic_races", race)));
        origins.tick();
        RaceHelper.invalidateServer(p.getUUID());
        AbilityService.reconcileIdentity(p);
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void legacyCooldownDebtSurvivesRaceSwitchAndRelog(GameTestHelper h) {
        var p = ExpansionGameTests.player(h, "demon");
        try {
            var wrath = power(p, "demon/infernal_wrath_active_ability");
            var cd = power(p, "demon/infernal_wrath_cooldown_timer");
            h.assertTrue(wrath.activate(p), "Demon infernal_wrath failed to activate");
            h.assertTrue(cd.getValue(p).orElse(0) == 1000, "Expected 1000t cooldown after cast");

            LegacyCooldownLedger.tick(p);
            switchRace(p, "primian");
            // Simulate 5 online ticks while Primian, then switch back to Demon in same session.
            for (int i = 0; i < 5; i++) LegacyCooldownLedger.tick(p);
            switchRace(p, "demon");

            int restored = power(p, "demon/infernal_wrath_cooldown_timer").getValue(p).orElse(0);
            h.assertTrue(restored == 995,
                    "A-path cooldown debt did not tick while absent and restore accurately: restored=" + restored);

            // Simulate logout while Primian, Apoli resetting power data, then relog + switch back to Demon.
            switchRace(p, "primian");
            LegacyCooldownLedger.onLogout(p);
            LegacyCooldownLedger.load(p);
            switchRace(p, "demon");
            int afterRelog = power(p, "demon/infernal_wrath_cooldown_timer").getValue(p).orElse(0);
            h.assertTrue(afterRelog == 995,
                    "A-path cooldown debt did not survive logout/relog NBT round-trip: afterRelog=" + afterRelog);
        } finally {
            LegacyCooldownLedger.onLogout(p);
            AbilityService.clear(p, true);
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 100)
    public static void movementStepCountersHitExactAuthoredDistances(GameTestHelper h) {
        // Clear open runway along +X (x=1..10, y=1 floor, y=2..4 air).
        for (int x = 1; x <= 10; x++) {
            for (int z = 1; z <= 3; z++) {
                h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                h.setBlock(new BlockPos(x, 2, z), Blocks.AIR);
                h.setBlock(new BlockPos(x, 3, z), Blocks.AIR);
            }
        }
        // Zephyr Crosswind: 5.0 blocks in 8 steps.
        var zephyr = ExpansionGameTests.player(h, "zephyr");
        try {
            BlockPos startPos = h.absolutePos(new BlockPos(2, 2, 2));
            zephyr.setPos(startPos.getX() + 0.5, startPos.getY(), startPos.getZ() + 0.5);
            zephyr.setYRot(-90f); // +X
            zephyr.setXRot(0f);
            Vec3 origin = zephyr.position();
            AbilityService.input(zephyr, 1, true);
            for (int i = 0; i < 12; i++) AbilityService.tick(zephyr);
            double dist = zephyr.position().subtract(origin).horizontalDistance();
            h.assertTrue(Math.abs(dist - 5.0) <= 0.05, "Zephyr Crosswind distance drifted: " + dist);
            h.assertTrue(!AbilityService.session(zephyr).live(AbilityService.now(zephyr)), "Zephyr stayed live after finishing");
        } finally {
            AbilityService.clear(zephyr, true);
        }

        // Tide Elf land Currentstep: 2.0 blocks in 10 steps.
        var tide = ExpansionGameTests.player(h, "tide_elf");
        try {
            BlockPos startPos = h.absolutePos(new BlockPos(2, 2, 2));
            tide.setPos(startPos.getX() + 0.5, startPos.getY(), startPos.getZ() + 0.5);
            tide.setYRot(-90f);
            tide.setXRot(0f);
            Vec3 origin = tide.position();
            AbilityService.input(tide, 1, true);
            for (int i = 0; i < 14; i++) AbilityService.tick(tide);
            double dist = tide.position().subtract(origin).horizontalDistance();
            h.assertTrue(Math.abs(dist - 2.0) <= 0.05, "Tide Elf land Currentstep distance drifted: " + dist);
        } finally {
            AbilityService.clear(tide, true);
        }

        // Wyvernkin land Venom Swoop: 3.0 blocks in 10 steps.
        var wyvern = ExpansionGameTests.player(h, "wyvernkin");
        try {
            BlockPos startPos = h.absolutePos(new BlockPos(2, 2, 2));
            wyvern.setPos(startPos.getX() + 0.5, startPos.getY(), startPos.getZ() + 0.5);
            wyvern.setYRot(-90f);
            wyvern.setXRot(0f);
            Vec3 origin = wyvern.position();
            AbilityService.input(wyvern, 1, true);
            for (int i = 0; i < 14; i++) AbilityService.tick(wyvern);
            double dist = wyvern.position().subtract(origin).horizontalDistance();
            h.assertTrue(Math.abs(dist - 3.0) <= 0.05, "Wyvernkin land Venom Swoop distance drifted: " + dist);
        } finally {
            AbilityService.clear(wyvern, true);
        }

        // Bovine Hornrush: 6 windup + 10 move steps -> 5.0 blocks.
        var bovine = ExpansionGameTests.player(h, "bovine");
        try {
            BlockPos startPos = h.absolutePos(new BlockPos(2, 2, 2));
            bovine.setPos(startPos.getX() + 0.5, startPos.getY(), startPos.getZ() + 0.5);
            bovine.setYRot(-90f);
            bovine.setXRot(0f);
            Vec3 origin = bovine.position();
            AbilityService.input(bovine, 1, true);
            for (int i = 0; i < 20; i++) AbilityService.tick(bovine);
            double dist = bovine.position().subtract(origin).horizontalDistance();
            h.assertTrue(Math.abs(dist - 5.0) <= 0.05, "Bovine Hornrush distance drifted: " + dist);
        } finally {
            AbilityService.clear(bovine, true);
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void trapDisarmsWhenOwnerOfflineOrExpiredAndBlockedCastPreservesCooldown(GameTestHelper h) {
        // 1. Offline owner trap disarms harmlessly on contact.
        BlockPos abs = h.absolutePos(new BlockPos(2, 2, 2));
        h.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        h.getLevel().setBlock(abs, ModBlocks.TRAP_MARKER.get().defaultBlockState(), 3);
        var be = (TrapMarkerBlockEntity) h.getLevel().getBlockEntity(abs);
        be.setOwner(UUID.randomUUID(), h.getLevel().getGameTime() + 1000, TrapMarkerBlockEntity.KIND_BLAST); // not online in level
        var zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 2));
        float before = zombie.getHealth();
        h.getLevel().getBlockState(abs).entityInside(h.getLevel(), abs, zombie);
        h.assertTrue(zombie.getHealth() == before, "Offline-owner trap dealt damage");
        h.assertTrue(h.getLevel().getBlockState(abs).isAir(), "Offline-owner trap was not disarmed");

        // 2. Blocked Sparkfinger Rigged Charge (standing in water) preserves cooldown.
        var spark = ExpansionGameTests.player(h, "sparkfinger");
        try {
            h.setBlock(new BlockPos(2, 2, 2), Blocks.WATER);
            var active = power(spark, "sparkfinger/rigged_charge_active_ability");
            var cd = power(spark, "sparkfinger/rigged_charge_cooldown_timer");
            active.activate(spark);
            h.assertTrue(cd.getValue(spark).orElse(-1) == 0,
                    "Blocked Sparkfinger blast trap spent cooldown: " + cd.getValue(spark));
        } finally {
            h.setBlock(new BlockPos(2, 2, 2), Blocks.AIR);
            AbilityService.clear(spark, true);
        }

        // 3. Mounted Celeron Messenger's Dash is blocked by SafeVelocity and preserves cooldown.
        var celeron = ExpansionGameTests.player(h, "celeron");
        var boat = h.spawn(EntityType.BOAT, new BlockPos(2, 2, 2));
        try {
            celeron.startRiding(boat, true);
            var dash = power(celeron, "celeron/messengers_dash_active_ability");
            var cd = power(celeron, "celeron/messengers_dash_cooldown_timer");
            dash.activate(celeron);
            h.assertTrue(cd.getValue(celeron).orElse(-1) == 0,
                    "Mounted Celeron spent cooldown on blocked safe_velocity cast");
            h.assertTrue(!celeron.hasEffect(MobEffects.MOVEMENT_SPEED),
                    "Mounted Celeron received Speed III despite safe_velocity denial");
        } finally {
            celeron.stopRiding();
            boat.discard();
            AbilityService.clear(celeron, true);
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void balanceAndPredicateFixesMatchSpec(GameTestHelper h) {
        // RR-018: Valen Unbreakable Stand = 160t (8s), Blood Elf Blood Frenzy = Strength I (amp 0),
        // Sprite Phase Shift = 1200t (60s), Dryad Kindling = 2.0x fire.
        var valen = ExpansionGameTests.player(h, "valen");
        try {
            power(valen, "valen/unbreakable_stand_active_ability").activate(valen);
            var res = valen.getEffect(MobEffects.DAMAGE_RESISTANCE);
            h.assertTrue(res != null && res.getAmplifier() == 2 && res.getDuration() == 160,
                    "Valen Unbreakable Stand expected Res III 160t, got " + res);
        } finally { AbilityService.clear(valen, true); }

        var bloodElf = ExpansionGameTests.player(h, "blood_elf");
        try {
            power(bloodElf, "blood_elf/blood_frenzy_active_ability").activate(bloodElf);
            var str = bloodElf.getEffect(MobEffects.DAMAGE_BOOST);
            h.assertTrue(str != null && str.getAmplifier() == 0 && str.getDuration() == 160,
                    "Blood Elf Blood Frenzy expected Strength I 160t, got " + str);
        } finally { AbilityService.clear(bloodElf, true); }

        var sprite = ExpansionGameTests.player(h, "sprite");
        try {
            power(sprite, "sprite/phase_shift_active_ability").activate(sprite);
            int cd = power(sprite, "sprite/phase_shift_cooldown_timer").getValue(sprite).orElse(0);
            h.assertTrue(cd == 1200, "Sprite Phase Shift expected 1200t cooldown, got " + cd);
        } finally { AbilityService.clear(sprite, true); }

        var dryad = ExpansionGameTests.player(h, "dryad");
        try {
            dryad.invulnerableTime = 0;
            dryad.setHealth(dryad.getMaxHealth());
            float before = dryad.getHealth();
            dryad.hurt(dryad.damageSources().inFire(), 2.0f);
            float loss = before - dryad.getHealth();
            h.assertTrue(Math.abs(loss - 4.0f) < 0.05f, "Dryad Kindling expected 2x fire (4 HP), got " + loss);
        } finally { AbilityService.clear(dryad, true); }

        // RR-017: Magi physical fragility applies to physical, NOT to magic damage.
        var magi = ExpansionGameTests.player(h, "magi");
        try {
            var magicHurt = new LivingHurtEvent(magi, magi.damageSources().magic(), 10.0f);
            MinecraftForge.EVENT_BUS.post(magicHurt);
            h.assertTrue(Math.abs(magicHurt.getAmount() - 10.0f) < 0.01f,
                    "Magi physical_extra wrongly amplified magic damage: " + magicHurt.getAmount());
            var physHurt = new LivingHurtEvent(magi, magi.damageSources().playerAttack(magi), 10.0f);
            MinecraftForge.EVENT_BUS.post(physHurt);
            h.assertTrue(Math.abs(physHurt.getAmount() - 12.0f) < 0.01f,
                    "Magi physical_extra did not amplify physical damage: " + physHurt.getAmount());
        } finally { AbilityService.clear(magi, true); }

        // RR-019: Bloodtusk inclusive half-health Absorption (50% gets Absorption, 51% does not).
        if (!com.otectus.runic_races.util.StaminaHelper.isAvailable()) {
            var btHalf = ExpansionGameTests.player(h, "bloodtusk");
            try {
                btHalf.setHealth(btHalf.getMaxHealth() * 0.5f);
                power(btHalf, "bloodtusk/savage_cleave_active_ability").activate(btHalf);
                h.assertTrue(btHalf.hasEffect(MobEffects.ABSORPTION), "Bloodtusk at 50% HP did not gain Absorption");
            } finally { AbilityService.clear(btHalf, true); }

            var btAbove = ExpansionGameTests.player(h, "bloodtusk");
            try {
                btAbove.setHealth(btAbove.getMaxHealth() * 0.55f);
                power(btAbove, "bloodtusk/savage_cleave_active_ability").activate(btAbove);
                h.assertTrue(!btAbove.hasEffect(MobEffects.ABSORPTION), "Bloodtusk above 50% HP wrongly gained Absorption");
            } finally { AbilityService.clear(btAbove, true); }
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void weaknessIndicatorsAndNonServiceWardSnapshotWork(GameTestHelper h) {
        // RR-013: Faerie #runic_races:cold_iron tag check; Iron One submerged gets NO SUBMERGED_WEAK.
        var faerie = ExpansionGameTests.player(h, "faerie");
        try {
            faerie.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            faerie.tickCount = 20;
            MinecraftForge.EVENT_BUS.post(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, faerie));
            h.assertTrue(RaceStateFlags.COLD_IRON_GRIP.isSet(RaceStateTracker.get(faerie)),
                    "Faerie holding iron sword did not light COLD_IRON_GRIP");
            faerie.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE_SWORD));
            faerie.tickCount = 40;
            MinecraftForge.EVENT_BUS.post(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, faerie));
            h.assertTrue(!RaceStateFlags.COLD_IRON_GRIP.isSet(RaceStateTracker.get(faerie)),
                    "Faerie holding stone sword kept COLD_IRON_GRIP");
        } finally {
            RaceStateTracker.clear(faerie);
            AbilityService.clear(faerie, true);
        }

        // RR-011: Non-service Primian receiving Dawnward sees live ward in AbilitySnapshot.
        var auroran = ExpansionGameTests.player(h, "auroran");
        var primian = ExpansionGameTests.player(h, "primian");
        h.getLevel().addNewPlayer(auroran);
        h.getLevel().addNewPlayer(primian);
        var sb = h.getLevel().getScoreboard();
        if (sb.getPlayerTeam("rr_ward_test") != null) sb.removePlayerTeam(sb.getPlayerTeam("rr_ward_test"));
        var team = sb.addPlayerTeam("rr_ward_test");
        try {
            sb.addPlayerToTeam(auroran.getScoreboardName(), team);
            sb.addPlayerToTeam(primian.getScoreboardName(), team);
            AbilityService.input(auroran, 1, true);
            AbilitySnapshot snap = AbilitySnapshot.of(primian, AbilityService.session(primian));
            h.assertTrue("ward".equals(snap.state()) && snap.guard() >= 3.9f,
                    "Non-service Dawnward recipient did not receive ward snapshot: " + snap);
        } finally {
            if (sb.getPlayerTeam("rr_ward_test") != null) sb.removePlayerTeam(team);
            AbilityService.clear(auroran, true);
            AbilityService.clear(primian, true);
            if (!auroran.isRemoved()) h.getLevel().removePlayerImmediately(auroran, Entity.RemovalReason.DISCARDED);
            if (!primian.isRemoved()) h.getLevel().removePlayerImmediately(primian, Entity.RemovalReason.DISCARDED);
        }
        h.succeed();
    }
}
