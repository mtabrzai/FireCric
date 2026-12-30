#!/usr/bin/env python3
"""All body animation for the TV app: motion-captured running and walking (CMU, free for
any use) plus hand-keyed cricket actions. Characters face -z; times are seconds.

    CMU_DIR=<cmu-mocap/data> python3 tools/art/clips.py [--sheet out_dir]

Writes boundary/assets/models/anims.bin."""
import os
import struct
import sys

import numpy as np

import kit
import mh
import rig as R
from rig import E, I, Keys, bake, blend

CMU = os.environ.get("CMU_DIR", "/home/claude/art/cmu/data")
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../boundary/assets/models/anims.bin")
FPS = 30


# ------------------------------------------------------------- captured gaits
def gait(r, path, cycle, start, frames, amp=1.0):
    """Cuts one stride cycle, straightens it, removes travel and makes it loop."""
    ps, dt = R.retarget(r, os.path.join(CMU, path), 4)
    a = ps[start:start + cycle + 1]
    d = a[-1].root - a[0].root
    speed = np.linalg.norm(d[[0, 2]]) / (cycle * dt)
    yaw = np.arctan2(-d[0], -d[2])
    a = [R.turn(p, -yaw, a[0].root) for p in a]
    out = []
    for i in range(frames):
        u = i * cycle / frames
        k = int(u)
        p = blend(a[k], a[min(k + 1, cycle)], u - k)
        w = i / frames  # spread the end-to-start mismatch over the loop
        fix = blend(p, a[0], 0)
        for b in range(len(R.N)):
            err = a[0].R[b] @ a[-1].R[b].T
            fix.R[b] = R.mix(np.eye(3), err, w) @ p.R[b]
        y = p.root[1] + (a[0].root[1] - a[-1].root[1]) * w
        fix.root = np.array([0, y, 0])
        out.append(fix.fk())
    lo = min(R.ground(p, r) for p in out)
    for p in out:
        p.root[1] -= lo
        p.fk()
    return out, speed, cycle * dt


def lean_run(ps, deg):
    """Sprint posture: tips the trunk forward a touch and drives the arms."""
    out = []
    for p in ps:
        q = p.copy()
        T = E(0, deg, 0)
        for n in ("spine", "chest", "neck", "head", "claviL", "claviR", "uarmL", "uarmR", "farmL", "farmR", "handL", "handR"):
            k = 0.4 if n in ("head", "neck") else 1.0
            q.R[I[n]] = E(0, deg * k, 0) @ p.R[I[n]]
        out.append(q.fk())
    return out


# ------------------------------------------------------------- keyed actions
def stand(K, t, **kw):
    return K.at(t, **kw)


REST = dict(pel=(0, -0.012, 0), pr=(0, 0, 0), ch=(0, 3, 0), hL=(-0.16, -0.95, -0.10), hR=(0.16, -0.95, -0.10),
            eL=(-0.6, -0.2, 0.8), eR=(0.6, -0.2, 0.8), fL=(-0.14, 0, 0.02), fR=(0.14, 0, -0.02), aL=(8, 0, 0), aR=(-8, 0, 0))


def act_idle():
    K = Keys()
    for t, b, s in ((0, 0, 0), (1.2, 0.006, 1.2), (2.4, 0, 0), (3.6, 0.006, -1.2), (4.8, 0, 0)):
        d = dict(REST)
        d["pel"] = (0.012 * s, -0.012 + b, 0)
        d["ch"] = (s * 1.5, 3 - b * 300, -s)
        d["hd"] = (s * 6, 0, 0)
        K.at(t, **d)
    return K, 0, 4.8, True


def act_hips():
    """Hands on hips between balls."""
    K = Keys()
    for t, b, s in ((0, 0, 0), (1.5, 0.006, 1), (3.0, 0, 0)):
        d = dict(REST)
        d.update(pel=(0.02, -0.018 + b, 0), pr=(0, 0, 3), ch=(0, 2 - b * 300, -4), hL=(-0.20, -0.72, -0.10), hR=(0.20, -0.72, -0.10),
                 eL=(-1, 0.1, 0.5), eR=(1, 0.1, 0.5), hd=(s * 10, 0, 0), fL=(-0.18, 0, 0), fR=(0.15, 0, -0.06), aL=(18, 0, 0))
        K.at(t, **d)
    return K, 0, 3.0, True


def crouch(depth=0.26, lean=48, hands=(0.10, -0.62, -0.62), spread=0.26, look=20):
    return dict(pel=(0, -depth, 0.10 + depth * 0.45), pr=(0, lean * 0.55, 0), ch=(0, lean * 0.45, 0), look=(0, 4, 0),
                hL=(-hands[0], hands[1], hands[2]), hR=hands, eL=(-0.8, -0.3, 0.6), eR=(0.8, -0.3, 0.6),
                fL=(-spread, 0, 0.0), fR=(spread, 0, 0.0), aL=(16, 0, 0), aR=(-16, 0, 0), kL=(-0.45, 0, -1), kR=(0.45, 0, -1))


