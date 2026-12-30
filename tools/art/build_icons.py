#!/usr/bin/env python3
"""Draws the app icons (both apps) and the Fire TV home-screen banner.

    python3 tools/art/build_icons.py [still.png]

The banner uses a still of the game's own scene (see tools/verify/run.sh stills)."""
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../..")
INK, LIME, WILLOW = (6, 22, 20), (215, 255, 103), (246, 248, 238)
S = 1024


def gradient(a, b, size=S):
    g = Image.new("RGB", (1, size))
    for y in range(size):
        k = y / (size - 1)
        g.putpixel((0, y), tuple(round(a[i] + (b[i] - a[i]) * k) for i in range(3)))
    return g.resize((size, size)).convert("RGBA")


def ball(img, cx, cy, r):
    b = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(b)
    for i in range(60):
        k = i / 59
        rr = r * (1 - k)
        ox, oy = -r * 0.30 * k, -r * 0.34 * k
        c = tuple(round(x + (y - x) * k ** 0.8) for x, y in zip((168, 24, 22), (255, 104, 84)))
        d.ellipse([cx + ox - rr, cy + oy - rr, cx + ox + rr, cy + oy + rr], fill=c + (255,))
    w = max(2, round(r * 0.075))
    for side in (-1, 1):                               # the seam, seen at an angle
        d.arc([cx - r * 0.42 + side * r * 0.10, cy - r * 1.02, cx + r * 0.42 + side * r * 0.10, cy + r * 1.02], 98 if side < 0 else -82, 262 if side < 0 else 82, fill=(255, 238, 214, 255), width=w)
    m = Image.new("L", img.size, 0)
    ImageDraw.Draw(m).ellipse([cx - r, cy - r, cx + r, cy + r], fill=255)
    sh = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(sh).ellipse([cx - r + 10, cy - r + 26, cx + r + 10, cy + r + 26], fill=(0, 0, 0, 110))
    img.alpha_composite(sh.filter(ImageFilter.GaussianBlur(22)))
    img.paste(b, (0, 0), Image.composite(m, Image.new("L", img.size, 0), b.split()[3]))


def handle(d, x, y0, y1, w):
    d.rounded_rectangle([x - w, y0, x + w, y1], w * 0.7, fill=(20, 26, 30, 255))
    n = int((y1 - y0) / 34)
    for i in range(n):
        y = y0 + 22 + i * 34
        d.line([x - w, y + 10, x + w, y - 6], fill=(62, 74, 80, 255), width=7)


def tilt(layer, deg, cx, cy):
    out = layer.rotate(deg, resample=Image.BICUBIC, center=(cx, cy))
    sh = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    sh.paste((0, 0, 0, 120), (14, 30), out.split()[3])
    base = sh.filter(ImageFilter.GaussianBlur(24))
    base.alpha_composite(out)
    return base


def bat(scale=1.0):
    """A cricket bat, toe up to the right."""
    l = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(l)
    x, w, top, bot = S / 2, 118 * scale, S / 2 - 400 * scale, S / 2 + 130 * scale
    d.rounded_rectangle([x - w, top, x + w, bot], 60 * scale, fill=(236, 205, 150, 255))
    d.polygon([(x - w, bot - 70 * scale), (x + w, bot - 70 * scale), (x + 40 * scale, bot + 56 * scale), (x - 40 * scale, bot + 56 * scale)], fill=(236, 205, 150, 255))
    d.rectangle([x - 5 * scale, top + 24 * scale, x + 5 * scale, bot], fill=(214, 178, 118, 255))
    d.rounded_rectangle([x + w - 34 * scale, top + 30 * scale, x + w - 6 * scale, bot - 60 * scale], 14 * scale, fill=(252, 230, 188, 255))
    for i in range(3):                                 # chevrons, as on the bat in the game
        y = top + (170 + i * 84) * scale
        d.line([(x - 70 * scale, y - 34 * scale), (x, y + 22 * scale), (x + 70 * scale, y - 34 * scale)], fill=INK + (255,), width=round(26 * scale), joint="curve")
    handle(d, x, bot + 40 * scale, bot + 330 * scale, 34 * scale)
    return tilt(l, -38, S / 2, S / 2)


