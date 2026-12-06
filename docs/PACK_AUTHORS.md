# Pack Author Guide

Runic Races is built around standard Forge 1.20.1 datapacks and resource packs (`pack_format`: `15`). All 64 races, 9 family selectors, 192 top-level powers, custom tags, and icon/wing/rune textures can be extended or overridden without touching code.

## Customization Paths Overview

| Customization Goal | Pack Type & Path | Reload Command |
|---|---|---|
| Add foreign origins into a Runic Races family | Datapack: `data/runic_races/origin_layers/race.json` (`"replace": false`) | `/reload` (rejoin to re-pick) |
| Add a new family | Datapack: `data/runic_races/origin_layers/family.json` (`"replace": false`) + `origins/<id>.json` | `/reload` |
| Override/rebalance an existing race power | Datapack: `data/runic_races/powers/<race>/<power>.json` | `/reload` + `/runicraces validate` |
| Extend biome, block, food, mob, or damage tags | Datapack: `data/runic_races/tags/<registry>/<tag>.json` (`"replace": false`) | `/reload` |
| Change the Heritage Orb recipe | Datapack: `data/runic_races/recipes/heritage_orb.json` | `/reload` |
| Replace HUD ability icons (`64×64` or `16×16`) | Resource pack: `assets/runic_races/textures/gui/ability/<race>/<ability>.png` | `F3+T` |
| Replace wing, particle, or state-rune textures | Resource pack: `assets/runic_races/textures/entity/`, `particle/`, `gui/rune/` | `F3+T` |
| Replace sound events | Resource pack: `assets/runic_races/sounds.json` + `.ogg` files | `F3+T` |

---

## Injecting Custom or Other-Mod Origins into a Family

Because Origins merges layer lists when `"replace": false`, you can append any origin into one of Runic Races' 9 families. Remember that foreign origins keep their own powers and are **not** tracked by Runic Races' internal `RaceRegistry` (so they do not receive Pehkui racial scales, Curios slot grants, or Runic Races HUD icons).

Create a datapack in `<world>/datapacks/my_extra_races/`:

**`pack.mcmeta`**

```json
{
  "pack": {
    "pack_format": 15,
    "description": "Adds extra origins into Runic Races families"
  }
}
```

**`data/runic_races/origin_layers/race.json`**

```json
{
  "replace": false,
  "origins": [
    {
      "condition": {
        "type": "origins:origin",
        "origin": "runic_races:family_faeborne",
        "layer": "runic_races:family"
      },
      "origins": [
        "examplemod:custom_fae"
      ]
    }
  ]
}
```

Valid built-in family origin IDs are:
`runic_races:family_human`, `runic_races:family_elven`, `runic_races:family_dwarven`, `runic_races:family_bestial`, `runic_races:family_faeborne`, `runic_races:family_undead`, `runic_races:family_draconic`, `runic_races:family_orcish`, and `runic_races:family_goblinoid`.

To add an entire **new family**, also append to `data/runic_races/origin_layers/family.json`:

```json
{
  "replace": false,
  "origins": [
    "mypack:family_construct"
  ]
}
```

---

## Rebalancing Existing Races

Every Runic Races origin (`data/runic_races/origins/<race>.json`) must keep **3 powers** (verified by `/runicraces validate`). To tweak numbers or cooldowns in a pack, copy the target power JSON to the exact same path inside your datapack.

### Pattern A: Cooldown-Decay Powers (Original 37 + 1.7.5 Orcish/Goblinoid)

Active powers use an `origins:multiple` bundle with `cooldown_timer`, `cooldown_decay` (`runic_races:cooldown_decay`), and `active_ability` (`origins:active_self`). Keep the cooldown resource ID (`runic_races:<race>/<power>_cooldown_timer`) identical so the HUD continues tracking it.

For mana/stamina costs that degrade gracefully when Iron's Spellbooks or Feather's Mod is absent, wrap the condition with `runic_races:resource_available`:

