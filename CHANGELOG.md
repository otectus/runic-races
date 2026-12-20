# Changelog

All notable changes to Runic Races are documented here.
The format is based on [Keep a Changelog](https://keepachangelog.com/).

## [1.7.6] — 2026-12-20 — Hardening, Balance, Unified HUD, and Performance Pass

Comprehensive correctness, balance, compatibility, HUD, and performance release across all 64 races and 9 families. Preserves native Forge 1.20.1 compatibility, existing save IDs, and network protocol **5**.

### Bug Fixes & Gameplay Integrity

- **Atomic identity transitions & durable cooldowns (RR-005):** Centralized all race transitions through `AbilityService.reconcileIdentity(ServerPlayer)`, clearing stale casts, owned wards, queued presentation beats, arrow trails, reveals, pending mining breaks, Reaper death records, Valen sprint state, and situational modifiers on every race switch while persisting Tide Elf dryness across legitimate relogs. Added `LegacyCooldownLedger` (`runic_races:legacy_cooldowns`) so A-path primary/passive cooldowns also survive race switches, death, and relogs and pause offline.
- **Exact movement step counters (RR-006):** Drove Hornrush, Currentstep, Crosswind, and Venom Swoop from explicit windup/move step counters with full-body swept collision and earliest-contact UUID tie-breaking, fixing tick-phase truncation and matching the 0.75 blocks/tick movement cap.
- **Safe Reaper revival validation (RR-007):** Recorded only uncancelled deaths, rejected End return, used floor coordinates (`Mth.floor`), and validated full standing collision, loaded chunks, world border, hazards, and ground support before teleporting and spending the 36,000-tick cooldown.
- **Trap ownership, expiry, and summon preflight (RR-008):** Rechecked trap expiry, owner liveness, dimension, and race at contact time with single-trigger latching, internal `RacialDamageSource`, damage-before-control, and `BlockEvent.EntityPlaceEvent` permission checks. Wrapped Sparkfinger *Rigged Charge* (`checked_place_trap`) and Skeleton *Conscript the Dead* (`checked_summon_minion`) so blocked placements/summons preserve cooldown, while Arachnid *Web Snare* reports partial success when only the floor marker is blocked.
- **Transactional paid casts (RR-009):** Replaced split check+spend chains on all 7 paid primaries (*Magi*, *Grimseer*, *Mirecap*, *Bloodtusk*, *Direfang*, *Gloomskulk*, *Hobgoblin*) with server-owned `runic_races:paid_cast`. Genuine provider absence still falls back to cooldown-only play, while present-but-incompatible providers fail closed with a localized denial and zero cooldown/effect side effects.
- **Moss One recovery admission (RR-010):** Admitted a new guest slot in *Mycelial Respite* only after positive healing or actual Poison cleansing, separating the healing budget from one-time Poison removal.
- **Accepted wards & recipient visibility (RR-011):** `WardLedger.offer` now distinguishes `ACCEPTED`, `REPLACED`, and `IGNORED` so weaker offers never spam ally notifications; non-service races receiving *Dawnward* now see the live ward budget on their HUD, and *Returned* distinguishes ready-strike pursuit (`pursuit_ready`) from post-strike pursuit (`pursuit`).
- **Committed Valen melee shove (RR-012):** Captured sprint state at melee attack start (`PlayerAttackMixin`), reset sprint latches every tick, and moved Valen's shoulder-check onto committed positive health loss with control permission and nested-damage deduplication.
- **Truthful weakness indicators & cold-iron tag (RR-013):** Added *Ice Elf* and *Moss One* to fire warnings, removed unearned underwater warnings on *Iron One* and *Sky One*, added *Fire Drake*, *Demon*, and *Forge One* submerged states with race-specific rune tooltips, and replaced substring cold-iron matching with the `#runic_races:cold_iron` item tag (explicitly marked cosmetic).
- **Consistent environment & damage predicates (RR-017):** Added the `"sunlight"` predicate to `runic_races:racial_environment` and unified direct-sun and natural-night checks; migrated *Magi*, *High Elf*, and *Faerie* physical fragility to tag-aware `physical_extra` (never penalizing magic projectiles); standardized fire immunity and weaknesses onto verified `origins:fire`.
- **Unified combat target policy & safe velocity wrapper (RR-021):** Applied `TargetPolicy`, line-of-sight, `RacialTargetEvent`, grouped `controlEffects`, and damage-before-control uniformly across `AfflictHostilesAction`, `BuffAlliesAction`, `ConeBreathAction`, and traps; wrapped all 8 legacy `origins:add_velocity` primaries in `runic_races:safe_velocity` so passengers, sleepers, spectators, and withdrawn players are denied before spending resources or cooldown.
- **Flight & input separation (RR-016):** Scoped wing rendering, banking, flap thrust, and glide cancellation strictly to active Runic Races flight child powers, blocking equipped vanilla Elytra, foreign flight layers, mounted/sleeping/water/withdrawn states, and GUI-buffered accidental flaps.
- **Client lifecycle & zero retained levels (RR-015):** Removed strong `Player` and `Entity` references from `RacialCooldownOverlay` and `ClientRacialAmbienceHandler`, switched Canine scent caching to bounded entity IDs, cleared all transient client state (including `BreathVfxRenderer`, `ScreenCueRenderer`, `StateRuneOverlay`, `ExpansionClient`, and glide trails) on logout, client level unload, and player replacement even when rendering/density is disabled, split client/server `RaceHelper` caches, and registered a client resource reload listener.
- **Data hygiene & loader metadata (RR-003, RR-029):** Replaced the nonexistent hidden `origins:textures/gui/community/spade.png` sprite across all 70 timers with verified `origins:textures/gui/resource_bar.png`, removed invalid `mob_projectile` from `origins:name`, and updated `mods.toml` to 64 races / 9 families with Origins `[1.20.1-1.10.0.9,)`.

### Balance Refinements

- **Original roster tuning (RR-018):**
  - **Valen (*Unbreakable Stand*):** Extended Resistance III, Absorption II, and Slowness I from `6s` (`120t`) to **`8s` (`160t`)** (cooldown unchanged at `60s`), sharpening its contrast with Iron One's `6s`/`45s` *Shield Wall*.
  - **Sprite (*Phase Shift*):** Reduced cooldown from `90s` (`1800t`) to **`60s` (`1200t`)**.
  - **Dryad (*Kindling*):** Reduced fire vulnerability multiplier from `+200%` (3×) to **`+100%` (2×)**.
  - **Blood Elf (*Blood Frenzy*):** Reduced Strength from rank II to **Strength I** (duration `8s` and cooldown `35s` unchanged; copy no longer implies an HP payment).
- **Heritage tuning (RR-019):**
  - **Gloomskulk (*Smoke Skitter*):** Increased cooldown from `24s` (`480t`) to **`30s` (`600t`)**.
  - **Bloodtusk (*Savage Cleave*):** Reduced AoE damage from `6 HP` to **`5 HP` (`2.5♥`)** and updated copy to state "at or below 50% health".
- **Cross-mod balance (RR-020):** Removed default double-stacking of Apotheosis Luck on the 4 races whose passives already grant `+1` Luck (*Primian*, *Runic One*, *Changeling*, *Goldtooth*) while keeping opt-in `integration.apotheosisAdditivePassiveLuck` (`false` by default). Prevented Iron's Spellbooks from double-multiplying generic `magic`/`indirectMagic` spells on races with generic `magic_bonus`.

### HUD, Accessibility & Localization

- **Unified composite HUD layout (RR-014):** Merged cooldown slots, status lines, and state runes into a single measured layout (`RacialHudLayout`) with ≥4 scaled px separation, stacking toward screen center, single offset application, safe viewport clamping, optional `hud.safeMargin*` config margins, ceiling-second timers (`(ticks + 19) / 20`), re-press hints for active *Starbound Thread* / *Shellfast*, full opacity scaling, minimal mode keeping mask + seconds, and independent `hud.readyGlow` vs `hud.readySound` (migrating legacy `readyGlow = false` configs silently).
- **Truthful copy & translated HUD labels (RR-022):** Audited and aligned all 64 race descriptions with exact source values (including Forge One/Runic One Unbreaking crafting procs, Canine howl vs wounded scent, Deep One unconditional +20% mining, Feline Nine Lives exact buffs, Wraith/Reaper independent healing, and Wind Wyrm airborne Slow Falling), replaced hardcoded English HUD names with translated power/flap keys, and fixed stale Javadoc references.
- **High-impact feedback & accessibility (RR-030):** Made Wind Wyrm's low-health warning owner-local with a 200-tick reminder cadence, gated heavy flourishes on config/intensity/density, and rendered restrained flat edge indicators in `effects.simpleCues` mode instead of full-screen flashes.

### Compatibility, Performance & Tooling

- **Adapter isolation, Pehkui & Curios hardening (RR-004, RR-024):** Preflighted optional mod APIs before mutating registries, isolated `ShellCasting` failure (failing *Shellfast* closed if a present spell provider cannot enforce suspension), precomputed `ScaleCompensation`, checked standing dimensions + loaded chunks on Pehkui growth with adapter-scoped retries, dropped `DamageTypes.FALL` from resize contact protection, and added safe occupied-slot deferral with warning + bounded retry in `CuriosIntegration`.
- **Server & client performance bounds (RR-026, RR-027):** Added per-owner pending mining buckets, bounded nearest-first `TargetPolicy` scans, cached situational modifiers, idle session pruning (with separate connection-scoped `InputLatch`), `CooldownSync` batch splitting + metrics, expanded `/runicraces diagnostics`, `BeatQueue` ceilings (`64`/owner, `2048` global) with duplicate coalescing and reload clearing, single density sampling per wing/gleam group, and allocation-free nearest-chest scanning.
- **Registry, codec & validator hardening (RR-001, RR-002, RR-023, RR-025, RR-028):** Added `tools/validate_races.py` (`--strict`, `--self-test`, `--jar`), rewrote `tools/audit_release.py`, established single-writer ownership across art scripts (`generate_icons.py`, `generate_expansion_art.py`, `generate_ability_icons.py`, `generate_wings.py`), hardened `RaceRegistry`/`RaceDefinition`/`AbilityTuning`/`RacialTraits`/action codecs, upgraded `/runicraces validate`, and expanded unit tests, GameTests, and CI gates.

## [1.7.5] — 2026-12-06 — Orcish & Goblinoid Heritages, and the Accessories crash fix

- **Fixed a server crash when choosing any race that grants a Curios slot** (every Elven, Dwarven,
  Faeborne and Undead race) on packs that use **Accessories** with its Curios compatibility layer, which
  reports itself as `curios 7.4.0+1.20.1`. That layer lacks the slot-modifier methods Runic Races called,
  so the race change threw `NoSuchMethodError` on the server tick. Slot grants now use the slot-modifier
  calls that both real Curios and the compatibility layer provide, so the racial slot is granted on either.
- An optional integration whose installed mod turns out to be API-incompatible is now disabled with one
  logged error instead of crashing the server; `/runicraces diagnostics` reports it as inactive.
- Added two complete heritages (**Orcish**: Bloodtusk, Ashmaw, Grimseer, Direfang, Craghide; **Goblinoid**: Sparkfinger, Gloomskulk, Mirecap, Goldtooth, Hobgoblin), expanding Runic Races to **64 races across 9 families** with distinct Pehkui scales, `FamilyAccent` HUD colors, signature presentations, ambient particles, portraits, and 64×64 / 16×16 ability icons (70 in total).

## [1.7.4] — 2026-12-03 — Ability HUD artwork and key hints

- Redrew all 60 ability icons at 64×64 with ability-specific backgrounds and borders.
- Added **Runic Races: Pixel Abilities**, an optional built-in 16×16 resource pack. Enable it under **Options → Resource Packs**. Disabling it restores the illustrated icons.
- Ready abilities show their configured input. Wing flaps follow Jump or the dedicated Flap binding, primary abilities follow the Origins primary binding, and passive Nine Lives has no key hint.

## [1.7.3] — 2026-10-02 — The Heritage Orb

Adds a way to re-choose heritage and race, fixes jumping and fall damage for Pehkui-scaled short
races, and repairs amphibious breathing. Existing origin and power IDs, save formats and network
protocol 5 are compatible.

- **Skeleton, Moon Elf, Nymph, Sea Serpen and Tide Elf can breathe on land and underwater.**
  Tide Elf's Drying Gills still slows movement by 8% after 60 seconds on dry land. A full second
  in water, rain exposure or a drink clears the slowdown.
- **Breathing and weakness displays match gameplay.** Saurian and Chelon air bubbles now account
  for their longer reserves. Nymph's description lists its hot-biome slowdown, and the
  dry-land warning no longer appears on ordinary land. Sea Serpen's description explains
  that Landbound Coils slows them while their eyes are above water.
- `/runicraces validate` now reads the loaded Origins registry and reports validation results.
- Sunlight cues follow the race's active sunlight power, including direct sun while wading.
- **Heritage Orb** (`runic_races:heritage_orb`). Re-opens the heritage and race selections only, mirroring
  Origins' Orb of Origin on those two layers: both are emptied, the container is synchronised and Origins'
  choose screen opens for them. Any later layer — RunicClasses' class layer at order 20 — keeps its origin;
  the class has its own orb. Refused until heritage and race are both chosen; consumed outside creative.
  Recipe: four amethyst shards, three lapis lazuli, an eye of ender and a book.
- `HeritageOrbGameTest`: refused mid-selection, clears exactly two layers, consumed in survival and kept in
  creative.
- **Short races jump and land like everyone else again (Pehkui).** Dwarves and the original roster's other shrunken
  races jumped about two blocks and kept hurting themselves landing. Pehkui scales the motion of a race shrunk
  through `base`, so a 0.70 dwarf's own jump only peaks at 0.88 blocks. The old compensation ran on the server: when
  a client reports leaving the ground, the server's `jumpFromGround` posts `LivingJumpEvent`, and the handler
  divided the server's launch by the scale and set `hurtMarked`. The forced velocity packet overwrote the client's
  jump a tick or more after it began, so every jump launched twice: a dwarf peaked near 1.95 blocks (2.2 and more
  with latency), a Sprite near 2.55. The handler also boosted the 1.7.0 body-only races, which Pehkui never
  motion-scales, by their registry scale: Moss One reached about 2.8 blocks, Crystal One 2.7, Mountain One 2.5,
  Zephyr 2.3. `pehkui:falling` divides by motion as well, so each descent of a race at scale s counted 1/s times
  longer: a dwarf's jump down one block did 2 damage, a Sprite lost 3 health on every level landing, and any drop
  over 2.1 blocks hurt a dwarf (1.35 for a Sprite). The handler is gone. Two Pehkui-native, client-synchronized
  pieces replace it, so the client predicts exactly the jump the server accounts for and no velocity packet is sent:
  an owned `runic_races:race_jump` scale multiplying `pehkui:jump_height`, solved from Minecraft's per-tick gravity
  and drag so the scaled apex is vanilla's 1.25 blocks (×1.22 at 0.70, ×1.56 at 0.45 — between the
  inverse-square-root estimate and the plain inverse), and a modifier on `pehkui:falling` that cancels exactly the
  racial shrink's `1/scale`. Body-only races get no boost and jump at vanilla height. Races at 1.0 or taller and
  external `base`/`motion`/`jump_height`/`falling` contributions behave as before; Jump Boost, Feather Falling, Slow
  Falling, water, slime and honey keep their vanilla effect. New server setting `movement.smallRaceJumpCompensation`
  (default `true`; `false` gives Pehkui's native scaled jump and keeps the fall correction). The boost follows the
  race scale actually applied, so a resize still waiting for room keeps its matching jump; each side applies it only
  while its own Pehkui `scaledMotion` is on; a config reload that changes `integration.pehkui` or
  `movement.smallRaceJumpCompensation` re-syncs online players; a launch change never resets a fall or re-arms
  resize protection; a disabled but present Pehkui still removes its owned scales and retries a blocked return to
  normal size. `ScaleCompensationTest` and `MovementGameTests` cover it: jump apex, climbing onto and jumping off a
  one-block ledge, held-jump hops, 1/2.5/4/6/10-block drops and water, a server-side jump that must not force a
  velocity, vanilla modifiers, external contributions through toggles and race changes, stable re-syncs, deferred
  growth and the disabled adapter.

## [1.7.2] — 2026-09-23 — Lighter on the server

Server performance and stability pass. No race, power, balance, save-format or resource-id change.
**Client and server must both update:** network protocol is now **5**.

### Performance

- **Cooldown countdowns no longer re-send the whole power container.** Each 10-tick decay step
  (5 for flap timers) used `origins:change_resource`. In the shipped Apoli 2.9.0.8, every step
  serializes the owner's entire power container and sends it to the owner and every player
  tracking them. The 43 decaying cooldown timers now step through `runic_races:cooldown_decay`,
  the same mutation on the same ticks. At the end of the tick, the owner and trackers receive only
  the changed value, read at send time so a same-tick activation is never overwritten. A GameTest
  with Fire Drake and three observers measured 44,200 bytes of full syncs against 3,800 bytes of
  updates over ten steps (91% less), with the same number of messages. Activation, login,
  respawn, dimension changes and new trackers still receive Apoli's full sync.
- **Shaped particles arrive as one packet per nearby player.** Every shaped signature emission
  (rings, helices, domes, lines, spokes, cones, fountains, shields, waves, arcs and sigils) sent
  one vanilla packet per particle. So did the Tremor ring, the Blood Elf siphon and the new
  races' rings, trails and cry fronts. The server still computes
  every position, random draw and block clip. The client replays the identical particles, and
  vanilla's 32-block per-particle visibility decides which points each player receives. Across all
  82 signature recipes and three observers (one on the 32-block edge), delivery was identical;
  packets fell from 2,656 to 231 and bytes from 137,184 to 57,519.
- Race-state changes reach the client in at most one packet per player per tick. Biome-affinity
  and night-scaling powers derive their modifier UUIDs, tags, roles and operations once per
  configuration instead of building strings and doing lookups every check. Hostile afflictions resolve
  their effects once per cast instead of once per target. Apotheosis luck and Feathers capacity
  are only rewritten when they actually change. The delayed-presentation queue drains a burst in
  one pass.

### Fixed

- **State runes and notifications flickered for Canine.** Its forest and taiga affinities both
  wrote the same "home biome" flag, so in a forest that is not a taiga one power turned it on and
  the other off every two seconds. Flags that several powers report are now combined, and
  removing or reloading one power only removes its own contribution.
- **Integration toggles were read only by the first world of a session.** A second singleplayer
  world, or a config edit on a running server, kept the first activation. Toggles now apply live.
  A config reload re-syncs players only for integrations whose toggle changed.
- The Primian adaptation speed bonus stayed on a player whose race was cleared entirely.
- The race memo is dropped on login, respawn, dimension change and player clone. The client
  forgets the previous server's state runes on disconnect. The flap rate-limit map is cleared
  when the server stops.
- The "no stamina" flap banner now shares the deny sound's one-second debounce instead of
  repeating on every denied packet.
- The Iron's and Feather's adapters only report available when every member they call resolved.
  An incompatible API version falls back to the configured fail-open/fail-closed answer instead
  of throwing on every check.
- Malformed biome tags or attribute ids and non-finite values in `biome_affinity` /
  `scaling_attribute` powers are rejected when the data loads, instead of failing on every tick.
- The cooldown HUD shows a cooldown the server has not sent yet as pending instead of ready, and
  no longer flashes "ready" when the real value arrives.

### Server operators

- `/runicraces diagnostics [reset]` (permission 2): counters for cooldown updates, particle
  packets, state packets, delayed beats, integration syncs and modifier writes, plus the size of
  every per-player map Runic Races keeps (each is emptied when its player logs out).
- `network.cooldownDeltaSync` and `network.batchedParticles` in `runic_races-server.toml` restore
  the previous transport if a modpack interaction is suspected. Both default to on.
- ForgeGradle (6.0.54) and MixinGradle (0.7.38) are pinned to the versions the build already
  resolved.

### Tests

- Added unit tests for flag aggregation, the batch encoder, the power-update packet bounds and
  burst queue compaction. Added GameTests for cooldown and particle equivalence and traffic,
  Canine affinity sources and modifier-id stability, adaptation cleanup, and integration activation.
  See [the validation record](docs/VALIDATION_1.7.2.md).

## [1.7.1] — 2026-09-20 — Collision and ability fixes

### Fixed

- Registered racial Pehkui scales on remote clients and refreshed dependent hitbox caches when scales change, correcting client/server collision mismatches near walls.
- Check available space before growing. Blocked growth now waits without resizing, teleporting, or interrupting movement; retries preserve unrelated race-state flags and no longer repeat state-entry cues. Stale resize requests are cleared when Pehkui is absent.
- Keep the Pehkui adapter available to remove owned racial scaling when the integration is disabled, while preserving external scale contributions.
- Removed Apoli's redundant hidden one-tick cooldown from all 37 legacy actives, fixing silent activation rejection immediately after gaining a power. Authored ability cooldowns remain unchanged.
- Fixed timestamp overflow that suppressed cooldown-denial feedback, delayed the first Canine scent query, and made Sea Serpen drip before entering water.
- Corrected hostile area effects to respect their advertised spherical radius and reject invalid or excessive radius values.

### Tests

- Added runtime coverage for every legacy active, Demon buffs and hostile effects, cooldown rejection and recovery, cached Pehkui dimensions, wall sliding, and automatic resize retries.

## [1.7.0] — 2026-09-09 — Seventeen new ways to play

- Expanded the roster to **54 races across seven families**, retaining all existing race and power identities. Added Colossan, Auroran, Grove Elf, Tide Elf, Astral Elf, Mountain One, Moss One, Crystal One, Bovine, Saurian, Chelon, Zephyr, Nightborn, Returned, Wailer, Scaleheir and Wyvernkin.
- Added deliberate melee/ranged preparations, finite party wards and recovery patches, collision-checked charges and currents, a visible anchored recall, quarry rhythm, bounded feeding, interruptible cone control, a defensive shell, grounded draconic authority, and two distinct winged lineages. Every addition has three visible power bundles, authored strengths and drawbacks, original portraits/icons, presentation and explicit optional affinities.
- New cooldowns survive death, race changes and reconnects, and pause offline. Holding the primary key cannot repeatedly recall an anchor or toggle a shell. Small owner state updates expose remaining preparation time, charges, guard, marks and environmental remedies.
- Successful-hit rewards now use accepted health damage. Canceled hits and absorption alone cannot grant racial lifesteal or venom. Racial wards choose one strongest applicable prevention per hit, after ordinary mitigation and absorption; healing and retaliation have finite, nonrecursive budgets.
- Added data tags for biome/terrain/food/target/damage extensions and a default-off racial PvP-control option. Non-damage support/control exposes a cancellable Forge permission event. Protected pets and allies are excluded from offensive targeting.
- New Pehkui sizes affect body geometry without granting racial reach. Unsafe growth waits for room. Shellfast blocks vanilla actions and guarded Ars/Iron's casting, including existing Iron's channels.
- Corrected Curios grants to use owned slot modifiers and return displaced items after occupied slots shrink. Feathers bonuses preserve external maximum-stamina contributions. Ars mana and cost calculations correct floating-point truncation at exact integer boundaries.
- Reconciled the generator with the shipped 1.6.3 data before expanding it. Fixed unsupported inversion wrappers in Magi, Sky One, Sea Serpen, Volt Drake and Wind Wyrm powers; their intended numbers are unchanged. The Reaper revival cooldown remains separate from Returned.
- Added Forge GameTests, pure budget/input/persistence tests, semantic generator checks, expanded diagnostics and pack-author documentation. See [the validation record](docs/VALIDATION_1.7.0.md) for executed checks and release gates.

**Client and server must both update:** network protocol is now **3**. Minecraft remains **1.20.1**, Forge, Java 17.

## [1.6.3] — 2026-09-02 — The server stops paying for every cooldown tick

Server-side performance and correctness pass. No origin id, power id, or balance change, and
existing saves are untouched. The network protocol version is unchanged; cooldown resources now
step in 10-tick (flap timers: 5-tick) increments, so a 1.6.3 server paired with an older client
shows the same bars draining in slightly coarser steps.

### Performance

- **Every cooldown forced a full power-container sync every tick.** All 42 cooldown timers decayed
  through `origins:action_over_time` at `interval 1` → `origins:change_resource -1`, and Apoli's
  `change_resource` re-sends the player's entire power container to them and to every player
  tracking them on each call. While any cooldown was above zero that was one full serialization and
  one packet per tracker per tick — for Nine Lives, 18,000 ticks in a row; for the four flap timers,
  continuously while gliding. The decay now steps by 10 (flap timers by 5) with identical total
  duration; every timer's maximum divides evenly by its step, and `tools/generate_races.py` emits
  the same values. `OriginsPowerHelper` only tests for zero and `hud_render` was already off on all
  of them, so nothing read the finer resolution.
- **Race lookups were never memoized in single-player.** `RaceHelper` kept one memo per player UUID
  with a client/server discriminator; on an integrated server the two sides share the UUID and
  evicted each other on every call, so every wing render frame and every server tick paid a full
  Origins capability resolve. The memo is now one map per side.
- Shaped signature VFX can no longer emit more particles than authored — `vfx.signatureParticleDensity`
  above 1.0 now clamps to the entry's count instead of doubling the per-particle packet burst.
- The two custom power types no longer recompute their modifier UUID (an MD5 digest) and attribute
  registry lookup on every check interval; both are memoized from the immutable config.

### Fixed

- **Server config toggles for integrations were ignored.** `IntegrationManager.init` ran during common
  setup and read `runic_races-server.toml` before Forge had loaded it, so every `*Integration` toggle
  evaluated to its default and a disabled integration loaded anyway. Initialization now runs at
  `ServerAboutToStartEvent`, after the server config exists.
- **A forged flap packet with no stamina was never rate-limited.** The flap rate limit was only stamped
  on a successful flap, so a client with empty feathers could send unlimited packets, each costing a
  power-container resolve, a reflective stamina call, an action-bar message, and a world-audible deny
  sound. The stamp now lands before the cost checks, the map is keyed by UUID (it was keyed by the
  `ServerPlayer` instance, which changes on respawn and dimension travel) and evicted on logout, and
  the deny sound is debounced to once per second.
- **Human Adaptation stacks vanished from the HUD after a relog.** The "already synced" marker lived in
  persistent data, so the server never re-sent the count. Login now clears the marker and pushes the
  live value.
- **State runes outlived a race change.** The nine tick-driven weakness flags (sunlight, tight space,
  open sky, fire, submerged, dry, ravenous, cold iron, adaptation) were only ever set by the current
  race's branch and only cleared on logout, so switching race mid-swim left the water rune lit. The
  20-tick race-change detector now clears all flags and resyncs.
- **The Adaptation speed modifier stayed on after leaving Primian.** It is transient, so it never
  stacked across relogs, but it persisted until the next login. Non-Primian ticks now remove it.
- **Web-snare traps ignored ally, PvP, and claim rules.** The trap was the one offensive path that did
  not route through `Hostility`, and its damage carried no attacker, so `canHarmPlayer` never ran.
  The trigger now skips protected allies of the owner and attributes damage to the owner when they
  are online; placement is refused where `Level.mayInteract` says the caster may not build.
- Grave servants spawned without an expiry tag (a raw `/summon`, an NBT edit) were persistence-required
  and immortal; a missing tag now despawns them, and a datapack `count` is capped at 8. A trap block
  with no expiry (a raw `/setblock`) was permanent; it now self-heals to the default 5-minute lifetime.
- Static per-player maps (`RaceStateTracker`, `ProcDebounce`, `RaceHelper`) are cleared on
  `ServerStoppingEvent`, and the client clears its race memo on disconnect, so nothing carries over
  between worlds in one session.
- `S2CScreenCuePacket` bounds-checks the cue ordinal and clamps the duration on decode; only a
  mismatched server could have sent bad values, but the client no longer throws on them.

## [1.6.2] — 2026-09-02 — Every power loads whole again, and 1.6.1's client fixes come back

No protocol, origin id, power id, or balance change; 1.6.x clients and servers pair freely and
existing saves are untouched.

### Note on 1.6.1

1.6.1 was built and shipped from a working copy that never reached this repository, so its source
was lost while its jar stayed in use. Its five changes were recovered by disassembling that jar and
re-implemented here; they are listed below under *Recovered from 1.6.1* and are behaviourally
equivalent to what that build did. There is no separate 1.6.1 tag, and 1.6.2 supersedes it.

### Fixed

- **All 111 power files loaded only partially.** Every one of them carried a `"subpowers"` array
  listing its own subpower keys. Apoli's `origins:multiple` has no such field: it decodes *every*
  key it does not reserve (`type`, `name`, `description`, `hidden`, `condition`, `conditions`,
  `loading_priority`, and the two loader-condition keys) as a nested power. The index array was
  therefore handed to the subpower codec, failed it, and Apoli fell back to the partial result —
  logging, once per file per world load:
  `Power "runic_races:avian/hollow_bones" will only be partially loaded: Failed to read fields: Not
  a JSON object: ["health","melee"]`. That is 111 warnings on every load and one failed decode per
  power standing between the file and the game. The key is gone from all 111 files and from
  `tools/generate_races.py`, which emitted it; nothing else in any file changed.
- **Nothing in the build could see it.** `PowerJsonLintTest` now fails on any non-object,
  non-reserved key of an `origins:multiple` power, so the shape cannot come back. `VfxBudgetTest`
  and `CooldownResourceIdTest` had been reading the index to find subpowers, which is how it came
  to look load-bearing; both now enumerate subpowers through the new `MultiplePowers` test helper,
  a mirror of Apoli's own rule, so the tests and the game agree on what a subpower is.

### Recovered from 1.6.1

- **`screenCuesEnabled` did nothing.** The config option was declared and documented but never
  read; `ScreenCueRenderer.onRenderGui` now returns early when it is off.
- **Ready-flash and deny pulses were measured in frames, not ticks.** Both counters were
  decremented once per render, so a "6 tick" flash lasted six *frames* — a tenth of a second at
  60fps, and proportionally longer on a client that was struggling. They are game-time deadlines
  now (`flashUntil` / `denyUntil`), which also means `renderSlot` no longer mutates state while
  drawing.
- **Canine's scent-trail cache outlived the race.** The 24-block entity scan caches strong
  references to every wounded entity it found, and only Canine's routine ever cleared it, so
  changing away from Canine pinned the last scan for the rest of the session. The client tick now
  releases it as soon as the player is not Canine.
- **Ambience state survived a disconnect.** `cachedWounded`, `lastScentQueryTick`, `lastWetTick`
  and the `LAST_FIRED` routine table are static and keyed to one world's game time; carrying them
  into the next world suppressed every routine until its clock passed the old one's. A
  `ClientPlayerNetworkEvent.LoggingOut` handler resets all four.
- **Pehkui jump compensation ignored its own config toggle.** The handler that boosts a
  small-scale player's jump ran whenever Pehkui was *installed*, but the scaling it compensates
  for is only applied when the integration actually loaded — which `pehkuiIntegration = false`
  vetoes. Turning the integration off therefore left the compensation behind as a flat jump buff.
  It now also requires the config flag and a live integration, via the new
  `IntegrationManager.isIntegrationActive(String)`.
- **Removed the unused `RaceStateTracker.setAll`.** Nothing called it.

## [1.6.0] — 2026-07-06 — Every Ability Reads

A full VFX overhaul: every active plays out in staged beats, every passive with a real
moment shows it, and every severe weakness warns you the instant it starts biting.
**No network protocol change** — protocol stays 2; 1.6.0 clients and servers pair freely
with 1.5.0's packets.

### Added
- **Staged signature presentation.** Sfx/Vfx specs take `.delayed(n)` beats (anticipation →
  impact → settle), run by a server-side scheduler that tracks the caster's live position —
  a strafing caster keeps their effect, and Sprite's re-appear pop lands at the blink
  *destination*. Two new emission shapes: `CONE` (aimed along the live look vector) and
  `BURST_UP` (fountain column).
- **Five new identity particles** — `mirror_shard`, `moon_sliver`, `rock_chip`,
  `pollen_mote`, `gale_streak` — and **six curated sound events** (`pounce.strike`,
  `mirror.shatter`, `moon.veil`, `breath.inhale`, `sizzle.sunlight`, `warn.kindling`),
  all vanilla-curated and resource-pack swappable.
- **Passive proc cues**: Primian's adaptation glint on learning a new place, Valen's
  shoulder-check thuds with iron dust along the impact line, Zombie's deathless flesh
  shrugs off poison/hunger in a puff of grave-ash, Arachnid's web trembles when the
  sense-pulse marks prey, and drake hides shimmer while their element immunity is
  actively working.
- **Weakness onset cues** (bannerless — the notification system keeps the words): grave-kin
  sear when the sun finds them while Deep One/Skeleton get a silent glare instead; Dryad's
  Kindling flares embers, panicked leaves, and heat-shimmer the moment they ignite; frost-kin
  thaw hiss; Feline's underwater yowl; Volt Drake's short-circuit; dry-land crack for Sea
  Serpen/Nymph; cold-iron quench for Faerie.
- **`vfx.signatureParticleDensity`** server config (0–2) scales signature particles with
  per-shape floors so a turned-down ring still reads as a ring.
- **Tests**: `SignatureTierTest` (every recipe in its Minor/Major/Mythic band, delays
  clamped, instant feedback guaranteed), `BeatQueueTest` (scheduler core), and
  `WeaknessCueCoverageTest` (cue registry integrity, bannerless enforcement).

### Changed
- **All 37 actives restaged.** Highlights: Blood Elf's frenzy beats twice (blood drawn in,
  then erupting); Ice Elf gathers inward before the nova bursts; Deep One's tremor and
  Canine's howl roll out as expanding wavefronts; Changeling forms an orbiting mirror that
  shatters on the shift; Feline Pounce is now a bespoke Major with claw streaks raking down
  the lunge line.
