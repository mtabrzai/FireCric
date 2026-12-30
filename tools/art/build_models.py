#!/usr/bin/env python3
"""Builds the 3D player models for the TV app from the CC0 MakeHuman body.

    MAKEHUMAN_DIR=<makehuman/data> python3 tools/art/build_models.py

Writes boundary/assets/models/: one .mdl (vertices, skin weights, indices) and one
mask atlas (.png) per character and detail level, plus skeleton.bin.
Atlas channels: R = baked shading (folds + ambient occlusion), G = trim, B = accent."""
import os
import struct
import sys
import time

import numpy as np
import xatlas
from PIL import Image

import geo
import kit
import mh

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../boundary/assets/models")
SHADE = 1.35  # R channel full scale; the shader multiplies it back


def pack(parts, size):
    """UV-unwraps all parts into one atlas; returns per-part (vmap, faces, uv in 0..1)."""
    lo, hi = 2.0, 6000.0
    best = None
    for _ in range(14):
        tpu = np.sqrt(lo * hi)
        at = xatlas.Atlas()
        for p in parts:
            at.add_mesh((p.V * p.density).astype("f4"), p.F.astype("u4"), p.N.astype("f4"))
        co = xatlas.ChartOptions()
        co.max_iterations = 2
        po = xatlas.PackOptions()
        po.padding = 3 if size >= 512 else 1
        po.texels_per_unit = tpu
        po.resolution = size
        po.bilinear = True
        at.generate(co, po)
        if at.atlas_count == 1 and at.width <= size and at.height <= size:
            lo = tpu
            best = [(np.array(v), np.array(f), np.array(u) * [at.width / size, at.height / size]) for v, f, u in
                    (at[i] for i in range(len(parts)))]
        else:
            hi = tpu
        if hi / lo < 1.02:
            break
    return best


