# Runic Races — Balance Reference

## Power Budget per Race

Benefits and drawbacks are a design target, not a literal zero-sum formula or proof of balance. Every race has exactly
three powers: **one active** (cooldown-gated signature), **one passive positive**, and
**one weakness** (passive negative, usually a conditional vulnerability). `impact` (1–3)
rates intensity/uniqueness, not raw strength.

This is a design-side reference. The power JSON under
`src/main/resources/data/runic_races/powers/` is authoritative.

### Human — gold · generalists, fortune, versatility
| Race | Active | Passive | Weakness |
|------|--------|---------|----------|
| Primian | Stroke of Fortune (Luck/Abs/Speed) | +1♥, +1 luck, +5% spd, Adaptation stacks (new biomes/varied kills), Universal Palate (no food debuffs) | −10% magic, −5% melee |
| Celeron | Messenger's Dash (Speed III) | +12% spd, +10% atk spd | −2♥, 1.3× knockback taken |
| Magi | Arcane Overflow (AoE nova) | +15% magic | −2♥, +20% physical taken |
| Valen | Unbreakable Stand (Res III / Abs II / Slow I, 8s, 60s CD) | +2♥, +2 armor, KB resist, +10% melee, committed sprint shoulder-check (once per sprint, hostiles only) | −8% spd, −8% atk spd |

### Elven — magenta · arcane grace, frail bodies
| Race | Active | Passive | Weakness |
|------|--------|---------|----------|
| High Elf | Arcane Reflex (Abs+Res) | +15% magic, night vision | −2♥, +15% physical taken |
| Dark Elf | Shadowmeld (invis+spd) | night vision, +10% spd, +night dmg | −1♥, sun-weakened |
| Moon Elf | Moonlit Veil (invis/heal) | water breathing, night vision, night regeneration | −1.5♥, −10% magic, day-weak |
| Blood Elf | Blood Frenzy (Str I/Speed I 8s, Regen I 5s, 35s CD) | +10% melee, +10% magic, 20% melee lifesteal | −1.5♥, −30% healing (taxes the lifesteal too) |
| Ice Elf | Frostbind (AoE Slow III) | freeze-damage immune, +10% magic | +25% fire taken |

### Dwarven — slate · tough, subterranean, slow
| Race | Active | Passive | Weakness |
|------|--------|---------|----------|
| Deep One | Tremorsense (18b, 3s, 15s CD) | night vision, +2 armor, +20% mining everywhere | −5% spd, sun-dazzled (slow/weak in direct sun) |
| Forge One | Forge Blessing (Str/fire res) | 50% fire res, +2 armor, +10% melee, crafting proc (25% Unbreaking, 10-min CD) | −10% spd/atk, water-slow |
| Frost One | Glacial Resolve (Res/fire res) | freeze-damage immune, +2♥, +1 armor, cold-home | +25% fire, −5% spd |
| Iron One | Shield Wall (Res III/Abs) | +2♥, +3 armor, KB resist | −10% spd/atk, −10% magic |
| Sky One | Mountain Leap | no fall dmg, mountain-home, +1 armor | −1♥, cave claustrophobia |
| Runic One | Rune of Warding (self ward + slows hostiles) | +10% magic, +2 armor, +1 luck, crafting proc (15% Unbreaking I) | −2♥, −10% spd |

### Bestial — green · senses + agility, predatory
| Race | Active | Passive | Weakness |
|------|--------|---------|----------|
| Arachnid | Web Snare (trap + AoE slow) | poison immune, venomous melee (Poison I), no fall, sense | −1.5♥, +20% fire |
| Avian | Wind Burst | wings/glide, no fall, +10% spd, night vision | −2♥, 1.4× knockback taken, −10% melee |
| Canine | Howl of the Pack | scent, +12% spd, +10% melee, forest/taiga-home | +25% hunger, −2 armor |
| Feline | Pounce | Nine Lives (15 min, 5s Weakness on proc), night vision, +15% atk spd, no fall | −1.5♥, +30% damage while submerged |
| Kitsune | Foxfire Illusion | +15% magic, night vision, +10% spd | −2♥, +20% taken in daylight |
| Serpen | Shed Skin (cleanse, 45s CD) | venomous melee (Poison I), poison immune, hot-home | −1.5♥, +25% freeze |

