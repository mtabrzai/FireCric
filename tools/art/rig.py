"""Skeleton posing: forward kinematics, two-bone IK, keyframed channels and
motion-capture retargeting. A pose is (pelvis position, 21 global rotations)."""
import numpy as np

import mh

N = mh.NAMES
I = {n: i for i, n in enumerate(N)}
PAR = mh.PARENT


def norm(v):
    return v / max(1e-9, np.linalg.norm(v))


def Rx(a):
    c, s = np.cos(a), np.sin(a)
    return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])


def Ry(a):
    c, s = np.cos(a), np.sin(a)
    return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])


def Rz(a):
    c, s = np.cos(a), np.sin(a)
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


def E(yaw=0.0, lean=0.0, side=0.0):
    """Degrees. yaw + = turn left, lean + = forward, side + = towards the right hand."""
    y, l, s = np.radians([yaw, lean, side])
    return Ry(y) @ Rx(-l) @ Rz(-s)


def frame(d, h):
    d = norm(d)
    h = norm(h - d * (h @ d))
    return np.stack([d, h, np.cross(d, h)], 1)


def q_from_m(m):
    t = np.trace(m)
    if t > 0:
        s = np.sqrt(t + 1) * 2
        q = [0.25 * s, (m[2, 1] - m[1, 2]) / s, (m[0, 2] - m[2, 0]) / s, (m[1, 0] - m[0, 1]) / s]
    else:
        i = int(np.argmax(np.diag(m)))
        j, k = (i + 1) % 3, (i + 2) % 3
        s = np.sqrt(max(1e-12, 1 + m[i, i] - m[j, j] - m[k, k])) * 2
        q = [0, 0, 0, 0]
        q[0] = (m[k, j] - m[j, k]) / s
        q[1 + i] = 0.25 * s
        q[1 + j] = (m[j, i] + m[i, j]) / s
        q[1 + k] = (m[k, i] + m[i, k]) / s
    return np.array(q) / np.linalg.norm(q)


def m_from_q(q):
    w, x, y, z = q / np.linalg.norm(q)
    return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - w * z), 2 * (x * z + w * y)],
                     [2 * (x * y + w * z), 1 - 2 * (x * x + z * z), 2 * (y * z - w * x)],
                     [2 * (x * z - w * y), 2 * (y * z + w * x), 1 - 2 * (x * x + y * y)]])


def mix(a, b, t):
    qa, qb = q_from_m(a), q_from_m(b)
    if qa @ qb < 0:
        qb = -qb
    return m_from_q(qa * (1 - t) + qb * t)


class Rig:
    def __init__(self, J):
        self.J = np.asarray(J, float)
        self.off = np.array([self.J[i] - self.J[p] if p >= 0 else self.J[i] for i, p in enumerate(PAR)])
        self.hinge = {}
        for S in "LR":
            sh, el, wr = (self.J[I[n + S]] for n in ("uarm", "farm", "hand"))
            self.hinge["arm" + S] = self._hinge0(sh, el, wr)
            hp, kn, an = (self.J[I[n + S]] for n in ("thigh", "shin", "foot"))
            d = norm(an - hp)
            pole = norm(np.array([0, 0, -1.0]) - d * (np.array([0, 0, -1.0]) @ d))
            self.hinge["leg" + S] = -np.cross(d, pole)
        self.arm = (np.linalg.norm(self.J[I["farmR"]] - self.J[I["uarmR"]]),
                    np.linalg.norm(self.J[I["handR"]] - self.J[I["farmR"]]))
        self.leg = (np.linalg.norm(self.J[I["shinR"]] - self.J[I["thighR"]]),
                    np.linalg.norm(self.J[I["footR"]] - self.J[I["shinR"]]))
        self.hip = self.J[0][1]
        self.ankle = self.J[I["footR"]][1]

    @staticmethod
    def _hinge0(a, b, c):
        d = norm(c - a)
        p = b - a
        p = norm(p - d * (p @ d))
        return -np.cross(d, p)

    def pose(self):
        return Pose(self)


