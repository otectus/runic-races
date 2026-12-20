package com.otectus.runic_races.race;

import com.otectus.runic_races.ability.AbilityKind;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies RR-025 registry immutability, defensive copying, duplicate/contradictory slot UUID
 * rejection, and O(1) {@link AbilityKind#forRace(String)} parity.
 */
class RaceRegistryIntegrityTest {

    @Test
    void registryViewsAndSlotArraysAreImmutableOrDefensivelyCopied() {
        assertEquals(64, RaceRegistry.raceCount());
        assertEquals(9, RaceRegistry.allFamilies().size());

        // Returned collections reject mutation.
        assertThrows(UnsupportedOperationException.class,
                () -> RaceRegistry.racesInFamily("human").add(RaceRegistry.get("primian").orElseThrow()));
        assertThrows(UnsupportedOperationException.class,
                () -> RaceRegistry.getSlotGrantList("high_elf").clear());

        // Mutating a returned legacy SlotGrant[] copy cannot mutate the registry.
        RaceDefinition highElf = RaceRegistry.get("high_elf").orElseThrow();
        RaceDefinition.SlotGrant[] copy = highElf.curiosSlotGrants();
        assertEquals(1, copy.length);
        copy[0] = null;
        assertNotNull(highElf.curiosSlotGrants()[0], "Defensive copy must isolate internal array");
        assertNotNull(RaceRegistry.getSlotGrantList("high_elf").get(0));
    }

    @Test
    void duplicateRaceAndContradictorySlotUuidAreRejected() {
        Map<String, RaceDefinition> races = new LinkedHashMap<>();
        Map<String, List<RaceDefinition>> families = new LinkedHashMap<>();
        Map<UUID, RaceDefinition.SlotGrant> uuids = new HashMap<>();

        UUID shared = UUID.fromString("11111111-2222-3333-4444-555555555555");
        RaceDefinition first = new RaceDefinition("alpha", "human", "Alpha", 1.0f, 20, 0.0,
                new RaceDefinition.SlotGrant[]{new RaceDefinition.SlotGrant("ring", shared, 1)});
        RaceRegistry.validateAndInsert(races, families, uuids, first);

        // Duplicate race name rejected
        RaceDefinition dupName = new RaceDefinition("alpha", "human", "Alpha 2", 1.0f, 20, 0.0, RaceDefinition.NO_SLOTS);
        assertThrows(IllegalStateException.class,
                () -> RaceRegistry.validateAndInsert(races, families, uuids, dupName));

        // Identical shared SlotGrant UUID allowed (family sharing)
        RaceDefinition sibling = new RaceDefinition("beta", "human", "Beta", 1.0f, 20, 0.0,
                new RaceDefinition.SlotGrant[]{new RaceDefinition.SlotGrant("ring", shared, 1)});
        assertDoesNotThrow(() -> RaceRegistry.validateAndInsert(races, families, uuids, sibling));

        // Contradictory SlotGrant (same UUID, different slot or amount) rejected
        RaceDefinition badSlot = new RaceDefinition("gamma", "human", "Gamma", 1.0f, 20, 0.0,
                new RaceDefinition.SlotGrant[]{new RaceDefinition.SlotGrant("belt", shared, 1)});
        assertThrows(IllegalStateException.class,
                () -> RaceRegistry.validateAndInsert(races, families, uuids, badSlot));
    }

    @Test
    void abilityKindLookupMatchesAllExpansionRaces() {
        assertEquals(17, AbilityKind.values().length);
        for (AbilityKind kind : AbilityKind.values()) {
            assertEquals(Optional.of(kind), AbilityKind.forRace(kind.race()));
            assertTrue(RaceRegistry.get(kind.race()).isPresent(),
                    "AbilityKind race must exist in RaceRegistry: " + kind.race());
        }
        assertTrue(AbilityKind.forRace("primian").isEmpty());
        assertTrue(AbilityKind.forRace(null).isEmpty());
        assertTrue(AbilityKind.forRace("").isEmpty());
    }
}