def act_ready():
    """Walks in two paces, then sinks into the ready crouch as the ball is bowled (t = 0)."""
    K = Keys()
    a = dict(REST)
    a.update(look=(0, 2, 0), kL=(-0.12, 0, -1), kR=(0.12, 0, -1))
    K.at(-1.3, **a)
    K.at(-1.05, fL=(-0.14, 0.10, -0.12), aL=(8, -12, 0), fR=(0.14, 0, 0.12))
    K.at(-0.8, fL=(-0.15, 0, -0.30), aL=(8, 0, 0), fR=(0.14, 0.02, 0.22), pel=(0, -0.03, -0.12))
    K.at(-0.55, fR=(0.14, 0.10, -0.12), aR=(-8, -12, 0), fL=(-0.18, 0, -0.18))
    c = crouch()
    K.at(-0.25, **c)
    c2 = crouch(0.30)
    K.at(0.15, **c2)
    c3 = crouch(0.25)
    K.at(0.55, **c3)
    return K, -1.3, 0.55, False


def act_crouch():
    K = Keys()
    for t, d in ((0, 0.25), (0.5, 0.262), (1.0, 0.25)):
        K.at(t, **crouch(d))
    return K, 0, 1.0, True


def act_keeper():
    """Wicketkeeper squat: gloves together by the turf, watching the ball."""
    K = Keys()
    for t, dy in ((0, 0), (0.7, 0.008), (1.4, 0)):
        K.at(t, pel=(0, -0.62 + dy, 0.20), pr=(0, 36, 0), ch=(0, 16, 0), look=(0, -4, 0), hL=(0.10, -0.66, -0.62), hR=(-0.10, -0.66, -0.62),
             eL=(-1.0, 0.0, 0.2), eR=(1.0, 0.0, 0.2), wL=(20, 40, 0), wR=(-20, 40, 0),
             fL=(-0.24, 0, -0.02), fR=(0.24, 0, -0.02), aL=(24, 14, 14), aR=(-24, 14, 14), kL=(-0.8, 0.1, -1), kR=(0.8, 0.1, -1))
    return K, 0, 1.4, True


def act_keeper_up():
    """Keeper rises, takes the ball in front of his chest and whips it to the stumps."""
    K = Keys()
    k, *_ = act_keeper()
    for c, tr in k.tr.items():
        K.at(0, **{c: tr[0][1]})
    K.at(0.22, pel=(0, -0.22, 0.06), pr=(0, 18, 0), ch=(0, 12, 0), look=(0, 4, 0), hL=(0.16, -0.40, -0.80), hR=(-0.16, -0.40, -0.80),
         eL=(-1, -0.4, 0.2), eR=(1, -0.4, 0.2), wL=(20, 10, 0), wR=(-20, 10, 0), aL=(16, 0, 0), aR=(-16, 0, 0), kL=(-0.4, 0, -1), kR=(0.4, 0, -1))
    K.at(0.42, hL=(0.18, -0.46, -0.62), hR=(-0.18, -0.46, -0.62), pel=(0, -0.20, 0.08))
    K.at(0.62, hL=(0.14, -0.50, -0.84), hR=(-0.14, -0.50, -0.84), pel=(0, -0.24, -0.08), pr=(0, 26, 0))
    K.at(0.95, pel=(0, -0.06, 0), pr=(0, 5, 0), ch=(0, 4, 0), hL=(0.05, -0.55, -0.55), hR=(-0.05, -0.55, -0.55))
    return K, 0, 0.95, False


