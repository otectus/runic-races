"""Validate the assembled distribution, rather than only its source resources."""
import argparse
import hashlib
import json
import struct
from pathlib import Path
import zipfile

from expansion_content import RACES

HERITAGE_ACTIVES = {
    "bloodtusk": "savage_cleave",
    "ashmaw": "cinder_slam",
    "grimseer": "ancestral_drums",
    "direfang": "harriers_lunge",
    "craghide": "warlords_bastion",
    "sparkfinger": "rigged_charge",
    "gloomskulk": "smoke_skitter",
    "mirecap": "noxious_flask",
    "goldtooth": "plunderers_gambit",
    "hobgoblin": "cohort_command",
}


def main():
    properties = (Path(__file__).resolve().parents[1] / "gradle.properties").read_text()
    version = next(line.split("=", 1)[1].strip() for line in properties.splitlines()
                   if line.startswith("mod_version="))
    parser = argparse.ArgumentParser()
    parser.add_argument("jar", nargs="?", default=f"build/libs/runic_races-{version}.jar")
    args = parser.parse_args()
    path = Path(args.jar)
    with zipfile.ZipFile(path) as jar:
        names = set(jar.namelist())
        origins = sorted(n for n in names if n.startswith("data/runic_races/origins/") and n.endswith(".json"))
        powers = sorted(n for n in names if n.startswith("data/runic_races/powers/") and n.endswith(".json"))
        assert len(origins) == 73, f"Expected 64 races + 9 selectors, found {len(origins)}"
        assert len(powers) == 192, f"Expected 192 top-level powers, found {len(powers)}"
        for name in names:
            if name.endswith(".json"):
                json.loads(jar.read(name))
        metadata = jar.read("META-INF/mods.toml").decode()
        assert f'version="{version}"' in metadata or f'version = "{version}"' in metadata
        assert not any("/gametest/" in n.lower() or n.startswith("data/runic_races/structures/") for n in names), "Test fixture leaked into distribution"
        mixins = json.loads(jar.read("runic_races.mixins.json"))
        refmap = json.loads(jar.read(mixins["refmap"]))
        assert refmap.get("mappings"), "Release refmap is empty"
        manifest = jar.read("META-INF/MANIFEST.MF").decode()
        assert "runic_races.mixins.json" in manifest, "Mixin configuration missing from manifest"
        packaged_mixins = [*mixins["mixins"], *mixins.get("client", [])]
        assert all("com/otectus/runic_races/mixin/" + name + ".class" in names for name in packaged_mixins)
        pack_root = "builtin_packs/pixel_abilities/"
        prefix = "assets/runic_races/textures/gui/ability/"
        metadata = json.loads(jar.read(pack_root + "pack.mcmeta"))
        assert metadata["pack"]["pack_format"] == 15
        defaults = {n for n in names if n.startswith(prefix) and n.endswith(".png")}
        pixels = {n.removeprefix(pack_root) for n in names
                  if n.startswith(pack_root + prefix) and n.endswith(".png")}
        assert pixels == defaults and len(defaults) == 70, "Incomplete pixel ability pack"
        for icon in defaults:
            for root, size in (("", 64), (pack_root, 16)):
                header = jar.read(root + icon)
                assert header[:8] == b"\x89PNG\r\n\x1a\n"
                assert struct.unpack(">II", header[16:24]) == (size, size), root + icon
        for race in RACES:
            rid = race["id"]
            origin = json.loads(jar.read(f"data/runic_races/origins/{rid}.json"))
            assert len(origin["powers"]) == 3, f"Visible bundle contract failed: {rid}"
            for asset in (f"textures/item/{rid}.png", f"models/item/{rid}_icon.json",
                          f"textures/gui/ability/{rid}/{race['powers'][0]}.png"):
                assert "assets/runic_races/" + asset in names, f"Missing packaged asset: {asset}"
        for rid, active in HERITAGE_ACTIVES.items():
            origin = json.loads(jar.read(f"data/runic_races/origins/{rid}.json"))
            assert len(origin["powers"]) == 3, f"Visible bundle contract failed: {rid}"
            for asset in (f"textures/item/{rid}.png", f"models/item/{rid}_icon.json",
                          f"textures/gui/ability/{rid}/{active}.png"):
                assert "assets/runic_races/" + asset in names, f"Missing packaged asset: {asset}"
        for wing in ("zephyr", "wyvernkin"):
            assert f"assets/runic_races/textures/entity/{wing}_wings.png" in names
    report = dict(artifact=str(path), version=version, bytes=path.stat().st_size,
                  sha256=hashlib.sha256(path.read_bytes()).hexdigest(), origins=len(origins),
                  powers=len(powers), expansion_races=len(RACES), mixins=len(packaged_mixins),
                  refmap_mappings=len(refmap["mappings"]), passed=True)
    Path("build").mkdir(exist_ok=True)
    Path("build/release-audit.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
