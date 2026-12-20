package com.otectus.runic_races.client;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.presentation.FamilyAccent;
import com.otectus.runic_races.race.RaceRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

/**
 * Maps each race's cooldown abilities to thematic vanilla item icons
 * for the custom HUD overlay. Each icon carries its owning family accent
 * (resolved at registration time from {@link RaceRegistry}) so the overlay
 * can tint frames without doing a second lookup per frame.
 */
public class AbilityIconRegistry {

    public enum Activation { PRIMARY, FLAP, PASSIVE }

    public record AbilityIcon(
            ResourceLocation resourceId,
            ResourceLocation texture,
            ItemStack icon,
            String name,
            String translationKey,
            Activation activation,
            FamilyAccent accent
    ) {
        /** Localized ability label for HUD rendering (RR-022). */
        public Component displayName() {
            return Component.translatable(translationKey);
        }
    }

    private static final Map<String, List<AbilityIcon>> RACE_ABILITIES = new LinkedHashMap<>();

    static {
        // Human
        register("primian", icon("primian/stroke_of_fortune_cooldown_timer", Items.GOLDEN_APPLE, "Stroke of Fortune", Activation.PRIMARY));
        register("celeron", icon("celeron/messengers_dash_cooldown_timer", Items.FEATHER, "Messenger's Dash", Activation.PRIMARY));
        register("magi", icon("magi/arcane_overflow_cooldown_timer", Items.AMETHYST_SHARD, "Arcane Overflow", Activation.PRIMARY));
        register("valen", icon("valen/unbreakable_stand_cooldown_timer", Items.SHIELD, "Unbreakable Stand", Activation.PRIMARY));

        // Elven
        register("high_elf", icon("high_elf/arcane_reflex_cooldown_timer", Items.AMETHYST_SHARD, "Arcane Reflex", Activation.PRIMARY));
        register("dark_elf", icon("dark_elf/shadowmeld_cooldown_timer", Items.INK_SAC, "Shadowmeld", Activation.PRIMARY));
        register("moon_elf", icon("moon_elf/moonlit_veil_cooldown_timer", Items.ENDER_PEARL, "Moonlit Veil", Activation.PRIMARY));
        register("blood_elf", icon("blood_elf/blood_frenzy_cooldown_timer", Items.REDSTONE, "Blood Frenzy", Activation.PRIMARY));
        register("ice_elf", icon("ice_elf/frostbind_cooldown_timer", Items.BLUE_ICE, "Frostbind", Activation.PRIMARY));

        // Dwarven
        register("deep_one", icon("deep_one/tremorsense_cooldown_timer", Items.SCULK_SENSOR, "Tremorsense", Activation.PRIMARY));
        register("forge_one", icon("forge_one/forge_blessing_cooldown_timer", Items.ANVIL, "Forge Blessing", Activation.PRIMARY));
        register("frost_one", icon("frost_one/glacial_resolve_cooldown_timer", Items.PACKED_ICE, "Glacial Resolve", Activation.PRIMARY));
        register("iron_one", icon("iron_one/shield_wall_cooldown_timer", Items.IRON_BLOCK, "Shield Wall", Activation.PRIMARY));
        register("sky_one", icon("sky_one/mountain_leap_cooldown_timer", Items.FEATHER, "Mountain Leap", Activation.PRIMARY));
        register("runic_one", icon("runic_one/rune_of_warding_cooldown_timer", Items.ENCHANTED_BOOK, "Rune of Warding", Activation.PRIMARY));

        // Bestial
        register("arachnid", icon("arachnid/web_snare_cooldown_timer", Items.COBWEB, "Web Snare", Activation.PRIMARY));
        register("avian",
                icon("avian/wind_burst_cooldown_timer", Items.FEATHER, "Wind Burst", Activation.PRIMARY),
                icon("avian/skyborne_flap_cooldown_timer", Items.PHANTOM_MEMBRANE, "Skyborne Wings", Activation.FLAP));
        register("canine", icon("canine/howl_of_the_pack_cooldown_timer", Items.BONE, "Howl of the Pack", Activation.PRIMARY));
        register("feline",
                // Nine Lives is a passive cheat-death, not the primary-active keybind ability.
                icon("feline/nine_lives_cooldown_timer", Items.TOTEM_OF_UNDYING, "Nine Lives", Activation.PASSIVE),
                icon("feline/pounce_cooldown_timer", Items.RABBIT_FOOT, "Pounce", Activation.PRIMARY));
        register("kitsune", icon("kitsune/foxfire_illusion_cooldown_timer", Items.SOUL_LANTERN, "Foxfire Illusion", Activation.PRIMARY));
        register("serpen", icon("serpen/shed_skin_cooldown_timer", Items.LEATHER, "Shed Skin", Activation.PRIMARY));

        // Faeborne
        register("changeling", icon("changeling/mirror_shift_cooldown_timer", Items.GLASS, "Mirror Shift", Activation.PRIMARY));
        register("dryad", icon("dryad/verdant_bloom_cooldown_timer", Items.OAK_SAPLING, "Verdant Bloom", Activation.PRIMARY));
        register("sprite",
                icon("sprite/phase_shift_cooldown_timer", Items.END_ROD, "Phase Shift", Activation.PRIMARY),
                icon("sprite/gossamer_wings_flap_cooldown_timer", Items.FEATHER, "Gossamer Wings", Activation.FLAP));
        register("nymph", icon("nymph/sirens_charm_cooldown_timer", Items.HEART_OF_THE_SEA, "Siren's Charm", Activation.PRIMARY));
        register("faerie",
                icon("faerie/faerie_bargain_cooldown_timer", Items.FIREWORK_ROCKET, "Faerie Bargain", Activation.PRIMARY),
                icon("faerie/pixie_flight_flap_cooldown_timer", Items.FEATHER, "Pixie Flight", Activation.FLAP));

        // Undead
        register("zombie", icon("zombie/undying_hunger_cooldown_timer", Items.ROTTEN_FLESH, "Undying Hunger", Activation.PRIMARY));
        register("skeleton", icon("skeleton/conscript_the_dead_cooldown_timer", Items.BONE, "Conscript the Dead", Activation.PRIMARY));
        register("wraith", icon("wraith/spectral_phase_cooldown_timer", Items.SOUL_LANTERN, "Spectral Phase", Activation.PRIMARY));
        register("demon", icon("demon/infernal_wrath_cooldown_timer", Items.BLAZE_POWDER, "Infernal Wrath", Activation.PRIMARY));
        register("reaper", icon("reaper/soul_harvest_cooldown_timer", Items.WITHER_ROSE, "Soul Harvest", Activation.PRIMARY));

        // Draconic
        register("fire_drake", icon("fire_drake/dragonfire_breath_cooldown_timer", Items.DRAGON_BREATH, "Dragonfire Breath", Activation.PRIMARY));
        register("ice_drake", icon("ice_drake/frost_breath_cooldown_timer", Items.PACKED_ICE, "Frost Breath", Activation.PRIMARY));
        register("sea_serpen", icon("sea_serpen/tidal_breath_cooldown_timer", Items.HEART_OF_THE_SEA, "Tidal Breath", Activation.PRIMARY));
        register("terra_drake", icon("terra_drake/seismic_breath_cooldown_timer", Items.DIRT, "Seismic Breath", Activation.PRIMARY));
        register("volt_drake", icon("volt_drake/lightning_breath_cooldown_timer", Items.LIGHTNING_ROD, "Lightning Breath", Activation.PRIMARY));
        register("wind_wyrm",
                icon("wind_wyrm/galeforce_breath_cooldown_timer", Items.ELYTRA, "Galeforce Breath", Activation.PRIMARY),
                icon("wind_wyrm/skylord_flap_cooldown_timer", Items.PHANTOM_MEMBRANE, "Skylord Wings", Activation.FLAP));

        register("colossan", icon("colossan/colossal_heave_cooldown_timer", Items.AMETHYST_SHARD, "Colossal Heave", Activation.PRIMARY));
        register("auroran", icon("auroran/dawnward_cooldown_timer", Items.AMETHYST_SHARD, "Dawnward", Activation.PRIMARY));
        register("grove_elf", icon("grove_elf/stillleaf_aim_cooldown_timer", Items.AMETHYST_SHARD, "Stillleaf Aim", Activation.PRIMARY));
        register("tide_elf", icon("tide_elf/currentstep_cooldown_timer", Items.AMETHYST_SHARD, "Currentstep", Activation.PRIMARY));
        register("astral_elf", icon("astral_elf/starbound_thread_cooldown_timer", Items.AMETHYST_SHARD, "Starbound Thread", Activation.PRIMARY));
        register("mountain_one", icon("mountain_one/quarry_rhythm_cooldown_timer", Items.AMETHYST_SHARD, "Quarry Rhythm", Activation.PRIMARY));
        register("moss_one", icon("moss_one/mycelial_respite_cooldown_timer", Items.AMETHYST_SHARD, "Mycelial Respite", Activation.PRIMARY));
        register("crystal_one", icon("crystal_one/prism_reprisal_cooldown_timer", Items.AMETHYST_SHARD, "Prism Reprisal", Activation.PRIMARY));
        register("bovine", icon("bovine/hornrush_cooldown_timer", Items.AMETHYST_SHARD, "Hornrush", Activation.PRIMARY));
        register("saurian", icon("saurian/patient_ambush_cooldown_timer", Items.AMETHYST_SHARD, "Patient Ambush", Activation.PRIMARY));
        register("chelon", icon("chelon/shellfast_cooldown_timer", Items.AMETHYST_SHARD, "Shellfast", Activation.PRIMARY));
        register("zephyr", icon("zephyr/crosswind_cooldown_timer", Items.AMETHYST_SHARD, "Crosswind", Activation.PRIMARY), icon("zephyr/airborne_essence_flap_cooldown_timer", Items.FEATHER, "Airborne Essence", Activation.FLAP));
        register("nightborn", icon("nightborn/crimson_hunt_cooldown_timer", Items.AMETHYST_SHARD, "Crimson Hunt", Activation.PRIMARY));
        register("returned", icon("returned/unfinished_purpose_cooldown_timer", Items.AMETHYST_SHARD, "Unfinished Purpose", Activation.PRIMARY));
        register("wailer", icon("wailer/keening_cry_cooldown_timer", Items.AMETHYST_SHARD, "Keening Cry", Activation.PRIMARY));
        register("scaleheir", icon("scaleheir/dominion_roar_cooldown_timer", Items.AMETHYST_SHARD, "Dominion Roar", Activation.PRIMARY));
        register("wyvernkin", icon("wyvernkin/venom_swoop_cooldown_timer", Items.AMETHYST_SHARD, "Venom Swoop", Activation.PRIMARY));

        // Orcish
        register("bloodtusk", icon("bloodtusk/savage_cleave_cooldown_timer", Items.IRON_AXE, "Savage Cleave", Activation.PRIMARY));
        register("ashmaw", icon("ashmaw/cinder_slam_cooldown_timer", Items.MAGMA_CREAM, "Cinder Slam", Activation.PRIMARY));
        register("grimseer", icon("grimseer/ancestral_drums_cooldown_timer", Items.BONE, "Ancestral Drums", Activation.PRIMARY));
        register("direfang", icon("direfang/harriers_lunge_cooldown_timer", Items.RABBIT_FOOT, "Harrier's Lunge", Activation.PRIMARY));
        register("craghide", icon("craghide/warlords_bastion_cooldown_timer", Items.SHIELD, "Warlord's Bastion", Activation.PRIMARY));

        // Goblinoid
        register("sparkfinger", icon("sparkfinger/rigged_charge_cooldown_timer", Items.TNT, "Rigged Charge", Activation.PRIMARY));
        register("gloomskulk", icon("gloomskulk/smoke_skitter_cooldown_timer", Items.GUNPOWDER, "Smoke Skitter", Activation.PRIMARY));
        register("mirecap", icon("mirecap/noxious_flask_cooldown_timer", Items.SPLASH_POTION, "Noxious Flask", Activation.PRIMARY));
        register("goldtooth", icon("goldtooth/plunderers_gambit_cooldown_timer", Items.GOLD_INGOT, "Plunderer's Gambit", Activation.PRIMARY));
        register("hobgoblin", icon("hobgoblin/cohort_command_cooldown_timer", Items.IRON_SWORD, "Cohort Command", Activation.PRIMARY));

        int totalAbilities = RACE_ABILITIES.values().stream().mapToInt(List::size).sum();
        RunicRacesMod.LOGGER.info("[RunicRaces] AbilityIconRegistry: {} races, {} abilities. Races: {}",
                RACE_ABILITIES.size(), totalAbilities, RACE_ABILITIES.keySet());
    }