def act_bowl_fast():
    """Right-arm quick: gather, bound, delivery stride, release at t = 0, follow-through."""
    K = Keys()
    # run-in stride leading to the take-off
    K.at(-0.92, pel=(0, -0.05, 0.0), pr=(0, 10, 0), ch=(0, 6, 0), look=(0, 2, 0), fL=(-0.10, 0.18, 0.62), aL=(0, 60, 0), fR=(0.10, 0.02, -0.30), aR=(0, -8, 0),
         hL=(-0.12, -0.55, -0.45), hR=(0.10, -0.62, 0.10), eL=(-0.5, -0.4, 0.8), eR=(0.6, -0.2, 0.8), kL=(-0.1, 0, -1), kR=(0.1, 0, -1), hs=0)
    K.at(-0.72, pel=(0, -0.08, -0.02), pr=(-6, 6, 0), fL=(-0.10, 0.0, -0.20), aL=(0, 0, 0), fR=(0.10, 0.30, 0.42), aR=(0, 50, 0),
         hL=(-0.10, -0.40, -0.55), hR=(0.12, -0.50, -0.25))
    # bound: both hands rise, body turns side-on in the air
    K.at(-0.50, pel=(0, 0.16, 0.05), pr=(-38, -4, 0), ch=(-22, -6, 0), look=(0, 0, 0), fL=(-0.12, 0.30, 0.30), aL=(-20, 38, 0),
         fR=(0.06, 0.52, -0.10), aR=(-60, 10, 0), hL=(-0.02, 0.55, -0.55), hR=(0.02, -0.18, -0.42), eL=(-0.9, -0.3, 0.2), eR=(0.8, -0.6, 0.2),
         kR=(0.5, 0, -1), kL=(-0.1, 0, -1), hs=-40)
    # back foot lands
    K.at(-0.27, pel=(0.02, -0.06, 0.30), pr=(-62, -12, 0), ch=(-20, -12, -8), fR=(0.06, 0.0, 0.42), aR=(-72, 0, 0), fL=(-0.05, 0.42, -0.35), aL=(-14, 8, 0),
         hL=(-0.02, 0.86, -0.42), hR=(0.12, -0.55, 0.10), eR=(0.6, 0.2, 0.8), kR=(0.8, 0, -0.6), hs=-55)
    # front foot reaches out, arm swings back
    K.at(-0.12, pel=(0.0, -0.17, -0.16), pr=(-44, -2, 0), ch=(-10, -8, -10), fL=(-0.04, 0.0, -0.86), aL=(-6, -10, 0), fR=(0.06, 0.02, 0.44), aR=(-60, 18, 10),
         hL=(-0.10, 0.10, -0.86), hR=(0.18, -0.42, 0.86), eR=(0.4, 0.9, 0.2), hs=-40)
    # keep the bowling arm straight through the swing
    K.at(-0.06, hR=(0.24, 0.30, 0.90))
    K.at(-0.03, hR=(0.24, 0.72, 0.62))
    K.at(0.05, hR=(0.10, 0.72, -0.66))
    # release: arm vertical, trunk over a braced front leg
    K.at(0.0, pel=(-0.05, -0.12, -0.52), pr=(6, 16, -6), ch=(16, 14, -16), look=(0, 0, 0), fL=(-0.04, 0.0, -0.86), aL=(0, 0, 0), fR=(0.12, 0.16, 0.22), aR=(-30, 50, 20),
         hL=(-0.22, -0.60, 0.05), hR=(0.20, 0.965, -0.16), eL=(-0.8, 0, 0.6), eR=(0.5, 0.2, 0.9), kR=(0.4, 0, -1), hs=0)
    K.at(0.10, pel=(-0.06, -0.17, -0.78), pr=(22, 32, -8), ch=(20, 22, -14), fR=(0.12, 0.34, -0.10), aR=(-10, 60, 0), fL=(-0.04, 0.0, -0.86),
         hR=(-0.06, 0.05, -0.97), hL=(-0.24, -0.60, 0.40))
    # arm finishes across the left hip, right leg drives through
    K.at(0.26, pel=(-0.04, -0.20, -1.20), pr=(30, 40, -4), ch=(22, 20, -8), fR=(0.14, 0.10, -1.32), aR=(6, 5, 0), fL=(-0.06, 0.04, -0.80), aL=(6, 34, 14),
         hR=(-0.62, -0.60, -0.36), hL=(-0.20, -0.30, 0.72), eR=(0.6, 0.2, -0.4))
    K.at(0.46, pel=(0.0, -0.13, -1.72), pr=(16, 24, 0), ch=(8, 10, 0), fR=(0.12, 0.0, -1.52), aR=(0, 0, 0), fL=(-0.10, 0.28, -1.40), aL=(4, 48, 0),
         hR=(-0.20, -0.72, -0.35), hL=(-0.22, -0.72, 0.20), eR=(0.7, -0.2, 0.6))
    K.at(0.70, pel=(0.0, -0.09, -2.12), pr=(4, 14, 0), ch=(0, 6, 0), fL=(-0.12, 0.0, -2.22), aL=(0, 0, 0), fR=(0.14, 0.06, -1.70), aR=(0, 28, 10),
         hR=(0.14, -0.80, -0.30), hL=(-0.16, -0.80, -0.20))
    K.at(1.0, pel=(0, -0.10, -2.36), pr=(0, 16, 0), ch=(0, 8, 0), fR=(0.18, 0.0, -2.36), aR=(-8, 0, 0), fL=(-0.18, 0.0, -2.26), aL=(8, 0, 0),
         hL=(-0.16, -0.72, -0.40), hR=(0.16, -0.72, -0.40), eL=(-0.7, -0.2, 0.6))
    return K, -0.92, 1.0, False


