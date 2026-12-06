package com.otectus.runic_races.registry;

import com.otectus.runic_races.RunicRacesMod;
import com.otectus.runic_races.item.HeritageOrbItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Registers dedicated origin icon items so Origins can render them directly, and the Heritage Orb.
 * One icon per race. Family origins reuse their first race's icon item.
 */
public class ModItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, RunicRacesMod.MOD_ID);

    // Human
    public static final RegistryObject<Item> PRIMIAN_ICON = registerIcon("primian_icon");
    public static final RegistryObject<Item> CELERON_ICON = registerIcon("celeron_icon");
    public static final RegistryObject<Item> MAGI_ICON = registerIcon("magi_icon");
    public static final RegistryObject<Item> VALEN_ICON = registerIcon("valen_icon");
    // Elven
    public static final RegistryObject<Item> HIGH_ELF_ICON = registerIcon("high_elf_icon");
    public static final RegistryObject<Item> DARK_ELF_ICON = registerIcon("dark_elf_icon");
    public static final RegistryObject<Item> MOON_ELF_ICON = registerIcon("moon_elf_icon");
    public static final RegistryObject<Item> BLOOD_ELF_ICON = registerIcon("blood_elf_icon");
    public static final RegistryObject<Item> ICE_ELF_ICON = registerIcon("ice_elf_icon");
    // Dwarven
    public static final RegistryObject<Item> DEEP_ONE_ICON = registerIcon("deep_one_icon");
    public static final RegistryObject<Item> FORGE_ONE_ICON = registerIcon("forge_one_icon");
    public static final RegistryObject<Item> FROST_ONE_ICON = registerIcon("frost_one_icon");
    public static final RegistryObject<Item> IRON_ONE_ICON = registerIcon("iron_one_icon");
    public static final RegistryObject<Item> SKY_ONE_ICON = registerIcon("sky_one_icon");
    public static final RegistryObject<Item> RUNIC_ONE_ICON = registerIcon("runic_one_icon");
    // Bestial
    public static final RegistryObject<Item> ARACHNID_ICON = registerIcon("arachnid_icon");
    public static final RegistryObject<Item> AVIAN_ICON = registerIcon("avian_icon");
    public static final RegistryObject<Item> CANINE_ICON = registerIcon("canine_icon");
    public static final RegistryObject<Item> FELINE_ICON = registerIcon("feline_icon");
    public static final RegistryObject<Item> KITSUNE_ICON = registerIcon("kitsune_icon");
    public static final RegistryObject<Item> SERPEN_ICON = registerIcon("serpen_icon");
    // Faeborne
    public static final RegistryObject<Item> CHANGELING_ICON = registerIcon("changeling_icon");
    public static final RegistryObject<Item> DRYAD_ICON = registerIcon("dryad_icon");
    public static final RegistryObject<Item> SPRITE_ICON = registerIcon("sprite_icon");
    public static final RegistryObject<Item> NYMPH_ICON = registerIcon("nymph_icon");
    public static final RegistryObject<Item> FAERIE_ICON = registerIcon("faerie_icon");
    // Undead
    public static final RegistryObject<Item> ZOMBIE_ICON = registerIcon("zombie_icon");
    public static final RegistryObject<Item> SKELETON_ICON = registerIcon("skeleton_icon");
    public static final RegistryObject<Item> WRAITH_ICON = registerIcon("wraith_icon");
    public static final RegistryObject<Item> DEMON_ICON = registerIcon("demon_icon");
    public static final RegistryObject<Item> REAPER_ICON = registerIcon("reaper_icon");
    // Draconic
    public static final RegistryObject<Item> FIRE_DRAKE_ICON = registerIcon("fire_drake_icon");
    public static final RegistryObject<Item> ICE_DRAKE_ICON = registerIcon("ice_drake_icon");
    public static final RegistryObject<Item> SEA_SERPEN_ICON = registerIcon("sea_serpen_icon");
    public static final RegistryObject<Item> TERRA_DRAKE_ICON = registerIcon("terra_drake_icon");
    public static final RegistryObject<Item> VOLT_DRAKE_ICON = registerIcon("volt_drake_icon");
    public static final RegistryObject<Item> WIND_WYRM_ICON = registerIcon("wind_wyrm_icon");

    public static final RegistryObject<Item> COLOSSAN_ICON = registerIcon("colossan_icon");
    public static final RegistryObject<Item> AURORAN_ICON = registerIcon("auroran_icon");
    public static final RegistryObject<Item> GROVE_ELF_ICON = registerIcon("grove_elf_icon");
    public static final RegistryObject<Item> TIDE_ELF_ICON = registerIcon("tide_elf_icon");
    public static final RegistryObject<Item> ASTRAL_ELF_ICON = registerIcon("astral_elf_icon");
    public static final RegistryObject<Item> MOUNTAIN_ONE_ICON = registerIcon("mountain_one_icon");
    public static final RegistryObject<Item> MOSS_ONE_ICON = registerIcon("moss_one_icon");
    public static final RegistryObject<Item> CRYSTAL_ONE_ICON = registerIcon("crystal_one_icon");
    public static final RegistryObject<Item> BOVINE_ICON = registerIcon("bovine_icon");
    public static final RegistryObject<Item> SAURIAN_ICON = registerIcon("saurian_icon");
    public static final RegistryObject<Item> CHELON_ICON = registerIcon("chelon_icon");
    public static final RegistryObject<Item> ZEPHYR_ICON = registerIcon("zephyr_icon");
    public static final RegistryObject<Item> NIGHTBORN_ICON = registerIcon("nightborn_icon");
    public static final RegistryObject<Item> RETURNED_ICON = registerIcon("returned_icon");
    public static final RegistryObject<Item> WAILER_ICON = registerIcon("wailer_icon");
    public static final RegistryObject<Item> SCALEHEIR_ICON = registerIcon("scaleheir_icon");
    public static final RegistryObject<Item> WYVERNKIN_ICON = registerIcon("wyvernkin_icon");
    // Orcish
    public static final RegistryObject<Item> BLOODTUSK_ICON = registerIcon("bloodtusk_icon");
    public static final RegistryObject<Item> ASHMAW_ICON = registerIcon("ashmaw_icon");
    public static final RegistryObject<Item> GRIMSEER_ICON = registerIcon("grimseer_icon");
    public static final RegistryObject<Item> DIREFANG_ICON = registerIcon("direfang_icon");
    public static final RegistryObject<Item> CRAGHIDE_ICON = registerIcon("craghide_icon");
    // Goblinoid
    public static final RegistryObject<Item> SPARKFINGER_ICON = registerIcon("sparkfinger_icon");
    public static final RegistryObject<Item> GLOOMSKULK_ICON = registerIcon("gloomskulk_icon");
    public static final RegistryObject<Item> MIRECAP_ICON = registerIcon("mirecap_icon");
    public static final RegistryObject<Item> GOLDTOOTH_ICON = registerIcon("goldtooth_icon");
    public static final RegistryObject<Item> HOBGOBLIN_ICON = registerIcon("hobgoblin_icon");

    /**
     * Re-opens heritage and race selection only (1.7.3). The class layer a later mod adds is left alone;
     * RunicClasses ships its own Class Orb for that, and Origins' all-layer orb stays an operator tool.
     */
    public static final RegistryObject<Item> HERITAGE_ORB = ITEMS.register("heritage_orb",
            () -> new HeritageOrbItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    private static RegistryObject<Item> registerIcon(String name) {
        return ITEMS.register(name, () -> new Item(new Item.Properties().stacksTo(1)));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(ModItems::creativeTabs);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(HERITAGE_ORB);
    }
}
