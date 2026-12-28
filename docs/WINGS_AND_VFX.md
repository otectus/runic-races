# Wings, Flight, HUD & VFX

Runic Races pairs articulated racial wings and server-authoritative flight with a family-tinted HUD, State Runes, staged ability VFX, elemental breath torrents, and accessibility controls.

## Racial Wings (10 Winged Races)

All ten winged races share an articulated 64×64 wing model (`WingModel`) featuring cascaded outer tips that lag and whip behind the wing arm based on motion, banking turns while gliding, idle wind buffeting, and automatic hiding while riding, sleeping, or dead.

### Wing Silhouettes and Flap Profiles

Winged races split into **5 powered flappers** (which can glide and beat their wings upward mid-air) and **5 glide-only races** (which glide cleanly like an elytra and can fold mid-air, but rely on terrain height or active abilities for lift).

![Avian Bestial race selector previewing feathered back wings and Wind Burst powers](/screenshots/docs/runic-races/origins-gui-avian-wing-preview.webp "Inspect custom back wings and flying abilities directly in the character screen.")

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
- **Flap Upward:** Press **Flap Wings** (or single-tap **Jump** if **Flap Wings** is unbound). Flaps are validated server-side against your active Runic Races flight child power: you must be alive, not riding, not sleeping, out of water, not withdrawn (*Shellfast*), not wearing a vanilla Elytra, and actively gliding (`isFallFlying`), with a 2-tick server rate limit.
- **Fold Wings (Cancel Glide):** Press **Fold Wings** (or double-tap **Jump** within 4 ticks when **Flap Wings** is unbound). Works for all 10 innate winged races (the 5 glide-only races can fold cleanly without sending any flap input). Foreign flight layers or equipped Elytra never activate Runic Races wing controls, and opening any GUI clears the jump buffer immediately.
- **Feather's Mod Integration:** When Feather's Mod is present and `flight.flapStaminaCost = true`, flapping spends `1` feather (`2` for Wind Wyrm). If exhausted, the flap is refused with a red action-bar warning (`Your wings are too exhausted!`) without burning the flap cooldown.

## The Racial HUD

### Unified Cooldown, Status & State Rune Layout

The **Racial HUD** measures and lays out ability slots, active status lines, and state runes as **one composite overlay** (`RacialHudLayout`), guaranteeing at least 4 scaled pixels of separation across all five screen anchors (`ABOVE_HOTBAR`, `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_RIGHT`), stacking toward screen center, applying `offsetX`/`offsetY` once, and clamping within safe margins (reserving the hotbar/armor/breath band plus optional `hud.safeMargin*` config insets):

- **64×64 Illustrated Icons (Default):** All 70 ability icons ship at 64×64 resolution with custom backgrounds and borders.
- **16×16 Pixel Abilities (Built-in Resource Pack):** Enable **Runic Races: Pixel Abilities** under **Options → Resource Packs** to switch all 70 HUD icons to crisp 16×16 vanilla-style pixel art.
- **Timers, Minimal Mode & Re-Press Hints:** Cooldowns display ceiling seconds (`(ticks + 19) / 20`, so `1..20` ticks reads `1s` and readiness shows only at `0`). Minimal mode (`hud.minimalMode`) keeps the clock-wipe mask and seconds while hiding key hints and names. Active two-stage abilities (*Starbound Thread* anchor, *Shellfast*) display a live re-press key hint even while cooling down.
- **Independent Ready Glow & Sound:** Visual pulse/flash (`hud.readyGlow`) and the family-pitched ready chime (`hud.readySound`) are controlled independently; disabling glow discards pending flashes immediately, and opacity scales every icon, mask, pulse, text, and rune element uniformly.
- **Translated Labels & Expansion Status:** Learning-mode labels (`hud.showNames`) use translated power and flap names. For stateful races (and any player receiving an allied *Dawnward* ward), a short status line renders cleanly below the slots.

### State Runes (All 12 Flags)

When passive racial conditions activate, 12×12 framed **State Runes** render cleanly outside the cooldown block inside the unified layout. Each flag renders a custom 16×16 pixel-art thematic motif (`textures/gui/rune/<flag_name>.png`) tinted with its semantic color. When a rune first turns on, its race-specific label briefly fades in (`ambient.stateRunePulse`).

