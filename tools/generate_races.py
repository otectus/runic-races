#!/usr/bin/env python3
"""
Runic Races data generator.

Emits static Origins/Apoli JSON (origins, powers, layers) for the 64-race / 9-family
roster into src/main/resources, plus a race_lang.json fragment consumed by the en_us
merge step. This is an authoring aid only — it is NOT wired into the Gradle build; the
committed JSON it produces is the authoritative, hand-written-equivalent data.

All JSON shapes are copied verbatim from existing working power files so field names
and the `runic_races:<race>/<file>_cooldown_timer` resource-id convention stay exact.

Run from repo root:  python3 tools/generate_races.py
"""
import argparse, json, os, shutil, tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
parser = argparse.ArgumentParser(description="Generate race data, or compare semantic output without modifying the checkout.")
parser.add_argument("--output-root", type=Path, default=REPO)
parser.add_argument("--check", action="store_true")
args = parser.parse_args()
temporary = tempfile.TemporaryDirectory(prefix="runic-races-") if args.check else None
OUTPUT = Path(temporary.name) if temporary else args.output_root.resolve()

NS = "runic_races"
ROOT = str(OUTPUT / "src/main/resources/data" / NS)
POWERS = os.path.join(ROOT, "powers")
ORIGINS = os.path.join(ROOT, "origins")
LAYERS = os.path.join(ROOT, "origin_layers")

# Accumulates every lang key we mint, written to tools/race_lang.json.
LANG = {}

# ---------------------------------------------------------------- builders
def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")

def eff(effect, dur, amp=0, particles=True):
    return {"type": "origins:apply_effect", "effect": {
        "effect": "minecraft:" + effect, "duration": dur, "amplifier": amp,
        "is_ambient": False, "show_particles": particles, "show_icon": True}}

def vel(x=0.0, y=0.0, z=0.0, space="local"):
    return {"type": "origins:add_velocity", "x": x, "y": y, "z": z, "space": space}

def heal(amount):
    return {"type": "origins:heal", "amount": amount}

def cone(element, rng, angle, dmg, fire):
    return {"type": "runic_races:cone_breath", "range": rng, "half_angle_degrees": angle,
            "damage": dmg, "fire_seconds": fire, "element": element}

def tremor(radius, ticks):
    return {"type": "runic_races:tremor_ping", "radius": radius, "duration_ticks": ticks}

def glow(radius, ticks):
    return {"type": "runic_races:glow_hostiles", "radius": radius, "duration_ticks": ticks}

def summon(entity, count, dur, radius=2.5):
    return {"type": "runic_races:summon_minion", "entity": entity, "count": count,
            "duration_ticks": dur, "radius": radius}

def place_trap(ticks, kind=None):
    o = {"type": "runic_races:place_trap", "duration_ticks": ticks}
    if kind:
        o["kind"] = kind
    return o

def checked_place_trap(ticks, kind="web", success_action=None, denial_action=None):
    o = {"type": "runic_races:checked_place_trap", "duration_ticks": ticks, "kind": kind}
    if success_action is not None:
        o["success_action"] = success_action
    if denial_action is not None:
        o["denial_action"] = denial_action
    return o

def checked_summon_minion(entity, count, dur, radius=2.5, success_action=None, denial_action=None):
    o = {"type": "runic_races:checked_summon_minion", "entity": entity, "count": count,
         "duration_ticks": dur, "radius": radius, "success_action": success_action}
    if denial_action is not None:
        o["denial_action"] = denial_action
    return o

def safe_velocity(success_action, denial_action=None):
    o = {"type": "runic_races:safe_velocity", "success_action": success_action}
    if denial_action is not None:
        o["denial_action"] = denial_action
    return o

def paid_cast(resource, amount, cooldown_resource, success_action, denial_action):
    return {"type": "runic_races:paid_cast", "resource": resource, "amount": amount,
            "cooldown_resource": cooldown_resource, "success_action": success_action,
            "denial_action": denial_action}

def clear_cat(cat):
    return {"type": "runic_races:clear_effects_by_category", "category": cat}

def consume_mana(amount):
    return {"type": "runic_races:consume_mana", "amount": amount}

def consume_stamina(amount):
    return {"type": "runic_races:consume_stamina", "amount": amount}

def buff_allies(radius, target_effects, include_self=True, players_only=True):
    return {"type": "runic_races:buff_allies", "radius": radius,
            "effects": [{"effect": "minecraft:" + e, "duration_ticks": d, "amplifier": a}
                        for (e, d, a) in target_effects],
            "include_self": include_self, "players_only": players_only}

def show_banner(key, color, bold=True):
    return {"type": "runic_races:show_banner", "translation_key": key, "args": [], "color": color, "bold": bold}

def signature(key):
    return {"type": "runic_races:signature_presentation", "key": key}

def sound(s, vol, pitch):
    return {"type": "origins:play_sound", "sound": s, "volume": vol, "pitch": pitch}

def particles(p, count, speed=0.3, sx=0.6, sy=0.8, sz=0.6):
    # Bare names default to the minecraft namespace; pass "runic_races:x" for custom particles.
    pid = p if ":" in p else "minecraft:" + p
    return {"type": "origins:spawn_particles", "particle": pid, "count": count,
            "speed": speed, "spread": {"x": sx, "y": sy, "z": sz}}

def afflict(radius, target_effects=(), set_fire=None, damage=None, knockback=None):
    # Offensive AoE via the mod's own hostile-filtered action.
    o = {"type": "runic_races:afflict_hostiles", "radius": radius,
         "effects": [{"effect": "minecraft:" + e, "duration_ticks": d, "amplifier": a}
                     for (e, d, a) in target_effects]}
    if set_fire:
        o["set_on_fire_seconds"] = set_fire
    if damage:
        o["damage"] = damage
    if knockback:
        o["knockback"] = knockback
    return o

def cooldown_subpowers(resource_id, cd, step=10):
    # step: ticks per decay beat (same total duration; flap timers use 5). The decay step is
    # runic_races:cooldown_decay -- origins:change_resource's exact mutation, but it sends the
    # owner and trackers the changed value instead of re-syncing the whole power container.
    # Activation keeps origins:change_resource (see active_power), so casts still hydrate fully.
    timer = {"type": "origins:resource", "min": 0, "max": cd, "start_value": 0,
             "hud_render": {"should_render": False,
                            "sprite_location": "origins:textures/gui/resource_bar.png", "bar_index": 2},
             "min_action": None, "max_action": None}
    decay = {"type": "origins:action_over_time", "interval": step,
             "entity_action": {"type": "origins:if_else",
                               "condition": {"type": "origins:resource", "resource": resource_id,
                                             "comparison": ">", "compare_to": 0},
                               "if_action": {"type": "%s:cooldown_decay" % NS, "resource": resource_id,
                                             "change": -step}}}
    return timer, decay

def active_power(race, file, cd, actions, name, desc, cost=None, require_movement=False, wrapper=None):
    rid = "%s:%s/%s_cooldown_timer" % (NS, race, file)
    timer, decay = cooldown_subpowers(rid, cd)
    full = list(actions) + [{"type": "origins:change_resource", "resource": rid, "change": cd}]
    condition = {"type": "origins:resource", "resource": rid, "comparison": "==", "compare_to": 0}

    body = {"type": "origins:and", "actions": full}
    if wrapper is not None:
        body = wrapper(body)
    if cost is not None:
        resource, amount = cost
        if resource == "stamina":
            denial = {"type": "runic_races:show_banner",
                      "translation_key": "message.runic_races.ability.no_stamina_ability",
                      "color": "red", "bold": True}
        else:
            denial = {"type": "runic_races:show_banner",
                      "translation_key": "message.runic_races.ability.no_mana",
                      "color": "red", "bold": True,
                      **({"learning_hint": "message.runic_races.learning.arcane_overflow_mana"}
                         if race == "magi" else {})}
        body = paid_cast(resource, amount, rid, body, denial)
    if require_movement:
        body = safe_velocity(body)

    # Apoli's active_self defaults to an internal one-tick cooldown and stamps it when
    # the power is gained. These powers already have an explicit resource cooldown;
    # disable the redundant gate so a same-tick first press is not silently swallowed.
    active = {"type": "origins:active_self", "cooldown": 0,
              "key": {"key": "key.origins.primary_active", "continuous": False},
              "condition": condition,
              "entity_action": body}
    LANG["power.%s.%s.%s.name" % (NS, race, file)] = name
    LANG["power.%s.%s.%s.description" % (NS, race, file)] = desc
    # No "subpowers" index key: Apoli's origins:multiple treats EVERY key it does not reserve
    # (type/name/description/hidden/condition(s)/loading_priority/*:conditions) as a subpower to
    # decode, so an index array is not merely redundant, it is a decode failure -- see `bundle`.
    return {"type": "origins:multiple",
            "name": "power.%s.%s.%s.name" % (NS, race, file),
            "description": "power.%s.%s.%s.description" % (NS, race, file),
            "cooldown_timer": timer, "cooldown_decay": decay, "active_ability": active,
            **({"badges": [{"sprite": "origins:textures/gui/badge/active.png", "text": "power.runic_races.fire_drake.dragonfire_breath.badge"}]}
               if race == "fire_drake" and file == "dragonfire_breath" else {})}

# ---- passive / weakness subpower helpers
def attr_sub(attribute, op, value, name):
    return {"type": "origins:attribute",
            "modifier": {"attribute": attribute, "operation": op, "value": value, "name": name}}

def health(value, name):   return attr_sub("minecraft:generic.max_health", "addition", value, name)
def speed(value, name):    return attr_sub("minecraft:generic.movement_speed", "multiply_total", value, name)
def atk_dmg(value, name):  return attr_sub("minecraft:generic.attack_damage", "multiply_total", value, name)
def atk_spd(value, name):  return attr_sub("minecraft:generic.attack_speed", "multiply_total", value, name)
def armor(value, name):    return attr_sub("minecraft:generic.armor", "addition", value, name)
def armor_toughness(value, name): return attr_sub("minecraft:generic.armor_toughness", "addition", value, name)
def swim_speed(value, name): return attr_sub("forge:swim_speed", "multiply_total", value, name)
def kb_resist(value, name):return attr_sub("minecraft:generic.knockback_resistance", "addition", value, name)
def luck(value, name):     return attr_sub("minecraft:generic.luck", "addition", value, name)
def racial_traits(values): return {"type": "runic_races:racial_traits", "values": values}

def imm(effect):
    return {"type": "origins:effect_immunity", "effect": "minecraft:" + effect}

def night_vision():
    return {"type": "origins:night_vision", "strength": 1.0}

def dmg_taken_fire(value):
    return {"type": "origins:modify_damage_taken",
            "damage_condition": {"type": "origins:fire"},
            "modifier": {"operation": "multiply_total_multiplicative", "value": value}}

def fire_immunity():
    # Negate all DamageTypeTags.IS_FIRE (fire, lava, magma, fireball) via verified origins:fire.
    return dmg_taken_fire(-1.0)

def magic_bonus(value):
    return {"type": "origins:modify_damage_dealt",
            "damage_condition": {"type": "origins:or", "conditions": [
                {"type": "origins:name", "name": "magic"},
                {"type": "origins:name", "name": "indirectMagic"}]},
            "modifier": {"operation": "multiply_total_multiplicative", "value": value}}

def elytra():
    return {"type": "origins:elytra_flight", "render_elytra": False}

def biome_aff(race, file, home_tag, sb=0.0, db=0.0, hostile_tag=None, sp=0.0, dp=0.0, asb=0.0, ab=0.0):
    # hostile_* and zero-valued keys are only emitted when non-zero.
    o = {"type": "runic_races:biome_affinity",
         "name": "power.%s.%s.%s.name" % (NS, race, file),
         "description": "power.%s.%s.%s.description" % (NS, race, file),
         "home_biome_tag": home_tag}
    if sb: o["speed_bonus"] = sb
    if db: o["damage_bonus"] = db
    if asb: o["attack_speed_bonus"] = asb
    if ab: o["armor_bonus"] = ab
    if hostile_tag:
        o["hostile_biome_tag"] = hostile_tag
        if sp: o["speed_penalty"] = sp
        if dp: o["damage_penalty"] = dp
    o["check_interval"] = 40
    return o

def scaling(race, file, attribute, day, night, op="multiply_total", require_sky=False):
    o = {"type": "runic_races:scaling_attribute",
         "name": "power.%s.%s.%s.name" % (NS, race, file),
         "description": "power.%s.%s.%s.description" % (NS, race, file),
         "attribute": attribute, "day_value": day, "night_value": night,
         "operation": op, "check_interval": 40}
    if require_sky:
        o["require_sky_exposure"] = True
    return o

def cond_attr(attribute, op, value, name, condition):
    return {"type": "origins:conditioned_attribute",
            "modifier": {"attribute": attribute, "operation": op, "value": value, "name": name},
            "condition": condition}

def heal_over_time(interval, amount, condition):
    return {"type": "origins:action_over_time", "interval": interval,
            "entity_action": {"type": "origins:if_else", "condition": condition,
                              "if_action": {"type": "origins:heal", "amount": amount}}}

def resource_holder(resource_id, cd):
    # a bare cooldown resource + decay (Java reads/sets it). Used by feline nine lives.
    return cooldown_subpowers(resource_id, cd)

# damage conditions / states (RR-017: shared direct-sunlight and night predicates)
SUN_COND = {"type": "runic_races:racial_environment", "predicate": "sunlight"}
NIGHT_COND = {"type": "runic_races:racial_environment", "predicate": "night"}
WATER_COND = {"type": "origins:submerged_in", "fluid": "minecraft:water"}
NO_SKY_COND = {"type": "origins:exposed_to_sky", "inverted": True}
COLD_NAMES = ["freeze"]
HOLY_NAMES = ["magic", "indirectMagic"]

def dmg_taken_self(condition, value):
    return {"type": "origins:modify_damage_taken", "condition": condition,
            "modifier": {"operation": "multiply_total_multiplicative", "value": value}}

