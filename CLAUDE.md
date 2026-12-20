# Runic Races — Forge 1.20.1 Mod

## Quick Reference
- **Mod ID**: `runic_races`
- **Package**: `com.otectus.runic_races`
- **Version**: 1.7.6
- **MC**: 1.20.1 | **Forge**: 47.2.0 | **Java**: 17
- **Mappings**: Official

## Build
- `./gradlew build` — full build
- `./gradlew compileJava` — compile-only
- `./gradlew test` — run JUnit tests

## Project Structure
- `action/` — Origins entity/bientity actions
- `client/` — client-side rendering/UI
- `command/` — in-game commands
- `condition/` — Origins conditions
- `config/` — mod configuration
- `event/` — Forge event handlers
- `integration/` — optional mod integrations (reflection + ModList guards)
  - `ars/`, `irons/`, `apotheosis/`, `curios/`, `pehkui/`, `feathers/`
- `network/` — packet handling
- `power/` — Origins power definitions
- `registry/` — DeferredRegister registrations
- `util/` — utility classes
- `Dependencies/` — local dependency JARs

## Key Dependencies
- **Origins Forge** 1.10.0+ (required, local JAR)
- **Apoli/Calio** (required, bundled via Origins)
- **Ars Nouveau** (optional), **Iron's Spellbooks** (optional)
- **Curios** (optional), **Apotheosis** (optional), **Pehkui** (optional)
- **Feathers** (optional)

## Conventions
- Registration: DeferredRegister on MOD bus
- Origins add-on: **64 races across 9 families** (`human, elven, dwarven, bestial, faeborne, undead, draconic, orcish, goblinoid`)
- Each race has exactly **3 powers**: one active (cooldown-gated), one passive positive, one weakness
- Per-race metadata (`scale`/Pehkui height, `maxFeathers`, `luckBonus`, Curios slots) lives in `race/RaceRegistry.java`; integrations read it via `RaceHelper`/`RaceRegistry` (no per-race code)
- Two-layer selection: pick a `family_*` origin (layer `family`), then a race (layer `race`, gated by family).
  RunicClasses adds `runicclasses:class` at order 20 above both; nothing here calls it
- Heritage Orb (`item/HeritageOrbItem`, 1.7.3): clears only the family and race layers, never a later layer
- All optional mod compat uses `ModList.isLoaded()` guards with reflection-based loading
- Dependencies via local JARs in `Dependencies/` (compileOnly, gitignored — download yourself)
- License: All Rights Reserved

## Race data authoring (`tools/`)
The 73 origins, 192 power JSONs, 2 origin layers, the 64 icon textures, and `en_us.json`
are emitted by static generator scripts (NOT wired into Gradle — the committed JSON is
hand-written-equivalent and authoritative):
- `tools/generate_races.py` — origins/powers/layers + `tools/race_lang.json`; its `PRESENT_SIG`
  map swaps banner/sound/particle actions for `signature_presentation` on converted actives; `--check` is bidirectional (rejects stray files)
- `tools/validate_races.py` — comprehensive offline/JAR validator (`--strict`, `--self-test`, `--jar`), works under `python3 -OB`
- `tools/audit_release.py` — release JAR & manifest/refmap/duplicate-entry auditor writing `build/release-audit.json`
- `tools/generate_icons.py` — read-only `--check` for the 37 original portraits (protects `heritage_orb.png`); `--import-originals` preflights external masters
- `tools/generate_expansion_art.py` — sole writer of the 27 expansion/heritage portraits+models and 10 heritage ability icon pairs (64px + 16px)
- `tools/generate_ability_icons.py` — exports the 60 painted masters in `tools/art/ability/` as 64×64 HUD icons and builds the optional 16×16 Pixel Abilities pack
- `tools/build_lang.py` — strict duplicate-key & overlap-checked merge of `ui_lang.json` + `race_lang.json` into `en_us.json`
- `tools/generate_wings.py` — sole writer of all 10 64×64 articulated wing sheets from the base art
  (`pixie_wings_base.png`, `wyvern_wings_base.png`, `drake_wings.png` are the hand-made sources)