def act_bowl_spin():
    """Slow bowler: short stride in, high arm, ripping finish."""
    K = Keys()
    K.at(-0.95, pel=(0, -0.04, 0), pr=(0, 6, 0), ch=(0, 4, 0), look=(0, 2, 0), fL=(-0.10, 0.10, 0.36), aL=(0, 30, 0), fR=(0.10, 0.0, -0.16),
         hL=(0.02, -0.40, -0.50), hR=(-0.02, -0.40, -0.50), eL=(-0.8, -0.3, 0.5), eR=(0.8, -0.3, 0.5), kL=(-0.1, 0, -1), kR=(0.1, 0, -1), hs=0, aR=(0, 0, 0))
    K.at(-0.70, pel=(0, -0.05, -0.05), pr=(-14, 4, 0), fL=(-0.10, 0.0, -0.24), aL=(-4, 0, 0), fR=(0.10, 0.20, 0.20), aR=(-20, 30, 0),
         hL=(-0.02, -0.10, -0.62), hR=(0.02, -0.30, -0.45))
    K.at(-0.42, pel=(0.01, -0.03, -0.18), pr=(-52, -6, 0), ch=(-14, -6, -4), fR=(0.06, 0.0, -0.10), aR=(-62, 0, 0), fL=(-0.08, 0.34, -0.28), aL=(-10, 10, 0),
         hL=(-0.04, 0.74, -0.52), hR=(0.12, -0.52, 0.16), eL=(-0.9, -0.2, 0.2), eR=(0.7, 0.1, 0.8), kR=(0.7, 0, -0.7), hs=-45)
    K.at(-0.16, pel=(0.0, -0.11, -0.48), pr=(-30, 0, 0), ch=(-8, -4, -8), fL=(-0.06, 0.0, -0.96), aL=(-6, -8, 0), fR=(0.06, 0.02, -0.06), aR=(-50, 16, 10),
         hL=(-0.12, 0.16, -0.84), hR=(0.24, -0.30, 0.88), eR=(0.4, 0.9, 0.2), hs=-30)
    K.at(-0.08, hR=(0.28, 0.30, 0.88))
    K.at(-0.04, hR=(0.28, 0.72, 0.60))
    K.at(0.06, hR=(0.12, 0.70, -0.68))
    K.at(0.0, pel=(-0.04, -0.07, -0.78), pr=(6, 10, -4), ch=(14, 10, -12), fL=(-0.06, 0.0, -0.96), aL=(0, 0, 0), fR=(0.10, 0.10, -0.24), aR=(-30, 44, 20),
         hL=(-0.22, -0.60, -0.05), hR=(0.26, 0.95, -0.12), eR=(0.5, 0.2, 0.9), eL=(-0.8, 0, 0.6), kR=(0.3, 0, -1), hs=0)
    K.at(0.13, pel=(-0.04, -0.10, -1.00), pr=(24, 22, -4), ch=(18, 14, -8), hR=(-0.16, -0.10, -0.94), hL=(-0.24, -0.62, 0.36), fR=(0.12, 0.26, -0.72), aR=(-8, 46, 0))
    K.at(0.34, pel=(0, -0.10, -1.22), pr=(18, 20, 0), ch=(12, 10, 0), hR=(-0.44, -0.66, -0.40), hL=(-0.20, -0.66, 0.30), fR=(0.14, 0.0, -1.42), aR=(0, 0, 0), fL=(-0.10, 0.03, -0.94), aL=(4, 24, 10))
    K.at(0.72, pel=(0, -0.12, -1.42), pr=(0, 18, 0), ch=(0, 10, 0), hR=(0.14, -0.70, -0.44), hL=(-0.14, -0.70, -0.44), fL=(-0.18, 0.0, -1.38), aL=(8, 0, 0), eR=(0.7, -0.2, 0.6))
    return K, -0.95, 0.72, False


def act_pickup():
    """On the run: bend, scoop one-handed, straighten into a throwing position."""
    K = Keys()
    K.at(0.0, pel=(0, -0.06, 0), pr=(0, 14, 0), ch=(0, 8, 0), look=(0, 24, 0), fL=(-0.12, 0.02, -0.34), fR=(0.12, 0.16, 0.36), aR=(0, 44, 0), aL=(0, 0, 0),
         hL=(-0.10, -0.60, -0.50), hR=(0.16, -0.80, -0.10), eL=(-0.6, -0.3, 0.7), eR=(0.7, -0.1, 0.6), kL=(-0.2, 0, -1), kR=(0.2, 0, -1), hs=0)
    K.at(0.20, pel=(0.02, -0.40, -0.10), pr=(8, 52, 0), ch=(4, 24, 0), look=(0, 40, 0), fR=(0.16, 0.0, -0.36), aR=(-16, 0, 0), fL=(-0.16, 0.03, 0.30), aL=(4, 36, 20),
         hR=(0.02, -0.90, -0.42), hL=(-0.24, -0.62, -0.30), kR=(0.5, 0, -1))
    K.at(0.34, pel=(0.02, -0.38, -0.12), hR=(0.02, -0.92, -0.34), pr=(4, 54, 0))
    K.at(0.62, pel=(0, -0.10, -0.12), pr=(-50, 0, 0), ch=(-16, -6, 0), look=(0, 0, 0), fL=(-0.06, 0.0, -0.44), aL=(-10, 0, 0), fR=(0.10, 0.0, 0.22), aR=(-66, 0, 0),
         hR=(0.44, 0.10, 0.46), hL=(-0.10, -0.10, -0.86), eR=(0.4, -0.5, 0.8), hs=-30)
    return K, 0, 0.62, False