def dmg_taken_type(names, value):
    conds = [{"type": "origins:name", "name": n} for n in names]
    dc = conds[0] if len(conds) == 1 else {"type": "origins:or", "conditions": conds}
    return {"type": "origins:modify_damage_taken", "damage_condition": dc,
            "modifier": {"operation": "multiply_total_multiplicative", "value": value}}

def sun_dot(dps=1.0):
    return {"type": "origins:damage_over_time", "interval": 20, "damage": dps, "damage_easy": dps,
            "damage_type": "minecraft:on_fire", "condition": SUN_COND}

def exhaustion(value):
    return {"type": "origins:modify_exhaustion",
            "modifier": {"operation": "multiply_total_multiplicative", "value": value}}

def bundle(race, file, name, desc, specs):
    """specs: list of (subpower_key, dict).

    Deliberately emits no "subpowers" index. Apoli's origins:multiple decodes every non-reserved
    key of the object as a subpower, so an index array of strings is handed to the subpower codec
    and fails it -- the whole power then loads only partially, logged once per file per world load
    as `Power "runic_races:<race>/<file>" will only be partially loaded: Failed to read fields: Not
    a JSON object: [...]`. The subpowers are the object-valued keys; there is nowhere to declare
    them and nothing that wants them declared.
    """
    out = {"type": "origins:multiple",
           "name": "power.%s.%s.%s.name" % (NS, race, file),
           "description": "power.%s.%s.%s.description" % (NS, race, file)}
    for k, v in specs:
        out[k] = v
    LANG["power.%s.%s.%s.name" % (NS, race, file)] = name
    LANG["power.%s.%s.%s.description" % (NS, race, file)] = desc
    return out

# v1.4.0: actives whose presentation moved into SignatureRegistry (Java). For these,
# present() keeps registering the banner lang string (the registry entry reuses the
# same message.<ns>.<race>.<file> key) but emits a single signature_presentation
# action instead of banner/sound/particle JSON. Sounds/parts args are ignored —
# the authoritative recipe lives in SignatureRegistry.java.
PRESENT_SIG = {
    ("primian", "stroke_of_fortune"): "PRIMIAN_FORTUNE",
    ("celeron", "messengers_dash"): "CELERON_DASH",
    ("magi", "arcane_overflow"): "MAGI_OVERFLOW",
    ("valen", "unbreakable_stand"): "VALEN_STAND",
    ("high_elf", "arcane_reflex"): "HIGH_ELF_REFLEX",
    ("dark_elf", "shadowmeld"): "DARK_ELF_SHADOWMELD",
    ("moon_elf", "moonlit_veil"): "MOON_ELF_VEIL",
    ("blood_elf", "blood_frenzy"): "BLOOD_ELF_FRENZY",
    ("ice_elf", "frostbind"): "ICE_ELF_FROSTBIND",
    ("deep_one", "tremorsense"): "DEEP_ONE_TREMOR",
    ("frost_one", "glacial_resolve"): "FROST_ONE_RESOLVE",
    ("iron_one", "shield_wall"): "IRON_ONE_SHIELD_WALL",
    ("sky_one", "mountain_leap"): "SKY_ONE_LEAP",
    ("arachnid", "web_snare"): "ARACHNID_WEB_SNARE",
    ("avian", "wind_burst"): "AVIAN_WIND_BURST",
    ("canine", "howl_of_the_pack"): "CANINE_HOWL",
    ("feline", "pounce"): "FELINE_POUNCE",
    ("kitsune", "foxfire_illusion"): "KITSUNE_FOXFIRE",
    ("serpen", "shed_skin"): "SERPEN_SHED",
    ("changeling", "mirror_shift"): "CHANGELING_MIRROR",
    ("dryad", "verdant_bloom"): "DRYAD_BLOOM",
    ("sprite", "phase_shift"): "SPRITE_PHASE",
    ("nymph", "sirens_charm"): "NYMPH_CHARM",
    ("zombie", "undying_hunger"): "ZOMBIE_HUNGER",
    ("skeleton", "conscript_the_dead"): "SKELETON_CONSCRIPT",
    ("reaper", "soul_harvest"): "REAPER_HARVEST",
    ("bloodtusk", "savage_cleave"): "BLOODTUSK_SAVAGE_CLEAVE",
    ("ashmaw", "cinder_slam"): "ASHMAW_CINDER_SLAM",
    ("grimseer", "ancestral_drums"): "GRIMSEER_ANCESTRAL_DRUMS",
    ("direfang", "harriers_lunge"): "DIREFANG_HARRIERS_LUNGE",
    ("craghide", "warlords_bastion"): "CRAGHIDE_WARLORDS_BASTION",
    ("sparkfinger", "rigged_charge"): "SPARKFINGER_RIGGED_CHARGE",
    ("gloomskulk", "smoke_skitter"): "GLOOMSKULK_SMOKE_SKITTER",
    ("mirecap", "noxious_flask"): "MIRECAP_NOXIOUS_FLASK",
    ("goldtooth", "plunderers_gambit"): "GOLDTOOTH_PLUNDERERS_GAMBIT",
    ("hobgoblin", "cohort_command"): "HOBGOBLIN_COHORT_COMMAND",
}

def present(race, file, color, text, sounds=(), parts=()):
    key = "message.%s.%s.%s" % (NS, race, file)
    LANG[key] = text
    sig_key = PRESENT_SIG.get((race, file))
    if sig_key:
        return [signature(sig_key)]
    return [show_banner(key, color)] + list(sounds) + list(parts)

def sig(key):
    return [signature(key)]

NOFALL = dmg_taken_type(["fall"], -1.0)

DISPLAY = {
    "primian": "Primian", "celeron": "Celeron", "magi": "Magi", "valen": "Valen",
    "high_elf": "High Elf", "dark_elf": "Dark Elf", "moon_elf": "Moon Elf",
    "blood_elf": "Blood Elf", "ice_elf": "Ice Elf",
    "deep_one": "Deep One", "forge_one": "Forge One", "frost_one": "Frost One",
    "iron_one": "Iron One", "sky_one": "Sky One", "runic_one": "Runic One",
    "arachnid": "Arachnid", "avian": "Avian", "canine": "Canine", "feline": "Feline",
    "kitsune": "Kitsune", "serpen": "Serpen",
    "changeling": "Changeling", "dryad": "Dryad", "sprite": "Sprite", "nymph": "Nymph", "faerie": "Faerie",
    "zombie": "Zombie", "skeleton": "Skeleton", "wraith": "Wraith", "demon": "Demon", "reaper": "Reaper",
    "fire_drake": "Fire Drake", "ice_drake": "Ice Drake", "sea_serpen": "Sea Serpen",
    "terra_drake": "Terra Drake", "volt_drake": "Volt Drake", "wind_wyrm": "Wind Wyrm",
    "bloodtusk": "Bloodtusk", "ashmaw": "Ashmaw", "grimseer": "Grimseer",
    "direfang": "Direfang", "craghide": "Craghide",
    "sparkfinger": "Sparkfinger", "gloomskulk": "Gloomskulk", "mirecap": "Mirecap",
    "goldtooth": "Goldtooth", "hobgoblin": "Hobgoblin",
}
FAMILY_CAP = {"human": "Human", "elven": "Elven", "dwarven": "Dwarven", "bestial": "Bestial",
              "faeborne": "Faeborne", "undead": "Undead", "draconic": "Draconic",
              "orcish": "Orcish", "goblinoid": "Goblinoid"}
FAMILY_FIRST = {"human": "primian", "elven": "high_elf", "dwarven": "deep_one", "bestial": "arachnid",
                "faeborne": "changeling", "undead": "zombie", "draconic": "fire_drake",
                "orcish": "ashmaw", "goblinoid": "sparkfinger"}
FAMILY_ORDER = {"human": 10, "elven": 20, "dwarven": 30, "bestial": 40, "faeborne": 50,
                "undead": 60, "draconic": 70, "orcish": 80, "goblinoid": 90}
FAMILY_RACES = {f: [] for f in FAMILY_ORDER}

def wings_specs(race, file, flap_cd=None):
    # flap_cd: per-race flap cooldown (ticks) for the flap resource, or falsy for glide-only wings.
    specs = [("elytra_flight", elytra())]
    if flap_cd:
        rid = "%s:%s/%s_flap_cooldown_timer" % (NS, race, file)
        t, d = cooldown_subpowers(rid, flap_cd, step=5)
        specs += [("flap_cooldown_timer", t), ("flap_cooldown_decay", d)]
    return specs

def emit(race, family, order, impact, origin_desc, active, passive, weakness):
    """active/passive/weakness are (file, obj) tuples."""
    for file, obj in (active, passive, weakness):
        write_json(os.path.join(POWERS, race, file + ".json"), obj)
    powers = ["%s:%s/%s" % (NS, race, p[0]) for p in (active, passive, weakness)]
    origin = {"icon": {"item": "%s:%s_icon" % (NS, race)}, "order": order, "impact": impact,
              "name": "origin.%s.%s.name" % (NS, race),
              "description": "origin.%s.%s.description" % (NS, race),
              "powers": powers}
    write_json(os.path.join(ORIGINS, race + ".json"), origin)
    LANG["origin.%s.%s.name" % (NS, race)] = "%s (%s)" % (DISPLAY[race], FAMILY_CAP[family])
    LANG["origin.%s.%s.description" % (NS, race)] = origin_desc
    LANG["item.%s.%s_icon" % (NS, race)] = DISPLAY[race] + " Icon"
    FAMILY_RACES[family].append(race)

# =================================================================== HUMAN
emit("primian", "human", 100, 1,
     "The first humans: fortune, charisma, and boundless adaptability incarnate; the world quietly bends toward them.",
     ("stroke_of_fortune",
      active_power("primian", "stroke_of_fortune", 2000,
                   [eff("luck", 200, 1), eff("absorption", 160, 0), eff("speed", 160, 0)]
                   + present("primian", "stroke_of_fortune", "gold", "Fortune favors you!",
                             [sound("minecraft:entity.player.levelup", 0.7, 1.4)],
                             [particles("totem_of_undying", 30, 0.5), particles("happy_villager", 15, 0.2)]),
                   "Stroke of Fortune",
                   "Fortune surges: gain Luck II for 10s, Absorption I for 8s, and Speed I for 8s. 100-second cooldown.")),
     ("boundless_adaptability",
      bundle("primian", "boundless_adaptability", "Boundless Adaptability",
             "+2 HP (+1 heart), +1 Luck, and +5% movement speed. You adapt to new surroundings, gaining a brief speed boost as you explore.",
             [("health", health(2.0, "Primian Vitality")), ("luck", luck(1.0, "Primian Fortune")),
              ("speed", speed(0.05, "Primian Swiftness"))])),
     ("jack_of_all_trades",
      bundle("primian", "jack_of_all_trades", "Jack of All Trades",
             "Master of none: -10% magic damage and -5% melee damage. You hold no elemental affinity.",
             [("magic_penalty", magic_bonus(-0.10)), ("melee_penalty", atk_dmg(-0.05, "Generalist Melee Penalty"))])))

emit("celeron", "human", 101, 1,
     "Swift, witty wanderers of the messenger god's line; they prize speed, truth, and the open road.",
     ("messengers_dash",
      active_power("celeron", "messengers_dash", 500,
                   [vel(z=1.6, y=0.3), eff("speed", 80, 2)]
                   + present("celeron", "messengers_dash", "yellow", "You blur into motion!",
                             [sound("minecraft:entity.player.attack.sweep", 0.5, 1.4)],
                             [particles("cloud", 20, 0.2), particles("crit", 12, 0.3)]),
                   "Messenger's Dash",
                   "Dash forward (requires being unmounted and awake) and gain Speed III for 4s. 25-second cooldown.",
                   require_movement=True)),
     ("fleet_and_sure",
      bundle("celeron", "fleet_and_sure", "Fleet & Sure",
             "+12% movement speed and +10% attack speed. The road never tires you.",
             [("speed", speed(0.12, "Celeron Speed")), ("attack_speed", atk_spd(0.10, "Celeron Quickness"))])),
     ("featherweight_frame",
      bundle("celeron", "featherweight_frame", "Featherweight Frame",
             "-4 HP (-2 hearts) and +30% knockback taken.",
             [("health", health(-4.0, "Featherweight Health"))])))

emit("magi", "human", 102, 2,
     "Humans birthed from raw magic — Primian descendants who survived lethal arcane overexposure; magic flows where blood should.",
     ("arcane_overflow",
      active_power("magi", "arcane_overflow", 900,
                   [eff("strength", 160, 1),
                    afflict(6, [("weakness", 120, 1), ("glowing", 120, 0)])]
                   + present("magi", "arcane_overflow", "light_purple", "Arcane energy floods out!",
                             [sound("minecraft:block.amethyst_block.chime", 0.7, 1.2),
                              sound("minecraft:entity.illusioner.cast_spell", 0.5, 1.0)],
                             [particles("enchant", 40, 0.4, 2.0, 1.0, 2.0), particles("witch", 18, 0.2, 1.5, 1.0, 1.5)]),
                   "Arcane Overflow",
                   "Release an arcane nova: gain Strength II for 8s while hostiles within 6 blocks in sight receive Weakness II and Glowing I for 6s. Costs 30 Mana when Iron's Spellbooks is present (free if absent). 45-second cooldown.",
                   cost=("mana", 30))),
     ("woven_of_magic",
      bundle("magi", "woven_of_magic", "Woven of Magic",
             "+15% magic damage. Your body is suffused with arcane power.",
             [("magic", magic_bonus(0.15))])),
     ("volatile_vessel",
      bundle("magi", "volatile_vessel", "Volatile Vessel",
             "-4 HP (-2 hearts) and +20% ordinary physical and projectile damage taken (magical damage is unaffected).",
             [("health", health(-4.0, "Volatile Health")),
              ("phys", racial_traits({"physical_extra": 0.20}))])))

