"""Mesh helpers for the model builder: clipping, smoothing, SDF meshing, baking."""
import numpy as np
import scipy.sparse as sp
from scipy.spatial import cKDTree


def normals(V, F):
    n = np.zeros_like(V)
    a, b, c = V[F[:, 0]], V[F[:, 1]], V[F[:, 2]]
    fn = np.cross(b - a, c - a)
    for i in range(3):
        np.add.at(n, F[:, i], fn)
    return n / np.maximum(1e-12, np.linalg.norm(n, axis=1, keepdims=True))


def compact(V, F, *attrs):
    u, inv = np.unique(F.ravel(), return_inverse=True)
    return (V[u], inv.reshape(F.shape)) + tuple(a[u] for a in attrs)


def clip(V, F, f, *attrs):
    """Keeps the part of the surface where f >= 0, cutting triangles exactly on f = 0."""
    V = [*V]
    f = [*f]
    A = [[*a] for a in attrs]
    cache = {}
    out = []

    def mid(i, j):
        k = (min(i, j), max(i, j))
        if k not in cache:
            t = f[i] / (f[i] - f[j])
            V.append(V[i] * (1 - t) + V[j] * t)
            f.append(0.0)
            for a in A:
                a.append(a[i] * (1 - t) + a[j] * t)
            cache[k] = len(V) - 1
        return cache[k]

    for tri in F:
        s = [f[i] >= 0 for i in tri]
        n = sum(s)
        if n == 3:
            out.append(list(tri))
        elif n == 0:
            continue
        else:
            k = s.index(True) if n == 1 else s.index(False)
            a, b, c = tri[k], tri[(k + 1) % 3], tri[(k + 2) % 3]
            ab, ac = mid(a, b), mid(a, c)
            if n == 1:
                out.append([a, ab, ac])
            else:
                out += [[ab, b, c], [ab, c, ac]]
    r = compact(np.array(V), np.array(out, int), *[np.array(a) for a in A])
    return r


def lap(F, n):
    i = np.concatenate([F[:, 0], F[:, 1], F[:, 2], F[:, 1], F[:, 2], F[:, 0]])
    j = np.concatenate([F[:, 1], F[:, 2], F[:, 0], F[:, 0], F[:, 1], F[:, 2]])
    m = sp.coo_matrix((np.ones(len(i)), (i, j)), (n, n)).tocsr()
    m.data[:] = 1
    d = np.asarray(m.sum(1)).ravel()
    return sp.diags(1 / np.maximum(d, 1)) @ m


def boundary(F):
    e = np.sort(np.concatenate([F[:, [0, 1]], F[:, [1, 2]], F[:, [2, 0]]]), 1)
    u, c = np.unique(e, axis=0, return_counts=True)
    return u[c == 1]


def smooth(X, L, it, lam=0.5, pin=None):
    X = X.copy()
    for _ in range(it):
        Y = X + lam * (L @ X - X)
        if pin is not None:
            Y[pin] = X[pin]
        X = Y
    return X


def subdivide(V, F, *attrs):
    e = {}
    V, A = [*V], [[*a] for a in attrs]
    out = []

    def m(i, j):
        k = (min(i, j), max(i, j))
        if k not in e:
            V.append((V[i] + V[j]) / 2)
            for a in A:
                a.append((a[i] + a[j]) / 2)
            e[k] = len(V) - 1
        return e[k]

    for a, b, c in F:
        ab, bc, ca = m(a, b), m(b, c), m(c, a)
        out += [[a, ab, ca], [b, bc, ab], [c, ca, bc], [ab, bc, ca]]
    return (np.array(V), np.array(out)) + tuple(np.array(a) for a in A)


def transfer(src, val, dst, k=6):
    d, i = cKDTree(src).query(dst, k=k)
    w = 1 / (d + 1e-4) ** 2
    w /= w.sum(1, keepdims=True)
    return (val[i] * w[..., None]).sum(1)


def sdf_mesh(fn, lo, hi, step):
    from skimage.measure import marching_cubes
    ax = [np.arange(l, h + step, step) for l, h in zip(lo, hi)]
    G = np.stack(np.meshgrid(*ax, indexing="ij"), -1)
    v = fn(G.reshape(-1, 3)).reshape(G.shape[:3])
    V, F, _, _ = marching_cubes(v, 0.0, spacing=(step,) * 3)
    V = V + np.array(lo)
    F = F[:, ::-1]
    if signed_volume(V, F) < 0:
        F = F[:, ::-1]
    return V, F


def signed_volume(V, F):
    a, b, c = V[F[:, 0]], V[F[:, 1]], V[F[:, 2]]
    return (np.cross(a, b) * c).sum() / 6


def smin(a, b, k):
    h = np.clip(0.5 + 0.5 * (b - a) / k, 0, 1)
    return b * (1 - h) + a * h - k * h * (1 - h)


def smax(a, b, k):
    return -smin(-a, -b, k)


def sd_capsule(p, a, b, r):
    a, b = np.asarray(a, float), np.asarray(b, float)
    pa, ba = p - a, b - a
    h = np.clip(pa @ ba / (ba @ ba), 0, 1)
    return np.linalg.norm(pa - h[:, None] * ba, axis=1) - r


def sd_ellipsoid(p, c, r):
    q = (p - np.asarray(c, float)) / np.asarray(r, float)
    k0 = np.linalg.norm(q, axis=1)
    k1 = np.linalg.norm(q / np.asarray(r, float), axis=1)
    return k0 * (k0 - 1) / np.maximum(k1, 1e-9)