def act_throw():
    """Flat overarm throw; the ball leaves at t = 0."""
    K = Keys()
    K.at(-0.46, pel=(0, -0.08, 0.06), pr=(-56, -4, 0), ch=(-18, -6, 0), look=(0, 0, 0), fL=(-0.06, 0.10, -0.24), aL=(-8, 0, 0), fR=(0.10, 0.0, 0.26), aR=(-70, 0, 0),
         hR=(0.40, 0.06, 0.55), hL=(-0.10, 0.00, -0.88), eR=(0.4, -0.5, 0.8), eL=(-0.8, -0.3, 0.3), kR=(0.6, 0, -0.8), kL=(-0.1, 0, -1), hs=-40)
    K.at(-0.18, pel=(0, -0.14, -0.10), pr=(-40, -4, 0), ch=(-20, -8, 0), fL=(-0.06, 0.0, -0.66), aL=(0, 0, 0), fR=(0.10, 0.0, 0.28), aR=(-60, 12, 8),
         hR=(0.44, 0.34, 0.52), hL=(-0.14, -0.05, -0.80), eR=(0.5, -0.6, 0.5), hs=-34)
    K.at(-0.06, pel=(-0.02, -0.12, -0.28), pr=(0, 8, -4), ch=(6, 2, -10), hR=(0.40, 0.52, 0.28), hL=(-0.30, -0.40, -0.30), eR=(0.9, -0.1, -0.2), hs=0)
    K.at(0.0, pel=(-0.03, -0.12, -0.36), pr=(14, 16, -4), ch=(14, 12, -12), hR=(0.24, 0.66, -0.52), hL=(-0.32, -0.50, 0.0), eR=(0.9, 0.2, -0.1), fR=(0.12, 0.10, 0.12), aR=(-30, 46, 16))
    K.at(0.16, pel=(-0.03, -0.18, -0.58), pr=(32, 34, -4), ch=(18, 20, -6), hR=(-0.44, -0.40, -0.72), hL=(-0.24, -0.50, 0.40), eR=(0.7, 0.4, -0.3), fR=(0.14, 0.18, -0.34), aR=(-6, 50, 0))
    K.at(0.42, pel=(0, -0.10, -0.80), pr=(6, 16, 0), ch=(4, 8, 0), hR=(-0.02, -0.80, -0.36), hL=(-0.16, -0.80, -0.20), fR=(0.16, 0.0, -0.98), aR=(-6, 0, 0), fL=(-0.10, 0.02, -0.68), aL=(6, 14, 6), eR=(0.7, -0.2, 0.6))
    return K, -0.46, 0.42, False


def act_catch_high():
    """Settles under a skier, takes it above the eyes (t = 0) and draws it to his chest."""
    K = Keys()
    K.at(-0.7, pel=(0, -0.06, 0), pr=(0, 0, 0), ch=(0, -6, 0), look=(0, -34, 0), hL=(-0.10, -0.40, -0.60), hR=(0.10, -0.40, -0.60), eL=(-0.9, -0.5, 0.2), eR=(0.9, -0.5, 0.2),
         fL=(-0.18, 0, 0.02), fR=(0.18, 0, -0.10), aL=(10, 0, 0), aR=(-10, 0, 0))
    K.at(-0.25, hL=(0.12, 0.46, -0.52), hR=(-0.12, 0.46, -0.52), look=(0, -40, 0), pel=(0, -0.10, 0), ch=(0, -10, 0))
    K.at(0.0, hL=(0.16, 0.52, -0.50), hR=(-0.16, 0.52, -0.50), pel=(0, -0.10, 0.02))
    K.at(0.20, hL=(0.20, -0.10, -0.42), hR=(-0.20, -0.10, -0.42), pel=(0, -0.24, 0.08), pr=(0, 8, 0), ch=(0, 12, 0), look=(0, 14, 0))
    K.at(0.55, hL=(0.16, -0.30, -0.40), hR=(-0.16, -0.30, -0.40), pel=(0, -0.12, 0.02), pr=(0, 2, 0), ch=(0, 4, 0), look=(0, 0, 0))
    return K, -0.7, 0.55, False


def act_catch_low():
    K = Keys()
    K.at(-0.35, **crouch(0.22))
    K.at(-0.35, hs=0)
    K.at(0.0, pel=(0, -0.40, 0.12), pr=(0, 40, 0), ch=(0, 20, 0), look=(0, 16, 0), hL=(0.10, -0.72, -0.62), hR=(-0.10, -0.72, -0.62), eL=(-0.9, -0.2, 0.3), eR=(0.9, -0.2, 0.3),
         fL=(-0.28, 0, 0), fR=(0.28, 0, 0), kL=(-0.6, 0, -1), kR=(0.6, 0, -1), aL=(20, 0, 0), aR=(-20, 0, 0))
    K.at(0.18, pel=(0, -0.36, 0.14), hL=(0.18, -0.55, -0.42), hR=(-0.18, -0.55, -0.42))
    K.at(0.55, pel=(0, -0.08, 0.02), pr=(0, 4, 0), ch=(0, 6, 0), look=(0, 0, 0), hL=(0.16, -0.32, -0.42), hR=(-0.16, -0.32, -0.42), kL=(-0.2, 0, -1), kR=(0.2, 0, -1))
    return K, -0.35, 0.55, False