```json
{
  "type": "origins:multiple",
  "name": "power.runic_races.magi.arcane_overflow.name",
  "description": "power.runic_races.magi.arcane_overflow.description",
  "cooldown_timer": {
    "type": "origins:resource",
    "min": 0,
    "max": 900,
    "start_value": 0,
    "hud_render": { "should_render": false }
  },
  "cooldown_decay": {
    "type": "origins:action_over_time",
    "interval": 10,
    "entity_action": {
      "type": "origins:if_else",
      "condition": {
        "type": "origins:resource",
        "resource": "runic_races:magi/arcane_overflow_cooldown_timer",
        "comparison": ">",
        "compare_to": 0
      },
      "if_action": {
        "type": "runic_races:cooldown_decay",
        "resource": "runic_races:magi/arcane_overflow_cooldown_timer",
        "change": -10
      }
    }
  },
  "active_ability": {
    "type": "origins:active_self",
    "cooldown": 0,
    "key": { "key": "key.origins.primary_active", "continuous": false },
    "condition": {
      "type": "origins:resource",
      "resource": "runic_races:magi/arcane_overflow_cooldown_timer",
      "comparison": "==",
      "compare_to": 0
    },
    "entity_action": {
      "type": "origins:if_else",
      "condition": {
        "type": "origins:or",
        "conditions": [
          { "type": "runic_races:resource_available", "resource": "mana", "inverted": true },
          { "type": "runic_races:has_mana", "amount": 30 }
        ]
      },
      "if_action": {
        "type": "origins:and",
        "actions": [
          { "type": "runic_races:consume_mana", "amount": 30 },
          {
            "type": "runic_races:afflict_hostiles",
            "radius": 6.0,
            "effects": [
              { "effect": "minecraft:weakness", "duration_ticks": 120, "amplifier": 1 }
            ]
          },
          { "type": "runic_races:signature_presentation", "key": "MAGI_OVERFLOW" },
          {
            "type": "origins:change_resource",
            "resource": "runic_races:magi/arcane_overflow_cooldown_timer",
            "change": 900
          }
        ]
      },
      "else_action": {
        "type": "runic_races:show_banner",
        "translation_key": "message.runic_races.ability.no_mana",
        "color": "red",
        "bold": true
      }
    }
  }
}
```

### Pattern B: Stateful Expansion Actives (`runic_races:racial_ability` & `racial_traits`)

The 17 `1.7.0` expansion races read their balance parameters directly from the `active_ability` (`runic_races:racial_ability`) and `mechanics` (`runic_races:racial_traits`) subpowers. Preserve both the top-level power ID and the `cooldown_timer` / `active_ability` child names, and update `cooldown_ticks` alongside `cooldown_timer.max`.

Example (`data/runic_races/powers/moss_one/mycelial_respite.json`):

```json
{
  "type": "origins:multiple",
  "name": "power.runic_races.moss_one.mycelial_respite.name",
  "description": "power.runic_races.moss_one.mycelial_respite.description",
  "cooldown_timer": {
    "type": "origins:resource",
    "min": 0,
    "max": 1100,
    "start_value": 0,
    "hud_render": { "should_render": false }
  },
  "active_ability": {
    "type": "runic_races:racial_ability",
    "kind": "moss_one",
    "cooldown_ticks": 1100,
    "duration_ticks": 160,
    "parameters": {
      "radius": 3,
      "targets": 3,
      "interval": 40,
      "healing": 1,
      "budget": 4,
      "final_cap": 6
    }
  }
}
```

---

## Custom Apoli Power Factories

| Factory Type | Fields & Bounds | Behavior |
|---|---|---|
| `runic_races:racial_ability` | `kind` (17 expansion race names), `cooldown_ticks` (`10`–`72000`), `duration_ticks` (`1`–`1200`), `parameters` (validated key map) | Powers the 1.7.0 server ability service. Movement abilities require `max(range, land_range) <= move_ticks * 0.8`. Allowed parameter bounds: `fraction`/`prevent_fraction`/`min_charge`/`speed` (`0`–`1`), `targets` (`1`–`6`), `charges` (`1`–`10`), `range`/`land_range`/`radius`/`reply_range` (`0`–`16`), `angle` (`0`–`60`), `windup`/`move_ticks`/`stationary_ticks` (`0`–`100`), `interval`/`effect_ticks`/`recency_ticks` (`0`–`1200`), others (`0`–`40`). |
| `runic_races:racial_traits` | `values` (map of finite non-negative numbers) | Engine-level passive modifiers. Keys & caps: `dry_after`/`wet_refresh`/`extra_air` (`≤1200`), `night_food` (`≤20`), `food_bonus`/`saturation_bonus`/`sense_range` (`≤8`), `sense_targets` (`≤3`), others (`magic_reduction`, `physical_extra`, `projectile_extra`, `explosion_extra`, `fire_extra`, `fall_reduction`, `forest_speed`, `swim_speed`, `dry_slow`, `stone_knockback`, `cold_attack_slow`, `cold_freeze_extra`, `night_speed`, `sun_extra`, `low_health_knockback`, `sprint_speed` — `≤1.0`). |
| `runic_races:amphibious_breathing` | *(no fields)* | Grants underwater breathing and air refill while allowing normal land breathing (`LivingBreatheEvent`). |
| `runic_races:biome_affinity` | `home_biome_tag`, `speed_bonus` (`0`), `damage_bonus` (`0`), `attack_speed_bonus` (`0`), `armor_bonus` (`0`), `hostile_biome_tag`, `speed_penalty` (`0`), `damage_penalty` (`0`), `check_interval` (`20`) | Applies biome-conditional `MOVEMENT_SPEED`/`ATTACK_DAMAGE`/`ATTACK_SPEED`/`ARMOR` modifiers and drives `BIOME_HOME` / `BIOME_HOSTILE` HUD runes. |
| `runic_races:scaling_attribute` | `attribute` (required), `day_value` (`0`), `night_value` (`0`), `operation` (`multiply_total`, `multiply_base`, `addition`), `check_interval` (`20`), `require_sky_exposure` (`false`) | Applies day vs night attribute modifiers and drives `NIGHT_EMPOWERED` when `!daytime && night_value > 0`. |

