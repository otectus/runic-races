package com.otectus.runic_races.race;

import com.otectus.runic_races.race.RaceDefinition.SlotGrant;

import java.util.*;

/**
 * Single source of truth for all 64 Runic Races across 9 families.
 * Other systems (integrations, commands, HUD) should query this registry
 * rather than maintaining their own hardcoded maps.
 *
 * Families: human, elven, dwarven, bestial, faeborne, undead, draconic, orcish, goblinoid.
 */
public final class RaceRegistry {

    private static final Map<String, RaceDefinition> RACES;
    private static final Map<String, List<RaceDefinition>> FAMILIES;
    private static final Map<String, List<SlotGrant>> SLOT_GRANTS_BY_RACE;
    private static final Set<SlotGrant> ALL_SLOT_GRANTS;

    // Curios slot grant UUIDs — stable across sessions. One slot type per family.
    private static final UUID ELVEN_NECKLACE_UUID  = UUID.fromString("c1d2e3f4-5678-9abc-def0-123456789001");
    private static final UUID DWARVEN_BELT_UUID     = UUID.fromString("c1d2e3f4-5678-9abc-def0-123456789002");
    private static final UUID FAEBORNE_RING_UUID    = UUID.fromString("c1d2e3f4-5678-9abc-def0-123456789003");
    private static final UUID UNDEAD_CHARM_UUID     = UUID.fromString("c1d2e3f4-5678-9abc-def0-123456789004");

    private static final Map<String, RaceDefinition> BUILD_RACES = new LinkedHashMap<>();
    private static final Map<String, List<RaceDefinition>> BUILD_FAMILIES = new LinkedHashMap<>();
    private static final Map<UUID, SlotGrant> BUILD_SLOT_UUIDS = new HashMap<>();