- `tools/generate_particles.py` — emits the custom particle sprite frames (`textures/particle/`)
- `tools/generate_overlays.py` — screen-cue overlay textures (`textures/gui/overlay/`)
- `tools/generate_state_runes.py` — one 16×16 rune glyph per `RaceStateFlags` (`textures/gui/rune/`);
  `StaleAssetTest` enforces exact flag↔texture parity (bits 6/7 retired — never re-add a flag
  without a server-side setter and a rune)
Resource-id rule: cooldown resources are `runic_races:<race>/<powerFile>_cooldown_timer` and
must match exactly in JSON and any Java that reads them (`FlightConfig`, `AbilityIconRegistry`,
`RacialEventHandler`).
Decay steps use `runic_races:cooldown_decay` (`resource`/`change` fields, like `origins:change_resource`;
`network/CooldownSync` sends the changed value instead of the whole power container);
activation keeps `origins:change_resource` so a cast still fully syncs.

## Server transport, ownership & state (1.7.2–1.7.6)
- Identity transitions: `AbilityService.reconcileIdentity(ServerPlayer)` is the single authoritative
  server-thread transition path for all 64 races; clears casts, owned wards, queued beats, reveals,
  trails, pending mining buckets, Reaper/Valen state, and situational modifiers atomically.
- Durable cooldowns: J-path persists under `runic_races:expansion_cooldowns`; A-path persists under
  `runic_races:legacy_cooldowns` (`ability/LegacyCooldownLedger`). Both pause offline and tick online.
- Pure Apoli-free helpers for JUnit coverage: `ability/TuningValidation`, `power/PowerModifierUuids`,
  and `client/RacialHudLayout`.
- BeatQueue ceilings (1.7.6): 64 beats per owner, 2,048 globally, coalescing duplicate low-priority
  cosmetics before dropping (`RRMetrics.Counter.BEATS_DROPPED`); cleared on datapack reload.
- Race-state flags: power-driven flags go through `RaceStateTracker.setContribution` (per-power
  source, OR-aggregated in `FlagAggregate`); single-writer flags use `setFlag`. One packet per
  player per tick; notifications fire from the net change.
- Per-point particle loops use `presentation/ParticleBatch` (one packet per nearby player, same
  32-block per-point visibility); single `sendParticles` bursts stay vanilla.
- Protocol 5 appended `S2CPowerDataPacket` and `S2CParticleBatchPacket`; `network.*` server
  config toggles fall back to the old transport. `CooldownSync` splits overlarge batches to
  `MAX_ENTRIES` (64). `/runicraces diagnostics` shows all counters and per-player map sizes.
- Integrations: adapters preflight reflected APIs before mutating registries, isolate `LinkageError`
  without catching fatal JVM errors, and support per-adapter retries (`IntegrationManager.syncSingleAdapter`).
  `ShellCasting` fails Chelon's *Shellfast* closed if a present spell mod cannot enforce suspension.
  `ApotheosisIntegration` defaults to `0.0` optional delta on the 4 passive-Luck races unless
  `integration.apotheosisAdditivePassiveLuck = true`. `IronsSpellsIntegration` avoids double-scaling
  generic `magic`/`indirectMagic` spells on races with `magic_bonus`.
- Paid casts & action wrappers (1.7.6): `runic_races:paid_cast` (transactional debit),
  `runic_races:safe_velocity`, `runic_races:checked_place_trap`, `runic_races:checked_summon_minion`,
  plus `"sunlight"` predicate on `runic_races:racial_environment` and `#runic_races:cold_iron` tag.