## Custom Apoli Entity Conditions

| Condition Type | Fields | Behavior |
|---|---|---|
| `runic_races:has_mana` | `amount` (float) | Checks Iron's Spellbooks mana. Respects `failClosedWhenResourceModMissing` when Iron's is absent. |
| `runic_races:has_stamina` | `amount` (int) | Checks Feather's Mod feathers. Respects `failClosedWhenResourceModMissing` when Feather's is absent. |
| `runic_races:resource_available` | `resource` (`"mana"` or `"stamina"`) | True only when the backing mod is installed and resolved; ignores `failClosedWhenResourceModMissing`. |
| `runic_races:racial_environment` | `predicate` (`"night"`, `"low_light"`, `"wet"`, `"deep_underground"`) | Evaluates Runic Races' shared environment predicates (`night` = natural clock `13000`–`23000`, `low_light` = raw brightness `≤7`, `wet` = in water or rain, `deep_underground` = no sky access & `Y < 48`). |

## Custom Apoli Entity Actions

| Action Type | Fields & Defaults | Behavior |
|---|---|---|
| `runic_races:consume_mana` | `amount` (float) | Deducts Iron's Spellbooks mana (no-ops if absent). |
| `runic_races:consume_stamina` | `amount` (int) | Deducts Feather's Mod stamina (no-ops if absent). |
| `runic_races:clear_effects_by_category` | `category` (`"harmful"`, `"beneficial"`, `"neutral"`, `"all"`; default `"harmful"`) | Removes active status effects matching the given category. |
| `runic_races:cone_breath` | `range` (`6.0`, `0.5`–`16`), `half_angle_degrees` (`25.0`, `1`–`60`), `damage` (`8.0`, `0`–`40`), `fire_seconds` (`5`, `0`–`30`), `element` (`fire`, `frost`, `water`, `earth`, `shock`, `wind`) | Deals physical cone damage to non-allied living targets and broadcasts the 16-tick breath VFX torrent within 64 blocks. |
| `runic_races:tremor_ping` | `radius` (`16.0`, `0`–`128`), `duration_ticks` (`40`) | Applies Glowing to hostile threats within `radius` and emits a batched smoke ring. |
| `runic_races:glow_hostiles` | `radius` (`12.0`, `0`–`128`), `duration_ticks` (`200`) | Applies Glowing to hostile threats within `radius` (excludes passive mobs, villagers, allies). |
| `runic_races:afflict_hostiles` | `radius` (`6.0`), `effects` (list of `{effect, duration_ticks, amplifier}`), `set_on_fire_seconds` (`0`), `damage` (`0`), `knockback` (`0`) | Applies debuffs, fire, damage, and knockback only to hostile threats within `radius`. |
| `runic_races:buff_allies` | `radius` (`8.0`), `effects` (list), `include_self` (`true`), `players_only` (`true`) | Applies buffs to the caster and allied entities via `TargetPolicy#support`. |
| `runic_races:place_trap` | `duration_ticks` (`6000`), `kind` (`"web"` or `"blast"`) | Places `runic_races:trap_marker` at caster's feet if replaceable and permitted by claims. |
| `runic_races:summon_minion` | `entity` (string ID), `count` (`1`), `duration_ticks` (`1200`), `radius` (`2.5`) | Spawns timed owner-tagged minions (e.g., `runic_races:grave_servant`). |
| `runic_races:show_banner` | `translation_key`, `args` (`[]`), `color` (`"white"`), `bold` (`false`), `learning_hint` (optional) | Displays a localized action-bar banner (and optional one-time learning chat hint). |
| `runic_races:signature_presentation` | `key` (e.g. `"PRIMIAN_FORTUNE"`) | Plays the staged sound, particle, banner, and screen-cue recipe from `SignatureRegistry`. |
| `runic_races:cooldown_decay` | `resource` (power ID), `change` (int, non-zero) | Steps a cooldown resource using compact `CooldownSync` delta updates. |