- **Fire Drake's breath is actual fire** — flame and embers replace the purple vanilla
  `dragon_breath` in both the signature and the cone; Terra Drake's breath spits real stone
  chips instead of crit sparks; every breath now opens with an inhale layer and carries an
  element-matched screen cue (volt gets a white lightning strobe).
- **Faerie and Sprite wing flaps de-duplicated** — faerie flaps shed fae dust, sprite keeps
  the end-rod shimmer.
- **Fragility procs** moved from hand-rolled handler code into bannerless signature-registry
  entries behind a shared debounce channel (same sounds and sparks, one source of truth).

### Fixed
- **Kitsune's foxfire renders as actual foxfire** — a dedicated flicker-and-flare behavior
  replaces the soul-wisp alias that made it look like generic undead ambience.
- **`venom_drip` and `bone_chip`** identity particles finally appear in signature recipes
  (Serpen's shed skin, Skeleton's conscription) instead of existing only as proc dust.
- **Dead state runes removed**: BEAST_SURGE and REGROWTH_SUPPRESSED had textures and HUD
  definitions but no server-side setter — they could never light.

## [1.5.0] — 2026-07-05 — Full-Audit Remediation

A deep audit of the codebase, datapack, integrations, balance, docs, and tests — and the
fixes that came out of it. **Network protocol bumps to 2**: update client and server together.