def act_dive(sg):
    """Full-length dive to one side (sg +1 = right hand); hands reach the ball at t = 0."""
    s = sg
    A, B = ("R", "L") if sg > 0 else ("L", "R")
    K = Keys()

    def k(t, **c):
        d = {}
        for n, v in c.items():
            v = np.atleast_1d(np.array(v, float))
            if n[-1] in "AB" and n[0] in "hefakw":
                n = n[0] + (A if n[-1] == "A" else B)
                v = v * ([s, 1, 1] if n[0] != "a" else [-s, 1, 1])
            elif n == "pel":
                v = v * [s, 1, 1]
            elif n in ("pr", "ch", "look"):
                v = v * [-s, 1, s]
            d[n] = v
        K.at(t, **d)

    k(-0.42, pel=(0, -0.20, 0), pr=(10, 24, 0), ch=(4, 14, 0), look=(10, 10, 0), hA=(0.25, -0.6, -0.5), hB=(-0.10, -0.6, -0.5), eA=(0.8, -0.2, 0.4), eB=(-0.8, -0.2, 0.4),
      fA=(0.24, 0, 0), fB=(-0.24, 0, 0), aA=(16, 0, 0), aB=(-16, 0, 0), kA=(0.4, 0, -1), kB=(-0.4, 0, -1))
    k(-0.20, pel=(0.42, -0.30, -0.04), pr=(18, 20, 44), ch=(6, 8, 14), look=(14, 6, 22), hA=(0.80, 0.05, -0.45), hB=(0.55, 0.10, -0.55), fA=(0.36, 0.02, 0), aA=(30, 20, 10), fB=(-0.10, 0.10, 0.02), aB=(0, 30, 10))
    k(0.0, pel=(1.02, -0.72, -0.06), pr=(14, 12, 80), ch=(4, 4, 6), look=(10, 4, 50), hA=(0.92, 0.10, -0.32), hB=(0.72, 0.42, -0.44), fA=(0.22, 0.12, 0.10), aA=(40, 60, 0), fB=(0.04, 0.44, 0.06), aB=(20, 60, 0), kA=(0.2, 0.2, -1), kB=(-0.2, 0.4, -1))
    k(0.18, pel=(1.34, -0.86, -0.06), pr=(10, 14, 84), ch=(4, 6, 2), hA=(0.90, 0.12, -0.36), hB=(0.60, 0.40, -0.50), fA=(0.46, 0.06, 0.12), fB=(0.40, 0.30, 0.14))
    k(0.50, pel=(1.46, -0.84, -0.02), pr=(6, 20, 66), ch=(4, 14, 0), look=(4, 10, 20), hA=(0.55, -0.30, -0.60), hB=(0.40, -0.10, -0.60), fA=(0.80, 0.03, 0.22), fB=(0.72, 0.10, 0.05), aA=(30, 50, 0), aB=(10, 40, 0))
    k(0.95, pel=(1.50, -0.52, 0.02), pr=(4, 34, 14), ch=(2, 18, 0), look=(0, 6, 0), hA=(0.20, -0.80, -0.44), hB=(-0.05, -0.55, -0.50), fA=(1.72, 0.0, 0.10), aA=(10, 0, 0), fB=(1.34, 0.05, 0.36), aB=(0, 60, 30), kA=(0.4, 0, -1), kB=(-0.2, -0.3, -1))
    k(1.30, pel=(1.52, -0.08, 0), pr=(0, 8, 0), ch=(0, 6, 0), look=(0, 0, 0), hA=(0.14, -0.75, -0.35), hB=(-0.14, -0.75, -0.35), fA=(1.68, 0, 0.02), aA=(8, 0, 0), fB=(1.36, 0, 0.04), aB=(-8, 0, 0), kA=(0.12, 0, -1), kB=(-0.12, 0, -1))
    return K, -0.42, 1.30, False


def act_celebrate():
    """Arms flung up, two fist pumps."""
    K = Keys()
    K.at(0, **REST)
    K.at(0.25, pel=(0, -0.16, 0), pr=(0, 14, 0), ch=(0, 10, 0), hL=(-0.2, -0.3, -0.5), hR=(0.2, -0.3, -0.5), eL=(-0.8, -0.4, 0.4), eR=(0.8, -0.4, 0.4))
    for i in range(3):
        t = 0.5 + i * 0.52
        K.at(t, pel=(0, 0.16, 0), pr=(0, -4, 0), ch=(0, -8, 0), hd=(0, -10, 0), hL=(-0.32, 0.88, -0.18), hR=(0.32, 0.88, -0.18), fL=(-0.16, 0.12, 0.08), fR=(0.16, 0.12, 0.04), aL=(8, 40, 0), aR=(-8, 40, 0))
        K.at(t + 0.26, pel=(0, -0.12, 0), pr=(0, 6, 0), ch=(0, 2, 0), hL=(-0.36, 0.44, -0.30), hR=(0.36, 0.44, -0.30), fL=(-0.18, 0, 0.02), fR=(0.18, 0, -0.02), aL=(8, 0, 0), aR=(-8, 0, 0))
    K.at(2.4, **REST)
    K.at(2.4, hd=(0, 0, 0))
    return K, 0, 2.4, False


def act_appeal():
    """How's that: half-turn, both arms at the umpire."""
    K = Keys()
    K.at(0, **REST)
    K.at(0.22, pel=(0, -0.20, 0), pr=(0, 18, 0), ch=(0, 12, 0), hL=(-0.3, -0.4, -0.4), hR=(0.3, -0.4, -0.4), kL=(-0.4, 0, -1), kR=(0.4, 0, -1))
    for t in (0.45, 1.2):
        K.at(t, pel=(0, -0.24, 0), pr=(0, 8, 0), ch=(0, -10, 0), hd=(0, -14, 0), hL=(-0.40, 0.74, -0.46), hR=(0.40, 0.74, -0.46), eL=(-0.9, -0.2, 0.4), eR=(0.9, -0.2, 0.4),
             fL=(-0.30, 0, 0), fR=(0.30, 0, 0), aL=(20, 0, 0), aR=(-20, 0, 0))
    K.at(1.7, **REST)
    K.at(1.7, hd=(0, 0, 0))
    return K, 0, 1.7, False


