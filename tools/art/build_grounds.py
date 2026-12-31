#!/usr/bin/env python3
"""Paints what surrounds the smaller grounds: trees, buildings, skylines, skies and a village
outfield. Everything is drawn here from shapes and noise; nothing is copied from anywhere.

    python3 tools/art/build_grounds.py [name ...]   ->   boundary/assets/tex/"""
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont
from scipy.ndimage import gaussian_filter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from build_textures import FONT, OUT, dome, fbm, save, ss

SUN = np.array([-0.42, 0.72, 0.55])
SUN /= np.linalg.norm(SUN)


# ------------------------------------------------------------------ trees
def blobs(rng, kind):
    """Clumps of foliage as spheres, in units of the tree's height (base at y = 0)."""
    b = []
    if kind == "poplar":
        for i in range(26):
            y = 0.16 + 0.80 * i / 25
            w = 0.105 * np.sin(np.pi * (0.12 + 0.80 * (i / 25))) ** 0.7
            b.append((rng.normal(0, 0.015), y, rng.normal(0, 0.015), w * rng.uniform(0.85, 1.1)))
    elif kind == "fir":
        for i in range(30):
            y = 0.12 + 0.86 * i / 29
            w = 0.20 * (1 - i / 29) ** 0.9 + 0.012
            for k in range(3):
                a = rng.uniform(0, 2 * np.pi)
                b.append((np.cos(a) * w * 0.65, y - 0.02, np.sin(a) * w * 0.65, w * 0.52 + 0.01))
    elif kind == "bush":
        for i in range(16):
            x = rng.uniform(-0.75, 0.75)
            b.append((x, rng.uniform(0.18, 0.62) * (1.1 - 0.5 * abs(x)), rng.uniform(-0.2, 0.2), rng.uniform(0.20, 0.34)))
    else:
        spread, low, high = {"oak": (0.40, 0.34, 0.80), "chestnut": (0.33, 0.30, 0.84), "birch": (0.23, 0.32, 0.88), "apple": (0.46, 0.44, 0.78)}[kind]
        n = {"oak": 34, "chestnut": 32, "birch": 34, "apple": 22}[kind]
        for i in range(n):
            t = i / (n - 1)
            y = low + (high - low) * t
            wide = np.sin(np.pi * (0.22 + 0.72 * t)) ** 0.75
            a, r = rng.uniform(0, 2 * np.pi), spread * wide * np.sqrt(rng.uniform(0.1, 1))
            b.append((np.cos(a) * r, y + rng.normal(0, 0.025), np.sin(a) * r * 0.8, rng.uniform(0.085, 0.145) * (0.72 if kind == "birch" else 1.0)))
    # each clump carries smaller ones, which breaks up the outline
    out = list(b)
    for x, y, z, r in b:
        for _ in range(4 if kind != "fir" else 2):
            v = rng.normal(size=3)
            v /= np.linalg.norm(v)
            v[1] = abs(v[1]) * 0.8 - 0.15
            out.append((x + v[0] * r * 0.95, y + v[1] * r * 0.95, z + v[2] * r * 0.95, r * rng.uniform(0.32, 0.55)))
    return np.array(out)


LEAF = {"oak": (80, 98, 48), "chestnut": (66, 92, 44), "poplar": (86, 104, 56), "birch": (106, 122, 66), "fir": (44, 68, 48), "bush": (68, 90, 44), "apple": (92, 112, 58)}