### Fixed
- **Wings render again for all winged races** (Avian, Sprite, Faerie, Wind Wyrm, and the
  four drakes). Since the two-layer selection, `RaceHelper` could resolve the *family*
  origin (`family_bestial` etc.) instead of the race — origin-map iteration order is
  undefined — which silently disabled everything race-keyed: wings, Pehkui scale, ambience,
  HUD icons, and integrations. Race resolution now reads the `runic_races:race` layer
  explicitly.
- **Magi's Arcane Overflow works on standalone installs.** Under the default fail-closed
  resource gating, the 30-mana activation gate read 0 mana without Iron's Spellbooks —
  the signature active was permanently dead, silently. A new
  `runic_races:resource_available` condition lets the shipped powers apply resource gates
  only when the backing mod is actually present; a refused cast now shows a red banner and
  no longer consumes the cooldown.
- **Flap packets are rejected unless actually gliding.** The old guard accepted flaps from
  any airborne moment, letting a modified client chain free vertical boosts without wings
  deployed. The legit client only flaps mid-glide; the server now enforces it.
- **Breath weapons and offensive AoE spare allies and pets.** A drake's cone hit teammates
  and owned wolves; the shared hostility heuristic also debuffed *your own pet* while it
  defended you. New `util/Hostility` is the single source of truth: teams, PvP-protected
  players, and owned/ally-owned tamed animals are never hit; the aggro clause narrows to
  mobs targeting the caster. Breath still hits neutral and passive mobs — aim is the
  counterplay.
