package com.otectus.runic_races.gametest;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.ability.AbilityService;
import com.otectus.runic_races.common.state.RaceStateFlags;
import com.otectus.runic_races.common.state.RaceStateTracker;
import com.otectus.runic_races.integration.IntegrationManager;
import com.otectus.runic_races.race.RaceRegistry;
import com.otectus.runic_races.util.RaceHelper;
import io.github.edwinmindcraft.origins.api.capabilities.IOriginContainer;
import io.github.edwinmindcraft.origins.api.registry.OriginsDynamicRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Exercises air supply through the server's paired {@code tick()} and {@code doTick()} player calls. */
@GameTestHolder("runic_races")
@PrefixGameTestTemplate(false)
public final class BreathingGameTests {
    private static final BlockPos FEET = new BlockPos(2, 2, 2);

    private enum WaterLevel { DRY, SHALLOW, SUBMERGED, SURFACE }

    private static ExpansionGameTests.TestPlayer player(GameTestHelper helper, String race) {
        ExpansionGameTests.TestPlayer player = ExpansionGameTests.player(helper, race);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        // Avoid lining maxAir + 20 up with peaceful-mode's every-20-tick healing pulse.
        player.tickCount = 1;
        IntegrationManager.syncPlayer(player);
        return player;
    }

    private static void environment(GameTestHelper helper, ExpansionGameTests.TestPlayer player, WaterLevel waterLevel) {
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                helper.setBlock(new BlockPos(x, 2, z), waterLevel == WaterLevel.DRY ? Blocks.AIR : Blocks.WATER);
                helper.setBlock(new BlockPos(x, 3, z), waterLevel == WaterLevel.SUBMERGED ? Blocks.WATER : Blocks.AIR);
                // A scaled Sea Serpen's eyes sit above the source height of the second block.
                helper.setBlock(new BlockPos(x, 4, z), waterLevel == WaterLevel.SUBMERGED ? Blocks.WATER : Blocks.AIR);
                // The roof keeps long-running tests from accidentally exercising sunlight powers.
                helper.setBlock(new BlockPos(x, 5, z), Blocks.STONE);
            }
        }
        BlockPos position = helper.absolutePos(FEET);
        double y = waterLevel == WaterLevel.SURFACE ? position.getY() + 0.4 : position.getY();
        player.setPos(position.getX() + 0.5, y, position.getZ() + 0.5);
        player.setDeltaMovement(Vec3.ZERO);
    }

    private static int tick(ExpansionGameTests.TestPlayer player, int ticks) {
        int first = player.getAirSupply();
        for (int i = 0; i < ticks; i++) {
            player.serverLevel().tickNonPassenger(player);
            // The real server pipeline invokes doTick separately; this is the call that reaches
            // Player.tick, vanilla breathing, Forge player/living events and Origins power ticks.
            player.doTick();
            player.setDeltaMovement(Vec3.ZERO);
            if (i == 0) first = player.getAirSupply();
        }
        return first;
    }

    private static void setRace(ExpansionGameTests.TestPlayer player, String race) {
        IOriginContainer origins = IOriginContainer.get(player)
                .orElseThrow(() -> new AssertionError("Origins capability absent"));
        origins.setOrigin(RaceHelper.FAMILY_LAYER, ResourceKey.create(OriginsDynamicRegistries.ORIGINS_REGISTRY,
                new ResourceLocation("runic_races", "family_" + RaceRegistry.getFamily(race))));
        origins.setOrigin(RaceHelper.RACE_LAYER, ResourceKey.create(OriginsDynamicRegistries.ORIGINS_REGISTRY,
                new ResourceLocation("runic_races", race)));
        origins.tick();
        RaceHelper.invalidate(player.getUUID());
        IntegrationManager.syncPlayer(player);
    }

    private static void setMerling(ExpansionGameTests.TestPlayer player) {
        IOriginContainer origins = IOriginContainer.get(player)
                .orElseThrow(() -> new AssertionError("Origins capability absent"));
        ResourceKey<io.github.edwinmindcraft.origins.api.origin.OriginLayer> layer = ResourceKey.create(
                OriginsDynamicRegistries.LAYERS_REGISTRY, new ResourceLocation("origins", "origin"));
        origins.setOrigin(layer, ResourceKey.create(OriginsDynamicRegistries.ORIGINS_REGISTRY,
                new ResourceLocation("origins", "merling")));
        origins.tick();
    }

    private static String damageId(DamageSource source) {
        if (source == null) return "none";
        return source.typeHolder().unwrapKey().map(key -> key.location().toString()).orElse(source.getMsgId());
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void skeletonRefillsAirWhileSubmerged(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer skeleton = player(helper, "skeleton");
        environment(helper, skeleton, WaterLevel.SUBMERGED);
        skeleton.setAirSupply(40);
        int first = tick(skeleton, 80);
        RunicRacesMod.LOGGER.info("[BreathingGameTest] Skeleton submerged air: start=40 first={} final={} max={}",
                first, skeleton.getAirSupply(), skeleton.getMaxAirSupply());
        helper.assertTrue(first > 40, "Skeleton did not begin refilling air while submerged: " + first);
        helper.assertTrue(skeleton.getAirSupply() == skeleton.getMaxAirSupply(),
                "Skeleton did not refill to maximum air while submerged: " + skeleton.getAirSupply());
        AbilityService.clear(skeleton, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void skeletonNeverDriesOutOnShadedLand(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer skeleton = player(helper, "skeleton");
        environment(helper, skeleton, WaterLevel.DRY);
        int maximum = skeleton.getMaxAirSupply();
        skeleton.setAirSupply(maximum);
        float startingHealth = skeleton.getHealth();
        int firstTransition = -1;
        int firstDamageTick = -1;
        String firstDamage = "none";
        for (int elapsed = 1; elapsed <= maximum + 40; elapsed++) {
            tick(skeleton, 1);
            if (firstTransition < 0 && skeleton.getAirSupply() != maximum) firstTransition = elapsed;
            if (firstDamageTick < 0 && skeleton.getHealth() < startingHealth) {
                firstDamageTick = elapsed;
                firstDamage = damageId(skeleton.getLastDamageSource());
            }
        }
        RunicRacesMod.LOGGER.info("[BreathingGameTest] Skeleton shaded dry: firstAirTransition={} firstDamageTick={} damage={} finalAir={} health={}",
                firstTransition, firstDamageTick, firstDamage, skeleton.getAirSupply(), skeleton.getHealth());
        // Keep both observations until the end so a failing baseline leaves the air and damage evidence in the log.
        helper.assertTrue(firstTransition == -1,
                "Skeleton consumed air on shaded dry land at tick " + firstTransition);
        helper.assertTrue(firstDamageTick == -1 && skeleton.getHealth() == startingHealth,
                "Skeleton took " + firstDamage + " damage on shaded dry land at tick " + firstDamageTick);
        AbilityService.clear(skeleton, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void vanillaPlayerStillLosesAirUnderwater(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer vanilla = player(helper, "valen");
        environment(helper, vanilla, WaterLevel.SUBMERGED);
        vanilla.setAirSupply(40);
        int first = tick(vanilla, 10);
        helper.assertTrue(first < 40 && vanilla.getAirSupply() < first,
                "Vanilla breathing control did not consume air underwater: first=" + first + " final=" + vanilla.getAirSupply());
        AbilityService.clear(vanilla, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void changingRaceRemovesAmphibiousBreathing(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer player = player(helper, "skeleton");
        environment(helper, player, WaterLevel.SUBMERGED);
        player.setAirSupply(40);
        tick(player, 2);
        int beforeChange = player.getAirSupply();
        setRace(player, "valen");
        tick(player, 2);
        helper.assertTrue(player.getAirSupply() < beforeChange,
                "Amphibious breathing survived a race change: before=" + beforeChange + " after=" + player.getAirSupply());
        AbilityService.clear(player, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void amphibiousSiblingsRefillUnderwater(GameTestHelper helper) {
        for (String race : new String[]{"skeleton", "tide_elf", "moon_elf", "nymph", "sea_serpen"}) {
            ExpansionGameTests.TestPlayer player = player(helper, race);
            environment(helper, player, WaterLevel.SUBMERGED);
            player.setAirSupply(40);
            tick(player, 80);
            helper.assertTrue(player.getAirSupply() == player.getMaxAirSupply(), race
                    + " did not refill its finite air reserve underwater: " + player.getAirSupply());
            AbilityService.clear(player, true);
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void moonElfBreathingIsIndependentOfDayAndNight(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer moonElf = player(helper, "moon_elf");
        environment(helper, moonElf, WaterLevel.SUBMERGED);
        long originalTime = helper.getLevel().getDayTime();
        int daytimeAir;
        int nighttimeAir;
        try {
            helper.getLevel().setDayTime(6000);
            moonElf.setAirSupply(40);
            tick(moonElf, 80);
            daytimeAir = moonElf.getAirSupply();

            helper.getLevel().setDayTime(18000);
            moonElf.setAirSupply(40);
            tick(moonElf, 80);
            nighttimeAir = moonElf.getAirSupply();
        } finally {
            helper.getLevel().setDayTime(originalTime);
        }
        helper.assertTrue(daytimeAir == moonElf.getMaxAirSupply(),
                "Moon Elf did not refill underwater by day: " + daytimeAir);
        helper.assertTrue(nighttimeAir == moonElf.getMaxAirSupply(),
                "Moon Elf did not refill underwater by night: " + nighttimeAir);
        AbilityService.clear(moonElf, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void skeletonBreathesAcrossShadedDepthsForAFullMinute(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer skeleton = player(helper, "skeleton");
        for (WaterLevel waterLevel : WaterLevel.values()) {
            environment(helper, skeleton, waterLevel);
            skeleton.setAirSupply(40);
            tick(skeleton, 1201);
            helper.assertTrue(skeleton.isAlive(), "Skeleton died at " + waterLevel);
            helper.assertTrue(skeleton.getAirSupply() == skeleton.getMaxAirSupply(),
                    "Skeleton did not have full air after 1201 ticks at " + waterLevel + ": " + skeleton.getAirSupply());
        }
        AbilityService.clear(skeleton, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void tideElfDryingAndWetRefreshUseExactTicks(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer tideElf = player(helper, "tide_elf");
        AbilityService.Session session = AbilityService.session(tideElf);
        helper.assertTrue(session != null, "Tide Elf ability session was not created");
        session.dryTicks = 0;
        session.wetTicks = 0;
        session.dry = false;

        environment(helper, tideElf, WaterLevel.DRY);
        tick(tideElf, 1199);
        helper.assertTrue(session.dryTicks == 1199 && !session.dry,
                "Drying Gills triggered before 1200 ticks: ticks=" + session.dryTicks + " dry=" + session.dry);
        double normalSpeed = tideElf.getAttributeValue(Attributes.MOVEMENT_SPEED);
        tick(tideElf, 1);
        double drySpeed = tideElf.getAttributeValue(Attributes.MOVEMENT_SPEED);
        helper.assertTrue(session.dryTicks == 1200 && session.dry,
                "Drying Gills did not trigger at 1200 ticks: ticks=" + session.dryTicks + " dry=" + session.dry);
        helper.assertTrue(Math.abs(drySpeed - normalSpeed * 0.92) < 0.000001,
                "Drying Gills did not apply an 8% slowdown: normal=" + normalSpeed + " dry=" + drySpeed);
        RunicRacesMod.LOGGER.info("[BreathingGameTest] Tide Elf dry boundary: ticks={} normalSpeed={} drySpeed={}",
                session.dryTicks, normalSpeed, drySpeed);

        environment(helper, tideElf, WaterLevel.SHALLOW);
        tick(tideElf, 19);
        helper.assertTrue(session.wetTicks == 19 && session.dry && session.dryTicks == 1200,
                "Drying Gills refreshed before 20 wet ticks: wet=" + session.wetTicks + " dryTicks=" + session.dryTicks);
        tick(tideElf, 1);
        double refreshedSpeed = tideElf.getAttributeValue(Attributes.MOVEMENT_SPEED);
        helper.assertTrue(session.wetTicks == 20 && !session.dry && session.dryTicks == 0,
                "Drying Gills did not refresh at 20 wet ticks: wet=" + session.wetTicks + " dryTicks=" + session.dryTicks);
        helper.assertTrue(Math.abs(refreshedSpeed - normalSpeed) < 0.000001,
                "Drying Gills slowdown survived refresh: normal=" + normalSpeed + " refreshed=" + refreshedSpeed);
        AbilityService.clear(tideElf, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void tideElfDrinkingRefreshesTheSlowdown(GameTestHelper helper) {
        var tideElf = player(helper, "tide_elf");
        environment(helper, tideElf, WaterLevel.DRY);
        var session = AbilityService.session(tideElf);
        double normalSpeed = tideElf.getAttributeValue(Attributes.MOVEMENT_SPEED);
        session.dryTicks = 1199;
        tick(tideElf, 1);
        helper.assertTrue(session.dry && tideElf.getAttributeValue(Attributes.MOVEMENT_SPEED) < normalSpeed,
                "Tide Elf was not slowed before using a water bottle");
        tideElf.setItemInHand(InteractionHand.MAIN_HAND, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
        tideElf.startUsingItem(InteractionHand.MAIN_HAND);
        tick(tideElf, 20);
        helper.assertTrue(session.dry, "Starting an unfinished drink refreshed the gills");
        tick(tideElf, 20);
        helper.assertTrue(!session.dry && session.dryTicks < 20
                        && Math.abs(tideElf.getAttributeValue(Attributes.MOVEMENT_SPEED) - normalSpeed) < 0.000001,
                "Finishing a water bottle did not refresh the gills and remove the slowdown");
        AbilityService.clear(tideElf, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void seaSerpenWadingAndSubmersionMatchTheTideState(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer seaSerpen = player(helper, "sea_serpen");
        environment(helper, seaSerpen, WaterLevel.SHALLOW);
        tick(seaSerpen, 20);
        int dryMask = RaceStateFlags.DRY_SLUGGISH.mask();
        double wadingSpeed = seaSerpen.getAttributeValue(Attributes.MOVEMENT_SPEED);
        helper.assertTrue((RaceStateTracker.get(seaSerpen) & dryMask) != 0,
                "Sea Serpen wading with eyes above water did not report the landbound state");

        environment(helper, seaSerpen, WaterLevel.SUBMERGED);
        tick(seaSerpen, 20);
        double submergedSpeed = seaSerpen.getAttributeValue(Attributes.MOVEMENT_SPEED);
        helper.assertTrue((RaceStateTracker.get(seaSerpen) & dryMask) == 0,
                "Sea Serpen remained landbound after its eyes submerged");
        helper.assertTrue(submergedSpeed > wadingSpeed,
                "Sea Serpen dry slowdown did not follow eye submersion: wading=" + wadingSpeed
                        + " submerged=" + submergedSpeed);
        AbilityService.clear(seaSerpen, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void nymphDryLandDoesNotClaimASeaSerpenWeakness(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer nymph = player(helper, "nymph");
        environment(helper, nymph, WaterLevel.DRY);
        tick(nymph, 40);
        helper.assertTrue((RaceStateTracker.get(nymph) & RaceStateFlags.DRY_SLUGGISH.mask()) == 0,
                "Nymph received the Sea Serpen dry-sluggish HUD state");
        AbilityService.clear(nymph, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void finiteAirCapacityStillControlsDrowningTimeAndDamage(GameTestHelper helper) {
        String[] races = {"saurian", "chelon", "valen"};
        int[] maxima = {600, 500, 300};
        for (int index = 0; index < races.length; index++) {
            ExpansionGameTests.TestPlayer player = player(helper, races[index]);
            environment(helper, player, WaterLevel.SUBMERGED);
            int maximum = player.getMaxAirSupply();
            helper.assertTrue(maximum == maxima[index], races[index] + " maximum air changed: " + maximum);
            player.setAirSupply(maximum);
            float health = player.getHealth();
            int first = tick(player, 1);
            RunicRacesMod.LOGGER.info("[BreathingGameTest] {} submerged air loss: max={} first={}",
                    races[index], maximum, first);
            tick(player, maximum + 18);
            helper.assertTrue(player.getHealth() == health,
                    races[index] + " drowned before maxAir + 20 ticks: health=" + player.getHealth());
            tick(player, 1);
            String damage = damageId(player.getLastDamageSource());
            RunicRacesMod.LOGGER.info("[BreathingGameTest] {} first drowning damage: tick={} air={} health={} before={} damage={}",
                    races[index], maximum + 20, player.getAirSupply(), player.getHealth(), health, damage);
            helper.assertTrue(player.getHealth() == health - 2.0F && "minecraft:drown".equals(damage),
                    races[index] + " first drowning hit did not match vanilla drowning: damage=" + damage
                            + " before=" + health + " after=" + player.getHealth());
            environment(helper, player, WaterLevel.DRY);
            player.setAirSupply(40);
            tick(player, (maximum - 40 + 3) / 4 + 1);
            helper.assertTrue(player.getAirSupply() == maximum,
                    races[index] + " did not refill its finite reserve after surfacing: " + player.getAirSupply());
            player.setHealth(health);
            var helmet = new ItemStack(Items.LEATHER_HELMET);
            helmet.enchant(Enchantments.RESPIRATION, 1);
            player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, helmet);
            environment(helper, player, WaterLevel.SUBMERGED);
            tick(player, maximum + 20);
            helper.assertTrue(player.getHealth() == health && player.getAirSupply() > 0,
                    races[index] + " did not retain air longer with Respiration");
            int elapsed = maximum + 20;
            while (player.getHealth() == health && elapsed < (maximum + 20) * 3) {
                tick(player, 1);
                elapsed++;
            }
            helper.assertTrue(player.getHealth() == health - 2.0F
                            && "minecraft:drown".equals(damageId(player.getLastDamageSource())),
                    races[index] + " did not eventually take vanilla drowning damage with Respiration");
            AbilityService.clear(player, true);
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void waterBreathingEffectRemainsASeparateVanillaControl(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer vanilla = player(helper, "valen");
        environment(helper, vanilla, WaterLevel.SUBMERGED);
        vanilla.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 200, 0));
        vanilla.setAirSupply(40);
        tick(vanilla, 20);
        helper.assertTrue(vanilla.getAirSupply() == 40,
                "Vanilla Water Breathing unexpectedly refilled or consumed air: " + vanilla.getAirSupply());
        AbilityService.clear(vanilla, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void expiredWaterBreathingPotionReturnsToVanillaAirLoss(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer vanilla = player(helper, "valen");
        environment(helper, vanilla, WaterLevel.SUBMERGED);
        tick(vanilla, 2);
        vanilla.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 5, 0));
        vanilla.setAirSupply(40);
        tick(vanilla, 20);
        helper.assertTrue(!vanilla.hasEffect(MobEffects.WATER_BREATHING) && vanilla.getAirSupply() < 40,
                "Air loss did not resume after Water Breathing expired: " + vanilla.getAirSupply());
        AbilityService.clear(vanilla, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void expiredConduitPowerReturnsToVanillaAirLoss(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer vanilla = player(helper, "valen");
        environment(helper, vanilla, WaterLevel.SUBMERGED);
        tick(vanilla, 2);
        vanilla.addEffect(new MobEffectInstance(MobEffects.CONDUIT_POWER, 5, 0));
        vanilla.setAirSupply(40);
        tick(vanilla, 20);
        helper.assertTrue(!vanilla.hasEffect(MobEffects.CONDUIT_POWER) && vanilla.getAirSupply() < 40,
                "Air loss did not resume after Conduit Power expired: " + vanilla.getAirSupply());
        AbilityService.clear(vanilla, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void turtleHelmetStillAppliesItsSurfaceBreathingEffect(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer skeleton = player(helper, "skeleton");
        environment(helper, skeleton, WaterLevel.DRY);
        skeleton.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.TURTLE_HELMET));
        tick(skeleton, 1);
        helper.assertTrue(skeleton.hasEffect(MobEffects.WATER_BREATHING),
                "Skeleton's amphibious power inverted the turtle helmet's on-land effect");
        AbilityService.clear(skeleton, true);
        helper.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 80)
    public static void originsMerlingWaterBreathingRemainsIndependent(GameTestHelper helper) {
        ExpansionGameTests.TestPlayer merling = player(helper, "valen");
        setMerling(merling);
        environment(helper, merling, WaterLevel.SUBMERGED);
        merling.setAirSupply(merling.getMaxAirSupply());
        tick(merling, 2); // Let the real fluid cache observe the new environment before measuring.
        merling.setAirSupply(40);
        tick(merling, 20);
        helper.assertTrue(merling.getAirSupply() > 40,
                "Built-in Merling did not refill underwater: " + merling.getAirSupply());

        environment(helper, merling, WaterLevel.DRY);
        merling.setAirSupply(20);
        float health = merling.getHealth();
        int transition = -1;
        int damageTick = -1;
        String damage = "none";
        for (int elapsed = 1; elapsed <= 60 && damageTick < 0; elapsed++) {
            tick(merling, 1);
            if (transition < 0 && merling.getAirSupply() < 20) transition = elapsed;
            if (merling.getHealth() < health) {
                damageTick = elapsed;
                damage = damageId(merling.getLastDamageSource());
            }
        }
        RunicRacesMod.LOGGER.info("[BreathingGameTest] Built-in Merling shaded dry: firstAirLoss={} firstDamageTick={} damage={} air={} health={}",
                transition, damageTick, damage, merling.getAirSupply(), merling.getHealth());
        helper.assertTrue(transition > 0, "Built-in Merling no longer consumes air on dry land");
        helper.assertTrue(damageTick > 0 && "origins:no_water_for_gills".equals(damage),
                "Built-in Merling dry-land drowning changed: tick=" + damageTick + " damage=" + damage);
        AbilityService.clear(merling, true);
        helper.succeed();
    }
}