- Pehkui physics (1.7.3): `race_scale` → BASE (original roster), `race_body_size` → WIDTH/HEIGHT (1.7.0
  races), `race_jump` → JUMP_HEIGHT (launch compensation from `ScaleCompensation.jumpMultiplier`, solved on
  the discrete jump integration; server toggle `movement.smallRaceJumpCompensation`), plus a FALLING modifier
  cancelling the shrink's `1/scale` (priority 1024, ahead of Pehkui's motion divisor, so it is exactly 1). All
  synced by Pehkui; the compensation follows the applied `race_scale` (deferred resizes) and each side applies it
  only while its own Pehkui `scaledMotion` is on. Never touch jump velocity in `LivingJumpEvent`: it also fires
  on the server (`handleMovePlayer` calls `jumpFromGround` when a client leaves the ground), and a server-side
  change plus `hurtMarked` re-launches the client mid-air — the 1.7.2 two-block-jump bug.

## Custom particles & sounds
- `registry/ModParticles.java` — 18 identity particles (`rune_glyph`, `soul_wisp`, `fae_sparkle`,
  `ember_scale`, `frost_mote`, `venom_drip`, `web_strand`, `leaf_petal`, `feather_down`,
  `shadow_wisp`, `foxfire`, `arcane_glint`, `bone_chip`, `mirror_shard`, `moon_sliver`,
  `rock_chip`, `pollen_mote`, `gale_streak`); behaviors in
  `client/particle/RunicParticle` (registration common-side; providers client-only; physical
  matter — DRIP/LEAF/SHADE/CHIP/SHARD — is world-lit, magic is emissive; FOXFIRE flickers
  and flares before dying, STREAK is a fast short-lived dash)
- `registry/ModSounds.java` + `assets/runic_races/sounds.json` — 30 sound events that
  curate vanilla `.ogg`s via `"type": "event"`; bespoke audio can drop in without code changes.
  Every event needs a `subtitles.runic_races.*` key in `en_us.json` (`ParticleAssetTest` enforces)
- `SignatureEntry` Sfx/Vfx specs hold `Supplier`s so DeferredRegister objects can be referenced
  before registration resolves

## Signature presentation (every active)
- Legacy actives route through `SignatureRegistry` (JSON has one
  `runic_races:signature_presentation` action; the recipe — layered sounds, shaped particles,
  banner, screen cue — lives in Java). Keep the family grammar: Human snap / Elven rise-implode /
  Dwarven ground-burst / Bestial lunge / Faeborne swirl-pop / Undead sink-drain / Draconic exhale.
- **Staging**: Sfx/Vfx specs take `.delayed(n)` withers (anticipation → impact → settle;
  clamp [1,100], Human family ≤10 ticks total). Delayed beats run via
  `presentation/PresentationScheduler` (BeatQueue core, unit-tested) and track the caster's
  LIVE position/look — a blink's settle-beat lands at the destination. Banner + screen cue
  always fire at t=0. Every entry needs ≥1 zero-delay spec (`SignatureTierTest` enforces,
  along with the Minor ≤20 / Major 30–60 / Mythic ≥80 per-entry particle-sum bands —
  one spec per `new VfxSpec(` line, counts as the 2nd argument).
- `SignatureEntry.VfxSpec` shapes: `POINT` (default), `RING`, `RING_IN`, `RING_ORBIT`, `HELIX`,
  `DOME`, `LINE` (needs `RunicPresentation.fire(player, key, lineTarget)`), `SPOKES`,
  `CONE` (from eyes along live look vector; spreadX = range, spreadY = end radius),
  `BURST_UP` (fountain column; spreadX = disc radius, spreadY = height) —
  spreadX = radius/length, spreadY = height, speed = directed velocity.
- **Procs & weakness cues**: `RunicPresentation.fireProc(player, key[, channel], debounceTicks)`
  (backed by `ProcDebounce`) fires repeatable Minor cues; all fragility procs share the
  `"fragility"` channel. `WeaknessCueRegistry` maps `RaceStateFlags` 0→1 onsets to cues,
  fired from `RaceStateTracker.setFlag`. Proc/weakness entries are **bannerless**
  (`bannerKey == null`) — the notification system owns the words
  (`WeaknessCueCoverageTest` enforces).