class Pose:
    def __init__(self, rig):
        self.r = rig
        self.root = rig.J[0].copy()
        self.R = np.tile(np.eye(3), (len(N), 1, 1))
        self.P = rig.J.copy()

    def copy(self):
        p = Pose(self.r)
        p.root, p.R, p.P = self.root.copy(), self.R.copy(), self.P.copy()
        return p

    def fk(self):
        self.P[0] = self.root
        for i in range(1, len(N)):
            self.P[i] = self.P[PAR[i]] + self.R[PAR[i]] @ self.r.off[i]
        return self

    def torso(self, pelvis, chest, head=None, claviL=None, claviR=None):
        s = self.R
        s[0], s[I["chest"]] = pelvis, chest
        s[I["spine"]] = mix(pelvis, chest, 0.5)
        hd = chest if head is None else head
        s[I["head"]] = hd
        s[I["neck"]] = mix(chest, hd, 0.5)
        s[I["claviL"]] = chest if claviL is None else claviL
        s[I["claviR"]] = chest if claviR is None else claviR
        return self.fk()

    def _two(self, a, b, c, target, pole, la, lb, h0, d0, e0):
        root = self.P[a]
        d = target - root
        L = np.clip(np.linalg.norm(d), abs(la - lb) + 1e-3, (la + lb) * 0.9985)
        d = norm(d)
        x = (la * la - lb * lb + L * L) / (2 * L)
        y = np.sqrt(max(0, la * la - x * x))
        p = pole - d * (pole @ d)
        if np.linalg.norm(p) < 1e-4:
            p = np.array([0, 0, -1.0]) - d * (-d[2])
        p = norm(p)
        h = -np.cross(d, p)
        el = d * x + p * y
        u, f = norm(el), norm(d * L - el)
        self.R[a] = frame(u, h) @ frame(d0, h0).T
        self.R[b] = frame(f, h) @ frame(e0, h0).T
        self.P[b] = root + el
        self.P[c] = root + d * L

    def armik(self, S, target, pole, hand=None):
        r = self.r
        a, b, c = I["uarm" + S], I["farm" + S], I["hand" + S]
        self._two(a, b, c, np.asarray(target, float), np.asarray(pole, float), r.arm[0], r.arm[1], r.hinge["arm" + S],
                  r.off[b], r.off[c])
        self.R[c] = self.R[b] if hand is None else hand
        return self

    def legik(self, S, ankle, foot=None, pole=(0, 0, -1), toe=0.0):
        r = self.r
        a, b, c, t = I["thigh" + S], I["shin" + S], I["foot" + S], I["toe" + S]
        self._two(a, b, c, np.asarray(ankle, float), np.asarray(pole, float), r.leg[0], r.leg[1], r.hinge["leg" + S],
                  r.off[b], r.off[c])
        self.R[c] = np.eye(3) if foot is None else foot
        self.R[t] = self.R[c] @ E(0, -toe, 0) if toe else self.R[c]
        self.P[t] = self.P[c] + self.R[c] @ r.off[t]
        return self


def blend(a, b, t):
    p = a.copy()
    p.root = a.root * (1 - t) + b.root * t
    p.R = np.array([mix(x, y, t) for x, y in zip(a.R, b.R)])
    return p.fk()


# --------------------------------------------------------------- keyframes
def catmull(ts, vs, t):
    if t <= ts[0]:
        return vs[0]
    if t >= ts[-1]:
        return vs[-1]
    i = int(np.searchsorted(ts, t, "right")) - 1
    h = ts[i + 1] - ts[i]
    u = (t - ts[i]) / h
    p0, p1 = vs[i], vs[i + 1]
    m0 = (p1 - vs[i - 1]) / (ts[i + 1] - ts[i - 1]) if i > 0 else (p1 - p0) / h * 0.0
    m1 = (vs[i + 2] - p0) / (ts[i + 2] - ts[i]) if i + 2 < len(ts) else (p1 - p0) / h * 0.0
    # limit overshoot so planted feet stay planted
    for m in (m0, m1):
        lim = 3 * np.abs(p1 - p0) / h
        np.clip(m, -lim, lim, out=m)
    u2, u3 = u * u, u * u * u
    return (2 * u3 - 3 * u2 + 1) * p0 + (u3 - 2 * u2 + u) * h * m0 + (-2 * u3 + 3 * u2) * p1 + (u3 - u2) * h * m1


