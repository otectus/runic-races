#!/usr/bin/env python3
"""
Validates or imports the 37 original race item textures (64x64) and item models.

By default (and under --check), treats the 37 shipped item textures and models as
a read-only baseline and verifies they exist, decode as nonblank 64x64 RGBA PNGs,
and match the expected model JSON without modifying any file.

To re-import from external master art in RR_ART_DIR, pass --import-originals
explicitly. All 37 inputs are preflighted and decoded before any file is written,
and only the 37 allowlisted race destinations are ever updated. The Heritage Orb
and the 27 expansion/heritage portraits are never touched or deleted.
"""
import argparse
import json
import os
import sys
import tempfile
from pathlib import Path
from PIL import Image

REPO = Path(__file__).resolve().parent.parent
DEFAULT_ART_DIR = os.environ.get("RR_ART_DIR", os.path.expanduser("~/Notes/Runic Races"))
TEX_REL = Path("src/main/resources/assets/runic_races/textures/item")
MODELS_REL = Path("src/main/resources/assets/runic_races/models/item")

# notes file (relative to RR_ART_DIR) -> race id (37 original races only)
MAP = {
    "Human/Primian.png": "primian", "Human/Celeron.png": "celeron",
    "Human/Magi.png": "magi", "Human/Valen.png": "valen",
    "Elven/HighElf.png": "high_elf", "Elven/DarkElf.png": "dark_elf",
    "Elven/MoonElf.png": "moon_elf", "Elven/BloodElf.png": "blood_elf", "Elven/IceElf.png": "ice_elf",
    "Dwarven/DeepOnes.png": "deep_one", "Dwarven/ForgeOnes.png": "forge_one",
    "Dwarven/FrostOnes.png": "frost_one", "Dwarven/IronOnes.png": "iron_one",
    "Dwarven/SkyOnes.png": "sky_one", "Dwarven/RunicOnes.png": "runic_one",
    "Bestial/Arachnid.png": "arachnid", "Bestial/Avian.png": "avian", "Bestial/Canine.png": "canine",
    "Bestial/Feline.png": "feline", "Bestial/Kitsune.png": "kitsune", "Bestial/Serpen.png": "serpen",
    "Faeborne/Changeling.png": "changeling", "Faeborne/Dryad.png": "dryad",
    "Faeborne/Sprite.png": "sprite", "Faeborne/Nymph.png": "nymph", "Faeborne/Faerie.png": "faerie",
    "Undead/Zombie.png": "zombie", "Undead/Skeleton.png": "skeleton", "Undead/Wraith.png": "wraith",
    "Undead/Demon.png": "demon", "Undead/Reaper.png": "reaper",
    "Draconic/Fire Drake.png": "fire_drake", "Draconic/IceDrake.png": "ice_drake",
    "Draconic/SeaSerpen.png": "sea_serpen", "Draconic/TerraDrake.png": "terra_drake",
    "Draconic/VoltDrake.png": "volt_drake", "Draconic/Wind Wyrm.png": "wind_wyrm",
}


def expected_model(rid: str) -> dict:
    return {
        "parent": "minecraft:item/generated",
        "textures": {"layer0": f"runic_races:item/{rid}"},
    }


def is_nonblank_rgba(img: Image.Image) -> bool:
    rgba = img.convert("RGBA")
    alpha = rgba.getchannel("A")
    return alpha.getbbox() is not None


