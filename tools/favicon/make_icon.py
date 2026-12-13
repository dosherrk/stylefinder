#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Export favicon raster sizes from the exact StyleSense header icon.

The source artwork is the SVG already used by the website's .brandmark. A
512px PNG render is kept beside it as the raster source for smaller variants.
"""
from __future__ import annotations

import shutil
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUT = Path(__file__).resolve().parent
SOURCE_PNG = OUT / "stylesense-site-icon-source.png"
SOURCE_SVG = ROOT / "stylesense-icon.svg"
RESAMPLE = Image.Resampling.LANCZOS


def build() -> None:
    if not SOURCE_PNG.is_file() or not SOURCE_SVG.is_file():
        raise FileNotFoundError("The current StyleSense header icon (SVG and 512px PNG) is required.")

    with Image.open(SOURCE_PNG) as source:
        master = source.convert("RGBA")

    # Root copies are what the website pages and install shortcuts use.
    master.save(ROOT / "stylesense-icon.png", format="PNG", optimize=True)
    shutil.copyfile(SOURCE_SVG, OUT / "favicon.svg")
    shutil.copyfile(SOURCE_SVG, OUT / "safari-pinned-tab.svg")

    exports = {
        16: "favicon-16.png",
        32: "favicon-32.png",
        48: "favicon-48.png",
        180: "apple-touch-icon.png",
        192: "icon-192.png",
        512: "icon-512.png",
    }
    for pixels, filename in exports.items():
        resized = master.resize((pixels, pixels), RESAMPLE)
        resized.save(OUT / filename, format="PNG", optimize=True)

    # Maskable variant keeps the same icon within the standard safe area.
    size = 512
    maskable = Image.new("RGBA", (size, size), (8, 8, 11, 255))
    inner_size = int(size * 0.8)
    inner = master.resize((inner_size, inner_size), RESAMPLE)
    maskable.alpha_composite(inner, ((size - inner_size) // 2, (size - inner_size) // 2))
    maskable.save(OUT / "icon-512-maskable.png", format="PNG", optimize=True)
    master.resize((48, 48), RESAMPLE).save(
        OUT / "favicon.ico", format="ICO", sizes=[(16, 16), (32, 32), (48, 48)]
    )

    board = Image.new("RGB", (920, 420), (23, 23, 27))
    draw = ImageDraw.Draw(board)
    font = ImageFont.load_default()
    draw.text((28, 24), "StyleSense — current website icon", font=font, fill=(235, 235, 240))
    large = master.resize((240, 240), RESAMPLE)
    board.paste(large, (35, 75), large)
    x = 340
    for pixels in (16, 32, 48, 64, 128):
        sample = master.resize((pixels, pixels), RESAMPLE)
        board.paste(sample, (x, 150), sample)
        draw.text((x, 150 + pixels + 10), str(pixels), font=font, fill=(180, 180, 190))
        x += pixels + 34
    board.save(OUT / "preview.png", format="PNG", optimize=True)

    print(f"StyleSense favicon variants exported from {SOURCE_SVG}")
    for path in [ROOT / "stylesense-icon.svg", ROOT / "stylesense-icon.png", *(OUT / name for name in exports.values()), OUT / "icon-512-maskable.png", OUT / "favicon.ico", OUT / "favicon.svg", OUT / "safari-pinned-tab.svg"]:
        print(f"  {path.relative_to(ROOT)} ({path.stat().st_size} bytes)")


if __name__ == "__main__":
    build()
