# Wings, Flight, HUD & VFX

Runic Races pairs articulated racial wings and server-authoritative flight with a family-tinted HUD, State Runes, staged ability VFX, elemental breath torrents, and accessibility controls.

## Racial Wings (10 Winged Races)

All ten winged races share an articulated 64×64 wing model (`WingModel`) featuring cascaded outer tips that lag and whip behind the wing arm based on motion, banking turns while gliding, idle wind buffeting, and automatic hiding while riding, sleeping, or dead.

### Wing Silhouettes and Flap Profiles

Winged races split into **5 powered flappers** (which can glide and beat their wings upward mid-air) and **5 glide-only races** (which glide cleanly like an elytra and can fold mid-air, but rely on terrain height or active abilities for lift).

![Avian Faeborne race selector previewing feathered back wings and Wind Updraft powers](/screenshots/docs/runic-races/origins-gui-avian-wing-preview.webp "Inspect custom back wings and flying abilities directly in the character screen.")

| Race | Silhouette | Texture / Visual Style | Wing Scale | Powered Flap | Flap Lift (`+Y`) | Flap Cooldown | Feather Cost |
|---|---|---|---|---|---|---|---|
| **Sprite** | Gossamer (emissive translucent) | Jewel tones, branching veins, bright edges (`pixie_wings.png`) | `0.50` | Yes | `+0.30` | `1.5s` (`30t`) | `1` |
| **Faerie** | Gossamer (emissive translucent) | Jewel tones, branching veins, bright edges (`faerie_wings.png`) | `0.60` | Yes | `+0.32` | `1.5s` (`30t`) | `1` |
| **Zephyr** | Gossamer (emissive translucent) | Pale teal open wind ribbons (`zephyr_wings.png`) | `0.72` | Yes | `+0.30` | `2.0s` (`40t`) | `1` |
| **Avian** | Feathered | Banded brown/gold flight feathers and coverts (`avian_wings.png`) | `0.95` | Yes | `+0.45` | `1.75s` (`35t`) | `1` |
| **Wind Wyrm** | Membrane | Olive/green draconic membranes with ribs (`wyvern_wings.png`) | `1.00` | Yes | `+0.70` | `2.5s` (`50t`) | `2` |
| **Wyvernkin** | Membrane | Lean hooked olive/green membranes (`wyvernkin_wings.png`) | `1.08` | Glide-only | — | — | — |
| **Volt Drake** | Membrane | Purple-gray membranes with lightning veins (`volt_drake_wings.png`) | `1.30` | Glide-only | — | — | — |
| **Ice Drake** | Membrane | Blue membranes with pale frost markings (`ice_drake_wings.png`) | `1.35` | Glide-only | — | — | — |
| **Fire Drake** | Membrane | Charcoal/red membranes with orange fissures (`fire_drake_wings.png`) | `1.40` | Glide-only | — | — | — |
| **Terra Drake** | Membrane | Stone/earth layers with moss accents (`terra_drake_wings.png`) | `1.50` | Glide-only | — | — | — |

> **Sea Serpen** and **Scaleheir** are wingless Draconic lineages and do not render wings or glide.

### Flight Controls and Stamina

![Avian character gliding high over woodland plains with outstretched feathered wings](/screenshots/docs/runic-races/avian-race-wing-flight.webp "Toggle authentic race wings and aerial gliding in third-person exploration.")

- **Start Gliding:** Press **Jump** while airborne (same trigger as a vanilla elytra).
- **Flap Upward:** Press **Flap Wings** (or single-tap **Jump** if **Flap Wings** is unbound). Flaps are validated server-side: you must be alive, not riding, out of water, and actively gliding (`isFallFlying`), with a 2-tick server rate limit.
- **Fold Wings (Cancel Glide):** Press **Fold Wings** (or double-tap **Jump** within 4 ticks when **Flap Wings** is unbound). Works for all 10 winged races.
- **Feather's Mod Integration:** When Feather's Mod is present and `flight.flapStaminaCost = true`, flapping spends `1` feather (`2` for Wind Wyrm). If exhausted, the flap is refused with a red action-bar warning (`Your wings are too exhausted!`) without burning the flap cooldown.

## The Racial HUD

### Cooldown Overlay and Artwork

The **Racial Cooldown HUD** displays each race's active slot (plus Flap slots for flappers and *Nine Lives* for Feline) framed in the race's **Family Accent** color:

- **64×64 Illustrated Icons (Default):** All 70 ability icons ship at 64×64 resolution with custom backgrounds and borders.
- **16×16 Pixel Abilities (Built-in Resource Pack):** Enable **Runic Races: Pixel Abilities** under **Options → Resource Packs** to switch all 70 HUD icons to crisp 16×16 vanilla-style pixel art.
- **Key Hints & States:** Ready abilities pulse softly (pitch-tuned per family on cooldown→ready transition) and display your bound key name (e.g., `G` or `SPACE`). Pressing your Primary Active while on cooldown flashes the slot red.
- **1.7.0 Expansion State Line:** For the 17 races with stateful abilities (e.g., *Anchor · press to recall*, *Shellfast · press to exit*, *Pursuit target*, *Ward capacity*, *Quarry breaks*, *Recovery field*), a short status line renders right below the icon slot.