emit("valen", "human", 103, 2,
     "Valiant, honorable humans of unbending strength — the immovable rock that corners a foe — living in equilibrium with nature.",
     ("unbreakable_stand",
      active_power("valen", "unbreakable_stand", 1200,
                   [eff("resistance", 160, 2), eff("absorption", 160, 1), eff("slowness", 160, 0)]
                   + present("valen", "unbreakable_stand", "gold", "You stand immovable!",
                             [sound("minecraft:entity.iron_golem.attack", 0.6, 0.9),
                              sound("minecraft:block.anvil.land", 0.4, 1.2)],
                             [particles("crit", 30, 0.2), particles("enchanted_hit", 12, 0.2)]),
                   "Unbreakable Stand",
                   "Plant yourself: gain Resistance III, Absorption II, and Slowness I for 8s. 60-second cooldown.")),
     ("fortitude",
      bundle("valen", "fortitude", "Fortitude",
             "+4 HP (+2 hearts), +2 armor, +40% knockback resistance, +10% melee damage, and your first landed sprinting melee hit per sprint staggers the foe with extra knockback.",
             [("health", health(4.0, "Valen Fortitude")), ("armor", armor(2.0, "Valen Armor")),
              ("kb", kb_resist(0.4, "Valen Stability")), ("melee", atk_dmg(0.10, "Valen Strength"))])),
     ("stalwart_not_swift",
      bundle("valen", "stalwart_not_swift", "Stalwart, Not Swift",
             "-8% movement speed and -8% attack speed. Heavy and deliberate.",
             [("speed", speed(-0.08, "Stalwart Slowness")), ("attack_speed", atk_spd(-0.08, "Stalwart Heft"))])))

def amphibious_breathing():
    return {"type": "runic_races:amphibious_breathing"}


# =================================================================== ELVEN
emit("high_elf", "elven", 200, 2,
     "Ancient, disciplined masters of arcane tradition; proud keepers of old magic.",
     ("arcane_reflex",
      active_power("high_elf", "arcane_reflex", 800,
                   [eff("absorption", 100, 1), eff("resistance", 100, 0),
                    afflict(4, [("weakness", 60, 0)])]
                   + present("high_elf", "arcane_reflex", "light_purple", "Arcane wards flare to life!",
                             [sound("minecraft:block.amethyst_block.chime", 0.7, 1.4)],
                             [particles("enchant", 35, 0.3, 1.0, 1.2, 1.0)]),
                   "Arcane Reflex",
                   "Snap up an arcane shield: gain Absorption II and Resistance I for 5s, while hostiles within 4 blocks in sight receive Weakness I for 3s. 40-second cooldown.")),
     ("arcane_mastery",
      bundle("high_elf", "arcane_mastery", "Arcane Mastery",
             "+15% magic damage and night vision. Centuries of study made manifest.",
             [("magic", magic_bonus(0.15)), ("night_vision", night_vision())])),
     ("fragile_grace",
      bundle("high_elf", "fragile_grace", "Fragile Grace",
             "-4 HP (-2 hearts) and +15% ordinary physical and projectile damage taken (magical damage is unaffected).",
             [("health", health(-4.0, "Fragile Health")),
              ("phys", racial_traits({"physical_extra": 0.15}))])))

emit("dark_elf", "elven", 201, 2,
     "Secretive masters of shadow and intrigue from moonless caverns; assassins who answer betrayal without mercy.",
     ("shadowmeld",
      active_power("dark_elf", "shadowmeld", 900,
                   [eff("invisibility", 120, 0, False), eff("speed", 120, 1)]
                   + present("dark_elf", "shadowmeld", "dark_purple", "You melt into shadow.",
                             [sound("minecraft:entity.illusioner.mirror_move", 0.6, 0.8)],
                             [particles("smoke", 22, 0.1), particles("squid_ink", 10, 0.05)]),
                   "Shadowmeld",
                   "Vanish into shadow: gain Invisibility I and Speed II for 6s. 45-second cooldown.")),
     ("children_of_darkness",
      bundle("dark_elf", "children_of_darkness", "Children of Darkness",
             "Night vision, +10% movement speed, and melee attack damage scales from -5% by day to +10% at night under open sky.",
             [("night_vision", night_vision()), ("speed", speed(0.10, "Shadow Step")),
              ("night_power", scaling("dark_elf", "children_of_darkness", "generic.attack_damage", -0.05, 0.10,
                                      require_sky=True))])),
     ("sunlight_sensitivity",
      bundle("dark_elf", "sunlight_sensitivity", "Sunlight Sensitivity",
             "-2 HP (-1 heart), and in direct sunlight (uncovered head, open sky, clear daylight) move 10% slower and deal 10% less melee damage.",
             [("health", health(-2.0, "Sun-Averse Health")),
              ("sun_slow", cond_attr("minecraft:generic.movement_speed", "multiply_total", -0.10,
                                     "Sunlight Sluggishness", SUN_COND)),
              ("sun_weak", cond_attr("minecraft:generic.attack_damage", "multiply_total", -0.10,
                                     "Sunlight Weakness", SUN_COND))])))

emit("moon_elf", "elven", 202, 2,
     "Graceful elves bound to moonlight and tides; seers and silvered spellcasters, gentle yet dangerous beneath the stars.",
     ("moonlit_veil",
      active_power("moon_elf", "moonlit_veil", 1000,
                   [eff("invisibility", 120, 0, False), eff("slow_falling", 200, 0),
                    eff("regeneration", 100, 0), heal(4.0)]
                   + present("moon_elf", "moonlit_veil", "aqua", "Moonlight enfolds you.",
                             [sound("minecraft:block.amethyst_block.chime", 0.6, 1.6),
                              sound("minecraft:entity.allay.ambient_with_item", 0.4, 1.0)],
                             [particles("end_rod", 35, 0.15, 0.8, 1.2, 0.8), particles("snowflake", 12, 0.1)]),
                   "Moonlit Veil",
                   "Draw a veil of moonlight: gain Invisibility I for 6s, Slow Falling I for 10s, Regeneration I for 5s, and heal 4 HP. 50-second cooldown.")),
     ("tidecallers_grace",
      bundle("moon_elf", "tidecallers_grace", "Tidecaller's Grace",
             "Breathe on land and underwater, see in the dark, and heal 1 HP every 5s during actual nighttime in cycling natural dimensions.",
             [("water_breathing", amphibious_breathing()),
              ("night_vision", night_vision()),
              ("night_regen", {"type": "origins:action_over_time",
                               "name": "power.%s.moon_elf.tidecallers_grace.name" % NS,
                               "description": "power.%s.moon_elf.tidecallers_grace.description" % NS,
                               "interval": 100,
                               "condition": NIGHT_COND,
                               "entity_action": {"type": "origins:heal", "amount": 1.0}})])),
     ("waning_by_day",
      bundle("moon_elf", "waning_by_day", "Waning by Day",
             "-3 HP (-1.5 hearts), -10% magic damage, and -8% melee damage in direct sunlight.",
             [("health", health(-3.0, "Waning Health")), ("magic", magic_bonus(-0.10)),
              ("day_weak", cond_attr("minecraft:generic.attack_damage", "multiply_total", -0.08,
                                     "Daylight Waning", SUN_COND))])))

emit("blood_elf", "elven", 203, 2,
     "Proud elves of crimson rites and bloodcraft; relentless survivors who pay power's price in blood.",
     ("blood_frenzy",
      active_power("blood_elf", "blood_frenzy", 700,
                   [eff("strength", 160, 0), eff("speed", 160, 0), eff("regeneration", 100, 0)]
                   + present("blood_elf", "blood_frenzy", "dark_red", "Crimson power surges!",
                             [sound("minecraft:entity.ravager.roar", 0.5, 1.6),
                              sound("minecraft:entity.warden.heartbeat", 0.6, 1.2)],
                             [particles("damage_indicator", 40, 0.2, 0.6, 1.0, 0.6), particles("crimson_spore", 15, 0.1)]),
                   "Blood Frenzy",
                   "Ignite a crimson surge: gain Strength I and Speed I for 8s, and Regeneration I for 5s. 35-second cooldown.")),
     ("bloodcraft",
      bundle("blood_elf", "bloodcraft", "Bloodcraft",
             "+10% melee damage, +10% magic damage, and direct melee hits restore 20% of actual health damage dealt (before healing modifiers).",
             [("melee", atk_dmg(0.10, "Bloodcraft Strength")), ("magic", magic_bonus(0.10))])),
     ("price_of_power",
      bundle("blood_elf", "price_of_power", "Price of Power",
             "-3 HP (-1.5 hearts) and -30% healing received. Power always has its price.",
             [("health", health(-3.0, "Blood Price")),
              ("healing", {"type": "origins:modify_healing",
                           "modifier": {"operation": "multiply_total_multiplicative", "value": -0.30}})])))

emit("ice_elf", "elven", 204, 2,
     "Cold, disciplined elves of glacial halls and northern lights; frost-mages and wardens, patient and steadfast.",
     ("frostbind",
      active_power("ice_elf", "frostbind", 800,
                   [afflict(6, [("slowness", 120, 2)]), eff("speed", 80, 0)]
                   + present("ice_elf", "frostbind", "aqua", "Frost erupts around you!",
                             [sound("minecraft:block.glass.break", 0.6, 0.8),
                              sound("minecraft:block.powder_snow.break", 0.6, 1.2)],
                             [particles("runic_races:frost_mote", 40, 0.2, 2.0, 1.0, 2.0), particles("item_snowball", 12, 0.2)]),
                   "Frostbind",
                   "Loose a frost nova: hostiles within 6 blocks in sight receive Slowness III for 6s while you gain Speed I for 4s. 40-second cooldown.")),
     ("winters_child",
      bundle("ice_elf", "winters_child", "Winter's Child",
             "Immune to freezing, +10% magic damage, and +6% movement speed with +5% damage in cold biomes (-6% movement speed in hot biomes).",
             [("freeze_imm", dmg_taken_type(COLD_NAMES, -1.0)), ("magic", magic_bonus(0.10)),
              ("cold_home", biome_aff("ice_elf", "winters_child", "forge:is_cold", 0.06, 0.05,
                                      "forge:is_hot", -0.06, 0.0))])),
     ("cold_blooded",
      bundle("ice_elf", "cold_blooded", "Cold-Blooded",
             "+25% fire and lava damage taken. Heat is your undoing.",
             [("fire", dmg_taken_fire(0.25))])))

def break_speed(value):
    return {"type": "origins:modify_break_speed",
            "modifier": {"operation": "multiply_total_multiplicative", "value": value}}

# =================================================================== DWARVEN
emit("deep_one", "dwarven", 300, 1,
     "Ancient dwarves of the world's lowest halls where sunlight is legend; unmatched miners with darkvision and stubborn will.",
     ("tremorsense",
      active_power("deep_one", "tremorsense", 300,
                   [tremor(18.0, 60)]
                   + present("deep_one", "tremorsense", "gray", "The stone reveals all.",
                             [sound("minecraft:entity.warden.heartbeat", 0.7, 0.8)],
                             [particles("crit", 30, 0.1, 1.0, 0.1, 1.0)]),
                   "Tremorsense",
                   "Read the stone: reveal hostiles within 18 blocks through walls for 3s. 15-second cooldown.")),
     ("deep_dweller",
      bundle("deep_one", "deep_dweller", "Deep Dweller",
             "Darkvision, +2 armor, immunity to Mining Fatigue, and +20% block break speed everywhere.",
             [("night_vision", night_vision()), ("armor", armor(2.0, "Deep Plating")),
              ("mining_fatigue_imm", imm("mining_fatigue")), ("mining", break_speed(0.20))])),
     ("sunlight_blindness",
      bundle("deep_one", "sunlight_blindness", "Sun-Dazzled",
             "-5% movement speed always; in direct sunlight, move an additional 10% slower and deal 10% less melee damage.",
             [("slow", speed(-0.05, "Stocky Gait")),
              ("sun_slow", cond_attr("minecraft:generic.movement_speed", "multiply_total", -0.10,
                                     "Surface Glare", SUN_COND)),
              ("sun_weak", cond_attr("minecraft:generic.attack_damage", "multiply_total", -0.10,
                                     "Sun-Dazzled", SUN_COND))])))

emit("forge_one", "dwarven", 301, 2,
     "Dwarves born to hammer and heat; master smiths whose work outlasts its maker, proven in fire.",
     ("forge_blessing",
      active_power("forge_one", "forge_blessing", 1000,
                   [eff("strength", 200, 0), eff("fire_resistance", 200, 0)] + sig("FORGE_BLESSING"),
                   "Forge Blessing",
                   "Call the forge's fire into your body: gain Strength I and Fire Resistance I for 10s. 50-second cooldown.")),
     ("ironhand_smith",
      bundle("forge_one", "ironhand_smith", "Ironhand Smith",
             "50% less fire and lava damage taken, +2 armor, +10% melee damage, and crafting an enchantable item without Unbreaking has a 25% chance to imbue Unbreaking I (with a 30% roll within that for Unbreaking II; 10-minute cooldown after a proc).",
             [("fire_resist", dmg_taken_fire(-0.50)), ("armor", armor(2.0, "Smith's Plate")),
              ("melee", atk_dmg(0.10, "Hammer Arm"))])),
     ("stone_heavy",
      bundle("forge_one", "stone_heavy", "Stone-Heavy",
             "-10% movement speed and -10% attack speed; move an additional 20% slower while submerged in water.",
             [("speed", speed(-0.10, "Stone Weight")), ("attack_speed", atk_spd(-0.10, "Heavy Swing")),
              ("water_slow", cond_attr("minecraft:generic.movement_speed", "multiply_total", -0.20,
                                       "Sinks Like Stone", WATER_COND))])))