def bake(parts, uvs, size, occluders):
    img = np.zeros((size, size, 3))
    img[..., 0] = 1 / SHADE
    msk = np.zeros((size, size), bool)
    OV = np.vstack([p.V for p in occluders])
    off = np.cumsum([0] + [len(p.V) for p in occluders])[:-1]
    OF = np.vstack([p.F + o for p, o in zip(occluders, off)])
    for p, (vm, F, uv) in zip(parts, uvs):
        m, (P, N) = geo.rasterize(uv, F, size, p.V[vm], p.N[vm])
        pts, nn = P[m], N[m]
        if not len(pts):
            continue
        nn = nn / np.maximum(1e-9, np.linalg.norm(nn, axis=1, keepdims=True))
        sh, g, b = p.paint(pts, nn)
        # occlusion on a coarser set of points, spread back over the texels
        step = max(1, len(pts) // 9000)
        a = geo.ao(pts[::step], nn[::step], OV, OF, rays=64)
        a = geo.transfer(pts[::step], a[:, None], pts, k=6)[:, 0]
        a = 0.42 + 0.58 * np.clip(a, 0, 1) ** 0.85
        px = np.stack([np.clip(sh * a * 1.12, 0, SHADE) / SHADE, np.clip(g, 0, 1), np.clip(b, 0, 1)], 1)
        img[m] = px
        msk |= m
    img = geo.dilate(img, msk, 6 if size >= 512 else 3)
    return Image.fromarray((np.clip(img, 0, 1) * 255 + 0.5).astype("u1"), "RGB")


def top3(W):
    i = np.argsort(-W, 1)[:, :3]
    w = np.take_along_axis(W, i, 1)
    w /= np.maximum(1e-9, w.sum(1, keepdims=True))
    q = np.round(w * 255).astype(int)
    q[:, 0] += 255 - q.sum(1)
    return i, q


def vertex_bytes(V, N, uv, W, mat):
    n = len(V)
    a = np.zeros(n, dtype=[("p", "<f4", 3), ("n", "i1", 4), ("b", "u1", 4), ("w", "u1", 4), ("t", "<u2", 2)])
    a["p"] = V
    a["n"][:, :3] = np.clip(np.round(N * 127), -127, 127)
    if W.shape[1] > 1:
        i, q = top3(W)
        a["b"][:, :3], a["w"][:, :3] = i, q
    else:
        a["w"][:, 0] = 255
    a["b"][:, 3] = mat
    a["t"] = np.clip(np.round(uv * 65535), 0, 65535)
    return a.tobytes()


def write_mdl(path, chunks):
    """chunks: list of (name, vertex bytes, vertex count, faces)."""
    with open(path, "wb") as f:
        f.write(b"MDL1" + struct.pack("<i", len(chunks)))
        for name, vb, nv, F in chunks:
            nm = name.encode()
            f.write(struct.pack("<i", len(nm)) + nm + struct.pack("<ii", nv, F.size))
            f.write(vb)
            f.write(F.astype("<u2").tobytes())
            if F.size % 2:
                f.write(b"\0\0")


def export(name, parts, size, occ, decal=None):
    t = time.time()
    uvs = pack(parts, size)
    img = bake(parts, uvs, size, occ)
    vb, faces, base = b"", [], 0
    for p, (vm, F, uv) in zip(parts, uvs):
        vb += vertex_bytes(p.V[vm], p.N[vm], uv, p.W[vm], p.mat)
        faces.append(F + base)
        base += len(vm)
    chunks = [("body", vb, base, np.vstack(faces))]
    if decal is not None:
        V, F, W, N, uv = decal
        chunks.append(("decal", vertex_bytes(V, N, uv, W, 0), len(V), F))
    write_mdl(os.path.join(OUT, name + ".mdl"), chunks)
    img.save(os.path.join(OUT, name + ".png"), optimize=True)
    print("%-10s %5d verts %5d tris  atlas %d  %.1fs" % (name, base, sum(len(f) for f in faces), size, time.time() - t), flush=True)


def red(parts, targets):
    out = []
    for p in parts:
        k = next((v for q, v in targets.items() if p.name.startswith(q)), None)
        if k == 0:
            continue
        out.append(p.reduced(k) if k else p)
    return out


def main(only=None):
    os.makedirs(OUT, exist_ok=True)
    B = kit.Body()
    J = np.array([B.rest[n] for n in mh.NAMES])
    with open(os.path.join(OUT, "skeleton.bin"), "wb") as f:
        f.write(b"SKL1" + struct.pack("<i", len(mh.NAMES)))
        f.write(np.array(mh.PARENT, "<i4").tobytes())
        f.write(J.astype("<f4").tobytes())
        gl = {S: kit.fist_glove(B, S).frame for S in "LR"}  # where the handle runs through each rest fist
        for S in "LR":
            f.write(gl[S][0].astype("<f4").tobytes() + gl[S][1].T.astype("<f4").tobytes())
    hd = kit.head(B)
    # skull hidden by the helmet is dropped
    shirt = kit.shirt(B)
    decal = kit.back_decal(B, shirt[0])
    V, F, W, N, uv = decal
    dv, df, dw, dn, du = geo.decimate(V, F, 420, W, N, uv)
    decal = (dv, df, dw / dw.sum(1, keepdims=True), dn / np.linalg.norm(dn, axis=1, keepdims=True), np.clip(du, 0, 1))
    decal_lo = geo.decimate(V, F, 90, W, N, uv)
    trs, sho = kit.trousers(B), kit.shoes(B)
    glv = [kit.fist_glove(B, S) for S in "LR"]
    helm = kit.helmet(B, hd[0])
    pad = kit.pads(B)
    armB = kit.forearms(B, hands=False)
    hf = kit.Part("head", *geo.clip(hd[0].V, hd[0].F, np.minimum(hd[0].top - 0.060 - hd[0].V[:, 1], 9), hd[0].W), kit.SKIN, hd[0].paint, 0.8)
    bats = shirt + trs + sho + [hf, hd[1]] + armB + pad + glv + helm
    hd2 = kit.head(B, cap=True)
    arms = kit.forearms(B, hands=True)
    cap = kit.cap(B, hd2[0])
    hat = kit.cap(B, hd2[0], wide=True)
    field = shirt + trs + sho + hd2 + arms + cap
    bare = shirt + trs + sho + hd + arms
    kg = [kit.keeper_glove(B, S) for S in "LR"]
    keep = shirt + trs + sho + hd2 + armB + cap + kg + kit.pads(B, short=True)
    ush = kit.shirt(B, umpire=True)
    ump = ush + trs + sho + hd2 + arms + hat

    jobs = {
        "batsman0": (bats, dict(shirt=3000, collar=208, trousers=1500, shoe=420, head=700, eyes=100, arms=480, pad=1500,
                                glove=1500, helmet=1900, grille=768), 1024, decal),
        "batsman1": (bats, dict(shirt=720, collar=90, trousers=400, shoe=90, head=160, eyes=0, arms=150, pad=300, glove=170,
                                helmet=360, grille=200), 512, decal_lo),
        "batsman2": (bats, dict(shirt=220, collar=0, trousers=130, shoe=26, head=40, eyes=0, arms=44, pad=60, glove=40,
                                helmet=90, grille=0), 256, None),
        "fielder0": (field, dict(shirt=2400, collar=208, trousers=1600, shoe=360, head=2200, eyes=160, arms=2000, cap=900), 1024, decal),
        "fielder1": (field, dict(shirt=640, collar=90, trousers=480, shoe=80, head=420, eyes=0, arms=460, cap=200), 512, decal_lo),
        "fielder2": (field, dict(shirt=200, collar=0, trousers=170, shoe=24, head=90, eyes=0, arms=110, cap=50), 256, None),
        "bowler0": (bare, dict(shirt=2400, collar=208, trousers=1600, shoe=360, head=2400, eyes=160, arms=2000), 1024, decal),
        "keeper0": (keep, dict(shirt=2200, collar=208, trousers=1200, shoe=300, head=1400, eyes=100, arms=360, cap=700, kglove=900,
                               pad=900), 1024, decal),
        "keeper1": (keep, dict(shirt=600, collar=80, trousers=380, shoe=70, head=300, eyes=0, arms=110, cap=180, kglove=170,
                               pad=220), 512, decal_lo),
        "umpire1": (ump, dict(shirt=700, collar=90, trousers=520, shoe=80, head=460, eyes=0, arms=460, cap=300), 512, None),
    }
    for n, (parts, tg, size, dc) in jobs.items():
        if only and n not in only:
            continue
        rp = red(parts, tg)
        for p in rp:
            p.W = p.W / np.maximum(1e-9, p.W.sum(1, keepdims=True))
        export(n, rp, size, rp, dc)
    if not only or "bat" in only:
        b = kit.bat()
        export("bat", [b], 256, [b])


if __name__ == "__main__":
    main(sys.argv[1:])
