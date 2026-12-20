package com.otectus.runic_races.presentation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Deterministic bounded delay queue for presentation "beats" (delayed sfx/vfx specs) (RR-027).
 *
 * <p>Deliberately Minecraft-free so it can be unit-tested under plain JUnit;
 * {@link PresentationScheduler} owns the Forge glue. Enforces per-owner ({@link #MAX_PER_OWNER})
 * and global ({@link #MAX_GLOBAL}) ceilings, coalescing duplicate low-priority cosmetic beats
 * before dropping overflow, while preserving stable due order for surviving entries.
 */
public final class BeatQueue<T> {

    /** Delays are clamped to this range; anything longer is an authoring mistake. */
    public static final int MIN_DELAY_TICKS = 1;
    public static final int MAX_DELAY_TICKS = 100;
    /** Default queue ceilings (RR-027 #2). */
    public static final int MAX_PER_OWNER = 64;
    public static final int MAX_GLOBAL = 2048;

    private static final class Entry<T> {
        final UUID owner;
        final String coalesceKey;
        T payload;
        int ticksLeft;

        Entry(UUID owner, String coalesceKey, T payload, int ticksLeft) {
            this.owner = owner;
            this.coalesceKey = coalesceKey;
            this.payload = payload;
            this.ticksLeft = ticksLeft;
        }
    }

    private final int maxPerOwner;
    private final int maxGlobal;
    // Insertion order doubles as delivery order for same-tick beats.
    private final List<Entry<T>> entries = new ArrayList<>();
    private final Map<UUID, Integer> ownerCounts = new HashMap<>();

    public BeatQueue() {
        this(MAX_PER_OWNER, MAX_GLOBAL);
    }

    public BeatQueue(int maxPerOwner, int maxGlobal) {
        if (maxPerOwner < 1 || maxGlobal < 1) {
            throw new IllegalArgumentException("BeatQueue ceilings must be positive");
        }
        this.maxPerOwner = maxPerOwner;
        this.maxGlobal = maxGlobal;
    }

    /** Queues a payload without a coalescing key (backwards-compatible helper). */
    public boolean schedule(UUID owner, int delayTicks, T payload) {
        return schedule(owner, delayTicks, payload, null);
    }

    /**
     * Queues a payload to be delivered after {@code delayTicks} (clamped to [1, 100]).
     *
     * <p>When at either the per-owner or global ceiling, coalesces with a matching pending
     * {@code (owner, coalesceKey, delay)} entry first so duplicate low-priority cosmetics do not
     * grow the queue. Returns {@code true} if accepted or coalesced, {@code false} if dropped.
     */
    public boolean schedule(UUID owner, int delayTicks, T payload, String coalesceKey) {
        int delay = Math.max(MIN_DELAY_TICKS, Math.min(MAX_DELAY_TICKS, delayTicks));
        int currentOwnerCount = ownerCounts.getOrDefault(owner, 0);
        boolean atCeiling = currentOwnerCount >= maxPerOwner || entries.size() >= maxGlobal;

        if (atCeiling && coalesceKey != null) {
            // Coalesce duplicate low-priority cosmetics for the same owner & due tick first.
            for (int i = entries.size() - 1; i >= 0; i--) {
                Entry<T> existing = entries.get(i);
                if (existing.owner.equals(owner)
                        && existing.ticksLeft == delay
                        && Objects.equals(existing.coalesceKey, coalesceKey)) {
                    existing.payload = payload;
                    return true;
                }
            }
            // Next try coalescing any matching owner+key regardless of delay to stay bounded.
            for (int i = entries.size() - 1; i >= 0; i--) {
                Entry<T> existing = entries.get(i);
                if (existing.owner.equals(owner) && Objects.equals(existing.coalesceKey, coalesceKey)) {
                    existing.payload = payload;
                    existing.ticksLeft = delay;
                    return true;
                }
            }
        }

        if (atCeiling) {
            return false;
        }

        entries.add(new Entry<>(owner, coalesceKey, payload, delay));
        ownerCounts.put(owner, currentOwnerCount + 1);
        return true;
    }

    /**
     * Advances one tick; returns due payloads in the order they were scheduled.
     * One stable compaction pass: survivors slide down in place and the vacated
     * tail is cleared once. Nothing is allocated when no beat is due.
     */
    public List<T> tick() {
        List<T> due = null;
        int size = entries.size();
        int kept = 0;
        for (int i = 0; i < size; i++) {
            Entry<T> entry = entries.get(i);
            if (--entry.ticksLeft <= 0) {
                if (due == null) due = new ArrayList<>();
                due.add(entry.payload);
                decrementOwner(entry.owner);
            } else {
                if (kept != i) entries.set(kept, entry);
                kept++;
            }
        }
        if (kept < size) entries.subList(kept, size).clear();
        return due == null ? List.of() : due;
    }

    /** Drops every pending beat belonging to {@code owner} (player died / logged out / race changed). */
    public void cancel(UUID owner) {
        if (owner == null || !ownerCounts.containsKey(owner)) return;
        entries.removeIf(entry -> entry.owner.equals(owner));
        ownerCounts.remove(owner);
    }

    public void clear() {
        entries.clear();
        ownerCounts.clear();
    }

    public int size() {
        return entries.size();
    }

    public int sizeForOwner(UUID owner) {
        return ownerCounts.getOrDefault(owner, 0);
    }

    private void decrementOwner(UUID owner) {
        Integer count = ownerCounts.get(owner);
        if (count == null || count <= 1) {
            ownerCounts.remove(owner);
        } else {
            ownerCounts.put(owner, count - 1);
        }
    }
}