emit("frost_one", "dwarven", 302, 2,
     "Hardy dwarves of glacial halls and bitter winds; cold-immune survivors whose hearts burn warm beneath frost.",
     ("glacial_resolve",
      active_power("frost_one", "glacial_resolve", 1100,
                   [eff("resistance", 160, 1), eff("fire_resistance", 160, 0)]
                   + present("frost_one", "glacial_resolve", "aqua", "Frost steels your resolve!",
                             [sound("minecraft:block.beacon.activate", 0.5, 0.7),
                              sound("minecraft:block.powder_snow.break", 0.6, 0.9)],
                             [particles("snowflake", 35, 0.2, 0.8, 1.0, 0.8), particles("item_snowball", 10, 0.1)]),
                   "Glacial Resolve",
                   "Dig in against the cold: gain Resistance II and Fire Resistance I for 8s. 55-second cooldown.")),
     ("frostborn",
      bundle("frost_one", "frostborn", "Frostborn",
             "Immune to freezing, +4 HP (+2 hearts), +1 armor, and +6% movement speed with +5% damage in cold biomes (-6% movement speed in hot biomes).",
             [("freeze_imm", dmg_taken_type(COLD_NAMES, -1.0)), ("health", health(4.0, "Frost Vitality")),
              ("armor", armor(1.0, "Rimeplate")),
              ("cold_home", biome_aff("frost_one", "frostborn", "forge:is_cold", 0.06, 0.05,
                                      "forge:is_hot", -0.06, 0.0))])),
     ("forged_for_cold",
      bundle("frost_one", "forged_for_cold", "Forged for Cold",
             "+25% fire and lava damage taken and -5% movement speed. Heat unmakes you.",
             [("fire", dmg_taken_fire(0.25)), ("speed", speed(-0.05, "Cold Limbs"))])))

emit("iron_one", "dwarven", 303, 2,
     "Stern, battle-hardened dwarves of fortress-holds; tough as forged plate, made to stand where others break.",
     ("shield_wall",
      active_power("iron_one", "shield_wall", 900,
                   [eff("resistance", 120, 2), eff("absorption", 120, 1)]
                   + present("iron_one", "shield_wall", "gray", "You raise an unbreakable guard!",
                             [sound("minecraft:item.shield.block", 0.7, 0.8),
                              sound("minecraft:block.anvil.place", 0.4, 1.0)],
                             [particles("crit", 30, 0.2), particles("enchanted_hit", 10, 0.2)]),
                   "Shield Wall",
                   "Raise an unbreakable guard: gain Resistance III and Absorption II for 6s. 45-second cooldown.")),
     ("forged_to_endure",
      bundle("iron_one", "forged_to_endure", "Forged to Endure",
             "+4 HP (+2 hearts), +3 armor, and +50% knockback resistance.",
             [("health", health(4.0, "Iron Vitality")), ("armor", armor(3.0, "Fortress Plate")),
              ("kb", kb_resist(0.5, "Immovable"))])),
     ("heavy_as_the_mountain",
      bundle("iron_one", "heavy_as_the_mountain", "Heavy as the Mountain",
             "-10% movement speed, -10% attack speed, and -10% magic damage.",
             [("speed", speed(-0.10, "Mountain Weight")), ("attack_speed", atk_spd(-0.10, "Ponderous Swing")),
              ("magic", magic_bonus(-0.10))])))

emit("sky_one", "dwarven", 304, 2,
     "Proud mountain dwarves of wind-cut citadels above the clouds; sure-footed climbers and sharp-eyed sentries of the heights.",
     ("mountain_leap",
      active_power("sky_one", "mountain_leap", 400,
                   [vel(y=1.0, z=0.4), eff("slow_falling", 120, 0), eff("speed", 80, 0)]
                   + present("sky_one", "mountain_leap", "white", "You bound across the peaks!",
                             [sound("minecraft:entity.player.attack.sweep", 0.4, 1.5)],
                             [particles("cloud", 30, 0.2)]),
                   "Mountain Leap",
                   "Bound high (requires being unmounted and awake), gaining Slow Falling I for 6s and Speed I for 4s. 20-second cooldown.",
                   require_movement=True)),
     ("sure_footed_sentinel",
      bundle("sky_one", "sure_footed_sentinel", "Sure-Footed Sentinel",
             "Immune to fall damage, +1 armor, and +10% movement speed with +5% damage in mountain biomes.",
             [("no_fall", NOFALL), ("armor", armor(1.0, "Sentinel Mail")),
              ("mountain_home", biome_aff("sky_one", "sure_footed_sentinel", "forge:is_mountain", 0.10, 0.05))])),
     ("thin_air_lungs",
      bundle("sky_one", "thin_air_lungs", "Thin-Air Lungs",
             "-2 HP (-1 heart); without open sky overhead, move 10% slower and take +10% damage.",
             [("health", health(-2.0, "Thin-Air Health")),
              ("cave_slow", cond_attr("minecraft:generic.movement_speed", "multiply_total", -0.10,
                                      "Claustrophobia", NO_SKY_COND)),
              ("cave_weak", dmg_taken_self(NO_SKY_COND, 0.10))])))

emit("runic_one", "dwarven", 305, 3,
     "Dwarves steeped in stone-carved runes; rune-smiths who bind power into steel and stone, keepers of old knowledge.",
     ("rune_of_warding",
      active_power("runic_one", "rune_of_warding", 1200,
                   [eff("resistance", 160, 1), eff("regeneration", 160, 0), afflict(6, [("slowness", 80, 1)])]
                   + sig("RUNIC_WARD"),
                   "Rune of Warding",
                   "Inscribe a personal ward of stone: gain Resistance II and Regeneration I for 8s while hostiles within 6 blocks in sight receive Slowness II for 4s. 60-second cooldown.")),
     ("runebound",
      bundle("runic_one", "runebound", "Runebound",
             "+10% magic damage, +2 armor, +1 Luck, and crafting an enchantable item without Unbreaking has a 15% chance to imbue Unbreaking I (10-minute cooldown after a proc).",
             [("magic", magic_bonus(0.10)), ("armor", armor(2.0, "Runed Plate")),
              ("luck", luck(1.0, "Rune Fortune"))])),
     ("bound_by_tradition",
      bundle("runic_one", "bound_by_tradition", "Bound by Tradition",
             "-4 HP (-2 hearts) and -10% movement speed. A scholar, not a warrior.",
             [("health", health(-4.0, "Scholar's Frailty")), ("speed", speed(-0.10, "Ponderous Study"))])))

# =================================================================== BESTIAL
emit("arachnid", "bestial", 400, 2,
     "Patient weavers born of silk and shadow who read the world through vibration; venomous, precise, oath-bound.",
     ("web_snare",
      active_power("arachnid", "web_snare", 700,
                   [checked_place_trap(1200, kind="web",
                                       denial_action=show_banner("message.runic_races.denied.trap_partial", "yellow", bold=False)),
                    afflict(5, [("slowness", 120, 3)]), eff("slow_falling", 100, 0)]
                   + present("arachnid", "web_snare", "white", "You cast a snaring web!",
                             [sound("minecraft:entity.spider.ambient", 0.6, 1.2),
                              sound("minecraft:block.wool.place", 0.5, 0.8)],
                             [particles("crit", 30, 0.2, 1.5, 0.8, 1.5)]),
                   "Web Snare",
                   "Cast a web: hostiles within 5 blocks in sight are slowed by Slowness IV for 6s, you gain Slow Falling I for 5s, and a 60s web trap is placed underfoot when space permits. 35-second cooldown.")),
     ("weavers_senses",
      bundle("arachnid", "weavers_senses", "Weaver's Senses",
             "Poison immunity, +10% attack speed, immune to fall damage, direct melee hits inflict Poison, and periodic vibration-sense reveals hostiles within 8 blocks for 6s every 5s.",
             [("poison_imm", imm("poison")), ("attack_speed", atk_spd(0.10, "Spider Quickness")),
              ("no_fall", NOFALL),
              ("vibration", {"type": "origins:action_over_time", "interval": 100,
                             "entity_action": glow(8.0, 120)})])),
     ("fragile_carapace",
      bundle("arachnid", "fragile_carapace", "Fragile Carapace",
             "-3 HP (-1.5 hearts) and +20% fire and lava damage taken. Spiders fear flame.",
             [("health", health(-3.0, "Fragile Shell")), ("fire", dmg_taken_fire(0.20))])))

emit("avian", "bestial", 401, 2,
     "Proud, sharp-eyed folk of skyborne blood; scouts and storm-watchers bound to wind and song.",
     ("wind_burst",
      active_power("avian", "wind_burst", 400,
                   [vel(y=1.1), eff("slow_falling", 140, 0), eff("speed", 80, 0)]
                   + present("avian", "wind_burst", "aqua", "You burst skyward!",
                             [sound("minecraft:entity.phantom.flap", 0.4, 1.4)],
                             [particles("cloud", 24, 0.2), particles("poof", 8, 0.1)]),
                   "Wind Burst",
                   "Beat your wings for a skyward burst (requires being unmounted and awake), gaining Slow Falling I for 7s and Speed I for 4s. 20-second cooldown.",
                   require_movement=True)),
     ("skyborne",
      bundle("avian", "skyborne", "Skyborne",
             "Feathered wings for gliding flight and powered flaps (1.75s cooldown), immune to fall damage, +10% movement speed, and night vision.",
             wings_specs("avian", "skyborne", 35)
             + [("no_fall", NOFALL), ("speed", speed(0.10, "Swift Flight")), ("night_vision", night_vision())])),
     ("hollow_bones",
      bundle("avian", "hollow_bones", "Hollow Bones",
             "-4 HP (-2 hearts), +40% knockback taken, and -10% melee damage. A light, hollow frame.",
             [("health", health(-4.0, "Hollow Frame")),
              ("melee", atk_dmg(-0.10, "Weak Grip"))])))

emit("canine", "bestial", 402, 1,
     "Loyal, resilient folk of wolf and hound blood; pack-bound hunters and trackers.",
     ("howl_of_the_pack",
      active_power("canine", "howl_of_the_pack", 900,
                   [eff("strength", 200, 0), eff("speed", 200, 0), glow(14.0, 200)]
                   + present("canine", "howl_of_the_pack", "green", "Your howl rallies the pack!",
                             [sound("minecraft:entity.wolf.howl", 0.8, 1.0) if False else sound("minecraft:entity.wolf.growl", 0.8, 0.8)],
                             [particles("crit", 30, 0.2), particles("note", 10, 0.3)]),
                   "Howl of the Pack",
                   "Howl: gain Strength I and Speed I for 10s, and mark nearby hostiles within 14 blocks for 10s. 45-second cooldown.")),
     ("pack_hunter",
      bundle("canine", "pack_hunter", "Pack Hunter",
             "+12% movement speed, night vision, +10% melee damage, scent trails toward nearby wounded hostiles, and +6% movement speed with +5% damage in forest and taiga biomes.",
             [("speed", speed(0.12, "Pack Speed")), ("night_vision", night_vision()),
              ("melee", atk_dmg(0.10, "Hunter's Bite")),
              ("forest_home", biome_aff("canine", "pack_hunter", "minecraft:is_forest", 0.06, 0.05)),
              ("taiga_home", biome_aff("canine", "pack_hunter", "minecraft:is_taiga", 0.06, 0.05))])),
     ("ravenous",
      bundle("canine", "ravenous", "Ravenous",
             "+25% hunger exhaustion and -2 armor. Always hungry, thin of hide.",
             [("hunger", exhaustion(0.25)), ("armor", armor(-2.0, "Thin Hide"))])))

emit("feline", "bestial", 403, 2,
     "Graceful, instinctive folk of catlike blood; agile night-stalkers whose elegance hides predatory confidence.",
     ("pounce",
      active_power("feline", "pounce", 300,
                   [vel(z=1.5, y=0.5), eff("strength", 60, 0)]
                   + present("feline", "pounce", "gold", "You pounce!",
                             [sound("minecraft:entity.cat.hiss", 0.6, 1.5),
                              sound("minecraft:entity.player.attack.sweep", 0.4, 1.2)],
                             [particles("crit", 24, 0.3), particles("sweep_attack", 6, 0.2)]),
                   "Pounce",
                   "Leap forward at your prey (requires being unmounted and awake) and gain Strength I for 3s. 15-second cooldown.",
                   require_movement=True)),
     ("nine_lives",
      bundle("feline", "nine_lives", "Nine Lives & Night Eyes",
             "Cheat fatal non-bypass damage once every 15 minutes, returning at 2 HP with Resistance V (2s), Regeneration II (3s), and Weakness II (5s). Also gain night vision, +15% attack speed, and fall damage immunity.",
             [("cooldown_timer", cooldown_subpowers("%s:feline/nine_lives_cooldown_timer" % NS, 18000)[0]),
              ("cooldown_decay", cooldown_subpowers("%s:feline/nine_lives_cooldown_timer" % NS, 18000)[1]),
              ("night_vision", night_vision()), ("attack_speed", atk_spd(0.15, "Feline Quickness")),
              ("no_fall", NOFALL)])),
     ("hydrophobia",
      bundle("feline", "hydrophobia", "Hydrophobia",
             "-3 HP (-1.5 hearts) and +30% damage taken while submerged in water.",
             [("health", health(-3.0, "Lithe Frame")), ("water", dmg_taken_self(WATER_COND, 0.30))])))

emit("kitsune", "bestial", 404, 3,
     "Clever fox-spirits of enchanted blood; illusionists and wandering sages whose charm and hidden fire grow with age.",
     ("foxfire_illusion",
      active_power("kitsune", "foxfire_illusion", 800,
                   [eff("invisibility", 120, 0, False), eff("speed", 120, 1, False),
                    afflict(5, [("blindness", 80, 0), ("slowness", 80, 1)])]
                   + present("kitsune", "foxfire_illusion", "light_purple", "Foxfire wreathes you!",
                             [sound("minecraft:entity.allay.ambient_with_item", 0.6, 1.4),
                              sound("minecraft:block.fire.ambient", 0.5, 1.5)],
                             [particles("soul_fire_flame", 40, 0.2, 1.0, 1.2, 1.0), particles("enchant", 18, 0.3)]),
                   "Foxfire Illusion",
                   "Vanish in foxfire: gain Invisibility I and Speed II for 6s while hostiles within 5 blocks in sight receive Blindness I and Slowness II for 4s. 40-second cooldown.")),
     ("spirit_of_the_fox",
      bundle("kitsune", "spirit_of_the_fox", "Spirit of the Fox",
             "+15% magic damage, night vision, and +10% movement speed.",
             [("magic", magic_bonus(0.15)), ("night_vision", night_vision()), ("speed", speed(0.10, "Fox Step"))])),
     ("untamed_spirit",
      bundle("kitsune", "untamed_spirit", "Untamed Spirit",
             "-4 HP (-2 hearts) and +20% damage taken in direct sunlight. A spirit-frail body.",
             [("health", health(-4.0, "Spirit Frailty")),
              ("daylight", dmg_taken_self(SUN_COND, 0.20))])))