---

## Datapack Tags

All tags ship with `"replace": false`. Use `{"id": "...", "required": false}` when referencing optional mods.

| Tag ID | Data Path | Purpose |
|---|---|---|
| `runic_races:grove_homes` | `tags/worldgen/biome/grove_homes.json` | Biomes granting Grove Elf's Canopy Strider speed (`#minecraft:is_forest`, `#minecraft:is_taiga`). |
| `runic_races:cold_environments` | `tags/worldgen/biome/cold_environments.json` | Biomes triggering Saurian's uninsulated Cold-Blooded state. |
| `runic_races:bog_homes` | `tags/worldgen/biome/bog_homes.json` | Biomes granting Mirecap's Bog-Brewed speed (`swamp`, `mangrove_swamp`, `lush_caves`, `#minecraft:is_jungle`). |
| `runic_races:steppe_homes` | `tags/worldgen/biome/steppe_homes.json` | Biomes granting Direfang's Outrider armor and attack speed (`#minecraft:is_savanna`, `#minecraft:is_badlands`, `plains`, `sunflower_plains`). |
| `runic_races:stone_support` | `tags/blocks/stone_support.json` | Blocks granting Mountain One's Bedrock Bearing knockback resistance. |
| `runic_races:quarry_eligible` | `tags/blocks/quarry_eligible.json` | Blocks accelerated by Mountain One's Quarry Rhythm (`#runic_races:stone_support`, vanilla ores). |
| `runic_races:grove_underbrush` | `tags/blocks/grove_underbrush.json` | Blocks whose stuck-in-block slowdown Grove Elf ignores (`minecraft:sweet_berry_bush`). |
| `runic_races:mushroom_nourishment` | `tags/items/mushroom_nourishment.json` | Edible mushroom foods granting Moss One's bonus food and saturation (`mushroom_stew`, `rabbit_stew`, `suspicious_stew`). |
| `runic_races:cannot_bleed` | `tags/entity_types/cannot_bleed.json` | Entities excluded from Nightborn's Crimson Hunt feeding (villagers, golems, undead, constructs, MCA villagers). |
| `runic_races:racial_control_resistant` | `tags/entity_types/racial_control_resistant.json` | Bosses/entities immune to racial crowd-control (`ender_dragon`, `wither`, `warden`). |
| `runic_races:racial_magic` | `tags/damage_type/racial_magic.json` | Damage types classified as racial magic (includes optional `#forge:is_magic` / `#neoforge:is_magic` and `runic_races:resonance`). |
| `runic_races:racial_physical` | `tags/damage_type/racial_physical.json` | Damage types classified as ordinary physical damage. |

Example tag extension (`data/runic_races/tags/entity_types/racial_control_resistant.json`):

```json
{
  "replace": false,
  "values": [
    { "id": "your_boss_mod:ancient_guardian", "required": false }
  ]
}
```

---

## World Upgrades & Uninstalling

- **Upgrading from KubeJS scripts:** Remove any old `kubejs/data/runic_races/` files before running the mod. All 37 original race IDs are preserved so existing players keep their selection.
- **Persistent NBT Keys:** Player persistent data stores `runic_races:expansion_cooldowns` (1.7.0 ability cooldown debts + Tide Elf drying ticks), `runic_races:revenant_revival_cd` (Reaper's 30-minute revival timestamp), `runic_races:human_adapt_stacks`, `runic_races:forge_blessing_cd`, and `runic_races:last_synced_race`.
- **Removing the Mod:** Always back up your world before removing a mod that registers custom blocks (`runic_races:trap_marker`), entities (`runic_races:grave_servant`), items (`runic_races:heritage_orb`), and Origins origin data.