- **Feather's max-stamina resets when a player no longer has a race** (all other
  integrations already restored their baselines). Guarded by a persisted marker so packs
  that customize feather maxima are never stomped.
- **Datapack-stacked powers no longer overwrite each other's attribute modifiers** —
  `scaling_attribute` and `biome_affinity` derive modifier UUIDs from their config instead
  of sharing fixed constants.

### Added
- **"< Back" button on the race selection screen** (top-left). Players who confirmed a
  heritage can return to the family screen and pick a different one; the server un-chooses
  the family layer and Origins re-prompts from the top. Guarded server-side so a finished
  character can't replay it to reset.
- **Wing flaps cost feathers when Feather's Mod is present** (1 for small wings, 2 for the
  Wind Wyrm; `flight.flapStaminaCost` to disable). Exhausted wings refuse with a red banner
  and the deny sound — never a burned cooldown. Standalone flight is unchanged.
- **Foreign-origins warning**: when clean two-layer mode hides origins registered by other
  Origins add-ons or datapacks, the server log now names every hidden origin and the exact
  config remedy at startup.
- **Learning-mode hints**: `show_banner` gains an optional `learning_hint` — one
  explanatory chat line per player (e.g. the first time a Magi is mana-blocked), gated by
  `notifications.learningMode`.