### Faeborne — teal · magic + illusion, fragile, often winged
| Race | Active | Passive | Weakness |
|------|--------|---------|----------|
| Changeling | Mirror Shift (25s) | +10% spd, +1 luck | −1♥, −5% attack damage |
| Dryad | Verdant Bloom (4 HP heal + Regen II + AoE Slow II) | poison immune, forest, sun-heal | 2× fire damage (+100%) |
| Sprite | Phase Shift (burst + Invis/Speed II, 60s CD) | wings (1.5s flap), no fall, +20% spd, +10% atk spd | −3♥, 1.5× knockback taken |
| Nymph | Siren's Charm (pacify) | water breathing, +10% magic, water-biome home | −1.5♥, +20% fire, hot-biome slow |
| Faerie | Faerie Bargain (glamour) | wings, +15% magic, +15% spd, night vision | −2.5♥, +20% physical, 1.4× knockback taken |

### Undead — purple · undeath immunities, night power
| Race | Active | Passive | Weakness |
|------|--------|---------|----------|
| Zombie | Undying Hunger | +3♥, poison/hunger immune, KB resist | sun decay, −10% spd, −15% heal |
| Skeleton | Conscript the Dead (2 Grave Servants) | +10% atk spd, poison/hunger immune, water breathing | −2♥, +sun/fall damage |
| Wraith | Spectral Phase (phase + Wither I + independent 2 HP heal) | +night dmg, no fall, night vision | −2.5♥, sun-weak, +20% magic/indirectMagic |
| Demon | Infernal Wrath (hellfire) | fire immune, +15% melee, hot-biome home | +25% magic/indirectMagic, +20% submerged, −25% heal |
| Reaper | Soul Harvest (AoE Wither II + independent 4 HP heal/Regen) | revival (30-min CD, safe floor-checked destination), wither immune, +15% melee | −2♥, −50% healing, sun-weak |

### Draconic — red · elemental breath + scales + flight
| Race | Active | Passive | Weakness |
|------|--------|---------|----------|
| Fire Drake | Dragonfire Breath | fire immune, +3 armor, wings, hot | +35% cold/water, +hunger |
| Ice Drake | Frost Breath | freeze immune, +3 armor, wings, cold | +30% fire, +hunger |
| Sea Serpen | Tidal Breath | water breathing, +3 armor, ocean | +20% fire, dry-weak, −1♥ |
| Terra Drake | Seismic Breath | +4 armor, KB immune, mining, wings | −10% spd/atk, +hunger |
| Volt Drake | Lightning Breath | lightning immune, storm-charged (+10% atk spd in rain), +15% spd, wings | −1.5♥, +25% wet, sky-dependent |
| Wind Wyrm | Galeforce Breath | best wings, slow-fall drift, +15% spd, no fall | −2♥, cave-crippled |

## Integration Modifiers
- **Ars Nouveau** mana: best Magi/High Elf/Sprite/Faerie (+20%); worst Iron One (−15%), dwarven/draconic (−10%).
- **Apotheosis** luck (in `RaceRegistry`): Faerie (+1.0), Celeron/Deep One/Kitsune/Grimseer (+0.5); worst Wind Wyrm (−2.0); fire/ice/terra drakes, demon, reaper (−1.0); sea serpen/volt drake (−0.5). The four races with passive `+1` Luck (*Primian*, *Runic One*, *Changeling*, *Goldtooth*) default to `0.0` optional Apotheosis delta to prevent double-stacking (opt-in `integration.apotheosisAdditivePassiveLuck = true` restores legacy additive bonuses).
- **Iron's Spellbooks** spell damage: Magi +15%, Grimseer +12%, High Elf/Blood Elf/Kitsune/Demon +10%, Runic One/Mirecap +8%, casters +5%; Iron One/Valen/Bloodtusk −10%, Craghide −12%, Hobgoblin −15%. Races with generic `magic_bonus` are guarded against double-multiplying `magic`/`indirectMagic` spells.
- **Curios** slots: Elven +necklace, Dwarven +belt, Faeborne +ring, Undead +charm (Human, Bestial, Draconic, Orcish, and Goblinoid receive no extra slots).
- **Pehkui** heights: per-race `scale` in `RaceRegistry`, clustered by family — 0.45 (Sprite) / 0.50 (Faerie) → 1.30 (Terra Drake); goblinoids 0.58–0.86, dwarves ~0.70, elves ~1.06, orcish 1.08–1.22, drakes 1.10–1.30. Cosmetic + hitbox; jump height is auto-compensated for small races.