class Keys:
    """Sparse keyframes: each channel only needs keys where it changes."""

    def __init__(self):
        self.tr = {}

    def at(self, t, **ch):
        for k, v in ch.items():
            self.tr.setdefault(k, []).append((t, np.atleast_1d(np.array(v, float))))
        return self

    def get(self, k, t, default):
        if k not in self.tr:
            return np.atleast_1d(np.array(default, float))
        tr = sorted(self.tr[k], key=lambda x: x[0])
        return catmull(np.array([x[0] for x in tr]), [x[1] for x in tr], t).copy()


def keyed(rig, K, t):
    """Channels: pel (x,y,z offset from standing), pr / ch / hd (yaw, lean, side; ch and hd are
    relative to the pelvis), hL / hR hand targets relative to the shoulders in body-yaw space
    (fractions of arm length), eL / eR elbow poles, fL / fR ankle targets, aL / aR (foot yaw, pitch, toe)."""
    p = rig.pose()
    L = sum(rig.arm)
    p.root = np.array([0, rig.hip, 0]) + K.get("pel", t, (0, 0, 0))
    pr = K.get("pr", t, (0, 0, 0))
    base = E(*pr)
    ch = base @ E(*K.get("ch", t, (0, 0, 0)))
    hd = E(*K.get("look", t, (0, 0, 0))) if "look" in K.tr else ch @ E(*K.get("hd", t, (0, 0, 0)))
    cl = {S: ch @ E(0, 0, (1 if S == "L" else -1) * K.get("shrug" + S, t, 0.0)[0]) for S in "LR"}
    p.torso(base, ch, hd, cl["L"], cl["R"])
    space = Ry(np.radians(K.get("hs", t, 0.0)[0]))
    for S, sg in (("L", -1), ("R", 1)):
        sh = p.P[I["uarm" + S]]
        tgt = sh + space @ (K.get("h" + S, t, (0.12 * sg, -0.93, -0.12)) * L)
        pole = space @ K.get("e" + S, t, (0.5 * sg, -0.2, 0.9))
        p.armik(S, tgt, pole)
        w = K.get("w" + S, t, (0, 0, 0))
        if np.abs(w).max() > 0.01:
            p.R[I["hand" + S]] = p.R[I["hand" + S]] @ E(*w)
        f = K.get("f" + S, t, (0.13 * sg, 0, 0)) + [0, rig.ankle, 0]
        a = K.get("a" + S, t, (0, 0, 0))
        k = K.get("k" + S, t, (0.12 * sg, 0, -1))
        p.legik(S, f, E(a[0], a[1], 0), k, a[2] if len(a) > 2 else 0)
    return p


def bake(rig, K, t0, t1, fps=30):
    n = int(round((t1 - t0) * fps)) + 1
    return [keyed(rig, K, t0 + i / fps) for i in range(n)]


