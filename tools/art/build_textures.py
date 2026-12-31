#!/usr/bin/env python3
"""Paints every texture the stadium needs: turf, pitch, crowd, sky, boards, glows.
All procedural; the crowd is rendered from the game's own player model.

    python3 tools/art/build_textures.py   ->   boundary/assets/tex/"""
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont
from scipy.ndimage import gaussian_filter, zoom

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../..")
OUT = os.path.join(ROOT, "boundary/assets/tex")
FONT = os.path.join(ROOT, "boundary/assets/fonts/Inter-Bold.ttf")
LIME, DARK, WILLOW, CORAL = (215, 255, 103), (6, 22, 20), (246, 248, 238), (255, 137, 94)


def fbm(h, w, base, octaves=5, seed=0, wrap=True, gain=0.55):
    rng = np.random.default_rng(seed)
    out = np.zeros((h, w))
    amp, tot = 1.0, 0.0
    for o in range(octaves):
        n = base * 2 ** o
        gy, gx = max(1, min(h, int(n * h / max(h, w)) or 1)), min(w, n)
        g = rng.random((gy, gx))
        g = np.pad(g, ((2, 2), (2, 2)), mode="wrap")
        z = zoom(g, (h / gy, w / gx), order=3)
        oy, ox = int(round(2 * h / gy)), int(round(2 * w / gx))
        out += amp * z[oy:oy + h, ox:ox + w]
        tot += amp
        amp *= gain
    return out / tot