def tree(kind, w, h, seed, leaves=9000, S=3, fruit=None):
    """One tree as an RGBA float image, lit by the sun from the left, foot on the bottom edge."""
    rng = np.random.default_rng(seed)
    B = blobs(rng, kind)
    im = Image.new("RGBA", (w * S, h * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    k = h * S * (0.97 if kind != "bush" else 0.95)
    X = lambda x: w * S / 2 + x * k
    Y = lambda y: h * S - y * k
    bark = (92, 76, 60) if kind != "birch" else (206, 202, 190)
    if kind not in ("bush",):
        top = {"fir": 0.5, "poplar": 0.6}.get(kind, 0.55)
        tw = {"oak": 0.036, "chestnut": 0.032, "poplar": 0.016, "birch": 0.013, "fir": 0.014, "apple": 0.026}[kind]
        segs = [((0, -0.01), (rng.normal(0, .01), top), tw, tw * 0.45)]
        for i in range(9 if kind in ("oak", "chestnut", "apple", "birch") else 0):
            c = B[rng.integers(len(B))]
            y0 = rng.uniform(0.20, 0.42)
            segs.append(((0, y0), (c[0] * 0.9, c[1]), tw * 0.42, tw * 0.10))
        for (x0, y0), (x1, y1), a, b in segs:
            n = np.array([y1 - y0, x0 - x1])
            n = n / np.linalg.norm(n)
            for t, s0, s1 in ((0.55, -1, 1), (0.95, -1, 0.1)):
                col = tuple(int(v * t) for v in bark)
                d.polygon([(X(x0 + n[0] * a * s0), Y(y0 + n[1] * a * s0)), (X(x1 + n[0] * b * s0), Y(y1 + n[1] * b * s0)),
                           (X(x1 + n[0] * b * s1), Y(y1 + n[1] * b * s1)), (X(x0 + n[0] * a * s1), Y(y0 + n[1] * a * s1))], fill=col + (255,))
    # leaves: points in the outer shell of the clumps
    leaves = int(leaves * 2.6)
    vol = B[:, 3] ** 2
    who = rng.choice(len(B), leaves, p=vol / vol.sum())
    n = rng.normal(size=(leaves, 3))
    n /= np.linalg.norm(n, axis=1)[:, None]
    r = B[who, 3] * rng.uniform(0.72, 1.07, leaves)
    P = B[who, :3] + n * r[:, None]
    # how much foliage lies between a leaf and the sun, and the open sky
    def through(L):
        out = np.zeros(leaves)
        for i in range(0, leaves, 4000):
            v = P[i:i + 4000, None] - B[None, :, :3]
            bb = (v * L).sum(-1)
            q = np.sqrt(np.maximum(bb ** 2 - (v ** 2).sum(-1) + (B[None, :, 3] * 0.93) ** 2, 0))
            out[i:i + 4000] = np.maximum(0, -bb + q - np.maximum(0, -bb - q)).sum(1)
        return out
    shade = np.exp(-through(SUN) * 7.0)
    sky = 0.30 + 0.70 * np.exp(-through(np.array([0, 1.0, 0])) * 3.6)
    front = 0.42 + 0.58 * np.exp(-through(np.array([0, 0, 1.0])) * 4.2)
    dif = np.clip(n @ SUN * 0.65 + 0.35, 0, 1)
    base = np.array(LEAF[kind], float) / 255
    hue = rng.normal(0, 1, (len(B), 1))[who]
    col = base * (1 + 0.10 * hue + 0.12 * rng.normal(size=(leaves, 1))) + np.array([0.05, 0.02, -0.01]) * np.clip(hue, -1, 1)
    lit = col * ((np.array([1.55, 1.42, 1.02]) * (dif * shade)[:, None]) * 1.35 + np.array([0.42, 0.52, 0.60]) * (sky * front)[:, None] * 0.95)
    lit += base * np.array([0.5, 0.6, 0.1]) * (shade * (1 - dif))[:, None] * 0.35          # light coming through the leaves
    order = np.argsort(P[:, 2])
    grey = lit.mean(1, keepdims=True)
    lit = np.clip(grey + (lit - grey) * 0.86, 0, 1) ** 0.90 * 255
    sz = {"poplar": 0.0056, "fir": 0.0050, "bush": 0.017, "birch": 0.0052, "apple": 0.0076}.get(kind, 0.0066) * k
    for i in order:
        x, y = X(P[i, 0]), Y(P[i, 1])
        c = lit[i]
        for j in range(3):
            a, e = rng.uniform(0, np.pi), sz * rng.uniform(0.55, 1.15)
            ox, oy = rng.normal(0, sz * 0.9, 2)
            ca, sa = np.cos(a) * e, np.sin(a) * e
            f = rng.uniform(0.86, 1.14)
            d.polygon([(x + ox + ca, y + oy + sa), (x + ox - sa * 0.55, y + oy + ca * 0.55), (x + ox - ca, y + oy - sa), (x + ox + sa * 0.55, y + oy - ca * 0.55)],
                      fill=(int(min(255, c[0] * f)), int(min(255, c[1] * f)), int(min(255, c[2] * f)), 255))
        if fruit is not None and rng.random() < 0.05:
            e = sz * 0.75
            q = tuple(int(v * (0.55 + 0.45 * shade[i])) for v in fruit)
            d.ellipse((x - e, y - e, x + e, y + e), fill=q + (255,))
    a = np.asarray(im, float)
    a[..., :3] *= a[..., 3:] / 255
    a = a.reshape(h, S, w, S, 4).mean((1, 3))
    a[..., :3] /= np.maximum(a[..., 3:] / 255, 1e-3)
    return a


def over(dst, src, x, y, tint=None, wrap=False):
    """Alpha-composites src (straight alpha) on dst with its foot at row y."""
    H, W = dst.shape[:2]
    h, w = src.shape[:2]
    for i in range(w):
        X = x + i
        if wrap:
            X %= W
        elif not 0 <= X < W:
            continue
        y0, y1 = max(0, y - h), min(H, y)
        s = src[y0 - (y - h):h - (y - y1), i]
        a = s[:, 3:] / 255
        c = s[:, :3] if tint is None else s[:, :3] * (1 - tint[3]) + np.array(tint[:3]) * tint[3]
        D = dst[y0:y1, X]
        A = a + D[:, 3:] / 255 * (1 - a)
        D[:, :3] = np.where(A > 1e-3, (c * a + D[:, :3] * D[:, 3:] / 255 * (1 - a)) / np.maximum(A, 1e-3), D[:, :3])
        D[:, 3:] = A * 255


def bleed(a, n=10):
    """Spreads colour under the transparent edge so that filtering shows no dark fringe."""
    import geo
    m = a[..., 3] > 100
    a[..., :3] = geo.dilate(np.where(m[..., None], a[..., :3], 0), m, n)
    far = a[..., 3] < 1
    mean = a[..., :3][m].mean(0) if m.any() else 0
    blank = far & (a[..., :3].sum(-1) < 1)
    a[blank, :3] = mean
    return a


def store(a, name, colours=0):
    a = np.clip(bleed(a), 0, 255).astype("u1")
    im = Image.fromarray(a, "RGBA")
    q = im.quantize(colours, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.FLOYDSTEINBERG) if colours else im
    p = os.path.join(OUT, name)
    q.save(p, optimize=True)
    print("%-16s %s %d KB" % (name, im.size, os.path.getsize(p) // 1024), flush=True)


class Sheet:
    """Packs pictures on shelves and remembers where each is and how big it is in metres."""

    def __init__(self, name, w=2048, h=1024):
        self.name, self.a, self.x, self.y, self.row = name, np.zeros((h, w, 4)), 0, 0, 0
        self.lines = []

    def strip(self, name, img, metres_w, metres_h):
        """A row that repeats sideways: it must be as wide as the sheet."""
        self.shelf()
        self.put(name, img, metres_w, metres_h)
        self.shelf()

    def shelf(self):
        if self.row:
            self.y += self.row + 4
            self.x = self.row = 0

    def put(self, name, img, metres_w, metres_h):
        h, w = img.shape[:2]
        if self.x + w > self.a.shape[1]:
            self.shelf()
        assert self.y + h <= self.a.shape[0], (self.name, name, self.y, h)
        self.a[self.y:self.y + h, self.x:self.x + w] = img
        H, W = self.a.shape[:2]
        self.lines.append("%s %s %.5f %.5f %.5f %.5f %.2f %.2f" % (self.name, name, self.x / W, self.y / H, (self.x + w) / W, (self.y + h) / H, metres_w, metres_h))
        self.x += w + (4 if w < W else 0)
        self.row = max(self.row, h)

    def save(self):
        store(self.a, self.name + ".png", 256 if self.name == "trees" else 0)
        p = os.path.join(OUT, "sprites.txt")
        old = [l for l in open(p).read().splitlines() if l and not l.startswith(self.name + " ")] if os.path.exists(p) else []
        open(p, "w").write("\n".join(sorted(old + self.lines)) + "\n")


def trees():
    s = Sheet("trees")
    rng = np.random.default_rng(5)
    kinds = [tree(k, wd, 330, 40 + i, 5200) for i, (k, wd) in enumerate((("oak", 330), ("chestnut", 290), ("birch", 200), ("oak", 330), ("poplar", 110), ("chestnut", 290), ("fir", 170), ("oak", 330)))]
    bush = [tree("bush", 260, 120, 70 + i, 2600) for i in range(4)]
    line = np.zeros((380, 2048, 4))
    far = (150, 176, 182)
    for i in range(26):                     # a hazier row behind
        t = kinds[rng.integers(len(kinds))]
        over(line, t, int(i * 2048 / 26 + rng.uniform(-30, 30)), 338 + int(rng.uniform(-22, 22)), far + (0.30,), True)
    for i in range(21):
        t = kinds[rng.integers(len(kinds))]
        k = rng.uniform(0.80, 1.0)
        im = Image.fromarray(np.clip(t, 0, 255).astype("u1"), "RGBA").resize((int(t.shape[1] * k), int(t.shape[0] * k)), Image.LANCZOS)
        over(line, np.asarray(im, float), int(i * 2048 / 21 + rng.uniform(-34, 34)), 374, far + (0.08,), True)
    for i in range(17):
        over(line, bush[rng.integers(4)], int(i * 2048 / 17 + rng.uniform(-20, 20)), 380, None, True)
    s.strip("treeline", line, 86, 16)
    s.put("oak", tree("oak", 560, 560, 3, 15000), 16, 16)
    s.put("chestnut", tree("chestnut", 460, 560, 8, 15000), 13.5, 16.4)
    s.put("birch", tree("birch", 300, 560, 13, 12000), 7.8, 14.5)
    s.put("poplar", tree("poplar", 180, 560, 17, 9000), 6.2, 19.3)
    s.put("apple", tree("apple", 460, 400, 21, 9000, fruit=(214, 52, 40)), 6.4, 5.6)
    s.save()


# ------------------------------------------------------------------ skies
def tiled(size, cells, seed):
    """One octave of smooth noise, 0..1, that repeats without a seam."""
    g = np.random.default_rng(seed).random((cells, cells)) - 0.5
    if cells >= size:
        return np.clip(g[:size, :size] + 0.5, 0, 1)
    F = np.fft.fftshift(np.fft.fft2(g))
    k = (size - cells) // 2
    big = np.zeros((size, size), complex)
    big[k:k + cells, k:k + cells] = F
    z = np.fft.ifft2(np.fft.ifftshift(big)).real * (size / cells) ** 2
    return np.clip(z / (3.4 * z.std()) + 0.5, 0, 1)


def billows(size=1024, base=5, octaves=7, seed=0):
    """Tiling noise made of rounded heaps, the texture of a cumulus cloud."""
    out, amp, tot = np.zeros((size, size)), 1.0, 0.0
    for o in range(octaves):
        n = tiled(size, base * 2 ** o, seed + o)
        out += amp * (1 - np.abs(2 * n - 1)) ** 1.4
        tot += amp
        amp *= 0.54
    out = out / tot
    return (out - out.min()) / (out.max() - out.min())


def sample(n, y, x):
    """Bilinear lookup with wrap-round."""
    H, W = n.shape
    yi, xi = np.floor(y).astype(int), np.floor(x).astype(int)
    fy, fx = y - yi, x - xi
    a, b, c, d = n[yi % H, xi % W], n[yi % H, (xi + 1) % W], n[(yi + 1) % H, xi % W], n[(yi + 1) % H, (xi + 1) % W]
    return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy


def cumulus(w, h, seed, count, light, lit, dark, haze, spots=None):
    """Heaped clouds as colour and cover over a panorama; light = (x, y) towards the sun on the picture."""
    rng = np.random.default_rng(seed)
    big = billows(1024, 4, 7, seed)
    soft = sum(tiled(1024, 4 * 2 ** o, seed + 50 + o) * 0.5 ** (o + 1) for o in range(6))
    C, A = np.zeros((h, w, 3)), np.zeros((h, w))
    L = np.array(light, float) / np.hypot(*light)
    items = sorted([(rng.uniform(0.34, 0.90), (i + rng.uniform(0.15, 0.85)) / count * w) for i in range(count)] + [(v, u * w) for v, u in spots or ()])
    for v, cx in items:                                     # the far ones sit low on the sky and small
        size = (1.04 - v) * h * rng.uniform(0.50, 0.85) + 10
        cy, hw, up = v * h, size * 2.6, size * 1.5
        x0, y0 = int(cx - hw), int(cy - up)
        X, Y = np.meshgrid(np.arange(int(2 * hw)) + x0, np.arange(int(up + size * 0.35)) + y0)
        u, t = (X - cx) / size, (cy - Y) / size              # t: height above the flat base
        shape = np.zeros(X.shape)
        for k in range(7):
            m, s1 = rng.normal(0, 0.75), rng.uniform(0.35, 0.75)
            top = rng.uniform(0.30, 0.85) * np.exp(-m * m * 0.5)
            shape = np.maximum(shape, np.exp(-((u - m) / s1) ** 2) * ss(top + 0.45, top * 0.15, t))
        shape *= ss(-0.16, 0.05, t + 0.10 * (sample(soft, Y * 260 / size, X * 260 / size) - 0.5))
        oy, ox = rng.integers(0, 1024, 2)
        n = sample(big, Y * 230 / size + oy, X * 230 / size + ox)
        shape *= ss(2.55, 1.9, np.abs(u))
        D = np.clip((shape * 1.42 + (n - 0.50) * 1.55 - 0.50) * 1.55, 0, 1) * ss(0.03, 0.30, shape)
        D = gaussian_filter(D, 0.4 + size * 0.004)
        through = np.zeros(D.shape)                           # cloud between here and the sun
        step = max(1.0, size * 0.045)
        for i in range(1, 12):
            dy, dx = int(round(L[1] * step * i)), int(round(L[0] * step * i))
            q = np.roll(D, (-dy, -dx), (0, 1))
            if dy < 0:
                q[:-dy] = 0
            through += q * (1 - i / 14)
        T = np.exp(-through * 0.27)
        T = np.clip((T * 0.98 + 0.22 * ss(-0.1, 0.9, t)) * (0.74 + 0.52 * n) + 0.22 * (1 - D), 0, 1)
        col = np.array(dark) + (np.array(lit) - np.array(dark)) * T[..., None]
        fade = np.clip((v - 0.40) / 0.55, 0, 1) * 0.62
        col = col * (1 - fade) + np.array(haze) * fade
        a = ss(0.02, 0.50, D) * (1 - 0.25 * fade)
        ok = (Y[:, 0] >= 0) & (Y[:, 0] < h)
        yy, xx = Y[ok, 0], X[0] % w
        ix = np.ix_(yy, xx)
        a, col = a[ok], col[ok]
        C[ix] = C[ix] * (1 - a[..., None]) + col * a[..., None]
        A[ix] = A[ix] * (1 - a) + a
    return C, A


def gradient(h, w, stops):
    v = (np.arange(h) + 0.5) / h
    return np.repeat(np.stack([np.interp(v, [s[0] for s in stops], [s[1][i] for s in stops]) for i in range(3)], 1)[:, None], w, 1)


def around(w, u0):
    """Distance round the panorama from u0, 0..0.5."""
    d = np.abs((np.arange(w) + 0.5) / w - u0) % 1
    return np.minimum(d, 1 - d)


def sky_day(w=4096, h=912):
    a = gradient(h, w, [(0, (44, 98, 178)), (0.40, (84, 142, 208)), (0.72, (142, 186, 226)), (0.92, (196, 218, 232)), (1, (214, 228, 234))])
    C, A = cumulus(w, h, 11, 15, (0.45, -0.85), (255, 254, 250), (146, 164, 192), (206, 222, 234),
                    spots=[(0.905, 0.445), (0.885, 0.53), (0.865, 0.405), (0.925, 0.575), (0.875, 0.60), (0.915, 0.36), (0.90, 0.66), (0.90, 0.05), (0.88, 0.93), (0.91, 0.20), (0.89, 0.80)])
    wisps = ss(0.52, 0.78, 0.5 * fbm(h, w, 5, 5, 31) + 0.5 * np.repeat(fbm(h, w, 3, 6, 32)[::1], 1, 0))[..., None] * ss(0.75, 0.30, (np.arange(h) / h))[:, None, None]
    a = a * (1 - 0.35 * wisps) + 255 * 0.35 * wisps
    a = a * (1 - A[..., None] * 0.96) + C * 0.96                       # C already carries its cover
    save(dome(a), "sky_day.jpg")


def sky_evening(w=4096, h=912):
    """Sun low ahead and to the right of the bowler's arm."""
    a = gradient(h, w, [(0, (56, 88, 150)), (0.40, (98, 126, 176)), (0.66, (150, 152, 182)), (0.80, (206, 162, 164)), (0.88, (244, 172, 128)), (0.95, (255, 196, 118)), (1, (255, 212, 142))])
    d = around(w, 0.560)
    glow = np.exp(-(d / 0.16) ** 2)[None, :, None]
    v = ((np.arange(h) + 0.5) / h)[:, None, None]
    a = a * (0.80 + 0.12 * glow) + np.array([255, 190, 100.0]) * glow * 0.34 * ss(0.15, 0.95, v)
    C, A = cumulus(w, h, 23, 9, (-0.15, 0.60), (255, 206, 150), (138, 110, 140), (244, 176, 130),
                    spots=[(0.90, 0.440), (0.875, 0.395), (0.925, 0.505), (0.905, 0.625), (0.88, 0.34), (0.91, 0.72), (0.90, 0.10), (0.89, 0.88)])
    st = np.zeros((h, w))
    q = fbm(h, w, 6, 6, 41)
    band = np.tile(fbm(h * 5, w, 6, 5, 42)[::5][:h], 1)
    st = ss(0.50, 0.70, 0.45 * q + 0.55 * band) * ss(0.20, 0.55, v[..., 0]) * ss(0.99, 0.86, v[..., 0])
    streak = np.array([255, 178, 118.0]) * (0.72 + 0.35 * glow) * (0.55 + 0.45 * v)
    a = a * (1 - 0.62 * st[..., None]) + streak * 0.62 * st[..., None]
    k = 0.80
    a = a * (1 - A[..., None] * k) + C * k
    # the sun itself
    X = (((np.arange(w) + 0.5) / w - 0.560 + 0.5) % 1 - 0.5) * 360
    Y = 78 - 80 * v[..., 0]
    r = np.hypot(X[None] * np.cos(np.radians(9)), Y - 9.2)
    a = a + (np.array([255, 232, 180.0]) * (np.exp(-(r / 1.25) ** 4) * 1.4 + 0.50 * np.exp(-(r / 3.4) ** 1.4) + 0.20 * np.exp(-r / 11))[..., None])
    save(dome(a), "sky_evening.jpg")


def sky_night(w=2048, h=912):
    a = gradient(h, w, [(0, (4, 7, 20)), (0.45, (9, 15, 38)), (0.78, (20, 28, 58)), (0.94, (44, 46, 74)), (1, (62, 58, 80))])
    v = ((np.arange(h) + 0.5) / h)[:, None]
    n = 0.5 * fbm(h, w, 8, 6, 51) + 0.5 * np.tile(fbm(h * 3, w, 6, 5, 52)[::3][:h], 1)
    cl = ss(0.52, 0.74, n) * ss(0.10, 0.5, v) * ss(1.02, 0.80, v)
    a = a * (1 - 0.6 * cl[..., None]) + np.array([44, 50, 76.0]) * (0.5 + 0.9 * v[..., None]) * 0.6 * cl[..., None]
    rng = np.random.default_rng(9)
    for i in range(1500):
        x, y = rng.integers(0, w), int(rng.random() ** 1.3 * h * 0.80)
        a[y, x] += rng.random() ** 3 * 210 * np.array([0.92, 0.96, 1.0]) * (1 - cl[y, x]) * (1.15 - y / h)
    # a moon, high to the left of the bowler
    X = (((np.arange(w) + 0.5) / w - 0.435 + 0.5) % 1 - 0.5) * 360
    Y = 78 - 80 * v
    r = np.hypot(X[None] * np.cos(np.radians(33)), Y - 33)
    disc = ss(1.35, 1.15, r)
    mottle = 0.80 + 0.35 * fbm(h, w, 150, 3, 61)
    a = a * (1 - disc[..., None]) + np.array([244, 240, 222.0]) * (disc * mottle)[..., None]
    a += np.array([120, 135, 170.0]) * (0.34 * np.exp(-(r / 4.5) ** 1.3))[..., None]
    save(dome(a), "sky_night.jpg")


# ------------------------------------------------------------------ buildings
class Art:
    """A small picture drawn in metres: x to the right, y up from the ground, lit from the left."""

    def __init__(self, wm, hm, ppm, S=4):
        self.wm, self.hm, self.k, self.S = wm, hm, ppm * S, S
        self.w, self.h = int(round(wm * ppm)), int(round(hm * ppm))
        self.im = Image.new("RGBA", (self.w * S, self.h * S), (0, 0, 0, 0))
        self.d = ImageDraw.Draw(self.im)
        self.glow = Image.new("L", self.im.size, 0)          # what shines by itself after dark
        self.g = ImageDraw.Draw(self.glow)

    def P(self, x, y):
        return x * self.k, self.h * self.S - y * self.k

    @staticmethod
    def c(col, f=1.0):
        return tuple(int(max(0, min(255, v * f))) for v in col[:3]) + (255,)

    def poly(self, pts, col, f=1.0):
        self.d.polygon([self.P(*p) for p in pts], fill=self.c(col, f))

    def rect(self, x0, y0, x1, y1, col, f=1.0):
        a, b = self.P(x0, y1), self.P(x1, y0)
        if b[0] - 1 >= a[0] and b[1] - 1 >= a[1]:
            self.d.rectangle((a[0], a[1], b[0] - 1, b[1] - 1), fill=self.c(col, f))

    def disc(self, x, y, r, col, f=1.0):
        a, b = self.P(x - r, y + r), self.P(x + r, y - r)
        self.d.ellipse((a[0], a[1], b[0], b[1]), fill=self.c(col, f))

    def line(self, x0, y0, x1, y1, w, col, f=1.0):
        self.d.line((self.P(x0, y0), self.P(x1, y1)), fill=self.c(col, f), width=max(1, int(w * self.k)))

    def fade(self, x0, y0, x1, y1, top, bottom, col=(10, 14, 20)):
        """Darkens a block (or colours it), from one strength at the top to another at the bottom."""
        a, b = self.P(x0, y1), self.P(x1, y0)
        X0, Y0, X1, Y1 = [int(v) for v in (a[0], a[1], b[0], b[1])]
        g = np.linspace(top, bottom, max(1, Y1 - Y0)) * 255
        m = Image.fromarray(np.repeat(g[:, None], max(1, X1 - X0), 1).astype("u1"))
        al = self.im.crop((X0, Y0, X0 + m.size[0], Y0 + m.size[1])).getchannel("A")
        self.im.paste(Image.new("RGBA", m.size, tuple(col) + (255,)), (X0, Y0), Image.fromarray((np.asarray(m, float) * np.asarray(al, float) / 255).astype("u1")))

    def window(self, x, y, w, h, frame, lit=False, bars=(2, 2), arch=False):
        glass = (255, 206, 118) if lit else (74, 92, 108)
        f = 0.06 * min(1, h / 1.6) + 0.03
        if arch:
            self.disc(x + w / 2, y + h - w / 2, w / 2 + f, frame)
            self.disc(x + w / 2, y + h - w / 2, w / 2, glass)
            self.rect(x - f, y - f, x + w + f, y + h - w / 2, frame)
            self.rect(x, y, x + w, y + h - w / 2, glass)
            if lit:
                self.shine(x, y, x + w, y + h - w / 2)
        else:
            self.rect(x - f, y - f, x + w + f, y + h + f, frame)
            self.rect(x, y, x + w, y + h, glass)
            if lit:
                self.shine(x, y, x + w, y + h)
            else:
                self.poly([(x, y + h), (x + w * 0.7, y + h), (x, y + h * 0.35)], (128, 152, 172))
        for i in range(1, bars[0]):
            self.rect(x + w * i / bars[0] - f / 2, y, x + w * i / bars[0] + f / 2, y + h, frame, 0.95)
        for i in range(1, bars[1]):
            self.rect(x, y + h * i / bars[1] - f / 2, x + w, y + h * i / bars[1] + f / 2, frame, 0.95)

    def door(self, x, y, w, h, col, frame=(238, 236, 226)):
        self.rect(x - 0.12, y, x + w + 0.12, y + h + 0.12, frame)
        self.rect(x, y, x + w, y + h, col)
        for i in range(2):
            for j in range(2):
                x0, y0 = x + w * (0.12 + 0.44 * i), y + h * (0.08 + 0.46 * j)
                self.rect(x0, y0, x0 + w * 0.32, y0 + h * 0.36, col, 0.78)
        self.disc(x + w * 0.86, y + h * 0.46, 0.05, (226, 196, 110))

    def shine(self, x0, y0, x1, y1, r=0):
        a, b = self.P(x0, y1), self.P(x1, y0)
        (self.g.ellipse if r else self.g.rectangle)((a[0], a[1], b[0], b[1]), fill=255)

    def wash(self, x0, y0, x1, y1, top, bottom):
        """Lamplight on whatever is painted there, from one strength at the top to another at the bottom."""
        a, b = self.P(x0, y1), self.P(x1, y0)
        X0, Y0, X1, Y1 = [int(v) for v in (a[0], a[1], b[0], b[1])]
        g = np.repeat(np.linspace(top, bottom, max(1, Y1 - Y0))[:, None], max(1, X1 - X0), 1) * 255
        box = (X0, Y0, X0 + g.shape[1], Y0 + g.shape[0])
        al = np.asarray(self.im.crop(box).getchannel("A"), float) / 255
        self.glow.paste(Image.fromarray(np.maximum(np.asarray(self.glow.crop(box), float), g * al).astype("u1")), (X0, Y0))

    def lamp(self, x, y, r=0.16, col=(255, 236, 184)):
        self.disc(x, y, r, col)
        self.shine(x - r, y - r, x + r, y + r, 1)

    def roof(self, pts, col, rows, seed=0, f=1.0):
        """A tiled slope: pts are bottom-left, bottom-right, top-right, top-left."""
        rng = np.random.default_rng(seed)
        self.poly(pts, col, f)
        (ax, ay), (bx, by), (cx, cy), (dx, dy) = pts
        for r in range(rows):
            t0, t1 = r / rows, (r + 1) / rows
            l0, r0, y0 = ax + (dx - ax) * t0, bx + (cx - bx) * t0, ay + (dy - ay) * t0
            l1, r1, y1 = ax + (dx - ax) * t1, bx + (cx - bx) * t1, ay + (dy - ay) * t1
            n = max(2, int((r0 - l0) / 0.42))
            for i in range(n):
                u0, u1 = i / n, (i + 1) / n
                self.poly([(l0 + (r0 - l0) * u0, y0), (l0 + (r0 - l0) * u1, y0), (l1 + (r1 - l1) * u1, y1), (l1 + (r1 - l1) * u0, y1)], col, f * rng.uniform(0.88, 1.12))
            self.line(l0, y0, r0, y0, 0.035, col, f * 0.62)

    def boards(self, x0, y0, x1, y1, col, pitch=0.24, f=1.0):
        self.rect(x0, y0, x1, y1, col, f)
        y = y0
        while y < y1:
            self.rect(x0, y, x1, y + pitch * 0.22, col, f * 0.84)
            y += pitch

    def stones(self, x0, y0, x1, y1, col, seed=0, sx=0.7, sy=0.34, vary=0.12):
        rng = np.random.default_rng(seed)
        self.rect(x0, y0, x1, y1, col, 0.80)
        y, r = y0, 0
        while y < y1 - 1e-6:
            x = x0 - (r % 2) * sx / 2
            while x < x1:
                w = sx * rng.uniform(0.8, 1.2)
                self.rect(max(x0, x), y, min(x1, x + w - 0.04), min(y1, y + sy - 0.04), col, rng.uniform(1 - vary, 1 + vary))
                x += w
            y += sy
            r += 1

    def done(self, seed=0, grain=0.10, tint=None, dim=(0.42, 0.44, 0.62)):
        a = np.asarray(self.im, float).copy()
        a[..., :3] *= a[..., 3:] / 255
        a = a.reshape(self.h, self.S, self.w, self.S, 4).mean((1, 3))
        a[..., :3] /= np.maximum(a[..., 3:] / 255, 1e-3)
        n = fbm(self.h, self.w, 8, 5, seed + 3) - 0.5
        a[..., :3] *= (1 + n * grain * 2)[..., None]
        g = np.asarray(self.glow, float).reshape(self.h, self.S, self.w, self.S).mean((1, 3)) / 255
        if g.max() > 0:                                       # evening: everything dims but the lamps
            halo = gaussian_filter(g, self.k / self.S * 0.55)[..., None] * np.array([150, 104, 46.0])
            a[..., :3] = a[..., :3] * (np.array(dim) * (1 - g[..., None]) + g[..., None]) + halo * (1 - g[..., None])
        if tint is not None:
            a[..., :3] *= np.array(tint)
        return a


WHITE, GREENP, STONE, SLATE, TERRA, BRICK = (238, 236, 226), (38, 78, 56), (178, 168, 148), (92, 98, 110), (166, 88, 60), (158, 86, 64)


def clock(a, x, y, r, lit=False):
    a.disc(x, y, r * 1.14, (52, 46, 40))
    a.disc(x, y, r, (255, 240, 190) if lit else (246, 244, 234))
    if lit:
        a.shine(x - r, y - r, x + r, y + r, 1)
    for i in range(12):
        t = i * np.pi / 6
        a.line(x + np.sin(t) * r * 0.78, y + np.cos(t) * r * 0.78, x + np.sin(t) * r * 0.93, y + np.cos(t) * r * 0.93, r * 0.07, (30, 30, 34))
    a.line(x, y, x + np.sin(1.0) * r * 0.50, y + np.cos(1.0) * r * 0.50, r * 0.10, (24, 24, 28))
    a.line(x, y, x + np.sin(-0.5) * r * 0.76, y + np.cos(-0.5) * r * 0.76, r * 0.07, (24, 24, 28))


NEAR = (0.80, 0.80, 0.88)                                     # how much of the floodlight reaches the near buildings


def pavilion(lit):
    a = Art(25, 11.4, 30)
    a.stones(0.8, 0, 24.2, 0.75, STONE, 1)
    a.boards(1.4, 0.75, 23.6, 4.1, WHITE)
    for i in range(3):
        a.rect(10.4 - i * 0.35, 0.75 - 0.25 * (i + 1), 14.6 + i * 0.35, 0.75 - 0.25 * i, STONE, 1.12 - 0.1 * i)
    for x in (2.3, 4.9, 7.5, 16.0, 18.6, 21.2):
        a.window(x, 1.7, 1.5, 1.7, GREENP, lit, (3, 3))
    for x in (11.0, 12.6):
        a.window(x, 0.8, 1.4, 2.7, GREENP, lit, (2, 4))
    if lit:
        a.fade(1.4, 0.75, 23.6, 4.1, 0.34, 0.06, (255, 176, 84))
        a.wash(1.4, 0.75, 23.6, 4.1, 0.80, 0.25)
    else:
        a.fade(1.4, 0.75, 23.6, 4.1, 0.62, 0.10)
    a.roof([(0.5, 3.6), (24.5, 3.6), (23.3, 4.6), (1.7, 4.6)], (84, 112, 96), 4, 3)          # veranda
    a.rect(0.5, 3.42, 24.5, 3.64, WHITE)
    a.roof([(1.2, 4.6), (23.8, 4.6), (20.6, 8.2), (4.4, 8.2)], TERRA, 13, 5)
    a.rect(4.3, 8.15, 20.7, 8.35, TERRA, 0.72)
    # centre gable with the clock
    a.poly([(9.3, 4.6), (15.7, 4.6), (12.5, 8.7)], WHITE)
    for i in range(16):
        y = 4.6 + i * 0.25
        q = 3.2 * (1 - (y - 4.6) / 4.1)
        a.line(12.5 - q, y, 12.5 + q, y, 0.05, WHITE, 0.84)
    a.line(9.0, 4.45, 12.5, 8.95, 0.26, GREENP)
    a.line(16.0, 4.45, 12.5, 8.95, 0.26, GREENP, 0.8)
    clock(a, 12.5, 6.15, 0.82, lit)
    a.line(12.5, 8.9, 12.5, 11.3, 0.09, (230, 230, 226))
    a.poly([(12.55, 11.2), (14.6, 10.95), (14.5, 10.3), (12.55, 10.2)], (215, 255, 103))
    a.poly([(12.55, 10.85), (14.55, 10.72), (14.52, 10.5), (12.55, 10.55)], (27, 87, 230))
    for x in np.arange(1.0, 24.3, 2.3):                      # posts and rail
        a.rect(x, 0.75, x + 0.16, 3.5, WHITE)
        a.rect(x + 0.11, 0.75, x + 0.16, 3.5, WHITE, 0.72)
    for x0, x1 in ((1.0, 10.4), (14.6, 24.1)):
        a.rect(x0, 1.62, x1, 1.74, WHITE)
        for x in np.arange(x0 + 0.2, x1, 0.26):
            a.rect(x, 0.8, x + 0.08, 1.62, WHITE, 0.92)
    if lit:
        for x in np.arange(2.2, 23.5, 2.3):
            a.lamp(x, 3.24, 0.15)
    return a.done(1, 0.05, dim=NEAR)


def church(lit):
    a = Art(27, 34, 13)
    a.stones(8.6, 0, 26.4, 6.6, STONE, 3)                    # nave
    for i in range(5):
        a.window(10.6 + i * 3.1, 1.8, 1.2, 3.4, (204, 196, 178), lit, (2, 1), True)
        a.rect(12.35 + i * 3.1, 0, 12.85 + i * 3.1, 5.4, STONE, 0.78)
    a.roof([(8.2, 6.5), (26.8, 6.5), (26.2, 11.6), (8.6, 11.6)], SLATE, 14, 4)
    a.stones(1.2, 0, 9.4, 17.4, STONE, 6, vary=0.10)         # tower
    a.fade(6.6, 0, 9.4, 17.4, 0.26, 0.26)
    a.window(4.4, 11.6, 1.8, 3.6, (204, 196, 178), lit, (2, 1), True)
    a.disc(5.35, 2.5, 0.98, (204, 196, 178))
    a.disc(5.35, 2.5, 0.85, (104, 72, 48))
    a.door(4.5, 0, 1.7, 2.5, (104, 72, 48), (204, 196, 178))
    clock(a, 5.3, 9.4, 1.05, lit)
    a.rect(0.8, 17.2, 9.8, 17.8, STONE, 1.10)
    for i in range(6):
        a.rect(0.9 + i * 1.62, 17.8, 1.8 + i * 1.62, 18.8, STONE, 1.02)
    a.poly([(1.9, 17.9), (5.3, 32.4), (5.3, 17.9)], SLATE, 1.20)
    a.poly([(8.7, 17.9), (5.3, 32.4), (5.3, 17.9)], SLATE, 0.78)
    a.line(5.3, 32, 5.3, 33.9, 0.14, (214, 190, 110))
    a.line(4.8, 33.2, 5.8, 33.2, 0.14, (214, 190, 110))
    if lit:                                                   # lit from below
        a.wash(1.2, 0, 9.4, 17.4, 0.10, 0.62)
        a.wash(8.6, 0, 26.4, 6.6, 0.0, 0.40)
    return a.done(5, 0.12)


def windmill(lit):
    a = Art(20, 22, 22)
    a.poly([(6.2, 0), (13.8, 0), (12.2, 12.6), (7.8, 12.6)], WHITE)
    for i in range(22):                                       # rounded by shading
        t = (i + 0.5) / 22
        f = 0.62 + 0.46 * np.sin(np.pi * (0.16 + 0.70 * (1 - t))) ** 1.0
        x0, x1 = 6.2 + 7.6 * i / 22, 6.2 + 7.6 * (i + 1) / 22
        X0, X1 = 7.8 + 4.4 * i / 22, 7.8 + 4.4 * (i + 1) / 22
        a.poly([(x0, 0), (x1 + .03, 0), (X1 + .03, 12.6), (X0, 12.6)], WHITE, f)
    a.door(9.3, 0, 1.5, 2.6, (52, 96, 80))
    for y in (4.4, 7.2, 10):
        a.window(9.6, y, 0.9, 1.1, (96, 62, 40), lit)
    a.poly([(7.4, 12.5), (12.6, 12.5), (12.0, 14.6), (10, 15.4), (8.0, 14.6)], (92, 72, 58))
    a.poly([(10, 12.5), (12.6, 12.5), (12.0, 14.6), (10, 15.4)], (92, 72, 58), 0.72)
    cx, cy = 10.0, 13.4
    for i in range(4):
        t = 0.42 + i * np.pi / 2
        ux, uy, vx, vy = np.sin(t), np.cos(t), np.cos(t), -np.sin(t)
        a.line(cx, cy, cx + ux * 8.4, cy + uy * 8.4, 0.24, (104, 80, 58))
        for j in range(13):
            r = 1.7 + j * 0.54
            a.line(cx + ux * r, cy + uy * r, cx + ux * r + vx * 1.7, cy + uy * r + vy * 1.7, 0.09, (226, 220, 204))
        for q in (0.0, 0.85, 1.7):
            a.line(cx + ux * 1.7 + vx * q, cy + uy * 1.7 + vy * q, cx + ux * 8.2 + vx * q, cy + uy * 8.2 + vy * q, 0.09, (226, 220, 204))
    a.disc(cx, cy, 0.5, (60, 48, 40))
    if lit:
        a.wash(6.2, 0, 13.8, 12.6, 0.12, 0.70)
        a.wash(0, 5, 20, 22, 0.0, 0.18)
    return a.done(9, 0.06)


def barn(lit):
    a = Art(26, 11, 24)
    wood = (126, 62, 46)
    a.boards(2, 0, 24, 5.4, wood, 0.34)
    for x in np.arange(2, 24, 0.5):
        a.line(x, 0, x, 5.4, 0.04, wood, 0.72)
    a.rect(9.6, 0, 16.4, 4.6, (255, 190, 100) if lit else (58, 38, 32))
    if lit:                                                   # one door stands open
        a.shine(9.6, 0, 16.4, 4.5)
        for x, h in ((13.6, 1.3), (15.0, 1.3), (14.3, 2.5)):
            a.rect(x, h - 1.2, x + 1.3, h, (150, 96, 40))
    for x0 in (9.8,) if lit else (9.8, 13.1):
        a.rect(x0, 0.1, x0 + 3.1, 4.4, wood, 0.86)
        a.line(x0, 0.2, x0 + 3.1, 4.3, 0.2, (232, 226, 212))
        a.line(x0, 4.3, x0 + 3.1, 0.2, 0.2, (232, 226, 212))
        a.line(x0, 4.3, x0 + 3.1, 4.3, 0.2, (232, 226, 212))
    for x in (4.2, 19.6):
        a.window(x, 2.2, 1.7, 1.5, (232, 226, 212), lit)
    a.fade(2, 3.6, 24, 5.4, 0.42, 0.0)
    a.roof([(1.2, 5.1), (24.8, 5.1), (23.4, 9.6), (2.6, 9.6)], (126, 118, 112), 12, 8)
    a.rect(2.5, 9.5, 23.5, 9.8, (126, 118, 112), 0.7)
    a.rect(6.6, 9.6, 7.9, 10.6, wood, 0.9)
    a.poly([(6.3, 10.5), (8.2, 10.5), (7.25, 11)], (126, 118, 112))
    if lit:
        a.glow.paste(0, tuple(int(v) for v in a.P(9.6, 4.6) + a.P(13.0, 0)))      # the closed door hides the light
        a.lamp(12.95, 4.95, 0.20)
    return a.done(11, 0.14)


def cottage(kind, lit):
    if kind == 0:                                             # thatch and white walls
        a = Art(16, 9.6, 26)
        a.rect(1.4, 0, 14.6, 4.4, (236, 226, 204))
        for x in (1.4, 5.0, 8.4, 11.6, 14.3):
            a.rect(x, 0, x + 0.28, 4.4, (74, 56, 44))
        a.rect(1.4, 2.35, 14.6, 2.6, (74, 56, 44))
        for x in (2.6, 9.3, 12.2):
            a.window(x, 0.9, 1.4, 1.1, WHITE, lit and x != 9.3)
        for x in (2.6, 6.2, 9.3, 12.2):
            a.window(x, 2.9, 1.2, 0.9, WHITE, lit and x in (6.2, 12.2))
        a.door(6.2, 0, 1.2, 2.2, (60, 92, 74))
        a.fade(1.4, 3.0, 14.6, 4.4, 0.45, 0.0)
        a.roof([(0.5, 3.9), (15.5, 3.9), (13.6, 8.3), (2.4, 8.3)], (172, 142, 92), 9, 2)
        a.rect(2.2, 8.1, 13.8, 8.5, (172, 142, 92), 0.80)
        a.stones(11.2, 7.6, 12.5, 9.5, BRICK, 3, 0.4, 0.2)
        if lit:
            a.lamp(5.7, 2.2, 0.15)
        return a.done(13, 0.16)
    a = Art(13, 11, 26)
    a.stones(1, 0, 12, 5.8, BRICK, 4, 0.36, 0.18)
    for x in (2.1, 8.9):
        a.window(x, 0.9, 1.7, 1.6, WHITE, lit)
    for x in (2.1, 5.6, 8.9):
        a.window(x, 3.6, 1.6, 1.4, WHITE, lit and x > 8)
    a.door(5.6, 0, 1.4, 2.4, (40, 62, 104))
    a.rect(5.1, 2.6, 7.5, 2.85, WHITE)
    a.fade(1, 4.8, 12, 5.8, 0.40, 0.0)
    a.roof([(0.5, 5.7), (12.5, 5.7), (11.6, 9.3), (1.4, 9.3)], SLATE, 11, 6)
    for x in (1.5, 10.2):
        a.stones(x, 8.6, x + 1.3, 10.8, BRICK, 7, 0.36, 0.18)
        a.rect(x - 0.1, 10.7, x + 1.4, 10.95, BRICK, 0.75)
    return a.done(15, 0.12)


def marquee(lit):
    a = Art(15, 7.4, 26)
    n = 15
    for i in range(n):
        x0, x1 = 0.7 + 13.6 * i / n, 0.7 + 13.6 * (i + 1) / n
        t0, t1 = 3.6 + 7.8 * i / n, 3.6 + 7.8 * (i + 1) / n
        col = (240, 238, 228) if i % 2 else (52, 128, 92)
        f = 1.06 - 0.34 * i / n
        a.poly([(x0, 0), (x1, 0), (x1, 2.6), (x0, 2.6)], col, f * 0.90)
        a.poly([(x0, 2.6), (x1, 2.6), (t1, 5.4), (t0, 5.4)], col, f)
        a.disc((x0 + x1) / 2, 2.6, 13.6 / n / 2, col, f * 0.96)
    a.poly([(6.2, 0), (8.8, 0), (8.0, 2.4), (7.0, 2.4)], (46, 52, 50))
    for x in (3.7, 11.3):
        a.line(x, 5.3, x, 7.3, 0.08, (220, 220, 214))
        a.poly([(x, 7.2), (x + 1.3, 6.9), (x, 6.5)], (255, 122, 89) if x < 5 else (27, 87, 230))
    if lit:                                                   # glowing like a lantern
        a.fade(0.7, 0, 14.3, 5.4, 0.10, 0.34, (255, 190, 100))
        a.wash(0.7, 0, 14.3, 5.4, 0.45, 0.95)
    return a.done(17, 0.05, dim=NEAR)


def fence():
    a = Art(4, 1.06, 60)
    for y in (0.28, 0.72):
        a.rect(0, y, 4, y + 0.10, WHITE, 0.82)
    for i in range(20):
        x = 0.05 + i * 0.2
        a.poly([(x, 0), (x + 0.11, 0), (x + 0.11, 0.93), (x + 0.055, 1.03), (x, 0.93)], WHITE, 1.0)
        a.rect(x + 0.08, 0, x + 0.11, 0.92, WHITE, 0.78)
    return a.done(19, 0.04)


def sightscreen():
    a = Art(13, 6.6, 18)
    a.boards(0.2, 0.7, 12.8, 6.5, (246, 246, 240), 0.40)
    for x in (0.2, 6.4, 12.6):
        a.rect(x, 0.2, x + 0.2, 6.5, (214, 214, 208))
    for x in (1.6, 6.5, 11.4):
        a.disc(x, 0.32, 0.32, (62, 62, 60))
        a.disc(x, 0.32, 0.14, (180, 180, 176))
    return a.done(21, 0.03)


def scorehut(lit):
    a = Art(12, 9, 24)
    a.boards(0.6, 0, 11.4, 6.9, GREENP, 0.28)
    a.rect(1.0, 1.5, 11.0, 6.5, WHITE)
    a.rect(1.2, 1.7, 10.8, 6.3, (22, 26, 26))
    a.roof([(0.1, 6.8), (11.9, 6.8), (10.8, 8.7), (1.2, 8.7)], TERRA, 7, 9)
    if lit:
        for x in (2.5, 6, 9.5):
            a.lamp(x, 6.72, 0.18)
    return a.done(23, 0.06, dim=NEAR)


def bunting(lit):
    a = Art(12, 1.5, 26)
    cols = [(255, 122, 89), (215, 255, 103), (27, 87, 230), (246, 248, 238), (255, 201, 60)]
    n = 16
    for i in range(n):
        x0, x1 = 12 * i / n, 12 * (i + 1) / n
        sag = lambda x: 1.42 - 0.62 * (1 - ((x - 6) / 6) ** 2)
        a.line(x0, sag(x0), x1, sag(x1), 0.045, (240, 240, 232))
        a.poly([(x0 + 0.08, sag(x0) - 0.02), (x1 - 0.08, sag(x1) - 0.02), ((x0 + x1) / 2, sag((x0 + x1) / 2) - 0.72)], cols[i % 5], 1.0 if i % 2 else 0.9)
        if lit:                                               # a bulb between the flags
            a.lamp(x0 if i else 0.09, sag(x0) - 0.04, 0.085)
    return a.done(25, 0.03, dim=NEAR)


def village(lit=False):
    s = Sheet("village_lit" if lit else "village")
    s.put("pavilion", pavilion(lit), 25, 11.4)
    s.put("church", church(lit), 27, 34)
    s.put("windmill", windmill(lit), 20, 22)
    s.put("marquee", marquee(lit), 15, 7.4)
    s.shelf()
    s.put("barn", barn(lit), 26, 11)
    s.put("cottage0", cottage(0, lit), 16, 9.6)
    s.put("cottage1", cottage(1, lit), 13, 11)
    s.put("scorehut", scorehut(lit), 12, 9)
    s.put("sightscreen", sightscreen(), 13, 6.6)
    s.shelf()
    s.put("fence", fence(), 4, 1.06)
    s.put("bunting", bunting(lit), 12, 1.5)
    s.save()


def village_lit():
    village(True)


def terraces(lit):
    """A street of houses, 110 m long, that repeats."""
    a = Art(110, 16, 2048 / 110.0, 3)
    rng = np.random.default_rng(31)
    walls = [(166, 92, 68), (188, 120, 88), (214, 196, 164), (150, 84, 66), (196, 178, 150), (172, 104, 76)]
    n = 17
    for i in range(n):
        x0, x1 = 110 * i / n, 110 * (i + 1) / n
        w, hgt = x1 - x0, rng.choice([6.2, 6.8, 9.2, 6.5])
        col = walls[rng.integers(len(walls))]
        if col[2] < 100:
            a.stones(x0, 0, x1, hgt, col, i, 0.5, 0.26, 0.08)
        else:
            a.rect(x0, 0, x1, hgt, col)
        for fl in range(int(hgt / 3)):
            for j in range(2):
                on = lit and rng.random() < 0.55
                a.window(x0 + w * (0.16 + 0.42 * j), 0.9 + fl * 3.0, 1.25, 1.55 if fl == 0 else 1.4, WHITE, on)
        door = [(150, 40, 40), (36, 62, 110), (40, 90, 66), (60, 56, 60)][rng.integers(4)]
        a.door(x0 + w * 0.42, 0, 0.95, 2.1, door)
        a.fade(x0, hgt - 1.0, x1, hgt, 0.32, 0)
        a.roof([(x0 - 0.1, hgt), (x1 + 0.1, hgt), (x1 + 0.1, hgt + 3.0), (x0 - 0.1, hgt + 3.0)], [SLATE, (120, 84, 70), (104, 104, 108)][rng.integers(3)], 7, i, rng.uniform(0.92, 1.1))
        a.stones(x1 - 1.0, hgt + 2.2, x1 + 0.1, hgt + 4.7, BRICK, i, 0.4, 0.22)
        for k in range(3):
            a.rect(x1 - 0.92 + k * 0.32, hgt + 4.6, x1 - 0.70 + k * 0.32, hgt + 5.2, (190, 120, 84))
        a.rect(x0 - 0.04, 0, x0 + 0.04, hgt, (50, 44, 40))
    return a.done(33, 0.10)


def station(lit):
    a = Art(38, 15, 19)
    cream = (226, 214, 184)
    a.stones(2, 0, 36, 7.2, BRICK, 5, 0.5, 0.24, 0.08)
    for i in range(9):
        x = 3.1 + i * 3.6
        if i != 4:
            a.window(x + 0.4, 1.1, 1.9, 3.4, cream, lit, (3, 3), True)
        a.rect(x - 0.5, 0, x - 0.1, 7.2, cream, 0.92)
    a.rect(2, 5.3, 36, 5.7, cream)
    a.rect(1.6, 7.0, 36.4, 7.6, cream)
    a.roof([(1.4, 7.6), (36.6, 7.6), (34, 10.8), (4, 10.8)], SLATE, 9, 3)
    a.stones(15.6, 0, 22.4, 10.2, BRICK, 6, 0.5, 0.24, 0.08)
    a.poly([(15.0, 10.1), (23.0, 10.1), (19, 13.8)], cream)
    a.poly([(15.9, 10.4), (22.1, 10.4), (19, 13.2)], BRICK, 1.05)
    clock(a, 19, 8.2, 1.35, lit)
    a.disc(19, 3.6, 2.0, cream)
    a.rect(17, 0, 21, 3.6, cream)
    a.disc(19, 3.6, 1.7, (255, 214, 130) if lit else (62, 74, 84))
    a.rect(17.3, 0, 20.7, 3.6, (255, 214, 130) if lit else (52, 60, 66))
    if lit:
        a.shine(17.3, 0, 20.7, 4.6)
    a.rect(18.9, 0, 19.1, 5.2, cream)
    a.poly([(6, 4.2), (15.4, 4.2), (15.4, 5.0), (6, 4.8)], (60, 96, 84))
    a.poly([(22.6, 4.2), (32, 4.2), (32, 4.8), (22.6, 5.0)], (60, 96, 84))
    for x in np.arange(6.2, 32, 3.1):
        if not 15 < x < 22:
            a.rect(x, 0, x + 0.16, 4.3, (60, 96, 84), 0.8)
    a.rect(4.5, 9.6, 5.9, 12.6, BRICK)
    a.rect(32.0, 9.6, 33.4, 12.6, BRICK)
    return a.done(35, 0.08)


def viaduct(lit):
    a = Art(66, 17, 14)
    for i in range(7):
        x = i * 9.5
        a.stones(x - 1.0, 0, x + 1.0, 9.6, (150, 100, 80), i, 0.7, 0.36, 0.10)
    a.stones(0, 7.4, 66, 11.2, (150, 100, 80), 9, 0.7, 0.36, 0.10)
    for i in range(7):                                        # cut the arches
        x = i * 9.5 + 4.75
        p0, p1 = a.P(x - 3.7, 7.0 + 2.0), a.P(x + 3.7, 5.2)
        a.d.pieslice((p0[0], a.P(0, 7.4 + 1.9)[1], p1[0], a.P(0, 7.4 - 5.5)[1]), 180, 360, fill=(0, 0, 0, 0))
        q0, q1 = a.P(x - 3.7, 5.7), a.P(x + 3.7, 0)
        a.d.rectangle((q0[0], q0[1], q1[0], q1[1]), fill=(0, 0, 0, 0))
    a.rect(0, 10.9, 66, 11.5, (172, 126, 102))
    # a steam engine and three coaches
    e = 6.0
    a.rect(e, 12.0, e + 6.4, 14.0, (34, 84, 62))
    a.rect(e + 6.0, 12.0, e + 8.6, 15.0, (34, 84, 62), 0.9)
    a.window(e + 6.6, 13.5, 1.2, 1.0, (30, 60, 48), lit)
    a.rect(e + 0.8, 14.0, e + 1.5, 15.6, (30, 30, 32))
    a.disc(e + 3.6, 14.1, 0.5, (200, 160, 80))
    for k in range(5):
        a.disc(e + 0.8 + k * 1.6, 12.0, 0.55, (24, 24, 26))
    for c in range(3):
        x = e + 9.2 + c * 13.2
        a.rect(x, 12.1, x + 12.6, 14.9, (140, 38, 40))
        a.rect(x, 13.3, x + 12.6, 14.4, (232, 216, 178))
        for w in range(8):
            a.window(x + 0.5 + w * 1.52, 13.45, 1.0, 0.8, (90, 40, 38), lit, (1, 1))
        a.rect(x - 0.1, 14.9, x + 12.7, 15.2, (72, 74, 78))
        for w in (1.4, 2.8, 9.8, 11.2):
            a.disc(x + w, 11.95, 0.45, (24, 24, 26))
    return a.done(37, 0.10)


def lighthouse(lit):
    a = Art(10, 31, 15)
    for i in range(20):
        t = (i + 0.5) / 20
        f = 0.60 + 0.48 * np.sin(np.pi * (0.16 + 0.70 * (1 - t)))
        x0, x1 = 2.2 + 5.6 * i / 20, 2.2 + 5.6 * (i + 1) / 20
        X0, X1 = 3.4 + 3.2 * i / 20, 3.4 + 3.2 * (i + 1) / 20
        for b in range(6):
            y0, y1 = b * 4.0, (b + 1) * 4.0
            q0, q1 = y0 / 24, y1 / 24
            a.poly([(x0 + (X0 - x0) * q0, y0), (x1 + (X1 - x1) * q0 + .02, y0), (x1 + (X1 - x1) * q1 + .02, y1), (x0 + (X0 - x0) * q1, y1)], (204, 52, 44) if b % 2 else WHITE, f)
    a.rect(2.6, 24, 7.4, 24.5, (60, 64, 68))
    a.rect(3.6, 24.5, 6.4, 27.2, (255, 236, 170) if lit else (170, 200, 214))
    if lit:
        a.shine(3.6, 24.5, 6.4, 27.2)
    for x in (3.6, 4.5, 5.4, 6.25):
        a.rect(x, 24.5, x + 0.15, 27.2, (60, 64, 68))
    a.poly([(3.2, 27.2), (6.8, 27.2), (5, 29.8)], (180, 44, 40))
    a.line(5, 29.7, 5, 30.9, 0.12, (60, 64, 68))
    a.door(4.2, 0, 1.5, 2.6, (40, 62, 92))
    return a.done(39, 0.05)


def warehouses(lit):
    a = Art(64, 15, 14)
    rng = np.random.default_rng(12)
    cols = [(176, 72, 58), (212, 162, 78), (92, 128, 134), (194, 108, 74), (222, 208, 176), (120, 92, 84), (170, 66, 60)]
    x = 0.0
    for i, w in enumerate((9, 8, 10, 8.5, 9, 10, 9.5)):
        h, c = rng.uniform(7.0, 9.0), cols[i]
        a.boards(x, 0, x + w, h, c, 0.34)
        a.poly([(x, h - 0.05), (x + w, h - 0.05), (x + w / 2, h + 4.4)], c, 0.96)
        a.line(x - 0.2, h - 0.2, x + w / 2, h + 4.6, 0.36, (74, 70, 70))
        a.line(x + w + 0.2, h - 0.2, x + w / 2, h + 4.6, 0.36, (74, 70, 70), 0.8)
        for fl in range(3):
            for j in range(3):
                a.window(x + w * (0.13 + 0.29 * j), 0.9 + fl * 2.5 if fl or j != 1 else 0.9, 1.3, 1.5, WHITE, lit and rng.random() < 0.6)
        a.window(x + w / 2 - 0.6, h + 0.7, 1.2, 1.5, WHITE, lit)
        x += w
    return a.done(41, 0.12)


def boat(seed, lit):
    a = Art(11, 14, 14)
    sail = [(244, 240, 226), (206, 74, 58)][seed]
    a.poly([(1.0, 1.6), (10.4, 1.6), (9.4, 0), (2.0, 0)], [(36, 62, 104), (240, 238, 230)][seed])
    a.rect(1.0, 1.5, 10.4, 1.75, WHITE)
    a.line(5.4, 1.6, 5.4, 13.6, 0.14, (120, 92, 66))
    a.poly([(5.6, 2.5), (9.8, 2.7), (5.6, 13.0)], sail)
    a.poly([(5.2, 2.6), (1.4, 2.4), (5.2, 11.6)], sail, 0.90)
    if lit:                                                   # riding lights
        a.lamp(5.4, 13.6, 0.24)
        a.lamp(9.4, 2.2, 0.20)
        a.wash(1.4, 1.6, 9.8, 6.0, 0.0, 0.34)
    return a.done(43 + seed, 0.06)


def clocktower(lit):
    a = Art(12, 36, 14)
    st = (196, 176, 142)
    a.stones(2.2, 0, 9.8, 24, st, 3, 0.8, 0.42, 0.07)
    a.fade(7.4, 0, 9.8, 24, 0.24, 0.24)
    for x in (2.0, 9.0):
        a.rect(x, 0, x + 1.0, 24.4, st, 1.06)
    for y in (6, 11, 15.4):
        a.window(5.3, y, 1.4, 2.8, st, lit, (2, 1), True)
    a.door(5.1, 0, 1.8, 3.2, (70, 48, 40), st)
    a.rect(1.6, 17.8, 10.4, 18.4, st, 1.12)
    clock(a, 6, 21.4, 2.35, lit)
    a.rect(1.4, 24.2, 10.6, 25.0, st, 1.14)
    for x in (1.6, 9.4):
        a.poly([(x, 25), (x + 1, 25), (x + 0.5, 28)], st, 1.0)
    a.rect(3.2, 25, 8.8, 28.2, st, 0.96)
    for x in (3.9, 6.6):
        a.window(x, 25.4, 1.5, 2.0, st, lit, (1, 1), True)
    a.poly([(2.8, 28.2), (6, 34.6), (6, 28.2)], (92, 122, 112), 1.1)
    a.poly([(9.2, 28.2), (6, 34.6), (6, 28.2)], (92, 122, 112), 0.76)
    a.line(6, 34.4, 6, 35.8, 0.14, (224, 196, 110))
    return a.done(45, 0.07)


def town(lit=False):
    s = Sheet("town_lit" if lit else "town")
    s.strip("terraces", terraces(lit), 110, 16)
    s.put("viaduct", viaduct(lit), 66, 17)
    s.put("station", station(lit), 38, 15)
    s.put("lighthouse", lighthouse(lit), 10, 31)
    s.put("clocktower", clocktower(lit), 12, 36)
    s.shelf()
    s.put("warehouses", warehouses(lit), 64, 15)
    s.put("boat0", boat(0, lit), 11, 14)
    s.put("boat1", boat(1, lit), 11, 14)
    s.save()


def town_lit():
    town(True)


def skyline(lit, day=False):
    """Towers on the horizon, 300 m of them, that repeat."""
    W, H = 2048, 330
    rng = np.random.default_rng(77)
    a = np.zeros((H, W, 4))
    for layer in range(3):
        depth = 1 - layer / 2.0                               # far ones first
        x = -30
        while x < W:
            w = int(rng.uniform(26, 74) * (0.8 + 0.25 * layer))
            h = int(H * rng.uniform(0.22, 0.60) * (1.05 - 0.22 * layer))
            if rng.random() < 0.13 and layer < 2:
                h = int(H * rng.uniform(0.70, 0.97))
                w = int(w * 0.75)
            glass = rng.random() < 0.5
            base = np.array([104, 124, 146.0]) if glass else np.array([150, 142, 134.0]) * rng.uniform(0.85, 1.1)
            if lit:
                base = base * 0.24 + np.array([8, 12, 26])
            if day:
                base = np.array([92, 128, 164.0]) if glass else np.array([176, 172, 164.0]) * rng.uniform(0.85, 1.1)
            hz = np.array([56, 60, 92.0]) if lit else np.array([188, 208, 226.0]) if day else np.array([226, 190, 160.0])
            b = np.zeros((h, w, 4))
            b[..., 3] = 255
            side = max(3, int(w * 0.28))
            b[:, :, :3] = base
            b[:, w - side:, :3] *= 0.72
            cw, ch = (5, 7) if not glass else (4, 5)
            for yy in range(4, h - 6, ch):
                for xx in range(2, w - 3, cw):
                    on = rng.random()
                    if lit:
                        c = np.array([255, 214, 140.0]) * rng.uniform(0.55, 1.0) if on < 0.36 else np.array([200, 226, 255.0]) * 0.8 if on < 0.42 else base * 0.7
                    else:
                        c = base * (0.80 if on < 0.6 else 0.66) + ((np.array([90, 100, 106.0]) if day else np.array([255, 196, 120.0]) * 0.55) if on > 0.90 and xx < w - side else 0)
                    b[yy:yy + ch - 3, xx:xx + cw - 2, :3] = c
            top = rng.integers(4)
            b[:2, :, :3] = base * 1.25
            k = 0.62 * depth * (0.75 if lit else 1)
            b[..., :3] = b[..., :3] * (1 - k) + hz * k
            over(a, b, x, H, None, True)
            if top == 0:                                       # spires, masts and set-backs
                over(a, b[-min(h, 26):, int(w * 0.25):int(w * 0.75)], x + int(w * 0.25), H - h, None, True)
            elif top == 1:
                m = np.zeros((34, 3, 4))
                m[..., :3] = b[4, 1, :3] * 0.9
                m[..., 3] = 255
                over(a, m, x + w // 2, H - h, None, True)
                if lit:
                    r = np.zeros((4, 4, 4))
                    r[:] = (255, 60, 50, 255)
                    over(a, r, x + w // 2 - 1, H - h - 32, None, True)
            x += w + int(rng.uniform(-6, 16))
    return a


def bridge(lit):
    a = Art(190, 52, 6.6)
    steel = (150, 166, 172) if not lit else (84, 98, 122)
    deck = 13.0
    a.rect(0, deck, 190, deck + 2.0, steel, 0.8)
    a.rect(0, deck + 2.0, 190, deck + 2.6, steel, 1.1)
    for tx in (52, 138):
        for q in (-3.4, 2.2):
            a.rect(tx + q, 0, tx + q + 1.9, 48, steel, 1.0 if q < 0 else 0.8)
        for y in (20, 29, 38, 46):
            a.rect(tx - 3.4, y, tx + 4.1, y + 1.6, steel, 0.92)
        a.rect(tx - 5, 0, tx + 6, 6, (150, 146, 140), 0.5 if lit else 0.9)
    def cable(x):
        if x < 52:
            return 48 - (48 - deck - 2) * ((52 - x) / 52) ** 0.9
        if x > 138:
            return 48 - (48 - deck - 2) * ((x - 138) / 52) ** 0.9
        return deck + 4 + (48 - deck - 4) * ((x - 95) / 43) ** 2
    xs = np.arange(0, 190.5, 1.0)
    for x0, x1 in zip(xs[:-1], xs[1:]):
        a.line(x0, cable(x0), x1, cable(x1), 0.75, steel, 1.05)
    for x in np.arange(2, 190, 4.0):
        a.line(x, deck + 2, x, cable(x), 0.26, steel, 0.95)
        if lit:
            a.disc(x, cable(x) + 0.3, 0.55, (255, 226, 160))
            a.disc(x, deck + 2.9, 0.42, (255, 226, 160))
    return a.done(47, 0.06)


def fort(lit):
    a = Art(150, 27, 8)
    st = (188, 152, 116) if not lit else (222, 158, 98)
    def wall(x0, x1, h, f=1.0, seed=0):
        a.stones(x0, 0, x1, h, st, seed, 1.5, 0.8, 0.09)
        x = x0
        while x < x1 - 0.5:
            a.stones(x, h, min(x1, x + 1.4), h + 1.6, st, seed + 5, 1.5, 0.8, 0.09)
            x += 2.4
        if lit:                                                # washed with light from below
            a.fade(x0, 0, x1, h + 1.6, 0.66, 0.0)
        else:
            a.fade(x0, 0, x1, h * 0.35, 0.0, 0.22)
    wall(0, 150, 11, 1, 3)
    for x, h, w in ((8, 17, 11), (44, 15, 9), (97, 15, 9), (131, 17, 11)):
        wall(x, x + w, h, 1, int(x))
        for k in range(3):
            a.rect(x + w * (0.2 + 0.27 * k), h - 5, x + w * (0.2 + 0.27 * k) + 0.7, h - 2.4, (52, 42, 40))
    wall(64, 86, 20, 1, 40)
    a.disc(75, 7.4, 4.4, (72, 52, 44))
    a.rect(70.6, 0, 79.4, 7.4, (72, 52, 44))
    for x in (66.5, 82.3):
        a.disc(x + 0.6, 15.0, 1.1, (52, 42, 40))
        a.rect(x - 0.5, 12.4, x + 1.7, 15.0, (52, 42, 40))
    a.line(75, 21, 75, 26.6, 0.24, (90, 80, 72))
    a.poly([(75.1, 26.5), (80.6, 25.7), (75.1, 24.3)], (255, 122, 89))
    return a.done(49, 0.10)


def city(lit=False, day=False):
    s = Sheet("city_lit" if lit else "city_day" if day else "city")
    s.strip("skyline", skyline(lit, day), 300, 48)
    s.put("bridge", bridge(lit), 190, 52)
    s.shelf()
    s.put("fort", fort(lit), 150, 27)
    s.save()


def city_lit():
    city(True)


def city_day():
    city(False, True)


# ------------------------------------------------------------------ a village outfield
def ground_green(size=2048, half=78.0):
    """Turf cut by a small mower: no painted words and no concrete, clover and worn patches instead."""
    c = (np.arange(size) + 0.5) / size * 2 * half - half
    X, Z = np.meshgrid(c, c)
    R = np.hypot(X, Z)
    wob = 0.35 * (fbm(size, size, 5, 3, 71) - 0.5) * 2
    f = ((X + wob + 200) / 3.4) % 2
    s = ss(0.86, 1.0, f) - ss(1.86, 2.0, f)
    n1, n2, n3 = fbm(size, size, 6, 6, 3), fbm(size, size, 60, 4, 4), fbm(size, size, 14, 5, 73)
    g = np.array([52, 106, 42.0]) + np.array([24, 34, 12.0]) * (0.14 + 0.62 * s)[..., None]
    g *= (0.88 + 0.22 * n1 + 0.14 * (n2 - 0.5))[..., None]
    g += np.array([30, 16, -4]) * np.clip(n3 - 0.52, 0, 1)[..., None] * 2.2          # drier patches
    sq = ss(14.0, 12.2, np.abs(Z)) * ss(12.5, 10.8, np.abs(X))
    g = g * (1 - 0.42 * sq[..., None]) + np.array([112, 136, 70.0]) * (0.92 + 0.16 * n2[..., None]) * 0.42 * sq[..., None]
    for cx, cz, rx, rz, k in ((0.9, -14.5, 0.9, 6.5, 0.46), (0.3, 12.4, 1.6, 1.3, 0.38), (-0.9, 14.5, 0.9, 5.0, 0.24)):
        d = np.exp(-(((X - cx) / rx) ** 2 + ((Z - cz) / rz) ** 2) * 1.4) * (0.55 + 0.9 * n2)
        k = np.clip(d * k, 0, 0.6)[..., None]
        g = g * (1 - k) + np.array([150, 130, 86.0]) * k
    # clover and daisies towards the edge, where nobody has mown for a week
    rng = np.random.default_rng(74)
    fl = np.zeros((size, size))
    m = rng.integers(0, size, (26000, 2))
    keep = (R[m[:, 0], m[:, 1]] > 34) & (n3[m[:, 0], m[:, 1]] > 0.50)
    fl[m[keep, 0], m[keep, 1]] = rng.uniform(0.4, 1.0, keep.sum())
    fl = np.clip(gaussian_filter(fl, 0.55) * 1.9, 0, 0.75)[..., None]
    g = g * (1 - fl) + np.array([226, 230, 206.0]) * fl
    # the inner ring, in small white discs
    zz = np.abs(Z) - 10.06
    inner = np.where(np.abs(Z) < 10.06, np.abs(X), np.hypot(X, zz))
    arc = np.where(np.abs(Z) < 10.06, Z, np.sign(Z) * (10.06 + np.arctan2(np.maximum(zz, 0), np.abs(X)) * 27.43))
    k = gaussian_filter(((np.abs(inner - 27.43) < 0.15) & ((arc / 4.57) % 1 < 0.10)).astype(float), 0.7)[..., None] * 0.9
    g = g * (1 - k) + 236 * k
    rough = ss(66.2, 68.0, R)[..., None]                      # longer grass beyond the rope
    g = g * (1 - rough) + (g * 0.55 + np.array([70, 96, 34.0]) * (0.55 + 0.9 * n2[..., None]) * 0.62) * rough
    save(g, "ground_green.jpg")


def main(only):
    os.makedirs(OUT, exist_ok=True)
    for f in ALL:
        if not only or f.__name__ in only:
            f()


ALL = [trees, ground_green, village, village_lit, town, town_lit, city, city_day, city_lit, sky_day, sky_evening, sky_night]

if __name__ == "__main__":
    main(sys.argv[1:])