- **CI**: GitHub Actions workflow compiles and runs the full test suite on every push;
  `ci/fetch-deps.sh` bootstraps the compile-only jars from Modrinth (Apoli/Calio extracted
  from the Origins all-jar).

### Balance
- **Sprite**: speed +30% → +20%, attack speed +15% → +10% (flight, tiny hitbox, and Phase
  Shift untouched).
- **Faerie**: ground speed +20% → +15%.
- **Feline**: Nine Lives cadence 10 → 15 minutes, and a spent life leaves 5s of Weakness II.
- **Fire Drake**: breath 7 → 6 damage; cold/wet vulnerability +30% → +35% (fire immunity
  stays — the sharpened opposite element is the counterplay).
- **Changeling**: Mirror Shift 40s → 25s; attack penalty −10% → −5%.
- **Canine**: hunger drain +40% → +25%; taigas now count as pack home ground.
- **Zombie**: healing penalty −25% → −15% (sun decay unchanged — it's the identity).
- **Valen**: the twin slow softens to −8% speed / −8% attack speed.
- **Iron One**: integration penalties only — Iron's spell power −15% → −10%, Ars cost
  +15% → +10%; the standalone kit is untouched.
- **Kitsune**: weakness re-shaped from a High Elf twin (flat physical vulnerability) to
  **+20% damage taken under the open daytime sky** — a night-predator pattern.
- **Volt Drake**: new storm-charged rider — an extra +10% attack speed while in the rain,
  so the lightning identity has a moment.
- Dead `damage_penalty: 0.0` no-op fields removed from seven biome-affinity powers.

### Diagnostics & tests
- Five new regression suites: resource-gate lint (no active may dead-gate on an
  integration-backed condition), network append-only + protocol fixture, flap-guard scan,
  hostility-heuristic consolidation, version-consistency (docs must name the built
  version), plus a zero-value no-op lint in the power JSON linter.

## [1.4.0] — 2026-07-02 — Immersion & Visual Identity Overhaul

A six-phase presentation overhaul: every race now looks, sounds, and moves like itself —
signature actives, minute-to-minute ambience, visible weaknesses, articulated wings, and a
rebuilt HUD/screen-cue layer.

### Added — signature presentation (every active)
- **All 37 actives now route through `SignatureRegistry`** (26 new keys), each with a shaped,
  family-grammar recipe: Human snap / Elven rise-implode / Dwarven ground-burst / Bestial
  lunge / Faeborne swirl-pop / Undead sink-drain / Draconic exhale. Power JSONs swap their
  banner/sound/particle actions for a single `signature_presentation`.
- **Shaped VFX**: `SignatureEntry.VfxSpec` gains `RING`, `RING_IN`, `RING_ORBIT`, `HELIX`,
  `DOME`, `LINE` (caster→target streams), and `SPOKES`; showcase pieces include Arachnid's
  web spokes, Deep One's seismic pulse ring, Kitsune's orbiting foxfire, Reaper's inward
  soul stream, Changeling's freeze-frame mirror shift, and Sprite's blink-out implode.
- **7 new identity particles** (`web_strand`, `leaf_petal`, `feather_down`, `shadow_wisp`,
  `foxfire`, `arcane_glint`, `bone_chip`) — physical matter is world-lit, magic stays
  emissive — plus 10 more curated sound events with subtitles, 4 new `RaceColors`, and a
  `WIND_STREAK` edge cue for dashes and leaps.
- **Dormant screen cues finally wired**: `MOON_GLOW` (Moon Elf veil), `HEARTBEAT_FLASH`
  (Blood Elf frenzy), `FREEZE_FRAME` (Changeling mirror).

### Added — ambience & weakness feedback
- **Per-race ambience registry**: `ClientRacialAmbienceHandler` becomes one
  `AmbienceRoutine` per race (shared rate limiter, density-scaled). 24 races gain
  minute-to-minute identity — Magi arcane glints off enchanted gear, Kitsune foxfire tail
  on night sprints, Wraith sneak shadow trail, Sea Serpen bubble wake, Terra Drake dust
  footfalls, Feline campfire purr, and more.
- **Glide wingtip trails** (config `wings.glideTrails`, per-race particle) and landing dust
  rings scaled to wing size.
- **Every fragile race tells you when it hurts**: victim-side fragility procs with a shared
  3s debounce — High Elf rings like struck crystal, Arachnid chitin-crack, Skeleton bone
  chips, Avian feather-burst on bad landings, Sprite sparkle-scatter, Demon gold flash +
  bell toll on holy damage. Blood Elf lifesteal is now a visible crimson siphon line.
- **New state flags + runes + banners**: `RAVENOUS` (Canine, low food) and `COLD_IRON_GRIP`
  (Faerie holding iron); `SUBMERGED_WEAK` extended to Iron One / Sky One; Nymph gets the
  `DRY_SLUGGISH` rune; Volt Drake short-circuits on submerge; Dark Elf / Reaper sizzle when
  the sun first finds them.

### Added — articulated wings
- **`WingModel` rebuilt** as one 64×64 bake with three silhouettes toggled per race:
  `MEMBRANE` (wyvern + drakes), `FEATHERED` (Avian), `GOSSAMER` (Sprite/Faerie).
- **Cascaded tip lag**: wingtips chase the arm with per-race lag and overshoot, so flap
  snaps whip through the downbeat and settle; gossamer hindwings run a lazier chase, and
  fast flutter renders a faint ghost pass as motion blur (`reducedMotion`-gated).
- `generate_wings.py` paints all wing islands from the hand-made base art.
  **Resource-pack note:** wing texture layout changed 64×32 → 64×64.

### Changed — HUD & screen cues
- **Screen cues upgrade from flat rects to tinted textures**: real radial vignettes, frost
  dendrites, and a three-strip wobbling heat shimmer; `effects.simpleCues` restores the
  flat-rect path.
- **FOV kicks** (`effects.fovEffects`): breath heat and wind rush push the FOV out, impacts
  and the freeze-frame punch in — eased, intensity-scaled, clamped to ±6%.
- **State rune HUD**: letter-boxes replaced by a 14-glyph thematic rune atlas with
  family-accent frames and fade-in labels when a rune first lights.
- Ability HUD icons upscaled to shaded 32×32 (Scale2x + gradient/rim pass); frost breath
  gains rime motes, water breath churns with bubbles.
- **Badge pilot**: Fire Drake's breath carries an `origins:badge` keybind hint to verify
  in-game before batching badges to all actives.

### Added — tests & docs
- `AmbienceCoverageTest` (every race has a routine or is explicitly quiet);
  `StaleAssetTest` gains overlay-texture and rune↔`RaceStateFlags` parity checks.
- `CLAUDE.md` documents the signature-shape system, 13 particles, 23 sounds, wing
  silhouettes, new config keys, the overlay/rune generators, and the badge pilot.

## [1.3.0] — 2026-07-02 — VFX & Race Presentation Pass

Foundation release for the presentation overhaul: custom particle/sound registries,
per-race wing textures, responsiveness fixes, and a test-coverage push.

### Added
- **`ModParticles` registry** with 6 custom identity particles (`rune_glyph`, `soul_wisp`,
  `fae_sparkle`, `ember_scale`, `frost_mote`, `venom_drip`) behind `RunicParticle`
  behaviors.
- **`ModSounds` registry** with 13 sound events curating vanilla audio via
  `"type": "event"` in `sounds.json` — bespoke audio can drop in without code changes.
- **Per-race wing textures** replacing shared family sheets.
- **Ability deny/ready cues**: the HUD pulses red when an active is used on cooldown
  (`AbilityDenyHandler`), and plays a ready ding when it comes back.
- Submerged/dry state flags for water-bound races.
- Six new test classes: `AbilityIconCoverageTest`, `ParticleAssetTest`,
  `RaceScaleRangeTest`, `SignatureCoverageTest`, `StaleAssetTest`, `WingCoverageTest`.

### Changed
- New config knobs: `ambient.particleDensity` and `effects.screenCueIntensity`.
- Pehkui height sync now reacts to config reloads.
- Breath cone polish pass.
- **Wings respond instantly to race switches** — `WingRenderLayer` resolves the wing type
  per-frame (`RaceHelper` memoizes per tick) instead of caching for up to 5 seconds.
- Per-family ability-ready ding pitch (`FamilyAccent.readyPitch()`); per-element breath and
  per-tier flap subtitles (previously one shared string each).
- `generate_icons.py` source-art path is no longer hardcoded to a specific home directory.

## [1.2.0] — 2026-07-01 — Full Audit Remediation

Every finding from the full bug/stability/balance audit (`AUDIT_REPORT.md`), fixed.

### Fixed — critical
- **Skeleton's Conscript the Dead now summons friendly Grave Servants** instead of hostile
  vanilla skeletons (`conscript_the_dead.json` pointed at `minecraft:skeleton`; the
  purpose-built ally entity was never referenced).
- **Arachnid's Web Snare trap actually triggers.** The trap block used `stepOn`, which never
  fires for a collision-less block; it now uses `entityInside` (pressure-plate pattern).
  Trap lifetime raised from 10s to 60s.
- **Crash hardening:** `check_interval: 0` in a third-party datapack power no longer causes a
  divide-by-zero server crash (`biome_affinity` / `scaling_attribute` clamp to ≥1).

### Fixed — broken weaknesses & passives
- **Canine and Dryad forest affinity works** — `forge:is_forest` does not exist in Forge
  1.20.1; both now use `minecraft:is_forest`, and `biome_affinity` warns once when a
  referenced biome tag is defined by nothing.
- **Lightweight knockback weaknesses are real.** Negative `knockback_resistance` modifiers
  clamp to 0 and did nothing; Celeron (1.3×), Avian (1.4×), Faerie (1.4×), and Sprite (1.5×)
  now take amplified knockback via a `LivingKnockBackEvent` handler driven by
  `RaceRegistry` metadata.
- **Moon Elf night regeneration exists** (heals half a heart every 5s at night) — the old
  subpower was a configured 0.0/0.0 no-op that the tooltip advertised anyway.

### Fixed — misfiring mechanics
- **Valen's shoulder-check is gated:** direct melee only (no arrows/tridents), hostile
  targets only (no players/pets/villagers), once per sprint. Previously it fired on every
  sprint attack against anything, at any range, enabling juggle-locks.
- **Reaper revival no longer burns its 30-minute cooldown on failure.** The cooldown is
  consumed only on a successful revival; the lifetime attempt counter (which silently ate
  legitimate revivals) is gone; the missing-dimension failure path now shows the rejection
  cue; the tooltip's "10 minutes" now says 30.
- **Tremor abilities no longer eat their cooldown while doing nothing** — the hidden
  sneaking/stone/underground gate inside `tremor_ping` is removed (Deep One Tremorsense,
  Terra Drake Seismic Breath).
- **Magi's Arcane Overflow requires 30 mana to activate** (new `has_mana` gate), instead of
  firing at 0 mana and draining into the negative.
- **Nine Lives no longer wastes its charge on void damage or `/kill`** (invulnerability-
  bypassing sources are excluded — Resistance V couldn't save you anyway).

### Changed — targeting & new mechanics
- **New `runic_races:afflict_hostiles` action**: all 11 offensive AoE actives (Rune of
  Warding, Arcane Overflow, Arcane Reflex, Frostbind, Foxfire Illusion, Siren's Charm,
  Infernal Wrath, Spectral Phase, Soul Harvest, Verdant Bloom, Web Snare) now hit only
  hostile mobs — never party members, pets, or villagers. Rune of Warding is finally the
  party ward its description promised.
- **Doc-promised mechanics implemented:** Arachnid/Serpen venomous melee (Poison I on
  direct hits), Blood Elf 20% melee lifesteal (taxed by their own −30% healing), Wraith's
  Spectral Phase drains 1 heart back, Wind Wyrm gains the advertised slow-fall drift when
  airborne and not gliding.

### Balance
- Demon: night attack bonus removed (fire/lava immunity stays the marquee).
- Sprite: impact rating corrected to 2 (its knockback weakness is now real).
- Serpen: Shed Skin cooldown 30s → 45s. Canine: hunger drain ×1.25 → ×1.4.
- Changeling: self-cancelling −0.5 luck weakness replaced with −10% attack damage.
- Primian: adaptation kill-stacks now require *different* mob types (no spawner farming),
  matching the documented behavior.

### Polish
- Dark Elf's daytime attack malus only applies under open sky (new
  `require_sky_exposure` option on `scaling_attribute`), matching its cave-dweller fantasy.
- Flap cooldown HUD icons now sweep the full dial (flap resource max = actual cooldown).
- Invisibility actives (Wraith/Kitsune/Serpen) no longer leak potion swirls from their
  companion buffs.
- VFX grammar normalized: Demon Wrath / Faerie Glamour / Galeforce Breath re-tiered from
  mis-labeled "mythic" to Major (≤60 particles); dragon-breath cone density trimmed;
  under-budget actives (Pounce, Mirror Shift, Wind Burst, Shed Skin, Shadowmeld, Mountain
  Leap) raised into the 30–60 band; sun/claustrophobia HUD runes now match the actual
  penalty conditions.
- Weakness damage-type coverage widened (tridents/thrown/stings for High Elf & Kitsune,
  fireballs for Ice Elf & Arachnid); Forge Blessing never duplicates an existing Unbreaking
  enchantment; Serpen's shed-skin sound is no longer a spider hiss.
- Removed 24 stale pre-overhaul origin models and an orphaned wing texture; fixed the
  example datapack's family id (`family_faeborne`); `origins` dependency now requires 1.10+;
  added a LICENSE file; removed the machine-specific `org.gradle.java.home` pin.

### Added — diagnostics
- `/runicraces validate` (op): cross-checks the race registry against loaded origins and
  powers — run it after editing race datapacks.
- `/runicraces state <player>` (op): dumps a player's effective race state (flags, cooldown
  resources, adaptation stacks, revival cooldown, integration sync).
