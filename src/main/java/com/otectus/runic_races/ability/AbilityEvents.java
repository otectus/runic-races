package com.otectus.runic_races.ability;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.action.AfflictHostilesAction;
import com.otectus.runic_races.action.BuffAlliesAction;
import com.otectus.runic_races.util.RaceHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

@Mod.EventBusSubscriber(modid = RunicRacesMod.MOD_ID)
public final class AbilityEvents {
    private record Reveal(UUID target, UUID generation, long expires) {}
    private static final Map<UUID, Reveal> REVEALS = new HashMap<>();
    private static final int MAX_ARROW_TRAILS_PER_OWNER = 4;

    private static final class ArrowTrail {
        final UUID arrow, generation;
        final long expires;
        Vec3 previous;
        ArrowTrail(AbstractArrow arrow, UUID generation, long expires) {
            this.arrow = arrow.getUUID();
            this.generation = generation;
            this.expires = expires;
            this.previous = arrow.position();
        }
    }

    private static final Map<UUID, ArrayDeque<ArrowTrail>> ARROW_TRAILS = new HashMap<>();

    private record PendingBreak(ResourceKey<Level> dimension, BlockState state, long tick, UUID generation) {}
    /** Per-owner pending mining buckets for O(1) per-player cap checks (RR-026). */
    private static final Map<UUID, Map<BlockPos, PendingBreak>> PENDING_BREAKS = new HashMap<>();

    private AbilityEvents() {}

    public static void reveal(ServerPlayer p, LivingEntity e, int ticks) {
        var session = AbilityService.session(p);
        if (session != null) {
            REVEALS.put(p.getUUID(), new Reveal(e.getUUID(), session.generation, AbilityService.now(p) + ticks));
        }
    }

    /** Clears transient reveal, arrow trail, and pending mining state for one player (RR-005). */
    public static void clearTransient(UUID playerId) {
        REVEALS.remove(playerId);
        ARROW_TRAILS.remove(playerId);
        PENDING_BREAKS.remove(playerId);
    }

