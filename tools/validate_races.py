#!/usr/bin/env python3
"""Comprehensive static and release-artifact validator for Runic Races (RR-001).

Usage:
  python3 tools/validate_races.py --strict
  python3 tools/validate_races.py --strict --jar build/libs/runic_races-1.7.6.jar
  python3 tools/validate_races.py --self-test

Exit codes:
  0  All checks passed (or all negative self-test mutations failed on their expected rule)
  1  Validation failure
  2  Bad invocation or missing required input
"""
from __future__ import annotations

import argparse
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Iterable

from PIL import Image

REPO = Path(__file__).resolve().parent.parent
NS = "runic_races"

RESERVED_MULTIPLE_KEYS = frozenset({
    "type", "loading_priority", "name", "description", "hidden",
    "condition", "conditions", "fabric:load_conditions", "forge:conditions", "badges",
})
DISALLOWED_STOCK_GATES = frozenset({"fabric:load_conditions", "forge:conditions"})

KNOWN_ORIGINS_POWER_TYPES = frozenset({
    "origins:multiple", "origins:active_self", "origins:resource", "origins:action_over_time",
    "origins:attribute", "origins:conditioned_attribute", "origins:effect_immunity",
    "origins:night_vision", "origins:modify_damage_taken", "origins:modify_damage_dealt",
    "origins:modify_healing", "origins:modify_exhaustion", "origins:modify_break_speed",
    "origins:damage_over_time", "origins:elytra_flight", "origins:invulnerability",
    "origins:fire_immunity", "origins:water_breathing", "origins:burn", "origins:climbing",
    "origins:freeze", "origins:launch", "origins:phasing", "origins:restrict_armor",
    "origins:conditioned_restrict_armor", "origins:modify_air_speed", "origins:modify_jump",
    "origins:modify_swim_speed", "origins:modify_food", "origins:modify_xp_gain",
    "origins:swimming", "origins:lava_vision", "origins:action_on_callback",
    "origins:action_on_hit", "origins:action_when_hit", "origins:action_on_being_used",
    "origins:action_when_damage_taken", "origins:prevent_death", "origins:prevent_item_use",
    "origins:prevent_sleep", "origins:prevent_block_selection", "origins:attribute_modify_transfer",
    "origins:simple", "origins:toggle", "origins:stacking_status_effect", "origins:status_bar_texture",
    "origins:entity_glow", "origins:self_glow", "origins:model_color", "origins:particle",
    "origins:shader", "origins:overlay", "origins:invisibility", "origins:ignore_water",
    "origins:walk_on_fluid", "origins:disable_regen", "origins:exhaust", "origins:starting_equipment",
    "origins:keep_inventory", "origins:recipe", "origins:item_on_item", "origins:modify_velocity",
    "origins:modify_slipperiness", "origins:modify_harvest", "origins:modify_crafting",
    "origins:modify_lava_speed", "origins:modify_projectile_damage", "origins:modify_player_spawn",
    "origins:scare_creepers", "origins:fall_immunity", "origins:grounded", "origins:modify_camera_submersion",
})

KNOWN_RR_POWER_TYPES = frozenset({
    "runic_races:amphibious_breathing",
    "runic_races:biome_affinity",
    "runic_races:racial_ability",
    "runic_races:racial_traits",
    "runic_races:scaling_attribute",
})

KNOWN_ORIGINS_ENTITY_ACTIONS = frozenset({
    "origins:and", "origins:if_else", "origins:if_else_list", "origins:choice", "origins:chance",
    "origins:delay", "origins:nothing", "origins:apply_effect", "origins:clear_effect",
    "origins:add_velocity", "origins:heal", "origins:damage", "origins:change_resource",
    "origins:modify_resource", "origins:play_sound", "origins:spawn_particles",
    "origins:execute_command", "origins:exhaust", "origins:feed", "origins:gain_air",
    "origins:set_on_fire", "origins:extinguish", "origins:trigger_cooldown",
    "origins:area_of_effect", "origins:raycast", "origins:toggle", "origins:give",
    "origins:emit_game_event", "origins:swing_hand",
})

KNOWN_RR_ENTITY_ACTIONS = frozenset({
    "runic_races:afflict_hostiles",
    "runic_races:buff_allies",
    "runic_races:checked_place_trap",
    "runic_races:checked_summon_minion",
    "runic_races:clear_effects_by_category",
    "runic_races:cone_breath",
    "runic_races:consume_mana",
    "runic_races:consume_stamina",
    "runic_races:cooldown_decay",
    "runic_races:glow_hostiles",
    "runic_races:paid_cast",
    "runic_races:place_trap",
    "runic_races:safe_velocity",
    "runic_races:show_banner",
    "runic_races:signature_presentation",
    "runic_races:summon_minion",
    "runic_races:tremor_ping",
})

KNOWN_ORIGINS_ENTITY_CONDITIONS = frozenset({
    "origins:and", "origins:or", "origins:constant", "origins:resource", "origins:origin",
    "origins:exposed_to_sun", "origins:exposed_to_sky", "origins:daytime", "origins:submerged_in",
    "origins:in_rain", "origins:fluid_height", "origins:on_block", "origins:on_fire",
    "origins:health", "origins:relative_health", "origins:food_level", "origins:saturation_level",
    "origins:air", "origins:brightness", "origins:biome", "origins:dimension",
    "origins:status_effect", "origins:equipped_item", "origins:gamemode", "origins:invisible",
    "origins:sprinting", "origins:sneaking", "origins:swimming", "origins:fall_flying",
    "origins:in_block", "origins:in_block_anywhere", "origins:block_collision", "origins:moving",
    "origins:power", "origins:power_active", "origins:riding", "origins:passenger",
    "origins:xp_levels", "origins:xp_points", "origins:attribute", "origins:living",
    "origins:entity_type", "origins:tamed", "origins:in_tag", "origins:using_item",
    "origins:distance_from_coordinates", "origins:command", "origins:nbt", "origins:score",
})

KNOWN_RR_ENTITY_CONDITIONS = frozenset({
    "runic_races:has_mana",
    "runic_races:has_stamina",
    "runic_races:racial_environment",
    "runic_races:resource_available",
})

KNOWN_ORIGINS_DAMAGE_CONDITIONS = frozenset({
    "origins:and", "origins:or", "origins:constant", "origins:name", "origins:fire",
    "origins:explosive", "origins:projectile", "origins:unblockable", "origins:out_of_world",
    "origins:bypasses_armor", "origins:from_falling", "origins:in_tag", "origins:amount",
    "origins:attacker", "origins:type",
})

KNOWN_DAMAGE_MESSAGE_IDS = frozenset({
    "inFire", "lightningBolt", "onFire", "lava", "hotFloor", "inWall", "cramming",
    "drown", "starve", "cactus", "fall", "flyIntoWall", "outOfWorld", "generic",
    "magic", "wither", "anvil", "fallingBlock", "dragonBreath", "dryout",
    "sweetBerryBush", "freeze", "fallingStalactite", "stalagmite", "sting",
    "mob", "player", "arrow", "trident", "fireworks", "fireball", "witherSkull",
    "thrown", "indirectMagic", "thorns", "explosion", "explosion.player",
    "badRespawnPoint", "sonic_boom", "genericKill",
})

BIOME_TAG_ALLOWLIST = frozenset({
    "minecraft:is_forest", "minecraft:is_taiga", "forge:is_hot", "forge:is_cold",
    "forge:is_mountain", "forge:is_water", "runic_races:steppe_homes", "runic_races:bog_homes",
})

VALID_HUD_SPRITES = frozenset({"origins:textures/gui/resource_bar.png"})

PAID_PRIMARIES = {
    "magi/arcane_overflow": ("mana", 30),
    "grimseer/ancestral_drums": ("mana", 25),
    "mirecap/noxious_flask": ("mana", 20),
    "bloodtusk/savage_cleave": ("stamina", 3),
    "direfang/harriers_lunge": ("stamina", 2),
    "gloomskulk/smoke_skitter": ("stamina", 2),
    "hobgoblin/cohort_command": ("stamina", 2),
}

FLAP_TIMERS = {
    "sprite/gossamer_wings_flap_cooldown_timer": 30,
    "faerie/pixie_flight_flap_cooldown_timer": 30,
    "avian/skyborne_flap_cooldown_timer": 35,
    "zephyr/airborne_essence_flap_cooldown_timer": 40,
    "wind_wyrm/skylord_flap_cooldown_timer": 50,
}

ABILITY_REQUIRED_KEYS = {
    "colossan": frozenset({"bonus", "min_charge"}),
    "auroran": frozenset({"budget", "prevent_fraction", "range", "targets"}),
    "scaleheir": frozenset({"budget", "prevent_fraction", "range", "targets", "effect_ticks"}),
    "grove_elf": frozenset({"fraction", "bonus", "effect_ticks"}),
    "tide_elf": frozenset({"range", "land_range", "move_ticks"}),
    "astral_elf": frozenset({"range"}),
    "mountain_one": frozenset({"fraction", "charges"}),
    "moss_one": frozenset({"radius", "targets", "interval", "healing", "budget", "final_cap"}),
    "crystal_one": frozenset({"budget", "prevent_fraction", "reply_damage", "reply_range"}),
    "bovine": frozenset({"range", "windup", "move_ticks", "damage"}),
    "saurian": frozenset({"stationary_ticks", "bonus", "min_charge", "effect_ticks"}),
    "chelon": frozenset({"budget", "prevent_fraction"}),
    "zephyr": frozenset({"range", "move_ticks"}),
    "nightborn": frozenset({"speed", "charges", "interval", "fraction", "healing", "budget", "final_cap", "min_charge"}),
    "returned": frozenset({"bonus", "speed", "recency_ticks", "range", "min_charge"}),
    "wailer": frozenset({"windup", "range", "angle", "targets", "damage", "effect_ticks", "speed"}),
    "wyvernkin": frozenset({"range", "land_range", "move_ticks", "damage", "effect_ticks"}),
}

TRAIT_KEYS = frozenset({
    "magic_reduction", "physical_extra", "projectile_extra", "explosion_extra", "fire_extra",
    "fall_reduction", "forest_speed", "swim_speed", "dry_after", "wet_refresh", "dry_slow",
    "stone_knockback", "extra_air", "cold_attack_slow", "cold_freeze_extra", "night_speed",
    "night_food", "sun_extra", "low_health_knockback", "food_bonus", "saturation_bonus",
    "sense_range", "sense_targets", "sprint_speed",
})