- Five JUnit regression suites: registry↔data parity, cooldown resource IDs, power-JSON
  lint (tags, intervals, targeting), VFX budgets, and lang-duration consistency.

## [1.1.0] — 2026-06-15 — Audit Hardening & Build Fixes

A focused follow-up to the 1.0.0 overhaul: a full project audit pass plus the fixes it
surfaced. No gameplay or roster changes — every race, power, height, and balance value is
unchanged.

### Fixed
- **Resource gating no longer fails open on API drift.** When Iron's Spellbooks (mana) or
  Feather's Mod (stamina) is installed but its API call throws at runtime, `ManaHelper` /
  `StaminaHelper` now honor `failClosedWhenResourceModMissing` instead of always reporting
  "unlimited" (and log a single warning). Previously a version mismatch could silently hand
  out free mana-/stamina-gated abilities.
- **Trap auto-cleanup gate.** `TrapMarkerBlockEntity` used a broken bitmask (`& 19`) where a
  once-per-second check was intended; replaced with `% 20`.
- **Startup log accuracy.** Common setup now logs the real race/family counts (from
  `RaceRegistry`) instead of a hardcoded "24 races".

### Changed
- **Build:** Apotheosis now resolves via CurseMaven (`curse.maven:apotheosis-313970:6461960`),
  so a clean checkout compiles without a local Apotheosis jar.
