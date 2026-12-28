package com.otectus.runic_races.event;

import com.mojang.datafixers.util.Pair;
import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.common.state.RaceStateFlags;
import com.otectus.runic_races.common.state.RaceStateTracker;
import com.otectus.runic_races.network.NetworkHandler;
import com.otectus.runic_races.network.S2CAdaptationStacksPacket;
import com.otectus.runic_races.network.S2CScreenCuePacket;
import com.otectus.runic_races.presentation.CueType;
import com.otectus.runic_races.presentation.RunicPresentation;
import com.otectus.runic_races.presentation.SignatureKey;
import com.otectus.runic_races.race.RaceRegistry;
import com.otectus.runic_races.registry.ModPowerFactories;
import com.otectus.runic_races.util.Hostility;
import com.otectus.runic_races.util.RaceHelper;
import com.otectus.runic_races.util.OriginsPowerHelper;
import io.github.edwinmindcraft.apoli.api.component.IPowerContainer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingBreatheEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Map;
import java.util.UUID;

/**
 * Central Forge event handler for racial mechanics that operate at the engine level,
 * outside of what Origins data-driven powers can express.
 *
 * Handles:
 * - Feline Nine Lives (lethal damage prevention)
 * - Reaper death-site revival
 * - Forge One / Runic One forge blessings
 * - Valen shoulder-check and landing cues
 * - Lightweight-race knockback amplification (LivingKnockBackEvent)
 * - Venomous melee (Arachnid/Serpen) and Blood Elf lifesteal
 * - Brief contact-damage suppression during Pehkui resizes (both growing and shrinking)
 */
public class RacialEventHandler {

    // NBT tag keys for cooldown tracking.
    // NOTE: several key *strings* predate the current race names (vampire/revenant) — they are
    // persisted in player NBT, so the strings stay stable while the Java identifiers use the
    // real race names.
    private static final String ZOMBIE_SUN_TICKS = "runic_races:vampire_sun_ticks";
    private static final String ADAPT_STACKS = "runic_races:human_adapt_stacks";
    private static final String ADAPT_LAST_TICK = "runic_races:human_adapt_last_tick";
    private static final String ADAPT_BIOME = "runic_races:human_adapt_last_biome";
    private static final String ADAPT_SYNCED_STACKS = "runic_races:human_adapt_synced_stacks";
    private static final String ADAPT_LAST_KILL_TYPE = "runic_races:human_adapt_last_kill_type";
    private static final UUID ADAPT_UUID = UUID.fromString("a7b3c8d5-3456-6789-abcd-ef0123456789");
    private static final int ADAPT_STACK_DECAY_TICKS = 1200; // 60s
    private static final int ADAPT_STACK_CAP = 5;
    private static final String REAPER_REVIVAL_COOLDOWN = "runic_races:revenant_revival_cd";
    private static final String REAPER_DEATH_X = "runic_races:death_x";
    private static final String REAPER_DEATH_Y = "runic_races:death_y";
    private static final String REAPER_DEATH_Z = "runic_races:death_z";
    private static final String REAPER_DEATH_DIM = "runic_races:death_dim";
    private static final String RESIZE_PROTECTION_UNTIL = "runic_races:resize_protection_until";
    private static final String VALEN_SHOVE_LATCH = "runic_races:valen_shove_latch";
    private static final String WYRM_LOW_HP_LAST = "runic_races:wyrm_low_hp_last";
    private static final String WYRM_LOW_HP_ACTIVE = "runic_races:wyrm_low_hp_active";

    // Cooldowns in ticks
    private static final int NINE_LIVES_CD_TICKS = 18000; // 15 minutes
    private static final int REAPER_REVIVAL_CD_TICKS = 36000; // 30 minutes
    private static final ResourceLocation NINE_LIVES_RESOURCE = new ResourceLocation(RunicRacesMod.MOD_ID, "feline/nine_lives_cooldown_timer");
    private static final Map<String, ResourceLocation> LEGACY_SUN_POWERS = Map.of(
            "zombie", new ResourceLocation(RunicRacesMod.MOD_ID, "zombie/sunlight_decay_sun_burn"),
            "deep_one", new ResourceLocation(RunicRacesMod.MOD_ID, "deep_one/sunlight_blindness_sun_slow"),
            "dark_elf", new ResourceLocation(RunicRacesMod.MOD_ID, "dark_elf/sunlight_sensitivity_sun_slow"),
            "skeleton", new ResourceLocation(RunicRacesMod.MOD_ID, "skeleton/brittle_bones_sun"),
            "wraith", new ResourceLocation(RunicRacesMod.MOD_ID, "wraith/half_bound_sun_weak"),
            "reaper", new ResourceLocation(RunicRacesMod.MOD_ID, "reaper/touch_of_the_grave_sun_weak"));
    private static final Map<String, ResourceLocation> FIRE_WEAK_POWERS = Map.of(
            "dryad", new ResourceLocation(RunicRacesMod.MOD_ID, "dryad/kindling_fire"),
            "arachnid", new ResourceLocation(RunicRacesMod.MOD_ID, "arachnid/fragile_carapace_fire"),
            "nymph", new ResourceLocation(RunicRacesMod.MOD_ID, "nymph/bound_to_water_fire"),
            "ice_drake", new ResourceLocation(RunicRacesMod.MOD_ID, "ice_drake/thaw_fire"),
            "frost_one", new ResourceLocation(RunicRacesMod.MOD_ID, "frost_one/forged_for_cold_fire"),
            "sea_serpen", new ResourceLocation(RunicRacesMod.MOD_ID, "sea_serpen/landbound_coils_fire"),
            "ice_elf", new ResourceLocation(RunicRacesMod.MOD_ID, "ice_elf/cold_blooded_fire"));
    private static final Map<String, ResourceLocation> SUBMERGED_WEAK_POWERS = Map.of(
            "feline", new ResourceLocation(RunicRacesMod.MOD_ID, "feline/hydrophobia_water"),
            "volt_drake", new ResourceLocation(RunicRacesMod.MOD_ID, "volt_drake/grounded_wet"),
            "fire_drake", new ResourceLocation(RunicRacesMod.MOD_ID, "fire_drake/cold_quenches_fire_water"),
            "demon", new ResourceLocation(RunicRacesMod.MOD_ID, "demon/holy_vulnerability_water"),
            "forge_one", new ResourceLocation(RunicRacesMod.MOD_ID, "forge_one/stone_heavy_water_slow"));