    public static int pendingBreakCount() {
        int total = 0;
        for (Map<BlockPos, PendingBreak> bucket : PENDING_BREAKS.values()) total += bucket.size();
        return total;
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            RaceHelper.invalidateServer(p.getUUID());
            LegacyCooldownLedger.load(p);
            AbilityService.reconcileIdentity(p);
        }
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            RaceHelper.invalidateServer(p.getUUID());
            AbilityService.reconcileIdentity(p);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        AbilityService.tick(p);
        LegacyCooldownLedger.tick(p);
        if (p.tickCount % 2 == 0) arrowTrails(p);
        Reveal reveal = REVEALS.get(p.getUUID());
        if (reveal != null) {
            LivingEntity target = AbilityService.entity(p, reveal.target);
            var session = AbilityService.session(p);
            if (reveal.expires <= AbilityService.now(p) || target == null || session == null
                    || !reveal.generation.equals(session.generation) || !RaceHelper.isRace(p, "grove_elf")) {
                REVEALS.remove(p.getUUID());
            } else if (p.tickCount % 10 == 0 && p.distanceToSqr(target) <= 4096 && TargetPolicy.visible(p, target)) {
                AbilityService.ownerCue(p, target.getBoundingBox().getCenter(), "reveal");
            }
        }
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent e) {
        if (e.phase == TickEvent.Phase.END) {
            AbilityService.serverTick(e.getServer(), Integer.toUnsignedLong(e.getServer().getTickCount()));
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        AbilityService.stop();
        REVEALS.clear();
        ARROW_TRAILS.clear();
        PENDING_BREAKS.clear();
        AfflictHostilesAction.clearWarnings();
        BuffAlliesAction.clearWarnings();
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            LegacyCooldownLedger.onLogout(p);
            AbilityService.clear(p, true);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            LegacyCooldownLedger.onLogout(p);
            AbilityService.clear(p, true);
            clearTransient(p.getUUID());
        }
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            RaceHelper.invalidateServer(p.getUUID());
            AbilityService.clear(p, false);
            clearTransient(p.getUUID());
            AbilityService.reconcileIdentity(p);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent e) {
        if (!e.isCanceled() && e.getEntity() instanceof ServerPlayer p) {
            LegacyCooldownLedger.save(p);
            AbilityService.clear(p, false);
            clearTransient(p.getUUID());
        }
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone e) {
        if (!(e.getOriginal() instanceof ServerPlayer old) || !(e.getEntity() instanceof ServerPlayer next)) return;
        AbilityService.save(old);
        if (old.getPersistentData().contains(AbilityService.SAVE_KEY)) {
            next.getPersistentData().put(AbilityService.SAVE_KEY, old.getPersistentData().getCompound(AbilityService.SAVE_KEY).copy());
        }
        LegacyCooldownLedger.copyOnClone(old, next);
        AbilityService.clear(old, true);
        clearTransient(old.getUUID());
        RaceHelper.invalidateServer(old.getUUID());
        RaceHelper.invalidateServer(next.getUUID());
    }

    @SubscribeEvent
    public static void reload(OnDatapackSyncEvent e) {
        if (e.getPlayer() == null) {
            REVEALS.clear();
            ARROW_TRAILS.clear();
            PENDING_BREAKS.clear();
            com.otectus.runic_races.presentation.PresentationScheduler.clearAll();
            AfflictHostilesAction.clearWarnings();
            BuffAlliesAction.clearWarnings();
            AbilityService.reload(e.getPlayerList().getServer());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void damage(LivingHurtEvent e) {
        if (e.getEntity().level().isClientSide || e.getAmount() <= 0) return;
        if (e.getSource().getEntity() instanceof ServerPlayer attacker && AbilityService.withdrawn(attacker)) {
            e.setCanceled(true);
            return;
        }
        float damage = DamageHooks.outgoing(e.getEntity(), e.getSource(), e.getAmount());
        if (e.getEntity() instanceof ServerPlayer p && !DamagePolicy.bypass(e.getSource())) {
            AbilityService.Session s = AbilityService.reconcileIdentity(p);
            if (s != null && RaceHelper.isRace(p, s.race)) {
                if (DamagePolicy.magic(e.getSource())) damage *= 1 - Math.min(1, s.trait("magic_reduction"));
                else if (DamagePolicy.physical(e.getSource())) damage *= 1 + s.trait("physical_extra");
                if (DamagePolicy.projectile(e.getSource())) damage *= 1 + s.trait("projectile_extra");
                if (e.getSource().is(DamageTypeTags.IS_EXPLOSION)) damage *= 1 + s.trait("explosion_extra");
                if (e.getSource().is(DamageTypeTags.IS_FIRE)) damage *= 1 + s.trait("fire_extra");
                if (e.getSource().is(DamageTypeTags.IS_FREEZING) && s.cold) damage *= 1 + s.trait("cold_freeze_extra");
                if (s.trait("sun_extra") > 0 && RacialEnvironment.sunlight(p)) damage *= 1 + s.trait("sun_extra");
            }
        }
        e.setAmount(damage);
    }

    @SubscribeEvent
    public static void fall(LivingFallEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            var s = AbilityService.session(p);
            if (s != null && s.trait("fall_reduction") > 0) {
                e.setDamageMultiplier(e.getDamageMultiplier() * (float) (1 - Math.min(1, s.trait("fall_reduction"))));
            }
        }
    }

    @SubscribeEvent
    public static void underbrush(LivingAttackEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && RaceHelper.isRace(p, "grove_elf")
                && e.getSource().is(DamageTypes.SWEET_BERRY_BUSH)) {
            e.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void arrow(EntityJoinLevelEvent e) {
        if (e.isCanceled() || e.getLevel().isClientSide || e.loadedFromDisk()
                || !(e.getEntity() instanceof AbstractArrow arrow)
                || !(arrow.getOwner() instanceof ServerPlayer p)) return;
        var s = AbilityService.session(p);
        if (s == null || s.tuning == null || s.tuning.kind() != AbilityKind.GROVE_ELF || !s.prepared
                || !s.live(AbilityService.now(p))
                || !(arrow.isCritArrow() || arrow.shotFromCrossbow())
                || !(p.getMainHandItem().getItem() instanceof BowItem || p.getMainHandItem().getItem() instanceof CrossbowItem
                || p.getOffhandItem().getItem() instanceof BowItem || p.getOffhandItem().getItem() instanceof CrossbowItem)) {
            return;
        }
        CompoundTag shot = new CompoundTag();
        shot.putUUID("owner", p.getUUID());
        shot.putUUID("generation", s.generation);
        shot.putFloat("fraction", s.tuning.amount("fraction"));
        shot.putFloat("cap", s.tuning.amount("bonus"));
        shot.putInt("reveal_ticks", s.tuning.ticks("effect_ticks"));
        shot.putLong("expires", AbilityService.now(p) + 1200);
        arrow.getPersistentData().put(DamageHooks.SHOT_KEY, shot);

        ArrayDeque<ArrowTrail> trails = ARROW_TRAILS.computeIfAbsent(p.getUUID(), ignored -> new ArrayDeque<>());
        while (trails.size() >= MAX_ARROW_TRAILS_PER_OWNER) trails.removeFirst();
        trails.addLast(new ArrowTrail(arrow, s.generation, shot.getLong("expires")));
        s.prepared = false;
        s.until = 0;
        AbilityService.sync(p, s, true);
    }

    private static void arrowTrails(ServerPlayer p) {
        ArrayDeque<ArrowTrail> trails = ARROW_TRAILS.get(p.getUUID());
        if (trails == null) return;
        var s = AbilityService.session(p);
        if (!p.isAlive() || s == null || !RaceHelper.isRace(p, "grove_elf")) {
            ARROW_TRAILS.remove(p.getUUID());
            return;
        }
        var iterator = trails.iterator();
        while (iterator.hasNext()) {
            ArrowTrail trail = iterator.next();
            var entity = p.serverLevel().getEntity(trail.arrow);
            if (trail.expires <= AbilityService.now(p) || !trail.generation.equals(s.generation)
                    || !(entity instanceof AbstractArrow arrow) || !arrow.isAlive() || arrow.getOwner() != p
                    || arrow.getPersistentData().getCompound(DamageHooks.SHOT_KEY).getBoolean("spent")) {
                iterator.remove();
                continue;
            }
            var position = arrow.position();
            if (position.distanceToSqr(trail.previous) < 1.0e-6 && arrow.getDeltaMovement().lengthSqr() < 1.0e-6) {
                iterator.remove();
                continue;
            }
            AbilityFeedback.arrow(p, trail.previous, position);
            trail.previous = position;
        }
        if (trails.isEmpty()) ARROW_TRAILS.remove(p.getUUID());
    }

    @SubscribeEvent
    public static void breakSpeed(PlayerEvent.BreakSpeed e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getPosition().isEmpty()) return;
        if (AbilityService.withdrawn(p)) { e.setCanceled(true); return; }
        var s = AbilityService.session(p);
        if (s == null || s.tuning == null) return;
        if (s.tuning.kind() == AbilityKind.TIDE_ELF && p.isEyeInFluid(FluidTags.WATER)
                && !EnchantmentHelper.hasAquaAffinity(p)
                && e.getState().canHarvestBlock(p.level(), e.getPosition().get(), p)) {
            e.setNewSpeed(e.getNewSpeed() * 5);
        }
        if (s.tuning.kind() == AbilityKind.MOUNTAIN_ONE && s.live(AbilityService.now(p)) && s.charges > 0
                && e.getState().is(RacialTags.QUARRY)
                && e.getState().getDestroySpeed(p.level(), e.getPosition().get()) >= 0
                && e.getState().canHarvestBlock(p.level(), e.getPosition().get(), p)) {
            e.setNewSpeed(e.getNewSpeed() * (1 + s.tuning.amount("fraction")));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void broken(BlockEvent.BreakEvent e) {
        if (e.isCanceled() || !(e.getPlayer() instanceof ServerPlayer p)) return;
        var s = AbilityService.session(p);
        if (s != null && s.tuning != null && s.tuning.kind() == AbilityKind.MOUNTAIN_ONE
                && s.live(AbilityService.now(p)) && s.charges > 0
                && e.getState().is(RacialTags.QUARRY)
                && e.getState().getDestroySpeed(p.level(), e.getPos()) >= 0
                && e.getState().canHarvestBlock(p.level(), e.getPos(), p)) {
            Map<BlockPos, PendingBreak> bucket = PENDING_BREAKS.computeIfAbsent(p.getUUID(), k -> new HashMap<>(4));
            if (bucket.size() < 10) {
                bucket.put(e.getPos().immutable(),
                        new PendingBreak(p.serverLevel().dimension(), e.getState(), AbilityService.now(p), s.generation));
            }
        }
    }

    @SubscribeEvent
    public static void verifyBreaks(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || PENDING_BREAKS.isEmpty()) return;
        long serverTick = Integer.toUnsignedLong(e.getServer().getTickCount());
        Iterator<Map.Entry<UUID, Map<BlockPos, PendingBreak>>> ownerIt = PENDING_BREAKS.entrySet().iterator();
        while (ownerIt.hasNext()) {
            Map.Entry<UUID, Map<BlockPos, PendingBreak>> ownerEntry = ownerIt.next();
            UUID playerId = ownerEntry.getKey();
            Map<BlockPos, PendingBreak> bucket = ownerEntry.getValue();
            ServerPlayer p = e.getServer().getPlayerList().getPlayer(playerId);
            if (p == null) {
                ownerIt.remove();
                continue;
            }
            Iterator<Map.Entry<BlockPos, PendingBreak>> posIt = bucket.entrySet().iterator();
            while (posIt.hasNext()) {
                Map.Entry<BlockPos, PendingBreak> posEntry = posIt.next();
                PendingBreak data = posEntry.getValue();
                if (data.tick >= serverTick) continue;
                posIt.remove();
                if (p.level().dimension() != data.dimension || !p.level().hasChunkAt(posEntry.getKey())) continue;
                var s = AbilityService.session(p);
                if (s != null && s.tuning != null && s.tuning.kind() == AbilityKind.MOUNTAIN_ONE
                        && s.live(AbilityService.now(p)) && s.generation.equals(data.generation)
                        && s.charges > 0 && !p.level().getBlockState(posEntry.getKey()).equals(data.state)) {
                    s.charges--;
                    if (s.charges == 0) s.until = 0;
                    AbilityFeedback.impact(p, posEntry.getKey().getCenter(), AbilityKind.MOUNTAIN_ONE);
                    AbilityService.sync(p, s, true);
                }
            }
            if (bucket.isEmpty()) ownerIt.remove();
        }
    }

    @SubscribeEvent
    public static void consumed(LivingEntityUseItemEvent.Finish e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        var s = AbilityService.session(p);
        if (s == null) return;
        if (s.tuning != null && s.tuning.kind() == AbilityKind.TIDE_ELF && e.getItem().getItem() instanceof PotionItem) {
            AbilityService.refreshGillsFromDrink(p, s);
        }
        if (s.trait("food_bonus") > 0 && e.getItem().isEdible()) {
            boolean isMossOne = s.tuning != null && s.tuning.kind() == AbilityKind.MOSS_ONE;
            if (!isMossOne || e.getItem().is(RacialTags.MUSHROOM_FOOD)) {
                var food = p.getFoodData();
                food.setFoodLevel(Math.min(20, food.getFoodLevel() + (int) s.trait("food_bonus")));
                food.setSaturation(Math.min(food.getFoodLevel(), food.getSaturationLevel() + (float) s.trait("saturation_bonus")));
            }
        }
    }

    @SubscribeEvent
    public static void interaction(PlayerInteractEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && AbilityService.withdrawn(p) && e.isCancelable()) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void use(LivingEntityUseItemEvent.Start e) {
        if (e.getEntity() instanceof ServerPlayer p && AbilityService.withdrawn(p)) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void attack(AttackEntityEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && AbilityService.withdrawn(p)) e.setCanceled(true);
    }
}