LEGACY_WING_ALLOWLIST = frozenset({"drake_wings.png", "pixie_wings_base.png", "wyvern_wings_base.png"})
RESLOC_RE = re.compile(r"^[a-z0-9_.-]+:[a-z0-9_./-]+$")
TAG_RESLOC_RE = re.compile(r"^#?[a-z0-9_.-]+:[a-z0-9_./-]+$")


@dataclass(frozen=True, order=True)
class Diagnostic:
    severity: str  # "ERROR" or "WARN"
    path: str
    pointer: str
    rule: str
    expected: str
    actual: str

    def format(self) -> str:
        return (
            f"{self.severity} path={self.path} ptr={self.pointer} rule={self.rule} "
            f"expected={self.expected!r} actual={self.actual!r}"
        )


class ResourceStore:
    """Uniform read-only view over either a repository checkout or a packaged JAR."""

    def __init__(self, root: Path | None = None, jar_path: Path | None = None):
        self.root = root
        self.jar_path = jar_path
        self._zf: zipfile.ZipFile | None = None
        self._raw_namelist: list[str] = []
        self._files: dict[str, bytes] = {}
        if jar_path is not None:
            self._zf = zipfile.ZipFile(jar_path, "r")
            self._raw_namelist = list(self._zf.namelist())
        elif root is not None:
            self.res_root = root / "src/main/resources"
        else:
            raise ValueError("ResourceStore requires root or jar_path")

    def close(self) -> None:
        if self._zf is not None:
            self._zf.close()
            self._zf = None

    @property
    def is_jar(self) -> bool:
        return self._zf is not None

    def raw_zip_names(self) -> list[str]:
        return self._raw_namelist

    def list_resources(self, prefix: str = "") -> list[str]:
        if self._zf is not None:
            return sorted(
                n for n in set(self._raw_namelist)
                if not n.endswith("/") and n.startswith(prefix)
            )
        out = []
        base = self.res_root
        if not base.is_dir():
            return out
        for p in base.rglob("*"):
            if p.is_file():
                rel = p.relative_to(base).as_posix()
                if rel.startswith(prefix):
                    out.append(rel)
        return sorted(out)

    def exists(self, rel: str) -> bool:
        if self._zf is not None:
            return rel in set(self._raw_namelist)
        return (self.res_root / rel).is_file()

    def read_bytes(self, rel: str) -> bytes:
        if self._zf is not None:
            return self._zf.read(rel)
        return (self.res_root / rel).read_bytes()

    def read_text(self, rel: str) -> str:
        return self.read_bytes(rel).decode("utf-8")


def parse_json_strict(raw: str, path: str, diags: list[Diagnostic]) -> Any:
    dup_keys: list[str] = []

    def hook(pairs: list[tuple[str, Any]]) -> dict[str, Any]:
        obj: dict[str, Any] = {}
        for k, v in pairs:
            if k in obj:
                dup_keys.append(k)
            obj[k] = v
        return obj

    def reject_const(tok: str) -> Any:
        raise ValueError(f"Non-finite constant: {tok}")

    try:
        parsed = json.loads(raw, object_pairs_hook=hook, parse_constant=reject_const)
    except Exception as exc:
        diags.append(Diagnostic("ERROR", path, "$", "syntax.json", "valid UTF-8 strict JSON", str(exc)))
        return None

    for k in sorted(set(dup_keys)):
        diags.append(Diagnostic("ERROR", path, f"$.{k}", "syntax.duplicate_key", "unique key", f"duplicate '{k}'"))
    return parsed


def strip_java_comments(src: str) -> str:
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    src = re.sub(r"//[^\n]*", "", src)
    return src


def parse_race_registry(repo: Path, diags: list[Diagnostic]) -> dict[str, tuple[str, str]]:
    """Return ordered {race_id: (family, display_name)} from RaceRegistry.java."""
    p = repo / "src/main/java/com/otectus/runic_races/race/RaceRegistry.java"
    if not p.is_file():
        diags.append(Diagnostic("ERROR", str(p), "$", "registry.missing", "RaceRegistry.java", "missing"))
        return {}
    text = strip_java_comments(p.read_text(encoding="utf-8"))
    out: dict[str, tuple[str, str]] = {}
    # Match every register(...) call inside static block; reject unparseable shapes.
    static_m = re.search(r"static\s*\{(.*?)\n\s*\}", text, flags=re.S)
    if not static_m:
        diags.append(Diagnostic("ERROR", "RaceRegistry.java", "$", "registry.parse", "static initializer", "not found"))
        return {}
    body = static_m.group(1)
    row_re = re.compile(
        r'register\(\s*new\s+RaceDefinition\(\s*"([a-z0-9_]+)"\s*,\s*"([a-z0-9_]+)"\s*,\s*"([^"]+)"'
    )
    for line in body.splitlines():
        s = line.strip()
        if not s or not s.startswith("register("):
            continue
        m = row_re.match(s)
        if not m:
            diags.append(Diagnostic("ERROR", "RaceRegistry.java", "$", "registry.row_shape", "register(new RaceDefinition(...))", s[:80]))
            continue
        rid, fam, disp = m.groups()
        if rid in out:
            diags.append(Diagnostic("ERROR", "RaceRegistry.java", f"$.{rid}", "registry.duplicate", "unique race", rid))
        out[rid] = (fam, disp)
    return out


def parse_mod_items_icons(repo: Path) -> set[str]:
    p = repo / "src/main/java/com/otectus/runic_races/registry/ModItems.java"
    text = strip_java_comments(p.read_text(encoding="utf-8"))
    return set(re.findall(r'registerIcon\(\s*"([a-z0-9_]+_icon)"\s*\)', text))


def parse_mod_sounds(repo: Path) -> set[str]:
    p = repo / "src/main/java/com/otectus/runic_races/registry/ModSounds.java"
    text = strip_java_comments(p.read_text(encoding="utf-8"))
    return set(re.findall(r'register\(\s*"([a-z0-9_.]+)"\s*\)', text))


def parse_race_state_flags(repo: Path) -> list[str]:
    p = repo / "src/main/java/com/otectus/runic_races/common/state/RaceStateFlags.java"
    text = strip_java_comments(p.read_text(encoding="utf-8"))
    return re.findall(r"\b([A-Z][A-Z0-9_]+)\s*\(\s*1\s*<<\s*\d+\s*\)", text)


def parse_ability_icons(repo: Path) -> list[tuple[str, str, str]]:
    """Return [(race, resource_path, activation)]."""
    p = repo / "src/main/java/com/otectus/runic_races/client/AbilityIconRegistry.java"
    text = strip_java_comments(p.read_text(encoding="utf-8"))
    out = []
    for m in re.finditer(
        r'icon\(\s*"([a-z0-9_]+/[a-z0-9_]+_cooldown_timer)"\s*,[^,]+,\s*"[^"]*"\s*,\s*Activation\.([A-Z]+)\s*\)',
        text,
    ):
        res_path, act = m.groups()
        race = res_path.split("/", 1)[0]
        out.append((race, res_path, act))
    return out


def parse_wing_textures(repo: Path) -> set[str]:
    p = repo / "src/main/java/com/otectus/runic_races/client/render/WingType.java"
    text = strip_java_comments(p.read_text(encoding="utf-8"))
    return set(re.findall(r'"textures/entity/([a-z0-9_]+\.png)"', text))


def check_damage_condition(obj: Any, path: str, ptr: str, diags: list[Diagnostic]) -> None:
    if not isinstance(obj, dict):
        diags.append(Diagnostic("ERROR", path, ptr, "codec.context", "damage condition object", type(obj).__name__))
        return
    t = obj.get("type")
    if not isinstance(t, str) or t not in KNOWN_ORIGINS_DAMAGE_CONDITIONS:
        diags.append(Diagnostic("ERROR", path, f"{ptr}.type", "codec.context", "registered damage condition", str(t)))
        return
    if t in ("origins:and", "origins:or"):
        conds = obj.get("conditions")
        if not isinstance(conds, list) or not conds:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.conditions", "codec.context", "non-empty conditions list", str(type(conds).__name__)))
        else:
            for idx, c in enumerate(conds):
                check_damage_condition(c, path, f"{ptr}.conditions[{idx}]", diags)
    elif t == "origins:name":
        name = obj.get("name")
        if not isinstance(name, str) or name not in KNOWN_DAMAGE_MESSAGE_IDS:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.name", "codec.damage_name", "vanilla damage message ID", str(name)))
    elif t == "origins:attacker":
        if "entity_condition" in obj:
            check_entity_condition(obj["entity_condition"], path, f"{ptr}.entity_condition", diags)


def check_entity_condition(
    obj: Any,
    path: str,
    ptr: str,
    diags: list[Diagnostic],
    defined_timers: set[str] | None = None,
) -> None:
    if not isinstance(obj, dict):
        diags.append(Diagnostic("ERROR", path, ptr, "codec.context", "entity condition object", type(obj).__name__))
        return
    t = obj.get("type")
    if not isinstance(t, str) or (t not in KNOWN_ORIGINS_ENTITY_CONDITIONS and t not in KNOWN_RR_ENTITY_CONDITIONS):
        diags.append(Diagnostic("ERROR", path, f"{ptr}.type", "codec.context", "registered entity condition", str(t)))
        return
    if t in ("origins:and", "origins:or"):
        if "actions" in obj:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.actions", "codec.context", "conditions list (not actions)", "actions"))
        conds = obj.get("conditions")
        if not isinstance(conds, list) or not conds:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.conditions", "codec.context", "non-empty conditions list", str(type(conds).__name__)))
        else:
            for idx, c in enumerate(conds):
                check_entity_condition(c, path, f"{ptr}.conditions[{idx}]", diags, defined_timers)
    elif t == "origins:resource":
        if "comparison" not in obj or "compare_to" not in obj or "resource" not in obj:
            diags.append(Diagnostic("ERROR", path, ptr, "codec.context", "resource condition (resource/comparison/compare_to)", str(sorted(obj.keys()))))
        elif defined_timers is not None:
            res = obj.get("resource")
            if isinstance(res, str) and res.startswith(f"{NS}:") and res.endswith("_cooldown_timer"):
                if res not in defined_timers:
                    diags.append(Diagnostic("ERROR", path, f"{ptr}.resource", "timers.reference", f"one of {sorted(defined_timers)}", res))
    elif t == "runic_races:racial_environment":
        pred = obj.get("predicate")
        if pred not in ("night", "low_light", "wet", "deep_underground", "sunlight"):
            diags.append(Diagnostic("ERROR", path, f"{ptr}.predicate", "codec.value", "valid racial_environment predicate", str(pred)))


