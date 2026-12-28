# FAQ and Troubleshooting

## Selection & Other Origins Mods

**Why did vanilla Origins and other Origins add-ons disappear from the selection screen?**
Runic Races enables **Clean Two-Layer Mode** (`origins.disableDefaultOriginLayer = true`) by default so players only see **Heritage** and **Race** instead of an extra `origins:origin` layer. Check your server startup log—Runic Races lists every hidden origin there.
- To show other add-ons alongside Heritage/Race on new worlds, set `disableDefaultOriginLayer = false` in `config/runic_races/runic_races-common.toml` and restart.
- On an existing world, first set `disableDefaultOriginLayer = false` and restart (so the pack is no longer marked required), then run `/datapack disable "runic_races_clean_two_layer"` and rejoin.
- Alternatively, merge those origins into a Runic Races family with a small datapack (see [Pack Authors](PACK_AUTHORS.md)).

**Can I switch my Heritage or Race without resetting my RunicClasses class?**
Yes. Craft and right-click a **Heritage Orb** (`runic_races:heritage_orb`). It clears only `runic_races:family` and `runic_races:race`, leaving any later layer (such as `runicclasses:class` at order 20) untouched.

**My Heritage Orb refuses to activate and shows a red message.**
The Heritage Orb requires both your **Heritage** and your **Race** to be chosen first, so it cannot be wasted mid-selection. Finish picking both layers first, then use the orb.

## Abilities, Mana & Stamina

**My race mentions a Mana or Stamina cost, but I don't have Iron's Spellbooks or Feather's Mod installed. Will my ability break?**
No. Shipped paid primaries execute through transactional `runic_races:paid_cast`, so abilities like *Arcane Overflow*, *Ancestral Drums*, *Noxious Flask*, *Savage Cleave*, *Harrier's Lunge*, *Smoke Skitter*, and *Cohort Command* run on cooldown alone when the companion mod is absent (and fail closed cleanly if an installed provider is API-incompatible).

**My ability icon flashed red or nothing happened when I pressed the key.**
- If the icon is on cooldown, pressing your Primary Active flashes the slot red.
- Velocity/leap actives (*Celeron*, *Avian*, *Feline*, *Sprite*, *Sky One*, *Wind Wyrm*, *Direfang*, *Sparkfinger*) refuse while riding a mount, sleeping, or withdrawn in *Shellfast*—preserving your cooldown and resources. Likewise, *Sparkfinger* (*Rigged Charge*) and *Skeleton* (*Conscript the Dead*) preserve their cooldown when no dry/open placement or spawn space is available.
- For 1.7.0 expansion abilities, check the action-bar denial banner: abilities like *Hornrush*, *Mycelial Respite*, and *Starbound Thread* require dry grounded footing; *Patient Ambush* requires standing still for 1 full second; *Unfinished Purpose* requires a visible aggressor who dealt actual health damage within the last 30 seconds and 16 blocks; *Venom Swoop* requires being on the ground or gliding out of water.

**What happened to the old KubeJS Runic Races scripts?**
If you are upgrading an existing modpack from the older KubeJS datapack, delete `kubejs/data/runic_races/` so it does not conflict with the mod's built-in datapack.

## Wings & Flight

**My wings render, so why can't I flap mid-air?**
Only **5** of the 10 winged races have powered mid-air flaps: **Avian**, **Sprite**, **Faerie**, **Zephyr**, and **Wind Wyrm**. The four elemental Drakes (**Fire**, **Ice**, **Terra**, **Volt**) and **Wyvernkin** have glide-only wings (they can still fold wings mid-glide).

**Why did my wing flap get refused with a red "Your wings are too exhausted!" banner?**
When **Feather's Mod** is installed and `flight.flapStaminaCost = true`, each flap costs `1` feather (`2` for Wind Wyrm). Wait for your feathers to regenerate, or disable `flapStaminaCost` in `runic_races-server.toml`.

**Can I stop Jump from accidentally flapping or folding my wings?**
Yes. Open **Options → Controls → Key Binds → Runic Races** and bind **Flap Wings** (and optionally **Fold Wings**) to dedicated keys. Once **Flap Wings** is bound, the Jump key fallback turns off.

**My wings overlap with a modded cape or back item.**
Set `wings.enabled = false` in `config/runic_races/runic_races-client.toml` to hide your racial wing renderer, or `wings.showOnOtherPlayers = false` to hide wings on other players.

## Pehkui Scaling & Movement

**I switched to a larger race, why didn't my size change right away?**
If growing would push your hitbox into a wall, ceiling, or world border, Runic Races defers the resize (`Your new size needs more room. Move into an open space.`) and retries every second until you step into an open space.

**Why can't my short Dwarf or Goblinoid race jump a full block?**
With `movement.smallRaceJumpCompensation = true` (default), shrunken `race_scale` races automatically jump to vanilla's 1.25-block height. Check that `movement.smallRaceJumpCompensation` is `true` in `runic_races-server.toml` and that Pehkui's own `scaledMotion` config is enabled. *(The 1.7.0 body-only races—Mountain One, Moss One, Crystal One, and Zephyr—scale body geometry only without altering motion, so they already jump at vanilla height naturally.)*

## Survival & Environmental Weaknesses

**How do sunlight-weak races survive the daytime?**
Direct sunlight checks require open sky, daytime, clear weather, and an **empty helmet slot**. Wearing any helmet, standing under shade/blocks, or moving at night or in rain stops direct sunlight burn and penalties.

**How does a Tide Elf refresh Drying Gills on land?**
Step into water or rain for 1 second, or drink any **potion** or **water bottle** to immediately reset your drying timer.

**How does a Saurian avoid Cold-Blooded penalties in snowy biomes?**
Wear any freeze-immune armor (such as Leather), carry Fire Resistance, be on fire, or stand within 2 blocks horizontally and 1 block vertically of fire, lava, or a lit campfire.

## Multiplayer & Performance

**"Incompatible FML modded server" or connection rejected on join.**
Both client and server must install the exact same Runic Races `1.7.6` build (**network protocol `5`**).

**Where is the server config located?**
Unlike common/client configs in `config/runic_races/`, Forge stores `runic_races-server.toml` per world under `saves/<world>/serverconfig/runic_races/` (or `<level-name>/serverconfig/runic_races/` on a dedicated server). Put a copy in `defaultconfigs/runic_races/` to apply it to all new worlds.

## Reporting a Bug

When opening an issue on the [issue tracker](https://github.com/otectus/runic-races/issues), please include:

1. Minecraft, Forge, Origins Forge, and Runic Races versions (plus any optional mods installed).
2. Output of `/runicraces validate` (if using datapacks or custom configs).
3. Output of `/runicraces state <player>` and `/runicraces diagnostics` if relevant to an ability or server performance issue.
4. Your `logs/latest.log` from both client and server (if multiplayer).
