#!/usr/bin/env python3
"""Validate the assembled distribution JAR across all 64 races and write build/release-audit.json."""
import argparse
import hashlib
import json
import struct
import sys
import zipfile
from pathlib import Path

from validate_races import ResourceStore, validate_store

REPO = Path(__file__).resolve().parents[1]


def fail(msg: str) -> None:
    print(f"AUDIT FAIL: {msg}", file=sys.stderr)
    raise SystemExit(1)


def main() -> int:
    props_path = REPO / "gradle.properties"
    if not props_path.is_file():
        print(f"ERROR: gradle.properties not found at {props_path}", file=sys.stderr)
        return 2
    properties = props_path.read_text(encoding="utf-8")
    version = next(
        (line.split("=", 1)[1].strip() for line in properties.splitlines() if line.startswith("mod_version=")),
        None,
    )
    if not version:
        fail("mod_version missing from gradle.properties")

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", nargs="?", default=f"build/libs/runic_races-{version}.jar")
    args = parser.parse_args()
    path = Path(args.jar)
    if not path.is_file():
        print(f"ERROR: Artifact JAR not found: {path}", file=sys.stderr)
        return 2

    # Run full RR-001 validator over the JAR
    store = ResourceStore(jar_path=path.resolve())
    try:
        diags, counts = validate_store(store, REPO, strict=True, run_gen_parity=False)
    finally:
        store.close()

    errors = [d for d in diags if d.severity == "ERROR"]
    warnings = [d for d in diags if d.severity == "WARN"]
    if errors or warnings:
        for d in diags:
            print(d.format(), file=sys.stderr)
        fail(f"validate_races failed on JAR: {len(errors)} errors, {len(warnings)} warnings")

    with zipfile.ZipFile(path) as jar:
        raw_names = jar.namelist()
        if len(raw_names) != len(set(raw_names)):
            fail("Duplicate ZIP entries detected in distribution JAR")
        names = set(raw_names)

        origins = sorted(n for n in names if n.startswith("data/runic_races/origins/") and n.endswith(".json"))
        powers = sorted(n for n in names if n.startswith("data/runic_races/powers/") and n.endswith(".json"))
        if len(origins) != 73:
            fail(f"Expected 64 races + 9 selectors (73), found {len(origins)}")
        if len(powers) != 192:
            fail(f"Expected 192 top-level powers, found {len(powers)}")

        metadata = jar.read("META-INF/mods.toml").decode("utf-8")
        if f'version="{version}"' not in metadata and f'version = "{version}"' not in metadata:
            fail(f"META-INF/mods.toml does not advertise version {version}")

        if any("/gametest/" in n.lower() or n.startswith("data/runic_races/structures/") for n in names):
            fail("GameTest classes or structures leaked into distribution JAR")

        mixins = json.loads(jar.read("runic_races.mixins.json"))
        refmap = json.loads(jar.read(mixins["refmap"]))
        if not refmap.get("mappings"):
            fail("Release refmap is empty")
        manifest = jar.read("META-INF/MANIFEST.MF").decode("utf-8")
        if "runic_races.mixins.json" not in manifest:
            fail("Mixin configuration missing from MANIFEST.MF")
        packaged_mixins = [*mixins["mixins"], *mixins.get("client", [])]
        for name in packaged_mixins:
            if f"com/otectus/runic_races/mixin/{name}.class" not in names:
                fail(f"Missing compiled mixin class: {name}")

        # Verify all 64 playable races end-to-end inside the JAR
        race_layer = json.loads(jar.read("data/runic_races/origin_layers/race.json"))
        all_races = []
        for block in race_layer["origins"]:
            for entry in block["origins"]:
                all_races.append(entry.removeprefix("runic_races:"))
        if len(all_races) != 64:
            fail(f"Expected 64 playable races in race layer, found {len(all_races)}")

        pack_root = "builtin_packs/pixel_abilities/"
        ability_prefix = "assets/runic_races/textures/gui/ability/"
        defaults = {n for n in names if n.startswith(ability_prefix) and n.endswith(".png")}
        pixels = {
            n.removeprefix(pack_root)
            for n in names
            if n.startswith(pack_root + ability_prefix) and n.endswith(".png")
        }
        if pixels != defaults or len(defaults) != 70:
            fail(f"Incomplete pixel ability pack: defaults={len(defaults)} pixels={len(pixels)}")
        for icon in sorted(defaults):
            for root_prefix, size in (("", 64), (pack_root, 16)):
                header = jar.read(root_prefix + icon)
                if header[:8] != b"\x89PNG\r\n\x1a\n" or struct.unpack(">II", header[16:24]) != (size, size):
                    fail(f"Bad PNG header/dimensions for {root_prefix + icon}")

        for rid in all_races:
            origin = json.loads(jar.read(f"data/runic_races/origins/{rid}.json"))
            origin_powers = origin.get("powers", [])
            if len(origin_powers) != 3 or len(set(origin_powers)) != 3:
                fail(f"Visible 3-bundle contract failed for {rid}: {origin_powers}")
            active_stem = origin_powers[0].removeprefix(f"runic_races:{rid}/")
            for asset in (
                f"textures/item/{rid}.png",
                f"models/item/{rid}_icon.json",
                f"textures/gui/ability/{rid}/{active_stem}.png",
            ):
                if f"assets/runic_races/{asset}" not in names:
                    fail(f"Missing packaged asset for {rid}: {asset}")

    report = dict(
        artifact=str(path),
        version=version,
        bytes=path.stat().st_size,
        sha256=hashlib.sha256(path.read_bytes()).hexdigest(),
        races=counts["races"],
        families=counts["families"],
        origins=len(origins),
        powers=len(powers),
        timers=counts["timers"],
        icons64=counts["icons64"],
        icons16=counts["icons16"],
        mixins=len(packaged_mixins),
        refmap_mappings=len(refmap["mappings"]),
        passed=True,
    )
    (REPO / "build").mkdir(exist_ok=True)
    (REPO / "build/release-audit.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
