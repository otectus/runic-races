# Configuration

Runic Races uses three Forge TOML configuration files. All defaults are tuned for balanced out-of-the-box play.

## Config Files and Reload Behavior

| Config Type | File Path | Scope | When Edits Take Effect |
|---|---|---|---|
| **Common** | `config/runic_races/runic_races-common.toml` | Mod startup & built-in datapack flag | `debugLogging`: immediately; `disableDefaultOriginLayer`: read at world datapack discovery (`AddPackFindersEvent`)—quit to title and rejoin (or restart the dedicated server), and on existing worlds also toggle with `/datapack disable "runic_races_clean_two_layer"`. |
| **Server** | `saves/<world>/serverconfig/runic_races/runic_races-server.toml` (singleplayer)<br>`<level-name>/serverconfig/runic_races/runic_races-server.toml` (dedicated server) | Per-world gameplay, integrations, VFX, and network | Reloads live while the world runs. Integration toggle changes and `smallRaceJumpCompensation` automatically re-sync online players. |
| **Client** | `config/runic_races/runic_races-client.toml` | Local HUD, wings, ambience, and screen cues | Immediately on physical clients. |

> **Pack Maker Tip (`defaultconfigs/`):** To apply the same server configuration to every newly created world in a modpack, place your configured `runic_races-server.toml` at `<instance>/defaultconfigs/runic_races/runic_races-server.toml`.

---

## Common Config (`runic_races-common.toml`)

### `[general]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `debugLogging` | Boolean | `false` | Enables verbose debug logging for racial power application, Pehkui scaling, flaps, and event triggers. |

### `[origins]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `disableDefaultOriginLayer` | Boolean | `true` | When `true`, forces the built-in `runic_races_clean_two_layer` datapack on so the vanilla `origins:origin` layer is disabled and players see only Heritage → Race. Set `false` to let other Origins add-ons using `origins:origin` appear alongside Runic Races. |

---

## Server Config (`runic_races-server.toml`)

### `[combat]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `racialPvpControl` | Boolean | `false` | Allows racial crowd-control effects (*Hornrush*, *Patient Ambush*, *Dominion Roar*, *Keening Cry*, Valen's sprint shove, trap control, hostile AoE debuffs, and breath control riders) to affect legal PvP player targets. Player effect durations are halved with a shared 3-second (`60`-tick) reapplication guard; bosses (`#runic_races:racial_control_resistant`) always resist control. |

### `[integration]`

Each toggle controls an optional mod integration when that mod is installed. Disabling an integration while a world runs cleanly removes its owned modifiers/scales/slots from online players.

| Key | Type | Default | Effect |
|---|---|---|---|
| `arsNouveau` | Boolean | `true` | Enables per-race Ars Nouveau max mana and spell cost multipliers. |
| `ironsSpellbooks` | Boolean | `true` | Enables per-race Iron's Spellbooks spell damage multipliers. |
| `curios` | Boolean | `true` | Enables family bonus Curios accessory slots (Necklace, Belt, Ring, Charm). |
| `apotheosis` | Boolean | `true` | Enables per-race `generic.luck` modifiers. |
| `apotheosisAdditivePassiveLuck` | Boolean | `false` | Opt-in legacy additive mode: when `true`, re-enables the older Apotheosis luck deltas on top of the passive `+1` Luck already granted by *Primian* (`+1.0`), *Runic One* (`+0.5`), *Changeling* (`-0.5`), and *Goldtooth* (`+1.0`). When `false` (default), those four races keep a single `+1` racial Luck baseline. |
| `pehkui` | Boolean | `true` | Enables per-race Pehkui height/body scaling. |
| `feathers` | Boolean | `true` | Enables racial `MAX_FEATHERS` pools (`12`–`28` vs `20` baseline). |

### `[movement]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `smallRaceJumpCompensation` | Boolean | `true` | Raises Pehkui `jump_height` for shrunken `race_scale` races below `1.0` (original Dwarves, Goblinoids, Sprite, Faerie, etc.) so their jump still peaks at vanilla's 1.25 blocks (`1.22×` at `0.70`, `1.56×` at `0.45`) while Pehkui's `scaledMotion` is enabled. Setting `false` uses Pehkui's native motion-scaled jump (`~0.88` blocks for a 0.70 dwarf). Fall-distance compensation stays active regardless. |

### `[resourceGating]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `failClosedWhenResourceModMissing` | Boolean | `true` | Controls raw `runic_races:has_mana` / `has_stamina` conditions when Iron's Spellbooks or Feather's Mod is absent or fails reflection. `true` = raw checks return `false` (`0` resource); `false` = raw checks return `true` (infinite/free). Shipped paid primaries use transactional `runic_races:paid_cast`, which falls back to cooldown-only on genuine absence and fails closed if a present provider is API-incompatible. |

### `[notifications]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `enabled` | Boolean | `true` | Master switch for action-bar start/stop banners on harmful racial states (sunlight burn, tight space, fire, submerged, ravenous, cold iron). State Runes still render when `false`. |
| `chatMirror` | Boolean | `false` | Mirrors race-state notifications into the chat log for accessibility and easier reading in combat. |
| `learningMode` | Boolean | `false` | Also sends action-bar banners for normally rune-only informational states (home/hostile biome, night empowered, adaptation) and one-time explanatory hints. |

### `[flight]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `flapStaminaCost` | Boolean | `true` | When Feather's Mod is installed, charges `1` feather per wing flap (`2` for Wind Wyrm). Exhausted wings refuse to flap with a red banner without spending cooldown. |

### `[vfx]`