    public static List<AbilityIcon> getForRace(String raceName) {
        return RACE_ABILITIES.getOrDefault(raceName, Collections.emptyList());
    }

    /** The ability fired by Origins' primary-active keybind, or empty for races without one. */
    public static Optional<AbilityIcon> getPrimaryActive(String raceName) {
        return getForRace(raceName).stream().filter(icon -> icon.activation() == Activation.PRIMARY).findFirst();
    }

    public static Set<String> getAllRaces() {
        return RACE_ABILITIES.keySet();
    }

    private static AbilityIcon icon(String resourcePath, net.minecraft.world.item.Item item, String name,
                                    Activation activation) {
        // resourcePath is "<race>/<ability>_cooldown_timer"; the custom HUD art lives at
        // textures/gui/ability/<race>/<ability>.png (same stem, minus the cooldown suffix).
        String stem = resourcePath.endsWith("_cooldown_timer")
                ? resourcePath.substring(0, resourcePath.length() - "_cooldown_timer".length())
                : resourcePath;
        String[] parts = stem.split("/", 2);
        String race = parts[0];
        String powerStem = parts.length > 1 ? parts[1] : stem;
        String translationKey = activation == Activation.FLAP
                ? "hud.runic_races.flap." + race
                : "power.runic_races." + race + "." + powerStem + ".name";
        return new AbilityIcon(
                new ResourceLocation("runic_races", resourcePath),
                new ResourceLocation("runic_races", "textures/gui/ability/" + stem + ".png"),
                new ItemStack(item),
                name,
                translationKey,
                activation,
                FamilyAccent.UNKNOWN // overwritten in register() once we know the owning race
        );
    }

    private static void register(String race, AbilityIcon... icons) {
        FamilyAccent accent = FamilyAccent.forFamily(RaceRegistry.getFamily(race));
        List<AbilityIcon> tinted = new ArrayList<>(icons.length);
        for (AbilityIcon raw : icons) {
            tinted.add(new AbilityIcon(raw.resourceId(), raw.texture(), raw.icon(), raw.name(),
                    raw.translationKey(), raw.activation(), accent));
        }
        RACE_ABILITIES.put(race, List.copyOf(tinted));
    }
}