- **Repo hygiene:** removed committed decompiled dependency `.class` files (`/io/`,
  `Dependencies/io/`) from version control and added them to `.gitignore`.

### Docs
- Version bumped to 1.1.0 across `gradle.properties`, `README.md`, `CLAUDE.md`, and the
  CurseForge description; corrected the README build note (Apotheosis/Pehkui/Feathers all
  resolve from Maven automatically).

## [1.0.0] — 2026-06-15 — The Great Overhaul

A complete, from-scratch replacement of the entire race roster. Every race is new, and
each is built on a single consistent contract: **one active ability, one passive strength,
and one weakness**, balanced to net ≈ 0.

### Added
- **7 families, 37 races** (replacing the old 6 families / 24 races):
  - **Human** — Primian, Celeron, Magi, Valen
  - **Elven** — High Elf, Dark Elf, Moon Elf, Blood Elf, Ice Elf
  - **Dwarven** — Deep One, Forge One, Frost One, Iron One, Sky One, Runic One
  - **Bestial** — Arachnid, Avian, Canine, Feline, Kitsune, Serpen
  - **Faeborne** — Changeling, Dryad, Sprite, Nymph, Faerie
  - **Undead** — Zombie, Skeleton, Wraith, Demon, Reaper
  - **Draconic** — Fire Drake, Ice Drake, Sea Serpen, Terra Drake, Volt Drake, Wind Wyrm