def save(a, name, **kw):
    a = np.clip(a, 0, 255).astype("u1")
    im = Image.fromarray(a)
    p = os.path.join(OUT, name)
    im.save(p, **({"quality": 90, "subsampling": 0} if name.endswith("jpg") else {"optimize": True}), **kw)
    print("%-14s %s %d KB" % (name, im.size, os.path.getsize(p) // 1024), flush=True)


def few(a, name, colours=256):
    """Saves with only the 256 colours that suit this picture best: half the size for a busy one."""
    from scipy.cluster.vq import kmeans2
    from scipy.spatial import cKDTree
    a = np.clip(a, 0, 255)
    q = a.reshape(-1, 4)
    rng = np.random.default_rng(1)
    paint = q[q[:, 2] > 200]
    c, _ = kmeans2(np.concatenate([q[rng.choice(len(q), 60000)], paint[rng.choice(len(paint), 5000)]]), colours, minit="++", seed=1)
    c = np.clip(np.round(c), 0, 255)
    d, _ = cKDTree(c).query(c, k=2)
    _, i = cKDTree(c).query(q + rng.normal(0, 0.45, q.shape) * np.median(d[:, 1]))          # noise hides the steps between them
    im = Image.fromarray(i.reshape(a.shape[:2]).astype("u1"), "P")
    im.putpalette(c[:, :3].astype("u1").tobytes())
    p = os.path.join(OUT, name)
    im.save(p, transparency=c[:, 3].astype("u1").tobytes(), optimize=True)
    print("%-14s %s %d KB" % (name, im.size, os.path.getsize(p) // 1024), flush=True)


def ss(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def ground(size=2048, half=78.0):
    """Top-down turf. u = x / 156 + 0.5, v = z / 156 + 0.5."""
    c = (np.arange(size) + 0.5) / size * 2 * half - half
    X, Z = np.meshgrid(c, c)
    R = np.hypot(X, Z)
    # two passes of the mower: along the pitch and across it
    def stripe(t, w):
        f = (t / w) % 2
        return ss(0.94, 1.0, f) - ss(1.94, 2.0, f) + (f < 0.0)
    a, b = stripe(X + 200, 5.4), stripe(Z + 200, 5.4)
    s = 0.62 * a + 0.38 * b
    n1, n2 = fbm(size, size, 6, 6, 3), fbm(size, size, 60, 4, 4)
    g = np.zeros((size, size, 3))
    lo, hi = np.array([40, 104, 44.0]), np.array([74, 152, 60.0])
    g[:] = lo + (hi - lo) * (0.18 + 0.72 * s)[..., None]
    g *= (0.90 + 0.20 * n1 + 0.10 * (n2 - 0.5))[..., None]
    g += np.array([16, 9, -4]) * ((n1 - 0.5) * 1.3)[..., None]
    # the square: neighbouring strips, a little drier
    sq = ss(15.0, 13.6, np.abs(Z)) * ss(16.5, 15.2, np.abs(X))
    strip = (np.floor((X + 100) / 3.05) % 2)
    dry = np.array([112, 142, 72.0]) * (0.92 + 0.10 * strip)[..., None] * (0.92 + 0.16 * n2)[..., None]
    g = g * (1 - 0.55 * sq[..., None]) + dry * 0.55 * sq[..., None]
    # worn run-ups at the bowler's end and around the keeper
    for cx, cz, rx, rz, k in ((0.9, -14.5, 0.9, 6.5, 0.42), (0.3, 12.4, 1.6, 1.3, 0.35), (-0.9, 14.5, 0.9, 5.0, 0.22)):
        d = np.exp(-(((X - cx) / rx) ** 2 + ((Z - cz) / rz) ** 2) * 1.4) * (0.55 + 0.9 * n2)
        k = np.clip(d * k, 0, 0.6)[..., None]
        g = g * (1 - k) + np.array([150, 132, 88.0]) * k
    # thirty-yard circle, painted dots
    zz = np.abs(Z) - 10.06
    inner = np.where(np.abs(Z) < 10.06, np.abs(X), np.hypot(X, zz))
    arc = np.where(np.abs(Z) < 10.06, Z, np.sign(Z) * (10.06 + np.arctan2(np.maximum(zz, 0), np.abs(X)) * 27.43))
    dots = (np.abs(inner - 27.43) < 0.16) & ((arc / 4.57) % 1 < 0.42)
    k = gaussian_filter(dots.astype(float), 0.7)[..., None] * 0.85
    g = g * (1 - k) + 236 * k
    # painted word marks at long-off / long-on and behind the bat
    mark = Image.new("L", (1200, 230), 0)
    d = ImageDraw.Draw(mark)
    f = ImageFont.truetype(FONT, 190)
    w = d.textlength("BOUNDARY", font=f)
    d.text(((1200 - w) / 2, 4), "BOUNDARY", font=f, fill=255)
    for zc, flip in ((-43, False), (45, True)):
        m = mark.resize((int(26 / (2 * half) * size), int(6.4 / (2 * half) * size)), Image.LANCZOS)
        if flip:
            m = m.rotate(180)
        m = np.asarray(m, float) / 255
        y0, x0 = int((zc + half) / (2 * half) * size) - m.shape[0] // 2, size // 2 - m.shape[1] // 2
        blk = g[y0:y0 + m.shape[0], x0:x0 + m.shape[1]]
        kk = (m * (0.62 + 0.25 * n2[y0:y0 + m.shape[0], x0:x0 + m.shape[1]]))[..., None]
        blk[:] = blk * (1 - kk) + np.array([232, 240, 226.0]) * kk
    # outside the rope: darker surround, then the concrete apron
    g *= (1 - 0.16 * ss(65.6, 67.5, R))[..., None]
    ap = ss(70.0, 70.4, R)[..., None]
    g = g * (1 - ap) + np.array([58, 66, 70.0]) * (0.8 + 0.3 * n2[..., None]) * ap
    # floodlit: brightest in the middle, falling off towards the stands
    g *= (1.10 - 0.30 * ss(20, 74, R))[..., None]
    save(g, "ground.jpg")


def grass(size=512):
    rng = np.random.default_rng(8)
    a = np.zeros((size, size))
    for k, (n, ln) in enumerate(((26000, 9), (16000, 14))):
        im = Image.new("L", (size * 3, size * 3), 128)
        d = ImageDraw.Draw(im)
        for _ in range(n):
            x, y = rng.uniform(0, size, 2)
            t = rng.normal(-np.pi / 2, 0.75)
            l = ln * rng.uniform(0.5, 1.2)
            v = int(np.clip(rng.normal(128, 46), 10, 250))
            for ox in (0, size, 2 * size):
                for oy in (0, size, 2 * size):
                    if abs(ox - size) + abs(oy - size) <= size * 2:
                        d.line((x + ox, y + oy, x + ox + np.cos(t) * l, y + oy + np.sin(t) * l), fill=v)
        a += np.asarray(im.crop((size, size, 2 * size, 2 * size)), float) / 2
    a = gaussian_filter(a, 0.6, mode="wrap")
    a += 40 * (fbm(size, size, 6, 4, 5) - 0.5)
    a = 128 + (a - a.mean()) * 1.15
    save(np.stack([a * 0.99, a * 1.01, a * 0.94], -1), "grass.jpg")


def cracked(X, Z, size, seed, wander=0.0):
    """Dried mud: how far each point is from the nearest crack, and a shade for each plate."""
    from scipy.spatial import cKDTree
    rng = np.random.default_rng(seed)
    gx, gz = np.meshgrid(np.arange(-1.9, 1.9, size), np.arange(-12.3, 12.3, size))
    pts = np.stack([gx.ravel(), gz.ravel()], 1)
    n = len(pts)
    pts = pts + rng.uniform(-0.42, 0.42, (n, 2)) * size                # uneven, but with no slivers
    q = np.stack([X, Z], -1)
    if wander:
        h, w = X.shape
        q = q + wander * np.stack([fbm(h, w, 40, 4, seed + 1) - 0.5, fbm(h, w, 40, 4, seed + 2) - 0.5], -1)
    d, i = cKDTree(pts).query(q.reshape(-1, 2), k=2)
    return ((d[:, 1] - d[:, 0]) / 2).reshape(X.shape), rng.normal(0, 1, n)[i[:, 0]].reshape(X.shape)


def pitch(kind="true", w=512, h=2048, wm=3.05, hm=23.6):
    """The strip, bowler's end at the top of the image (v = 0 at z = -11.8). Each kind shows how it will play."""
    y = (np.arange(h) + 0.5) / h * hm - hm / 2
    x = (np.arange(w) + 0.5) / w * wm - wm / 2
    X, Z = np.meshgrid(x, y)
    n1, n2, n3 = fbm(h, w, 14, 6, 21), fbm(h, w, 90, 4, 22), fbm(h, w, 5, 4, 23)
    wear, mark = 1.0, np.array([142, 112, 74.0])
    if kind == "green":                                       # live grass, cut short along its length
        blades = np.repeat(fbm(h // 4, w, 220, 2, 41), 4, 0) - 0.5
        g = np.array([146, 176, 90.0]) * (0.86 + 0.20 * n1 + 0.10 * (n2 - 0.5))[..., None]
        g = g * (1 + 0.42 * blades)[..., None]
        g = g + np.array([40, 14, 22]) * (ss(0.52, 0.72, n3) * 0.50)[..., None]                  # straw showing through
        g = g * (1 - 0.13 * ss(0.46, 0.64, fbm(h, w, 7, 4, 43)))[..., None]                      # damp patches
        g = g * (1 + 0.05 * np.sign(np.sin(X * 2 * np.pi / 0.76)))[..., None]                    # roller stripes
        wear, mark = 0.75, np.array([126, 112, 66.0])
    elif kind == "dry":                                       # cracked and dusty
        g = np.array([194, 150, 102.0]) * (0.86 + 0.20 * n1 + 0.12 * (n2 - 0.5))[..., None]
        d1, tone = cracked(X, Z, 0.30, 51, 0.13)
        d2, tone2 = cracked(X, Z, 0.105, 53, 0.05)
        g = g * (1 + 0.030 * tone + 0.018 * tone2)[..., None]
        dust = ss(0.44, 0.68, fbm(h, w, 6, 5, 55))
        g = g * (1 - 0.55 * dust[..., None]) + np.array([220, 188, 146.0]) * (0.94 + 0.12 * n2)[..., None] * 0.55 * dust[..., None]
        open_ = ss(0.40, 0.64, fbm(h, w, 6, 4, 57))                                              # the cracks gape in places
        small = ss(0.0045, 0.0, d2) * ss(0.46, 0.66, fbm(h, w, 7, 3, 59)) * 0.38
        big = ss(0.0035 + 0.0065 * open_, 0.0005, d1) * (0.30 + 0.55 * open_)
        g = g * (1 + ss(0.030, 0.008, d1) * open_ * 0.10)[..., None]
        k = np.clip(np.maximum(small, big), 0, 1)[..., None]
        g = g * (1 - k) + np.array([88, 60, 38.0]) * k
        wear, mark = 1.35, np.array([132, 92, 58.0])
    elif kind == "hard":                                      # rolled flat, pale and shiny
        g = np.array([220, 204, 164.0]) * (0.93 + 0.08 * n1 + 0.05 * (n2 - 0.5))[..., None]
        g = g * (1 + 0.016 * np.sin(X * 2 * np.pi / 1.02 + 0.6))[..., None]                      # marks of the heavy roller
        sheen = np.exp(-((X - 0.10) / 0.70) ** 2) * (0.45 + 0.70 * n3)
        g = g + np.array([16, 16, 16.0]) * sheen[..., None]
        d1, _ = cracked(X, Z, 0.55, 61, 0.22)
        k = (ss(0.0040, 0.0, d1) * ss(0.44, 0.64, fbm(h, w, 5, 3, 63)) * 0.40)[..., None]
        g = g * (1 - k) + np.array([150, 130, 98.0]) * k
        g[..., 2] = np.minimum(g[..., 2], 194)                                                   # anything bluer is taken for paint
        wear, mark = 0.45, np.array([176, 152, 112.0])
    else:
        g = np.array([205, 180, 132.0]) * (0.86 + 0.20 * n1 + 0.10 * (n2 - 0.5))[..., None]
        g = g + np.array([-34, 6, -26]) * (ss(0.46, 0.66, n3) * 0.8)[..., None]                  # live grass left on it
        # fine cracks
        cr = np.abs(fbm(h, w, 22, 3, 31) - 0.5)
        k = (ss(0.012, 0.0, cr) * ss(0.45, 0.6, fbm(h, w, 6, 3, 33)) * 0.45)[..., None]
        g = g * (1 - k) + np.array([120, 96, 64.0]) * k
    # foot marks where bowlers land, scuffs at the batting crease, ball marks on a length
    rng = np.random.default_rng(4)
    dark = np.zeros((h, w))
    for cx, cz, rx, rz, k in ((0.55, -8.0, 0.32, 0.65, 0.55), (0.35, -6.9, 0.25, 0.8, 0.4), (-0.35, 8.95, 0.42, 0.22, 0.55), (-0.45, 9.7, 0.4, 0.3, 0.35), (0.40, 8.9, 0.3, 0.2, 0.3)):
        dark += k * np.exp(-(((X - cx) / rx) ** 2 + ((Z - cz) / rz) ** 2)) * (0.5 + 1.0 * n2)
    if kind == "dry":                                         # the rough that spinners aim for
        for cx, cz in ((-0.52, 5.6), (0.60, 5.9), (0.52, -5.6), (-0.60, -5.9)):
            dark += 0.50 * np.exp(-(((X - cx) / 0.30) ** 2 + ((Z - cz) / 0.75) ** 2)) * (0.2 + 1.5 * n2)
    for _ in range(46):
        cx, cz = rng.normal(0.08, 0.28), rng.uniform(0.5, 7.5)
        dark += 0.32 * np.exp(-(((X - cx) / 0.03) ** 2 + ((Z - cz) / rng.uniform(0.04, 0.10)) ** 2))
    dark = np.clip(dark * wear, 0, 0.6)[..., None]
    g = g * (1 - dark) + mark * dark

    def paint(m, a=0.95):
        nonlocal g
        m = gaussian_filter(m.astype(float), 0.8) * (0.72 + 0.4 * n2) * a
        g = g * (1 - np.clip(m, 0, 1)[..., None]) + 250 * np.clip(m, 0, 1)[..., None]

    for s in (-1, 1):
        paint(np.abs(Z - s * 8.84) < 0.028)                                                       # popping crease
        paint((np.abs(Z - s * 10.06) < 0.026) & (np.abs(X) < 1.32))                               # bowling crease
        paint((np.abs(np.abs(X) - 1.32) < 0.026) & (Z * s > 8.84) & (Z * s < 11.3))               # return creases
        paint((np.abs(np.abs(X) - 0.89) < 0.018) & (Z * s > 9.0) & (Z * s < 9.9), 0.6)            # wide guides
    edge = np.minimum(ss(wm / 2, wm / 2 - 0.16, np.abs(X)), ss(hm / 2, hm / 2 - 0.35, np.abs(Z)))
    edge = np.clip(edge * 1.5 - 0.5 * n2 * (1 - edge), 0, 1)
    a = np.dstack([g, edge * 255])
    name = "pitch.png" if kind == "true" else "pitch_%s.png" % kind
    few(a, name) if kind == "dry" else save(a, name)


def pitch_green():
    pitch("green")


def pitch_dry():
    pitch("dry")


def pitch_hard():
    pitch("hard")


def text_panel(w, h, bg, items):
    im = Image.new("RGB", (w, h), bg)
    d = ImageDraw.Draw(im)
    for t, size, col, x, y in items:
        f = ImageFont.truetype(FONT, size)
        tw = d.textlength(t, font=f)
        d.text((x - tw / 2, y - size * 0.62), t, font=f, fill=col)
    return im


def boards():
    """LED perimeter boards: two rows of artwork that cross-fade during play."""
    im = Image.new("RGB", (2048, 256))
    P = [(DARK, [("BOUNDARY", 80, LIME, 256, 64)]), (LIME, [("CRICKET IN YOUR HANDS", 37, DARK, 256, 64)]),
         ((20, 60, 160), [("SWING.  HIT.  RUN.", 48, WILLOW, 256, 64)]), (DARK, [("360° CRICKET", 66, WILLOW, 256, 64)])]
    Q = [(LIME, [("BOUNDARY", 80, DARK, 256, 64)]), (DARK, [("CHASE IT DOWN", 58, LIME, 256, 64)]),
         (CORAL, [("HOWZAT!", 84, DARK, 256, 64)]), ((20, 60, 160), [("BOUNDARY", 80, LIME, 256, 64)])]
    for r, row in enumerate((P, Q)):
        for i, (bg, it) in enumerate(row):
            im.paste(text_panel(512, 128, bg, it), (i * 512, r * 128))
    a = np.asarray(im, float)
    a[::4] *= 0.80      # LED pixel rows
    a[:, ::4] *= 0.86
    save(a, "boards.jpg")


# Elevation in degrees at each height of a sky picture: most of the rows go to the part just
# above the horizon, which is what the cameras see. Stadium.skyDome uses the same table.
SKY_V, SKY_DEG = (0.0, 0.06, 0.24, 0.47, 0.72, 1.0), (78.0, 62.0, 38.0, 20.0, 8.0, -2.0)


def dome(a, h=512):
    """Resamples a panorama painted evenly from 78 degrees up down to 2 below the horizon."""
    H = a.shape[0]
    y = (78 - np.interp((np.arange(h) + 0.5) / h, SKY_V, SKY_DEG)) / 80 * H - 0.5
    y = np.clip(y, 0, H - 1.001)
    i = y.astype(int)
    f = (y - i)[:, None, None]
    return a[i] * (1 - f) + a[i + 1] * f


def sky(w=2048, h=912):
    """Dusk panorama: v = 0 zenith-ish, 1 horizon."""
    v = (np.arange(h) + 0.5) / h
    stops = [(0.0, (8, 14, 38)), (0.35, (20, 34, 78)), (0.62, (62, 66, 122)), (0.80, (148, 98, 128)), (0.92, (232, 142, 104)), (1.0, (255, 186, 116))]
    col = np.stack([np.interp(v, [s[0] for s in stops], [s[1][i] for s in stops]) for i in range(3)], 1)
    a = np.repeat(col[:, None], w, 1)
    u = np.arange(w) / w * 2 * np.pi
    glow = (0.5 + 0.5 * np.cos(u - np.pi))[None, :, None]       # sunset behind the bowler
    a = a * (0.62 + 0.48 * glow)
    n = fbm(h, w, 9, 6, 12)
    st = np.tile(fbm(h * 4, w, 7, 5, 13)[::4][:h], 1)
    cl = ss(0.50, 0.72, 0.55 * n + 0.45 * st) * ss(0.12, 0.45, v)[:, None] * ss(1.0, 0.86, v)[:, None]
    lit = np.array([255, 170, 140.0]) * (0.45 + 0.65 * glow) * ss(0.2, 0.95, v)[:, None, None] + np.array([44, 50, 92.0]) * (1 - ss(0.2, 0.95, v))[:, None, None]
    a = a * (1 - 0.62 * cl[..., None]) + lit * 0.62 * cl[..., None]
    rng = np.random.default_rng(2)
    for _ in range(520):
        x, y = rng.integers(0, w), int(rng.random() ** 1.6 * h * 0.55)
        a[y, x] += 150 * rng.random() * (1 - cl[y, x])
    save(dome(a), "sky.jpg")


def glow(size=128):
    c = (np.arange(size) + 0.5) / size * 2 - 1
    X, Y = np.meshgrid(c, c)
    r = np.hypot(X, Y)
    core = np.exp(-(r / 0.10) ** 2) + 0.55 * np.exp(-(r / 0.30) ** 2) + 0.22 * np.exp(-(r / 0.62) ** 2)
    star = 0.35 * np.exp(-np.abs(X) / 0.35) * np.exp(-(Y / 0.018) ** 2) + 0.18 * np.exp(-np.abs(Y) / 0.25) * np.exp(-(X / 0.018) ** 2)
    a = np.clip((core + star) * ss(1.0, 0.75, r), 0, 1) * 255
    puff = np.clip(np.exp(-(r / 0.42) ** 2) * (0.6 + 0.8 * fbm(size, size, 5, 4, 9)) * ss(1.0, 0.7, r), 0, 1) * 255
    ring = np.clip(ss(0.10, 0.0, np.abs(r - 0.80)), 0, 1) * 255
    disc = np.clip(ss(1.0, 0.55, r), 0, 1) * 255
    save(np.dstack([a, puff, ring, disc]), "fx.png")


def stand(size=256):
    """One bay of seating: rows of tip-up seats on concrete steps."""
    im = Image.new("RGB", (size, size), (70, 78, 84))
    d = ImageDraw.Draw(im)
    rows = 8
    for r in range(rows):
        y = r * size // rows
        d.rectangle((0, y, size, y + 7), fill=(104, 112, 116))
        for i in range(16):
            x = i * 16
            c = (24, 84, 92) if (i + r) % 7 else (32, 104, 110)
            d.rounded_rectangle((x + 2, y + 9, x + 13, y + 27), 3, fill=c)
            d.line((x + 2, y + 24, x + 13, y + 24), fill=(14, 50, 56))
    a = np.asarray(im, float) * (0.86 + 0.28 * fbm(size, size, 12, 3, 6))[..., None]
    save(a, "stand.jpg")


def crowd():
    """Spectators rendered from the player model: 4 rows x 20 people, seated and cheering."""
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import build_models as bm
    import clips
    import kit
    import mh
    import preview as pv
    import rig as R
    B = kit.Body()
    J = np.array([B.rest[n] for n in mh.NAMES])
    r = R.Rig(J)
    hd = kit.head(B)
    hc = kit.head(B, cap=True)
    common = kit.shirt(B, umpire=True) + kit.trousers(B) + kit.shoes(B) + kit.forearms(B)
    tg = dict(shirt=1200, collar=208, trousers=900, shoe=160, head=1200, eyes=100, arms=900, cap=400)
    plain, capped = bm.red(common + hd, tg), bm.red(common + hc + kit.cap(B, hc[0]), tg)
    rng = np.random.default_rng(17)
    PW, PH, N = 76, 128, 20
    W = 1024
    sheet = np.zeros((512, W, 4))
    shirts = [(.92, .92, .90), (.10, .32, .86), (.10, .32, .86), (.84, 1.0, .40), (.95, .55, .25), (.85, .16, .20), (.12, .14, .20), (.55, .25, .65),
              (.95, .80, .25), (.20, .55, .45), (.95, .60, .70), (.45, .65, .90)]
    skins = [(.80, .58, .44), (.66, .44, .31), (.52, .34, .23), (.38, .24, .16), (.86, .66, .54)]

    def pose(cheer):
        K = R.Keys()
        k = rng.random()
        if not cheer:  # sitting
            a = rng.uniform(-14, 14)
            K.at(0, pel=(0, -0.53, 0), pr=(a, 4, 0), ch=(0, rng.uniform(2, 16), rng.uniform(-6, 6)), hd=(rng.uniform(-22, 22), rng.uniform(-6, 8), 0),
                 fL=(-0.16, 0, -0.42), fR=(0.16, 0, -0.42), kL=(-0.2, 0.5, -1), kR=(0.2, 0.5, -1),
                 hL=(0.10, -0.55, -0.62) if k < .5 else (0.22, -0.18, -0.50), hR=(-0.10, -0.55, -0.62) if k < .75 else (-0.25, -0.15, -0.5), eL=(-1, -0.4, 0.2), eR=(1, -0.4, 0.2))
        else:
            up = lambda s: (s * rng.uniform(0.0, 0.4), rng.uniform(0.62, 0.95), -rng.uniform(0.05, 0.35))
            lo = lambda s: (s * 0.1, -0.2, -0.55)
            K.at(0, pel=(0, rng.uniform(-0.12, 0.05), 0), pr=(rng.uniform(-16, 16), 0, 0), ch=(0, rng.uniform(-8, 6), rng.uniform(-7, 7)), hd=(rng.uniform(-15, 15), -8, 0),
                 hL=up(-1) if k < .8 else lo(-1), hR=up(1) if k > .2 else lo(1), eL=(-1, -0.2, 0.3), eR=(1, -0.2, 0.3))
        return R.keyed(r, K, 0)

    for row in range(4):
        for i in range(N):
            cheer = row >= 2
            p = pose(cheer)
            parts = capped if rng.random() < 0.3 else plain
            sc, sk = shirts[rng.integers(len(shirts))], skins[rng.integers(len(skins))]
            hair = (.07, .05, .05) if rng.random() < .75 else (.40, .26, .14)
            cap = shirts[rng.integers(len(shirts))]
            tr = [(.12, .14, .22), (.30, .32, .36), (.55, .48, .38)][rng.integers(3)]
            ms = []
            for V, F, Nn, q in clips.skin(parts, J, p):
                if q.mat == kit.SKIN and q.name == "head":
                    _, g, _ = q.paint(q.V, q.N)
                    c = np.array(sk) * (1 - g[:, None]) + np.array(hair) * g[:, None]
                else:
                    c = {kit.SHIRT: sc, kit.TROUSERS: tr, kit.SKIN: sk, kit.HEAD: cap, kit.SHOE: (.8, .8, .8), kit.HAIR: (.2, .2, .2)}.get(q.mat, (.8, .8, .8))
                ms.append((V, F, Nn, c))
            y0 = 0.30 if not cheer else 0.62
            sz = (PW * 4, PH * 4)
            hgt = 1.15 if not cheer else 1.72
            ims = []
            for bg in ((0, 0, 0), (1, 1, 1)):       # two backgrounds give a clean alpha
                ims.append(np.asarray(pv.render(ms, [((0.0, y0 + hgt / 2 + 1.6, -9.0), (0, y0 + hgt / 2, 0))], size=sz, bg=bg,
                                                fov=np.degrees(2 * np.arctan(hgt / 2 / 9.14))), float))
            al = 1 - (ims[1] - ims[0]).mean(-1) / 255
            rgb = ims[0] / np.maximum(al, 1e-3)[..., None]
            big = np.dstack([rgb * al[..., None], al * 255])
            sm = big.reshape(PH, 4, PW, 4, 4).mean((1, 3))
            x0 = int((i + 0.5) * W / N - PW / 2)
            for x in range(PW):
                X = (x0 + x) % W
                a = sm[:, x, 3] / 255
                dst = sheet[row * 128:(row + 1) * 128, X]
                dst[:, :3] = sm[:, x, :3] + dst[:, :3] * (1 - a)[:, None]
                dst[:, 3] = 255 * (a + dst[:, 3] / 255 * (1 - a))
    al = sheet[..., 3:] / 255
    rgb = sheet[..., :3] / np.maximum(al, 0.02)
    # bleed colour under the edge so filtering has no dark fringe
    m = al[..., 0] > 0.5
    import geo
    rgb = geo.dilate(np.where(m[..., None], rgb, 0), m, 8)
    save(np.dstack([rgb * 0.94, sheet[..., 3]]), "crowd.png")


def main(only):
    os.makedirs(OUT, exist_ok=True)
    for f in (ground, grass, pitch, pitch_green, pitch_dry, pitch_hard, boards, sky, glow, stand, crowd):
        if not only or f.__name__ in only:
            f()


if __name__ == "__main__":
    main(sys.argv[1:])