emit("serpen", "bestial", 405, 2,
     "Calm, dangerous folk of snake blood; venomous mystics and assassins who strike with the quiet power of the coiled strike.",
     ("shed_skin",
      active_power("serpen", "shed_skin", 900,
                   [clear_cat("harmful"), eff("invisibility", 100, 0, False), eff("speed", 100, 0, False)]
                   + present("serpen", "shed_skin", "green", "You shed your skin.",
                             [sound("minecraft:entity.cat.hiss", 0.5, 0.6)],
                             [particles("item_slime", 22, 0.1), particles("smoke", 10, 0.1)]),
                   "Shed Skin",
                   "Slither free: cleanse harmful status effects and gain Invisibility I and Speed I for 5s. 45-second cooldown.")),
     ("venomous_coil",
      bundle("serpen", "venomous_coil", "Venomous Coil",
             "Poison immunity, direct melee hits inflict Poison, +10% movement speed, night vision, and +6% movement speed with +5% damage in hot biomes (-6% movement speed in cold biomes).",
             [("poison_imm", imm("poison")), ("speed", speed(0.10, "Coiled Speed")),
              ("night_vision", night_vision()),
              ("hot_home", biome_aff("serpen", "venomous_coil", "forge:is_hot", 0.06, 0.05,
                                     "forge:is_cold", -0.06, 0.0))])),
     ("cold_blooded",
      bundle("serpen", "cold_blooded", "Cold-Blooded",
             "-3 HP (-1.5 hearts) and +25% freezing damage taken; the cold dulls your blood.",
             [("health", health(-3.0, "Lean Coils")), ("cold", dmg_taken_type(COLD_NAMES, 0.25))])))

# =================================================================== FAEBORNE
emit("changeling", "faeborne", 500, 2,
     "Mysterious shapeshifters who wear faces like masks; spies and infiltrators free to define themselves beyond blood.",
     ("mirror_shift",
      active_power("changeling", "mirror_shift", 500,
                   [eff("invisibility", 120, 0, False), eff("speed", 100, 0)]
                   + present("changeling", "mirror_shift", "light_purple", "You slip behind a borrowed face.",
                             [sound("minecraft:entity.illusioner.mirror_move", 0.6, 1.0)],
                             [particles("smoke", 20, 0.1), particles("portal", 12, 0.2)]),
                   "Mirror Shift",
                   "Slip away behind a glamour: gain Invisibility I for 6s and Speed I for 5s. 25-second cooldown.")),
     ("manyfaces",
      bundle("changeling", "manyfaces", "Manyfaces",
             "+10% movement speed and +1 Luck. You wear whatever face the moment needs.",
             [("speed", speed(0.10, "Fluid Step")), ("luck", luck(1.0, "Borrowed Fortune"))])),
     ("hollow_identity",
      bundle("changeling", "hollow_identity", "Hollow Identity",
             "-2 HP (-1 heart) and -5% melee damage. With no true self, no strike lands with full conviction.",
             [("health", health(-2.0, "Hollow Health")), ("attack", atk_dmg(-0.05, "No True Self"))])))

emit("dryad", "faeborne", 501, 2,
     "Graceful forest-born fae bound to grove and root; gentle healers whose wrath is as old and unforgiving as the forest.",
     ("verdant_bloom",
      active_power("dryad", "verdant_bloom", 900,
                   [eff("regeneration", 120, 1), heal(4.0), afflict(6, [("slowness", 120, 1)])]
                   + present("dryad", "verdant_bloom", "green", "Life blooms around you!",
                             [sound("minecraft:block.azalea.place", 0.7, 1.0),
                              sound("minecraft:block.moss.place", 0.5, 0.8)],
                             [particles("happy_villager", 40, 0.2, 1.5, 1.0, 1.5), particles("composter", 15, 0.2)]),
                   "Verdant Bloom",
                   "Burst into bloom: heal 4 HP and gain Regeneration II for 6s while roots afflict hostiles within 6 blocks in sight with Slowness II for 6s. 45-second cooldown.")),
     ("one_with_the_grove",
      bundle("dryad", "one_with_the_grove", "One with the Grove",
             "Poison immunity, +6% movement speed with +5% damage in forest biomes, and heal 1 HP every 15s in direct sunlight.",
             [("poison_imm", imm("poison")),
              ("forest_home", biome_aff("dryad", "one_with_the_grove", "minecraft:is_forest", 0.06, 0.05)),
              ("sun_heal", heal_over_time(300, 1.0, SUN_COND))])),
     ("kindling",
      bundle("dryad", "kindling", "Kindling",
             "Fire and lava deal double damage (+100%) to you. Bark and leaf burn fast.",
             [("fire", dmg_taken_fire(1.0))])))

emit("sprite", "faeborne", 502, 2,
     "Tiny, lively fae of wild magic and starlight; quick-winged pranksters far more dangerous than they appear.",
     ("phase_shift",
      active_power("sprite", "phase_shift", 1200,
                   [vel(z=1.2, y=0.4), eff("invisibility", 60, 0, False), eff("speed", 100, 1)]
                   + present("sprite", "phase_shift", "light_purple", "You flicker out of harm's way!",
                             [sound("minecraft:entity.allay.ambient_with_item", 0.6, 1.8),
                              sound("minecraft:block.amethyst_block.chime", 0.4, 1.8)],
                             [particles("end_rod", 35, 0.3, 0.6, 0.8, 0.6), particles("firework", 12, 0.2)]),
                   "Phase Shift",
                   "Flicker out of harm's way: burst forward (requires being unmounted and awake) with Invisibility I for 3s and Speed II for 5s. 60-second cooldown.",
                   require_movement=True)),
     ("gossamer_wings",
      bundle("sprite", "gossamer_wings", "Gossamer Wings",
             "Gossamer wings for gliding flight and powered flaps (1.5s cooldown), immune to fall damage, +20% movement speed, and +10% attack speed.",
             wings_specs("sprite", "gossamer_wings", 30)
             + [("slow_fall", NOFALL),
                ("speed", speed(0.20, "Sprite Swiftness")), ("attack_speed", atk_spd(0.10, "Sprite Flurry"))])),
     ("fragile_essence",
      bundle("sprite", "fragile_essence", "Fragile Essence",
             "-6 HP (-3 hearts) and +50% knockback taken. A wisp of a body.",
             [("health", health(-6.0, "Fragile Essence"))])))

emit("nymph", "faeborne", 503, 2,
     "Graceful nature spirits of rivers and springs; charming healers and enchantresses fierce in defense of their waters.",
     ("sirens_charm",
      active_power("nymph", "sirens_charm", 900,
                   [afflict(8, [("slowness", 160, 1), ("weakness", 160, 0)]), eff("regeneration", 120, 0), heal(2.0)]
                   + present("nymph", "sirens_charm", "aqua", "Your charm enthralls all who watch.",
                             [sound("minecraft:entity.allay.ambient_with_item", 0.7, 1.2),
                              sound("minecraft:block.water.ambient", 0.5, 1.4)],
                             [particles("heart", 30, 0.2, 1.5, 1.2, 1.5), particles("note", 12, 0.3),
                              particles("falling_water", 12, 0.1)]),
                   "Siren's Charm",
                   "Sing an enthralling charm: hostiles within 8 blocks in sight receive Slowness II and Weakness I for 8s while you heal 2 HP and gain Regeneration I for 6s. 45-second cooldown.")),
     ("spirit_of_spring",
      bundle("nymph", "spirit_of_spring", "Spirit of Spring",
             "Breathe on land and underwater, deal +10% magic damage, and gain +6% movement speed and +5% damage in water biomes (-10% movement speed in hot biomes).",
             [("water_breathing", amphibious_breathing()), ("magic", magic_bonus(0.10)),
              ("water_home", biome_aff("nymph", "spirit_of_spring", "forge:is_water", 0.06, 0.05,
                                       "forge:is_hot", -0.10, 0.0))])),
     ("bound_to_water",
      bundle("nymph", "bound_to_water", "Bound to Water",
             "-3 HP (-1.5 hearts) and +20% fire and lava damage taken. Move 10% slower in hot biomes.",
             [("health", health(-3.0, "Spring-Bound")), ("fire", dmg_taken_fire(0.20))])))

emit("faerie", "faeborne", 504, 3,
     "Small, magical fae of ancient glades and moonlit flowers; whimsical tricksters whose magic can bless, confuse, protect, or punish.",
     ("faerie_bargain",
      active_power("faerie", "faerie_bargain", 1000,
                   [eff("regeneration", 120, 0), eff("absorption", 120, 0),
                    afflict(7, [("slowness", 120, 1), ("blindness", 120, 0), ("levitation", 40, 0)])]
                   + sig("FAERIE_GLAMOUR"),
                   "Faerie Bargain",
                   "Weave an old enchantment: gain Regeneration I and Absorption I for 6s while hostiles within 7 blocks in sight receive Slowness II and Blindness I for 6s, and Levitation I for 2s. 50-second cooldown.")),
     ("pixie_flight",
      bundle("faerie", "pixie_flight", "Pixie Flight",
             "Delicate wings for gliding flight and powered flaps (1.5s cooldown), +15% magic damage, +15% movement speed, and night vision.",
             wings_specs("faerie", "pixie_flight", 30)
             + [("magic", magic_bonus(0.15)), ("speed", speed(0.15, "Pixie Swiftness")),
                ("night_vision", night_vision())])),
     ("cold_iron",
      bundle("faerie", "cold_iron", "Cold Iron",
             "-5 HP (-2.5 hearts), +20% ordinary physical and projectile damage taken (magical damage is unaffected), and +40% knockback taken. Holding cold-iron gear triggers a cosmetic warning cue.",
             [("health", health(-5.0, "Delicate Form")),
              ("phys", racial_traits({"physical_extra": 0.20}))])))

# =================================================================== UNDEAD
emit("zombie", "undead", 600, 1,
     "Undead animated by plague and stubborn refusal to rest; tireless, pain-resistant, and grimly hard to put down.",
     ("undying_hunger",
      active_power("zombie", "undying_hunger", 1800,
                   [eff("resistance", 160, 1), eff("regeneration", 160, 0), eff("strength", 160, 0)]
                   + present("zombie", "undying_hunger", "dark_green", "You refuse to fall!",
                             [sound("minecraft:entity.zombie.ambient", 0.7, 0.6)],
                             [particles("sculk_soul", 30, 0.2), particles("crimson_spore", 12, 0.1)]),
                   "Undying Hunger",
                   "Refuse to die: gain Resistance II, Regeneration I, and Strength I for 8s. 90-second cooldown.")),
     ("deathless_flesh",
      bundle("zombie", "deathless_flesh", "Deathless Flesh",
             "+6 HP (+3 hearts), +1 armor, immune to Poison and Hunger, and +30% knockback resistance.",
             [("health", health(6.0, "Deathless Vitality")), ("armor", armor(1.0, "Rotted Hide")),
              ("poison_imm", imm("poison")), ("hunger_imm", imm("hunger")), ("kb", kb_resist(0.3, "Dead Weight"))])),
     ("sunlight_decay",
      bundle("zombie", "sunlight_decay", "Sunlight Decay",
             "-10% movement speed, take 1 HP of fire damage every 1s in direct sunlight (shielded by a helmet, roof, night, or rain), and receive 15% less healing.",
             [("speed", speed(-0.10, "Shamble")), ("sun_burn", sun_dot(1.0)),
              ("healing", {"type": "origins:modify_healing",
                           "modifier": {"operation": "multiply_total_multiplicative", "value": -0.15}})])))

emit("skeleton", "undead", 601, 1,
     "Fleshless undead given motion by old oaths; eerie, tireless bonecrafters and unerring archers.",
     ("conscript_the_dead",
      active_power("skeleton", "conscript_the_dead", 1400,
                   present("skeleton", "conscript_the_dead", "white", "The dead answer your call!",
                           [sound("minecraft:entity.skeleton.ambient", 0.7, 0.8),
                            sound("minecraft:block.bone_block.break", 0.6, 0.8)],
                           [particles("soul", 30, 0.2, 1.5, 0.5, 1.5), particles("crit", 12, 0.2)]),
                   "Conscript the Dead",
                   "Raise up to 2 Grave Servants within 2.5 blocks to fight at your side for 60s. If no valid space exists, cooldown is preserved. 70-second cooldown.",
                   wrapper=lambda body: checked_summon_minion(
                       "runic_races:grave_servant", 2, 1200, 2.5,
                       success_action=body,
                       denial_action=show_banner("message.runic_races.denied.summon_blocked", "red")))),
     ("marrow_deep_aim",
      bundle("skeleton", "marrow_deep_aim", "Marrow-Deep Aim",
             "+10% attack speed, immune to Poison and Hunger, and underwater breathing.",
             [("attack_speed", atk_spd(0.10, "Bony Precision")), ("poison_imm", imm("poison")),
              ("hunger_imm", imm("hunger")), ("water_breathing", amphibious_breathing())])),
     ("brittle_bones",
      bundle("skeleton", "brittle_bones", "Brittle Bones",
             "-4 HP (-2 hearts), +25% fall damage taken, and +20% damage taken in direct sunlight.",
             [("health", health(-4.0, "Brittle Frame")), ("fall", dmg_taken_type(["fall"], 0.25)),
              ("sun", dmg_taken_self(SUN_COND, 0.20))])))