def check_entity_action(
    obj: Any,
    path: str,
    ptr: str,
    defined_timers: set[str],
    diags: list[Diagnostic],
    action_stats: dict[str, Any],
) -> None:
    if not isinstance(obj, dict):
        diags.append(Diagnostic("ERROR", path, ptr, "codec.context", "entity action object", type(obj).__name__))
        return
    t = obj.get("type")
    if not isinstance(t, str) or (t not in KNOWN_ORIGINS_ENTITY_ACTIONS and t not in KNOWN_RR_ENTITY_ACTIONS):
        diags.append(Diagnostic("ERROR", path, f"{ptr}.type", "codec.context", "registered entity action", str(t)))
        return
    if t == "origins:area_of_effect":
        diags.append(Diagnostic("ERROR", path, ptr, "codec.aoe", "runic_races:afflict_hostiles", t))
    if t == "origins:and":
        if "conditions" in obj:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.conditions", "codec.context", "actions list (not conditions)", "conditions"))
        acts = obj.get("actions")
        if not isinstance(acts, list):
            diags.append(Diagnostic("ERROR", path, f"{ptr}.actions", "codec.context", "actions list", str(type(acts).__name__)))
        else:
            for idx, a in enumerate(acts):
                check_entity_action(a, path, f"{ptr}.actions[{idx}]", defined_timers, diags, action_stats)
    elif t == "origins:if_else":
        check_entity_condition(obj.get("condition"), path, f"{ptr}.condition", diags, defined_timers)
        if "if_action" in obj and obj["if_action"] is not None:
            check_entity_action(obj["if_action"], path, f"{ptr}.if_action", defined_timers, diags, action_stats)
        if "else_action" in obj and obj["else_action"] is not None:
            # Record denial branch separately so we can verify denial never touches timers.
            denial_stats = {"timer_changes": [], "presentations": [], "costs": []}
            check_entity_action(obj["else_action"], path, f"{ptr}.else_action", defined_timers, diags, denial_stats)
            if denial_stats["timer_changes"]:
                diags.append(Diagnostic("ERROR", path, f"{ptr}.else_action", "timers.denial", "no timer mutation on denial", str(denial_stats["timer_changes"])))
    elif t in ("runic_races:paid_cast", "runic_races:checked_place_trap", "runic_races:checked_summon_minion", "runic_races:safe_velocity"):
        if t == "runic_races:paid_cast":
            action_stats["costs"].append((obj.get("resource"), obj.get("amount"), "paid_cast"))
        if t == "runic_races:checked_place_trap":
            kind = obj.get("kind", "web")
            if kind not in ("web", "blast"):
                diags.append(Diagnostic("ERROR", path, f"{ptr}.kind", "codec.value", "web or blast", str(kind)))
        if t == "runic_races:checked_summon_minion":
            if obj.get("entity") != "runic_races:grave_servant":
                diags.append(Diagnostic("ERROR", path, f"{ptr}.entity", "codec.value", "runic_races:grave_servant", str(obj.get("entity"))))
        if "success_action" in obj and obj["success_action"] is not None:
            check_entity_action(obj["success_action"], path, f"{ptr}.success_action", defined_timers, diags, action_stats)
        if "denial_action" in obj and obj["denial_action"] is not None:
            denial_stats = {"timer_changes": [], "presentations": [], "costs": []}
            check_entity_action(obj["denial_action"], path, f"{ptr}.denial_action", defined_timers, diags, denial_stats)
            if denial_stats["timer_changes"]:
                diags.append(Diagnostic("ERROR", path, f"{ptr}.denial_action", "timers.denial", "no timer mutation on denial", str(denial_stats["timer_changes"])))
    elif t in ("origins:change_resource", "runic_races:cooldown_decay"):
        res = obj.get("resource")
        if isinstance(res, str) and res.startswith(f"{NS}:") and res.endswith("_cooldown_timer"):
            if res not in defined_timers:
                diags.append(Diagnostic("ERROR", path, f"{ptr}.resource", "timers.reference", f"one of {sorted(defined_timers)}", res))
            action_stats["timer_changes"].append((t, res, obj.get("change")))
    elif t == "runic_races:signature_presentation":
        action_stats["presentations"].append(obj.get("key"))
    elif t == "runic_races:consume_mana":
        action_stats["costs"].append(("mana", obj.get("amount"), "consume_mana"))
    elif t == "runic_races:consume_stamina":
        action_stats["costs"].append(("stamina", obj.get("amount"), "consume_stamina"))
    elif t == "runic_races:place_trap":
        kind = obj.get("kind", "web")
        dur = obj.get("duration_ticks", 6000)
        if kind not in ("web", "blast"):
            diags.append(Diagnostic("ERROR", path, f"{ptr}.kind", "codec.value", "web or blast", str(kind)))
        if not isinstance(dur, int) or dur < 1 or dur > 72000:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.duration_ticks", "codec.value", "int in [1,72000]", str(dur)))
    elif t == "runic_races:summon_minion":
        if obj.get("entity") != "runic_races:grave_servant":
            diags.append(Diagnostic("ERROR", path, f"{ptr}.entity", "codec.value", "runic_races:grave_servant", str(obj.get("entity"))))
        cnt = obj.get("count", 1)
        dur = obj.get("duration_ticks", 1200)
        rad = obj.get("radius", 2.5)
        if not isinstance(cnt, int) or cnt < 1 or cnt > 8:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.count", "codec.value", "int in [1,8]", str(cnt)))
        if not isinstance(dur, int) or dur < 1 or dur > 72000:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.duration_ticks", "codec.value", "int in [1,72000]", str(dur)))
        if not isinstance(rad, (int, float)) or rad < 0.5 or rad > 16.0:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.radius", "codec.value", "number in [0.5,16.0]", str(rad)))
    elif t in ("runic_races:afflict_hostiles", "runic_races:buff_allies"):
        effects = obj.get("effects", [])
        if not isinstance(effects, list) or len(effects) > 16:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.effects", "codec.value", "list len <= 16", str(len(effects) if isinstance(effects, list) else type(effects).__name__)))
        else:
            for idx, eff in enumerate(effects):
                if not isinstance(eff, dict) or not isinstance(eff.get("effect"), str) or not RESLOC_RE.match(eff["effect"]):
                    diags.append(Diagnostic("ERROR", path, f"{ptr}.effects[{idx}].effect", "codec.value", "valid effect ResourceLocation", str(eff)))
                d = eff.get("duration_ticks", 100) if isinstance(eff, dict) else None
                a = eff.get("amplifier", 0) if isinstance(eff, dict) else None
                if not isinstance(d, int) or d < 1 or d > 72000:
                    diags.append(Diagnostic("ERROR", path, f"{ptr}.effects[{idx}].duration_ticks", "codec.value", "int in [1,72000]", str(d)))
                if not isinstance(a, int) or a < 0 or a > 255:
                    diags.append(Diagnostic("ERROR", path, f"{ptr}.effects[{idx}].amplifier", "codec.value", "int in [0,255]", str(a)))


