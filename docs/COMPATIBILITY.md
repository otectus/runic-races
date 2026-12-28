# Compatibility and Mod Integrations

Runic Races runs cleanly with only **Origins Forge** (plus Origins' bundled **Apoli** / **Calio** and required libraries) and supports **six optional mod integrations** via `ModList.isLoaded()` guards and reflection. Both client and server must run matching builds (**network protocol `5`**).

---

## Optional Mod Integrations

| Mod | Mod ID | Tested Version | Integration Behavior | Server Toggle |
|---|---|---|---|---|
| **Ars Nouveau** | `ars_nouveau` | `4.12.7` | Modifies `MaxManaCalcEvent` (`0.85×`–`1.20×`) and `SpellCostCalcEvent` (`0.85×`–`1.15×`). | `integration.arsNouveau` |
| **Iron's Spellbooks** | `irons_spellbooks` | `3.15.5.1` | Modifies `SpellDamageEvent` (`0.85×`–`1.15×`, skipping double-application on generic `magic`/`indirectMagic` spells for the 12 races with a generic `magic_bonus`: *Magi*, *High Elf*, *Blood Elf*, *Kitsune*, *Demon*, *Runic One*, *Moon Elf*, *Nymph*, *Wraith*, *Reaper*, *Grimseer*, *Mirecap*) and supplies mana for `Magi` (`30`), `Grimseer` (`25`), and `Mirecap` (`20`) via `runic_races:paid_cast`. | `integration.ironsSpellbooks` |
| **Curios API** | `curios` | `5.14.1+1.20.1` | Grants transient family bonus slots (`Elven` +1 Necklace, `Dwarven` +1 Belt, `Faeborne` +1 Ring, `Undead` +1 Charm) with safe occupied-slot deferral if an adapter cannot drain an extra slot. | `integration.curios` |
| **Apotheosis** | `apotheosis` | `7.4.8` | Applies transient `minecraft:generic.luck` modifiers (`-2.0` to `+1.0`). Defaults to `0.0` optional delta for the 4 passive-Luck races (`Primian`, `Runic One`, `Changeling`, `Goldtooth`) unless `integration.apotheosisAdditivePassiveLuck = true`. | `integration.apotheosis` |
| **Pehkui** | `pehkui` | `3.8.2` | Applies per-race scaling (`0.45`–`1.30`) with collision-checked growth and jump/fall compensation. | `integration.pehkui` |
| **Feather's Mod** | `feathers` | `1.1` | Modifies `MAX_FEATHERS` (`12`–`28`), charges wing flaps (`1`–`2` feathers), and gates physical actives (`Bloodtusk` `3`, `Direfang`/`Gloomskulk`/`Hobgoblin` `2`). | `integration.feathers` |

### Integration Implementation Notes

- **Pehkui Scaling Modes:**
  - The 37 original races and the 10 `1.7.5` Orcish/Goblinoid races use `runic_races:race_scale` (multiplies `pehkui:base`). When `scale < 1.0`, `pehkui:falling` automatically compensates so falls measure true distance, and `runic_races:race_jump` preserves a 1.25-block vanilla jump apex while `movement.smallRaceJumpCompensation = true` and Pehkui's `scaledMotion` is active.
  - The 17 `1.7.0` expansion races (`Colossan`, `Auroran`, `Grove Elf`, `Tide Elf`, `Astral Elf`, `Mountain One`, `Moss One`, `Crystal One`, `Bovine`, `Saurian`, `Chelon`, `Zephyr`, `Nightborn`, `Returned`, `Wailer`, `Scaleheir`, `Wyvernkin`) use `runic_races:race_body_size` (multiplies `pehkui:width` and `pehkui:height` only), changing visual size and hitbox without altering reach or motion.
  - Growing into a cramped space checks full standing dimensions and loaded chunks, defers safely (`Your new size needs more room. Move into an open space.`) without teleporting through walls, retries only Pehkui on a 20-tick cadence, and grants 40 ticks of verified resize contact-damage protection (`inWall`/`cramming` only — never cancelling unrelated `fall` damage). When swapping between `base` and `body` channels, the shrinking channel reduces first.
  - *Runtime note:* Pehkui `3.8.2` has an observed startup mixin issue when paired with Forge `47.4.10`; Forge `47.2.0` is the built/tested target for Pehkui stacks, while Iron's Spellbooks `3.15.5.1` requires Forge `47.4.0+`, GeckoLib `4.8.2+`, Player Animator, Curios, and Iron's Patreon Library `1.0.1` (note its mod ID differs from later Iron's Lib `1.0.2`).
- **Curios Slot Cleanup:** Switching to a race without a slot grant (or disabling `integration.curios`) removes only Runic Races' owned transient slot modifier UUID and calls `handleInvalidStacks()` so equipped items return cleanly or drop rather than vanishing. If a compatibility layer cannot safely recover an occupied extra slot, Runic Races defers removing that slot with a localized warning (`message.runic_races.curios_slot_occupied`) and bounded retry rather than silently discarding or duplicating items.
- **Accessories:** Accessories' Curios compatibility layer (reported as `curios 7.4.0+1.20.1`) is supported from 1.7.5. Slot grants go through the Multimap slot-modifier API that it shares with Curios, and Accessories applies the racial slot.
- **`IntegrationManager` Preflight & Adapter Isolation (`1.7.5`–`1.7.6`):** Adapters preflight required reflected APIs before mutating registries, and both adapter loading (`tryLoad`) and per-player synchronization (`syncOne`) isolate `LinkageError`/reflection failures per integration without catching fatal JVM errors—if an optional mod or compatibility shim only partially emulates an expected API, `IntegrationManager` logs once and disables only that adapter rather than crashing startup or player ticks.
- **Chelon `Shellfast` Casting Lock:** Whenever Ars Nouveau or Iron's Spellbooks is installed, `ShellCasting` cancels active spell channels and blocks spellcasting while withdrawn in *Shellfast*—this restriction stays active even if `arsNouveau` or `ironsSpellbooks` racial affinity multipliers are toggled off. If a present spell provider fails reflection and cannot enforce suspension, *Shellfast* fails closed with a localized denial (`message.runic_races.denied.shell_compat`) rather than permitting silent spellcasting while withdrawn.
- **Standalone Graceful Degradation:** Shipped paid primaries execute through transactional `runic_races:paid_cast`. Genuine absence of Iron's Spellbooks or Feather's Mod falls back to cooldown-only play, while a present-but-incompatible provider fails closed with zero side effects.

---

## Complete Per-Race Integration Table

| Family | Race | Pehkui Scale (Mode) | Feathers | Luck | Curios Slot | Ars Max Mana | Ars Spell Cost | ISS Spell Damage |
|---|---|---|---|---|---|---|---|---|
| **Human** | Primian | `1.00` (base) | `20` | `0.0` *(+1 passive)* | — | `1.00×` | `1.00×` | `1.00×` |
| **Human** | Celeron | `0.95` (base) | `22` | `+0.5` | — | `1.00×` | `1.00×` | `1.00×` |
| **Human** | Magi | `1.00` (base) | `16` | `0.0` | — | `1.20×` | `0.85×` | `1.15×` |
| **Human** | Valen | `1.10` (base) | `26` | `0.0` | — | `1.00×` | `1.00×` | `0.90×` |
| **Human** | Colossan | `1.20` (body) | `26` | `0.0` | — | `1.00×` | `1.00×` | `1.00×` |
| **Human** | Auroran | `1.02` (body) | `18` | `0.0` | — | `1.10×` | `0.95×` | `1.05×` |
| **Elven** | High Elf | `1.08` (base) | `16` | `0.0` | `+1 Necklace` | `1.20×` | `0.85×` | `1.10×` |
| **Elven** | Dark Elf | `1.04` (base) | `18` | `0.0` | `+1 Necklace` | `1.10×` | `0.92×` | `1.00×` |
| **Elven** | Moon Elf | `1.06` (base) | `16` | `0.0` | `+1 Necklace` | `1.10×` | `0.92×` | `1.05×` |
| **Elven** | Blood Elf | `1.05` (base) | `18` | `0.0` | `+1 Necklace` | `1.10×` | `0.92×` | `1.10×` |
| **Elven** | Ice Elf | `1.06` (base) | `16` | `0.0` | `+1 Necklace` | `1.10×` | `0.92×` | `1.00×` |
| **Elven** | Grove Elf | `1.06` (body) | `20` | `0.0` | `+1 Necklace` | `1.10×` | `0.92×` | `1.00×` |
| **Elven** | Tide Elf | `1.04` (body) | `20` | `0.0` | `+1 Necklace` | `1.10×` | `0.92×` | `1.00×` |
| **Elven** | Astral Elf | `1.07` (body) | `16` | `0.0` | `+1 Necklace` | `1.15×` | `0.90×` | `1.05×` |
| **Dwarven** | Deep One | `0.68` (base) | `24` | `+0.5` | `+1 Belt` | `0.90×` | `1.00×` | `1.00×` |
| **Dwarven** | Forge One | `0.72` (base) | `24` | `0.0` | `+1 Belt` | `0.90×` | `1.00×` | `1.00×` |
| **Dwarven** | Frost One | `0.72` (base) | `26` | `0.0` | `+1 Belt` | `0.90×` | `1.00×` | `1.00×` |
| **Dwarven** | Iron One | `0.70` (base) | `26` | `0.0` | `+1 Belt` | `0.85×` | `1.10×` | `0.90×` |
| **Dwarven** | Sky One | `0.74` (base) | `22` | `0.0` | `+1 Belt` | `0.90×` | `1.00×` | `1.00×` |
| **Dwarven** | Runic One | `0.70` (base) | `22` | `0.0` *(+1 passive)* | `+1 Belt` | `1.15×` | `0.90×` | `1.08×` |
| **Dwarven** | Mountain One | `0.76` (body) | `26` | `0.0` | `+1 Belt` | `0.90×` | `1.00×` | `1.00×` |
| **Dwarven** | Moss One | `0.70` (body) | `22` | `0.0` | `+1 Belt` | `1.00×` | `1.00×` | `1.00×` |
| **Dwarven** | Crystal One | `0.72` (body) | `20` | `0.0` | `+1 Belt` | `1.05×` | `0.95×` | `1.05×` |
| **Bestial** | Arachnid | `0.90` (base) | `18` | `0.0` | — | `1.00×` | `1.00×` | `1.00×` |
| **Bestial** | Avian | `0.90` (base) | `18` | `0.0` | — | `1.00×` | `1.00×` | `1.00×` |
| **Bestial** | Canine | `1.00` (base) | `24` | `0.0` | — | `1.00×` | `1.00×` | `1.00×` |
| **Bestial** | Feline | `0.85` (base) | `20` | `0.0` | — | `1.00×` | `1.00×` | `1.00×` |
| **Bestial** | Kitsune | `0.92` (base) | `18` | `+0.5` | — | `1.15×` | `1.00×` | `1.10×` |
| **Bestial** | Serpen | `0.95` (base) | `18` | `0.0` | — | `1.00×` | `1.00×` | `1.00×` |
| **Bestial** | Bovine | `1.15` (body) | `26` | `0.0` | — | `1.00×` | `1.00×` | `1.00×` |
| **Bestial** | Saurian | `1.00` (body) | `22` | `0.0` | — | `1.00×` | `1.00×` | `1.00×` |
| **Bestial** | Chelon | `1.05` (body) | `24` | `0.0` | — | `1.00×` | `1.00×` | `1.00×` |
| **Faeborne** | Changeling | `0.90` (base) | `18` | `0.0` *(+1 passive)* | `+1 Ring` | `1.15×` | `0.90×` | `1.00×` |
| **Faeborne** | Dryad | `0.95` (base) | `16` | `0.0` | `+1 Ring` | `1.15×` | `0.90×` | `1.00×` |
| **Faeborne** | Sprite | `0.45` (base) | `12` | `0.0` | `+1 Ring` | `1.20×` | `0.90×` | `1.00×` |
| **Faeborne** | Nymph | `0.95` (base) | `16` | `0.0` | `+1 Ring` | `1.15×` | `0.90×` | `1.05×` |
| **Faeborne** | Faerie | `0.50` (base) | `12` | `+1.0` | `+1 Ring` | `1.20×` | `0.90×` | `1.00×` |
| **Faeborne** | Zephyr | `0.80` (body) | `14` | `0.0` | `+1 Ring` | `1.15×` | `0.90×` | `1.00×` |
| **Undead** | Zombie | `1.00` (base) | `24` | `0.0` | `+1 Charm` | `1.00×` | `1.00×` | `1.00×` |
| **Undead** | Skeleton | `0.95` (base) | `22` | `0.0` | `+1 Charm` | `1.00×` | `1.00×` | `1.00×` |
| **Undead** | Wraith | `0.95` (base) | `20` | `0.0` | `+1 Charm` | `1.00×` | `1.00×` | `1.05×` |
| **Undead** | Demon | `1.20` (base) | `26` | `-1.0` | `+1 Charm` | `1.00×` | `1.00×` | `1.10×` |
| **Undead** | Reaper | `1.10` (base) | `22` | `-1.0` | `+1 Charm` | `1.00×` | `1.00×` | `1.05×` |
| **Undead** | Nightborn | `1.00` (body) | `20` | `0.0` | `+1 Charm` | `1.00×` | `1.00×` | `1.00×` |
| **Undead** | Returned | `1.00` (body) | `24` | `0.0` | `+1 Charm` | `1.00×` | `1.00×` | `1.00×` |
| **Undead** | Wailer | `0.95` (body) | `18` | `0.0` | `+1 Charm` | `1.10×` | `0.95×` | `1.05×` |
| **Draconic** | Fire Drake | `1.20` (base) | `26` | `-1.0` | — | `0.90×` | `1.10×` | `1.00×` |
| **Draconic** | Ice Drake | `1.15` (base) | `24` | `-1.0` | — | `0.90×` | `1.10×` | `1.00×` |
| **Draconic** | Sea Serpen | `1.20` (base) | `24` | `-0.5` | — | `0.90×` | `1.10×` | `1.00×` |
| **Draconic** | Terra Drake | `1.30` (base) | `28` | `-1.0` | — | `0.90×` | `1.10×` | `1.00×` |
| **Draconic** | Volt Drake | `1.10` (base) | `24` | `-0.5` | — | `0.90×` | `1.10×` | `1.00×` |
| **Draconic** | Wind Wyrm | `1.15` (base) | `24` | `-2.0` | — | `0.90×` | `1.10×` | `1.00×` |
| **Draconic** | Scaleheir | `1.10` (body) | `24` | `0.0` | — | `0.90×` | `1.10×` | `1.00×` |
| **Draconic** | Wyvernkin | `1.08` (body) | `22` | `0.0` | — | `0.90×` | `1.10×` | `1.00×` |
| **Orcish** | Bloodtusk | `1.14` (base) | `24` | `0.0` | — | `0.90×` | `1.10×` | `0.90×` |
| **Orcish** | Ashmaw | `1.18` (base) | `24` | `0.0` | — | `0.90×` | `1.08×` | `0.92×` |
| **Orcish** | Grimseer | `1.08` (base) | `20` | `+0.5` | — | `1.15×` | `0.90×` | `1.12×` |
| **Orcish** | Direfang | `1.12` (base) | `26` | `0.0` | — | `0.95×` | `1.05×` | `0.95×` |
| **Orcish** | Craghide | `1.22` (base) | `26` | `0.0` | — | `0.85×` | `1.12×` | `0.88×` |
| **Goblinoid** | Sparkfinger | `0.62` (base) | `18` | `0.0` | — | `1.00×` | `1.00×` | `1.00×` |
| **Goblinoid** | Gloomskulk | `0.58` (base) | `18` | `0.0` | — | `0.95×` | `1.05×` | `0.95×` |
| **Goblinoid** | Mirecap | `0.60` (base) | `16` | `0.0` | — | `1.12×` | `0.92×` | `1.08×` |
| **Goblinoid** | Goldtooth | `0.64` (base) | `20` | `0.0` *(+1 passive)* | — | `0.95×` | `1.05×` | `0.95×` |
| **Goblinoid** | Hobgoblin | `0.86` (base) | `22` | `0.0` | — | `0.85×` | `1.15×` | `0.85×` |

---

## Origins Add-ons, Classes, Claims & PvP

- **Other Origins Add-ons:** By default, `origins.disableDefaultOriginLayer = true` marks the built-in `runic_races_clean_two_layer` datapack required so `origins:origin` is hidden and only Heritage and Race appear. If other Origins add-ons register origins onto `origins:origin`, Runic Races logs a startup warning listing every unreachable origin. To let them appear as an extra layer alongside Heritage/Race, set `disableDefaultOriginLayer = false` in `config/runic_races/runic_races-common.toml` and restart (on existing worlds, also run `/datapack disable "runic_races_clean_two_layer"`). Alternatively, merge foreign origins directly into a Runic Races family via datapack (see [Pack Authors](PACK_AUTHORS.md)).
- **RunicClasses (`runicclasses:class`):** Layers at order `20` sit cleanly above `runic_races:family` (`0`) and `runic_races:race` (`10`). The **Heritage Orb** clears only `family` and `race`, keeping any class selection untouched.
- **MCA Reborn (`mca:male_villager`, `mca:female_villager`):** Excluded by default in `runic_races:cannot_bleed` (alongside vanilla villagers and ownable entities) so Nightborn feeding cannot exploit villagers.
- **Claims & PvP Mods:**
  - Non-damage racial control and ward support fire the cancellable `RacialTargetEvent` (`Action.SUPPORT` or `Action.CONTROL`) on the Forge event bus; claims mods can cancel it to block buff/debuff targeting inside protected chunks.
  - **Astral Elf** recall fires `EntityTeleportEvent.EnderEntity`; canceling or redirecting the event rejects the recall.
  - Trap placement (`runic_races:place_trap` / `checked_place_trap` for *Arachnid* and *Sparkfinger*) requires a dry replaceable cell, checks `level.mayInteract(player, pos)`, and posts Forge's cancellable `BlockEvent.EntityPlaceEvent` so claim/protection mods can veto placement cleanly (rolling back safely if blocked).
  - All hostile AoE abilities and breath attacks respect scoreboard team allies, owned pets, and vanilla PvP rules.