# --------------------------------------------------------------- mocap
def bvh(path):
    names, parent, off, ch, st, cur = [], [], [], [], [], -1
    L = open(path).read().split("\n")
    i = 0
    while not L[i].startswith("MOTION"):
        t = L[i].split()
        if t and t[0] in ("ROOT", "JOINT", "End"):
            names.append(t[1] if t[0] != "End" else names[cur] + "_end")
            parent.append(cur)
            st.append(cur)
            cur = len(names) - 1
            off.append(None)
            ch.append([])
        elif t and t[0] == "OFFSET":
            off[cur] = [float(x) for x in t[1:4]]
        elif t and t[0] == "CHANNELS":
            ch[cur] = t[2:]
        elif t and t[0] == "}":
            cur = st.pop()
        i += 1
    n = int(L[i + 1].split()[1])
    dt = float(L[i + 2].split()[2])
    M = np.array([[float(x) for x in l.split()] for l in L[i + 3:i + 3 + n] if l.strip()])
    ax = {"X": Rx, "Y": Ry, "Z": Rz}
    G = np.zeros((n, len(names), 3, 3))
    P = np.zeros((n, len(names), 3))
    for f in range(n):
        k = 0
        for j in range(len(names)):
            r, t = np.eye(3), np.array(off[j], float)
            for c in ch[j]:
                v = M[f, k]
                k += 1
                if c.endswith("position"):
                    if parent[j] < 0:
                        t["XYZ".index(c[0])] = v
                else:
                    r = r @ ax[c[0]](np.radians(v))
            if parent[j] < 0:
                G[f, j], P[f, j] = r, t
            else:
                G[f, j] = G[f, parent[j]] @ r
                P[f, j] = P[f, parent[j]] + G[f, parent[j]] @ t
    return names, P, G, dt


MAP = dict(pelvis="Hips", spine="LowerBack", chest="Spine1", neck="Neck", head="Head",
           claviL="LeftShoulder", uarmL="LeftArm", farmL="LeftForeArm", handL="LeftHand",
           claviR="RightShoulder", uarmR="RightArm", farmR="RightForeArm", handR="RightHand",
           thighL="LeftUpLeg", shinL="LeftLeg", footL="LeftFoot", toeL="LeftToeBase",
           thighR="RightUpLeg", shinR="RightLeg", footR="RightFoot", toeR="RightToeBase")


def retarget(rig, path, step=4, f0=1, f1=None):
    """Returns poses (one per `step` source frames) facing the clip's own heading."""
    names, P, G, dt = bvh(path)
    S = Ry(np.pi)
    A = {}
    T = {"L": np.array([-1.0, 0, 0]), "R": np.array([1.0, 0, 0])}
    for s in "LR":
        up = np.array([0, 1.0, 0]) * (1 if s == "L" else -1)
        ha, hl = rig.hinge["arm" + s], rig.hinge["leg" + s]
        for b, c in (("uarm", "farm"), ("farm", "hand")):
            A[b + s] = frame(T[s], up * -1) @ frame(rig.off[I[c + s]], ha).T
        A["hand" + s] = A["farm" + s]
        for b, c in (("thigh", "shin"), ("shin", "foot")):
            A[b + s] = frame(np.array([0, -1.0, 0]), hl) @ frame(rig.off[I[c + s]], hl).T
        A["foot" + s] = A["toe" + s] = np.eye(3)
        A["clavi" + s] = np.eye(3)
    G0 = G[0]
    k = rig.hip / P[0, names.index("Hips")][1]
    out = []
    f1 = len(P) if f1 is None else f1
    for f in range(f0, f1, step):
        p = rig.pose()
        for i, n in enumerate(N):
            j = names.index(MAP[n])
            Q = S @ G[f, j] @ G0[j].T @ S.T
            p.R[i] = Q @ A.get(n, np.eye(3))
        p.root = S @ (P[f, names.index("Hips")] * k)
        out.append(p.fk())
    return out, dt * step


def heading(p):
    f = p.R[0] @ np.array([0, 0, -1.0])
    return np.arctan2(-f[0], -f[2])


def turn(p, yaw, origin=(0, 0, 0)):
    R = Ry(yaw)
    p = p.copy()
    p.root = R @ (p.root - origin)
    p.R = np.array([R @ m for m in p.R])
    return p.fk()


def ground(p, rig):
    """Drops the figure so its lowest shoe rests on the turf."""
    lo = 9
    for S in "LR":
        a = I["foot" + S]
        heel = p.P[a] + p.R[a] @ np.array([0, -rig.ankle, 0.055])
        ball = p.P[I["toe" + S]] + p.R[I["toe" + S]] @ np.array([0, -rig.J[I["toe" + S]][1], -0.06])
        lo = min(lo, heel[1], ball[1])
    return lo