    private static boolean isActive(ServerPlayer player, ResourceLocation power) {
        return IPowerContainer.get(player).map(container -> container.getPower(power))
                .filter(holder -> holder.isBound() && holder.value().isActive(player)).isPresent();
    }

    private static boolean hasPower(ServerPlayer player, ResourceLocation power) {
        return IPowerContainer.get(player).map(c -> c.hasPower(power)).orElse(false);
    }

    @SubscribeEvent
    public void onLivingBreathe(LivingBreatheEvent event) {
        if (event.getEntity() instanceof Player player
                && player.isEyeInFluidType(ForgeMod.WATER_TYPE.get())
                && IPowerContainer.hasPower(player, ModPowerFactories.AMPHIBIOUS_BREATHING.get())) {
            // Refill a partially depleted reserve using Forge's normal air refill amount.
            event.setCanBreathe(true);
            event.setCanRefillAir(true);
        }
    }

    // ==================== FELINE: NINE LIVES ====================

    /**
     * Intercepts lethal damage for Feline. If the player would die and Nine Lives
     * is off cooldown, cancel the death: set health to 1, grant brief invulnerability,
     * and start the cooldown.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLivingDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        if (hasResizeProtection(player) && isResizeContactDamage(event.getSource())) {
            event.setAmount(0);
            RunicRacesMod.debug("[RunicRaces] Suppressed resize contact damage '{}' for {}",
                    event.getSource().getMsgId(), player.getName().getString());
            return;
        }

        String race = RaceHelper.getRaceName(player).orElse(null);
        if (race == null) return;

        // === Fragility procs: make "you are the squishy one" audible/visible (Minor tier) ===
        // One shared 3-second debounce channel so a mob combo doesn't spam the cue.
        if (event.getAmount() > 0.0f && player.level() instanceof ServerLevel) {
            fireFragilityProc(player, race, event);
        }

        // === FELINE: NINE LIVES ===
        if ("feline".equals(race)) {
            // Don't burn the 15-minute charge on deaths it can't prevent (void, /kill):
            // Resistance V doesn't stop invulnerability-bypassing damage, so the player
            // would spend the charge and die a second later anyway.
            if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;

            float currentHealth = player.getHealth();
            float incomingDamage = event.getAmount();

            // Would this kill or nearly kill the player?
            if (currentHealth - incomingDamage <= 0.0f) {
                if (OriginsPowerHelper.isResourceReady(player, NINE_LIVES_RESOURCE)) {
                    // Trigger Nine Lives: cancel the lethal damage
                    event.setAmount(0);
                    player.setHealth(2.0f); // 1 heart
                    player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 40, 4)); // Resistance V, 2s
                    player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 60, 1)); // Regen II, 3s
                    // A spent life leaves you shaken: brief vulnerability window so a
                    // cheated death is a scramble to safety, not a free re-engage.
                    player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 1)); // Weakness II, 5s
                    OriginsPowerHelper.setResourceValue(player, NINE_LIVES_RESOURCE, NINE_LIVES_CD_TICKS);

                    RunicPresentation.fire(player, SignatureKey.FELINE_NINE_LIVES);
                    RunicRacesMod.debug("[RunicRaces] Nine Lives triggered for {}", player.getName().getString());
                }
            }
        }
    }

    /**
     * Victim-side weakness cues (Minor tier). Each fragile race gets its own
     * "that hurt more than it should" audio-visual language when its weakness actually
     * bites. Gating stays here; the recipes live in {@link SignatureRegistry}. All
     * seven share one debounce channel so a mob combo can't chain different cues.
     */
    private void fireFragilityProc(ServerPlayer player, String race, LivingDamageEvent event) {
        float amount = event.getAmount();
        boolean fall = event.getSource().is(DamageTypeTags.IS_FALL);
        boolean magic = event.getSource().is(net.minecraft.world.damagesource.DamageTypes.MAGIC)
                || event.getSource().is(net.minecraft.world.damagesource.DamageTypes.INDIRECT_MAGIC);

        SignatureKey key = switch (race) {
            case "high_elf" -> amount >= 5.0f ? SignatureKey.HIGH_ELF_FRAGILITY : null;
            case "arachnid" -> amount >= 5.0f ? SignatureKey.ARACHNID_FRAGILITY : null;
            case "skeleton" -> (fall || amount >= 5.0f) ? SignatureKey.SKELETON_FRAGILITY : null;
            case "avian" -> fall ? SignatureKey.AVIAN_FRAGILITY : null;
            case "sprite" -> amount >= 4.0f ? SignatureKey.SPRITE_FRAGILITY : null;
            case "celeron" -> amount >= 4.0f ? SignatureKey.CELERON_FRAGILITY : null;
            case "demon" -> magic ? SignatureKey.DEMON_FRAGILITY : null;
            default -> null;
        };
        if (key != null) {
            RunicPresentation.fireProc(player, key, "fragility", 60);
        }
    }

    // ==================== REAPER: DEATH-SITE REVIVAL ====================