def phonebat(scale=1.0):
    """The phone is the bat: a phone on a bat handle."""
    l = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(l)
    x, w, top, bot = S / 2, 146 * scale, S / 2 - 420 * scale, S / 2 + 120 * scale
    d.rounded_rectangle([x - w, top, x + w, bot], 58 * scale, fill=INK + (255,))
    d.rounded_rectangle([x - w + 20 * scale, top + 20 * scale, x + w - 20 * scale, bot - 20 * scale], 42 * scale, fill=(27, 122, 62, 255))
    d.ellipse([x - 92 * scale, S / 2 - 260 * scale, x + 92 * scale, S / 2 - 40 * scale], outline=WILLOW + (255,), width=round(11 * scale))
    d.rounded_rectangle([x - 17 * scale, S / 2 - 200 * scale, x + 17 * scale, S / 2 - 100 * scale], 6, fill=(222, 194, 140, 255))
    d.rounded_rectangle([x - 34 * scale, top + 34 * scale, x + 34 * scale, top + 50 * scale], 8 * scale, fill=INK + (255,))
    d.polygon([(x - 70 * scale, bot - 4), (x + 70 * scale, bot - 4), (x + 36 * scale, bot + 60 * scale), (x - 36 * scale, bot + 60 * scale)], fill=INK + (255,))
    handle(d, x, bot + 40 * scale, bot + 330 * scale, 36 * scale)
    return tilt(l, -38, S / 2, S / 2)


def ground(img):
    """Mown rings and the rope, faint behind the picture."""
    for r, a in ((560, 16), (400, 18), (240, 20)):
        o = Image.new("RGBA", img.size, (255, 255, 255, 0))
        ImageDraw.Draw(o).ellipse([S / 2 - r, S / 2 - r, S / 2 + r, S / 2 + r], fill=(255, 255, 255, a))
        img.alpha_composite(o)


def save(app, back, art):
    full = back.copy()
    full.alpha_composite(art(0.92))
    m = Image.new("L", (S, S), 0)
    ImageDraw.Draw(m).rounded_rectangle([28, 28, S - 28, S - 28], 220, fill=255)
    legacy = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    legacy.paste(full, (0, 0), m)
    res = os.path.join(ROOT, app, "res")
    for f, n in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
        os.makedirs(os.path.join(res, "mipmap-" + f), exist_ok=True)
        legacy.resize((n, n), Image.LANCZOS).save(os.path.join(res, "mipmap-" + f, "ic_launcher.png"), optimize=True)
    # adaptive icon (Android 8 and later crop it to the launcher's own shape)
    for n, im in (("ic_back", back.convert("RGB")), ("ic_front", art(0.62))):
        im.resize((432, 432), Image.LANCZOS).save(os.path.join(res, "mipmap-xxxhdpi", n + ".png"), optimize=True)
    os.makedirs(os.path.join(res, "mipmap-anydpi-v26"), exist_ok=True)
    with open(os.path.join(res, "mipmap-anydpi-v26", "ic_launcher.xml"), "w") as x:
        x.write('<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                '    <background android:drawable="@mipmap/ic_back" />\n    <foreground android:drawable="@mipmap/ic_front" />\n</adaptive-icon>\n')
    return legacy


def art_tv(k):
    a = bat(k)
    ball(a, S / 2 + 205 * k, S / 2 + 210 * k, 118 * k)
    return a


def art_phone(k):
    a = phonebat(k)
    ball(a, S / 2 + 215 * k, S / 2 + 220 * k, 112 * k)
    return a


def main():
    dark = gradient((20, 92, 60), (5, 34, 27))
    ground(dark)
    bright = gradient((224, 255, 128), (176, 226, 58))
    ground(bright)
    save("boundary", dark, art_tv)
    save("boundary-remote", bright, art_phone)
    still = sys.argv[1] if len(sys.argv) > 1 else None
    if still:
        im = Image.open(still).convert("RGB").resize((1280, 720), Image.LANCZOS)
        shade = Image.new("L", (1280, 1))
        for x in range(1280):
            shade.putpixel((x, 0), round(238 * max(0.0, min(1.0, (900 - x) / 460)) ** 0.8))
        im.paste(Image.new("RGB", im.size, INK), (0, 0), shade.resize(im.size))
        d = ImageDraw.Draw(im)
        fonts = os.path.join(ROOT, "boundary/assets/fonts")
        d.text((60, 250), "BOUNDARY", font=ImageFont.truetype(fonts + "/Inter-Bold.ttf", 118), fill=LIME)
        d.text((65, 394), "Your phone is the bat", font=ImageFont.truetype(fonts + "/Inter-SemiBold.ttf", 55), fill=WILLOW)
        for f, s in (("xhdpi", (320, 180)), ("xxxhdpi", (640, 360))):
            p = os.path.join(ROOT, "boundary/res/drawable-" + f)
            os.makedirs(p, exist_ok=True)
            im.resize(s, Image.LANCZOS).save(p + "/banner.png", optimize=True)


main()