def check_shipped(root: Path) -> int:
    tex_dir = root / TEX_REL
    models_dir = root / MODELS_REL
    problems = []

    orb_tex = tex_dir / "heritage_orb.png"
    orb_model = models_dir / "heritage_orb.json"
    if not orb_tex.is_file():
        problems.append(f"Missing protected asset: {orb_tex}")
    if not orb_model.is_file():
        problems.append(f"Missing protected asset: {orb_model}")

    for rid in sorted(MAP.values()):
        tex_path = tex_dir / f"{rid}.png"
        model_path = models_dir / f"{rid}_icon.json"
        if not tex_path.is_file():
            problems.append(f"Missing texture: {tex_path}")
        else:
            try:
                with Image.open(tex_path) as img:
                    img.load()
                    if img.size != (64, 64):
                        problems.append(f"Expected 64x64 texture for {rid}, got {img.size}")
                    elif not is_nonblank_rgba(img):
                        problems.append(f"Blank texture for {rid}: {tex_path}")
            except Exception as exc:
                problems.append(f"Unreadable texture {tex_path}: {exc}")

        if not model_path.is_file():
            problems.append(f"Missing item model: {model_path}")
        else:
            try:
                actual = json.loads(model_path.read_text(encoding="utf-8"))
                if actual != expected_model(rid):
                    problems.append(f"Model mismatch for {rid}: {model_path}")
            except Exception as exc:
                problems.append(f"Invalid model JSON {model_path}: {exc}")

    if problems:
        for problem in problems:
            print("ERROR:", problem, file=sys.stderr)
        return 1
    print(f"Verified {len(MAP)} original race icons and models (read-only baseline).")
    return 0


def import_originals(art_dir: Path, root: Path) -> int:
    # Preflight every required master before creating or replacing any destination file.
    missing = []
    decoded = {}
    for rel, rid in MAP.items():
        src = art_dir / rel
        if not src.is_file():
            missing.append(str(src))
            continue
        try:
            with Image.open(src) as img:
                img.load()
                resized = img.convert("RGBA").resize((64, 64), Image.Resampling.LANCZOS)
                if not is_nonblank_rgba(resized):
                    print(f"ERROR: Master art is blank: {src}", file=sys.stderr)
                    return 1
                decoded[rid] = resized
        except Exception as exc:
            print(f"ERROR: Failed to decode master art {src}: {exc}", file=sys.stderr)
            return 1

    if missing:
        print(f"ERROR: Refusing import; {len(missing)} master art file(s) missing under {art_dir}:", file=sys.stderr)
        for path in missing:
            print("  -", path, file=sys.stderr)
        return 1

    tex_dir = root / TEX_REL
    models_dir = root / MODELS_REL
    tex_dir.mkdir(parents=True, exist_ok=True)
    models_dir.mkdir(parents=True, exist_ok=True)

    # Stage allowlisted files in a temporary directory, then replace verified targets.
    with tempfile.TemporaryDirectory(prefix="runic-icons-stage-") as stage_str:
        stage = Path(stage_str)
        staged_tex = {}
        staged_model = {}
        for rid, img in decoded.items():
            t_stage = stage / f"{rid}.png"
            img.save(t_stage)
            with Image.open(t_stage) as verify:
                verify.load()
                if verify.size != (64, 64):
                    raise RuntimeError(f"Staged icon size mismatch for {rid}: {verify.size}")
            m_stage = stage / f"{rid}_icon.json"
            m_stage.write_text(json.dumps(expected_model(rid), indent=2) + "\n", encoding="utf-8")
            staged_tex[rid] = t_stage
            staged_model[rid] = m_stage

        for rid in sorted(decoded):
            os.replace(staged_tex[rid], tex_dir / f"{rid}.png")
            os.replace(staged_model[rid], models_dir / f"{rid}_icon.json")

    print(f"Imported {len(decoded)} allowlisted original race icons and models from {art_dir}.")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true", help="Verify the 37 shipped original icons read-only (default).")
    mode.add_argument("--import-originals", action="store_true",
                      help="Preflight all 37 external masters in --art-dir/RR_ART_DIR and replace only allowlisted outputs.")
    parser.add_argument("--art-dir", type=Path, default=Path(DEFAULT_ART_DIR),
                        help="External art directory used only with --import-originals.")
    parser.add_argument("--output-root", type=Path, default=REPO)
    args = parser.parse_args()

    if args.import_originals:
        return import_originals(args.art_dir, args.output_root.resolve())
    return check_shipped(args.output_root.resolve())


if __name__ == "__main__":
    raise SystemExit(main())
