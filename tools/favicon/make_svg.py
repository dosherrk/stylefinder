#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Экспорт монограммы SF в настоящий SVG: глифы из Nimbus Sans конвертируются
в контуры через fontTools, чтобы векторная иконка совпадала с растровой 1:1."""
import os
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.boundsPen import BoundsPen
from fontTools.misc.transform import Transform

OUT = os.path.dirname(os.path.abspath(__file__))
D = "/usr/share/fonts/opentype/urw-base35/"
BG_TOP, BG_BOT = "#131319", "#050508"
INK = "#f6f6f7"
ACCENT = "#e8e2d4"

WIDTH_FILL = 0.72
DOT_R = 0.033
DOT_GAP = 0.050
GAP = 0.020
LIFT = 0.030
RADIUS = 0.225


def load(path, ch):
    font = TTFont(path)
    upm = font["head"].unitsPerEm
    cmap = font.getBestCmap()
    gname = cmap[ord(ch)]
    glyphset = font.getGlyphSet()
    glyph = glyphset[gname]

    bp = BoundsPen(glyphset)
    glyph.draw(bp)
    x0, y0, x1, y1 = bp.bounds
    return {
        "glyph": glyph,
        "upm": upm,
        "bbox": (x0, y0, x1, y1),
        "adv": font["hmtx"][gname][0],
    }


def path_for(g, k, dx, dy, flip=True):
    """Контуры глифа в SVG-координатах: масштаб k, сдвиг, инверсия Y."""
    spen = SVGPathPen(None, ntos=lambda v: f"{v:.2f}")
    t = Transform().translate(dx, dy).scale(k, -k if flip else k)
    g["glyph"].draw(TransformPen(spen, t))
    return spen.getCommands()


def main(size=512):
    S = size
    s = load(D + "NimbusSans-Regular.otf", "S")
    f = load(D + "NimbusSans-Bold.otf", "F")

    # пробный кегль для линейного пересчёта
    probe = 0.40 * S
    kS0 = probe / s["upm"]
    kF0 = probe / f["upm"]
    wS_p = (s["bbox"][2] - s["bbox"][0]) * kS0
    wF_p = (f["bbox"][2] - f["bbox"][0]) * kF0

    fixed = S * (GAP + DOT_GAP + 2 * DOT_R)
    letters_target = S * WIDTH_FILL - fixed
    k_mult = letters_target / (wS_p + wF_p)

    kS = kS0 * k_mult
    kF = kF0 * k_mult

    wS = (s["bbox"][2] - s["bbox"][0]) * kS
    wF = (f["bbox"][2] - f["bbox"][0]) * kF
    capS = s["bbox"][3] * kS
    capF = f["bbox"][3] * kF
    cap_h = max(capS, capF)

    gap = S * GAP
    r = S * DOT_R
    dot_gap = S * DOT_GAP
    total = wS + gap + wF + dot_gap + 2 * r

    base = S / 2 + cap_h / 2 - cap_h * LIFT
    y_top = base - cap_h
    x0 = (S - total) / 2

    # базовая линия каждой буквы = выравнивание по верху капса
    baseS = y_top + capS
    baseF = y_top + capF

    pS = path_for(s, kS, x0 - s["bbox"][0] * kS, baseS)
    xF = x0 + wS + gap
    pF = path_for(f, kF, xF - f["bbox"][0] * kF, baseF)

    cx = xF + wF + dot_gap + r
    cy = y_top + r * 1.05

    svg = f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {S} {S}" width="{S}" height="{S}" role="img" aria-label="STYLEFINDER">
<title>STYLEFINDER</title>
<defs>
<linearGradient id="g" x1="0" y1="0" x2="0" y2="1">
<stop offset="0" stop-color="{BG_TOP}"/>
<stop offset="1" stop-color="{BG_BOT}"/>
</linearGradient>
</defs>
<rect width="{S}" height="{S}" rx="{S * RADIUS:.1f}" ry="{S * RADIUS:.1f}" fill="url(#g)"/>
<rect x="1" y="1" width="{S - 2}" height="{S - 2}" rx="{S * RADIUS:.1f}" ry="{S * RADIUS:.1f}" fill="none" stroke="#ffffff" stroke-opacity="0.12" stroke-width="1.6"/>
<path d="{pS}" fill="{INK}"/>
<path d="{pF}" fill="{INK}"/>
<circle cx="{cx:.1f}" cy="{cy:.1f}" r="{r:.1f}" fill="{ACCENT}"/>
</svg>
'''
    p = os.path.join(OUT, "favicon.svg")
    with open(p, "w", encoding="utf-8") as fh:
        fh.write(svg)
    print("  favicon.svg", f"{os.path.getsize(p) / 1024:.1f} KB")


if __name__ == "__main__":
    main()
