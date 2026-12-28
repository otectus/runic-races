# Commands

Runic Races registers a single root command, `/runicraces`, with subcommands for players and server operators.

## Command Reference

| Command | Permission Level | Target / Context | Effect |
|---|---|---|---|
| `/runicraces list` | `0` (All players) | Any source | Lists all 64 playable races grouped under the 9 heritage families in family accent colors. |
| `/runicraces info` | `0` (All players) | Player only | Displays your selected race ID. For 1.7.0 expansion races (`AbilityService`), also reports ability kind, cooldown (`current/max` ticks), current ability state, active ticks, charges, ward capacity, environment flags (`dry`, `cold`, `sun`), and effective tuning parameters. |
| `/runicraces info <player>` | `2` (Operator) | Any source | Displays the `/runicraces info` breakdown for the specified online player. |
| `/runicraces debug` | `2` (Operator) | Player only | Prints your live attribute totals (`Health`, `Armor`, `Speed`, `Attack`, `Attack Speed`, `Knockback Resist`, `Luck`) after all racial and equipment modifiers. |
| `/runicraces validate` | `2` (Operator) | Any source (console-safe) | Cross-checks all 64 entries in `RaceRegistry` against Origins' and Apoli's loaded dynamic registries. Reports missing origins, duplicate power holders, origins without 3 bound powers, dangling power IDs, missing bound cooldown timers, A-path vs J-path active factory mismatches, extra origins in the `runic_races` namespace, and warnings if `failClosedWhenResourceModMissing = false` while Iron's Spellbooks or Feather's Mod is missing. Run this after `/reload` when editing datapacks. |
| `/runicraces state <player>` | `2` (Operator) | Any source (console-safe) | Dumps a player's race and family, `RaceStateFlags` bitfield (`0x...` plus flag names), Primian adaptation stack count, Reaper revival remaining cooldown, `last_synced_race`, and every `runic_races:*_cooldown_timer` value on their Apoli power container. |
| `/runicraces diagnostics` | `2` (Operator) | Any source (console-safe) | Prints aggregated server performance counters (`RRMetrics`) over the current window (counts and per-second rates for race-state packets and flag transitions, cooldown decay steps, delta packets/entries/recipients/bytes, full syncs from decay, ability snapshot packets/bytes, shaped particle emissions/points/packets, delayed presentation beats scheduled/delivered/dropped, candidate scans, LOS raycasts, target/support/control cancellations, integration syncs, Pehkui resize retries, and modifier writes) alongside sizes of all per-player tracked maps (`race-state players`, `race memos`, `ability sessions`, `active wards`, `legacy cooldown players`, `pending breaks`, `proc debounce players`, `flap guards`, `queued beats`, `pending cooldown syncs`). |
| `/runicraces diagnostics reset` | `2` (Operator) | Any source (console-safe) | Resets all `/runicraces diagnostics` counters and starts a fresh measurement window. |

## Related Vanilla & Origins Commands

- **Re-open selection as an operator:** `/origin gui <player>` (or `/origin gui <player> runic_races:family` / `runic_races:race`) opens Origins' selection GUI for an online player.
- **Set a race directly as an operator:** `/origin set <player> runic_races:family runic_races:family_<family>` followed by `/origin set <player> runic_races:race runic_races:<race>`.
- **Reload datapack overrides:** `/reload` refreshes power JSONs, tags, and custom `runic_races:racial_ability` / `racial_traits` values; follow with `/runicraces validate` to confirm everything parsed cleanly.
- **Toggle Clean Two-Layer Mode on an existing world:** First set `origins.disableDefaultOriginLayer = false` in `config/runic_races/runic_races-common.toml` and restart so the built-in pack is no longer marked required, then run `/datapack disable "runic_races_clean_two_layer"` (or `/datapack enable "runic_races_clean_two_layer"`).