| Flag | Motif (`textures/gui/rune/`) | Color | Meaning / Trigger |
|---|---|---|---|
| `BIOME_HOME` | House (`biome_home.png`) | Green | Standing in your race's favored biome tag. |
| `BIOME_HOSTILE` | Crossed `X` (`biome_hostile.png`) | Red-Orange | Standing in a hostile biome tag. |
| `NIGHT_EMPOWERED` | Crescent moon & stars (`night_empowered.png`) | Purple | Nighttime attribute boost active (`Dark Elf`, `Wraith`). |
| `TIGHT_SPACE` | Closing brackets (`tight_space.png`) | Slate | Claustrophobia active (`Sky One`, `Wind Wyrm` covered from sky; `Direfang` deep underground below Y=48 without sky). |
| `SUNLIGHT_BURNING` | Sun with rays (`sunlight_burning.png`) | Gold | Direct sunlight penalty/burn active without helmet or shade (`Zombie`, `Deep One`, `Dark Elf`, `Skeleton`, `Wraith`, `Reaper`). *(See also `OPEN_SKY` for `Gloomskulk`, and the HUD status line for `Nightborn`.)* |
| `FIRE_VULNERABLE` | Flame (`fire_vulnerable.png`) | Orange | On fire while playing a fire-vulnerable race (`Dryad`, `Arachnid`, `Nymph`, `Ice Drake`, `Ice Elf`, `Frost One`, `Moss One`, `Sea Serpen`, `Mirecap`). |
| `ADAPTATION_ACTIVE` | Diamond + stack count (`adaptation_active.png`) | Gold + Count | Primian Adaptation stacks active (displays `1`–`5` stack count). |
| `OPEN_SKY` | Horizon arc & rising arrow (`open_sky.png`) | Sky Blue | Race-specific sky exposure (`Volt Drake`: open sky, storm strength restored; `Gloomskulk`: direct sunlight `+20%` damage penalty). |
| `SUBMERGED_WEAK` | Wave lines (`submerged_weak.png`) | Aqua | Race-specific water/wet penalty (`Feline`, `Fire Drake`, `Demon` submerged damage; `Volt Drake` submerged eyes; `Forge One` stone-heavy water slowdown; `Ashmaw` wet/rain attack-speed & cold/drown penalty). |
| `DRY_SLUGGISH` | Cracked ground (`dry_sluggish.png`) | Sand | Out-of-water sluggishness active (`Sea Serpen` eyes above water). *(`Tide Elf` displays `Dry gills` on the HUD status line.)* |
| `RAVENOUS` | Fanged maw (`ravenous.png`) | Amber | Food level below 6 (`Canine`, `Direfang`). |
| `COLD_IRON_GRIP` | Ingot with sear sparks (`cold_iron_grip.png`) | Silver | Holding a `#runic_races:cold_iron` item (`Faerie` — cosmetic warning cue). |

## Staged VFX, Breath Torrents & Screen Cues

- **Signature Presentations:** Every race's signature active triggers layered custom sounds (`30` sound events, including `wailer.cry`) and staged particle geometry (`POINT`, `RING`, `RING_IN`, `RING_ORBIT`, `HELIX`, `DOME`, `LINE`, `SPOKES`, `CONE`, `BURST_UP`), using 18 custom particle types (`rune_glyph`, `soul_wisp`, `fae_sparkle`, `ember_scale`, `frost_mote`, `venom_drip`, `web_strand`, `leaf_petal`, `feather_down`, `shadow_wisp`, `foxfire`, `arcane_glint`, `bone_chip`, `mirror_shard`, `moon_sliver`, `rock_chip`, `pollen_mote`, `gale_streak`).
- **Draconic Breath Torrents:** All six breath powers broadcast a snapshot to players within 64 blocks. Clients render a 16-tick directional torrent (capped at 12 concurrent streams / 192 particles per tick) clipped cleanly against solid walls.
- **Screen Cues & FOV Kick:** Signature moments and critical states drive radial vignettes, frost rime, animated heat haze, wind speed streaks, brief camera shake, and subtle FOV kicks (clamped to `±6%`).
- **Client Ambience & Glide Trails:** Most races emit subtle client-only ambience (such as *Deep One* chest chimes, *Canine* wounded-mob scent trails, *Kitsune* night foxfire tails, *Ashmaw* rain steam, or *Gloomskulk* shadow wisps), and winged races leave wingtip trails and landing dust puffs while gliding.

## Performance & Accessibility Settings

- **Server (`runic_races-server.toml` `[vfx]`):** `breathParticleDensity` (`0.0`–`2.0`, default `1.0`) and `signatureParticleDensity` (`0.0`–`2.0`, default `1.0`) let servers scale or disable server-broadcast VFX.
- **Client (`runic_races-client.toml`):**
  - Disable `wings.enabled` if wings clash with cosmetic backpieces, `wings.showOnOtherPlayers` for busy servers, `wings.reducedMotion` to stop flutter/sway, or `wings.glideTrails` to hide wingtip particles.
  - Set `effects.cameraShake = false`, `effects.fovEffects = false`, `effects.heavyEffects = false`, `effects.simpleCues = true` (restrained flat edge indicators instead of textured radial/haze overlays or full-screen flashes), or lower `effects.screenCueIntensity` (`0.0` suppresses camera motion, FOV kick, flashes, and heavy flourishes) for motion sensitivity or low distraction.
  - Adjust `[hud]` options (`enabled`, `anchor`, `offsetX`, `offsetY`, `safeMarginTop`/`Bottom`/`Left`/`Right`, `scale`, `opacity`, `minimalMode`, `showNames`, `readyGlow`, `readySound`) and `[ambient]` (`stateParticles`, `particleDensity`).
  - Low-end performance safeguards: delayed presentation beats are bounded (`64`/owner, `2048` global), Canine scent tracks at most `4` nearest wounded targets (`6` segments each) without retaining entity references, Deep One Gleam Sense finds the nearest chest without allocating a list, and setting `ambient.particleDensity = 0` skips ambience emissions cleanly while keeping lifecycle resets active.

See [Configuration](CONFIGURATION.md) for every option, default, and range.
