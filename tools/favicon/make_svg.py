#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Copy the existing StyleSense header mark to the SVG favicon targets."""
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = Path(__file__).resolve().parent
SOURCE = ROOT / "stylesense-icon.svg"


def main() -> None:
    if not SOURCE.is_file():
        raise FileNotFoundError(f"StyleSense header icon not found: {SOURCE}")
    for filename in ("favicon.svg", "safari-pinned-tab.svg"):
        target = OUT / filename
        shutil.copyfile(SOURCE, target)
        print(f"Copied the existing website icon to {target}")


if __name__ == "__main__":
    main()
