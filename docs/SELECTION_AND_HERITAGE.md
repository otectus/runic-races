# Selection and Heritage Orb

Runic Races replaces Origins' single flat selection screen with a two-step **Heritage → Race** flow and provides a survival-craftable **Heritage Orb** so players can change their race without wiping separate class layers.

## Two-Layer Selection

Runic Races registers two Origins layers:

![Choose your Race Bestial lineage selector comparing Canine and Feline forms side by side](/screenshots/docs/runic-races/bestial-race-family-selector.webp "Pick individual species perks and trade-offs inside each racial family.")

| Layer ID | Order | Prompt Title | Purpose |
|---|---|---|---|
| `runic_races:family` | `0` | *Choose your heritage* | Choose one of the 9 heritage families (`family_human` through `family_goblinoid`). |
| `runic_races:race` | `10` | *Choose your Race* | Displays only the races belonging to your chosen heritage. |

If your modpack also adds a class layer (such as RunicClasses' `runicclasses:class` at order `20`), it runs cleanly after both Runic Races layers.

### Returning to Heritage (`< Back`)

On the **Choose your Race** screen, Runic Races injects a **`< Back`** button in the top-left corner (`8, 8`). Clicking **`< Back`** clears your tentative heritage choice on both client and server and returns directly to **Choose your heritage** without resetting the cursor.

### Clean Two-Layer Mode

By default, Runic Races enables a built-in datapack (`runic_races_clean_two_layer`) controlled by `origins.disableDefaultOriginLayer = true` in `config/runic_races/runic_races-common.toml`. This hides the vanilla `origins:origin` layer so new players only see Heritage and Race.

If you install other Origins add-ons that register into `origins:origin`, Runic Races logs a startup warning listing every hidden origin and tells you how to re-enable the default layer. See [Compatibility](COMPATIBILITY.md) and [Configuration](CONFIGURATION.md) for how to let other Origins add-ons coexist or inject foreign origins directly into a Runic Races family.

## The Nine Heritage Families

| Family ID | Display Name | Races | HUD Accent | Extra Curios Slot | Scale Range (Pehkui) | Core Theme |
|---|---|---|---|---|---|---|
| `runic_races:family_human` | Human | 6 | Gold (`#D4A235`) | None | `0.95` – `1.20` | Adaptable generalists, luck, stamina, and steady light |
| `runic_races:family_elven` | Elven | 8 | Magenta (`#D966D9`) | `+1 Necklace` | `1.04` – `1.08` | Arcane mastery, keen senses, ranged/elemental skill, frail bodies |
| `runic_races:family_dwarven` | Dwarven | 9 | Slate (`#8899AA`) | `+1 Belt` | `0.68` – `0.76` | Armored, subterranean miners, smiths, and steadfast defenders |
| `runic_races:family_bestial` | Bestial | 9 | Green (`#66C266`) | None | `0.85` – `1.15` | Predatory instincts, senses, mobility, and natural survival |
| `runic_races:family_faeborne` | Faeborne | 6 | Teal (`#55E0C0`) | `+1 Ring` | `0.45` – `0.95` | Wild magic, illusions, wings, and delicate frames |
| `runic_races:family_undead` | Undead | 8 | Purple (`#9B59D9`) | `+1 Charm` | `0.95` – `1.20` | Undeath immunities, night empowerment, and sunlight curses |
| `runic_races:family_draconic` | Draconic | 8 | Red (`#D94A2B`) | None | `1.08` – `1.30` | Elemental breath weapons, scaled hides, and flight lineages |
| `runic_races:family_orcish` | Orcish | 5 | Burnt Ochre (`#D87A2E`) | None | `1.08` – `1.22` | Broad-shouldered clan frontliners, shamans, and war-rites |
| `runic_races:family_goblinoid` | Goblinoid | 5 | Brass-Lime (`#A8CF38`) | None | `0.58` – `0.86` | Sappers, ambushers, bog-alchemists, and cohort tacticians |

## The Heritage Orb

The **Heritage Orb** (`runic_races:heritage_orb`) is the survival-friendly way to re-pick your heritage and race.

### Crafting Recipe

Shaped crafting recipe (`data/runic_races/recipes/heritage_orb.json`), also available under the **Tools & Utilities** creative tab:

```text
[Amethyst Shard]  [Lapis Lazuli]  [Amethyst Shard]
[Lapis Lazuli]    [Book]          [Lapis Lazuli]
[Amethyst Shard]  [Eye of Ender]  [Amethyst Shard]
```

**Ingredients:** `4x Amethyst Shard`, `3x Lapis Lazuli`, `1x Book`, `1x Eye of Ender`.

### How It Works

- **Re-opens only Heritage and Race:** Right-click the orb to clear `runic_races:family` and `runic_races:race`, synchronize your container, and reopen the selection GUI.
- **Preserves later layers:** Unlike Origins' own **Orb of Origin** (which empties *every* active layer including classes, and stays an operator/creative tool), the Heritage Orb leaves any higher layer—such as `runicclasses:class`—untouched.
- **Cannot be wasted mid-selection:** If either your heritage or race has not been confirmed yet, using the Heritage Orb fails with a red action-bar notice and keeps the item intact.
- **Consumption:** Consumed on successful activation in Survival and Adventure mode; preserved in Creative mode.

### What Happens When You Change Race

- **Integrations re-sync immediately:** Pehkui scales, Curios bonus slots (any items in removed slots are safely returned or dropped by Curios), Apotheosis luck modifiers, and Feather's max-feather pools update cleanly for your new race.
- **Safe resize protection:** If changing to a larger Pehkui race would collide with nearby blocks or the world border (checking full standing dimensions and loaded chunks), the resize defers until you step into an open space and grants 40 ticks of verified resize contact-damage protection (`inWall`, `cramming`) once resized.
- **Transient effects clear; cooldown debt persists:** Active wards, recovery fields, Starbound anchors, queued beats, trails, Reaper/Valen state, situational modifiers, and transient state flags from your old race are cleared atomically. Persisted cooldown debts for both J-path (`runic_races:expansion_cooldowns`) and A-path (`runic_races:legacy_cooldowns`) abilities continue ticking down while online even after you switch races and pause offline.
