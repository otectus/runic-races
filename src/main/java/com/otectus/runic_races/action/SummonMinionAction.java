package com.otectus.runic_races.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.ability.AbilityFeedback;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import io.github.edwinmindcraft.apoli.api.power.factory.EntityAction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Custom Apoli entity action: summons timed, owner-tagged Grave Servants using full-body
 * collision and support preflight checks across bounded candidate positions (RR-008, RR-023).
 */
public class SummonMinionAction extends EntityAction<SummonMinionAction.Configuration> {

    public static final String OWNER_UUID_TAG = "runic_races:minion_owner";
    public static final String EXPIRY_TAG = "runic_races:minion_expires_at";

    /** Only entities that honour {@link #EXPIRY_TAG} and {@link #OWNER_UUID_TAG} may be summoned. */
    public static final Set<ResourceLocation> SUPPORTED_ENTITIES = Set.of(
            new ResourceLocation(RunicRacesMod.MOD_ID, "grave_servant")
    );

    public static final Codec<String> ENTITY_CODEC = Codec.STRING.comapFlatMap(raw -> {
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null) {
            return DataResult.error(() -> "summon_minion: malformed entity id '" + raw + "'");
        }
        if (!SUPPORTED_ENTITIES.contains(id)) {
            return DataResult.error(() -> "summon_minion: entity '" + raw
                    + "' does not support racial summon expiry (supported: " + SUPPORTED_ENTITIES + ")");
        }
        return DataResult.success(id.toString());
    }, s -> s);

    public static final Codec<Double> RADIUS_CODEC = Codec.DOUBLE.comapFlatMap(
            r -> (Double.isFinite(r) && r >= 0.5 && r <= 16.0)
                    ? DataResult.success(r)
                    : DataResult.error(() -> "summon_minion: radius must be finite in [0.5, 16.0], got " + r),
            r -> r
    );

    public record Configuration(
            String entity,
            int count,
            int durationTicks,
            double radius
    ) implements IDynamicFeatureConfiguration {
        public static final Codec<Configuration> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        ENTITY_CODEC.fieldOf("entity").forGetter(Configuration::entity),
                        Codec.intRange(1, 8).optionalFieldOf("count", 1).forGetter(Configuration::count),
                        Codec.intRange(1, 72000).optionalFieldOf("duration_ticks", 1200).forGetter(Configuration::durationTicks),
                        RADIUS_CODEC.optionalFieldOf("radius", 2.5).forGetter(Configuration::radius)
                ).apply(instance, Configuration::new)
        );
    }

    public SummonMinionAction() {
        super(Configuration.CODEC);
    }

    @Override
    public void execute(Configuration config, Entity caster) {
        trySummon(caster, config.entity(), config.count(), config.durationTicks(), config.radius());
    }

    /**
     * Attempts to summon up to {@code count} entities (capped at 2 for shipped grave servants)
     * in validated non-colliding supported positions. Returns the number actually spawned.
     */
    public static int trySummon(Entity caster, String entityIdStr, int requestedCount, int durationTicks, double rawRadius) {
        if (!(caster instanceof LivingEntity livingCaster) || !livingCaster.isAlive() || livingCaster.isSpectator()) return 0;
        if (!(caster.level() instanceof ServerLevel level)) return 0;

        ResourceLocation entityId = ResourceLocation.tryParse(entityIdStr);
        if (entityId == null || !SUPPORTED_ENTITIES.contains(entityId)) {
            RunicRacesMod.LOGGER.warn("[RunicRaces] summon_minion: unsupported entity id '{}'", entityIdStr);
            return 0;
        }

        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(entityId).orElse(null);
        if (type == null) {
            RunicRacesMod.LOGGER.warn("[RunicRaces] summon_minion: entity type '{}' is not registered", entityId);
            return 0;
        }

        int count = Math.min(2, Math.max(1, requestedCount));
        double radius = Math.min(16.0, Math.max(0.5, rawRadius));
        long expiresAt = level.getGameTime() + Math.max(1, Math.min(72000, durationTicks));

        List<Vec3> candidates = candidatePoints(caster.position(), radius);
        List<Vec3> chosen = new ArrayList<>(count);
        int spawnedCount = 0;

        for (Vec3 candidate : candidates) {
            if (spawnedCount >= count) break;
            // Avoid stacking two servants on the exact same spot.
            boolean tooClose = false;
            for (Vec3 prev : chosen) {
                if (prev.distanceToSqr(candidate) < 0.75) { tooClose = true; break; }
            }
            if (tooClose) continue;

            Vec3 validPos = findSupportedVertical(level, type, candidate);
            if (validPos == null) continue;

            Entity spawned = type.create(level);
            if (spawned == null) continue;
            spawned.moveTo(validPos.x, validPos.y, validPos.z, caster.getYRot(), 0);
            if (!level.noCollision(spawned)) continue;

            CompoundTag data = spawned.getPersistentData();
            data.putUUID(OWNER_UUID_TAG, livingCaster.getUUID());
            data.putLong(EXPIRY_TAG, expiresAt);

            if (spawned instanceof Mob mob) {
                mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(validPos)),
                        MobSpawnType.MOB_SUMMONED, null, null);
            }

            if (level.addFreshEntity(spawned)) {
                chosen.add(validPos);
                spawnedCount++;
                if (caster instanceof ServerPlayer player) {
                    AbilityFeedback.summon(player, spawned.position());
                }
            }
        }
        return spawnedCount;
    }

    private static List<Vec3> candidatePoints(Vec3 origin, double radius) {
        List<Vec3> pts = new ArrayList<>(19);
        // Primary ring: 8 evenly spaced points at full radius
        for (int i = 0; i < 8; i++) {
            double angle = (Math.PI * 2.0 * i) / 8.0;
            pts.add(new Vec3(origin.x + Math.cos(angle) * radius, origin.y, origin.z + Math.sin(angle) * radius));
        }
        // Inner ring: 8 points at half radius
        double half = Math.max(0.75, radius * 0.5);
        for (int i = 0; i < 8; i++) {
            double angle = (Math.PI * 2.0 * i + Math.PI / 4.0) / 8.0;
            pts.add(new Vec3(origin.x + Math.cos(angle) * half, origin.y, origin.z + Math.sin(angle) * half));
        }
        // Final fallback: caster's own position
        pts.add(origin);
        return pts;
    }

    private static Vec3 findSupportedVertical(ServerLevel level, EntityType<?> type, Vec3 base) {
        double bx = Math.floor(base.x) + 0.5;
        double bz = Math.floor(base.z) + 0.5;
        int baseY = (int) Math.floor(base.y);
        for (int dy : new int[]{0, 1, -1, 2}) {
            double y = baseY + dy;
            AABB box = type.getAABB(bx, y, bz).deflate(1.0e-4);
            if (box.minY < level.getMinBuildHeight() || box.maxY > level.getMaxBuildHeight()
                    || !level.getWorldBorder().isWithinBounds(box)) {
                continue;
            }
            if (!isClearLoaded(level, box)) continue;
            if (level.getBlockCollisions(null, box).iterator().hasNext()) continue;
            AABB support = box.move(0, -0.15, 0);
            if (!level.getBlockCollisions(null, support).iterator().hasNext()) continue;
            return new Vec3(bx, y, bz);
        }
        return null;
    }

    private static boolean isClearLoaded(ServerLevel level, AABB box) {
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!level.hasChunkAt(pos)) return false;
            BlockState state = level.getBlockState(pos);
            if (state.getFluidState().is(FluidTags.LAVA)
                    || state.is(Blocks.FIRE)
                    || state.is(Blocks.SOUL_FIRE)
                    || state.is(Blocks.MAGMA_BLOCK)) {
                return false;
            }
        }
        return true;
    }
}