- **Elemental breath weapons**: `ConeBreathAction` gained a 6-element parameter
  (fire / frost / water / earth / shock / wind), powering all six drakes with distinct
  rider effects (ignite, freeze, drown-slow, mining-fatigue, stun, levitation-knockback).
- **New signature moments** (SFX + VFX + banner + screen cue): Reaper revival, Wraith
  Phase, Demon Wrath, Feline Nine Lives, Forge Blessing, Rune of Warding, Faerie Glamour,
  the six drake breaths, and wing-flap cues for Sprite / Faerie / Avian / Wind Wyrm.
- **Flight**: new `FAERIE_WINGS` and `AVIAN_WINGS`; flap-flight for Sprite, Faerie, Avian,
  and Wind Wyrm; gliding wings for the four elemental drakes.
- **Faeborne family accent** (teal) added as the 7th HUD color.
- 37 race icons sourced from the design art, plus per-race origins, powers, and a full
  localization pass; family icons reuse their first race's icon.
- **Per-race Pehkui heights** for all 37 races, clustered by family so a party reads at a
  glance: tiny fae (Sprite/Faerie 0.45–0.50), short stocky dwarves (0.68–0.74), tall lithe
  elves (1.04–1.08), looming undead (Demon 1.20, Reaper 1.10), and large drakes
  (up to Terra Drake 1.30). Range 0.45–1.30, applied via the registry-driven `race_scale` type.
- `tools/` static generators (`generate_races.py`, `generate_icons.py`, `build_lang.py`)
  that emit the committed data/icons/lang.

### Changed
- Family taxonomy: `mortal/fae/beast/underfolk/dragon/cursed` →
  `human/elven/dwarven/bestial/faeborne/undead/draconic`.
- Curios slot grants by family: Elven +necklace, Dwarven +belt, Faeborne +ring, Undead +charm.
- Integrations re-pointed to the new roster: Ars Nouveau mana/cost, Iron's Spellbooks
  spell damage, Curios slots, Apotheosis luck, Pehkui scaling, Feathers stamina.
- Banners standardized on the localized `runic_races:show_banner` / `signature_presentation`
  path; particle counts follow the Minor/Major/Mythic VFX tiers.
- `BALANCE.md`, `README.md`, and `CLAUDE.md` rewritten for the new roster.

### Removed
- All 24 previous races and their powers (Human, Halfling, Nomad, Giant-Blooded, Wood Elf,
  Wolfkin, Dragonborn, Catfolk, Minotaur, Serpentfolk, Mountain/Deep Dwarf, Goblin, Troll,
  Kobold, Wyvern-Blooded, Elder Drake, Vampire, Lycanthrope, Revenant, …) and the 6 old families.
- **Runic Skills** and **Spells 'n Gods (Runic Gods)** integrations dropped entirely — both
  removed as dependencies, along with their config toggles and the features they provided.

### Migration
- Players on a removed origin will be prompted to re-select a family and race on next load.
  Orphaned per-race NBT is harmless. No automatic old→new remap is provided.

## Earlier development

Pre-1.0 iterations (numbering was non-linear during development):
- **0.10.0** — Family/race two-layer selection, HUD fixes, and Origins Forge compatibility.
- **0.9.0** — Null-crash fixes, fail-open exploit fixes, modpack compat, centralized race registry.
- **1.1.0 (beta)** — Integration overhaul, icon HUD polish, and a race balance pass.
- **1.0.0 (beta)** — Icon-based cooldown HUD replacing the Origins bar HUD.
- **1.0.0 (initial)** — First release of Runic Races.
