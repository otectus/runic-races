# Getting Started

Runic Races is an Origins add-on for Minecraft 1.20.1 (Forge) that introduces **64 playable races across 9 heritage families**. Instead of picking from one flat list, you choose your **Heritage** first and then select a **Race** within that lineage. Every race is built around a single clean promise: **one signature active ability**, **one passive strength**, and **one meaningful weakness**, plus optional integrations with six companion mods.

## Requirements

Runic Races must be installed on **both the client and the server** (network protocol version `5`).

| Mod | Version | Requirement | Side | Notes |
|---|---|---|---|---|
| Minecraft | `1.20.1` | Required | Both | Supported target version (`[1.20.1, 1.20.2)`). |
| Minecraft Forge | `47.2.0`+ | Required | Both | Built on Forge 47.2.0 (`Java 17`). |
| Origins Forge | `1.20.1-1.10.0.9`+ | Required | Both | Tested on `1.20.1-1.10.0.9` (includes Apoli `2.9.0.8` and Calio `1.11.0.5`). |
| Additional Entity Attributes & Caelus | Bundled / Runtime | Required (via Origins) | Both | Runtime libraries required by Origins Forge and elytra-style wing flight. |
| **Runic Races** | `1.7.6` | Required | Both | Drop `runic_races-1.7.6.jar` into `mods/`. |
| Pehkui | `3.8.2`+ | Optional | Both | Applies per-race sizes (`0.45`–`1.30`) with automatic jump/fall compensation for small races. |
| Ars Nouveau | `4.12.7`+ | Optional | Both | Applies per-race max mana and spell cost modifiers. |
| Iron's Spellbooks | `3.15.5.1`+ | Optional | Both | Applies per-race spell damage modifiers and powers mana costs on caster actives. (Iron's Spellbooks `3.15.5.1` itself requires Forge `47.4.0+`, GeckoLib, Player Animator, Curios, and Iron's Patreon Library.) |
| Curios API | `5.14.1`+ (or Accessories `curios 7.4.0+1.20.1` compat) | Optional | Both | Grants family-specific bonus accessory slots (Necklace, Belt, Ring, or Charm); **Accessories** with its Curios compatibility layer is supported since `1.7.5`. |
| Apotheosis | `7.4.8`+ | Optional | Both | Applies per-race Loot Luck attribute bonuses/penalties. |
| Feather's Mod | `1.1`+ | Optional | Both | Grants racial feather pools (`12`–`28`) and charges stamina on wing flaps and physical actives. |

Absent optional mods are silently skipped—Runic Races plays cleanly standalone. If you are upgrading from an older KubeJS datapack version of Runic Races, delete `kubejs/data/runic_races/` before launching.

## Keybinds and Controls

Runic Races uses Origins' primary ability key alongside two optional flight bindings under **Options → Controls → Key Binds**:

| Control | Category | Default | Behavior |
|---|---|---|---|
| **Primary Active Power** | Origins | `G` (Origins default) | Activates your race's signature ability. For **Astral Elf** (*Starbound Thread*) and **Chelon** (*Shellfast*), press once to start and press again to recall or exit early. |
| **Flap Wings** | Runic Races | *Unbound* | While gliding as a flappable winged race (`Avian`, `Sprite`, `Faerie`, `Zephyr`, `Wind Wyrm`), press to flap upward. |
| **Fold Wings** | Runic Races | *Unbound* | While gliding as any of the 10 winged races, press to cancel glide and fold your wings. |
| **Jump (Fallback)** | Movement | `Space` | If **Flap Wings** is left unbound: single-tap **Jump** while gliding to flap; double-tap **Jump** within 4 ticks to fold your wings. |

When **Flap Wings** is bound to a dedicated key, the Jump fallback turns off so you retain normal Jump control mid-air.

## First 10 Minutes

![Choose your Heritage category grid showing all nine racial lineages from Human to Goblinoid](/screenshots/docs/runic-races/heritage-orb-selection-screen.webp "Choose one of the nine Heritage families cleanly—from Human and Elven through Orcish and Goblinoid.")

1. **Create or join a world.** When you spawn for the first time, the **Choose your heritage** screen opens automatically.
2. **Pick one of the 9 Heritage families.** Each heritage groups related races sharing a lore theme, a HUD accent color, and often a shared Curios slot or scale range. See [Selection and Heritage Orb](SELECTION_AND_HERITAGE.md) for the full family overview.
3. **Compare and pick your Race.** On **Choose your Race**, inspect each race's **Active**, **Passive**, and **Weakness** cards. If you want to browse another family before confirming, click **`< Back`** in the top-left corner.
4. **Check your Racial HUD.** Once in-game, your **Racial Cooldown HUD** appears (default: above the hotbar on the right). It displays your active ability icon (plus a flap icon for flappable winged races, or *Nine Lives* for Feline), the configured keybind hint while ready, and a clock-wipe timer while on cooldown.
5. **Watch your State Runes and Action Bar.** Small framed glyphs (**State Runes**) appear above the cooldown HUD whenever passive conditions activate—such as standing in a Home Biome, taking Sunlight burn, feeling Claustrophobia (`Tight Space`), or holding Cold Iron. Harmful state transitions also flash brief action-bar banners.
6. **Test your Signature Active.** Press your Origins Primary Active key in a safe spot. If your race lists a mana or stamina cost (for example *Magi*, *Grimseer*, *Mirecap*, *Bloodtusk*, *Direfang*, *Gloomskulk*, or *Hobgoblin*) and Iron's Spellbooks or Feather's Mod is not installed, the power defaults to cooldown-only play.
7. **Try your Wings or Special Movement (if applicable).** Winged races glide by pressing Jump mid-air like an elytra. Amphibious races (`Moon Elf`, `Tide Elf`, `Nymph`, `Skeleton`, `Sea Serpen`) can breathe freely both on land and underwater.
8. **Optional 16×16 Pixel Icons.** Prefer classic 16×16 icons over the default 64×64 painted HUD artwork? Enable **Runic Races: Pixel Abilities** in **Options → Resource Packs**.
9. **Switching Later.** If you ever want to pick a different heritage or race in Survival without resetting your class layer, craft a **Heritage Orb** (4 Amethyst Shards, 3 Lapis Lazuli, 1 Book, 1 Eye of Ender).

## Next Steps

- Learn how the two-layer selection screen and **Heritage Orb** work in [Selection and Heritage Orb](SELECTION_AND_HERITAGE.md).
- Browse all 64 playable races, exact cooldowns, numbers, and counterplay in [All 64 Races](RACES.md).
- See all 10 wing variants, flight stats, HUD runes, and VFX settings in [Wings, Flight & VFX](WINGS_AND_VFX.md).
- Running a server or building a modpack? See [Commands](COMMANDS.md), [Configuration](CONFIGURATION.md), [Compatibility](COMPATIBILITY.md), and [Pack Authors](PACK_AUTHORS.md).