def check_subpower(
    sub_key: str,
    sub: Any,
    path: str,
    ptr: str,
    bundle_id: str,
    defined_timers: set[str],
    diags: list[Diagnostic],
    bundle_stats: dict[str, Any],
) -> None:
    if not isinstance(sub, dict):
        diags.append(Diagnostic("ERROR", path, ptr, "bundles.shape", "subpower JSON object", type(sub).__name__))
        return
    t = sub.get("type")
    if not isinstance(t, str) or (t not in KNOWN_ORIGINS_POWER_TYPES and t not in KNOWN_RR_POWER_TYPES):
        diags.append(Diagnostic("ERROR", path, f"{ptr}.type", "codec.context", "registered power type", str(t)))
        return

    if "condition" in sub and sub["condition"] is not None:
        check_entity_condition(sub["condition"], path, f"{ptr}.condition", diags, defined_timers)
    if "damage_condition" in sub and sub["damage_condition"] is not None:
        check_damage_condition(sub["damage_condition"], path, f"{ptr}.damage_condition", diags)

    if t == "origins:resource":
        mn, mx, sv = sub.get("min"), sub.get("max"), sub.get("start_value", 0)
        if mn != 0 or sv != 0 or not isinstance(mx, int) or mx <= 0:
            diags.append(Diagnostic("ERROR", path, ptr, "timers.bounds", "min=0 start_value=0 max>0", f"min={mn} start={sv} max={mx}"))
        hr = sub.get("hud_render")
        if not isinstance(hr, dict) or hr.get("should_render") is not False:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.hud_render", "timers.hud", "should_render=false", str(hr)))
        else:
            sprite = hr.get("sprite_location")
            if sprite is not None and sprite not in VALID_HUD_SPRITES:
                diags.append(Diagnostic("ERROR", path, f"{ptr}.hud_render.sprite_location", "timers.sprite", str(sorted(VALID_HUD_SPRITES)), str(sprite)))
        bundle_stats["timers"][f"{NS}:{bundle_id}_{sub_key}"] = mx
    elif t == "origins:action_over_time":
        interval = sub.get("interval", 20)
        if not isinstance(interval, int) or interval < 1:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.interval", "codec.value", "int >= 1", str(interval)))
        if "entity_action" in sub:
            stats = {"timer_changes": [], "presentations": [], "costs": []}
            check_entity_action(sub["entity_action"], path, f"{ptr}.entity_action", defined_timers, diags, stats)
            for act_type, res, chg in stats["timer_changes"]:
                if act_type == "runic_races:cooldown_decay":
                    bundle_stats["decays"].append((res, interval, chg))
                    if chg != -interval:
                        diags.append(Diagnostic("ERROR", path, f"{ptr}.entity_action", "timers.decay", f"change={-interval}", f"change={chg}"))
    elif t == "origins:active_self":
        key = sub.get("key")
        if not isinstance(key, dict) or key.get("key") != "key.origins.primary_active" or key.get("continuous") is not False:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.key", "timers.active_key", "key.origins.primary_active noncontinuous", str(key)))
        if sub.get("cooldown") != 0:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.cooldown", "timers.engine_cd", "0", str(sub.get("cooldown"))))
        stats = {"timer_changes": [], "presentations": [], "costs": []}
        if "entity_action" in sub:
            check_entity_action(sub["entity_action"], path, f"{ptr}.entity_action", defined_timers, diags, stats)
        bundle_stats["active_self"] = stats
    elif t == "runic_races:racial_ability":
        kind = sub.get("kind")
        cd = sub.get("cooldown_ticks")
        dur = sub.get("duration_ticks")
        params = sub.get("parameters")
        if kind not in ABILITY_REQUIRED_KEYS:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.kind", "codec.value", "valid AbilityKind", str(kind)))
        else:
            if not isinstance(cd, int) or cd < 10 or cd > 72000:
                diags.append(Diagnostic("ERROR", path, f"{ptr}.cooldown_ticks", "timers.bounds", "int in [10,72000]", str(cd)))
            if not isinstance(dur, int) or dur < 1 or dur > 1200:
                diags.append(Diagnostic("ERROR", path, f"{ptr}.duration_ticks", "codec.value", "int in [1,1200]", str(dur)))
            if isinstance(cd, int) and isinstance(dur, int) and cd < dur:
                diags.append(Diagnostic("ERROR", path, ptr, "timers.bounds", "cooldown_ticks >= duration_ticks", f"{cd} < {dur}"))
            if not isinstance(params, dict) or set(params.keys()) != ABILITY_REQUIRED_KEYS[kind]:
                diags.append(Diagnostic("ERROR", path, f"{ptr}.parameters", "codec.value", str(sorted(ABILITY_REQUIRED_KEYS[kind])), str(sorted(params.keys()) if isinstance(params, dict) else params)))
            elif "move_ticks" in params:
                mt = params["move_ticks"]
                max_r = max(params.get("range", 0), params.get("land_range", 0))
                if mt < 1 or max_r > mt * 0.75 + 1e-9:
                    diags.append(Diagnostic("ERROR", path, f"{ptr}.parameters", "codec.value", "range <= move_ticks * 0.75", f"range={max_r} move_ticks={mt}"))
            bundle_stats["racial_ability"] = (kind, cd, dur)
    elif t == "runic_races:racial_traits":
        vals = sub.get("values")
        if not isinstance(vals, dict):
            diags.append(Diagnostic("ERROR", path, f"{ptr}.values", "codec.value", "dict", str(type(vals).__name__)))
        else:
            for k, v in vals.items():
                if k not in TRAIT_KEYS or not isinstance(v, (int, float)) or v < 0:
                    diags.append(Diagnostic("ERROR", path, f"{ptr}.values.{k}", "codec.value", "known non-negative trait", f"{k}={v}"))
            if "dry_after" in vals or "wet_refresh" in vals:
                da, wr = vals.get("dry_after"), vals.get("wet_refresh")
                if not (isinstance(da, (int, float)) and isinstance(wr, (int, float)) and 0 < wr <= da <= 1200):
                    diags.append(Diagnostic("ERROR", path, f"{ptr}.values", "codec.value", "0 < wet_refresh <= dry_after <= 1200", f"wr={wr} da={da}"))
    elif t == "runic_races:biome_affinity":
        ci = sub.get("check_interval", 20)
        if not isinstance(ci, int) or ci < 1:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.check_interval", "codec.value", "int >= 1", str(ci)))
        for tk in ("home_biome_tag", "hostile_biome_tag"):
            if tk in sub:
                if sub[tk] not in BIOME_TAG_ALLOWLIST:
                    diags.append(Diagnostic("ERROR", path, f"{ptr}.{tk}", "codec.biome_tag", str(sorted(BIOME_TAG_ALLOWLIST)), str(sub[tk])))
    elif t == "runic_races:scaling_attribute":
        ci = sub.get("check_interval", 20)
        if not isinstance(ci, int) or ci < 1:
            diags.append(Diagnostic("ERROR", path, f"{ptr}.check_interval", "codec.value", "int >= 1", str(ci)))
        op = sub.get("operation", "multiply_total")
        if op not in ("addition", "multiply_base", "multiply_total"):
            diags.append(Diagnostic("ERROR", path, f"{ptr}.operation", "codec.value", "addition|multiply_base|multiply_total", str(op)))


def check_png(data: bytes, path: str, expected_size: tuple[int, int] | None, diags: list[Diagnostic]) -> bool:
    try:
        with Image.open(io.BytesIO(data)) as img:
            img.load()
            if expected_size is not None and img.size != expected_size:
                diags.append(Diagnostic("ERROR", path, "$", "rendering.dimensions", f"{expected_size[0]}x{expected_size[1]}", f"{img.size[0]}x{img.size[1]}"))
                return False
            rgba = img.convert("RGBA")
            if rgba.getchannel("A").getbbox() is None:
                diags.append(Diagnostic("ERROR", path, "$", "rendering.blank_image", "nonblank RGBA image", "all transparent"))
                return False
            return True
    except Exception as exc:
        diags.append(Diagnostic("ERROR", path, "$", "rendering.decode", "valid PNG", str(exc)))
        return False


