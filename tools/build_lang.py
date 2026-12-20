#!/usr/bin/env python3
"""Deterministically merge authored race and interface localization with duplicate/overlap checks."""
import argparse
import json
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent


def load_strict_json(path: Path) -> dict:
    def reject_duplicates(pairs):
        out = {}
        for k, v in pairs:
            if k in out:
                raise ValueError(f"Duplicate JSON key '{k}' in {path}")
            out[k] = v
        return out

    def reject_nonfinite(tok):
        raise ValueError(f"Non-finite JSON constant '{tok}' in {path}")

    return json.loads(
        path.read_text(encoding="utf-8"),
        object_pairs_hook=reject_duplicates,
        parse_constant=reject_nonfinite,
    )


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-root", type=Path, default=REPO)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()

    ui_path = REPO / "tools/ui_lang.json"
    race_path = args.output_root / "tools/race_lang.json"
    ui_lang = load_strict_json(ui_path)
    race_lang = load_strict_json(race_path)

    overlap = sorted(set(ui_lang) & set(race_lang))
    if overlap:
        print(
            f"ERROR: Overlapping keys between ui_lang.json and race_lang.json: {overlap}",
            file=sys.stderr,
        )
        return 1

    merged = dict(ui_lang)
    merged.update(race_lang)

    path = args.output_root / "src/main/resources/assets/runic_races/lang/en_us.json"
    if args.check:
        actual = load_strict_json(path)
        if actual != merged:
            print("ERROR: Language semantic differences between merged inputs and en_us.json", file=sys.stderr)
            return 1
        print(f"Language: {len(merged)} keys; verified")
    else:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(
            json.dumps(merged, indent=2, ensure_ascii=False, sort_keys=True) + "\n",
            encoding="utf-8",
        )
        print(f"Language: {len(merged)} keys; written")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
