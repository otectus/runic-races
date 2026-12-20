package com.otectus.runic_races.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.runic_races.block.TrapMarkerBlockEntity;
import com.otectus.runic_races.registry.ModBlocks;
import io.github.edwinmindcraft.apoli.api.IDynamicFeatureConfiguration;
import io.github.edwinmindcraft.apoli.api.power.factory.EntityAction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.level.BlockEvent;

/**
 * Custom Apoli entity action: places a {@code trap_marker} block at the caster's feet if
 * the cell is loaded, dry, replaceable, interactable, and permitted by Forge placement hooks (RR-008).
 */
public class PlaceTrapAction extends EntityAction<PlaceTrapAction.Configuration> {

    public static final Codec<String> KIND_CODEC = Codec.STRING.comapFlatMap(
            k -> (TrapMarkerBlockEntity.KIND_WEB.equals(k) || TrapMarkerBlockEntity.KIND_BLAST.equals(k))
                    ? DataResult.success(k)
                    : DataResult.error(() -> "place_trap: unsupported kind '" + k + "' (expected web or blast)"),
            k -> k
    );

    public record Configuration(int durationTicks, String kind) implements IDynamicFeatureConfiguration {
        public static final Codec<Configuration> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        Codec.intRange(1, 72000).optionalFieldOf("duration_ticks", TrapMarkerBlockEntity.DEFAULT_DURATION_TICKS)
                                .forGetter(Configuration::durationTicks),
                        KIND_CODEC.optionalFieldOf("kind", TrapMarkerBlockEntity.KIND_WEB)
                                .forGetter(Configuration::kind)
                ).apply(instance, Configuration::new)
        );
    }

    public PlaceTrapAction() {
        super(Configuration.CODEC);
    }

    @Override
    public void execute(Configuration config, Entity entity) {
        if (entity instanceof ServerPlayer player) {
            tryPlace(player, config.durationTicks(), config.kind());
        }
    }

    /**
     * Attempt to place a validated trap at {@code player}'s feet. Rolls back safely on
     * Forge placement veto or missing block entity without overwriting an intervening block change.
     */
    public static boolean tryPlace(ServerPlayer player, int durationTicks, String kind) {
        if (!player.isAlive() || player.isSpectator()) return false;
        if (!(player.level() instanceof ServerLevel level)) return false;

        BlockPos pos = player.blockPosition();
        if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) return false;

        BlockState existing = level.getBlockState(pos);
        // Require a dry, replaceable cell (never replace water, lava, or solid/non-replaceable blocks).
        if (!existing.canBeReplaced() || !existing.getFluidState().isEmpty()) return false;
        if (!level.mayInteract(player, pos)) return false;

        // Honor claim/protection mods via Forge's EntityPlaceEvent.
        BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, pos);
        BlockState trap = ModBlocks.TRAP_MARKER.get().defaultBlockState();
        if (!level.setBlock(pos, trap, Block.UPDATE_ALL)) return false;

        if (MinecraftForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(snapshot, level.getBlockState(pos.below()), player))) {
            rollbackIfUnchanged(level, pos, trap, existing);
            return false;
        }

        if (level.getBlockEntity(pos) instanceof TrapMarkerBlockEntity be) {
            long expiresAt = level.getGameTime() + Math.max(1, durationTicks);
            be.setOwner(player.getUUID(), expiresAt, kind);
            return true;
        }

        rollbackIfUnchanged(level, pos, trap, existing);
        return false;
    }

    private static void rollbackIfUnchanged(ServerLevel level, BlockPos pos, BlockState expectedTrap, BlockState original) {
        if (level.getBlockState(pos).equals(expectedTrap)) {
            level.setBlock(pos, original, Block.UPDATE_ALL);
        }
    }
}
