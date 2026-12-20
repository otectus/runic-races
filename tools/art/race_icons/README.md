# Race & Ability Asset Ownership

Each generated asset path in `src/main/resources` has a single owning generator:

- `tools/generate_icons.py`: verifies the 37 original race portraits (`textures/item/<race>.png`)
  and item models (`models/item/<race>_icon.json`) as a read-only baseline (`--check`). Re-importing
  from external masters requires an explicit `--import-originals` with preflight validation of all
  37 inputs; `heritage_orb` and expansion/heritage assets are never modified or deleted.
- `tools/generate_expansion_art.py`: generates the 27 expansion and heritage race portraits and
  item models from the source PNGs stored in this directory (resized to 64×64 RGBA using Lanczos
  filtering), plus the 10 heritage ability icon pairs (64×64 painted and 16×16 pixel pack).
- `tools/generate_ability_icons.py`: generates the 60 master-backed ability icon pairs
  (64×64 painted and 16×16 pixel pack) from `tools/art/ability/*/*.webp`, plus
  `builtin_packs/pixel_abilities/pack.png`.
- `tools/generate_wings.py`: generates all 10 articulated wing atlases in `textures/entity/`.

## Expansion and heritage portrait sources

Source filenames in `tools/art/race_icons/` normalized to race IDs:

- `collosan.png` → `colossan.png`
- `sauiran.png` → `saurian.png`
- `crystal_dwarf.png` → `crystal_one.png`
- `moss_dwarf.png` → `moss_one.png`
- `mountain_dwarf.png` → `mountain_one.png`

The other twelve expansion names and the ten Orcish (`ashmaw`, `bloodtusk`, `craghide`,
`direfang`, `grimseer`) and Goblinoid (`gloomskulk`, `goldtooth`, `hobgoblin`,
`mirecap`, `sparkfinger`) icon sources are stored here with their race IDs as well.
These originals stay outside `src/main/resources` so only the resized textures are packaged
in the release JAR.
