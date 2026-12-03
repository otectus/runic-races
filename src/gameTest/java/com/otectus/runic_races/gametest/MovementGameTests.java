package com.otectus.runic_races.gametest;

import com.otectus.runic_races.ability.AbilityService;
import com.otectus.runic_races.config.RRServerConfig;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.InvocationTargetException;
import java.util.List;

/**
 * Jump and fall physics through the real pipeline. A client runs its own player's jump, travel and move code
 * ({@code LivingEntity.aiStep}); the server learns the jump from the movement packet
 * ({@code handleMovePlayer} calls {@code jumpFromGround}, which posts {@code LivingJumpEvent}) and accounts the
 * fall from the reported movement with {@code ServerPlayer.doCheckFallDamage}. Its own physics tick is discarded
 * and never counts a fall. Pehkui's mixins, when present, transform all of it. Pehkui-specific assertions live in
 * {@link MovementProbe}, loaded reflectively so the required-only runtime stays independent of Pehkui classes.
 */
@GameTestHolder("runic_races")
@PrefixGameTestTemplate(false)
public final class MovementGameTests {
    /** The vanilla standing-jump apex: 0.42 launch, then 0.08 gravity and 0.98 drag per tick. */
    static final double VANILLA_APEX = 1.2522;
    static final String RESIZE_PROTECTION = "runic_races:resize_protection_until";
    private static final String PROBE = "com.otectus.runic_races.gametest.MovementProbe";
    /** Facing +X: forward input walks east. */
    private static final float FACING_EAST = -90f;

