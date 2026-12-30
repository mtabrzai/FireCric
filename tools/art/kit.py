"""Tailors the cricket kit onto the base body: every garment is a mesh with skin
weights, a material and a paint function (shade, trim mask, accent mask)."""
import numpy as np

import geo
import mh
from geo import clip, compact, lap, normals, sd_box, sd_capsule, sd_ellipsoid, smax, smin, smooth, transfer

HEIGHT = 1.83
SHIRT, TROUSERS, SKIN, GEAR, HEAD, SHOE, METAL, HAIR = range(8)


class Part:
    def __init__(self, name, V, F, W, mat, paint, density=1.0, N=None, two_sided=False):
        self.name, self.V, self.F, self.W, self.mat, self.paint = name, V, np.asarray(F, int), W, mat, paint
        self.N = normals(V, self.F) if N is None else N
        self.density = density

    def reduced(self, target):
        if len(self.F) <= target:
            return self
        V, F, W, N = geo.decimate(self.V, self.F, target, self.W, self.N)
        N /= np.maximum(1e-9, np.linalg.norm(N, axis=1, keepdims=True))
        # decimation must not flip the odd sliver
        fn = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]])
        flip = (fn * N[F].mean(1)).sum(1) < 0
        F[flip] = F[flip][:, ::-1]
        return Part(self.name, V, F, W, self.mat, self.paint, self.density, N)


class Body:
    """The morphed body in game space: metres, sole at y = 0, facing -z."""

    def __init__(self, **kw):
        d = mh.load(**kw)
        v = d["v"].copy()
        b = d["body"]
        lo, hi = v[b].min(0)[1], v[b].max(0)[1]
        s = HEIGHT / (hi - lo)
        self.T = lambda p: (np.asarray(p, float) - [0, lo, 0]) * s * [-1, 1, -1]
        self.V = self.T(v)
        self.d = d
        self.J = {k: (self.T(a), self.T(c)) for k, (a, c) in d["bones"].items()}
        W = d["W"].copy()
        bad = W.sum(1) < 0.5
        if bad.any():
            W[bad] = transfer(self.V[b], W[b], self.V[bad])
        self.W = W / W.sum(1, keepdims=True)
        J = self.J
        hip = (J["upperleg01.L"][0] + J["upperleg01.R"][0]) / 2
        self.rest = {"pelvis": hip + [0, 0.03, 0], "spine": J["spine04"][0], "chest": J["spine02"][0],
                     "neck": J["neck01"][0], "head": J["head"][0]}
        for S in "LR":
            self.rest["clavi" + S] = J["clavicle." + S][0]
            self.rest["uarm" + S] = J["upperarm01." + S][0]
            self.rest["farm" + S] = J["lowerarm01." + S][0]
            self.rest["hand" + S] = J["wrist." + S][0]
            self.rest["thigh" + S] = J["upperleg01." + S][0]
            self.rest["shin" + S] = J["lowerleg01." + S][0]
            self.rest["foot" + S] = J["foot." + S][0]
            self.rest["toe" + S] = J["toe2-1." + S][0]
        r = self.rest
        self.shoulderY = r["uarmL"][1]
        self.armpitY = self.shoulderY - 0.115
        self.waistY = r["pelvis"][1] + 0.10
        self.hipY = r["thighL"][1]

    def tris(self, *groups):
        F = []
        for (f, _), g in zip(self.d["faces"], self.d["groups"]):
            if g in groups:
                F.append(f[:3])
                if len(f) == 4:
                    F.append([f[0], f[2], f[3]])
        return np.array(F)

    def sub(self, *groups, V=None):
        F = self.tris(*groups)
        V, F, W = compact(self.V if V is None else V, F, self.W)
        from scipy.sparse import coo_matrix
        from scipy.sparse.csgraph import connected_components
        from scipy.spatial import cKDTree
        pr = cKDTree(V).query_pairs(1.2e-3 if groups[0] == "helper-tights" else 1e-5, output_type="ndarray")
        _, lab = connected_components(coo_matrix((np.ones(len(pr)), (pr[:, 0], pr[:, 1])), (len(V), len(V))), False)
        _, first, inv = np.unique(lab, return_index=True, return_inverse=True)
        F = inv.ravel()[F]
        F = F[(F[:, 0] != F[:, 1]) & (F[:, 1] != F[:, 2]) & (F[:, 0] != F[:, 2])]
        return compact(V[first], F, W[first])

    def w(self, W, *names):
        return sum(W[:, mh.NAMES.index(n)] for n in names)

    def arm(self, P):
        """(side sign, distance along shoulder->elbow, along elbow->wrist) for points."""
        side = np.where(P[:, 0] < 0, -1, 1)
        t = np.zeros(len(P))
        u = np.zeros(len(P))
        for s, S in ((-1, "L"), (1, "R")):
            m = side == s
            a, b, c = self.rest["uarm" + S], self.rest["farm" + S], self.rest["hand" + S]
            t[m] = (P[m] - a) @ (b - a) / ((b - a) @ (b - a))
            u[m] = (P[m] - b) @ (c - b) / ((c - b) @ (c - b))
        return side, t, u

    def leg_axis(self, P):
        """Closest point on the leg's bone line plus an angle (0 = front, + = outside)."""
        out = np.zeros_like(P)
        ang = np.zeros(len(P))
        for s, S in ((-1, "L"), (1, "R")):
            m = (P[:, 0] < 0) == (s < 0)
            a, b, c = self.rest["thigh" + S], self.rest["shin" + S], self.rest["foot" + S]
            y = P[m, 1]
            t1 = np.clip((a[1] - y) / (a[1] - b[1]), 0, 1)
            t2 = np.clip((b[1] - y) / (b[1] - c[1]), 0, 1)
            q = np.where((y > b[1])[:, None], a + (b - a) * t1[:, None], b + (c - b) * t2[:, None])
            q[:, 1] = y
            out[m] = q
            d = P[m] - q
            ang[m] = np.arctan2(d[:, 0] * s, -d[:, 2])
        return out, ang