| Key | Type | Default | Range | Effect |
|---|---|---|---|---|
| `breathParticleDensity` | Double | `1.0` | `0.0` – `2.0` | Multiplier for draconic breath torrents and breath impact particles (`0.0` disables; `<0.5` skips secondary particles). |
| `signatureParticleDensity` | Double | `1.0` | `0.0` – `2.0` | Multiplier for server-broadcast signature particles (`0.0` disables; shaped bursts keep a small readable floor above `0`). |

### `[network]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `cooldownDeltaSync` | Boolean | `true` | Sends `runic_races:cooldown_decay` updates as compact delta packets (`S2CPowerDataPacket`) instead of full Apoli power-container syncs on every decay step. Turn `false` to restore full container syncs if a modpack compatibility issue arises. |
| `batchedParticles` | Boolean | `true` | Sends shaped particle bursts as a single `S2CParticleBatchPacket` per nearby player within 32 blocks instead of one vanilla particle packet per point. Turn `false` to send vanilla packets individually. |

---

## Client Config (`runic_races-client.toml`)

### `[hud]`

| Key | Type | Default | Range / Values | Effect |
|---|---|---|---|---|
| `enabled` | Boolean | `true` | `true` / `false` | Master switch for both the Racial Cooldown HUD and State Rune overlay. |
| `anchor` | Enum | `ABOVE_HOTBAR` | `ABOVE_HOTBAR`, `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_RIGHT` | Screen corner or hotbar anchor for the HUD overlays. |
| `offsetX` | Integer | `0` | `-400` – `400` | Horizontal pixel offset applied once to the unified HUD composite. |
| `offsetY` | Integer | `0` | `-400` – `400` | Vertical pixel offset applied once to the unified HUD composite. |
| `safeMarginTop` | Integer | `0` | `0` – `200` | Extra safe viewport margin (px) along the top edge to clear mod HUD bars. |
| `safeMarginBottom` | Integer | `0` | `0` – `200` | Extra safe viewport margin (px) along the bottom edge to clear mod HUD bars. |
| `safeMarginLeft` | Integer | `0` | `0` – `200` | Extra safe viewport margin (px) along the left edge to clear mod HUD bars. |
| `safeMarginRight` | Integer | `0` | `0` – `200` | Extra safe viewport margin (px) along the right edge to clear mod HUD bars. |
| `scale` | Double | `1.0` | `0.5` – `3.0` | Uniform scale multiplier for the unified cooldown/status/rune HUD. |
| `opacity` | Double | `1.0` | `0.0` – `1.0` | Opacity multiplier applied across icons, frames, clock-wipe mask, pulses, text, and state runes (`0.0` = hidden, `1.0` = solid). |
| `minimalMode` | Boolean | `false` | `true` / `false` | Hides keybind hints and ability names while keeping the cooldown clock-wipe mask and ceiling seconds remaining. |
| `showNames` | Boolean | `false` | `true` / `false` | Shows translated ability names beneath each icon (ignored when `minimalMode = true`). |
| `readyGlow` | Boolean | `true` | `true` / `false` | Pulses ready ability frames and draws a brief white flash on genuine cooldown→ready transitions (visual only). |
| `readySound` | Boolean | `true` | `true` / `false` | Plays the family-pitched ready chime (`0.6` volume) on genuine cooldown→ready transitions, independent of `readyGlow`. Existing configs upgrading from `readyGlow = false` migrate to `readySound = false` automatically. |

### `[ambient]`

| Key | Type | Default | Range | Effect |
|---|---|---|---|---|
| `stateParticles` | Boolean | `true` | `true` / `false` | Enables client-side ambient particles and cues tied to your race identity. |
| `screenCues` | Boolean | `true` | `true` / `false` | Renders fullscreen overlays (radial vignettes, frost rime, heat haze, speed streaks). |
| `stateRunePulse` | Boolean | `true` | `true` / `false` | Pulses newly lit State Runes and fades in their tooltip label above the row. |
| `particleDensity` | Double | `1.0` | `0.0` – `2.0` | Density multiplier for client ambient particles and wing glide trails (`0.0` disables). |

### `[wings]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `enabled` | Boolean | `true` | Renders racial wings on your player model. Disable if wings conflict with modded capes or back cosmetics. |
| `showOnOtherPlayers` | Boolean | `true` | Renders other players' wings in multiplayer. Disable to save rendering cost on crowded servers. |
| `reducedMotion` | Boolean | `false` | Disables wind buffeting, idle flutter, and walk sway while keeping pose transitions (fold, glide, flap). |
| `glideTrails` | Boolean | `true` | Spawns wingtip particle trails while gliding and dust puffs on hard landings. |

### `[effects]`

| Key | Type | Default | Range | Effect |
|---|---|---|---|---|
| `cameraShake` | Boolean | `true` | `true` / `false` | Allows signature impacts and landings to shake the camera. |
| `screenCueIntensity` | Double | `1.0` | `0.0` – `1.0` | Scales screen-overlay opacity, camera shake amplitude, and FOV kick intensity (`0.0` = off). |
| `heavyEffects` | Boolean | `true` | `true` / `false` | Renders extra client particle spirals on mythic cues (*Nine Lives*, *Reaper Revival*) and full breath detail. |
| `simpleCues` | Boolean | `false` | `true` / `false` | Draws restrained flat edge indicators instead of textured radial vignettes, rime, wobbling heat haze, or full-screen bursts for low distraction. |
| `fovEffects` | Boolean | `true` | `true` / `false` | Enables dynamic FOV nudges (breath push-out, impact punch-in), clamped to `±6%`. |