def act_despair():
    """Hands on head after a dropped catch or a six."""
    K = Keys()
    K.at(0, **REST)
    for t, y in ((0.45, 10), (1.1, -10), (1.6, 0)):
        K.at(t, pel=(0, -0.03, 0), ch=(0, 4, 0), hd=(y, 16, 0), hL=(0.10, 0.34, -0.10), hR=(-0.10, 0.34, -0.10), eL=(-1, 0.3, -0.2), eR=(1, 0.3, -0.2))
    K.at(2.1, **REST)
    K.at(2.1, hd=(0, 0, 0))
    return K, 0, 2.1, False


def act_clap():
    K = Keys()
    for i in range(9):
        c = i % 2
        K.at(i * 0.17, **REST)
        K.at(i * 0.17, hL=(0.10 if c else -0.10, -0.22, -0.55), hR=(-0.10 if c else 0.10, -0.22, -0.55), eL=(-1, -0.4, 0.1), eR=(1, -0.4, 0.1))
    return K, 0, 8 * 0.17, True


def act_ump_idle():
    K = Keys()
    for t, b in ((0, 0), (1.4, 0.005), (2.8, 0)):
        d = dict(REST)
        d.update(pel=(0, -0.012 + b, 0), ch=(0, 8, 0), look=(0, 4, 0), hL=(0.16, -0.80, 0.24), hR=(-0.16, -0.80, 0.24), eL=(-1, 0, 0.3), eR=(1, 0, 0.3))
        K.at(t, **d)
    return K, 0, 2.8, True


def act_ump_four():
    K = Keys()
    K.at(0, **REST)
    for i in range(6):
        c = 1 if i % 2 else -1
        K.at(0.35 + i * 0.28, hR=(0.10 - 0.42 * c, -0.10, -0.80 + 0.12 * abs(c)), eR=(0.8, -0.6, 0.2), hL=(-0.14, -0.94, -0.10))
    K.at(2.3, **REST)
    return K, 0, 2.3, False


def act_ump_six():
    K = Keys()
    K.at(0, **REST)
    for t in (0.55, 1.9):
        K.at(t, hL=(-0.10, 0.97, -0.10), hR=(0.10, 0.97, -0.10), eL=(-0.9, 0, 0.4), eR=(0.9, 0, 0.4), ch=(0, -4, 0))
    K.at(2.4, **REST)
    return K, 0, 2.4, False


def act_ump_out():
    K = Keys()
    K.at(0, **REST)
    K.at(0.45, hR=(0.06, 0.30, -0.42), eR=(0.7, -0.7, 0.2), look=(0, 0, 0))
    for t in (0.75, 1.9):
        K.at(t, hR=(0.08, 0.92, -0.26), eR=(0.7, -0.4, 0.3), ch=(0, -2, 0))
    K.at(2.4, **REST)
    return K, 0, 2.4, False


def act_break():
    """Collects at the stumps and sweeps the bails off (contact at t = 0)."""
    K = Keys()
    K.at(-0.40, pel=(0, -0.16, 0), pr=(0, 16, 0), ch=(0, 10, 0), look=(0, 6, 0), hL=(0.12, -0.35, -0.75), hR=(-0.12, -0.35, -0.75), eL=(-0.9, -0.3, 0.3), eR=(0.9, -0.3, 0.3),
         fL=(-0.24, 0, 0), fR=(0.24, 0, 0), aL=(14, 0, 0), aR=(-14, 0, 0), kL=(-0.4, 0, -1), kR=(0.4, 0, -1))
    K.at(-0.18, pel=(0, -0.22, 0.04), hL=(0.02, -0.30, -0.45), hR=(-0.30, -0.30, -0.45), pr=(-10, 14, 0))
    K.at(0.0, pel=(0, -0.34, -0.06), pr=(14, 34, 0), ch=(8, 14, 0), hL=(0.10, -0.52, -0.80), hR=(-0.10, -0.52, -0.80))
    K.at(0.16, hL=(-0.35, -0.50, -0.70), hR=(-0.60, -0.50, -0.60), pr=(26, 30, 0))
    K.at(0.55, pel=(0, -0.10, 0), pr=(0, 4, 0), ch=(0, -2, 0), hL=(-0.30, 0.40, -0.50), hR=(0.20, 0.60, -0.50))
    return K, -0.40, 0.55, False


def act_nonstriker():
    """Backing up: bat in the right hand, leaning on it."""
    K = Keys()
    for t, b in ((0, 0), (1.3, 0.006), (2.6, 0)):
        d = dict(REST)
        d.update(pel=(0, -0.05 + b, 0), pr=(0, 6, 0), ch=(0, 8, 0), look=(0, 2, 0), hR=(0.24, -0.84, -0.32), hL=(-0.14, -0.78, -0.34), eL=(-0.8, -0.1, 0.6), fL=(-0.16, 0, -0.16), fR=(0.16, 0, 0.12), aR=(-20, 0, 0))
        K.at(t, **d)
    return K, 0, 2.6, True