    /** A race-set player on a 5×5 stone floor, integrations applied, the resize protection a sync arms already gone. */
    static ExpansionGameTests.TestPlayer player(GameTestHelper h, String race) {
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 4; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        }
        ExpansionGameTests.TestPlayer p = ExpansionGameTests.player(h, race);
        IntegrationManager.syncPlayer(p);
        p.getPersistentData().remove(RESIZE_PROTECTION);
        return p;
    }

    /** Changes the player's race the way a selection does, then re-syncs the integrations. */
    static void setRace(ServerPlayer p, String race) {
        IOriginContainer origins = IOriginContainer.get(p).orElseThrow(() -> new AssertionError("Origins capability absent"));
        origins.setOrigin(RaceHelper.FAMILY_LAYER, ResourceKey.create(OriginsDynamicRegistries.ORIGINS_REGISTRY,
                new ResourceLocation("runic_races", "family_" + RaceRegistry.getFamily(race))));
        origins.setOrigin(RaceHelper.RACE_LAYER, ResourceKey.create(OriginsDynamicRegistries.ORIGINS_REGISTRY, new ResourceLocation("runic_races", race)));
        origins.tick();
        RaceHelper.invalidate(p.getUUID());
        IntegrationManager.syncPlayer(p);
        p.getPersistentData().remove(RESIZE_PROTECTION);
    }

    /** A standing jump: returns the apex height above the start. The player has landed when this returns. */
    static double jump(ServerPlayer p) {
        settle(p);
        double start = p.getY(), apex = start;
        p.setJumping(true);
        for (int tick = 0; tick < 100; tick++) {
            step(p);
            p.setJumping(false);
            apex = Math.max(apex, p.getY());
            if (tick > 1 && p.onGround()) break;
        }
        return apex - start;
    }

    /** Holds jump on level ground and returns how many of {@code hops} landings happened; health is left as it ends. */
    static int hop(ServerPlayer p, int hops) {
        settle(p);
        int landings = 0;
        boolean airborne = false;
        p.setJumping(true);
        for (int tick = 0; tick < 60 * hops && landings < hops; tick++) {
            step(p);
            if (!p.onGround()) airborne = true;
            else if (airborne) {
                airborne = false;
                landings++;
            }
        }
        p.setJumping(false);
        return landings;
    }

    /**
     * Walks the player east into a one-block step while holding jump, the way a player climbs a ledge. Returns
     * whether it ends standing on top; the step is removed and the player put back afterwards.
     */
    static boolean jumpOntoLedge(ServerPlayer p) {
        settle(p);
        Vec3 start = p.position();
        BlockPos step = p.blockPosition().east();
        p.level().setBlock(step, Blocks.STONE.defaultBlockState(), 3);
        p.setYRot(FACING_EAST);
        boolean onTop = false;
        p.setJumping(true);
        for (int tick = 0; tick < 120 && !onTop; tick++) {
            p.zza = 1.0f;
            step(p);
            onTop = p.onGround() && p.getY() > start.y + 0.99;
        }
        p.setJumping(false);
        p.zza = 0;
        p.level().setBlock(step, Blocks.AIR.defaultBlockState(), 3);
        p.setPos(start.x, start.y, start.z);
        return onTop;
    }

    /**
     * A jump off a one-block pillar onto the floor, so the fall is the apex plus one block. Returns the health lost,
     * or NaN when the player never came down onto the floor (the measurement did not happen). The player is put
     * back where it started.
     */
    static float jumpOffLedge(ServerPlayer p) {
        settle(p);
        Vec3 start = p.position();
        BlockPos pillar = p.blockPosition();
        double floor = p.getY();
        p.level().setBlock(pillar, Blocks.STONE.defaultBlockState(), 3);
        p.setPos(p.getX(), pillar.getY() + 1, p.getZ());
        float before = p.getHealth();
        boolean landed = false;
        p.setJumping(true);
        p.setDeltaMovement(0.3, 0, 0);
        for (int tick = 0; tick < 200 && !landed; tick++) {
            step(p);
            p.setJumping(false);
            landed = tick > 1 && p.onGround() && Math.abs(p.getY() - floor) < 0.01;
        }
        p.level().setBlock(pillar, Blocks.AIR.defaultBlockState(), 3);
        float lost = before - p.getHealth();
        p.setPos(start.x, start.y, start.z);
        return landed ? lost : Float.NaN;
    }

    /** Drops the player from {@code blocks} above where it stands and returns the health lost on landing. */
    static float drop(ServerPlayer p, double blocks) {
        settle(p);
        float before = p.getHealth();
        p.setPos(p.getX(), p.getY() + blocks, p.getZ());
        p.setOnGround(false);
        for (int tick = 0; tick < 600 && !p.onGround() && !p.isInWater(); tick++) step(p);
        // Water ends a fall where it is entered; keep sinking a little so the landing tick runs as it would.
        for (int tick = 0; tick < 40 && p.isInWater() && !p.onGround(); tick++) step(p);
        return before - p.getHealth();
    }

    /**
     * The jump a server performs when a client's movement packet reports leaving the ground. Returns the
     * resulting vertical velocity; {@code hurtMarked} tells whether anything asked to push a velocity packet.
     */
    static double serverJump(ServerPlayer p) {
        settle(p);
        p.hurtMarked = false;
        p.jumpFromGround();
        return p.getDeltaMovement().y;
    }

    static void settle(ServerPlayer p) {
        p.setHealth(p.getMaxHealth());
        p.invulnerableTime = 0;
        p.hurtTime = 0;
        p.fallDistance = 0;
        p.setDeltaMovement(Vec3.ZERO);
        p.setOnGround(true);
        p.tickCount = 1; // Player.aiStep heals on tick 0 in peaceful worlds
        p.getPersistentData().remove(RESIZE_PROTECTION);
    }

    /** One tick as the pipeline runs it: the client-side physics, then the server's fall accounting of the reported movement. */
    private static void step(ServerPlayer p) {
        double x = p.getX(), y = p.getY(), z = p.getZ();
        p.aiStep();
        p.doCheckFallDamage(p.getX() - x, p.getY() - y, p.getZ() - z, p.onGround());
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 100)
    public static void withoutPehkuiJumpsAndFallsAreVanilla(GameTestHelper h) {
        // The toggle must be readable from the live server config on every profile.
        RRServerConfig.SMALL_RACE_JUMP_COMPENSATION.get();
        if (!ModList.get().isLoaded("pehkui")) {
            for (String race : List.of("iron_one", "faerie", "moss_one", "primian")) {
                ExpansionGameTests.TestPlayer p = player(h, race);
                double apex = jump(p);
                h.assertTrue(Math.abs(apex - VANILLA_APEX) < 0.02, race + " apex without Pehkui: " + apex);
                h.assertTrue(p.getHealth() == p.getMaxHealth(), race + " hurt itself landing a jump");
                h.assertTrue(jumpOntoLedge(p), race + " cannot jump onto a one-block step without Pehkui");
                h.assertTrue(drop(p, 1) == 0, race + " hurt by a one-block drop");
                h.assertTrue(drop(p, 4) == 1, race + " four-block drop damage is not vanilla's 1");
                AbilityService.clear(p, true);
            }
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 100)
    public static void serverSideJumpNeverForcesVelocity(GameTestHelper h) {
        // 1.7.2's server handler rewrote this velocity and set hurtMarked, so the forced packet re-launched the
        // client mid-air. The server's jump must stay exactly what jumpFromGround computes, with no packet asked.
        if (!ModList.get().isLoaded("pehkui")) {
            for (String race : List.of("iron_one", "sprite", "primian")) {
                ExpansionGameTests.TestPlayer p = player(h, race);
                double launch = serverJump(p);
                h.assertTrue(!p.hurtMarked, race + ": the server's jump asked for a velocity packet");
                h.assertTrue(launch == (double) 0.42F, race + ": the server's jump velocity was rewritten to " + launch);
                AbilityService.clear(p, true);
            }
            h.succeed();
            return;
        }
        probe(h, "serverJump");
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 100)
    public static void shortRacesClearOneBlockWithoutHurtingThemselves(GameTestHelper h) {
        probe(h, "shortRaces");
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 100)
    public static void bodyOnlyNormalAndTallRacesKeepTheirJumps(GameTestHelper h) {
        probe(h, "unchangedRaces");
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 100)
    public static void vanillaJumpAndFallModifiersStayEffective(GameTestHelper h) {
        probe(h, "vanillaModifiers");
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 100)
    public static void externalPehkuiContributionsSurviveRacialSync(GameTestHelper h) {
        probe(h, "externalContributions");
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 100)
    public static void stableResyncKeepsFallAndSkipsResizeProtection(GameTestHelper h) {
        probe(h, "stableResync");
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 100)
    public static void deferredGrowthKeepsMatchingJumpCompensation(GameTestHelper h) {
        probe(h, "deferredGrowth");
    }

    @GameTest(templateNamespace = "runic_races", template = "empty", timeoutTicks = 100)
    public static void disabledAdapterRemovesOwnedEffectsAndRetriesBlockedGrowth(GameTestHelper h) {
        probe(h, "disabledAdapter");
    }

    private static void probe(GameTestHelper h, String scenario) {
        if (ModList.get().isLoaded("pehkui")) {
            try {
                Class.forName(PROBE).getMethod(scenario, GameTestHelper.class).invoke(null, h);
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof RuntimeException cause) throw cause;
                throw new IllegalStateException(e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        h.succeed();
    }
}