    /**
     * On death, if the player is a Reaper and revival is off cooldown,
     * record the death location for revival on respawn.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onAnyLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        // Primian Adaptation: bump a stack when a kill is a *different* mob type than the
        // last one — farming a single spawner doesn't stack. Separate @SubscribeEvent so it
        // doesn't compete with the Reaper priority hook below.
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer)) return;
        if (!RaceHelper.isRace(killer, "primian")) return;

        CompoundTag data = killer.getPersistentData();
        ResourceLocation killedId = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES
                .getKey(event.getEntity().getType());
        String killedType = killedId == null ? "" : killedId.toString();
        if (killedType.equals(data.getString(ADAPT_LAST_KILL_TYPE))) return;
        data.putString(ADAPT_LAST_KILL_TYPE, killedType);

        int stacks = data.getInt(ADAPT_STACKS);
        if (stacks < ADAPT_STACK_CAP) {
            data.putInt(ADAPT_STACKS, stacks + 1);
            data.putLong(ADAPT_LAST_TICK, killer.level().getGameTime());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        CompoundTag data = player.getPersistentData();
        // Always clear any stale pending revival record FIRST — even when this death was
        // canceled by a rescue effect (class survival perk, totem, etc.) — before deciding
        // whether to record a new death site (RR-007).
        removeReaperDeathRecord(data);

        if (event.isCanceled()) return;
        if (!RaceHelper.isRace(player, "reaper")) return;

        long now = player.level().getGameTime();

        // Only record the death site here. The cooldown is stamped on *successful* revival
        // (onPlayerRespawn) so a failed attempt (no safe spot, missing dimension) doesn't
        // burn 30 minutes for nothing.
        if (isCooldownReady(data, REAPER_REVIVAL_COOLDOWN, now, REAPER_REVIVAL_CD_TICKS)) {
            data.putDouble(REAPER_DEATH_X, player.getX());
            data.putDouble(REAPER_DEATH_Y, player.getY());
            data.putDouble(REAPER_DEATH_Z, player.getZ());
            data.putString(REAPER_DEATH_DIM, player.level().dimension().location().toString());

            RunicRacesMod.debug("[RunicRaces] Reaper death recorded for {} at ({}, {}, {})",
                    player.getName().getString(), player.getX(), player.getY(), player.getZ());
        }
    }

    public static void clearReaperDeathRecord(ServerPlayer player) {
        removeReaperDeathRecord(player.getPersistentData());
    }

    public static void clearValenState(ServerPlayer player) {
        player.getPersistentData().remove(VALEN_SHOVE_LATCH);
    }

    private static void removeReaperDeathRecord(CompoundTag data) {
        data.remove(REAPER_DEATH_X);
        data.remove(REAPER_DEATH_Y);
        data.remove(REAPER_DEATH_Z);
        data.remove(REAPER_DEATH_DIM);
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        // A player who logs in alive is not awaiting respawn from death; purge any stale
        // pending Reaper revival coordinates (e.g. from a rescued death or older save).
        // Players who disconnect on the death screen log back in dead (health <= 0, !isAlive)
        // and keep their pending death site until PlayerRespawnEvent consumes it.
        if (player.isAlive() && player.getHealth() > 0.0f) {
            CompoundTag data = player.getPersistentData();
            if (data.contains(REAPER_DEATH_X)) {
                removeReaperDeathRecord(data);
            }
        }
    }

    /**
     * On true death respawn, if the Reaper has a recorded death site, validate the actual
     * destination dimensions and hazards before teleporting there (RR-007).
     */
    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        CompoundTag data = player.getPersistentData();
        if (!data.contains(REAPER_DEATH_X)) return;

        // Copy and consume the pending record immediately so it can never fire twice or linger.
        double x = data.getDouble(REAPER_DEATH_X);
        double y = data.getDouble(REAPER_DEATH_Y);
        double z = data.getDouble(REAPER_DEATH_Z);
        String dim = data.getString(REAPER_DEATH_DIM);
        removeReaperDeathRecord(data);

        // Reject End portal returns and players who are no longer Reaper.
        if (event.isEndConquered() || !RaceHelper.isRace(player, "reaper")) return;

        long now = player.level().getGameTime();
        if (!isCooldownReady(data, REAPER_REVIVAL_COOLDOWN, now, REAPER_REVIVAL_CD_TICKS)) return;

        ResourceLocation dimensionId = ResourceLocation.tryParse(dim);
        ServerLevel targetLevel = dimensionId == null ? null
                : player.server.getLevel(ResourceKey.create(Registries.DIMENSION, dimensionId));
        if (targetLevel != null) {
            Vec3 safePos = findSafeRevivalPosition(player, targetLevel, x, y, z);
            if (safePos != null) {
                player.teleportTo(targetLevel, safePos.x, safePos.y, safePos.z, player.getYRot(), player.getXRot());
                player.setHealth(6.0f); // 3 hearts
                player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 600, 4)); // Resistance V, 30s
                player.addEffect(new MobEffectInstance(MobEffects.GLOWING, 600)); // Visible to others
                RunicPresentation.fire(player, SignatureKey.REAPER_REVIVAL);
                // Success is what consumes the 30-minute cooldown.
                data.putLong(REAPER_REVIVAL_COOLDOWN, player.level().getGameTime());