emit("wraith", "undead", 602, 2,
     "Spectral undead shaped by sorrow and vengeance; silent, shadow-bound hunters who drain the soul and haunt forgotten graves.",
     ("spectral_phase",
      active_power("wraith", "spectral_phase", 900,
                   [eff("invisibility", 100, 0, False), eff("resistance", 100, 1, False),
                    eff("slow_falling", 100, 0, False), eff("speed", 100, 0, False),
                    afflict(5, [("wither", 60, 0)]), heal(2.0)]
                   + sig("WRAITH_PHASE"),
                   "Spectral Phase",
                   "Turn incorporeal: gain Invisibility I, Resistance II, Slow Falling I, and Speed I for 5s, heal 2 HP, and afflict hostiles within 5 blocks in sight with Wither I for 3s. 45-second cooldown.")),
     ("soul_touched",
      bundle("wraith", "soul_touched", "Soul-Touched",
             "Night vision, immune to fall damage, and melee attack damage scales from -5% by day to +15% at night.",
             [("night_vision", night_vision()), ("no_fall", NOFALL),
              ("night_power", scaling("wraith", "soul_touched", "generic.attack_damage", -0.05, 0.15))])),
     ("half_bound",
      bundle("wraith", "half_bound", "Half-Bound",
             "-5 HP (-2.5 hearts), -15% melee damage in direct sunlight, and +20% magic damage (magic and indirectMagic) taken.",
             [("health", health(-5.0, "Spectral Frailty")),
              ("sun_weak", cond_attr("minecraft:generic.attack_damage", "multiply_total", -0.15,
                                     "Sun-Banished", SUN_COND)),
              ("holy", dmg_taken_type(HOLY_NAMES, 0.20))])))

emit("demon", "undead", 603, 3,
     "Fierce infernal beings of cursed realms; horned and burning-eyed masters of fire and forbidden power who seize fate by force.",
     ("infernal_wrath",
      active_power("demon", "infernal_wrath", 1000,
                   [eff("strength", 160, 1), eff("fire_resistance", 160, 0),
                    afflict(6, [("weakness", 100, 0)], set_fire=6)]
                   + sig("DEMON_WRATH"),
                   "Infernal Wrath",
                   "Erupt in hellfire: gain Strength II and Fire Resistance I for 8s while hostiles within 6 blocks in sight are ignited for 6s and receive Weakness I for 5s. 50-second cooldown.")),
     ("infernal_blood",
      bundle("demon", "infernal_blood", "Infernal Blood",
             "Immune to fire and lava, +15% melee damage, and +5% movement speed with +8% damage in hot biomes.",
             [("fire_imm", fire_immunity()), ("melee", atk_dmg(0.15, "Infernal Strength")),
              ("hot_home", biome_aff("demon", "infernal_blood", "forge:is_hot", 0.05, 0.08))])),
     ("holy_vulnerability",
      bundle("demon", "holy_vulnerability", "Holy Vulnerability",
             "+25% magic damage (magic and indirectMagic) taken, +20% damage taken while submerged in water, and -25% healing received.",
             [("holy", dmg_taken_type(HOLY_NAMES, 0.25)), ("water", dmg_taken_self(WATER_COND, 0.20)),
              ("healing", {"type": "origins:modify_healing",
                           "modifier": {"operation": "multiply_total_multiplicative", "value": -0.25}})])))

emit("reaper", "undead", 604, 3,
     "Grim harbingers touched by death's silence; soul-reaping executioners and solemn guardians of the final passage.",
     ("soul_harvest",
      active_power("reaper", "soul_harvest", 800,
                   [afflict(6, [("wither", 100, 1), ("glowing", 100, 0)]), heal(4.0), eff("regeneration", 100, 0)]
                   + present("reaper", "soul_harvest", "dark_purple", "You reap the souls of the fallen!",
                             [sound("minecraft:block.bell.use", 0.6, 0.5),
                              sound("minecraft:entity.wither.ambient", 0.4, 1.4)],
                             [particles("soul", 40, 0.2, 1.5, 1.0, 1.5), particles("sculk_soul", 15, 0.2)]),
                   "Soul Harvest",
                   "Sweep your scythe: afflict hostiles within 6 blocks in sight with Wither II and Glowing I for 5s, heal 4 HP, and gain Regeneration I for 5s. 40-second cooldown.")),
     ("harbinger_of_death",
      bundle("reaper", "harbinger_of_death", "Harbinger of Death",
             "Immune to Wither, night vision, +15% melee damage, and once every 30 minutes upon death respawn at your safe death site with 6 HP.",
             [("wither_imm", imm("wither")), ("night_vision", night_vision()),
              ("melee", atk_dmg(0.15, "Reaper's Edge"))])),
     ("touch_of_the_grave",
      bundle("reaper", "touch_of_the_grave", "Touch of the Grave",
             "-4 HP (-2 hearts), -50% healing received, and -15% melee damage in direct sunlight.",
             [("health", health(-4.0, "Grave-Touched")),
              ("healing", {"type": "origins:modify_healing",
                           "modifier": {"operation": "multiply_total_multiplicative", "value": -0.50}}),
              ("sun_weak", cond_attr("minecraft:generic.attack_damage", "multiply_total", -0.15,
                                     "Sun-Shunned", SUN_COND))])))

# =================================================================== DRACONIC
def drake_passive(race, file, name, desc, extra):
    return bundle(race, file, name, desc, extra)

emit("fire_drake", "draconic", 700, 2,
     "Drakes of ember and ash whose hearts burn like a forge; their breath is living flame and their scales drink the heat.",
     ("dragonfire_breath",
      active_power("fire_drake", "dragonfire_breath", 800,
                   [cone("fire", 7.0, 22.0, 6.0, 8)] + sig("FIRE_DRAKE_BREATH"),
                   "Dragonfire Breath",
                   "Breathe a 7-block cone (22° half-angle) of searing flame in sight, dealing 6 HP damage and igniting targets for 8s. 40-second cooldown.")),
     ("emberscale_hide",
      bundle("fire_drake", "emberscale_hide", "Emberscale Hide",
             "Immune to fire and lava, +3 armor, +10% melee damage, gliding wings, and +5% movement speed with +8% damage in hot biomes (-10% movement speed in cold biomes).",
             wings_specs("fire_drake", "emberscale_hide", False)
             + [("fire_imm", fire_immunity()), ("armor", armor(3.0, "Emberscale")),
                ("melee", atk_dmg(0.10, "Drake Strength")),
                ("hot_home", biome_aff("fire_drake", "emberscale_hide", "forge:is_hot", 0.05, 0.08,
                                       "forge:is_cold", -0.10, 0.0))])),
     ("cold_quenches_fire",
      bundle("fire_drake", "cold_quenches_fire", "Cold Quenches Fire",
             "+35% freezing damage taken, +35% damage taken while submerged in water, and +20% hunger exhaustion.",
             [("cold", dmg_taken_type(COLD_NAMES, 0.35)), ("water", dmg_taken_self(WATER_COND, 0.35)),
              ("hunger", exhaustion(0.20))])))

emit("ice_drake", "draconic", 701, 2,
     "Pale drakes of glacier and rime; their breath is a killing cold and their scales never thaw.",
     ("frost_breath",
      active_power("ice_drake", "frost_breath", 800,
                   [cone("frost", 7.0, 22.0, 6.0, 0)] + sig("ICE_DRAKE_BREATH"),
                   "Frost Breath",
                   "Exhale a 7-block cone (22° half-angle) of killing frost in sight, dealing 6 HP damage while chilling and slowing targets. 40-second cooldown.")),
     ("rimescale_hide",
      bundle("ice_drake", "rimescale_hide", "Rimescale Hide",
             "Immune to freezing, +3 armor, gliding wings, and +5% movement speed with +8% damage in cold biomes (-10% movement speed in hot biomes).",
             wings_specs("ice_drake", "rimescale_hide", False)
             + [("freeze_imm", dmg_taken_type(COLD_NAMES, -1.0)), ("armor", armor(3.0, "Rimescale")),
                ("cold_home", biome_aff("ice_drake", "rimescale_hide", "forge:is_cold", 0.05, 0.08,
                                        "forge:is_hot", -0.10, 0.0))])),
     ("thaw",
      bundle("ice_drake", "thaw", "Thaw",
             "+30% fire and lava damage taken and +20% hunger exhaustion. Flame is your undoing.",
             [("fire", dmg_taken_fire(0.30)), ("hunger", exhaustion(0.20))])))

emit("sea_serpen", "draconic", 702, 2,
     "Great serpentine drakes of the deep; coiling masters of tide and current whose breath drowns the shore.",
     ("tidal_breath",
      active_power("sea_serpen", "tidal_breath", 800,
                   [cone("water", 7.0, 25.0, 6.0, 0)] + sig("SEA_SERPEN_BREATH"),
                   "Tidal Breath",
                   "Unleash a 7-block cone (25° half-angle) of crushing tide in sight, dealing 6 HP damage while pushing and slowing targets. 40-second cooldown.")),
     ("leviathans_gift",
      bundle("sea_serpen", "leviathans_gift", "Leviathan's Gift",
             "Breathe on land and underwater, +3 armor, and +8% movement speed with +10% damage in water biomes (-5% movement speed in hot biomes).",
             [("water_breathing", amphibious_breathing()), ("armor", armor(3.0, "Serpent Scale")),
              ("ocean_home", biome_aff("sea_serpen", "leviathans_gift", "forge:is_water", 0.08, 0.10,
                                       "forge:is_hot", -0.05, 0.0))])),
     ("landbound_coils",
      bundle("sea_serpen", "landbound_coils", "Landbound Coils",
             "-2 HP (-1 heart), +20% fire and lava damage taken, and move 10% slower whenever your eyes are above water.",
             [("health", health(-2.0, "Landbound")), ("fire", dmg_taken_fire(0.20)),
              ("dry_slow", cond_attr("minecraft:generic.movement_speed", "multiply_total", -0.10,
                                     "Beached", {**WATER_COND, "inverted": True}))])))

emit("terra_drake", "draconic", 703, 2,
     "Mountainous drakes of stone and root; their hide is living rock and their breath shatters the earth.",
     ("seismic_breath",
      active_power("terra_drake", "seismic_breath", 800,
                   [cone("earth", 6.0, 28.0, 7.0, 0), tremor(14.0, 40)] + sig("TERRA_DRAKE_BREATH"),
                   "Seismic Breath",
                   "Breathe a 6-block cone (28° half-angle) of stone in sight dealing 7 HP damage and shaking targets, plus reveal hostiles within 14 blocks through walls for 2s. 40-second cooldown.")),
     ("stonescale_hide",
      bundle("terra_drake", "stonescale_hide", "Stonescale Hide",
             "+4 armor, 100% knockback resistance, Mining Fatigue immunity, +15% block break speed, fall damage immunity, gliding wings, and +5% movement speed with +8% damage in mountain biomes.",
             wings_specs("terra_drake", "stonescale_hide", False)
             + [("armor", armor(4.0, "Stonescale")), ("kb", kb_resist(1.0, "Immovable Bulk")),
                ("mining_fatigue_imm", imm("mining_fatigue")), ("mining", break_speed(0.15)),
                ("no_fall", NOFALL),
                ("mountain_home", biome_aff("terra_drake", "stonescale_hide", "forge:is_mountain", 0.05, 0.08))])),
     ("ponderous",
      bundle("terra_drake", "ponderous", "Ponderous",
             "-10% movement speed, -10% attack speed, and +20% hunger exhaustion.",
             [("speed", speed(-0.10, "Stone Weight")), ("attack_speed", atk_spd(-0.10, "Slow Swing")),
              ("hunger", exhaustion(0.20))])))

emit("volt_drake", "draconic", 704, 2,
     "Swift drakes wreathed in storm-light; their breath is the thunderbolt and their wings outrun the gale.",
     ("lightning_breath",
      active_power("volt_drake", "lightning_breath", 800,
                   [cone("shock", 8.0, 18.0, 8.0, 0)] + sig("VOLT_DRAKE_BREATH"),
                   "Lightning Breath",
                   "Loose an 8-block cone (18° half-angle) of stormfire in sight, dealing 8 HP damage while slowing and revealing (Glowing) targets. 40-second cooldown.")),
     ("stormscale_hide",
      bundle("volt_drake", "stormscale_hide", "Stormscale Hide",
             "Immune to lightning, +2 armor, +15% movement speed, +10% attack speed (+10% more attack speed in rain), and gliding wings.",
             wings_specs("volt_drake", "stormscale_hide", False)
             + [("lightning_imm", dmg_taken_type(["lightningBolt"], -1.0)), ("armor", armor(2.0, "Stormscale")),
                ("speed", speed(0.15, "Storm Speed")), ("attack_speed", atk_spd(0.10, "Storm Flurry")),
                ("storm_charged", cond_attr("minecraft:generic.attack_speed", "multiply_total", 0.10, "Storm Charged", {"type": "origins:in_rain"}))])),
     ("grounded",
      bundle("volt_drake", "grounded", "Grounded",
             "-3 HP (-1.5 hearts), +25% damage taken while eyes are submerged in water, and -10% melee damage without open sky overhead.",
             [("health", health(-3.0, "Light Frame")), ("wet", dmg_taken_self(WATER_COND, 0.25)),
              ("no_sky_weak", cond_attr("minecraft:generic.attack_damage", "multiply_total", -0.10,
                                        "Grounded", NO_SKY_COND))])))