def validate_store(
    store: ResourceStore,
    repo: Path | None,
    *,
    strict: bool = True,
    run_gen_parity: bool = True,
) -> tuple[list[Diagnostic], dict[str, int]]:
    diags: list[Diagnostic] = []
    counts = dict(races=0, families=0, selectors=0, powers=0, timers=0, icons64=0, icons16=0)

    # 0. JAR-specific checks (duplicate entries, manifest, mixins, refmap, mods.toml, no test leaks)
    if store.is_jar:
        seen_zip: set[str] = set()
        dups: set[str] = set()
        for entry in store.raw_zip_names():
            if entry in seen_zip:
                dups.add(entry)
            seen_zip.add(entry)
        for dup in sorted(dups):
            diags.append(Diagnostic("ERROR", dup, "$", "jar.duplicate_entry", "unique ZIP member", dup))

        for entry in sorted(seen_zip):
            if "/gametest/" in entry.lower() or entry.startswith("data/runic_races/structures/"):
                diags.append(Diagnostic("ERROR", entry, "$", "jar.test_leak", "no GameTest classes/structures in release jar", entry))

        if not store.exists("META-INF/MANIFEST.MF"):
            diags.append(Diagnostic("ERROR", "META-INF/MANIFEST.MF", "$", "jar.mixin_metadata", "present", "missing"))
        else:
            manifest = store.read_text("META-INF/MANIFEST.MF")
            if "runic_races.mixins.json" not in manifest:
                diags.append(Diagnostic("ERROR", "META-INF/MANIFEST.MF", "$", "jar.mixin_metadata", "MixinConfigs: runic_races.mixins.json", "missing"))

        if not store.exists("runic_races.mixins.json"):
            diags.append(Diagnostic("ERROR", "runic_races.mixins.json", "$", "jar.mixin_metadata", "present", "missing"))
        else:
            mixins = parse_json_strict(store.read_text("runic_races.mixins.json"), "runic_races.mixins.json", diags)
            if isinstance(mixins, dict):
                refmap_name = mixins.get("refmap")
                if not isinstance(refmap_name, str) or not store.exists(refmap_name):
                    diags.append(Diagnostic("ERROR", str(refmap_name), "$", "jar.mixin_metadata", "present refmap", "missing"))
                else:
                    refmap = parse_json_strict(store.read_text(refmap_name), refmap_name, diags)
                    if not isinstance(refmap, dict) or not refmap.get("mappings"):
                        diags.append(Diagnostic("ERROR", refmap_name, "$.mappings", "jar.mixin_metadata", "non-empty refmap mappings", "empty"))
                for cls in [*mixins.get("mixins", []), *mixins.get("client", [])]:
                    cls_path = f"com/otectus/runic_races/mixin/{cls}.class"
                    if not store.exists(cls_path):
                        diags.append(Diagnostic("ERROR", cls_path, "$", "jar.mixin_class", "compiled mixin class", "missing"))

        if not store.exists("META-INF/mods.toml"):
            diags.append(Diagnostic("ERROR", "META-INF/mods.toml", "$", "jar.mods_toml", "present", "missing"))
        else:
            toml = store.read_text("META-INF/mods.toml")
            if "${" in toml:
                diags.append(Diagnostic("ERROR", "META-INF/mods.toml", "$", "jar.mods_toml", "expanded placeholders", "unexpanded ${...}"))

    # 1. Syntax & shape of all JSON and pack.mcmeta files in resources
    parsed_json: dict[str, Any] = {}
    for rel in store.list_resources():
        if rel.endswith(".json") or rel.endswith(".mcmeta"):
            obj = parse_json_strict(store.read_text(rel), rel, diags)
            if obj is not None:
                parsed_json[rel] = obj

    # Pack formats
    for mcmeta in (
        "pack.mcmeta",
        "builtin_packs/pixel_abilities/pack.mcmeta",
        "builtin_packs/clean_two_layer/pack.mcmeta",
    ):
        meta = parsed_json.get(mcmeta)
        if not isinstance(meta, dict) or meta.get("pack", {}).get("pack_format") != 15:
            diags.append(Diagnostic("ERROR", mcmeta, "$.pack.pack_format", "pack.format", "15", str(meta)))

    # 2. Parse Java source metadata when repo is available
    registry_races: dict[str, tuple[str, str]] = {}
    if repo is not None:
        registry_races = parse_race_registry(repo, diags)
        # UUID check on power factories
        power_src = repo / "src/main/java/com/otectus/runic_races/power"
        if power_src.is_dir():
            for jf in sorted(power_src.rglob("*.java")):
                txt = strip_java_comments(jf.read_text(encoding="utf-8"))
                if "UUID.fromString(" in txt:
                    diags.append(Diagnostic("ERROR", jf.relative_to(repo).as_posix(), "$", "uuids.power_literal", "derived UUID (nameUUIDFromBytes)", "UUID.fromString"))

    # 3. Layers
    fam_layer_path = f"data/{NS}/origin_layers/family.json"
    race_layer_path = f"data/{NS}/origin_layers/race.json"
    fam_layer = parsed_json.get(fam_layer_path)
    race_layer = parsed_json.get(race_layer_path)

    selector_families: list[str] = []
    if not isinstance(fam_layer, dict):
        diags.append(Diagnostic("ERROR", fam_layer_path, "$", "layers.missing", "family layer object", "missing"))
    else:
        if fam_layer.get("replace") is not True or fam_layer.get("order") != 0:
            diags.append(Diagnostic("ERROR", fam_layer_path, "$", "layers.header", "replace=true order=0", f"replace={fam_layer.get('replace')} order={fam_layer.get('order')}"))
        origins_list = fam_layer.get("origins", [])
        if not isinstance(origins_list, list) or len(origins_list) != 9:
            diags.append(Diagnostic("ERROR", fam_layer_path, "$.origins", "layers.families", "9 family selectors", str(len(origins_list) if isinstance(origins_list, list) else origins_list)))
        else:
            for idx, entry in enumerate(origins_list):
                if not isinstance(entry, str) or not entry.startswith(f"{NS}:family_"):
                    diags.append(Diagnostic("ERROR", fam_layer_path, f"$.origins[{idx}]", "layers.families", f"{NS}:family_<name>", str(entry)))
                else:
                    selector_families.append(entry.removeprefix(f"{NS}:family_"))
            if len(set(selector_families)) != len(selector_families):
                diags.append(Diagnostic("ERROR", fam_layer_path, "$.origins", "layers.families", "unique selectors", str(selector_families)))

    counts["families"] = len(set(selector_families))
    counts["selectors"] = len(selector_families)

    gated_by_family: dict[str, list[str]] = {}
    all_layer_races: list[str] = []
    if not isinstance(race_layer, dict):
        diags.append(Diagnostic("ERROR", race_layer_path, "$", "layers.missing", "race layer object", "missing"))
    else:
        if race_layer.get("replace") is not True or race_layer.get("order") != 10:
            diags.append(Diagnostic("ERROR", race_layer_path, "$", "layers.header", "replace=true order=10", f"replace={race_layer.get('replace')} order={race_layer.get('order')}"))
        blocks = race_layer.get("origins", [])
        if not isinstance(blocks, list):
            diags.append(Diagnostic("ERROR", race_layer_path, "$.origins", "layers.blocks", "list", str(type(blocks).__name__)))
        else:
            for idx, block in enumerate(blocks):
                if not isinstance(block, dict):
                    diags.append(Diagnostic("ERROR", race_layer_path, f"$.origins[{idx}]", "layers.blocks", "gated block object", type(block).__name__))
                    continue
                cond = block.get("condition", {})
                if (
                    not isinstance(cond, dict)
                    or cond.get("type") != "origins:origin"
                    or cond.get("layer") != f"{NS}:family"
                    or not isinstance(cond.get("origin"), str)
                    or not cond["origin"].startswith(f"{NS}:family_")
                ):
                    diags.append(Diagnostic("ERROR", race_layer_path, f"$.origins[{idx}].condition", "layers.gate", "origins:origin on runic_races:family", str(cond)))
                    continue
                fam = cond["origin"].removeprefix(f"{NS}:family_")
                if fam in gated_by_family:
                    diags.append(Diagnostic("ERROR", race_layer_path, f"$.origins[{idx}]", "layers.duplicate_family", "one block per family", fam))
                rlist = block.get("origins", [])
                rids = []
                for r_idx, raw_id in enumerate(rlist):
                    if not isinstance(raw_id, str) or not raw_id.startswith(f"{NS}:"):
                        diags.append(Diagnostic("ERROR", race_layer_path, f"$.origins[{idx}].origins[{r_idx}]", "layers.race_id", f"{NS}:<race>", str(raw_id)))
                    else:
                        rids.append(raw_id.removeprefix(f"{NS}:"))
                gated_by_family[fam] = rids
                all_layer_races.extend(rids)

    if set(gated_by_family.keys()) != set(selector_families):
        diags.append(Diagnostic("ERROR", race_layer_path, "$.origins", "layers.families", str(sorted(selector_families)), str(sorted(gated_by_family.keys()))))
    if len(set(all_layer_races)) != len(all_layer_races):
        diags.append(Diagnostic("ERROR", race_layer_path, "$.origins", "layers.disjoint", "disjoint race sets", "duplicate race in layer"))

    if registry_races:
        reg_set = set(registry_races.keys())
        layer_set = set(all_layer_races)
        if reg_set != layer_set:
            diags.append(Diagnostic("ERROR", race_layer_path, "$.origins", "layers.membership", str(sorted(reg_set - layer_set)), str(sorted(layer_set - reg_set))))
        for fam, rids in gated_by_family.items():
            for rid in rids:
                if rid in registry_races and registry_races[rid][0] != fam:
                    diags.append(Diagnostic("ERROR", race_layer_path, f"$.origins.{fam}", "layers.membership", f"family={registry_races[rid][0]}", f"family={fam} for {rid}"))

    # 4. Origins & Power bundles
    origin_files = [p for p in store.list_resources(f"data/{NS}/origins/") if p.endswith(".json")]
    power_files = [p for p in store.list_resources(f"data/{NS}/powers/") if p.endswith(".json")]
    power_ids_on_disk = {
        p.removeprefix(f"data/{NS}/powers/").removesuffix(".json")
        for p in power_files
    }
    counts["powers"] = len(power_files)

    expected_origin_stems = {f"family_{f}" for f in selector_families} | set(all_layer_races)
    actual_origin_stems = {p.removeprefix(f"data/{NS}/origins/").removesuffix(".json") for p in origin_files}
    if expected_origin_stems != actual_origin_stems:
        diags.append(Diagnostic("ERROR", f"data/{NS}/origins/", "$", "origins.parity", str(sorted(expected_origin_stems - actual_origin_stems)), str(sorted(actual_origin_stems - expected_origin_stems))))

    referenced_powers: set[str] = set()
    race_active_bundles: dict[str, str] = {}
    race_passive_bundles: dict[str, str] = {}
    all_timers: dict[str, int] = {}
    lang_expected_keys: set[str] = set()
    active_cooldown_seconds: dict[str, int] = {}

    for fam in selector_families:
        opath = f"data/{NS}/origins/family_{fam}.json"
        orig = parsed_json.get(opath)
        if isinstance(orig, dict):
            if orig.get("powers") != []:
                diags.append(Diagnostic("ERROR", opath, "$.powers", "origins.selector", "[]", str(orig.get("powers"))))
            for k in ("name", "description"):
                if isinstance(orig.get(k), str):
                    lang_expected_keys.add(orig[k])

    for rid in sorted(all_layer_races):
        opath = f"data/{NS}/origins/{rid}.json"
        orig = parsed_json.get(opath)
        if not isinstance(orig, dict):
            continue
        counts["races"] += 1
        for k in ("name", "description"):
            if isinstance(orig.get(k), str):
                lang_expected_keys.add(orig[k])
        icon = orig.get("icon", {})
        if not isinstance(icon, dict) or icon.get("item") != f"{NS}:{rid}_icon":
            diags.append(Diagnostic("ERROR", opath, "$.icon.item", "origins.icon", f"{NS}:{rid}_icon", str(icon)))

        plist = orig.get("powers")
        if not isinstance(plist, list) or len(plist) != 3 or len(set(plist)) != 3:
            diags.append(Diagnostic("ERROR", opath, "$.powers", "bundles.count", "3 distinct RR powers", str(plist)))
            continue
        for idx, pid in enumerate(plist):
            if not isinstance(pid, str) or not pid.startswith(f"{NS}:{rid}/"):
                diags.append(Diagnostic("ERROR", opath, f"$.powers[{idx}]", "bundles.reference", f"{NS}:{rid}/<stem>", str(pid)))
                continue
            rel_pid = pid.removeprefix(f"{NS}:")
            if rel_pid not in power_ids_on_disk:
                diags.append(Diagnostic("ERROR", opath, f"$.powers[{idx}]", "bundles.missing", "existing power JSON", pid))
            referenced_powers.add(rel_pid)
            if idx == 0:
                race_active_bundles[rid] = rel_pid
            elif idx == 1:
                race_passive_bundles[rid] = rel_pid

    extra_powers = sorted(power_ids_on_disk - referenced_powers)
    for ep in extra_powers:
        diags.append(Diagnostic("ERROR", f"data/{NS}/powers/{ep}.json", "$", "bundles.extra", "referenced by an origin", ep))

    # Validate each power file
    for rel_pid in sorted(power_ids_on_disk):
        ppath = f"data/{NS}/powers/{rel_pid}.json"
        root = parsed_json.get(ppath)
        if not isinstance(root, dict):
            continue
        if root.get("type") != "origins:multiple":
            diags.append(Diagnostic("ERROR", ppath, "$.type", "bundles.shape", "origins:multiple", str(root.get("type"))))
            continue
        for k in ("name", "description"):
            if isinstance(root.get(k), str):
                lang_expected_keys.add(root[k])
        for gate in DISALLOWED_STOCK_GATES:
            if gate in root:
                diags.append(Diagnostic("ERROR", ppath, f"$.{gate}", "bundles.loader_gate", "absent in stock data", gate))
        if "subpowers" in root:
            diags.append(Diagnostic("ERROR", ppath, "$.subpowers", "bundles.shape", "no subpowers array", "present"))
        if "badges" in root:
            badges = root["badges"]
            if not isinstance(badges, list) or not all(isinstance(b, dict) and "sprite" in b and "text" in b for b in badges):
                diags.append(Diagnostic("ERROR", ppath, "$.badges", "bundles.shape", "list of badge objects", str(badges)))
            else:
                for b in badges:
                    if isinstance(b.get("text"), str):
                        lang_expected_keys.add(b["text"])

        # Collect timer IDs defined in this file first
        defined_timers: set[str] = set()
        for k, v in root.items():
            if k in RESERVED_MULTIPLE_KEYS or k.startswith("$"):
                continue
            if not isinstance(v, dict):
                diags.append(Diagnostic("ERROR", ppath, f"$.{k}", "bundles.shape", "subpower JSON object", type(v).__name__))
                continue
            if v.get("type") == "origins:resource":
                defined_timers.add(f"{NS}:{rel_pid}_{k}")

        bundle_stats: dict[str, Any] = {"timers": {}, "decays": [], "active_self": None, "racial_ability": None}
        for k, v in root.items():
            if k in RESERVED_MULTIPLE_KEYS or k.startswith("$"):
                continue
            if isinstance(v, dict):
                check_subpower(k, v, ppath, f"$.{k}", rel_pid, defined_timers, diags, bundle_stats)

        all_timers.update(bundle_stats["timers"])

        # Active bundle checks
        is_active = rel_pid in race_active_bundles.values()
        if is_active:
            expected_timer = f"{NS}:{rel_pid}_cooldown_timer"
            tmax = bundle_stats["timers"].get(expected_timer)
            if tmax is None:
                diags.append(Diagnostic("ERROR", ppath, "$.cooldown_timer", "timers.missing", expected_timer, str(sorted(bundle_stats["timers"].keys()))))
            else:
                if tmax % 20 == 0:
                    active_cooldown_seconds[rel_pid] = tmax // 20
            has_a = bundle_stats["active_self"] is not None
            has_j = bundle_stats["racial_ability"] is not None
            if has_a == has_j:
                diags.append(Diagnostic("ERROR", ppath, "$.active_ability", "timers.active_path", "exactly one of active_self or racial_ability", f"A={has_a} J={has_j}"))
            elif has_j:
                kind, cd, _dur = bundle_stats["racial_ability"]
                race = rel_pid.split("/", 1)[0]
                if kind != race:
                    diags.append(Diagnostic("ERROR", ppath, "$.active_ability.kind", "timers.kind", race, str(kind)))
                if tmax is not None and cd != tmax:
                    diags.append(Diagnostic("ERROR", ppath, "$.cooldown_timer.max", "timers.bounds", f"cooldown_ticks={cd}", str(tmax)))
                if bundle_stats["decays"]:
                    diags.append(Diagnostic("ERROR", ppath, "$.cooldown_decay", "timers.j_decay", "no second decay on J-path", str(bundle_stats["decays"])))
            elif has_a:
                a_stats = bundle_stats["active_self"]
                if not bundle_stats["decays"]:
                    diags.append(Diagnostic("ERROR", ppath, "$.cooldown_decay", "timers.decay", "cooldown_decay present on A-path", "missing"))
                matching_sets = [chg for (at, res, chg) in a_stats["timer_changes"] if at == "origins:change_resource" and res == expected_timer]
                if tmax is not None and matching_sets != [tmax]:
                    diags.append(Diagnostic("ERROR", ppath, "$.active_ability", "timers.activation", f"single change_resource +{tmax}", str(matching_sets)))
                if len(a_stats["presentations"]) != 1:
                    diags.append(Diagnostic("ERROR", ppath, "$.active_ability", "presentation.count", "1 signature_presentation", str(a_stats["presentations"])))

                # Cost checks (RR-009)
                expected_cost = PAID_PRIMARIES.get(rel_pid)
                actual_costs = a_stats["costs"]
                if expected_cost is None:
                    if actual_costs:
                        diags.append(Diagnostic("ERROR", ppath, "$.active_ability", "cost.spec", "no cost", str(actual_costs)))
                else:
                    exp_res, exp_amt = expected_cost
                    if len(actual_costs) != 1 or actual_costs[0][0] != exp_res or actual_costs[0][1] != exp_amt or actual_costs[0][2] != "paid_cast":
                        diags.append(Diagnostic("ERROR", ppath, "$.active_ability", "cost.spec", f"paid_cast {exp_res}:{exp_amt} once", str(actual_costs)))

    counts["timers"] = len(all_timers)
    if len(all_timers) != 70:
        diags.append(Diagnostic("ERROR", f"data/{NS}/powers/", "$", "timers.count", "70 timers", str(len(all_timers))))
    for flap_path, exp_max in FLAP_TIMERS.items():
        full_id = f"{NS}:{flap_path}"
        if all_timers.get(full_id) != exp_max:
            diags.append(Diagnostic("ERROR", f"data/{NS}/powers/", full_id, "timers.flap", str(exp_max), str(all_timers.get(full_id))))
    if all_timers.get(f"{NS}:feline/nine_lives_cooldown_timer") != 18000:
        diags.append(Diagnostic("ERROR", f"data/{NS}/powers/feline/nine_lives.json", "$.cooldown_timer.max", "timers.feline", "18000", str(all_timers.get(f"{NS}:feline/nine_lives_cooldown_timer"))))

    # 5. Tags check (foreign mod references must have required=false)
    for tag_path in store.list_resources(f"data/{NS}/tags/"):
        if not tag_path.endswith(".json"):
            continue
        tdata = parsed_json.get(tag_path)
        if not isinstance(tdata, dict) or not isinstance(tdata.get("values"), list):
            diags.append(Diagnostic("ERROR", tag_path, "$.values", "tags.shape", "tag object with values list", str(type(tdata).__name__)))
            continue
        for idx, val in enumerate(tdata["values"]):
            if isinstance(val, str):
                if not TAG_RESLOC_RE.match(val):
                    diags.append(Diagnostic("ERROR", tag_path, f"$.values[{idx}]", "tags.id", "valid tag entry", val))
                ns_part = val.lstrip("#").split(":", 1)[0]
                if ns_part not in ("minecraft", "forge", NS):
                    diags.append(Diagnostic("ERROR", tag_path, f"$.values[{idx}]", "tags.optional", "required=false for foreign mod entry", val))
            elif isinstance(val, dict):
                vid = val.get("id", "")
                if not isinstance(vid, str) or not TAG_RESLOC_RE.match(vid):
                    diags.append(Diagnostic("ERROR", tag_path, f"$.values[{idx}].id", "tags.id", "valid tag entry", str(vid)))

    # 6. Localization checks
    en_us_path = f"assets/{NS}/lang/en_us.json"
    en_us = parsed_json.get(en_us_path)
    if not isinstance(en_us, dict):
        diags.append(Diagnostic("ERROR", en_us_path, "$", "text.missing", "en_us.json object", "missing"))
    else:
        for k, v in en_us.items():
            if not isinstance(v, str):
                diags.append(Diagnostic("ERROR", en_us_path, f"$.{k}", "text.type", "string", type(v).__name__))
                continue
            if "\u00a7" in v:
                diags.append(Diagnostic("ERROR", en_us_path, f"$.{k}", "text.section_sign", "no literal §", v[:40]))
            # Basic format placeholder check: reject dangling % not part of %s/%d/%f/%1$s/%% or numeric%
            for m in re.finditer(r"%([^%\s0-9.,;:!?)}\]])", v):
                tok = m.group(1)
                if not re.match(r"^(?:[1-9]\$)?(?:[0-9.]*[sdf]|s|d|f)$", tok):
                    # Allow e.g. "% " or percentage signs following digits; here m matched %<non-digit-non-punct>
                    if not (m.start() > 0 and v[m.start() - 1].isdigit()):
                        diags.append(Diagnostic("ERROR", en_us_path, f"$.{k}", "text.placeholder", "valid printf placeholder", m.group(0)))

        for req_key in sorted(lang_expected_keys):
            if req_key not in en_us:
                diags.append(Diagnostic("ERROR", en_us_path, f"$.{req_key}", "text.missing_key", "present", "missing"))

        # Check every active description states exact cooldown in seconds
        for rel_pid, secs in sorted(active_cooldown_seconds.items()):
            race, stem = rel_pid.split("/", 1)
            dkey = f"power.{NS}.{race}.{stem}.description"
            desc = en_us.get(dkey, "")
            if f"{secs}-second cooldown" not in desc and f"{secs}s cooldown" not in desc:
                diags.append(Diagnostic("ERROR", en_us_path, f"$.{dkey}", "text.cooldown", f"{secs}-second cooldown", desc[-60:]))

    if repo is not None:
        ui_file = repo / "tools/ui_lang.json"
        race_file = repo / "tools/race_lang.json"
        if ui_file.is_file() and race_file.is_file():
            ui_d = parse_json_strict(ui_file.read_text(encoding="utf-8"), "tools/ui_lang.json", diags)
            race_d = parse_json_strict(race_file.read_text(encoding="utf-8"), "tools/race_lang.json", diags)
            if isinstance(ui_d, dict) and isinstance(race_d, dict):
                overlap = sorted(set(ui_d) & set(race_d))
                if overlap:
                    diags.append(Diagnostic("ERROR", "tools/ui_lang.json", "$", "text.overlap", "zero overlap with race_lang.json", str(overlap)))
                if isinstance(en_us, dict):
                    merged = {**ui_d, **race_d}
                    if merged != en_us:
                        diags.append(Diagnostic("ERROR", en_us_path, "$", "text.merged_parity", f"{len(merged)} merged keys", f"{len(en_us)} keys (differs)"))

    # 7. Rendering & Asset Parity
    ability_prefix = f"assets/{NS}/textures/gui/ability/"
    pixel_prefix = f"builtin_packs/pixel_abilities/{ability_prefix}"
    default_icons = sorted(p.removeprefix(ability_prefix) for p in store.list_resources(ability_prefix) if p.endswith(".png"))
    pixel_icons = sorted(p.removeprefix(pixel_prefix) for p in store.list_resources(pixel_prefix) if p.endswith(".png"))
    counts["icons64"] = len(default_icons)
    counts["icons16"] = len(pixel_icons)

    expected_icon_stems = sorted(
        t.removeprefix(f"{NS}:").removesuffix("_cooldown_timer") + ".png"
        for t in all_timers
    )
    if default_icons != expected_icon_stems:
        diags.append(Diagnostic("ERROR", ability_prefix, "$", "rendering.icons", str(sorted(set(expected_icon_stems) - set(default_icons))), str(sorted(set(default_icons) - set(expected_icon_stems)))))
    if pixel_icons != expected_icon_stems:
        diags.append(Diagnostic("ERROR", pixel_prefix, "$", "rendering.icons", str(sorted(set(expected_icon_stems) - set(pixel_icons))), str(sorted(set(pixel_icons) - set(expected_icon_stems)))))

    for rel_icon in default_icons:
        check_png(store.read_bytes(ability_prefix + rel_icon), ability_prefix + rel_icon, (64, 64), diags)
    for rel_icon in pixel_icons:
        check_png(store.read_bytes(pixel_prefix + rel_icon), pixel_prefix + rel_icon, (16, 16), diags)

    if not store.exists("builtin_packs/pixel_abilities/pack.png"):
        diags.append(Diagnostic("ERROR", "builtin_packs/pixel_abilities/pack.png", "$", "rendering.pack_icon", "64x64 pack.png", "missing"))
    else:
        check_png(store.read_bytes("builtin_packs/pixel_abilities/pack.png"), "builtin_packs/pixel_abilities/pack.png", (64, 64), diags)

    # Item portraits & models for all 64 races + heritage_orb
    for rid in sorted(all_layer_races):
        tpath = f"assets/{NS}/textures/item/{rid}.png"
        mpath = f"assets/{NS}/models/item/{rid}_icon.json"
        if not store.exists(tpath):
            diags.append(Diagnostic("ERROR", tpath, "$", "rendering.item_texture", "64x64 portrait", "missing"))
        else:
            check_png(store.read_bytes(tpath), tpath, (64, 64), diags)
        mdata = parsed_json.get(mpath)
        if not isinstance(mdata, dict) or mdata.get("textures", {}).get("layer0") != f"{NS}:item/{rid}":
            diags.append(Diagnostic("ERROR", mpath, "$.textures.layer0", "rendering.item_model", f"{NS}:item/{rid}", str(mdata)))

    if not store.exists(f"assets/{NS}/textures/item/heritage_orb.png"):
        diags.append(Diagnostic("ERROR", f"assets/{NS}/textures/item/heritage_orb.png", "$", "rendering.item_texture", "present", "missing"))
    if not store.exists(f"assets/{NS}/models/item/heritage_orb.json"):
        diags.append(Diagnostic("ERROR", f"assets/{NS}/models/item/heritage_orb.json", "$", "rendering.item_model", "present", "missing"))

    # Particles & frames
    particle_jsons = [p for p in store.list_resources(f"assets/{NS}/particles/") if p.endswith(".json")]
    referenced_frames: set[str] = set()
    for pjson in particle_jsons:
        pdata = parsed_json.get(pjson)
        if not isinstance(pdata, dict) or not isinstance(pdata.get("textures"), list) or not pdata["textures"]:
            diags.append(Diagnostic("ERROR", pjson, "$.textures", "rendering.particle", "non-empty textures list", str(pdata)))
            continue
        for tex in pdata["textures"]:
            if isinstance(tex, str) and tex.startswith(f"{NS}:"):
                fname = tex.removeprefix(f"{NS}:") + ".png"
                referenced_frames.add(fname)
                fpath = f"assets/{NS}/textures/particle/{fname}"
                if not store.exists(fpath):
                    diags.append(Diagnostic("ERROR", fpath, "$", "rendering.particle_frame", "present", "missing"))
                else:
                    check_png(store.read_bytes(fpath), fpath, None, diags)

    # Overlays (3)
    overlay_files = [p for p in store.list_resources(f"assets/{NS}/textures/gui/overlay/") if p.endswith(".png")]
    if len(overlay_files) < 3:
        diags.append(Diagnostic("ERROR", f"assets/{NS}/textures/gui/overlay/", "$", "rendering.overlays", ">=3 overlays", str(len(overlay_files))))
    for ov in overlay_files:
        check_png(store.read_bytes(ov), ov, None, diags)

    # Sounds + subtitles
    sounds_path = f"assets/{NS}/sounds.json"
    sounds = parsed_json.get(sounds_path)
    if not isinstance(sounds, dict):
        diags.append(Diagnostic("ERROR", sounds_path, "$", "rendering.sounds", "sounds.json object", "missing"))
    else:
        for sid, entry in sounds.items():
            if not isinstance(entry, dict) or not isinstance(entry.get("subtitle"), str):
                diags.append(Diagnostic("ERROR", sounds_path, f"$.{sid}.subtitle", "rendering.sounds", "subtitle key", str(entry)))
            elif isinstance(en_us, dict) and entry["subtitle"] not in en_us:
                diags.append(Diagnostic("ERROR", en_us_path, f"$.{entry['subtitle']}", "text.missing_subtitle", "present", "missing"))

    # Java <-> resource parity checks when repo is available
    if repo is not None:
        reg_icons = parse_mod_items_icons(repo)
        exp_reg_icons = {f"{r}_icon" for r in all_layer_races}
        if reg_icons != exp_reg_icons:
            diags.append(Diagnostic("ERROR", "ModItems.java", "$", "rendering.item_registry", str(sorted(exp_reg_icons - reg_icons)), str(sorted(reg_icons - exp_reg_icons))))

        if isinstance(sounds, dict):
            reg_sounds = parse_mod_sounds(repo)
            if set(sounds.keys()) != reg_sounds:
                diags.append(Diagnostic("ERROR", sounds_path, "$", "rendering.sounds_registry", str(sorted(reg_sounds - set(sounds.keys()))), str(sorted(set(sounds.keys()) - reg_sounds))))

        flags = parse_race_state_flags(repo)
        expected_runes = {f"{f.lower()}.png" for f in flags}
        rune_prefix = f"assets/{NS}/textures/gui/rune/"
        actual_runes = {p.removeprefix(rune_prefix) for p in store.list_resources(rune_prefix) if p.endswith(".png")}
        if actual_runes != expected_runes:
            diags.append(Diagnostic("ERROR", rune_prefix, "$", "rendering.runes", str(sorted(expected_runes - actual_runes)), str(sorted(actual_runes - expected_runes))))
        for r in sorted(actual_runes):
            check_png(store.read_bytes(rune_prefix + r), rune_prefix + r, (16, 16), diags)

        wing_tex = parse_wing_textures(repo)
        wing_prefix = f"assets/{NS}/textures/entity/"
        actual_wings = {p.removeprefix(wing_prefix) for p in store.list_resources(wing_prefix) if p.endswith(".png")}
        expected_wings = wing_tex | LEGACY_WING_ALLOWLIST
        if actual_wings != expected_wings:
            diags.append(Diagnostic("ERROR", wing_prefix, "$", "rendering.wings", str(sorted(expected_wings - actual_wings)), str(sorted(actual_wings - expected_wings))))
        for w in sorted(wing_tex):
            if store.exists(wing_prefix + w):
                check_png(store.read_bytes(wing_prefix + w), wing_prefix + w, (64, 64), diags)

        hud_entries = parse_ability_icons(repo)
        hud_timers = {f"{NS}:{rp}" for (_r, rp, _a) in hud_entries}
        if hud_timers != set(all_timers.keys()):
            diags.append(Diagnostic("ERROR", "AbilityIconRegistry.java", "$", "rendering.hud_timers", str(sorted(set(all_timers.keys()) - hud_timers)), str(sorted(hud_timers - set(all_timers.keys())))))

    # 8. Generator bidirectional parity in temp dir (source checkout only)
    if run_gen_parity and repo is not None and not store.is_jar:
        with tempfile.TemporaryDirectory(prefix="rr-validate-gen-") as tmp_str:
            tmp = Path(tmp_str)
            proc = subprocess.run(
                [sys.executable, "-B", str(repo / "tools/generate_races.py"), "--output-root", str(tmp)],
                capture_output=True, text=True, check=False,
            )
            if proc.returncode != 0:
                diags.append(Diagnostic("ERROR", "tools/generate_races.py", "$", "generator.parity", "exit 0", f"exit {proc.returncode}: {proc.stderr.strip()}"))
            else:
                gen_root = tmp / "src/main/resources"
                gen_rel_paths = set()
                for gfile in sorted(gen_root.rglob("*.json")):
                    rel = gfile.relative_to(gen_root).as_posix()
                    gen_rel_paths.add(rel)
                    if not store.exists(rel):
                        diags.append(Diagnostic("ERROR", rel, "$", "generator.parity", "present on disk", "missing"))
                    else:
                        g_parsed = json.loads(gfile.read_text(encoding="utf-8"))
                        s_parsed = parsed_json.get(rel)
                        if g_parsed != s_parsed:
                            diags.append(Diagnostic("ERROR", rel, "$", "generator.parity", "matches generator output", "differs"))
                for sub in ("origins", "powers", "origin_layers"):
                    for disk_rel in store.list_resources(f"data/{NS}/{sub}/"):
                        if disk_rel.endswith(".json") and disk_rel not in gen_rel_paths:
                            diags.append(Diagnostic("ERROR", disk_rel, "$", "generator.parity", "emitted by generator", "extra stray file"))

    diags.sort()
    return diags, counts


