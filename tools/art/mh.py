"""Loads the CC0 MakeHuman base body, morphs it into an athletic male and
reduces its 163-bone rig to the small game skeleton. Used by build_models.py."""
import json
import os

import numpy as np

SRC = os.environ.get("MAKEHUMAN_DIR", "/home/claude/art/mh/makehuman/data")

# game skeleton: name -> (parent, source joints head/tail, source bones whose weights it takes)
BONES = [
    # name, parent, head joint, tail joint, source weight bones (prefix match)
    ("pelvis", None), ("spine", "pelvis"), ("chest", "spine"), ("neck", "chest"), ("head", "neck"),
    ("claviL", "chest"), ("uarmL", "claviL"), ("farmL", "uarmL"), ("handL", "farmL"),
    ("claviR", "chest"), ("uarmR", "claviR"), ("farmR", "uarmR"), ("handR", "farmR"),
    ("thighL", "pelvis"), ("shinL", "thighL"), ("footL", "shinL"), ("toeL", "footL"),
    ("thighR", "pelvis"), ("shinR", "thighR"), ("footR", "shinR"), ("toeR", "footR"),
]
NAMES = [b[0] for b in BONES]
PARENT = [NAMES.index(b[1]) if b[1] else -1 for b in BONES]


def load_obj(path):
    v, vt, faces, groups = [], [], [], []
    g = None
    for line in open(path, encoding="utf-8", errors="ignore"):
        if line.startswith("v "):
            v.append([float(x) for x in line.split()[1:4]])
        elif line.startswith("vt "):
            vt.append([float(x) for x in line.split()[1:3]])
        elif line.startswith("g "):
            g = line.split()[1]
        elif line.startswith("f "):
            p = [t.split("/") for t in line.split()[1:]]
            faces.append(([int(t[0]) - 1 for t in p], [int(t[1]) - 1 if len(t) > 1 and t[1] else 0 for t in p]))
            groups.append(g)
    return np.array(v), np.array(vt), faces, groups


def apply_target(v, rel, w):
    p = os.path.join(SRC, "targets", rel)
    for line in open(p):
        if line.startswith("#") or not line.strip():
            continue
        i, x, y, z = line.split()
        v[int(i)] += w * np.array([float(x), float(y), float(z)])


def source_to_game(name):
    """Which game bone a MakeHuman weight bone collapses into."""
    side = "L" if name.endswith(".L") else "R" if name.endswith(".R") else ""
    n = name.split(".")[0]
    if n.startswith(("pelvis", "root", "spine05")):
        return "pelvis"
    if n.startswith(("spine04", "spine03")):
        return "spine"
    if n.startswith(("spine02", "spine01", "breast")):
        return "chest"
    if n.startswith("neck"):
        return "neck"
    if n.startswith(("clavicle", "shoulder01")):
        return "clavi" + side
    if n.startswith("upperarm"):
        return "uarm" + side
    if n.startswith("lowerarm"):
        return "farm" + side
    if n.startswith(("wrist", "finger", "metacarpal")):
        return "hand" + side
    if n.startswith("upperleg"):
        return "thigh" + side
    if n.startswith("lowerleg"):
        return "shin" + side
    if n.startswith("foot"):
        return "foot" + side
    if n.startswith("toe"):
        return "toe" + side
    return "head"  # face, eyes, jaw, tongue


def load(muscle=0.55, race=(0.45, 0.25, 0.30), height=0.35):
    v, vt, faces, groups = load_obj(os.path.join(SRC, "3dobjs/base.obj"))
    m = "macrodetails/"
    for r, w in zip(("caucasian", "african", "asian"), race):
        apply_target(v, m + "%s-male-young.target" % r, w)
    apply_target(v, m + "universal-male-young-averagemuscle-averageweight.target", 1 - muscle)
    apply_target(v, m + "universal-male-young-maxmuscle-averageweight.target", muscle)
    apply_target(v, m + "height/male-young-averagemuscle-averageweight-maxheight.target", height)
    apply_target(v, m + "proportions/male-young-averagemuscle-averageweight-idealproportions.target", 0.6)
    skel = json.load(open(os.path.join(SRC, "rigs/default.mhskel")))
    joints = {k: v[np.array(ix)].mean(0) for k, ix in skel["joints"].items()}
    bones = {k: (joints[b["head"]], joints[b["tail"]]) for k, b in skel["bones"].items()}
    wj = json.load(open(os.path.join(SRC, "rigs", skel.get("weights_file") or "default_weights.mhw")))["weights"]
    W = np.zeros((len(v), len(NAMES)))
    raw = {}
    for bone, lst in wj.items():
        gi = NAMES.index(source_to_game(bone))
        a = np.array(lst)
        ix = a[:, 0].astype(int)
        W[ix, gi] += a[:, 1]
        raw[bone] = (ix, a[:, 1])
    # metres, feet on the ground, facing -z in game space (MakeHuman faces +z)
    body = np.zeros(len(v), bool)
    for (f, _), g in zip(faces, groups):
        if g == "body":
            body[f] = True
    return dict(v=v, vt=vt, faces=faces, groups=groups, W=W, bones=bones, body=body, raw=raw, joints=joints)


if __name__ == "__main__":
    d = load()
    v = d["v"]
    b = v[d["body"]]
    print("verts", len(v), "body", d["body"].sum(), "extent", b.min(0), b.max(0))
    import collections
    print(collections.Counter(g for g in d["groups"] if not g.startswith("joint")))
    for k in ("root", "upperarm01.L", "lowerarm01.L", "wrist.L", "upperleg01.L", "lowerleg01.L", "foot.L", "head"):
        print(k, d["bones"][k])
    s = d["W"][d["body"]].sum(1)
    print("weights sum", s.min(), s.max())