emit("wind_wyrm", "draconic", 705, 3,
     "Sinuous sky-wyrms born of the high winds; the freest and most ancient of drakes, riding the jetstreams above the clouds.",
     ("galeforce_breath",
      active_power("wind_wyrm", "galeforce_breath", 900,
                   [cone("wind", 7.0, 30.0, 6.0, 0), vel(y=0.8)] + sig("WIND_WYRM_BREATH"),
                   "Galeforce Breath",
                   "Summon a 7-block cone (30° half-angle) of roaring gale in sight dealing 6 HP damage and launching foes skyward while lifting yourself upward (requires being unmounted and awake). 45-second cooldown.",
                   require_movement=True)),
     ("skylord",
      bundle("wind_wyrm", "skylord", "Skylord",
             "Gliding wings with strong powered flaps (2.5s cooldown), periodic gentle Slow Falling while airborne outside a glide, immune to fall damage, and +15% movement speed.",
             wings_specs("wind_wyrm", "skylord", 50)
             + [("no_fall", NOFALL), ("speed", speed(0.15, "Skylord Swiftness")),
                ("soft_wings", {"type": "origins:action_over_time", "interval": 20,
                                "condition": {"type": "origins:and", "conditions": [
                                    {"type": "origins:on_block", "inverted": True},
                                    {"type": "origins:fall_flying", "inverted": True}]},
                                "entity_action": {"type": "origins:apply_effect", "effect": {
                                    "effect": "minecraft:slow_falling", "duration": 30, "amplifier": 0,
                                    "is_ambient": True, "show_particles": False, "show_icon": False}}})])),
     ("untethered",
      bundle("wind_wyrm", "untethered", "Untethered",
             "-4 HP (-2 hearts); without open sky overhead, move 15% slower and take +15% damage.",
             [("health", health(-4.0, "Sinuous Frame")),
              ("cave_slow", cond_attr("minecraft:generic.movement_speed", "multiply_total", -0.15,
                                      "Caged", NO_SKY_COND)),
              ("cave_weak", dmg_taken_self(NO_SKY_COND, 0.15))])))

from expansion_content import emit_expansion
emit_expansion(globals())

# =================================================================== ORCISH
emit("bloodtusk", "orcish", 800, 2,
     "Vanguard warriors of the red-bannered badland clans whose fury sharpens at the scent of battle. Bloodtusks cleave into the thick of melee, shrugging off knockback as wounds mount while leaving themselves open to ranged volleys.",
     ("savage_cleave",
      active_power("bloodtusk", "savage_cleave", 560,
                   [afflict(4.5, damage=5.0, knockback=0.7),
                    eff("strength", 120, 0),
                    eff("speed", 120, 0),
                    {"type": "origins:if_else",
                     "condition": {"type": "origins:relative_health", "comparison": "<=", "compare_to": 0.5},
                     "if_action": eff("absorption", 120, 0)}]
                   + present("bloodtusk", "savage_cleave", "red", "Your savage cleave breaks the line!"),
                   "Savage Cleave",
                   "Unleash a sweeping war-roar that batters hostiles within 4.5 blocks in sight for 5 HP (2.5 hearts) and knocks them back, granting Strength I, Speed I, and (at or below 50% health) Absorption I for 6s. Costs 3 Stamina when Feathers is present (free if absent). 28-second cooldown.",
                   cost=("stamina", 3))),
     ("battleborn_grit",
      bundle("bloodtusk", "battleborn_grit", "Battleborn Grit",
             "+10% melee damage, +20% knockback resistance (+50% more while below half health), and +1 food point from eaten food. Built to stay on your feet in a brawl.",
             [("melee", atk_dmg(0.10, "Bloodtusk Might")),
              ("kb", kb_resist(0.20, "Bloodtusk Poise")),
              ("mechanics", racial_traits({"low_health_knockback": 0.50, "food_bonus": 1.0}))])),
     ("reckless_blood",
      bundle("bloodtusk", "reckless_blood", "Reckless Blood",
             "+20% projectile damage taken. With optional spell mods: -10% spell damage (Iron's Spellbooks) and -10% max mana with +10% spell cost (Ars Nouveau).",
             [("mechanics", racial_traits({"projectile_extra": 0.20}))])))

emit("ashmaw", "orcish", 801, 2,
     "Clans of the black-iron fissures who temper their hides in furnace soot and volcanic ash. Ashmaws shrug off fire and blasts while smashing stone with ease, though cold water quenches their inner heat.",
     ("cinder_slam",
      active_power("ashmaw", "cinder_slam", 600,
                   [afflict(5.0, [("slowness", 80, 1), ("weakness", 100, 0)], set_fire=5),
                    eff("fire_resistance", 200, 0)]
                   + present("ashmaw", "cinder_slam", "gold", "Cinders erupt beneath your fist!"),
                   "Cinder Slam",
                   "Slam the ground to erupt a 5-block shockwave in sight that ignites hostiles for 5s, afflicts Slowness II for 4s and Weakness I for 5s, and grants you Fire Resistance I for 10s. 30-second cooldown.")),
     ("slag_tempered_hide",
      bundle("ashmaw", "slag_tempered_hide", "Slag-Tempered Hide",
             "+3 armor, +15% block break speed, and 50% less damage taken from fire, lava, and explosions. Soot-hardened skin turns aside shrapnel and cinders.",
             [("armor", armor(3.0, "Ashmaw Slag Hide")),
              ("mining", break_speed(0.15)),
              ("fire_blast_resist", {"type": "origins:modify_damage_taken",
                                     "damage_condition": {"type": "origins:or", "conditions": [
                                         {"type": "origins:fire"},
                                         {"type": "origins:explosive"}]},
                                     "modifier": {"operation": "multiply_total_multiplicative", "value": -0.50}})])),
     ("quenched_iron",
      bundle("ashmaw", "quenched_iron", "Quenched Iron",
             "-8% movement speed; while wet or in rain, suffer -15% attack speed and +25% freezing and drowning damage taken. Water smothers your furnace-born vigor.",
             [("slow", speed(-0.08, "Ashmaw Heavy Gait")),
              ("wet_atk_slow", cond_attr("minecraft:generic.attack_speed", "multiply_total", -0.15,
                                         "Quenched Swing", {"type": "runic_races:racial_environment", "predicate": "wet"})),
              ("wet_vuln", {"type": "origins:modify_damage_taken",
                            "condition": {"type": "runic_races:racial_environment", "predicate": "wet"},
                            "damage_condition": {"type": "origins:or", "conditions": [
                                {"type": "origins:name", "name": "freeze"},
                                {"type": "origins:name", "name": "drown"}]},
                            "modifier": {"operation": "multiply_total_multiplicative", "value": 0.25}})])))

emit("grimseer", "orcish", 802, 2,
     "Bone-painted shamans who bind clan memory into war-drums and spirit totems. Grimseers wield potent ancestral magic and drum curses from their own blood, though channeling the spirit realm leaves them vulnerable to rival sorcery.",
     ("ancestral_drums",
      active_power("grimseer", "ancestral_drums", 700,
                   [clear_cat("harmful"),
                    eff("regeneration", 100, 1),
                    eff("resistance", 160, 0),
                    glow(8.0, 120),
                    afflict(8.0, [("slowness", 120, 0)])]
                   + present("grimseer", "ancestral_drums", "aqua", "The ancestral drums answer!"),
                   "Ancestral Drums",
                   "Beat the ancestral war-cadence to cleanse harmful effects on yourself, gain Regeneration II for 5s and Resistance I for 8s, and reveal and slow (Slowness I) hostiles within 8 blocks for 6s. Costs 25 Mana when Iron's Spellbooks is present (free if absent). 35-second cooldown.",
                   cost=("mana", 25))),
     ("spirit_speakers_calling",
      bundle("grimseer", "spirit_speakers_calling", "Spirit-Speaker's Calling",
             "+2 HP (+1 heart) and +12% magic damage; with optional spell mods, +12% spell damage (Iron's Spellbooks) and +15% max mana with 10% lower spell cost (Ars Nouveau).",
             [("health", health(2.0, "Grimseer Vitality")),
              ("magic", magic_bonus(0.12))])),
     ("burden_of_the_ancestors",
      bundle("grimseer", "burden_of_the_ancestors", "Burden of the Ancestors",
             "-10% melee attack speed and +20% damage taken from magic and wither sources. Walking between worlds leaves your spirit open to arcane backlash.",
             [("attack_speed", atk_spd(-0.10, "Grimseer Ritual Pace")),
              ("magic_wither_vuln", dmg_taken_type(["magic", "indirectMagic", "wither"], 0.20))])))

emit("direfang", "orcish", 803, 2,
     "Sun-bronzed outriders of Lutum's windswept savannas and badlands who run quarry to exhaustion. Direfangs thrive under wide skies and sprint with predatory speed, but burn through rations and chafe in cramped tunnels.",
     ("harriers_lunge",
      active_power("direfang", "harriers_lunge", 400,
                   [vel(z=0.95, y=0.25),
                    eff("speed", 100, 1),
                    eff("strength", 80, 0),
                    afflict(3.5, [("slowness", 60, 0)])]
                   + present("direfang", "harriers_lunge", "gold", "You bound after your quarry!"),
                   "Harrier's Lunge",
                   "Surge forward in a low predator bound (requires being unmounted and awake), gaining Speed II for 5s and Strength I for 4s while hostiles within 3.5 blocks in sight receive Slowness I for 3s. Costs 2 Stamina when Feathers is present (free if absent). 20-second cooldown.",
                   cost=("stamina", 2),
                   require_movement=True)),
     ("outriders_stride",
      bundle("direfang", "outriders_stride", "Outrider's Stride",
             "+12% sprint speed, sense up to 2 hostiles in sight within 6 blocks, and gain +8% attack speed and +1 armor in savannas, plains, and badlands.",
             [("mechanics", racial_traits({"sprint_speed": 0.12, "sense_range": 6.0, "sense_targets": 2.0})),
              ("steppe_home", biome_aff("direfang", "outriders_stride", "runic_races:steppe_homes", asb=0.08, ab=1.0))])),
     ("caged_steppe_born",
      bundle("direfang", "caged_steppe_born", "Caged Steppe-Born",
             "+25% hunger exhaustion; deep underground (below Y=48 without sky access), suffer -10% mining speed and -8% movement speed.",
             [("hunger", exhaustion(0.25)),
              ("deep_mining", {"type": "origins:modify_break_speed",
                               "condition": {"type": "runic_races:racial_environment", "predicate": "deep_underground"},
                               "modifier": {"operation": "multiply_total_multiplicative", "value": -0.10}}),
              ("deep_slow", cond_attr("minecraft:generic.movement_speed", "multiply_total", -0.08,
                                      "Caged Steppe Pace", {"type": "runic_races:racial_environment", "predicate": "deep_underground"}))])))

emit("craghide", "orcish", 804, 3,
     "Towering veterans of Lutum's mountain border wars whose scarred hides turn blades aside. Craghides anchor any shield-line with immense toughness and iron poise, trading foot-speed, buoyancy, and arcane talent.",
     ("warlords_bastion",
      active_power("craghide", "warlords_bastion", 760,
                   [eff("resistance", 120, 1),
                    eff("absorption", 160, 1),
                    afflict(6.0, [("weakness", 120, 0)], knockback=0.55)]
                   + present("craghide", "warlords_bastion", "gold", "Your bastion holds the line!"),
                   "Warlord's Bastion",
                   "Plant your feet and loose a war-bellow that grants Resistance II for 6s and Absorption II for 8s while knocking back and afflicting hostiles within 6 blocks in sight with Weakness I for 6s. 38-second cooldown.")),
     ("titans_frame",
      bundle("craghide", "titans_frame", "Titan's Frame",
             "+4 HP (+2 hearts), +2 armor toughness, and +40% knockback resistance. Few blows can budge a Craghide once planted.",
             [("health", health(4.0, "Craghide Vitality")),
              ("toughness", armor_toughness(2.0, "Craghide Toughness")),
              ("kb", kb_resist(0.40, "Craghide Poise"))])),
     ("ponderous_frame",
      bundle("craghide", "ponderous_frame", "Ponderous Frame",
             "-8% movement speed, -8% attack speed, -20% swim speed; with optional spell mods, -12% spell damage (Iron's Spellbooks) and -15% max mana with +12% spell cost (Ars Nouveau).",
             [("speed", speed(-0.08, "Craghide Bulk")),
              ("attack_speed", atk_spd(-0.08, "Craghide Heft")),
              ("swim", swim_speed(-0.20, "Craghide Sinking"))])))

# =================================================================== GOBLINOID
emit("sparkfinger", "goblinoid", 900, 3,
     "Soot-smudged sappers who jury-rig blackpowder snares and spring-loaded charges. Sparkfingers turn battlefields into minefields and shrug off their own blasts, though their wiry frames crumple in direct brawls.",
     ("rigged_charge",
      active_power("sparkfinger", "rigged_charge", 440,
                   [vel(z=-0.55, y=0.25),
                    eff("speed", 60, 1)]
                   + present("sparkfinger", "rigged_charge", "yellow", "Blast snare primed!"),
                   "Rigged Charge",
                   "Prime a 60s blast snare underfoot and hop back with Speed II for 3s (requires unmounted dry replaceable footing; blocked placement preserves cooldown). Hostiles triggering the snare take 6 HP blast damage, 4s fire, and Slowness II (4s). 22-second cooldown.",
                   require_movement=True,
                   wrapper=lambda body: checked_place_trap(
                       1200, kind="blast",
                       success_action=body,
                       denial_action=show_banner("message.runic_races.denied.trap_blocked", "red")))),
     ("blast_proof_singe",
      bundle("sparkfinger", "blast_proof_singe", "Blast-Proof Singe",
             "50% less explosion damage taken, +10% movement speed, and 25% less fall damage taken. Years of workshop mishaps taught you how to bounce.",
             [("blast_resist", {"type": "origins:modify_damage_taken",
                                "damage_condition": {"type": "origins:explosive"},
                                "modifier": {"operation": "multiply_total_multiplicative", "value": -0.50}}),
              ("speed", speed(0.10, "Sparkfinger Scurry")),
              ("mechanics", racial_traits({"fall_reduction": 0.25}))])),
     ("scrappy_frame",
      bundle("sparkfinger", "scrappy_frame", "Scrappy Frame",
             "-4 HP (-2 hearts), +25% knockback taken, and -10% melee damage. Gadgets and crossbows beat trading punches with giants.",
             [("health", health(-4.0, "Sparkfinger Frame")),
              ("melee", atk_dmg(-0.10, "Sparkfinger Grip"))])))