### State Runes (All 12 Flags)

When passive racial conditions activate, 12×12 framed **State Runes** appear above the cooldown HUD. When a rune first turns on, its label briefly fades in above the row (`hud` / `ambient.stateRunePulse`).

| Flag | Glyph | Color | Meaning / Trigger |
|---|---|---|---|
| `BIOME_HOME` | `H` | Green | Standing in your race's favored biome tag. |
| `BIOME_HOSTILE` | `X` | Red-Orange | Standing in a hostile biome tag. |
| `NIGHT_EMPOWERED` | `N` | Purple | Nighttime attribute boost active (e.g., Dark Elf, Wraith). |
| `TIGHT_SPACE` | `C` | Slate | Claustrophobia active (`Sky One`, `Wind Wyrm` covered from sky; `Direfang` deep underground). |
| `SUNLIGHT_BURNING` | `S` | Gold | Direct sunlight penalty/burn active without helmet or shade. |
| `FIRE_VULNERABLE` | `F` | Orange | On fire while playing a fire-vulnerable race (`Dryad`, `Arachnid`, `Nymph`, `Ice Drake`, `Frost One`, `Sea Serpen`, `Mirecap`). |
| `ADAPTATION_ACTIVE` | `A` | Gold + Count | Primian Adaptation stacks active (displays `1`–`5` stack count). |
| `OPEN_SKY` | `O` | Sky Blue | Open sky flag (`Volt Drake` storm exposure; `Gloomskulk` direct sun exposure). |
| `SUBMERGED_WEAK` | `W` | Aqua | Submerged/wet penalty active (`Feline`, `Volt Drake`, `Iron One`, `Sky One`, `Ashmaw`). |
| `DRY_SLUGGISH` | `D` | Sand | Out-of-water sluggishness active (`Sea Serpen` eyes above water). |
| `RAVENOUS` | `V` | Amber | Food level below 6 (`Canine`, `Direfang`). |
| `COLD_IRON_GRIP` | `I` | Silver | Holding an iron item in main hand or offhand (`Faerie`). |

## Staged VFX, Breath Torrents & Screen Cues

- **Signature Presentations:** Every race's signature active triggers layered custom sounds (`30` sound events, including `wailer.cry`) and staged particle geometry (`POINT`, `RING`, `RING_IN`, `RING_ORBIT`, `HELIX`, `DOME`, `LINE`, `SPOKES`, `CONE`, `BURST_UP`), using 18 custom particle types (`rune_glyph`, `soul_wisp`, `fae_sparkle`, `ember_scale`, `frost_mote`, `venom_drip`, `web_strand`, `leaf_petal`, `feather_down`, `shadow_wisp`, `foxfire`, `arcane_glint`, `bone_chip`, `mirror_shard`, `moon_sliver`, `rock_chip`, `pollen_mote`, `gale_streak`).
- **Draconic Breath Torrents:** All six breath powers broadcast a snapshot to players within 64 blocks. Clients render a 16-tick directional torrent (capped at 12 concurrent streams / 192 particles per tick) clipped cleanly against solid walls.
- **Screen Cues & FOV Kick:** Signature moments and critical states drive radial vignettes, frost rime, animated heat haze, wind speed streaks, brief camera shake, and subtle FOV kicks (clamped to `±6%`).
- **Client Ambience & Glide Trails:** Most races emit subtle client-only ambience (such as *Deep One* chest chimes, *Canine* wounded-mob scent trails, *Kitsune* night foxfire tails, *Ashmaw* rain steam, or *Gloomskulk* shadow wisps), and winged races leave wingtip trails and landing dust puffs while gliding.

## Performance & Accessibility Settings

- **Server (`runic_races-server.toml` `[vfx]`):** `breathParticleDensity` (`0.0`–`2.0`, default `1.0`) and `signatureParticleDensity` (`0.0`–`2.0`, default `1.0`) let servers scale or disable server-broadcast VFX.
- **Client (`runic_races-client.toml`):**
  - Disable `wings.enabled` if wings clash with cosmetic backpieces, `wings.showOnOtherPlayers` for busy servers, `wings.reducedMotion` to stop flutter/sway, or `wings.glideTrails` to hide wingtip particles.
  - Set `effects.cameraShake = false`, `effects.fovEffects = false`, `effects.heavyEffects = false`, `effects.simpleCues = true` (flat color bars instead of textured radial/haze overlays), or lower `effects.screenCueIntensity` (`0.0`–`1.0`) for motion sensitivity or low distraction.
  - Adjust `[hud]` options (`enabled`, `anchor`, `offsetX`, `offsetY`, `scale`, `opacity`, `minimalMode`, `showNames`, `readyGlow`) and `[ambient]` (`stateParticles`, `particleDensity`).

See [Configuration](CONFIGURATION.md) for every option, default, and range.