ACTIONS = dict(idle=act_idle, hips=act_hips, ready=act_ready, crouch=act_crouch, keeper=act_keeper, keeper_up=act_keeper_up,
               bowl_fast=act_bowl_fast, bowl_spin=act_bowl_spin, pickup=act_pickup, throw=act_throw, catch_high=act_catch_high,
               catch_low=act_catch_low, dive_r=lambda: act_dive(1), dive_l=lambda: act_dive(-1), celebrate=act_celebrate, appeal=act_appeal,
               despair=act_despair, clap=act_clap, ump_idle=act_ump_idle, ump_four=act_ump_four, ump_six=act_ump_six, ump_out=act_ump_out,
               wicket_break=act_break, nonstriker=act_nonstriker)


def build(r):
    """name -> (poses, t0, loop, speed m/s for gaits)"""
    out = {}
    run, sp, _ = gait(r, "009/09_01.bvh", 22, 2, 22)
    jog, sj, _ = gait(r, "035/35_17.bvh", 23, 6, 22)
    walk, sw, _ = gait(r, "035/35_01.bvh", 32, 2, 32)
    out["run"] = (lean_run(run, 5), 0.0, True, sp)
    out["jog"] = (jog, 0.0, True, sj)
    out["walk"] = (walk, 0.0, True, sw)
    for n, f in ACTIONS.items():
        K, t0, t1, loop = f()
        ps = bake(r, K, t0, t1, FPS)
        if loop:
            ps = ps[:-1]
        out[n] = (ps, t0, loop, 0.0)
    return out


def write(clips, path):
    with open(path, "wb") as f:
        f.write(b"ANM1" + struct.pack("<ii", len(clips), len(R.N)))
        for n, (ps, t0, loop, sp) in clips.items():
            b = n.encode()
            f.write(struct.pack("<i", len(b)) + b + struct.pack("<iiffi", len(ps), FPS, t0, sp, int(loop)))
            prev = None
            for p in ps:
                q = np.array([R.q_from_m(m) for m in p.R])
                if prev is not None:
                    q *= np.where((q * prev).sum(1) < 0, -1, 1)[:, None]
                prev = q
                f.write(p.root.astype("<f4").tobytes())
                f.write(np.clip(np.round(q * 32767), -32767, 32767).astype("<i2").tobytes())


# ------------------------------------------------------------- contact sheets
def skin(parts, rest, p):
    out = []
    for q in parts:
        V = np.zeros_like(q.V)
        Nn = np.zeros_like(q.N)
        for b in range(len(R.N)):
            w = q.W[:, b:b + 1]
            if w.max() < 1e-4:
                continue
            V += w * ((q.V - rest[b]) @ p.R[b].T + p.P[b])
            Nn += w * (q.N @ p.R[b].T)
        out.append((V, q.F, Nn / np.maximum(1e-9, np.linalg.norm(Nn, axis=1, keepdims=True)), q))
    return out


def main():
    B = kit.Body()
    J = np.array([B.rest[n] for n in mh.NAMES])
    r = R.Rig(J)
    clips = build(r)
    write(clips, OUT)
    print("wrote", OUT, os.path.getsize(OUT), "bytes;", ", ".join("%s %d%s" % (n, len(c[0]), " %.1fm/s" % c[3] if c[3] else "") for n, c in clips.items()))
    if "--sheet" in sys.argv:
        from PIL import Image
        import build_models as bm
        import preview as pv
        d = sys.argv[sys.argv.index("--sheet") + 1]
        only = sys.argv[sys.argv.index("--sheet") + 2:]
        hd = kit.head(B, cap=True)
        parts = bm.red(kit.shirt(B) + kit.trousers(B) + kit.shoes(B) + hd + kit.forearms(B) + kit.cap(B, hd[0]),
                       dict(shirt=2400, collar=208, trousers=1600, shoe=360, head=2200, eyes=160, arms=2000, cap=900))
        col = {0: (.80, .13, .16), 1: (.12, .14, .26), 2: (.62, .42, .30), 4: (.80, .13, .16), 5: (.95, .95, .95), 7: (.1, .1, .1), 3: (.9, .9, .9)}
        for n in only or clips:
            ps, t0, loop, _ = clips[n]
            m = min(10, len(ps))
            ix = np.linspace(0, len(ps) - 1, m).round().astype(int)
            W = Image.new("RGB", (240 * m, 640))
            for k, i in enumerate(ix):
                p = ps[i]
                ms = [(V, F, Nn, col[q.mat]) for V, F, Nn, q in skin(parts, J, p)]
                gx, gz = p.root[0], p.root[2]
                g = np.array([[gx - 3, 0, gz - 3], [gx + 3, 0, gz - 3], [gx + 3, 0, gz + 3], [gx - 3, 0, gz + 3]])
                ms.append((g, np.array([[0, 2, 1], [0, 3, 2]]), np.tile([0, 1.0, 0], (4, 1)), (.25, .45, .25)))
                im = pv.render(ms, [((gx + 5.2, 1.3, gz - 0.6), (gx, 0.95, gz)), ((gx - 1.2, 1.5, gz - 5.0), (gx, 0.95, gz))], size=(240, 320), fov=27)
                W.paste(im.crop((0, 0, 240, 320)), (240 * k, 0))
                W.paste(im.crop((240, 0, 480, 320)), (240 * k, 320))
            W.save(os.path.join(d, "clip_%s.png" % n))


if __name__ == "__main__":
    main()