emit("gloomskulk", "goblinoid", 901, 3,
     "Pale, bat-eared ambushers of Lutum's lightless mine-shafts and deep warrens. Gloomskulks strike swiftly from shadow and vanish in blinding soot, but wither under harsh noon sunlight.",
     ("smoke_skitter",
      active_power("gloomskulk", "smoke_skitter", 600,
                   [afflict(4.0, [("blindness", 60, 0), ("slowness", 80, 0)]),
                    eff("invisibility", 100, 0, False),
                    eff("speed", 100, 1, False)]
                   + present("gloomskulk", "smoke_skitter", "dark_green", "You vanish in blinding soot!"),
                   "Smoke Skitter",
                   "Burst a soot-pellet that afflicts hostiles within 4 blocks in sight with Blindness I for 3s and Slowness I for 4s while granting you Invisibility I and Speed II for 5s. Costs 2 Stamina when Feathers is present (free if absent). 30-second cooldown.",
                   cost=("stamina", 2))),
     ("warren_stalker",
      bundle("gloomskulk", "warren_stalker", "Warren Stalker",
             "+12% attack speed, +12% movement speed during actual nighttime, sense up to 2 hostiles in sight within 5 blocks, and +15% melee damage in low light or darkness.",
             [("attack_speed", atk_spd(0.12, "Gloomskulk Quickness")),
              ("mechanics", racial_traits({"night_speed": 0.12, "sense_range": 5.0, "sense_targets": 2.0})),
              ("low_light_melee", cond_attr("minecraft:generic.attack_damage", "multiply_total", 0.15,
                                            "Warren Ambush", {"type": "runic_races:racial_environment", "predicate": "low_light"}))])),
     ("torch_shy",
      bundle("gloomskulk", "torch_shy", "Torch-Shy",
             "-4 HP (-2 hearts), +30% knockback taken, and +20% damage taken in direct sunlight (a helmet, roof, night, or rain shields your cave-bred eyes).",
             [("health", health(-4.0, "Gloomskulk Frame")),
              ("mechanics", racial_traits({"sun_extra": 0.20}))])))

emit("mirecap", "goblinoid", 902, 2,
     "Swamp-dwelling spore-brewers from Lutum's marshes and lush caverns. Mirecaps coat their blades in bog-venom and shrug off toxins, but fungal oils in their skin flare violently when scorched.",
     ("noxious_flask",
      active_power("mirecap", "noxious_flask", 520,
                   [afflict(5.0, [("poison", 120, 1), ("weakness", 120, 0)]),
                    clear_cat("harmful"),
                    eff("regeneration", 120, 0)]
                   + present("mirecap", "noxious_flask", "green", "Noxious spores burst outward!"),
                   "Noxious Flask",
                   "Shatter a spore-vial that afflicts hostiles within 5 blocks in sight with Poison II and Weakness I for 6s while cleansing harmful effects and granting you Regeneration I for 6s. Costs 20 Mana when Iron's Spellbooks is present (free if absent). 26-second cooldown.",
                   cost=("mana", 20))),
     ("bog_brewed_immunity",
      bundle("mirecap", "bog_brewed_immunity", "Bog-Brewed Immunity",
             "Direct melee hits inflict Poison I (3s), immune to Poison and Hunger, +8% magic damage (+8% spell damage with Iron's Spellbooks), and +10% movement speed in swamps, jungles, and lush caves.",
             [("poison_imm", imm("poison")),
              ("hunger_imm", imm("hunger")),
              ("magic", magic_bonus(0.08)),
              ("bog_home", biome_aff("mirecap", "bog_brewed_immunity", "runic_races:bog_homes", sb=0.10))])),
     ("spore_tinder",
      bundle("mirecap", "spore_tinder", "Spore-Tinder",
             "-3 HP (-1.5 hearts), +25% knockback taken, and +35% fire and lava damage taken. Volatile marsh oils ignite at the slightest spark.",
             [("health", health(-3.0, "Mirecap Frame")),
              ("mechanics", racial_traits({"fire_extra": 0.35}))])))

emit("goldtooth", "goblinoid", 903, 2,
     "Quick-fingered treasure-hunters famed across Lutum for cracking vaults and vanishing with the spoils. Goldtooths boast uncanny luck, nimble feet, and fast digging, but fold quickly if cornered in melee.",
     ("plunderers_gambit",
      active_power("goldtooth", "plunderers_gambit", 500,
                   [glow(10.0, 160),
                    afflict(3.5, [("slowness", 50, 1)]),
                    eff("speed", 80, 2),
                    eff("haste", 160, 1)]
                   + present("goldtooth", "plunderers_gambit", "gold", "Glinting gold blinds the chase!"),
                   "Plunderer's Gambit",
                   "Flick a dazzling glint-coin that reveals hostiles within 10 blocks for 8s, afflicts hostiles within 3.5 blocks in sight with Slowness II (2.5s), and grants you Speed III for 4s and Haste II for 8s. 25-second cooldown.")),
     ("nose_for_shiny",
      bundle("goldtooth", "nose_for_shiny", "Nose for Shiny",
             "+1 Luck, +12% movement speed, and +15% block break speed. If something valuable is buried nearby, you'll unearth it first.",
             [("luck", luck(1.0, "Goldtooth Fortune")),
              ("speed", speed(0.12, "Goldtooth Fleetfoot")),
              ("mining", break_speed(0.15))])),
     ("greedy_burden",
      bundle("goldtooth", "greedy_burden", "Greedy Burden",
             "-4 HP (-2 hearts), +25% knockback taken, and +15% ordinary physical and projectile damage taken (magical damage is unaffected).",
             [("health", health(-4.0, "Goldtooth Frame")),
              ("mechanics", racial_traits({"physical_extra": 0.15}))])))

emit("hobgoblin", "goblinoid", 904, 2,
     "Taller, russet-skinned martial goblinoids who trade chaotic tinkering for lockstep formation drills. Hobgoblins rally allies and strike with disciplined precision, but shun wild magic and burn extra rations on the march.",
     ("cohort_command",
      active_power("hobgoblin", "cohort_command", 600,
                   [eff("absorption", 160, 0),
                    buff_allies(8.0, [("strength", 160, 0), ("speed", 160, 0)], include_self=True, players_only=True),
                    glow(8.0, 120)]
                   + present("hobgoblin", "cohort_command", "red", "Cohort, hold formation!"),
                   "Cohort Command",
                   "Issue a tactical war-order granting yourself Absorption I for 8s, granting yourself and allied players in sight within 8 blocks Strength I and Speed I for 8s, and marking hostiles within 8 blocks for 6s. Costs 2 Stamina when Feathers is present (free if absent). 30-second cooldown.",
                   cost=("stamina", 2))),
     ("formation_discipline",
      bundle("hobgoblin", "formation_discipline", "Formation Discipline",
             "+2 armor, +10% attack speed, and +8% melee damage, with full-sized poise. Drilled with blade, shield, and crossbow alike.",
             [("armor", armor(2.0, "Hobgoblin Plate")),
              ("attack_speed", atk_spd(0.10, "Hobgoblin Drill")),
              ("melee", atk_dmg(0.08, "Hobgoblin Precision"))])),
     ("rigid_doctrine",
      bundle("hobgoblin", "rigid_doctrine", "Rigid Doctrine",
             "+15% magic damage taken and +15% hunger exhaustion; with optional spell mods, -15% spell damage (Iron's Spellbooks) and -15% max mana with +15% spell cost (Ars Nouveau).",
             [("magic_vuln", dmg_taken_type(["magic", "indirectMagic"], 0.15)),
              ("hunger", exhaustion(0.15))])))

# =================================================================== FAMILIES + LAYERS
FAMILY_DESC = {
    "human": "The mortal races of humankind: adaptable, fortunate, and unspecialized, shaping the world to their will.",
    "elven": "Ancient and graceful, the elves command arcane tradition and keen senses at the cost of fragile bodies.",
    "dwarven": "Stout folk of stone and forge: armored, enduring, and unmatched below the earth, but slow and magic-poor.",
    "bestial": "Folk of ancient beast bloodlines, gifted with sharp senses, agility, and predatory instinct.",
    "faeborne": "Small fae of wild magic and illusion: swift, magical, and often winged, but delicate of body.",
    "undead": "Those who refused to rest: tireless and immune to many ills, but undone by sunlight and the holy.",
    "draconic": "Heirs of dragonkind: elemental drakes, grounded scale-bearers and lean gliders, united by draconic presence and demanding blood.",
    "orcish": "Broad-shouldered, tusked clans forged by Lutum's harsh frontiers. Orcish lineages trade delicate grace for raw momentum, iron endurance, and ancestral war-rites.",
    "goblinoid": "Sharp-eared, quick-witted opportunists of warren, mire, and workshop. Goblinoids survive a larger world through volatile gadgets, dirty tricks, keen noses, and cohort grit.",
}
for fam, order in FAMILY_ORDER.items():
    first = FAMILY_FIRST[fam]
    fo = {"icon": {"item": "%s:%s_icon" % (NS, first)}, "order": order, "impact": 1,
          "name": "origin.%s.family_%s.name" % (NS, fam),
          "description": "origin.%s.family_%s.description" % (NS, fam), "powers": []}
    write_json(os.path.join(ORIGINS, "family_%s.json" % fam), fo)
    LANG["origin.%s.family_%s.name" % (NS, fam)] = FAMILY_CAP[fam]
    LANG["origin.%s.family_%s.description" % (NS, fam)] = FAMILY_DESC[fam]

family_layer = {"replace": True, "order": 0,
                "origins": ["%s:family_%s" % (NS, f) for f in FAMILY_ORDER],
                "name": "layer.runic_races.family.name",
                "missing_origin": {"name": "layer.runic_races.family.missing_origin.name",
                                   "description": "layer.runic_races.family.missing_origin.description"},
                "gui_title": {"choose_origin": "layer.runic_races.family.choose",
                              "view_origin": "layer.runic_races.family.view"}}
write_json(os.path.join(LAYERS, "family.json"), family_layer)

race_blocks = []
for fam in FAMILY_ORDER:
    race_blocks.append({
        "condition": {"type": "origins:origin", "origin": "%s:family_%s" % (NS, fam),
                      "layer": "%s:family" % NS},
        "origins": ["%s:%s" % (NS, r) for r in FAMILY_RACES[fam]]})
race_layer = {"replace": True, "order": 10, "origins": race_blocks,
              "name": "layer.runic_races.race.name",
              "missing_origin": {"name": "layer.runic_races.race.missing_origin.name",
                                 "description": "layer.runic_races.race.missing_origin.description"},
              "gui_title": {"choose_origin": "layer.runic_races.race.choose",
                            "view_origin": "layer.runic_races.race.view"}}
write_json(os.path.join(LAYERS, "race.json"), race_layer)

# signature banner lang
SIG_BANNERS = {
    "message.runic_races.signature.reaper.revival": "Death's door swings open — you rise again!",
    "message.runic_races.signature.reaper.revival_rejected": "The grave refuses you... not yet.",
    "message.runic_races.signature.wraith.phase": "You slip into the veil.",
    "message.runic_races.signature.demon.wrath": "Hellfire answers your fury!",
    "message.runic_races.signature.feline.nine_lives": "You land on your feet — a life spent!",
    "message.runic_races.signature.forge_one.forge_blessing": "The forge's fire fills you!",
    "message.runic_races.signature.runic_one.runic_ward": "A rune of power blazes to life!",
    "message.runic_races.signature.faerie.glamour": "You weave an old enchantment!",
    "message.runic_races.signature.fire_drake.breath": "You breathe searing flame!",
    "message.runic_races.signature.ice_drake.breath": "You exhale a killing frost!",
    "message.runic_races.signature.sea_serpen.breath": "You unleash the crushing tide!",
    "message.runic_races.signature.terra_drake.breath": "You breathe the weight of the mountain!",
    "message.runic_races.signature.volt_drake.breath": "You loose the thunder!",
    "message.runic_races.signature.wind_wyrm.breath": "You summon a roaring gale!",
    "message.runic_races.signature.sprite.wing_flap": "Your gossamer wings flutter!",
    "message.runic_races.signature.faerie.wing_flap": "Your pixie wings shimmer!",
    "message.runic_races.signature.avian.wing_flap": "You beat your wings and rise!",
    "message.runic_races.signature.wind_wyrm.wing_flap": "Your wings ride the gale!",
    "message.runic_races.signature.flight.cancel": "You fold your wings.",
}
LANG.update(SIG_BANNERS)

os.makedirs(OUTPUT / "tools", exist_ok=True)
with open(OUTPUT / "tools/race_lang.json", "w", encoding="utf-8") as f:
    json.dump(LANG, f, indent=2, sort_keys=True)
    f.write("\n")

races_total = sum(len(v) for v in FAMILY_RACES.values())
print("Generated %d races across %d families; %d lang keys -> tools/race_lang.json"
      % (races_total, len(FAMILY_ORDER), len(LANG)))

if args.check:
    differences = []
    expected_rel = set()
    for generated in sorted(OUTPUT.rglob("*.json")):
        relative = generated.relative_to(OUTPUT)
        expected_rel.add(relative)
        shipped = REPO / relative
        if not shipped.exists() or json.loads(generated.read_text(encoding="utf-8")) != json.loads(shipped.read_text(encoding="utf-8")):
            differences.append(str(relative))
    # Bidirectional check: also reject stray generated-tree files not emitted by this script.
    for subdir in ("origins", "powers", "origin_layers"):
        shipped_dir = REPO / "src/main/resources/data" / NS / subdir
        if shipped_dir.is_dir():
            for existing in sorted(shipped_dir.rglob("*.json")):
                rel = existing.relative_to(REPO)
                if rel not in expected_rel:
                    differences.append("EXTRA:" + str(rel))
    temporary.cleanup()
    if differences:
        print("Semantic differences:\n" + "\n".join(differences))
        raise SystemExit(1)
    print("Generator semantic parity verified.")
