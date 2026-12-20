package com.otectus.runic_races.race;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Authoritative definition of a race's metadata.
 * All race-dependent systems should query {@link RaceRegistry} rather than
 * maintaining their own hardcoded maps.
 */
public record RaceDefinition(
        String name,
        String family,
        String displayName,
        float scale,
        int maxFeathers,
        double luckBonus,
        float knockbackTaken,
        boolean venomous,
        SlotGrant[] curiosSlotGrants,
        MagicAffinity magicAffinity
) {
    /** No extra curios slots. */
    public static final SlotGrant[] NO_SLOTS = new SlotGrant[0];

    public RaceDefinition {
        if (name == null || name.isBlank() || !name.matches("[a-z0-9_]+")) {
            throw new IllegalArgumentException("Invalid race name: " + name);
        }
        if (family == null || family.isBlank() || !family.matches("[a-z0-9_]+")) {
            throw new IllegalArgumentException("Invalid race family for " + name + ": " + family);
        }
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("Invalid displayName for " + name);
        }
        if (!Float.isFinite(scale) || scale <= 0.0f) {
            throw new IllegalArgumentException("Invalid scale for " + name + ": " + scale);
        }
        if (maxFeathers < 0) {
            throw new IllegalArgumentException("Invalid maxFeathers for " + name + ": " + maxFeathers);
        }
        if (!Double.isFinite(luckBonus)) {
            throw new IllegalArgumentException("Invalid luckBonus for " + name + ": " + luckBonus);
        }
        if (!Float.isFinite(knockbackTaken) || knockbackTaken <= 0.0f) {
            throw new IllegalArgumentException("Invalid knockbackTaken for " + name + ": " + knockbackTaken);
        }
        if (curiosSlotGrants == null || curiosSlotGrants.length == 0) {
            curiosSlotGrants = NO_SLOTS;
        } else {
            SlotGrant[] copy = curiosSlotGrants.clone();
            Map<UUID, SlotGrant> seen = new HashMap<>();
            for (SlotGrant grant : copy) {
                Objects.requireNonNull(grant, "Null SlotGrant on race " + name);
                SlotGrant prev = seen.putIfAbsent(grant.uuid(), grant);
                if (prev != null && !prev.equals(grant)) {
                    throw new IllegalArgumentException("Contradictory SlotGrant UUID on race " + name + ": " + grant.uuid());
                }
            }
            curiosSlotGrants = copy;
        }
    }

    @Override
    public SlotGrant[] curiosSlotGrants() {
        return curiosSlotGrants.length == 0 ? NO_SLOTS : curiosSlotGrants.clone();
    }

    /** Immutable list view for hot lookups without allocating array clones on every call. */
    public List<SlotGrant> slotGrantList() {
        return curiosSlotGrants.length == 0 ? List.of() : List.of(curiosSlotGrants);
    }

    public record MagicAffinity(double arsMana, double arsCost, float spellDamage) {
        public MagicAffinity {
            if (!Double.isFinite(arsMana) || arsMana <= 0.0 || !Double.isFinite(arsCost) || arsCost <= 0.0
                    || !Float.isFinite(spellDamage) || spellDamage <= 0.0f) {
                throw new IllegalArgumentException("Invalid MagicAffinity values");
            }
        }
    }

    public RaceDefinition(String name, String family, String displayName, float scale, int maxFeathers,
                          double luckBonus, float knockbackTaken, boolean venomous, SlotGrant[] curiosSlotGrants) {
        this(name, family, displayName, scale, maxFeathers, luckBonus, knockbackTaken, venomous, curiosSlotGrants, null);
    }

    public RaceDefinition withMagicAffinity(double mana, double cost, float damage) {
        return new RaceDefinition(name, family, displayName, scale, maxFeathers, luckBonus, knockbackTaken, venomous,
                curiosSlotGrants, new MagicAffinity(mana, cost, damage));
    }

    /**
     * Convenience constructor for the common case: vanilla knockback (1.0), no venom.
     */
    public RaceDefinition(String name, String family, String displayName,
                          float scale, int maxFeathers, double luckBonus,
                          SlotGrant[] curiosSlotGrants) {
        this(name, family, displayName, scale, maxFeathers, luckBonus, 1.0f, false, curiosSlotGrants);
    }

    public record SlotGrant(String slotId, UUID uuid, int amount) {
        public SlotGrant {
            if (slotId == null || slotId.isBlank()) {
                throw new IllegalArgumentException("SlotGrant slotId must not be empty");
            }
            Objects.requireNonNull(uuid, "SlotGrant uuid must not be null");
            if (amount <= 0) {
                throw new IllegalArgumentException("SlotGrant amount must be positive: " + amount);
            }
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof RaceDefinition other)) return false;
        return Float.compare(scale, other.scale) == 0
                && maxFeathers == other.maxFeathers
                && Double.compare(luckBonus, other.luckBonus) == 0
                && Float.compare(knockbackTaken, other.knockbackTaken) == 0
                && venomous == other.venomous
                && name.equals(other.name)
                && family.equals(other.family)
                && displayName.equals(other.displayName)
                && Arrays.equals(curiosSlotGrants, other.curiosSlotGrants)
                && Objects.equals(magicAffinity, other.magicAffinity);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(name, family, displayName, scale, maxFeathers, luckBonus,
                knockbackTaken, venomous, magicAffinity);
        return 31 * result + Arrays.hashCode(curiosSlotGrants);
    }
}
