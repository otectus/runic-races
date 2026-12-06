#!/usr/bin/env python3
"""Export the painted ability masters as 64px Minecraft HUD textures."""
from argparse import ArgumentParser
from collections import Counter
from pathlib import Path

from PIL import Image, ImageDraw, ImageEnhance, ImageFilter

REPO = Path(__file__).resolve().parents[1]
MASTERS = REPO / "tools/art/ability"
TEXTURES = Path("src/main/resources/assets/runic_races/textures/gui/ability")
PIXEL_TEXTURES = Path(
    "src/main/resources/builtin_packs/pixel_abilities/assets/runic_races/"
    "textures/gui/ability"
)
PIXEL_PACK = Path("src/main/resources/builtin_packs/pixel_abilities/pack.png")


def ability_icon(stem):
    with Image.open(MASTERS / f"{stem}.webp") as master:
        if master.width != master.height:
            raise ValueError(f"Ability art must be square: {stem}")
        return master.convert("RGBA").resize((64, 64), Image.Resampling.LANCZOS)


def quantize_pixel_icon(master):
    """Reduce a square 64px+ ability icon to a palette-limited native 16px texture."""
    image = master.convert("RGB")
    # Trim the ornate outermost master border so the subject owns more of 16px.
    inset = max(1, image.width // 25)
    image = image.crop((inset, inset, image.width - inset, image.height - inset))
    image = image.resize((16, 16), Image.Resampling.LANCZOS)
    image = ImageEnhance.Contrast(image).enhance(1.28)
    image = ImageEnhance.Color(image).enhance(1.16)
    image = image.filter(ImageFilter.UnsharpMask(radius=0.7, percent=140, threshold=4))
    image = image.quantize(
        colors=14,
        method=Image.Quantize.MEDIANCUT,
        dither=Image.Dither.NONE,
    ).convert("RGBA")

    # Replace the downsampled ornate rim with a quiet, high-contrast pixel frame.
    counts = Counter()
    pixels = image.load()
    for y in range(image.height):
        for x in range(image.width):
            color = pixels[x, y][:3]
            if max(color) - min(color) >= 35 and sum(color) >= 165:
                counts[color] += 1
    accent = max(
        counts,
        key=lambda color: counts[color]
        * (max(color) - min(color))
        * (sum(color) + 96),
        default=(88, 160, 208),
    )
    draw = ImageDraw.Draw(image)
    draw.rectangle((0, 0, 15, 15), outline=(10, 14, 21, 255))
    for point in ((0, 0), (15, 0), (0, 15), (15, 15)):
        draw.point(point, fill=(3, 5, 9, 255))
    draw.line((3, 0, 6, 0), fill=accent + (255,))
    draw.line((9, 15, 12, 15), fill=accent + (255,))
    return image


def pixel_ability_icon(stem):
    """Reduce a painted master to a palette-limited native 16px texture."""
    with Image.open(MASTERS / f"{stem}.webp") as master:
        return quantize_pixel_icon(master)


def pixel_pack_icon():
    """Build a crisp pack-list badge from the authored fortune glyph."""
    image = Image.new("RGBA", (64, 64), (12, 17, 26, 255))
    draw = ImageDraw.Draw(image)
    draw.rectangle((2, 2, 61, 61), outline=(68, 82, 104, 255), width=2)
    draw.line((8, 3, 27, 3), fill=(255, 212, 66, 255), width=2)
    draw.line((36, 60, 55, 60), fill=(255, 212, 66, 255), width=2)
    glyph = pixel_ability_icon("primian/stroke_of_fortune").resize(
        (48, 48), Image.Resampling.NEAREST
    )
    image.alpha_composite(glyph, (8, 8))
    return image


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--output-root", type=Path, default=REPO)
    parser.add_argument(
        "--style",
        choices=("all", "painted", "pixel"),
        default="all",
        help="Export both styles or only the selected resource-pack style.",
    )
    args = parser.parse_args()
    masters = sorted(MASTERS.glob("*/*.webp"))
    if not masters:
        parser.error(f"No ability masters in {MASTERS}")
    for master in masters:
        stem = master.relative_to(MASTERS).with_suffix("")
        if args.style in ("all", "painted"):
            target = args.output_root / TEXTURES / stem.with_suffix(".png")
            target.parent.mkdir(parents=True, exist_ok=True)
            ability_icon(stem).save(target)
        if args.style in ("all", "pixel"):
            target = args.output_root / PIXEL_TEXTURES / stem.with_suffix(".png")
            target.parent.mkdir(parents=True, exist_ok=True)
            pixel_ability_icon(stem).save(target)
    if args.style in ("all", "pixel"):
        pack_target = args.output_root / PIXEL_PACK
        pack_target.parent.mkdir(parents=True, exist_ok=True)
        pixel_pack_icon().save(pack_target)
    styles = "64px painted and native 16px pixel" if args.style == "all" else args.style
    print(f"Exported {len(masters)} {styles} ability textures.")


if __name__ == "__main__":
    main()
