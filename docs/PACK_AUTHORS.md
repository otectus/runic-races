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

Active powers use an `origins:multiple` bundle with `cooldown_timer`, `cooldown_decay` (`runic_races:cooldown_decay`), and `active_ability` (`origins:active_self`). Keep the cooldown resource ID (`runic_races:<race>/<power>_cooldown_timer`) identical so the HUD continues tracking it. Always set `hud_render.sprite_location` to `"origins:textures/gui/resource_bar.png"` (or omit it).

For mana/stamina costs that degrade gracefully when Iron's Spellbooks or Feather's Mod is absent—and fail closed when a present provider is API-incompatible—wrap the success chain in transactional `runic_races:paid_cast`:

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
    "hud_render": {
      "should_render": false,
      "sprite_location": "origins:textures/gui/resource_bar.png",
      "bar_index": 2
    }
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
      "type": "runic_races:paid_cast",
      "resource": "mana",
      "amount": 30,
      "cooldown_resource": "runic_races:magi/arcane_overflow_cooldown_timer",
      "success_action": {
        "type": "origins:and",
        "actions": [
          {
            "type": "origins:apply_effect",
            "effect": {
              "effect": "minecraft:strength",
              "duration": 160,
              "amplifier": 1,
              "is_ambient": false,
              "show_particles": true,
              "show_icon": true
            }
          },
          {
            "type": "runic_races:afflict_hostiles",
            "radius": 6,
            "effects": [
              { "effect": "minecraft:weakness", "duration_ticks": 120, "amplifier": 1 },
              { "effect": "minecraft:glowing", "duration_ticks": 120, "amplifier": 0 }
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
      "denial_action": {
        "type": "runic_races:show_banner",
        "translation_key": "message.runic_races.ability.no_mana",
        "color": "red",
        "bold": true,
        "learning_hint": "message.runic_races.learning.arcane_overflow_mana"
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
| `runic_races:racial_ability` | `kind` (17 expansion race names), `cooldown_ticks` (`10`–`72000`, `≥ duration_ticks`), `duration_ticks` (`1`–`1200`), `parameters` (exact per-kind key map; extra keys rejected) | Powers the 1.7.0 server ability service. Movement abilities require `windup + move_ticks <= duration_ticks` and `max(range, land_range) <= move_ticks * 0.75` blocks/tick. Wailer requires `1 <= windup < duration_ticks`. Whole-number checks apply to `targets`, `charges`, `windup`, `move_ticks`, `interval`, `effect_ticks`, `stationary_ticks`, `recency_ticks` (and `targets`, `charges`, `move_ticks`, `interval` must be `≥1`, with `interval <= duration_ticks`). Bounds: `fraction`/`prevent_fraction`/`min_charge`/`speed` (`0`–`1`), `targets` (`1`–`6`), `charges` (`1`–`10`), `range`/`land_range`/`radius`/`reply_range` (`0`–`16`), `angle` (`0`–`60`), `windup`/`move_ticks`/`stationary_ticks` (`0`–`100`), `interval`/`effect_ticks` (`0`–`200`), `recency_ticks` (`0`–`1200`), others (`0`–`20`). |
| `runic_races:racial_traits` | `values` (map of finite non-negative numbers) | Engine-level passive modifiers (merged via `max` across held powers). Whole-number keys: `dry_after`, `wet_refresh`, `extra_air`, `night_food`, `food_bonus`, `sense_targets`. Gill pair enforces `0 < wet_refresh <= dry_after <= 1200`. Caps: `dry_after`/`wet_refresh`/`extra_air` (`≤1200`), `night_food` (`≤20`), `food_bonus`/`saturation_bonus`/`sense_range` (`≤8`), `sense_targets` (`≤3`), others (`magic_reduction`, `physical_extra`, `projectile_extra`, `explosion_extra`, `fire_extra`, `fall_reduction`, `forest_speed`, `swim_speed`, `dry_slow`, `stone_knockback`, `cold_attack_slow`, `cold_freeze_extra`, `night_speed`, `sun_extra`, `low_health_knockback`, `sprint_speed` — `≤1.0`). |
| `runic_races:amphibious_breathing` | *(no fields)* | Grants underwater breathing and air refill while allowing normal land breathing (`LivingBreatheEvent`). |
| `runic_races:biome_affinity` | `home_biome_tag`, `speed_bonus` (`0`), `damage_bonus` (`0`), `attack_speed_bonus` (`0`), `armor_bonus` (`0`), `hostile_biome_tag`, `speed_penalty` (`0`), `damage_penalty` (`0`), `check_interval` (`1`–`72000`, default `20`) | Applies biome-conditional `MOVEMENT_SPEED`/`ATTACK_DAMAGE`/`ATTACK_SPEED`/`ARMOR` modifiers with config-derived UUIDs and drives `BIOME_HOME` / `BIOME_HOSTILE` HUD runes. |
| `runic_races:scaling_attribute` | `attribute` (required, non-blank), `day_value` (`0`), `night_value` (`0`), `operation` (`multiply_total`, `multiply_base`, `addition`), `check_interval` (`1`–`72000`, default `20`), `require_sky_exposure` (`false`) | Applies day vs night attribute modifiers with config-derived UUIDs and drives `NIGHT_EMPOWERED` when `!daytime && night_value > 0`. |

## Custom Apoli Entity Conditions

| Condition Type | Fields | Behavior |
|---|---|---|
| `runic_races:has_mana` | `amount` (float) | Checks Iron's Spellbooks mana. Respects `failClosedWhenResourceModMissing` when Iron's is absent. |
| `runic_races:has_stamina` | `amount` (int) | Checks Feather's Mod feathers. Respects `failClosedWhenResourceModMissing` when Feather's is absent. |
| `runic_races:resource_available` | `resource` (`"mana"` or `"stamina"`) | True only when the backing mod is installed and resolved; ignores `failClosedWhenResourceModMissing`. |
| `runic_races:racial_environment` | `predicate` (`"night"`, `"low_light"`, `"wet"`, `"deep_underground"`, `"sunlight"`) | Evaluates Runic Races' shared environment predicates (`night` = cycling natural clock `13000`–`23000`, `low_light` = raw brightness `≤7`, `wet` = in water or rain, `deep_underground` = no sky access & `Y < 48`, `sunlight` = open sky at eyes, empty head slot, clear daytime, sky light `≥14`, no rain/thunder). |

## Custom Apoli Entity Actions

| Action Type | Fields & Defaults | Behavior |
|---|---|---|
| `runic_races:paid_cast` | `resource` (`"mana"` or `"stamina"`), `amount` (`>0`, `≤10000`), `cooldown_resource` (optional), `success_action` (required), `denial_action` (optional) | Transactional server-owned paid cast wrapper. Verifies cooldown readiness and debits atomically before running `success_action`; falls back free only on genuine provider absence and fails closed on present-but-incompatible providers. |
| `runic_races:safe_velocity` | `success_action` (required), `denial_action` (optional) | Server-side movement precondition rejecting passengers, sleepers, spectators, dead, and withdrawn (*Shellfast*) players before running `success_action` (preserves cooldown on denial). |
| `runic_races:checked_place_trap` | `duration_ticks` (`1`–`72000`, default `6000`), `kind` (`"web"` or `"blast"`), `success_action` (optional), `denial_action` (optional) | Success-aware wrapper around dry replaceable trap placement (`mayInteract` + `BlockEvent.EntityPlaceEvent`); runs `success_action` only when placed or debounced `denial_action` when blocked. |
| `runic_races:checked_summon_minion` | `entity` (only `"runic_races:grave_servant"` supported), `count` (codec `1`–`8`, default `1`; runtime capped at `2`), `duration_ticks` (`1`–`72000`, default `1200`), `radius` (`0.5`–`16.0`, default `2.5`), `success_action` (required), `denial_action` (optional) | Collision- and support-preflighted minion spawner; runs `success_action` only when ≥1 servant spawns, preserving cooldown if blocked. |
| `runic_races:consume_mana` | `amount` (float) | Legacy standalone mana deduction (retained for third-party packs; stock powers use `paid_cast`). |
| `runic_races:consume_stamina` | `amount` (int) | Legacy standalone stamina deduction (retained for third-party packs; stock powers use `paid_cast`). |
| `runic_races:clear_effects_by_category` | `category` (`"harmful"`, `"beneficial"`, `"neutral"`, `"all"`; default `"harmful"`) | Removes active status effects matching the given category. |
| `runic_races:cone_breath` | `range` (`6.0`, `0.5`–`16`), `half_angle_degrees` (`25.0`, `1`–`60`), `damage` (`8.0`, `0`–`40`), `fire_seconds` (`5`, `0`–`30`), `element` (`fire`, `frost`, `water`, `earth`, `shock`, `wind`) | Deals line-of-sight physical cone damage to unprotected living targets, applies grouped control riders only after accepted loss, and broadcasts the 16-tick breath VFX torrent within 64 blocks. |
| `runic_races:tremor_ping` | `radius` (`16.0`, `0`–`128`), `duration_ticks` (`40`) | Applies Glowing to hostile threats within `radius` through walls and emits a batched smoke ring. |
| `runic_races:glow_hostiles` | `radius` (`12.0`, `0`–`128`), `duration_ticks` (`200`) | Applies Glowing to hostile threats within `radius` (excludes passive mobs, villagers, allies). |
| `runic_races:afflict_hostiles` | `radius` (`0.0`–`128.0`, default `6.0`; warns `>32.0`), `effects` (`≤16` entries of `{effect, duration_ticks 1–72000 default 100, amplifier 0–255 default 0}`), `set_on_fire_seconds` (`0`–`600`, default `0`), `damage` (`0.0`–`100.0`, default `0.0`), `knockback` (`0.0`–`5.0`, default `0.0`) | Applies damage-before-control, grouped control riders (`TargetPolicy` + `RacialTargetEvent`), fire, and reveal only to hostile threats in line of sight within `radius`. |
| `runic_races:buff_allies` | `radius` (`0.0`–`128.0`, default `8.0`; warns `>32.0`), `effects` (`≤16` entries), `include_self` (`true`), `players_only` (`true`) | Applies buffs in line of sight to the caster and allied entities via `TargetPolicy#support` + `RacialTargetEvent.SUPPORT`. |
| `runic_races:place_trap` | `duration_ticks` (`1`–`72000`, default `6000`), `kind` (`"web"` or `"blast"`) | Places `runic_races:trap_marker` in dry replaceable cells with `mayInteract` + Forge placement checks (retained for third-party packs; stock powers use `checked_place_trap`). |
| `runic_races:summon_minion` | `entity` (only `"runic_races:grave_servant"` supported), `count` (codec `1`–`8`, default `1`; runtime capped at `2`), `duration_ticks` (`1`–`72000`, default `1200`), `radius` (`0.5`–`16.0`, default `2.5`) | Spawns timed collision-validated minions (retained for third-party packs; stock powers use `checked_summon_minion`). |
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
| `runic_races:bog_homes` | `tags/worldgen/biome/bog_homes.json` | Biomes granting Mirecap's Bog-Brewed speed (`swamp`, `mangrove_swamp`, `lush_caves`, `#minecraft:is_jungle`, optional `#forge:is_swamp`). |
| `runic_races:steppe_homes` | `tags/worldgen/biome/steppe_homes.json` | Biomes granting Direfang's Outrider armor and attack speed (`#minecraft:is_savanna`, `#minecraft:is_badlands`, `plains`, `sunflower_plains`). |
| `runic_races:stone_support` | `tags/blocks/stone_support.json` | Blocks granting Mountain One's Bedrock Bearing knockback resistance. |
| `runic_races:quarry_eligible` | `tags/blocks/quarry_eligible.json` | Blocks accelerated by Mountain One's Quarry Rhythm (`#runic_races:stone_support`, vanilla ores). |
| `runic_races:grove_underbrush` | `tags/blocks/grove_underbrush.json` | Blocks whose stuck-in-block slowdown Grove Elf ignores (`minecraft:sweet_berry_bush`). |
| `runic_races:mushroom_nourishment` | `tags/items/mushroom_nourishment.json` | Edible mushroom foods granting Moss One's bonus food and saturation (`mushroom_stew`, `rabbit_stew`, `suspicious_stew`). |
| `runic_races:cold_iron` | `tags/items/cold_iron.json` | Items that trigger Faerie's cosmetic Cold Iron cue (vanilla iron tools, sword, and ingot; replaces substring matching). |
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
- **Persistent NBT Keys:** Player persistent data stores `runic_races:expansion_cooldowns` (1.7.0 J-path ability cooldown debts + Tide Elf drying ticks), `runic_races:legacy_cooldowns` (1.7.6 A-path primary/passive cooldown ledger surviving race switches and relogs), `runic_races:revenant_revival_cd` (Reaper's 30-minute revival timestamp), `runic_races:human_adapt_stacks`, `runic_races:forge_blessing_cd`, and `runic_races:last_synced_race`.
- **Removing the Mod:** Always back up your world before removing a mod that registers custom blocks (`runic_races:trap_marker`), entities (`runic_races:grave_servant`), items (`runic_races:heritage_orb`), and Origins origin data.