    static {
        // === Human === gold · generalists, fortune, versatility
        // Primian's passive grants +1 Luck directly; optional Apotheosis delta defaults to 0.0 (RR-020).
        register(new RaceDefinition("primian",   "human",   "Primian", 1.00f, 20,  0.0, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("celeron",   "human",   "Celeron", 0.95f, 22,  0.5, 1.3f, false, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("magi",      "human",   "Magi",    1.00f, 16,  0.0, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("valen",     "human",   "Valen",   1.10f, 26,  0.0, RaceDefinition.NO_SLOTS));
        // === Elven === magenta · grace + arcane, frail bodies (tall & lithe)
        register(new RaceDefinition("high_elf",  "elven",   "High Elf",  1.08f, 16, 0.0, elvenSlots()));
        register(new RaceDefinition("dark_elf",  "elven",   "Dark Elf",  1.04f, 18, 0.0, elvenSlots()));
        register(new RaceDefinition("moon_elf",  "elven",   "Moon Elf",  1.06f, 16, 0.0, elvenSlots()));
        register(new RaceDefinition("blood_elf", "elven",   "Blood Elf", 1.05f, 18, 0.0, elvenSlots()));
        register(new RaceDefinition("ice_elf",   "elven",   "Ice Elf",   1.06f, 16, 0.0, elvenSlots()));
        // === Dwarven === slate · tough, armored, subterranean
        register(new RaceDefinition("deep_one",  "dwarven", "Deep One",  0.68f, 24, 0.5, dwarvenSlots()));
        register(new RaceDefinition("forge_one", "dwarven", "Forge One", 0.72f, 24, 0.0, dwarvenSlots()));
        register(new RaceDefinition("frost_one", "dwarven", "Frost One", 0.72f, 26, 0.0, dwarvenSlots()));
        register(new RaceDefinition("iron_one",  "dwarven", "Iron One",  0.70f, 26, 0.0, dwarvenSlots()));
        register(new RaceDefinition("sky_one",   "dwarven", "Sky One",   0.74f, 22, 0.0, dwarvenSlots()));
        // Runic One's passive grants +1 Luck directly; optional Apotheosis delta defaults to 0.0 (RR-020).
        register(new RaceDefinition("runic_one", "dwarven", "Runic One", 0.70f, 22, 0.0, dwarvenSlots()));
        // === Bestial === green · senses + agility, predatory
        register(new RaceDefinition("arachnid",  "bestial", "Arachnid", 0.90f, 18, 0.0, 1.0f, true,  RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("avian",     "bestial", "Avian",    0.90f, 18, 0.0, 1.4f, false, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("canine",    "bestial", "Canine",   1.00f, 24, 0.0, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("feline",    "bestial", "Feline",   0.85f, 20, 0.0, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("kitsune",   "bestial", "Kitsune",  0.92f, 18, 0.5, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("serpen",    "bestial", "Serpen",   0.95f, 18, 0.0, 1.0f, true,  RaceDefinition.NO_SLOTS));
        // === Faeborne === teal · magic + illusion, small/fragile
        // Changeling's passive grants +1 Luck directly; optional Apotheosis delta defaults to 0.0 (RR-020).
        register(new RaceDefinition("changeling","faeborne","Changeling", 0.90f, 18,  0.0, faeborneSlots()));
        register(new RaceDefinition("dryad",     "faeborne","Dryad",      0.95f, 16,  0.0, faeborneSlots()));
        register(new RaceDefinition("sprite",    "faeborne","Sprite",     0.45f, 12,  0.0, 1.5f, false, faeborneSlots()));
        register(new RaceDefinition("nymph",     "faeborne","Nymph",      0.95f, 16,  0.0, faeborneSlots()));
        register(new RaceDefinition("faerie",    "faeborne","Faerie",     0.50f, 12,  1.0, 1.4f, false, faeborneSlots()));
        // === Undead === purple · undeath immunities + night power
        register(new RaceDefinition("zombie",    "undead",  "Zombie",   1.00f, 24,  0.0, undeadSlots()));
        register(new RaceDefinition("skeleton",  "undead",  "Skeleton", 0.95f, 22,  0.0, undeadSlots()));
        register(new RaceDefinition("wraith",    "undead",  "Wraith",   0.95f, 20,  0.0, undeadSlots()));
        register(new RaceDefinition("demon",     "undead",  "Demon",    1.20f, 26, -1.0, undeadSlots()));
        register(new RaceDefinition("reaper",    "undead",  "Reaper",   1.10f, 22, -1.0, undeadSlots()));
        // === Draconic === red · elemental breath + scaled armor + flight
        register(new RaceDefinition("fire_drake", "draconic","Fire Drake", 1.20f, 26, -1.0, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("ice_drake",  "draconic","Ice Drake",  1.15f, 24, -1.0, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("sea_serpen", "draconic","Sea Serpen", 1.20f, 24, -0.5, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("terra_drake","draconic","Terra Drake",1.30f, 28, -1.0, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("volt_drake", "draconic","Volt Drake", 1.10f, 24, -0.5, RaceDefinition.NO_SLOTS));
        register(new RaceDefinition("wind_wyrm",  "draconic","Wind Wyrm",  1.15f, 24, -2.0, RaceDefinition.NO_SLOTS));
        // 1.7.0 expansion: explicit optional affinities; no inherited caster defaults.
        register(new RaceDefinition("colossan", "human", "Colossan", 1.20f, 26, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(1.00, 1.00, 1.00f));
        register(new RaceDefinition("auroran", "human", "Auroran", 1.02f, 18, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(1.10, 0.95, 1.05f));
        register(new RaceDefinition("grove_elf", "elven", "Grove Elf", 1.06f, 20, 0.0, 1.00f, false, elvenSlots()).withMagicAffinity(1.10, 0.92, 1.00f));
        register(new RaceDefinition("tide_elf", "elven", "Tide Elf", 1.04f, 20, 0.0, 1.00f, false, elvenSlots()).withMagicAffinity(1.10, 0.92, 1.00f));
        register(new RaceDefinition("astral_elf", "elven", "Astral Elf", 1.07f, 16, 0.0, 1.00f, false, elvenSlots()).withMagicAffinity(1.15, 0.90, 1.05f));
        register(new RaceDefinition("mountain_one", "dwarven", "Mountain One", 0.76f, 26, 0.0, 1.00f, false, dwarvenSlots()).withMagicAffinity(0.90, 1.00, 1.00f));
        register(new RaceDefinition("moss_one", "dwarven", "Moss One", 0.70f, 22, 0.0, 1.00f, false, dwarvenSlots()).withMagicAffinity(1.00, 1.00, 1.00f));
        register(new RaceDefinition("crystal_one", "dwarven", "Crystal One", 0.72f, 20, 0.0, 1.00f, false, dwarvenSlots()).withMagicAffinity(1.05, 0.95, 1.05f));
        register(new RaceDefinition("bovine", "bestial", "Bovine", 1.15f, 26, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(1.00, 1.00, 1.00f));
        register(new RaceDefinition("saurian", "bestial", "Saurian", 1.00f, 22, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(1.00, 1.00, 1.00f));
        register(new RaceDefinition("chelon", "bestial", "Chelon", 1.05f, 24, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(1.00, 1.00, 1.00f));
        register(new RaceDefinition("zephyr", "faeborne", "Zephyr", 0.80f, 14, 0.0, 1.40f, false, faeborneSlots()).withMagicAffinity(1.15, 0.90, 1.00f));
        register(new RaceDefinition("nightborn", "undead", "Nightborn", 1.00f, 20, 0.0, 1.00f, false, undeadSlots()).withMagicAffinity(1.00, 1.00, 1.00f));
        register(new RaceDefinition("returned", "undead", "Returned", 1.00f, 24, 0.0, 1.00f, false, undeadSlots()).withMagicAffinity(1.00, 1.00, 1.00f));
        register(new RaceDefinition("wailer", "undead", "Wailer", 0.95f, 18, 0.0, 1.00f, false, undeadSlots()).withMagicAffinity(1.10, 0.95, 1.05f));
        register(new RaceDefinition("scaleheir", "draconic", "Scaleheir", 1.10f, 24, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(0.90, 1.10, 1.00f));
        register(new RaceDefinition("wyvernkin", "draconic", "Wyvernkin", 1.08f, 22, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(0.90, 1.10, 1.00f));
        // === Orcish === burnt ochre · heavy frontliners, war-rites, clan endurance
        register(new RaceDefinition("bloodtusk", "orcish", "Bloodtusk", 1.14f, 24, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(0.90, 1.10, 0.90f));
        register(new RaceDefinition("ashmaw", "orcish", "Ashmaw", 1.18f, 24, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(0.90, 1.08, 0.92f));
        register(new RaceDefinition("grimseer", "orcish", "Grimseer", 1.08f, 20, 0.5, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(1.15, 0.90, 1.12f));
        register(new RaceDefinition("direfang", "orcish", "Direfang", 1.12f, 26, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(0.95, 1.05, 0.95f));
        register(new RaceDefinition("craghide", "orcish", "Craghide", 1.22f, 26, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(0.85, 1.12, 0.88f));
        // === Goblinoid === brass-lime · sappers, ambushers, alchemists, cohort tacticians
        register(new RaceDefinition("sparkfinger", "goblinoid", "Sparkfinger", 0.62f, 18, 0.0, 1.25f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(1.00, 1.00, 1.00f));
        register(new RaceDefinition("gloomskulk", "goblinoid", "Gloomskulk", 0.58f, 18, 0.0, 1.30f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(0.95, 1.05, 0.95f));
        register(new RaceDefinition("mirecap", "goblinoid", "Mirecap", 0.60f, 16, 0.0, 1.25f, true, RaceDefinition.NO_SLOTS).withMagicAffinity(1.12, 0.92, 1.08f));
        // Goldtooth's passive grants +1 Luck directly; optional Apotheosis delta defaults to 0.0 (RR-020).
        register(new RaceDefinition("goldtooth", "goblinoid", "Goldtooth", 0.64f, 20, 0.0, 1.25f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(0.95, 1.05, 0.95f));
        register(new RaceDefinition("hobgoblin", "goblinoid", "Hobgoblin", 0.86f, 22, 0.0, 1.00f, false, RaceDefinition.NO_SLOTS).withMagicAffinity(0.85, 1.15, 0.85f));

        RACES = Collections.unmodifiableMap(new LinkedHashMap<>(BUILD_RACES));
        Map<String, List<RaceDefinition>> frozenFamilies = new LinkedHashMap<>();
        for (Map.Entry<String, List<RaceDefinition>> entry : BUILD_FAMILIES.entrySet()) {
            frozenFamilies.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        FAMILIES = Collections.unmodifiableMap(frozenFamilies);

        Map<String, List<SlotGrant>> frozenSlots = new HashMap<>();
        Set<SlotGrant> union = new LinkedHashSet<>();
        for (RaceDefinition def : RACES.values()) {
            List<SlotGrant> list = def.slotGrantList();
            frozenSlots.put(def.name(), list);
            union.addAll(list);
        }
        SLOT_GRANTS_BY_RACE = Collections.unmodifiableMap(frozenSlots);
        ALL_SLOT_GRANTS = Collections.unmodifiableSet(union);
        BUILD_RACES.clear();
        BUILD_FAMILIES.clear();
        BUILD_SLOT_UUIDS.clear();
    }

    private static SlotGrant[] elvenSlots() {
        return new SlotGrant[]{new SlotGrant("necklace", ELVEN_NECKLACE_UUID, 1)};
    }

    private static SlotGrant[] dwarvenSlots() {
        return new SlotGrant[]{new SlotGrant("belt", DWARVEN_BELT_UUID, 1)};
    }

    private static SlotGrant[] faeborneSlots() {
        return new SlotGrant[]{new SlotGrant("ring", FAEBORNE_RING_UUID, 1)};
    }

    private static SlotGrant[] undeadSlots() {
        return new SlotGrant[]{new SlotGrant("charm", UNDEAD_CHARM_UUID, 1)};
    }

    private static void register(RaceDefinition def) {
        validateAndInsert(BUILD_RACES, BUILD_FAMILIES, BUILD_SLOT_UUIDS, def);
    }

    /** Package-private so unit tests can verify duplicate and contradictory-UUID rejection directly. */
    static void validateAndInsert(Map<String, RaceDefinition> races,
                                  Map<String, List<RaceDefinition>> families,
                                  Map<UUID, SlotGrant> slotUuids,
                                  RaceDefinition def) {
        Objects.requireNonNull(def, "RaceDefinition must not be null");
        if (races.containsKey(def.name())) {
            throw new IllegalStateException("Duplicate race registration: " + def.name());
        }
        for (SlotGrant grant : def.slotGrantList()) {
            SlotGrant existing = slotUuids.putIfAbsent(grant.uuid(), grant);
            if (existing != null && !existing.equals(grant)) {
                throw new IllegalStateException("Contradictory SlotGrant UUID " + grant.uuid()
                        + " between " + existing + " and " + grant + " on race " + def.name());
            }
        }
        races.put(def.name(), def);
        families.computeIfAbsent(def.family(), k -> new ArrayList<>()).add(def);
    }

    // === Public API ===

    public static Optional<RaceDefinition> get(String raceName) {
        return Optional.ofNullable(RACES.get(raceName));
    }

    public static Collection<RaceDefinition> allRaces() {
        return RACES.values();
    }

    public static Set<String> allRaceNames() {
        return RACES.keySet();
    }

    public static List<RaceDefinition> racesInFamily(String family) {
        return FAMILIES.getOrDefault(family, List.of());
    }

    public static Set<String> allFamilies() {
        return FAMILIES.keySet();
    }

    public static float getScale(String raceName) {
        RaceDefinition def = RACES.get(raceName);
        return def != null ? def.scale() : 1.0f;
    }

    public static String getFamily(String raceName) {
        RaceDefinition def = RACES.get(raceName);
        return def != null ? def.family() : "unknown";
    }

    public static int getMaxFeathers(String raceName) {
        RaceDefinition def = RACES.get(raceName);
        return def != null ? def.maxFeathers() : 20;
    }

    public static double getLuckBonus(String raceName) {
        RaceDefinition def = RACES.get(raceName);
        return def != null ? def.luckBonus() : 0.0;
    }

    /**
     * Opt-in legacy additive Apotheosis luck deltas for the four passive-Luck races (RR-020).
     * Active only when {@code integration.apotheosisAdditivePassiveLuck} is explicitly enabled.
     */
    public static double getLegacyAdditiveLuckBonus(String raceName) {
        if (raceName == null) return 0.0;
        return switch (raceName) {
            case "primian", "goldtooth" -> 1.0;
            case "runic_one" -> 0.5;
            case "changeling" -> -0.5;
            default -> getLuckBonus(raceName);
        };
    }

    public static SlotGrant[] getSlotGrants(String raceName) {
        RaceDefinition def = RACES.get(raceName);
        return def != null ? def.curiosSlotGrants() : RaceDefinition.NO_SLOTS;
    }

    /** Immutable internal view for hot lookups without array cloning. */
    public static List<SlotGrant> getSlotGrantList(String raceName) {
        return SLOT_GRANTS_BY_RACE.getOrDefault(raceName, List.of());
    }

    /** Multiplier on knockback received (1.0 = vanilla; lightweight races are above 1.0). */
    public static float getKnockbackTaken(String raceName) {
        RaceDefinition def = RACES.get(raceName);
        return def != null ? def.knockbackTaken() : 1.0f;
    }

    /** Whether the race injects Poison on direct melee hits. */
    public static boolean isVenomous(String raceName) {
        RaceDefinition def = RACES.get(raceName);
        return def != null && def.venomous();
    }

    /** Returns all distinct SlotGrant entries across all races, for cleanup purposes. */
    public static Set<SlotGrant> allSlotGrants() {
        return ALL_SLOT_GRANTS;
    }

    public static int raceCount() {
        return RACES.size();
    }

    private RaceRegistry() {}
}