                RunicRacesMod.debug("[RunicRaces] Reaper {} revived at safe position ({}, {}, {})",
                        player.getName().getString(), safePos.x, safePos.y, safePos.z);
                return;
            }
            RunicRacesMod.LOGGER.warn("[RunicRaces] No safe revival position for Reaper {} near ({}, {}, {}), using normal respawn",
                    player.getName().getString(), x, y, z);
        } else {
            RunicRacesMod.LOGGER.warn("[RunicRaces] Could not restore Reaper {} to death dimension '{}'",
                    player.getName().getString(), dim);
        }
        RunicPresentation.fire(player, SignatureKey.REAPER_REVIVAL_REJECTED);
    }

    // ==================== MOUNTAIN DWARF: FORGE BLESSING ====================

    private static final String FORGE_BLESSING_COOLDOWN = "runic_races:forge_blessing_cd";
    private static final int FORGE_BLESSING_CD_TICKS = 12000; // 10 minutes
    private static final float FORGE_BLESSING_CHANCE = 0.25f; // 25% chance

    /**
     * Forge One's Forge Blessing crafting proc: when crafting items, there is a 25% chance
     * the item receives a bonus enchantment (Unbreaking I-II) representing
     * superior dwarven craftsmanship. 10-minute cooldown between procs.
     *
     * Runic Ones get a weaker version (15% chance, Unbreaking I only).
     */
    @SubscribeEvent
    public void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        String race = RaceHelper.getRaceName(player).orElse(null);
        if (race == null) return;

        boolean isForgeOne = "forge_one".equals(race);
        boolean isRunicOne = "runic_one".equals(race);
        if (!isForgeOne && !isRunicOne) return;

        ItemStack crafted = event.getCrafting();
        if (crafted.isEmpty() || !crafted.isEnchantable()) return;

        CompoundTag data = player.getPersistentData();
        long now = player.level().getGameTime();

        if (!isCooldownReady(data, FORGE_BLESSING_COOLDOWN, now, FORGE_BLESSING_CD_TICKS)) return;

        float chance = isForgeOne ? FORGE_BLESSING_CHANCE : 0.15f;
        if (player.getRandom().nextFloat() >= chance) return;

        // Apply Forge Blessing: add Unbreaking enchantment. Skip items that already carry
        // Unbreaking — ItemStack.enchant appends, so upgrading would leave a duplicate entry.
        int level = isForgeOne ? (player.getRandom().nextFloat() < 0.3f ? 2 : 1) : 1;
        int existing = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.UNBREAKING, crafted);
        if (existing == 0) {
            crafted.enchant(Enchantments.UNBREAKING, level);
            data.putLong(FORGE_BLESSING_COOLDOWN, now);
            RunicPresentation.fire(player, SignatureKey.FORGE_BLESSING, "Unbreaking " + toRoman(level));
            RunicRacesMod.debug("[RunicRaces] Forge Blessing triggered for {} — Unbreaking {} on {}",
                    player.getName().getString(), level, crafted.getDisplayName().getString());
        }
    }

    private static String toRoman(int n) {
        return switch (n) { case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; default -> String.valueOf(n); };
    }

    private static boolean isCooldownReady(CompoundTag data, String key, long now, int cooldownTicks) {
        return !data.contains(key) || now - data.getLong(key) >= cooldownTicks;
    }

    public static void markResizeProtection(ServerPlayer player, int durationTicks) {
        long expiresAt = player.level().getGameTime() + Math.max(1, durationTicks);
        player.getPersistentData().putLong(RESIZE_PROTECTION_UNTIL, expiresAt);
    }

    private static boolean hasResizeProtection(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(RESIZE_PROTECTION_UNTIL)) {
            return false;
        }

        long expiresAt = data.getLong(RESIZE_PROTECTION_UNTIL);
        if (player.level().getGameTime() > expiresAt) {
            data.remove(RESIZE_PROTECTION_UNTIL);
            return false;
        }

        return true;
    }

    private static boolean isResizeContactDamage(DamageSource source) {
        // Restrict resize protection strictly to verified resize contact (RR-024); never cancel unrelated fall damage.
        return source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING);
    }

    /**
     * Validate revival destination using floor coordinates, full standing dimensions (with applied scale),
     * loaded-chunk checks, world border, vertical limits, collision shapes, liquids, and hazards (RR-007).
     * Searches upward by at most 10 blocks without loading chunks.
     */
    public static Vec3 findSafeRevivalPosition(ServerPlayer player, ServerLevel level, double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        double baseY = Math.max(minY + 1, y);
        net.minecraft.world.entity.EntityDimensions standing = player.getDimensions(net.minecraft.world.entity.Pose.STANDING);

        for (int dy = 0; dy <= 10; dy++) {
            double checkY = dy == 0 ? baseY : Math.floor(baseY) + dy;
            if (checkY < minY || checkY + standing.height > maxY) continue;

            net.minecraft.world.phys.AABB bodyBox = standing.makeBoundingBox(x, checkY, z).deflate(1.0e-5);
            if (!level.getWorldBorder().isWithinBounds(bodyBox)) continue;

            if (!isBoxLoadedAndHazardFree(level, bodyBox)) continue;
            if (!level.noCollision(player, bodyBox)) continue;

            net.minecraft.world.phys.AABB supportBox = bodyBox.move(0, -0.12, 0);
            if (!isSupportLoadedAndSafe(level, supportBox)) continue;
            if (!level.getBlockCollisions(player, supportBox).iterator().hasNext()) continue;

            return new Vec3(x, checkY, z);
        }
        return null;
    }

    private static boolean isBoxLoadedAndHazardFree(ServerLevel level, net.minecraft.world.phys.AABB box) {
        net.minecraft.core.BlockPos min = net.minecraft.core.BlockPos.containing(box.minX, box.minY, box.minZ);
        net.minecraft.core.BlockPos max = net.minecraft.core.BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(min, max)) {
            if (!level.hasChunkAt(pos)) return false;
            BlockState state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty()) return false;
            if (isHazardousBlock(state)) return false;
        }
        return true;
    }

    private static boolean isSupportLoadedAndSafe(ServerLevel level, net.minecraft.world.phys.AABB supportBox) {
        net.minecraft.core.BlockPos min = net.minecraft.core.BlockPos.containing(supportBox.minX, supportBox.minY, supportBox.minZ);
        net.minecraft.core.BlockPos max = net.minecraft.core.BlockPos.containing(supportBox.maxX, supportBox.maxY, supportBox.maxZ);
        for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(min, max)) {
            if (!level.hasChunkAt(pos)) return false;
            BlockState state = level.getBlockState(pos);
            if (isHazardousFloor(state)) return false;
        }
        return true;
    }

    private static boolean isHazardousBlock(BlockState state) {
        return state.is(Blocks.LAVA) || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POWDER_SNOW);
    }

    private static boolean isHazardousFloor(BlockState state) {
        return isHazardousBlock(state) || state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA);
    }

    // ==================== PER-PLAYER STATE WATCHER ====================

    /**
     * Every 10 ticks, update race-driven transient state flags for the HUD.
     * Cheap work only — biome/daylight checks, sky-access, short NBT reads.
     * Anything more expensive belongs in its own dedicated power or handler.
     */
    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.player instanceof ServerPlayer player)) return;

        // Valen sprint-end detection runs every END tick so a 2-tick sprint break restores the shove latch (RR-012).
        if (!player.isSprinting()) {
            CompoundTag data = player.getPersistentData();
            if (data.getBoolean(VALEN_SHOVE_LATCH)) {
                data.putBoolean(VALEN_SHOVE_LATCH, false);
            }
        }

        if (player.tickCount % 10 != 0) return;

        // PlayerList#respawn fires Clone and PlayerRespawnEvent synchronously before the new
        // player ever ticks, so an alive player ticking with REAPER_DEATH_X still set can only
        // hold a stale record (e.g. from a post-LOWEST rescue). Clear it so a future unrelated
        // death cannot teleport to an old site.
        if (player.isAlive() && player.getHealth() > 0.0f) {
            CompoundTag data = player.getPersistentData();
            if (data.contains(REAPER_DEATH_X)) {
                removeReaperDeathRecord(data);
            }
        }

        String race = RaceHelper.getRaceName(player).orElse(null);
        if (race == null) {
            applyAdaptationModifier(player, 0);
            return;
        }

        long now = player.level().getGameTime();

        // Use the actual configured power condition for both the gameplay and its sunlight cue.
        ResourceLocation sunlightPower = LEGACY_SUN_POWERS.get(race);
        if (sunlightPower != null) {
            RaceStateTracker.setFlag(player, RaceStateFlags.SUNLIGHT_BURNING, isActive(player, sunlightPower));
        }

        // --- Zombie sunlight audio cues (the burn damage itself is JSON-driven) ---
        if ("zombie".equals(race)) {
            boolean exposedToSun = RaceStateFlags.SUNLIGHT_BURNING.isSet(RaceStateTracker.get(player));
            CompoundTag data = player.getPersistentData();
            int sunTicks = data.getInt(ZOMBIE_SUN_TICKS);
            if (exposedToSun) {
                int newTicks = sunTicks + 10;
                data.putInt(ZOMBIE_SUN_TICKS, newTicks);
                if (sunTicks == 0 && player.level() instanceof ServerLevel level) {
                    level.playSound(null, player.getX(), player.getY(), player.getZ(),
                            net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                            net.minecraft.sounds.SoundSource.PLAYERS, 0.3f, 1.6f);
                    double density = com.otectus.runic_races.config.RRServerConfig.SIGNATURE_PARTICLE_DENSITY.get();
                    int count = com.otectus.runic_races.presentation.ParticleBudget.scale(6, density, 1);
                    if (count > 0) {
                        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                                player.getX(), player.getY() + 1.0, player.getZ(),
                                count, 0.2, 0.4, 0.2, 0.02);
                    }
                }
                if (sunTicks < 60 && newTicks >= 60 && player.level() instanceof ServerLevel level) {
                    level.playSound(null, player.getX(), player.getY(), player.getZ(),
                            net.minecraft.sounds.SoundEvents.BLAZE_SHOOT,
                            net.minecraft.sounds.SoundSource.PLAYERS, 0.4f, 1.2f);
                }
            } else {
                if (sunTicks > 0) data.putInt(ZOMBIE_SUN_TICKS, 0);
            }
        }

        // --- Sky One / Wind Wyrm / Direfang claustrophobia (tight-space) ---
        if ("sky_one".equals(race) || "wind_wyrm".equals(race)) {
            boolean tight = !player.level().canSeeSky(player.blockPosition());
            RaceStateTracker.setFlag(player, RaceStateFlags.TIGHT_SPACE, tight);
        } else if ("direfang".equals(race)) {
            boolean tight = com.otectus.runic_races.ability.RacialEnvironment.deepUnderground(player);
            RaceStateTracker.setFlag(player, RaceStateFlags.TIGHT_SPACE, tight);
        }

        // --- Volt Drake / Gloomskulk open-sky exposure ---
        if ("volt_drake".equals(race)) {
            boolean openSky = player.level().canSeeSky(player.blockPosition());
            RaceStateTracker.setFlag(player, RaceStateFlags.OPEN_SKY, openSky);
        } else if ("gloomskulk".equals(race)) {
            boolean sunExposed = com.otectus.runic_races.ability.RacialEnvironment.sunlight(player);
            RaceStateTracker.setFlag(player, RaceStateFlags.OPEN_SKY, sunExposed);
        }

        // --- Fire-vulnerable readout tied to the actual held weakness power (RR-013) ---
        ResourceLocation firePower = FIRE_WEAK_POWERS.get(race);
        boolean hasFireWeakness = (firePower != null && hasPower(player, firePower))
                || (("mirecap".equals(race) || "moss_one".equals(race))
                && com.otectus.runic_races.ability.RacialTraits.value(player, "fire_extra") > 0.0);
        if (firePower != null || "mirecap".equals(race) || "moss_one".equals(race)) {
            RaceStateTracker.setFlag(player, RaceStateFlags.FIRE_VULNERABLE, hasFireWeakness && player.isOnFire());
        }

        // --- Submerged / wet weakness readout tied to actual held powers (RR-013) ---
        // Iron One and Sky One have no underwater damage multiplier and receive no warning.
        ResourceLocation subPower = SUBMERGED_WEAK_POWERS.get(race);
        if (subPower != null) {
            boolean submerged = hasPower(player, subPower) && player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER);
            RaceStateTracker.setFlag(player, RaceStateFlags.SUBMERGED_WEAK, submerged);
        } else if ("ashmaw".equals(race)) {
            boolean hasQuenched = hasPower(player, new ResourceLocation(RunicRacesMod.MOD_ID, "ashmaw/quenched_iron_wet_attack"))
                    || hasPower(player, new ResourceLocation(RunicRacesMod.MOD_ID, "ashmaw/quenched_iron_wet_vuln"));
            boolean wet = hasQuenched && com.otectus.runic_races.ability.RacialEnvironment.wet(player);
            RaceStateTracker.setFlag(player, RaceStateFlags.SUBMERGED_WEAK, wet);
        }

        // --- Sea Serpen Landbound Coils (eyes above water) ---
        if ("sea_serpen".equals(race)) {
            boolean dry = !player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER);
            RaceStateTracker.setFlag(player, RaceStateFlags.DRY_SLUGGISH, dry);
        }

        // --- Canine / Direfang ravenous hunger readout ---
        if ("canine".equals(race) || "direfang".equals(race)) {
            boolean starving = player.getFoodData().getFoodLevel() < 6;
            RaceStateTracker.setFlag(player, RaceStateFlags.RAVENOUS, starving);
            if ("canine".equals(race) && starving && now % 600 < 10 && player.level() instanceof ServerLevel level) {
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        net.minecraft.sounds.SoundEvents.WOLF_GROWL,
                        net.minecraft.sounds.SoundSource.PLAYERS, 0.25f, 0.6f);
            }
        }

        // --- Faerie cosmetic cold-iron grip readout via item tag (RR-013) ---
        if ("faerie".equals(race)) {
            boolean gripping = isColdIron(player.getMainHandItem()) || isColdIron(player.getOffhandItem());
            RaceStateTracker.setFlag(player, RaceStateFlags.COLD_IRON_GRIP, gripping);
        }

        // --- Blood Elf: heartbeat cue while critically wounded ---
        if ("blood_elf".equals(race) && player.getHealth() / player.getMaxHealth() < 0.2f
                && now % 100 < 10) {
            NetworkHandler.sendToPlayer(player, new S2CScreenCuePacket(CueType.HEARTBEAT_FLASH, 15));
        }

        // --- Primian Adaptation stacks ---
        if ("primian".equals(race)) {
            tickHumanAdaptation(player, now);
        } else {
            applyAdaptationModifier(player, 0);
        }

        // --- Wind Wyrm low-health warning: owner-local on threshold entry, then at most every 200 ticks (RR-030) ---
        if ("wind_wyrm".equals(race)) {
            CompoundTag data = player.getPersistentData();
            boolean wounded = player.getHealth() / player.getMaxHealth() < 0.5f;
            boolean wasWounded = data.getBoolean(WYRM_LOW_HP_ACTIVE);
            if (wounded) {
                long lastCue = data.getLong(WYRM_LOW_HP_LAST);
                if (!wasWounded || now - lastCue >= 200L) {
                    data.putLong(WYRM_LOW_HP_LAST, now);
                    // Owner-local sound packet only — never plays to bystanders (RR-030).
                    player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                            net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(
                                    net.minecraft.sounds.SoundEvents.ENDER_DRAGON_AMBIENT),
                            net.minecraft.sounds.SoundSource.PLAYERS,
                            player.getX(), player.getY(), player.getZ(),
                            0.25f, 0.7f, player.getRandom().nextLong()));
                    double density = com.otectus.runic_races.config.RRServerConfig.SIGNATURE_PARTICLE_DENSITY.get();
                    int count = com.otectus.runic_races.presentation.ParticleBudget.scale(3, density, 0);
                    if (count > 0 && player.level() instanceof ServerLevel serverLevel) {
                        serverLevel.sendParticles(player, net.minecraft.core.particles.ParticleTypes.CLOUD,
                                false, player.getX(), player.getY() + 1.0, player.getZ(),
                                count, 0.5, 0.8, 0.5, 0.02);
                    }
                }
            }
            if (wounded != wasWounded) {
                data.putBoolean(WYRM_LOW_HP_ACTIVE, wounded);
            }
        }
    }

    // ==================== HUMAN ADAPTATION STACKS ====================

    /**
     * Tick-time state machine for Human "Adaptation" stacks.
     * <ul>
     *   <li>Entering a new biome bumps the stack counter up to {@value ADAPT_STACK_CAP}.</li>
     *   <li>{@link #onLivingDeath} also bumps for distinct mob kills (see below).</li>
     *   <li>Each bump resets the decay timestamp. After {@value ADAPT_STACK_DECAY_TICKS}
     *       ticks without a bump, one stack decays.</li>
     *   <li>Transient {@link Attributes#MOVEMENT_SPEED} modifier reflects 1% per stack.</li>
     * </ul>
     */
    private void tickHumanAdaptation(ServerPlayer player, long now) {
        CompoundTag data = player.getPersistentData();
        int stacks = data.getInt(ADAPT_STACKS);
        long lastBump = data.getLong(ADAPT_LAST_TICK);

        // Biome bump: compare against last recorded biome id.
        ResourceLocation biomeId = player.level().getBiome(player.blockPosition())
                .unwrapKey().map(k -> k.location()).orElse(null);
        if (biomeId != null) {
            String current = biomeId.toString();
            if (!current.equals(data.getString(ADAPT_BIOME))) {
                data.putString(ADAPT_BIOME, current);
                if (stacks < ADAPT_STACK_CAP) {
                    stacks++;
                    data.putInt(ADAPT_STACKS, stacks);
                    lastBump = now;
                    data.putLong(ADAPT_LAST_TICK, now);
                    // The moment of learning a new place — a small gold glint.
                    RunicPresentation.fireProc(player, SignatureKey.PRIMIAN_ADAPTATION, 100);
                }
            }
        }

        // Decay: one stack per full decay window since last bump.
        if (stacks > 0 && now - lastBump >= ADAPT_STACK_DECAY_TICKS) {
            stacks--;
            lastBump = now;
            data.putInt(ADAPT_STACKS, stacks);
            data.putLong(ADAPT_LAST_TICK, now);
        }

        applyAdaptationModifier(player, stacks);
        RaceStateTracker.setFlag(player, RaceStateFlags.ADAPTATION_ACTIVE, stacks > 0);

        // Surface the exact stack count on the client (rendered on the "A" rune). Diff to avoid spam.
        if (data.getInt(ADAPT_SYNCED_STACKS) != stacks) {
            data.putInt(ADAPT_SYNCED_STACKS, stacks);
            NetworkHandler.sendToPlayer(player, new S2CAdaptationStacksPacket(stacks));
        }
    }

    /** Apply (or update / remove) the Human Adaptation speed attribute modifier. */
    private static void applyAdaptationModifier(ServerPlayer player, int stacks) {
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) return;
        AttributeModifier existing = attr.getModifier(ADAPT_UUID);
        double target = stacks * 0.01; // +1% per stack
        if (target <= 0.0) {
            if (existing != null) {
                attr.removeModifier(ADAPT_UUID);
                com.otectus.runic_races.diagnostics.RRMetrics.add(com.otectus.runic_races.diagnostics.RRMetrics.Counter.MODIFIER_WRITES);
            }
            return;
        }
        if (existing == null || existing.getAmount() != target) {
            if (existing != null) attr.removeModifier(ADAPT_UUID);
            attr.addTransientModifier(new AttributeModifier(ADAPT_UUID,
                    "Runic Races Human Adaptation", target, AttributeModifier.Operation.MULTIPLY_TOTAL));
            com.otectus.runic_races.diagnostics.RRMetrics.add(com.otectus.runic_races.diagnostics.RRMetrics.Counter.MODIFIER_WRITES,
                    existing == null ? 1 : 2);
        }
    }

    // ==================== HUMAN: UNIVERSAL PALATE ====================

    /**
     * Universal Palate: a human's iron stomach. When a human finishes eating, strip any
     * harmful effects that food just applied (rotten flesh Hunger, pufferfish Poison/Nausea)
     * and top up a little extra saturation. Precise by construction — only the effects the
     * eaten food itself declares are removed, right after it is consumed.
     */
    @SubscribeEvent
    public void onUniversalPalate(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!RaceHelper.isRace(player, "primian")) return;

        FoodProperties food = event.getItem().getFoodProperties(player);
        if (food == null) return;

        for (Pair<MobEffectInstance, Float> pair : food.getEffects()) {
            MobEffectInstance effect = pair.getFirst();
            if (effect != null && effect.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                player.removeEffect(effect.getEffect());
            }
        }

        // Bonus nourishment: small saturation top-up, never above the current food level.
        var foodData = player.getFoodData();
        foodData.setSaturation(Math.min(foodData.getSaturationLevel() + 2.0f, foodData.getFoodLevel()));
    }

    /**
     * Zombie Deathless Flesh: the JSON grants poison/hunger immunity — this only
     * makes the block visible as a puff of grave-ash when something tries.
     */
    @SubscribeEvent
    public void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MobEffect effect = event.getEffectInstance().getEffect();
        if (effect != MobEffects.POISON && effect != MobEffects.HUNGER) return;
        if (!RaceHelper.isRace(player, "zombie")) return;
        RunicPresentation.fireProc(player, SignatureKey.ZOMBIE_DEATHLESS, 100);
    }

    /** Faerie cosmetic cold-iron check via optional item tag (RR-013; replaces substring matching). */
    private static boolean isColdIron(net.minecraft.world.item.ItemStack stack) {
        return !stack.isEmpty() && stack.is(com.otectus.runic_races.ability.RacialTags.COLD_IRON);
    }

    // ==================== KNOCKBACK & MELEE RIDERS ====================

    /**
     * Lightweight races take amplified knockback. Implemented here because a negative
     * {@code generic.knockback_resistance} attribute modifier clamps to the attribute's
     * [0,1] range and silently does nothing.
     */
    @SubscribeEvent
    public void onLivingKnockBack(LivingKnockBackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        String race = RaceHelper.getRaceName(player).orElse(null);
        if (race == null) return;

        float multiplier = RaceRegistry.getKnockbackTaken(race);
        if (multiplier != 1.0f) {
            event.setStrength(event.getStrength() * multiplier);
        }
    }

    /**
     * Committed direct-melee riders keyed off accepted health loss (RR-012):
     * <ul>
     *   <li>Valen: shoulder check shove once per sprint on committed primary melee hit with control permission.</li>
     *   <li>Venomous races (Arachnid, Serpen, Mirecap): Poison I on committed direct melee hit.</li>
     *   <li>Blood Elf: leech 20% of accepted loss; emit siphon cue only for health actually restored.</li>
     * </ul>
     */
    public static void onAcceptedMeleeDamage(ServerPlayer attacker, LivingEntity target, DamageSource source, float actualLoss) {
        onAcceptedMeleeDamage(attacker, target, source, actualLoss, false);
    }

    public static void onAcceptedMeleeDamage(ServerPlayer attacker, LivingEntity target, DamageSource source,
                                             float actualLoss, boolean primarySprintHit) {
        if (com.otectus.runic_races.ability.DamagePolicy.internal(source)) return;
        if (source.getDirectEntity() != attacker || source.getEntity() != attacker) return; // direct melee only
        if (target == attacker || actualLoss <= 0.0f) return;

        String race = RaceHelper.getRaceName(attacker).orElse(null);
        if (race == null) return;

        // Valen shoulder check: only after positive accepted loss on the primary sprinting target (RR-012).
        if ("valen".equals(race) && primarySprintHit && target.isAlive()
                && Hostility.isThreatTo(attacker, target)
                && com.otectus.runic_races.ability.TargetPolicy.control(attacker, target)) {
            CompoundTag data = attacker.getPersistentData();
            if (!data.getBoolean(VALEN_SHOVE_LATCH)
                    && com.otectus.runic_races.ability.RacialTargetEvent.allowed(
                    attacker, target, com.otectus.runic_races.ability.RacialTargetEvent.Action.CONTROL)) {
                data.putBoolean(VALEN_SHOVE_LATCH, true);
                Vec3 look = attacker.getLookAngle();
                target.push(look.x * 0.6, 0.25, look.z * 0.6);
                target.hurtMarked = true;
                RunicPresentation.fire(attacker, SignatureKey.VALEN_SHOULDER_CHECK,
                        target.position().add(0, target.getBbHeight() * 0.5, 0));
            }
        }

        if (RaceRegistry.isVenomous(race)) {
            boolean applied = target.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0));
            if (applied && attacker.level() instanceof ServerLevel level) {
                double density = com.otectus.runic_races.config.RRServerConfig.SIGNATURE_PARTICLE_DENSITY.get();
                int count = com.otectus.runic_races.presentation.ParticleBudget.scale(6, density, 0);
                if (count > 0 && com.otectus.runic_races.presentation.ProcDebounce.tryAcquire(attacker, "venom_cue", 10)) {
                    level.sendParticles(com.otectus.runic_races.registry.ModParticles.VENOM_DRIP.get(),
                            target.getX(), target.getY(0.6), target.getZ(),
                            count, 0.3, 0.3, 0.3, 0.02);
                    level.playSound(null, target.getX(), target.getY(), target.getZ(),
                            net.minecraft.sounds.SoundEvents.SPIDER_STEP,
                            net.minecraft.sounds.SoundSource.PLAYERS, 0.4f, "serpen".equals(race) ? 1.6f : 0.9f);
                }
            }
        }

        if ("blood_elf".equals(race)) {
            // Emit heal cues ONLY for health actually restored (RR-012).
            float hpBefore = attacker.getHealth();
            attacker.heal(actualLoss * 0.2f);
            float actualHealed = attacker.getHealth() - hpBefore;
            if (actualHealed > 0.0f && attacker.level() instanceof ServerLevel level
                    && com.otectus.runic_races.presentation.ProcDebounce.tryAcquire(attacker, "lifesteal_cue", 10)) {
                double density = com.otectus.runic_races.config.RRServerConfig.SIGNATURE_PARTICLE_DENSITY.get();
                if (density > 0.0) {
                    Vec3 from = new Vec3(target.getX(), target.getY(0.6), target.getZ());
                    Vec3 to = new Vec3(attacker.getX(), attacker.getY(0.8), attacker.getZ());
                    Vec3 dir = to.subtract(from);
                    var siphon = com.otectus.runic_races.presentation.ParticleBatch.directed(
                            com.otectus.runic_races.presentation.RaceColors.CRIMSON_BLOOD, false, 5);
                    for (int i = 0; i < 5; i++) {
                        Vec3 p = from.add(dir.scale(i / 4.0));
                        siphon.add(p.x, p.y, p.z, dir.x, dir.y, dir.z, 0.05);
                    }
                    siphon.send(level);
                    int ind = com.otectus.runic_races.presentation.ParticleBudget.scale(3, density, 0);
                    if (ind > 0) {
                        level.sendParticles(net.minecraft.core.particles.ParticleTypes.DAMAGE_INDICATOR,
                                target.getX(), target.getY(0.5), target.getZ(),
                                ind, 0.2, 0.2, 0.2, 0.1);
                    }
                }
                level.playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(),
                        net.minecraft.sounds.SoundEvents.HONEY_DRINK,
                        net.minecraft.sounds.SoundSource.PLAYERS, 0.3f, 1.4f);
            }
        }
    }

    /**
     * Valen: landing from a fall of ≥3 blocks triggers a screen-shake cue
     * for the landing player. Fall damage itself is unaffected.
     */
    @SubscribeEvent
    public void onLivingFall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!RaceHelper.isRace(player, "valen")) return;
        if (event.getDistance() < 3.0f) return;

        NetworkHandler.sendToPlayer(player, new S2CScreenCuePacket(CueType.SHAKE, 5));

        if (player.level() instanceof ServerLevel level) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    net.minecraft.sounds.SoundEvents.IRON_GOLEM_STEP,
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.5f, 0.6f);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD,
                    player.getX(), player.getY() + 0.1, player.getZ(),
                    20, 0.8, 0.1, 0.8, 0.05);
        }
    }

    // ==================== DATA PERSISTENCE ====================

    /**
     * Copy persistent race data (cooldowns, revival locations) when player
     * clones (death/respawn, end portal, etc).
     */
    /** Keys that should only persist across death clones, not end-portal returns. */
    private static final java.util.Set<String> EPHEMERAL_KEYS = java.util.Set.of(
            RESIZE_PROTECTION_UNTIL, "runic_races:last_synced_race",
            REAPER_DEATH_X, REAPER_DEATH_Y, REAPER_DEATH_Z, REAPER_DEATH_DIM,
            VALEN_SHOVE_LATCH
    );

    @SubscribeEvent
    public void onPlayerClone(PlayerEvent.Clone event) {
        // The replacement entity must resolve its race afresh, never from the old entity's memo.
        RaceHelper.invalidateServer(event.getEntity().getUUID());
        CompoundTag oldData = event.getOriginal().getPersistentData();
        CompoundTag newData = event.getEntity().getPersistentData();

        for (String key : oldData.getAllKeys()) {
            if (key.startsWith("runic_races:")
                    && !key.equals(com.otectus.runic_races.ability.AbilityService.SAVE_KEY)
                    && !key.equals(com.otectus.runic_races.ability.LegacyCooldownLedger.SAVE_KEY)) {
                // Never carry Valen sprint latch across replacement (RR-012).
                if (VALEN_SHOVE_LATCH.equals(key)) continue;
                // Skip ephemeral keys (including pending death sites) on non-death clones (End portal return).
                if (!event.isWasDeath() && EPHEMERAL_KEYS.contains(key)) continue;
                newData.put(key, oldData.get(key).copy());
            }
        }
    }
}