def ss(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def relief(h, p, k, eps=0.004, light=(0.25, 0.9, 0.35)):
    """Soft top-lit shading of a height field: how folds read on a real shirt."""
    L = np.array(light) / np.linalg.norm(light)
    return np.clip(1 + k * (h(p + L * eps) - h(p - L * eps)) / (2 * eps), 0.74, 1.16)


# =============================================================== garments
def shirt(B, sleeve=0.74, umpire=False):
    V, F, W = B.sub("helper-tights")
    side, t, _ = B.arm(V)
    armw = B.w(W, "uarmL", "uarmR", "farmL", "farmR", "handL", "handR")
    hem = B.hipY - 0.050
    neck = B.rest["neck"][1]
    nz = V[:, 2] - B.rest["neck"][2]
    f = np.minimum(V[:, 1] - (hem - 0.06), np.where(armw > 0.2, (sleeve + 0.16 - t) * 0.3, 1.0))
    f = np.minimum(f, (neck + 0.060 + 0.22 * nz) - V[:, 1])
    V, F, W, armw = clip(V, F, f, W, armw)
    W /= W.sum(1, keepdims=True)
    N = normals(V, F)
    side, t, _ = B.arm(V)
    base = V.copy()
    arm = armw > 0.5
    off = np.where(arm, 0.010 + 0.016 * np.clip(t / sleeve, 0, 1) ** 1.5, 0.012)
    P = V + N * off[:, None]
    L = lap(F, len(V))
    for _ in range(70):
        Q = smooth(P, L, 1, 0.5)
        out = ((Q - P) * N).sum(1)
        P = np.where((out > 0)[:, None], Q, P)
    P = smooth(P, L, 12, 0.5)
    # hang from the chest instead of clinging to the waist
    yc = B.armpitY
    body = armw < 0.35
    band = body & (np.abs(P[:, 1] - yc + 0.03) < 0.035)
    zc = P[band][:, 2].mean()
    th = np.arctan2(P[:, 0], P[:, 2] - zc)
    r = np.hypot(P[:, 0], P[:, 2] - zc)
    bt = np.linspace(-np.pi, np.pi, 37)
    tab = np.array([np.max(r[band][np.abs(np.angle(np.exp(1j * (th[band] - a)))) < 0.22], initial=0.12) for a in bt])
    tab = (np.roll(tab, 1) + tab * 2 + np.roll(tab, -1)) / 4
    s = np.clip((yc - P[:, 1]) / (yc - hem), 0, 1)
    want = np.interp(th, bt, tab) * (1 - 0.10 * s)
    k = ss(0.05, 0.5, s) * 0.85 * body
    r2 = np.maximum(r, r + (want - r) * k)
    P[:, 0] = np.where(body, np.sin(th) * r2, P[:, 0])
    P[:, 2] = np.where(body, zc + np.cos(th) * r2, P[:, 2])
    P = smooth(P, L, 5, 0.45)
    d = ((P - base) * N).sum(1)
    lowb = body * ss(yc - 0.12, hem + 0.06, V[:, 1])
    P += N * np.maximum(0, 0.007 + 0.021 * lowb - d)[:, None]
    P, F, W, armw = geo.subdivide(P, F, W, armw)
    P = smooth(P, lap(F, len(P)), 2, 0.5)
    _, t2, _ = B.arm(P)
    wave = 0.006 * np.sin(np.arctan2(P[:, 0], P[:, 2] - zc) * 3)
    f = np.minimum(P[:, 1] - hem - wave, np.where(armw > 0.2, (sleeve - t2) * 0.3, 1.0))
    f = np.minimum(f, (neck + 0.028 + 0.22 * (P[:, 2] - B.rest["neck"][2])) - P[:, 1])
    P, F, W = clip(P, F, f, W)
    N = normals(P, F)

    def h(p):
        sd, tt, _ = B.arm(p)
        am = ss(0.16, 0.40, tt) * (np.abs(p[:, 0]) > 0.17)
        low = ss(yc + 0.02, hem, p[:, 1])
        w = geo.noise(p * 7) * 0.35
        tors = geo.ridged(np.stack([p[:, 0] * 7 + p[:, 1] * 2.2 * np.sign(p[:, 0]) + w, p[:, 1] * 2.0, p[:, 2] * 7], 1)) ** 2
        waist = geo.ridged(np.stack([p[:, 0] * 3, p[:, 1] * 11 + w * 3, p[:, 2] * 3], 1)) ** 2
        slv = geo.ridged(np.stack([tt * 4.5 + w, p[:, 1] * 6, p[:, 2] * 6], 1)) ** 2
        return 0.011 * (tors * (0.35 + 0.65 * low) + 0.55 * waist * low) * (1 - am) + 0.010 * slv * am

    P = P + N * h(P)[:, None]
    P2, F2, W2 = P, F, W  # drawn two-sided

    def paint(p, n):
        sd, tt, _ = B.arm(p)
        am = (np.abs(p[:, 0]) > 0.19) & (tt > 0.12)
        shade = relief(h, p, 1.5)
        shade *= 1 + 0.05 * (geo.noise(p * 260) - 0.5)
        a = np.arctan2(np.abs(p[:, 0]), np.abs(p[:, 2] - zc))
        panel = (~am) & (a > 1.27 - 0.22 * ss(yc + 0.03, hem, p[:, 1])) & (p[:, 1] < yc + 0.05)
        cuff = am & (tt > sleeve - 0.085)
        shoulder = (~am) & False
        g = (panel | cuff | shoulder).astype(float)
        seam = np.abs(tt - (sleeve - 0.085)) < 0.006
        shade = np.where(am & seam, shade * 0.75, shade)
        # sublimated chevrons that fade up from the hem
        ch = ((p[:, 1] * 9 + np.abs(p[:, 0]) * 5.5) % 1.0 < 0.5) & ~am
        b = ch * (1 - ss(hem + 0.10, hem + 0.36, p[:, 1])) * 0.85 * (g < 0.5)
        if umpire:
            g, b = np.zeros_like(g), np.zeros_like(b)
        return shade, g, b

    shirt_part = Part("shirt", P2, F2, W2, SHIRT, paint, 1.5)
    shirt_part.zc, shirt_part.hem = zc, hem
    # stand collar
    y0 = neck + 0.012
    ring = []
    m = 26
    nk = V[(np.abs(V[:, 1] - (neck + 0.02 + 0.22 * (V[:, 2] - B.rest["neck"][2]))) < 0.05) & (np.abs(V[:, 0]) < 0.12)]
    cz = (nk[:, 2].max() + nk[:, 2].min()) / 2
    rx, rz = np.abs(nk[:, 0]).max() * 0.86, (nk[:, 2].max() - nk[:, 2].min()) / 2 * 0.95
    CV, CF = [], []
    prof = [(1.16, -0.030), (1.09, -0.006), (1.02, 0.014), (0.97, 0.016), (0.93, -0.012)]
    for pr, py in prof:
        for i in range(m):
            q = 2 * np.pi * i / m
            z = cz + np.cos(q) * rz * pr
            CV.append([np.sin(q) * rx * pr, y0 + py + 0.30 * (z - B.rest["neck"][2]), z])
    for j in range(len(prof) - 1):
        for i in range(m):
            a, b_, c, d_ = j * m + i, j * m + (i + 1) % m, (j + 1) * m + i, (j + 1) * m + (i + 1) % m
            CF += [[a, b_, c], [b_, d_, c]]
    CV, CF = np.array(CV), np.array(CF)
    CW = transfer(B.V[B.d["body"]], B.W[B.d["body"]], CV)
    col = Part("collar", CV, CF, CW, SHIRT, lambda p, n: (np.ones(len(p)), np.full(len(p), 0.0 if umpire else 1.0), np.zeros(len(p))), 1.0)
    return [shirt_part, col]


def trousers(B):
    V, F, W = B.sub("helper-tights")
    armw = B.w(W, "uarmL", "uarmR", "farmL", "farmR", "handL", "handR")
    ank = B.rest["footL"][1] - 0.028
    f = np.minimum(np.where(armw > 0.05, -1.0, B.waistY - V[:, 1]), V[:, 1] - (ank - 0.045))
    V, F, W = clip(V, F, f, W)
    W /= W.sum(1, keepdims=True)
    N = normals(V, F)
    base = V.copy()
    knee = B.rest["shinL"][1]
    leg = np.clip((B.hipY - V[:, 1]) / (B.hipY - ank), 0, 1)
    off = 0.006 + 0.024 * ss(0.08, 0.45, leg) + 0.010 * ss(0.6, 1.0, leg)
    P = V + N * off[:, None]
    L = lap(F, len(V))
    P = smooth(P, L, 26, 0.5)
    ax, ang = B.leg_axis(P)
    below = V[:, 1] < knee + 0.10
    r = np.linalg.norm(P - ax, axis=1)
    want = 0.082
    r2 = np.where(below, np.maximum(r, want + (r - want) * 0.35), r)
    P = ax + (P - ax) * (r2 / np.maximum(r, 1e-6))[:, None]
    P = smooth(P, L, 6, 0.5)
    d = ((P - base) * N).sum(1)
    P += N * np.maximum(0, 0.006 - d)[:, None]
    P, F, W = geo.subdivide(P, F, W)
    P = smooth(P, lap(F, len(P)), 2, 0.5)
    P, F, W = clip(P, F, P[:, 1] - ank - 0.10 * np.clip(P[:, 2] - B.rest["footL"][2], -0.1, 0.1) * -1, W)
    N = normals(P, F)

    def h(p):
        w = geo.noise(p * 6) * 0.5
        lg = np.clip((B.hipY - p[:, 1]) / (B.hipY - ank), 0, 1)
        vert = geo.ridged(np.stack([p[:, 0] * 9 + w, p[:, 1] * 1.7, p[:, 2] * 9], 1)) ** 2
        bunch = geo.ridged(np.stack([p[:, 0] * 3, p[:, 1] * 12 + w * 2, p[:, 2] * 3], 1)) ** 2
        at = ss(0.72, 1.0, lg) + 0.8 * np.exp(-((p[:, 1] - knee) / 0.09) ** 2) + 0.6 * np.exp(-((p[:, 1] - B.hipY) / 0.07) ** 2)
        return (0.008 * vert * (0.4 + 0.6 * lg) + 0.010 * bunch * np.clip(at, 0, 1)) * ss(0.0, 0.12, lg)

    P = P + N * h(P)[:, None]
    P2, F2, W2 = P, F, W

    def paint(p, n):
        _, a = B.leg_axis(p)
        shade = relief(h, p, 1.5) * (1 + 0.05 * (geo.noise(p * 260) - 0.5))
        stripe = (np.abs(a - np.pi / 2) < 0.17) & (p[:, 1] < B.waistY - 0.06)
        belt = p[:, 1] > B.waistY - 0.035
        return shade, stripe.astype(float), belt.astype(float) * 0.8

    return [Part("trousers", P2, F2, W2, TROUSERS, paint, 1.0)]


def shoes(B):
    out = []
    VB = B.V[B.d["body"]]
    WB = B.W[B.d["body"]]
    for S in "LR":
        fw = B.w(WB, "foot" + S, "toe" + S) > 0.5
        fv = VB[fw]
        ank, toe = B.rest["foot" + S], B.rest["toe" + S]
        d = toe - ank
        d[1] = 0
        d /= np.linalg.norm(d)
        r = np.array([-d[2], 0, d[0]])
        u = (fv - ank) @ d
        heel, tip = u.min() - 0.006, u.max() + 0.012
        off = ((fv - ank) @ r)[np.abs(u) < 0.05].mean()
        ln = tip - heel
        ball = heel + ln * 0.70
        M = np.stack([r, [0, 1, 0], d], 1)
        org = np.array([ank[0], 0, ank[2]]) + r * off
        bend = 0.010 * (1 if S == "R" else -1)

        def f(p):
            z = p[:, 2]
            x = p[:, 0] + bend * np.clip((z - heel) / ln, 0, 1) * 1.0
            q = np.stack([x, p[:, 1], z], 1)
            k = np.clip((z - heel) / ln, 0, 1)
            half = np.interp(k, [0, .10, .25, .45, .68, .86, 1], [.024, .036, .036, .037, .049, .042, .020])
            outl = np.maximum(np.abs(x) - half, np.maximum(heel - z, z - tip))
            sole = np.maximum(outl, np.abs(p[:, 1] - 0.013) - 0.013)
            up = sd_capsule(q, [0, 0.034, heel + 0.040], [0, 0.028, ball + 0.018], 0.037)
            tb = sd_ellipsoid(q, [0, 0.026, ball + 0.012], [0.046, 0.034, tip - ball - 0.018])
            v = smin(up, tb, 0.03)
            v = smin(v, sd_capsule(q, [0, 0.050, heel + 0.048], [0, 0.100, heel + 0.046], 0.037), 0.02)
            v = smin(v, sd_capsule(q, [0, 0.075, heel + 0.075], [0, 0.048, ball - 0.020], 0.026), 0.02)
            v = np.maximum(v, p[:, 1] - 0.108)
            return np.maximum(smin(v, sole, 0.004), -p[:, 1])

        V, F = geo.sdf_mesh(f, (-0.075, -0.008, heel - 0.02), (0.075, 0.125, tip + 0.02), 0.0052)
        V0 = V @ M.T + org
        F0 = F if np.linalg.det(M) > 0 else F[:, ::-1]
        W = np.zeros((len(V), len(mh.NAMES)))
        t = ss(ball - 0.03, ball + 0.012, V[:, 2])
        W[:, mh.NAMES.index("toe" + S)] = t
        W[:, mh.NAMES.index("foot" + S)] = 1 - t

        def paint(p, n, M=M, org=org, heel=heel, ln=ln, ball=ball):
            q = (p - org) @ M
            k = (q[:, 2] - heel) / ln
            sole = q[:, 1] < 0.021
            line = np.abs(q[:, 1] - 0.024) < 0.003
            lace = (np.abs(q[:, 0]) < 0.021) & (k > 0.38) & (k < 0.66) & (q[:, 1] > 0.05)
            bars = lace & ((q[:, 2] * 62) % 1 < 0.45)
            side = (np.abs(q[:, 0]) > 0.024) & (k > 0.30) & (k < 0.62) & (q[:, 1] > 0.028) & (((q[:, 2] - q[:, 1] * 0.8) * 34) % 1 < 0.42)
            back = (k < 0.10) & (q[:, 1] > 0.05)
            return np.where(line, 0.8, 1.0) - 0.15 * (lace & ~bars), np.clip(side * 1.0 + back, 0, 1), sole * 1.0

        out.append(Part("shoe" + S, V0, F0, W, SHOE, paint, 0.7))
    return out


def head(B, hair=True, cap=False):
    V, F, W = B.sub("body")
    ny = B.rest["neck"][1]
    f = V[:, 1] - (ny - 0.035)
    armw = B.w(W, "uarmL", "uarmR", "claviL", "claviR")
    f = np.where(np.abs(V[:, 0]) > 0.115, np.minimum(f, V[:, 1] - (ny + 0.05)), f)
    V, F, W = clip(V, F, f, W)
    H = B.rest["head"]
    top = V[:, 1].max()
    front = V[:, 2].min()
    eyeY = top - 0.112
    W /= W.sum(1, keepdims=True)
    hw = V[:, 1] > H[1] + 0.02
    W[hw] = 0
    W[hw, mh.NAMES.index("head")] = 1

    def hairmask(p):
        z = p[:, 2] - H[2]
        line = np.where(z < -0.02, top - 0.062 + 0.10 * np.clip(-(z + 0.02), 0, 1) - 0.0 * np.abs(p[:, 0]),
                        top - 0.075 - (z + 0.02) * 1.15)
        line = np.maximum(line, top - 0.20)
        m = ss(-0.004, 0.006, p[:, 1] - line)
        ear = (np.abs(p[:, 0]) > 0.071) & (np.abs(z + 0.015) < 0.045) & (p[:, 1] < eyeY + 0.03)
        return np.where(ear, 0, m)

    if hair:
        N = normals(V, F)
        thick = (0.007 + 0.004 * geo.noise(V * 90)) * (1 - 0.95 * cap * ss(top - 0.105, top - 0.085, V[:, 1]))
        V = V + N * (hairmask(V) * thick)[:, None]

    def paint(p, n):
        sh = 1 + 0.05 * (geo.noise(p * 120) - 0.5)
        hm = hairmask(p) if hair else np.zeros(len(p))
        fz = p[:, 2] < H[2] - 0.045
        ax = np.abs(p[:, 0])
        brow = fz & (np.abs(p[:, 1] - (eyeY + 0.021 - 0.22 * np.abs(ax - 0.034))) < 0.0042) & (ax > 0.014) & (ax < 0.054)
        lid = fz & (np.abs(p[:, 1] - eyeY - 0.006) < 0.003) & (ax > 0.018) & (ax < 0.046)
        g = np.clip(np.maximum(hm, brow * 0.9 + lid * 0.7), 0, 1)
        lip = fz & (np.abs(p[:, 1] - (eyeY - 0.0775)) < 0.009) & (ax < 0.025)
        beard = fz * ss(eyeY - 0.045, eyeY - 0.075, p[:, 1]) * ss(0.0, 0.25, geo.noise(p * 400)) * 0.22
        sh = sh * (1 - 0.10 * ss(0.3, 0.9, hm) * geo.ridged(p * [120, 40, 120]))
        return sh, np.clip(np.maximum(g, np.where(lip, 0, beard)), 0, 1), lip * 0.6

    p1 = Part("head", V, F, W, SKIN, paint, 1.1)
    EV, EF, EW = B.sub("helper-l-eye", "helper-r-eye")
    EW[:] = 0
    EW[:, mh.NAMES.index("head")] = 1
    zf = EV[:, 2].min()

    def eye(p, n):
        cx = np.sign(p[:, 0]) * np.abs(EV[:, 0]).mean()
        r = np.hypot(p[:, 0] - cx, p[:, 1] - EV[:, 1].mean())
        return np.ones(len(p)), (r < 0.0062).astype(float), np.zeros(len(p))

    p2 = Part("eyes", EV, EF, EW, HAIR, eye, 0.6)
    p1.top, p1.front, p1.eyeY = top, front, eyeY
    return [p1, p2]


def forearms(B, hands=True, sleeve=0.60, curl=0.55):
    V, F, W = B.sub("body", V=curl_fingers(B, B.V, curl) if hands and curl > 0 else None)
    armw = B.w(W, "uarmL", "uarmR", "farmL", "farmR", "handL", "handR")
    side, t, u = B.arm(V)
    f = np.where(armw > 0.5, (t - sleeve) * 0.3, -1)
    if not hands:
        f = np.minimum(f, (1.02 - u) * 0.25)
    V, F, W = clip(V, F, f, W)
    W /= W.sum(1, keepdims=True)

    def paint(p, n):
        sh = 1 + 0.05 * (geo.noise(p * 90) - 0.5)
        return sh, np.zeros(len(p)), np.zeros(len(p))

    return [Part("arms", V, F, W, SKIN, paint, 0.7)]


def rot(axis, a):
    x, y, z = np.asarray(axis, float) / np.linalg.norm(axis)
    c, s = np.cos(a), np.sin(a)
    C = 1 - c
    return np.array([[c + x * x * C, x * y * C - z * s, x * z * C + y * s],
                     [y * x * C + z * s, c + y * y * C, y * z * C - x * s],
                     [z * x * C - y * s, z * y * C + x * s, c + z * z * C]])


def curl_fingers(B, V, amount):
    """Bends the fingers of the rest pose into a relaxed, half-closed hand."""
    V = V.copy()
    bones = B.d["raw"]
    for S, sg in (("L", 1), ("R", -1)):
        for f in range(1, 6):
            chain = ["finger%d-%d.%s" % (f, k, S) for k in (1, 2, 3)]
            heads = [B.J[c][0].copy() for c in chain]
            tail = B.J[chain[2]][1].copy()
            d = heads[1] - heads[0]
            palm = B.J["finger3-1." + S][0] - B.J["wrist." + S][0]
            across = B.J["finger5-1." + S][0] - B.J["finger2-1." + S][0]
            n = np.cross(palm, across) * sg
            axis = np.cross(d, n)
            axis /= np.linalg.norm(axis)
            a = amount * (0.35 if f == 1 else 0.95)
            M = np.eye(4)
            for k, c in enumerate(chain):
                T = np.eye(4)
                T[:3, :3] = rot(axis, a)
                T[:3, 3] = heads[k] - T[:3, :3] @ heads[k]
                M = M @ T
                if c in bones:
                    ix, w = bones[c]
                    p = V[ix] if k == 0 else B.V[ix]
                    q = B.V[ix] @ M[:3, :3].T + M[:3, 3]
                    V[ix] += (q - B.V[ix]) * w[:, None]
    return V


# =============================================================== equipment
def fist_glove(B, S, kind="bat"):
    """Batting glove closed around the handle. Local space: handle axis = y, palm centre at
    the origin, wrist at +x. Returned already placed on the rest-pose wrist."""
    R, r = 0.034, 0.0128

    def finger(p, y0, a0, a1, tube, seg):
        q = p - [0, y0, 0]
        a = np.arctan2(q[:, 2], -q[:, 0])
        ac = np.clip(a, a0, a1)
        c = np.stack([-np.cos(ac) * R, np.zeros(len(p)), np.sin(ac) * R], 1)
        bump = 0.0022 * np.abs(np.sin((ac - a0) / (a1 - a0) * np.pi * seg))
        return np.linalg.norm(q - c, axis=1) - tube - bump

    def f(p):
        d = np.full(len(p), 9.0)
        for i, y0 in enumerate((-0.036, -0.0125, 0.0115, 0.0335)):
            d = smin(d, finger(p, y0, -1.15, 1.95, r - 0.0008 * (i == 3), 3), 0.004)
        th = sd_capsule(p, [0.022, -0.030, 0.030], [-0.020, -0.046, 0.038], 0.0135)
        d = smin(d, th, 0.006)
        back = sd_box(p, [0.046, -0.001, -0.028], [0.048, 0.040, 0.017], 0.014)
        back -= 0.0030 * np.abs(np.sin((p[:, 0]) / 0.021 * np.pi)) * (p[:, 2] < -0.03)
        d = smin(d, back, 0.012)
        palm = sd_box(p, [0.056, 0.0, 0.004], [0.044, 0.036, 0.022], 0.016)
        d = smin(d, palm, 0.014)
        q = p - [0.110, 0, -0.012]
        cuff = np.maximum(np.hypot(q[:, 1], q[:, 2]) - 0.0385 - 0.10 * np.clip(q[:, 0], -0.05, 0.04), np.abs(q[:, 0]) - 0.034)
        d = smin(d, cuff - 0.003, 0.022)
        hole = np.hypot(p[:, 0], p[:, 2]) - 0.0175
        return np.maximum(d, -hole)

    V, F = geo.sdf_mesh(f, (-0.065, -0.075, -0.075), (0.16, 0.075, 0.075), 0.0036)
    if S == "L":
        V = V * [1, 1, -1]
        F = F[:, ::-1]
    V0 = V.copy()

    def paint_local(p, n):
        cuff = p[:, 0] > 0.088
        strap = (p[:, 0] > 0.100) & (p[:, 0] < 0.128)
        ribs = np.abs(np.sin(p[:, 0] / 0.021 * np.pi)) * (p[:, 0] > 0.0) * (p[:, 0] < 0.085)
        sh = 0.90 + 0.12 * ribs
        dome = (np.abs(p[:, 1]) < 0.013) & (p[:, 0] > 0.018) & (p[:, 0] < 0.074)
        return sh, np.clip(strap + dome * 0.95, 0, 1), (cuff & ~strap) * 0.25

    # place on the rest wrist: +x runs up the forearm, y along the rest handle axis
    w, e = B.rest["hand" + S], B.rest["farm" + S]
    X = e - w
    X /= np.linalg.norm(X)
    Y = np.array([0.0, -1.0, -0.15])
    Y -= X * (Y @ X)
    Y /= np.linalg.norm(Y)
    Z = np.cross(X, Y)
    M = np.stack([X, Y, Z], 1)
    org = w - M @ np.array([0.098, 0, -0.012])
    V = V @ M.T + org
    inv = lambda p: (p - org) @ M

    W = np.zeros((len(V), len(mh.NAMES)))
    W[:, mh.NAMES.index("hand" + S)] = 1
    part = Part("glove" + S, V, F, W, GEAR, lambda p, n: paint_local(inv(p), n), 1.1)
    part.frame = (org, M)
    return part


def keeper_glove(B, S):
    f0 = B.J["finger3-1." + S][0]
    w = B.rest["hand" + S]
    tip = B.J["finger3-3." + S][1]
    X = tip - w
    ln = np.linalg.norm(X)
    X /= ln
    ac = B.J["finger5-1." + S][0] - B.J["finger2-1." + S][0]
    Y = ac - X * (ac @ X)
    Y /= np.linalg.norm(Y)
    Z = np.cross(X, Y)
    M = np.stack([X, Y, Z], 1)

    def f(p):
        d = sd_ellipsoid(p, [0.075, 0, 0], [0.085, 0.066, 0.030])
        for i, y in enumerate((-0.050, -0.018, 0.016, 0.047)):
            d = smin(d, sd_capsule(p, [0.10, y * 0.8, 0], [ln + 0.012 - 0.018 * abs(i - 1.3), y * 1.25, 0.004], 0.0175), 0.012)
        d = smin(d, sd_capsule(p, [0.045, -0.045, 0], [0.105, -0.098, 0.006], 0.018), 0.022)
        q = p - [-0.022, 0, 0]
        cuff = np.maximum(np.hypot(q[:, 1] * 0.85, q[:, 2]) - 0.043, np.abs(q[:, 0]) - 0.045)
        return smin(d, cuff, 0.014)

    V, F = geo.sdf_mesh(f, (-0.09, -0.14, -0.06), (ln + 0.05, 0.10, 0.06), 0.0055)
    if np.linalg.det(M) < 0:
        F = F[:, ::-1]
    V2 = V @ M.T + w
    W = np.zeros((len(V), len(mh.NAMES)))
    W[:, mh.NAMES.index("hand" + S)] = 1

    def paint(p, n):
        q = (p - w) @ M
        cuff = q[:, 0] < 0.02
        web = (q[:, 0] > 0.13) * (np.abs(np.sin(q[:, 1] / 0.033 * np.pi)) < 0.35)
        return np.where(web, 0.7, 1.0), cuff * 1.0, np.clip((q[:, 0] > 0.045) & (q[:, 0] < 0.115), 0, 1) * 0.9

    return Part("kglove" + S, V2, F, W, GEAR, paint, 0.8)


def pads(B, short=False):
    """Leg guards: a ribbed shield round the front of each shin with knee rolls and a thigh wing."""
    out = []
    for s, S in ((-1, "L"), (1, "R")):
        a, k, c = B.rest["thigh" + S], B.rest["shin" + S], B.rest["foot" + S]
        y0, y1 = 0.050, k[1] + (0.05 if short else 0.185)
        nu, nv = 46, 60
        V = []
        P = np.zeros((nv, 3))
        for j in range(nv):
            y = y0 + (y1 - y0) * j / (nv - 1)
            t = (y - k[1]) / (a[1] - k[1]) if y > k[1] else (y - k[1]) / (k[1] - c[1])
            q = k + (a - k) * t if y > k[1] else k + (k - c) * t
            q = np.array([q[0], y, q[2]])
            v = j / (nv - 1)
            hy = y - k[1]
            for i in range(nu):
                u = i / (nu - 1) * 2 - 1
                span = 1.78 - 0.55 * ss(0.86, 1.0, v) - 0.75 * ss(0.10, 0.0, v)
                th = u * span
                rad = 0.092 + 0.012 * ss(0.10, 0.5, v) + 0.006 * ss(-0.02, 0.18, hy)
                ribs = np.abs(np.sin((u * 0.5 + 0.5) * np.pi * 7)) ** 0.6
                thick = 0.018 + 0.011 * ribs
                if abs(hy) < 0.075 and not short:  # three horizontal knee rolls
                    thick = 0.030 + 0.012 * np.abs(np.sin((hy + 0.075) / 0.05 * np.pi)) ** 0.6
                thick *= (1 - ss(0.86, 1.0, abs(u))) * 0.9 + 0.1
                instep = 0.050 * ss(0.115, 0.0, v)
                r = rad + thick
                V.append(q + [np.sin(th) * r * s, 0, -np.cos(th) * (r + instep) - 0.004])
        n0 = len(V)
        for j in range(nv):  # inner lining, a little closer to the leg
            for i in range(nu):
                p = V[j * nu + i]
                y = p[1]
                t = (y - k[1]) / (a[1] - k[1]) if y > k[1] else (y - k[1]) / (k[1] - c[1])
                q = k + (a - k) * t if y > k[1] else k + (k - c) * t
                d = p - [q[0], y, q[2]]
                r = np.linalg.norm(d)
                V.append(np.array([q[0], y, q[2]]) + d / r * max(0.070, r - 0.026))
        F = []
        for j in range(nv - 1):
            for i in range(nu - 1):
                A, Bq, C, D = j * nu + i, j * nu + i + 1, (j + 1) * nu + i, (j + 1) * nu + i + 1
                F += [[A, C, Bq], [Bq, C, D]]
                F += [[n0 + A, n0 + Bq, n0 + C], [n0 + Bq, n0 + D, n0 + C]]
        for j in range(nv - 1):
            for i in (0, nu - 1):
                A, C = j * nu + i, (j + 1) * nu + i
                f1 = [[A, n0 + A, C], [C, n0 + A, n0 + C]]
                F += f1 if i == 0 else [x[::-1] for x in f1]
        for i in range(nu - 1):
            for j in (0, nv - 1):
                A, Bq = j * nu + i, j * nu + i + 1
                f1 = [[A, Bq, n0 + A], [Bq, n0 + Bq, n0 + A]]
                F += f1 if j == 0 else [x[::-1] for x in f1]
        V, F = np.array(V), np.array(F)
        if s < 0:
            F = F[:, ::-1]
        # straps round the calf
        for ys in ((0.17, 0.30) if short else (0.17, 0.30, k[1] + 0.06)):
            t = (ys - k[1]) / (a[1] - k[1]) if ys > k[1] else (ys - k[1]) / (k[1] - c[1])
            q = k + (a - k) * t if ys > k[1] else k + (k - c) * t
            m = 18
            b0 = len(V)
            SV, SF = [], []
            for i in range(m):
                th = 1.45 + (2 * np.pi - 2.9) * i / (m - 1)
                rr = 0.101
                for dy in (-0.017, 0.017):
                    SV.append([q[0] + np.sin(th) * rr * s, ys + dy, q[2] - np.cos(th) * rr])
            for i in range(m - 1):
                A = b0 + i * 2
                x = [[A, A + 1, A + 2], [A + 1, A + 3, A + 2]]
                SF += x if s > 0 else [y[::-1] for y in x]
            V, F = np.vstack([V, SV]), np.vstack([F, SF])
        W = np.zeros((len(V), len(mh.NAMES)))
        up = 0.45 * ss(k[1] + 0.02, k[1] + 0.20, V[:, 1])
        W[:, mh.NAMES.index("shin" + S)] = 1 - up
        W[:, mh.NAMES.index("thigh" + S)] = up
        lo = ss(0.13, 0.05, V[:, 1]) * 0.35
        W *= (1 - lo)[:, None]
        W[:, mh.NAMES.index("foot" + S)] += lo

        def paint(p, n, a=a, k=k, c=c, s=s):
            y = p[:, 1]
            t = np.where(y > k[1], (y - k[1]) / (a[1] - k[1]), (y - k[1]) / (k[1] - c[1]))
            q = np.where((y > k[1])[:, None], k + (a - k) * t[:, None], k + (k - c) * t[:, None])
            d = p - q
            th = np.arctan2(d[:, 0] * s, -d[:, 2])
            r = np.hypot(d[:, 0], d[:, 2])
            u = th / 1.78
            strap = (np.abs(th) > 1.40) & (r > 0.094) & (r < 0.106)
            ribs = np.abs(np.sin((u * 0.5 + 0.5) * np.pi * 7)) ** 0.6
            sh = 0.80 + 0.20 * ribs
            kn = np.abs(y - k[1]) < 0.075
            if not short:
                sh = np.where(kn, 0.80 + 0.2 * np.abs(np.sin((y - k[1] + 0.075) / 0.05 * np.pi)) ** 0.5, sh)
            top = (y > y1 - 0.055) & (np.abs(th) < 1.3)
            tab = (np.abs(u) < 0.13) & (y > 0.16) & (y < k[1] - 0.09)
            g = np.clip(top * 1.0 + tab * 0.0, 0, 1)
            return np.where(strap, 0.85, sh), g, strap * 1.0

        out.append(Part("pad" + S, V, F, W, GEAR, paint, 1.0))
    return out


def helmet(B, hd):
    H = B.rest["head"]
    top, front = hd.top, hd.front
    c = np.array([0, top - 0.098, H[2] - 0.004])

    def f(p):
        q = p - c
        dome = sd_ellipsoid(q, [0, 0, 0.004], [0.100, 0.122, 0.124])
        nape = sd_ellipsoid(q, [0, -0.055, 0.040], [0.088, 0.070, 0.080])
        d = smin(dome, nape, 0.02)
        ears = sd_ellipsoid(q * [1, 1, 1], [0, -0.055, -0.010], [0.101, 0.062, 0.058])
        d = smin(d, ears, 0.015)
        d = np.maximum(d, -(q[:, 1] + 0.118 + 0.25 * np.clip(q[:, 2] - 0.02, -1, 0)))
        face = sd_box(q, [0, -0.082, -0.130], [0.082, 0.082, 0.095], 0.03)
        d = smax(d, -face, 0.008)
        z = q[:, 2] + 0.060
        pk = np.maximum(np.abs(q[:, 1] - (0.018 - 0.35 * np.clip(-z, 0, 1) + -1.2 * q[:, 0] ** 2)) - 0.0065,
                        np.hypot(q[:, 0] * 0.88, z * 1.0) - 0.104)
        pk = np.maximum(pk, z + 0.004)
        d = smin(d, pk, 0.006)
        ridge = 0.0028 * (np.abs(q[:, 0]) < 0.018) * (q[:, 1] > 0.03)
        return d - ridge

    V, F = geo.sdf_mesh(f, c + [-0.13, -0.16, -0.20], c + [0.13, 0.15, 0.16], 0.0058)
    V = smooth(V, lap(F, len(V)), 2, 0.4)
    W = np.zeros((len(V), len(mh.NAMES)))
    W[:, mh.NAMES.index("head")] = 1

    def paint(p, n):
        q = p - c
        stripe = (np.abs(np.abs(q[:, 0]) - 0.026) < 0.005) & (q[:, 1] > 0.028)
        badge = (np.hypot(q[:, 0], (q[:, 1] - 0.056) * 1.0) < 0.018) & (q[:, 2] < 0)
        vents = (np.abs(q[:, 0]) > 0.052) & (np.abs(q[:, 0]) < 0.083) & (np.abs(q[:, 1] - 0.052) < 0.005) & (np.abs((q[:, 2] * 36) % 1 - 0.5) < 0.30)
        edge = q[:, 1] < -0.100
        inner = (np.linalg.norm(q / [0.088, 0.110, 0.112], axis=1) < 0.97)
        return np.where(vents, 0.25, 1.0), np.clip(stripe * 1.0 + badge, 0, 1), np.clip(edge * 0.8 + inner, 0, 1)

    out = [Part("helmet", V, F, W, HEAD, paint, 1.0)]
    # grille: curved bars joined at the sides
    GV, GF = [], []

    def tube(path, r=0.0036, m=6):
        path = np.array(path)
        b0 = len(GV)
        for i, p in enumerate(path):
            d = path[min(i + 1, len(path) - 1)] - path[max(i - 1, 0)]
            d /= np.linalg.norm(d)
            u = np.cross(d, [0.0, 1.0, 0.01] if abs(d[1]) < 0.9 else [1.0, 0, 0])
            u /= np.linalg.norm(u)
            w = np.cross(d, u)
            for k in range(m):
                a = 2 * np.pi * k / m
                GV.append(p + (u * np.cos(a) + w * np.sin(a)) * r)
        for i in range(len(path) - 1):
            for k in range(m):
                a, b = b0 + i * m + k, b0 + i * m + (k + 1) % m
                GF.extend([[a, b, a + m], [b, b + m, a + m]])

    for y, dz in ((-0.036, 0.0), (-0.062, 0.004), (-0.088, 0.004), (-0.112, 0.0)):
        tube([c + [np.sin(a) * 0.099, y, -0.030 - np.cos(a) * (0.108 + dz)] for a in np.linspace(-1.50, 1.50, 15)])
    for x in (-0.055, 0.055):
        z = lambda y: -0.030 - np.sqrt(max(0, 1 - (x / 0.099) ** 2)) * 0.111
        tube([c + [x, y, z(y)] for y in np.linspace(-0.018, -0.112, 5)])
    GV, GF = np.array(GV), np.array(GF)
    W = np.zeros((len(GV), len(mh.NAMES)))
    W[:, mh.NAMES.index("head")] = 1
    out.append(Part("grille", GV, GF, W, METAL, lambda p, n: (np.ones(len(p)), np.zeros(len(p)), np.zeros(len(p))), 0.35))
    return out


def cap(B, hd, wide=False):
    H = B.rest["head"]
    c = np.array([0, hd.top - 0.090, H[2] - 0.004])

    def f(p):
        q = p - c
        dome = sd_ellipsoid(q, [0, 0.0, 0.004], [0.091, 0.104, 0.115])
        dome = smax(dome, -(q[:, 1] - 0.012), 0.01)
        if wide:
            r = np.hypot(q[:, 0], q[:, 2])
            br = np.maximum(np.abs(q[:, 1] - 0.018 + 0.9 * np.clip(r - 0.10, 0, 1) ** 1.0 * 0.30) - 0.0045, r - 0.176)
            br = np.maximum(br, 0.075 - r)
            return smin(dome, br, 0.008)
        z = q[:, 2] + 0.058
        pk = np.maximum(np.abs(q[:, 1] - (0.020 - 0.30 * np.clip(-z, 0, 1) - 1.6 * q[:, 0] ** 2)) - 0.0045,
                        np.hypot(q[:, 0] * 1.12, z * 0.92) - 0.095)
        pk = np.maximum(pk, z)
        return smin(dome, pk, 0.006)

    V, F = geo.sdf_mesh(f, c + [-0.19, -0.05, -0.19], c + [0.19, 0.13, 0.19], 0.0062)
    V = smooth(V, lap(F, len(V)), 2, 0.4)
    W = np.zeros((len(V), len(mh.NAMES)))
    W[:, mh.NAMES.index("head")] = 1

    def paint(p, n):
        q = p - c
        a = np.arctan2(q[:, 0], q[:, 2])
        seam = (np.abs(np.sin(a * 3)) < 0.06) & (q[:, 1] > 0.03)
        btn = np.hypot(q[:, 0], q[:, 2]) < 0.009
        band = (q[:, 1] < 0.034) & (q[:, 1] > 0.012) & (np.hypot(q[:, 0], q[:, 2]) < 0.113) & wide
        badge = (np.hypot(q[:, 0], q[:, 1] - 0.050) < 0.017) & (q[:, 2] < 0) & (not wide)
        under = n[:, 1] < -0.5
        return np.where(seam, 0.72, 1.0), np.clip(btn + badge * 1.0 + band * 1.0, 0, 1), under * 0.6

    return [Part("cap", V, F, W, HEAD, paint, 0.8)]


def back_decal(B, sh):
    """A patch lifted just off the back of the shirt for the printed name and number."""
    V, F, W, N = sh.V, sh.F, sh.W, sh.N
    c = V[F].mean(1)
    nn = N[F].mean(1)
    y0, y1 = sh.hem + 0.10, B.shoulderY + 0.02
    m = (nn[:, 2] > 0.30) & (np.abs(c[:, 0]) < 0.165) & (c[:, 1] > y0) & (c[:, 1] < y1) & (c[:, 2] > sh.zc)
    V, F, W, N = compact(V, F[m], W, N)
    uv = np.stack([(V[:, 0] + 0.165) / 0.33, 1 - (V[:, 1] - y0) / (y1 - y0)], 1)
    return V + N * 0.0022, F, W, N, np.clip(uv, 0, 1)


def bat():
    """The willow: 0.86 m, handle at +y end is the grip. Local space: grip centre at origin,
    toe toward -y, hitting face toward -z."""
    ys = np.concatenate([np.linspace(0.0, 0.12, 6), np.linspace(0.15, 0.62, 16), np.linspace(0.63, 0.69, 5)])
    V, F = [], []
    m = 20
    top = -0.155  # shoulder height below the grip centre
    for y in ys:
        s = ss(0.0, 0.10, y)
        half = 0.018 + (0.054 - 0.018) * s
        toe = ss(0.69, 0.62, y)
        half *= 0.55 + 0.45 * np.sqrt(np.clip(toe, 0, 1)) if y > 0.62 else 1
        swell = np.exp(-((y - 0.44) / 0.16) ** 2)
        spine = (0.018 + 0.042 * swell) * (0.4 + 0.6 * s) * (0.6 + 0.4 * toe)
        edge = (0.008 + 0.020 * swell) * s * (0.6 + 0.4 * toe) + 0.006
        ring = []
        for i in range(m):
            u = i / m
            if u < 0.45:      # face, slightly crowned
                x = -1 + 2 * u / 0.45
                ring.append((x * half, -0.012 - 0.003 * (1 - x * x)))
            elif u < 0.5:
                ring.append((half, -0.012 + edge * (u - 0.45) / 0.05))
            elif u < 0.95:    # back, rising to the spine
                x = 1 - 2 * (u - 0.5) / 0.45
                ring.append((x * half, -0.012 + edge + (spine - edge) * (1 - abs(x)) ** 1.25))
            else:
                ring.append((-half, -0.012 + edge * (1 - (u - 0.95) / 0.05)))
        V += [(x, top - y, z) for x, z in ring]
    n = len(ys)
    for j in range(n - 1):
        for i in range(m):
            a, b, c, d = j * m + i, j * m + (i + 1) % m, (j + 1) * m + i, (j + 1) * m + (i + 1) % m
            F += [[a, c, b], [b, c, d]]
    for j, flip in ((0, False), (n - 1, True)):
        ctr = len(V)
        V.append(tuple(np.mean(V[j * m:(j + 1) * m], 0)))
        for i in range(m):
            t = [j * m + i, j * m + (i + 1) % m, ctr]
            F.append(t[::-1] if flip else t)
    # handle
    b0 = len(V)
    hy = np.linspace(0.155, -0.18, 24)
    k = 12
    for j, y in enumerate(hy):
        r = 0.0165 + (0.0035 if j < 2 else 0) + 0.0009 * np.sin(j * 2.1)
        for i in range(k):
            a = 2 * np.pi * i / k
            V.append((np.cos(a) * r * 0.95, y, np.sin(a) * r * 1.08))
    for j in range(len(hy) - 1):
        for i in range(k):
            a, b, c, d = b0 + j * k + i, b0 + j * k + (i + 1) % k, b0 + (j + 1) * k + i, b0 + (j + 1) * k + (i + 1) % k
            F += [[a, b, c], [b, d, c]]
    ctr = len(V)
    V.append((0, 0.160, 0))
    for i in range(k):
        F.append([b0 + (i + 1) % k, b0 + i, ctr])
    V, F = np.array(V, float), np.array(F)
    if geo.signed_volume(V, F) < 0:
        F = F[:, ::-1]

    def paint(p, n):
        y = -p[:, 1]
        blade = y > 0.152
        grain = 1 + 0.10 * (geo.noise(np.stack([p[:, 0] * 260, p[:, 1] * 6, p[:, 2] * 20], 1)) - 0.5) \
            + 0.05 * np.sin(p[:, 0] * 420 + geo.noise(p * 12) * 4)
        grip = 0.92 + 0.10 * np.sin((p[:, 1] * 130 + np.arctan2(p[:, 0], p[:, 2]) * 1.0))
        sh = np.where(blade, grain, grip)
        face, back = n[:, 2] < -0.5, n[:, 2] > 0.05
        yy = y - 0.155
        x = np.abs(p[:, 0])
        band = blade & back & (np.abs(yy - 0.27) < 0.175)
        # back: a bold lime blade graphic with dark keylines and a split chevron
        taper = 0.040 - 0.05 * np.clip(np.abs(yy - 0.27) - 0.10, 0, 1)
        chev = np.abs((yy * 1.0 + x * 1.5) % 0.115 - 0.0575) < 0.012
        st = (band & (x < taper) & ~chev) | (blade & face & (np.abs(yy - 0.135) < 0.045) & (x < 0.034) & (np.abs(yy - 0.135 + x * 0.8) > 0.006))
        dark = (band & (((x >= taper) & (x < taper + 0.006)) | (chev & (x < taper)))) | (blade & (yy > 0.676)) \
            | (blade & face & (np.abs(np.abs(yy - 0.135) - 0.050) < 0.0035) & (x < 0.036))
        scuff = 0.12 * ss(0.55, 0.8, geo.noise(p * 38)) * (np.abs(yy - 0.45) < 0.14) * face
        return sh * (1 - scuff), np.where(blade, st * 1.0, 0.0), np.where(blade, dark * 0.9, 1.0)

    W = np.ones((len(V), 1))
    return Part("bat", V, F, W, GEAR, paint, 1.0)