- Server config `vfx.signatureParticleDensity` (0–2) scales signature particle counts with a
  per-shape floor (~6 for shaped emission); tier tests assert unscaled authored counts.
- Draconic breath cue rule: every breath carries an element-matched screen cue
  (fire HEAT_SHIMMER / ice FROST_RIME / sea+wind WIND_STREAK / terra SHAKE / volt FREEZE_FRAME).
- `client/ClientRacialAmbienceHandler` — one `AmbienceRoutine` per race (registry map);
  `AmbienceCoverageTest` enforces every race is registered or explicitly quiet.

## Wings & presentation
- `client/render/WingModel` — one 64×64 bake, three silhouettes (`MEMBRANE` wyvern/drakes,
  `FEATHERED` avian, `GOSSAMER` sprite/faerie) toggled via `setSilhouette`; outer tips lag the
  arm (cascaded child parts, per-race `tipLagFactor`/`tipOvershoot` in `WingType`)
- `WingRenderLayer` handles state (flap/hover/glide/swim/ground, riding/sleep/death hidden),
  glide wingtip trails + landing puffs live in the ambience handler — keep new races registry-driven
- Client config (`RRClientConfig`): `wings.*` (enabled/showOnOtherPlayers/reducedMotion/glideTrails),
  `effects.*` (cameraShake/screenCueIntensity/heavyEffects/simpleCues/fovEffects),
  `ambient.particleDensity`
- Server config: `vfx.breathParticleDensity` scales `ConeBreathAction` particles
- Screen cues draw tinted overlay textures (`textures/gui/overlay/`); `effects.simpleCues`
  falls back to flat rects. `FovKickHandler` reads `ScreenCueRenderer.fovKickDelta()` (±6% max).
- State runes: 16×16 glyphs in `textures/gui/rune/` (one per `RaceStateFlags`, enforced by
  `StaleAssetTest`), family-accent frames, fade-in labels on first light
- Ability deny cue: `client/AbilityDenyHandler` watches the Origins primary-active key and
  pulses the HUD red via `RacialCooldownOverlay.triggerDenyPulse` (cooldown-only; mana/stamina
  denials get server-side banners: arcane_overflow's else-branch, FlightServerHandler)
- Badge pilot: `fire_drake/dragonfire_breath.json` carries an `origins:badge` keybind hint —
  verify in a launcher before batching badges to all actives via `generate_races.py`

## VFX Density Guideline
Tier every ability's particle count so VFX grammar stays consistent:
- **Minor** (passive procs, ambient states): 10–20 particles
- **Major** (signature actives, cooldown abilities): 30–60 particles
- **Mythic** (rare life-saving moments, Nine Lives, Death Revival): 80+ particles

Pick one VFX path per ability — never both `origins:spawn_particles` AND `execute_command particle ... force`. Use `execute_command ... force` only for mythic tier.

## Expansion authoring

The 17 new actives call `SignatureRegistry` from the server ability service. `tools/expansion_content.py` emits their tuning into the three visible power bundles. Runtime code reads those configurations; do not add a second per-race TOML tuning table. Cooldown debt alone is persisted in the owned expansion compound. Fields, anchors, preparations, arrows and wards must retain generation/owner validation and bounded lifetimes.

Run `python3 -OB tools/validate_races.py --strict`, `python3 -OB tools/validate_races.py --self-test`, `python3 -B tools/generate_races.py --check`, `python3 -B tools/build_lang.py --check`, `python3 -B tools/generate_icons.py --check`, `./gradlew test build runGameTestServer`, and `python3 -OB tools/audit_release.py build/libs/runic_races-1.7.6.jar`. The GameTest source set is excluded from the release jar. Use `/runicraces validate` and `/runicraces diagnostics` to verify datapack and runtime behavior (see [Commands](docs/COMMANDS.md)).
