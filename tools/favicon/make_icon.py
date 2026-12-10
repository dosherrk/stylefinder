#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
STYLEFINDER — генератор иконки сайта.
Тёмный квадрат #07070a (фон сайта) + монограмма SF (S тонкая, F жирная)
+ акцентная точка #e8e2d4 (как .eyebrow на сайте).

Выход:
  favicon.svg                      — векторная, для <link rel=icon>
  favicon-16.png / 32.png / 48.png — вкладка браузера / закладки Windows
  apple-touch-icon.png (180)       — iOS home screen
  icon-192.png / icon-512.png      — PWA / manifest
  icon-512-maskable.png            — Android adaptive (safe zone)
  favicon.ico                      — multi-size 16/32/48
  preview.png                      — контрольный лист
"""
import os
from PIL import Image, ImageDraw, ImageFont

OUT = os.path.dirname(os.path.abspath(__file__))
BG_TOP = (19, 19, 25)
BG_BOT = (5, 5, 8)
INK = (246, 246, 247)
ACCENT = (232, 226, 212)

D = "/usr/share/fonts/opentype/urw-base35/"
FONT_THIN = D + "NimbusSans-Regular.otf"
FONT_BOLD = D + "NimbusSans-Bold.otf"

RENDER = 1024

# —— композиционные константы (в долях стороны)
WIDTH_FILL = 0.72      # буквы + точка занимают 72% ширины
DOT_R = 0.033
DOT_GAP = 0.050
GAP = 0.020            # просвет между S и F
LIFT = 0.030           # подъём над центром (точка утяжеляет верх)
RADIUS = 0.225


def glyph_bounds(ch, font):
    img = Image.new("L", (RENDER * 2, RENDER * 2), 0)
    d = ImageDraw.Draw(img)
    d.text((RENDER, RENDER), ch, font=font, fill=255, anchor="ls")
    bb = img.getbbox()
    return (bb[0] - RENDER, bb[1] - RENDER, bb[2] - RENDER, bb[3] - RENDER)


def build(S=RENDER, with_radius=True):
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # —— фон: скруглённый квадрат с вертикальным градиентом
    radius = int(S * RADIUS) if with_radius else 0
    grad = Image.new("RGBA", (S, S))
    gd = ImageDraw.Draw(grad)
    for y in range(S):
        t = (y / max(1, S - 1)) ** 0.9
        c = tuple(int(BG_TOP[i] + (BG_BOT[i] - BG_TOP[i]) * t) for i in range(3)) + (255,)
        gd.line([(0, y), (S, y)], fill=c)
    mask = Image.new("L", (S, S), 0)
    if with_radius:
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1], radius=radius, fill=255)
    else:
        ImageDraw.Draw(mask).rectangle([0, 0, S, S], fill=255)
    img.paste(grad, (0, 0), mask)

    # —— стеклянная кромка, как у .card на сайте
    if with_radius:
        d.rounded_rectangle([1, 1, S - 2, S - 2], radius=radius,
                            outline=(255, 255, 255, 30), width=max(2, S // 300))

    # —— подбор кегля: измеряем при пробном размере, потом масштабируем линейно
    probe = int(S * 0.40)
    fS_p = ImageFont.truetype(FONT_THIN, probe)
    fF_p = ImageFont.truetype(FONT_BOLD, probe)
    bS = glyph_bounds("S", fS_p)
    bF = glyph_bounds("F", fF_p)
    wS_p, wF_p = bS[2] - bS[0], bF[2] - bF[0]

    fixed = S * (GAP + DOT_GAP + 2 * DOT_R)
    letters_target = S * WIDTH_FILL - fixed
    k = letters_target / (wS_p + wF_p)      # во сколько раз увеличить кегль

    fS = ImageFont.truetype(FONT_THIN, max(8, int(probe * k)))
    fF = ImageFont.truetype(FONT_BOLD, max(8, int(probe * k)))
    bS = glyph_bounds("S", fS)
    bF = glyph_bounds("F", fF)
    wS, wF = bS[2] - bS[0], bF[2] - bF[0]

    capS, capF = -bS[1], -bF[1]
    cap_h = max(capS, capF)

    gap = S * GAP
    r = S * DOT_R
    dot_gap = S * DOT_GAP
    total = wS + gap + wF + dot_gap + 2 * r

    # верх капса обеих букв на одной линии, как в логотипе
    base = S / 2 + cap_h / 2 - cap_h * LIFT
    y_top = base - cap_h
    x0 = (S - total) / 2

    d.text((x0 - bS[0], y_top + capS), "S", font=fS, fill=INK + (255,), anchor="ls")
    xF = x0 + wS + gap
    d.text((xF - bF[0], y_top + capF), "F", font=fF, fill=INK + (255,), anchor="ls")

    cx = xF + wF + dot_gap + r
    cy = base - cap_h + r * 1.05
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=ACCENT + (255,))
    return img


def export(master):
    def save(im, name):
        p = os.path.join(OUT, name)
        im.save(p)
        print(f"  {name:26s} {im.size[0]:>3}x{im.size[1]:<3}  {os.path.getsize(p) / 1024:5.1f} KB")

    for px in (16, 32, 48, 180, 192, 512):
        im = master.resize((px, px), Image.LANCZOS)
        name = ("apple-touch-icon.png" if px == 180
                else f"favicon-{px}.png" if px <= 48 else f"icon-{px}.png")
        save(im, name)

    # maskable: фон на весь квадрат, контент в safe zone
    full = build(with_radius=False)
    m = full.copy()
    inner = int(RENDER * 0.80)
    small = master.resize((inner, inner), Image.LANCZOS)
    m.alpha_composite(small, ((RENDER - inner) // 2, (RENDER - inner) // 2))
    save(m.resize((512, 512), Image.LANCZOS), "icon-512-maskable.png")

    ico = master.resize((48, 48), Image.LANCZOS)
    ico.save(os.path.join(OUT, "favicon.ico"), sizes=[(16, 16), (32, 32), (48, 48)])
    print(f"  {'favicon.ico':26s} 16/32/48  "
          f"{os.path.getsize(os.path.join(OUT, 'favicon.ico')) / 1024:5.1f} KB")


def preview(master):
    W, H = 1200, 660
    board = Image.new("RGB", (W, H), (23, 23, 27))
    d = ImageDraw.Draw(board)
    f = ImageFont.truetype(FONT_THIN, 19)

    big = master.resize((250, 250), Image.LANCZOS)

    d.rounded_rectangle([40, 40, 360, 370], 22, fill=(7, 7, 10))
    d.text((58, 58), "тёмный фон сайта", font=f, fill=(125, 125, 135))
    board.paste(big, (75, 95), big)

    d.rounded_rectangle([390, 40, 710, 370], 22, fill=(246, 246, 247))
    d.text((408, 58), "светлый фон", font=f, fill=(150, 150, 158))
    board.paste(big, (425, 95), big)

    d.rounded_rectangle([740, 40, 1160, 370], 22, fill=(15, 15, 20))
    d.text((758, 58), "реальные размеры", font=f, fill=(125, 125, 135))
    x = 760
    for px in (16, 32, 48, 64, 128):
        im = master.resize((px, px), Image.LANCZOS)
        board.paste(im, (x, 120), im)
        d.text((x, 130 + px), str(px), font=f, fill=(110, 110, 120))
        x += px + 24

    d.rounded_rectangle([40, 405, 1160, 620], 18, fill=(33, 33, 39))
    d.text((58, 420), "вкладка браузера", font=f, fill=(125, 125, 135))
    ico = master.resize((20, 20), Image.LANCZOS)
    for i, (bg, fg) in enumerate([((49, 49, 57), (216, 216, 223)),
                                  ((233, 233, 237), (40, 40, 46))]):
        y = 460 + i * 62
        d.rounded_rectangle([58, y, 318, y + 42], 10, fill=bg)
        board.paste(ico, (72, y + 11), ico)
        d.text((100, y + 12), "STYLEFINDER — стиль по фото", font=f, fill=fg)

    board.save(os.path.join(OUT, "preview.png"))
    print(f"  {'preview.png':26s} {W}x{H}")


if __name__ == "__main__":
    print("STYLEFINDER icon →", OUT)
    master = build()
    export(master)
    preview(master)
    print("готово")