## Balance Principles
1. **Zero-sum within each race**: every benefit is offset by a comparable drawback.
2. **No universally best race**: each excels at some content and struggles with other.
3. **Diminishing racial advantage**: race matters most early; Skills/Gods/Gear dominate endgame.
4. **Counterplay for all drawbacks**: fire weakness → fire-res gear; sun weakness → helmets/underground; cave weakness → fight in the open.
5. **Multiplayer complementarity**: parties benefit from family diversity.
6. **Intentional cross-family echoes**: Ice Elf and Frost One share the freeze-immune/fire-vulnerable
   pairing on purpose — the same element expressed as an offense mage vs. an armored tank. Echoes are
   fine across families when the play pattern differs; twins within a niche are not.

## 1.7.0 & 1.7.5 additions

The roster now contains **64 races across 9 families**, retaining the 37 existing save identities and adding the 17 races from 1.7.0 plus 10 Orcish and Goblinoid races in 1.7.5. The [complete race reference](docs/RACES.md) records every race's active, passive, and weakness. Shared wards select one strongest applicable prevention per hit after armor and absorption. Nightborn and Moss One cap final healing after ordinary healing modifiers.

### Orcish — burnt ochre · heavy frontliners, war-rites, clan endurance
| Race | Active | Passive | Weakness |
|------|--------|---------|----------|
| Bloodtusk | Savage Cleave (3 Stamina, 5 HP AoE, 28s CD) | +10% melee, +20% KB resist (+50% <50% HP), +1 food | +20% projectile taken, −10% magic |
| Ashmaw | Cinder Slam (AoE fire/slow/weak + Fire Res, 30s CD) | +3 armor, +15% mining, −50% fire/blast taken | −8% spd; wet: −15% atk spd, +25% freeze/drown |
| Grimseer | Ancestral Drums (25 Mana, cleanse/regen/res + reveal/slow, 35s CD) | +1♥, +12% spell dmg, +15% mana, −10% cost | −10% atk spd, +20% magic/wither taken |
| Direfang | Harrier's Lunge (2 Stamina, 20s CD) | +12% sprint spd, creature sense, steppe +8% atk spd/+1 armor | +25% hunger; deep underground −10% mining/−8% spd |
| Craghide | Warlord's Bastion (Res II/Abs II + AoE knockback/weak, 38s CD) | +2♥, +2 armor toughness, +40% KB resist | −8% spd/atk spd, −20% swim, −12% spell dmg |

### Goblinoid — brass-lime · sappers, ambushers, alchemists, cohort tacticians
| Race | Active | Passive | Weakness |
|------|--------|---------|----------|
| Sparkfinger | Rigged Charge (blast snare + backstep/Speed II, 22s CD) | −50% explosion taken, +10% spd, −25% fall | −2♥, 1.25× KB taken, −10% melee |
| Gloomskulk | Smoke Skitter (2 Stamina, AoE blind/slow + invis/Speed II, 30s CD) | +12% atk spd, +12% night spd, sense, +15% low-light melee | −2♥, 1.3× KB taken, +20% sun taken |
| Mirecap | Noxious Flask (20 Mana, AoE poison/weak + cleanse/regen, 26s CD) | Venomous melee, poison/hunger immune, +8% spell dmg, bog +10% spd | −1.5♥, 1.25× KB taken, +35% fire taken |
| Goldtooth | Plunderer's Gambit (reveal/slow + Speed III/Haste II, 25s CD) | +1 luck, +12% spd, +15% mining | −2♥, 1.25× KB taken, +15% physical taken |
| Hobgoblin | Cohort Command (2 Stamina, ally Str/Spd + self Abs + reveal, 30s CD) | +2 armor, +10% atk spd, +8% melee, full poise | −15% spell dmg/mana, +15% cost/magic taken, +15% hunger |

For all 64 races' current executed values, see [All 64 Races](docs/RACES.md) and the [pack-author guide](docs/PACK_AUTHORS.md). Nymph does not provide charm AI, Wraith does not pass through solid blocks, and Runic One provides a self ward with hostile slowing. Unsupported legacy condition wrappers were repaired in 1.7.0 without changing their intended numerical values.
