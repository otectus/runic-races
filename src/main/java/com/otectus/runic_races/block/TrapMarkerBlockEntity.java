package com.otectus.runic_races.block;

import com.otectus.runic_races.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Persistent state for a placed racial trap: owner UUID, kind ({@code web} or {@code blast}),
 * and absolute {@code expiresAt} game-time. Includes a transient single-trigger latch so
 * recursive contact or multi-entity ticks can never fire the same trap twice (RR-008).
 */
public class TrapMarkerBlockEntity extends BlockEntity {

    private static final String OWNER_KEY = "owner";
    private static final String EXPIRES_KEY = "expiresAt";
    private static final String KIND_KEY = "kind";
    public static final String KIND_WEB = "web";
    public static final String KIND_BLAST = "blast";
    public static final int DEFAULT_DURATION_TICKS = 6000; // 5 minutes

    @Nullable
    private UUID ownerUuid;
    private long expiresAt;
    private String kind = KIND_WEB;
    private boolean triggered = false;

    public TrapMarkerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TRAP_MARKER.get(), pos, state);
    }

    public void setOwner(UUID owner, long expiresAt) {
        setOwner(owner, expiresAt, KIND_WEB);
    }

    public void setOwner(UUID owner, long expiresAt, String kind) {
        this.ownerUuid = owner;
        this.expiresAt = expiresAt;
        this.kind = kind == null || kind.isEmpty() ? KIND_WEB : kind;
        this.triggered = false;
        setChanged();
    }

    public String getKind() {
        return kind;
    }

    @Nullable
    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public long getExpiresAt() {
        return expiresAt;
    }

    public boolean isTriggered() {
        return triggered;
    }

    public void markTriggered() {
        this.triggered = true;
    }

    public void serverTick(ServerLevel level, BlockPos pos) {
        if (triggered) {
            level.removeBlock(pos, false);
            return;
        }
        if (expiresAt <= 0 || ownerUuid == null) {
            // Unowned or uninitialized trap marker cannot safely validate ally checks — disarm.
            triggered = true;
            level.removeBlock(pos, false);
            return;
        }
        if (level.getGameTime() % 20L != 0) return; // check once per second
        if (level.getGameTime() >= expiresAt) {
            triggered = true;
            level.removeBlock(pos, false);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (ownerUuid != null) tag.putUUID(OWNER_KEY, ownerUuid);
        tag.putLong(EXPIRES_KEY, expiresAt);
        tag.putString(KIND_KEY, kind);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.hasUUID(OWNER_KEY)) ownerUuid = tag.getUUID(OWNER_KEY);
        expiresAt = tag.getLong(EXPIRES_KEY);
        String loadedKind = tag.getString(KIND_KEY);
        kind = loadedKind.isEmpty() ? KIND_WEB : loadedKind;
    }
}