def sd_box(p, c, h, r=0.0):
    q = np.abs(p - np.asarray(c, float)) - np.asarray(h, float) + r
    return np.linalg.norm(np.maximum(q, 0), axis=1) + np.minimum(q.max(1), 0) - r


def decimate(V, F, target, *attrs, agg=4):
    if len(F) <= target:
        return (V, F) + attrs
    import fast_simplification
    # open edges (hems, cuffs) are pinned by tall temporary fins standing on them
    e = boundary(F)
    n0 = len(V)
    V2, F2, goal = V, F, target
    if len(e):
        N = normals(V, F)
        top = (V[e[:, 0]] + V[e[:, 1]]) / 2 + (N[e[:, 0]] + N[e[:, 1]]) * 6.0
        fins = np.stack([e[:, 0], e[:, 1], n0 + np.arange(len(e))], 1)
        V2, F2 = np.vstack([V, top]), np.vstack([F, fins])
        goal = int(target + len(e) * min(1.0, 2.2 * np.sqrt(target / len(F))))
    v2, f2 = fast_simplification.simplify(V2.astype("f4"), F2.astype("i4"), target_count=int(goal), agg=agg)
    v2 = v2.astype(float)
    far = np.abs(v2).max(1) > 3.0
    ok = (f2[:, 0] != f2[:, 1]) & (f2[:, 1] != f2[:, 2]) & (f2[:, 0] != f2[:, 2]) & ~far[f2].any(1)
    v2, f2 = compact(v2, f2[ok])
    out = [transfer(V, a, v2, k=3) for a in attrs]
    return (v2, f2) + tuple(out)


# ------------------------------------------------------------------ noise
def _hash(i):
    i = i.astype(np.int64)
    h = (i[..., 0] * 374761393 + i[..., 1] * 668265263 + i[..., 2] * 2147483647) & 0xFFFFFFFF
    h = ((h ^ (h >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((h ^ (h >> 16)) & 0xFFFF) / 65535.0


def noise(p):
    i = np.floor(p)
    f = p - i
    f = f * f * (3 - 2 * f)
    r = 0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (f[..., 0] if dx else 1 - f[..., 0]) * (f[..., 1] if dy else 1 - f[..., 1]) \
                    * (f[..., 2] if dz else 1 - f[..., 2])
                r = r + w * _hash(i + np.array([dx, dy, dz]))
    return r


def ridged(p):
    return 1 - np.abs(2 * noise(p) - 1)


# ------------------------------------------------------------------ texture baking
def rasterize(uv, F, size, *attrs):
    """Per-texel interpolated attributes for a UV-unwrapped mesh. Returns mask, [images]."""
    P = uv * size - 0.5
    mask = np.zeros((size, size), bool)
    out = [np.zeros((size, size, a.shape[1])) for a in attrs]
    for t in F:
        a, b, c = P[t]
        lo = np.maximum(np.floor(np.min([a, b, c], 0)).astype(int), 0)
        hi = np.minimum(np.ceil(np.max([a, b, c], 0)).astype(int) + 1, size)
        if (hi <= lo).any():
            continue
        X, Y = np.meshgrid(np.arange(lo[0], hi[0]), np.arange(lo[1], hi[1]))
        d = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1])
        if abs(d) < 1e-9:
            continue
        w1 = ((X - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (Y - a[1])) / d
        w2 = ((b[0] - a[0]) * (Y - a[1]) - (X - a[0]) * (b[1] - a[1])) / d
        w0 = 1 - w1 - w2
        e = -0.02
        s = (w0 >= e) & (w1 >= e) & (w2 >= e)
        if not s.any():
            continue
        ys, xs = Y[s], X[s]
        mask[ys, xs] = True
        for o, at in zip(out, attrs):
            o[ys, xs] = w0[s][:, None] * at[t[0]] + w1[s][:, None] * at[t[1]] + w2[s][:, None] * at[t[2]]
    return mask, out


def dilate(img, mask, n=6):
    """Bleeds colours outwards past chart edges so mipmaps don't pick up the background."""
    img, mask = img.copy(), mask.copy()
    for _ in range(n):
        acc = np.zeros_like(img)
        cnt = np.zeros(mask.shape)
        for dy, dx in ((0, 1), (1, 0), (0, -1), (-1, 0), (1, 1), (-1, -1), (1, -1), (-1, 1)):
            m = np.roll(mask, (dy, dx), (0, 1))
            acc += np.roll(img, (dy, dx), (0, 1)) * m[..., None]
            cnt += m
        new = ~mask & (cnt > 0)
        img[new] = acc[new] / cnt[new][:, None]
        mask |= new
    return img


def ao(P, N, V, F, rays=48, dist=0.6, seed=1):
    import trimesh
    m = trimesh.Trimesh(V, F, process=False)
    inter = trimesh.ray.ray_pyembree.RayMeshIntersector(m) if trimesh.ray.has_embree else m.ray
    rng = np.random.default_rng(seed)
    acc = np.zeros(len(P))
    for _ in range(rays):
        d = rng.normal(size=(len(P), 3))
        d /= np.linalg.norm(d, axis=1, keepdims=True)
        d = N + d * 0.98
        d /= np.linalg.norm(d, axis=1, keepdims=True)
        hit = inter.intersects_first(P + N * 0.004, d)
        far = hit < 0
        acc += far
    return acc / rays