def run_self_test(repo: Path) -> int:
    """Copy the checkout into temp fixtures and verify every negative test fails on its exact rule."""
    with tempfile.TemporaryDirectory(prefix="rr-selftest-base-") as base_str:
        base = Path(base_str) / "repo"
        shutil.copytree(repo / "src/main", base / "src/main")
        shutil.copytree(repo / "tools", base / "tools")

        # Confirm clean copy passes first
        clean_store = ResourceStore(root=base)
        clean_diags, _ = validate_store(clean_store, base, run_gen_parity=False)
        clean_store.close()
        if any(d.severity == "ERROR" for d in clean_diags):
            print("SELF-TEST ABORT: baseline copy did not pass:", file=sys.stderr)
            for d in clean_diags:
                print(" ", d.format(), file=sys.stderr)
            return 1

        def copy_case(name: str) -> Path:
            dst = Path(base_str) / name
            shutil.copytree(base, dst)
            return dst

        cases: list[tuple[str, str, Any]] = []

        # 1. Delete single icon
        def mut_del_icon(p: Path) -> None:
            (p / "src/main/resources/assets/runic_races/textures/gui/ability/primian/stroke_of_fortune.png").unlink()
        cases.append(("delete_icon", "rendering.icons", mut_del_icon))

        # 2. Invent extra power
        def mut_extra_power(p: Path) -> None:
            (p / "src/main/resources/data/runic_races/powers/primian/invented.json").write_text(
                '{"type":"origins:multiple","name":"a","description":"b"}\n', encoding="utf-8"
            )
        cases.append(("invent_power", "bundles.extra", mut_extra_power))

        # 3. Duplicate JSON key
        def mut_dup_key(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/origins/primian.json"
            txt = f.read_text(encoding="utf-8")
            f.write_text(txt.replace('"order":', '"order": 1, "order":'), encoding="utf-8")
        cases.append(("duplicate_json_key", "syntax.duplicate_key", mut_dup_key))

        # 4. Substitute condition for action
        def mut_cond_for_act(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/powers/primian/stroke_of_fortune.json"
            d = json.loads(f.read_text(encoding="utf-8"))
            d["active_ability"]["entity_action"]["actions"].insert(0, {"type": "origins:daytime"})
            f.write_text(json.dumps(d, indent=2), encoding="utf-8")
        cases.append(("condition_as_action", "codec.context", mut_cond_for_act))

        # 5. Break timer ID reference
        def mut_timer_ref(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/powers/primian/stroke_of_fortune.json"
            txt = f.read_text(encoding="utf-8")
            f.write_text(txt.replace("stroke_of_fortune_cooldown_timer", "broken_cooldown_timer", 1), encoding="utf-8")
        cases.append(("broken_timer_id", "timers.reference", mut_timer_ref))

        # 6. Drop one family
        def mut_drop_family(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/origin_layers/family.json"
            d = json.loads(f.read_text(encoding="utf-8"))
            d["origins"].pop()
            f.write_text(json.dumps(d, indent=2), encoding="utf-8")
        cases.append(("drop_family", "layers.families", mut_drop_family))

        # 7. Omitted child power from origin
        def mut_omit_power(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/origins/primian.json"
            d = json.loads(f.read_text(encoding="utf-8"))
            d["powers"].pop()
            f.write_text(json.dumps(d, indent=2), encoding="utf-8")
        cases.append(("omit_power", "bundles.count", mut_omit_power))

        # 8. Invalid badge placement (scalar instead of list of objects)
        def mut_bad_badge(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/powers/primian/stroke_of_fortune.json"
            d = json.loads(f.read_text(encoding="utf-8"))
            d["badges"] = "bad"
            f.write_text(json.dumps(d, indent=2), encoding="utf-8")
        cases.append(("invalid_badge", "bundles.shape", mut_bad_badge))

        # 9. Fixed literal UUID in power factory
        def mut_power_uuid(p: Path) -> None:
            f = p / "src/main/java/com/otectus/runic_races/power/BiomeAffinityPower.java"
            f.write_text(f.read_text(encoding="utf-8") + "\n// test\n/* */ class X { java.util.UUID u = java.util.UUID.fromString(\"00000000-0000-0000-0000-000000000001\"); }\n", encoding="utf-8")
        cases.append(("fixed_power_uuid", "uuids.power_literal", mut_power_uuid))

        # 10. Mismatched cost on paid primary
        def mut_bad_cost(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/powers/magi/arcane_overflow.json"
            txt = f.read_text(encoding="utf-8")
            f.write_text(txt.replace('"amount": 30', '"amount": 99'), encoding="utf-8")
        cases.append(("mismatched_cost", "cost.spec", mut_bad_cost))

        # 11. Bad timer max (mismatched with cooldown_ticks on J-path)
        def mut_bad_timer_max(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/powers/colossan/colossal_heave.json"
            d = json.loads(f.read_text(encoding="utf-8"))
            d["cooldown_timer"]["max"] = 999
            f.write_text(json.dumps(d, indent=2), encoding="utf-8")
        cases.append(("bad_timer_max", "timers.bounds", mut_bad_timer_max))

        # 12. Disabled-but-missing sprite (spade.png)
        def mut_bad_sprite(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/powers/primian/stroke_of_fortune.json"
            d = json.loads(f.read_text(encoding="utf-8"))
            d["cooldown_timer"]["hud_render"]["sprite_location"] = "origins:textures/gui/community/spade.png"
            f.write_text(json.dumps(d, indent=2), encoding="utf-8")
        cases.append(("missing_sprite", "timers.sprite", mut_bad_sprite))

        # 13. Invalid damage message ID (mob_projectile)
        def mut_bad_dmg_name(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/powers/demon/holy_vulnerability.json"
            d = json.loads(f.read_text(encoding="utf-8"))
            d["holy"]["damage_condition"]["conditions"][0]["name"] = "mob_projectile"
            f.write_text(json.dumps(d, indent=2), encoding="utf-8")
        cases.append(("invalid_damage_name", "codec.damage_name", mut_bad_dmg_name))

        # 14. Unknown biome tag
        def mut_bad_biome_tag(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/powers/ice_elf/winters_child.json"
            txt = f.read_text(encoding="utf-8")
            f.write_text(txt.replace("forge:is_cold", "forge:not_a_real_biome_tag"), encoding="utf-8")
        cases.append(("unknown_biome_tag", "codec.biome_tag", mut_bad_biome_tag))

        # 15. Blank PNG image
        def mut_blank_png(p: Path) -> None:
            f = p / "src/main/resources/assets/runic_races/textures/gui/ability/primian/stroke_of_fortune.png"
            Image.new("RGBA", (64, 64), (0, 0, 0, 0)).save(f)
        cases.append(("blank_image", "rendering.blank_image", mut_blank_png))

        # 16. Wrong icon resolution
        def mut_wrong_res(p: Path) -> None:
            f = p / "src/main/resources/assets/runic_races/textures/gui/ability/primian/stroke_of_fortune.png"
            Image.new("RGBA", (32, 32), (255, 0, 0, 255)).save(f)
        cases.append(("wrong_resolution", "rendering.dimensions", mut_wrong_res))

        # 17. Wrong family in race layer
        def mut_wrong_family(p: Path) -> None:
            f = p / "src/main/resources/data/runic_races/origin_layers/race.json"
            d = json.loads(f.read_text(encoding="utf-8"))
            # Move primian from human to elven
            d["origins"][0]["origins"].remove("runic_races:primian")
            d["origins"][1]["origins"].append("runic_races:primian")
            f.write_text(json.dumps(d, indent=2), encoding="utf-8")
        cases.append(("wrong_family", "layers.membership", mut_wrong_family))

        failures = 0
        for name, expected_rule, mutator in cases:
            case_dir = copy_case(name)
            mutator(case_dir)
            st = ResourceStore(root=case_dir)
            ds, _ = validate_store(st, case_dir, run_gen_parity=False)
            st.close()
            rules_hit = {d.rule for d in ds if d.severity == "ERROR"}
            if expected_rule not in rules_hit:
                print(f"SELF-TEST FAIL [{name}]: expected rule '{expected_rule}', got {sorted(rules_hit)}", file=sys.stderr)
                failures += 1

        # 18 & 19. JAR-level negative tests: duplicate ZIP entry & missing manifest/empty refmap
        import warnings
        jar_dup = Path(base_str) / "dup.jar"
        with warnings.catch_warnings():
            warnings.simplefilter("ignore", UserWarning)
            with zipfile.ZipFile(jar_dup, "w") as zf:
                zf.writestr("META-INF/MANIFEST.MF", "MixinConfigs: runic_races.mixins.json\n")
                zf.writestr("pack.mcmeta", '{"pack":{"pack_format":15,"description":"x"}}\n')
                zf.writestr("pack.mcmeta", '{"pack":{"pack_format":15,"description":"x"}}\n')
        st = ResourceStore(jar_path=jar_dup)
        ds, _ = validate_store(st, None, run_gen_parity=False)
        st.close()
        if "jar.duplicate_entry" not in {d.rule for d in ds if d.severity == "ERROR"}:
            print("SELF-TEST FAIL [jar_duplicate_entry]: expected jar.duplicate_entry", file=sys.stderr)
            failures += 1

        jar_bad_meta = Path(base_str) / "bad_meta.jar"
        with zipfile.ZipFile(jar_bad_meta, "w") as zf:
            zf.writestr("runic_races.mixins.json", '{"refmap":"runic_races.refmap.json","mixins":[]}\n')
            zf.writestr("runic_races.refmap.json", '{"mappings":{}}\n')
        st = ResourceStore(jar_path=jar_bad_meta)
        ds, _ = validate_store(st, None, run_gen_parity=False)
        st.close()
        if "jar.mixin_metadata" not in {d.rule for d in ds if d.severity == "ERROR"}:
            print("SELF-TEST FAIL [jar_mixin_metadata]: expected jar.mixin_metadata", file=sys.stderr)
            failures += 1

        if failures:
            return 1
        print(f"SELF-TEST PASS: {len(cases) + 2} negative fixtures failed on their expected rules.")
        return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--strict", action="store_true", help="Fail on any warning as well as error.")
    parser.add_argument("--self-test", action="store_true", help="Run isolated negative fixture mutations.")
    parser.add_argument("--jar", type=Path, help="Validate a built distribution JAR instead of source resources.")
    parser.add_argument("--root", type=Path, default=REPO, help="Repository root for source checks.")
    args = parser.parse_args(argv)

    if args.self_test:
        if not args.root.is_dir():
            print(f"ERROR: Repository root not found: {args.root}", file=sys.stderr)
            return 2
        return run_self_test(args.root.resolve())

    if args.jar is not None:
        if not args.jar.is_file():
            print(f"ERROR: JAR file not found: {args.jar}", file=sys.stderr)
            return 2
        store = ResourceStore(jar_path=args.jar.resolve())
        repo_ctx = args.root.resolve() if args.root.is_dir() else None
        try:
            diags, counts = validate_store(store, repo_ctx, strict=args.strict, run_gen_parity=False)
        finally:
            store.close()
    else:
        if not args.root.is_dir():
            print(f"ERROR: Repository root not found: {args.root}", file=sys.stderr)
            return 2
        store = ResourceStore(root=args.root.resolve())
        try:
            diags, counts = validate_store(store, args.root.resolve(), strict=args.strict, run_gen_parity=True)
        finally:
            store.close()

    errors = [d for d in diags if d.severity == "ERROR"]
    warnings = [d for d in diags if d.severity == "WARN"]
    for d in diags:
        print(d.format(), file=sys.stderr if d.severity == "ERROR" else sys.stdout)

    failed = bool(errors) or (args.strict and bool(warnings))
    status = "FAIL" if failed else "PASS"
    print(
        f"{status} races={counts['races']} families={counts['families']} selectors={counts['selectors']} "
        f"powers={counts['powers']} timers={counts['timers']} icons64={counts['icons64']} "
        f"icons16={counts['icons16']} errors={len(errors)} warnings={len(warnings)}"
    )
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
