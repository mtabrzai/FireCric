package com.example.boundary.scene;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

/**
 * The shared player skeleton: rest pose, animation clips, forward kinematics and the two-bone
 * IK that lets the batter's arms follow the phone. Rotations are world quaternions (w,x,y,z).
 */
final class Rig {
    static final int N = 21;
    static final int PELVIS = 0, SPINE = 1, CHEST = 2, NECK = 3, HEAD = 4, CLAV_L = 5, UARM_L = 6, FARM_L = 7, HAND_L = 8,
            CLAV_R = 9, UARM_R = 10, FARM_R = 11, HAND_R = 12, THIGH_L = 13, SHIN_L = 14, FOOT_L = 15, TOE_L = 16,
            THIGH_R = 17, SHIN_R = 18, FOOT_R = 19, TOE_R = 20;
    /** Swaps left and right when a pose is mirrored for a left-hander. */
    private static final int[] SWAP = {0, 1, 2, 3, 4, 9, 10, 11, 12, 5, 6, 7, 8, 17, 18, 19, 20, 13, 14, 15, 16};

    static final class Clip {
        int n;
        float fps, t0, speed;
        boolean loop;
        float[] root;
        short[] q;

        float end() {
            return t0 + (n - 1) / fps;
        }

        float period() {
            return n / fps;
        }
    }

    /** World rotations for every bone plus the pelvis position; joints are filled in by fk(). */
    static final class Pose {
        final float[] q = new float[N * 4];
        final float[] p = new float[N * 3];
        float x, y, z;

        void copy(Pose o) {
            System.arraycopy(o.q, 0, q, 0, q.length);
            System.arraycopy(o.p, 0, p, 0, p.length);
            x = o.x;
            y = o.y;
            z = o.z;
        }
    }

    final int[] parent = new int[N];
    final float[] rest = new float[N * 3];
    final float[] off = new float[N * 3];
    /** For each hand (0 = left): the rest frame of the bat handle inside the glove. */
    final float[][] gripOrg = new float[2][3];
    final float[][] gripAxes = new float[2][9];     // columns: to the wrist, along the handle, across
    final Map<String, Clip> clips = new HashMap<String, Clip>();
    final float hip, ankle;
    private final float armA, armB, legA, legB;
    private final float[][] hinge = new float[4][3]; // armL, armR, legL, legR rest hinge axes

    Rig(InputStream skel, InputStream anims) throws IOException {
        ByteBuffer b = read(skel);
        b.position(8);
        for (int i = 0; i < N; i++) {
            parent[i] = b.getInt();
        }
        for (int i = 0; i < N * 3; i++) {
            rest[i] = b.getFloat();
        }
        for (int s = 0; s < 2; s++) {
            for (int i = 0; i < 3; i++) {
                gripOrg[s][i] = b.getFloat();
            }
            for (int i = 0; i < 9; i++) {
                gripAxes[s][i] = b.getFloat();
            }
        }
        for (int i = 0; i < N; i++) {
            for (int k = 0; k < 3; k++) {
                off[i * 3 + k] = rest[i * 3 + k] - (parent[i] >= 0 ? rest[parent[i] * 3 + k] : 0f);
            }
        }
        hip = rest[1];
        ankle = rest[FOOT_R * 3 + 1];
        armA = dist(UARM_R, FARM_R);
        armB = dist(FARM_R, HAND_R);
        legA = dist(THIGH_R, SHIN_R);
        legB = dist(SHIN_R, FOOT_R);
        restHinge(hinge[0], UARM_L, FARM_L, HAND_L, false);
        restHinge(hinge[1], UARM_R, FARM_R, HAND_R, false);
        restHinge(hinge[2], THIGH_L, SHIN_L, FOOT_L, true);
        restHinge(hinge[3], THIGH_R, SHIN_R, FOOT_R, true);

        b = read(anims);
        b.position(4);
        int n = b.getInt();
        b.getInt();
        for (int i = 0; i < n; i++) {
            byte[] nm = new byte[b.getInt()];
            b.get(nm);
            Clip c = new Clip();
            c.n = b.getInt();
            c.fps = b.getInt();
            c.t0 = b.getFloat();
            c.speed = b.getFloat();
            c.loop = b.getInt() != 0;
            c.root = new float[c.n * 3];
            c.q = new short[c.n * N * 4];
            for (int f = 0; f < c.n; f++) {
                for (int k = 0; k < 3; k++) {
                    c.root[f * 3 + k] = b.getFloat();
                }
                for (int k = 0; k < N * 4; k++) {
                    c.q[f * N * 4 + k] = b.getShort();
                }
            }
            clips.put(new String(nm, "US-ASCII"), c);
        }
    }

    static ByteBuffer read(InputStream in) throws IOException {
        try {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(1 << 16);
            byte[] t = new byte[16384];
            DataInputStream d = new DataInputStream(in);
            for (int n; (n = d.read(t)) > 0; ) {
                o.write(t, 0, n);
            }
            return ByteBuffer.wrap(o.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        } finally {
            in.close();
        }
    }

    private float dist(int a, int b) {
        return M4.len(rest[a * 3] - rest[b * 3], rest[a * 3 + 1] - rest[b * 3 + 1], rest[a * 3 + 2] - rest[b * 3 + 2]);
    }

    private void restHinge(float[] h, int a, int b, int c, boolean leg) {
        float dx = rest[c * 3] - rest[a * 3], dy = rest[c * 3 + 1] - rest[a * 3 + 1], dz = rest[c * 3 + 2] - rest[a * 3 + 2];
        float l = M4.len(dx, dy, dz);
        dx /= l;
        dy /= l;
        dz /= l;
        float px, py, pz;
        if (leg) {
            px = 0;
            py = 0;
            pz = -1;
        } else {
            px = rest[b * 3] - rest[a * 3];
            py = rest[b * 3 + 1] - rest[a * 3 + 1];
            pz = rest[b * 3 + 2] - rest[a * 3 + 2];
        }
        float k = px * dx + py * dy + pz * dz;
        px -= dx * k;
        py -= dy * k;
        pz -= dz * k;
        l = M4.len(px, py, pz);
        px /= l;
        py /= l;
        pz /= l;
        h[0] = -(dy * pz - dz * py);
        h[1] = -(dz * px - dx * pz);
        h[2] = -(dx * py - dy * px);
    }

    Clip clip(String name) {
        Clip c = clips.get(name);
        return c == null ? clips.get("idle") : c;
    }

    // ----------------------------------------------------------- sampling
    void sample(Clip c, float t, Pose o) {
        float f = (t - c.t0) * c.fps;
        int a, b;
        if (c.loop) {
            f = f % c.n;
            if (f < 0) {
                f += c.n;
            }
            a = (int) f;
            b = (a + 1) % c.n;
        } else {
            f = M4.clamp(f, 0, c.n - 1);
            a = (int) f;
            b = Math.min(c.n - 1, a + 1);
        }
        float u = f - (int) f;
        o.x = M4.lerp(c.root[a * 3], c.root[b * 3], u);
        o.y = M4.lerp(c.root[a * 3 + 1], c.root[b * 3 + 1], u);
        o.z = M4.lerp(c.root[a * 3 + 2], c.root[b * 3 + 2], u);
        int ia = a * N * 4, ib = b * N * 4;
        for (int i = 0; i < N * 4; i += 4) {
            float d = 0;
            for (int k = 0; k < 4; k++) {
                d += (float) c.q[ia + i + k] * c.q[ib + i + k];
            }
            float s = d < 0 ? -u : u;
            float l = 0;
            for (int k = 0; k < 4; k++) {
                float v = c.q[ia + i + k] * (1f - u) + c.q[ib + i + k] * s;
                o.q[i + k] = v;
                l += v * v;
            }
            l = 1f / (float) Math.sqrt(l);
            for (int k = 0; k < 4; k++) {
                o.q[i + k] *= l;
            }
        }
        fk(o);
    }

    /** a = a blended towards b. */
    void blend(Pose a, Pose b, float t) {
        a.x += (b.x - a.x) * t;
        a.y += (b.y - a.y) * t;
        a.z += (b.z - a.z) * t;
        for (int i = 0; i < N * 4; i += 4) {
            float d = 0;
            for (int k = 0; k < 4; k++) {
                d += a.q[i + k] * b.q[i + k];
            }
            float s = d < 0 ? -t : t;
            float l = 0;
            for (int k = 0; k < 4; k++) {
                float v = a.q[i + k] * (1f - t) + b.q[i + k] * s;
                a.q[i + k] = v;
                l += v * v;
            }
            l = 1f / (float) Math.sqrt(Math.max(1e-9f, l));
            for (int k = 0; k < 4; k++) {
                a.q[i + k] *= l;
            }
        }
        fk(a);
    }

    void fk(Pose o) {
        o.p[0] = o.x;
        o.p[1] = o.y;
        o.p[2] = o.z;
        for (int i = 1; i < N; i++) {
            joint(o, i);
        }
    }

    private void joint(Pose o, int i) {
        int pa = parent[i];
        float x = off[i * 3], y = off[i * 3 + 1], z = off[i * 3 + 2];
        float w = o.q[pa * 4], a = o.q[pa * 4 + 1], b = o.q[pa * 4 + 2], c = o.q[pa * 4 + 3];
        float tx = 2 * (b * z - c * y), ty = 2 * (c * x - a * z), tz = 2 * (a * y - b * x);
        o.p[i * 3] = o.p[pa * 3] + x + w * tx + b * tz - c * ty;
        o.p[i * 3 + 1] = o.p[pa * 3 + 1] + y + w * ty + c * tx - a * tz;
        o.p[i * 3 + 2] = o.p[pa * 3 + 2] + z + w * tz + a * ty - b * tx;
    }

    /** Reflects a pose left-to-right, for left-handers. */
    void mirror(Pose o, Pose tmp) {
        tmp.copy(o);
        for (int i = 0; i < N; i++) {
            int j = SWAP[i];
            o.q[i * 4] = tmp.q[j * 4];
            o.q[i * 4 + 1] = tmp.q[j * 4 + 1];
            o.q[i * 4 + 2] = -tmp.q[j * 4 + 2];
            o.q[i * 4 + 3] = -tmp.q[j * 4 + 3];
        }
        o.x = -tmp.x;
        fk(o);
    }

    // ----------------------------------------------------------- posing
    static void euler(float[] q, int i, float yaw, float lean, float side) {
        double y = Math.toRadians(yaw) / 2, l = -Math.toRadians(lean) / 2, s = -Math.toRadians(side) / 2;
        float cy = (float) Math.cos(y), sy = (float) Math.sin(y), cl = (float) Math.cos(l), sl = (float) Math.sin(l),
                cs = (float) Math.cos(s), ss = (float) Math.sin(s);
        // Ry * Rx * Rz
        float w = cy * cl, x = cy * sl, yy = sy * cl, z = -sy * sl;
        q[i] = w * cs - z * ss;
        q[i + 1] = x * cs + yy * ss;
        q[i + 2] = yy * cs - x * ss;
        q[i + 3] = z * cs + w * ss;
    }

    static void slerpInto(float[] q, int o, int a, int b, float t) {
        float d = 0;
        for (int k = 0; k < 4; k++) {
            d += q[a + k] * q[b + k];
        }
        float s = d < 0 ? -t : t, l = 0;
        float[] r = new float[4];
        for (int k = 0; k < 4; k++) {
            r[k] = q[a + k] * (1 - t) + q[b + k] * s;
            l += r[k] * r[k];
        }
        l = 1f / (float) Math.sqrt(l);
        for (int k = 0; k < 4; k++) {
            q[o + k] = r[k] * l;
        }
    }

    /** Fills spine, neck and shoulders from the pelvis, chest and head rotations already set. */
    void torso(Pose o) {
        slerpInto(o.q, SPINE * 4, PELVIS * 4, CHEST * 4, 0.5f);
        slerpInto(o.q, NECK * 4, CHEST * 4, HEAD * 4, 0.5f);
        System.arraycopy(o.q, CHEST * 4, o.q, CLAV_L * 4, 4);
        System.arraycopy(o.q, CHEST * 4, o.q, CLAV_R * 4, 4);
        fk(o);
    }

    private final float[] fa = new float[9], fb = new float[9], fm = new float[9];

    private static void frame(float[] m, float dx, float dy, float dz, float hx, float hy, float hz) {
        float l = 1f / Math.max(1e-6f, M4.len(dx, dy, dz));
        dx *= l;
        dy *= l;
        dz *= l;
        float k = dx * hx + dy * hy + dz * hz;
        hx -= dx * k;
        hy -= dy * k;
        hz -= dz * k;
        l = 1f / Math.max(1e-6f, M4.len(hx, hy, hz));
        hx *= l;
        hy *= l;
        hz *= l;
        m[0] = dx;
        m[1] = dy;
        m[2] = dz;
        m[3] = hx;
        m[4] = hy;
        m[5] = hz;
        m[6] = dy * hz - dz * hy;
        m[7] = dz * hx - dx * hz;
        m[8] = dx * hy - dy * hx;
    }

    /** m = a * transpose(b), all column-major 3x3. */
    static void mulT(float[] m, float[] a, float[] b) {
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                m[c * 3 + r] = a[r] * b[c] + a[3 + r] * b[3 + c] + a[6 + r] * b[6 + c];
            }
        }
    }

    static void toQuat(float[] m, float[] q, int o) {
        float m00 = m[0], m10 = m[1], m20 = m[2], m01 = m[3], m11 = m[4], m21 = m[5], m02 = m[6], m12 = m[7], m22 = m[8];
        float t = m00 + m11 + m22, w, x, y, z;
        if (t > 0) {
            float s = (float) Math.sqrt(t + 1) * 2;
            w = 0.25f * s;
            x = (m21 - m12) / s;
            y = (m02 - m20) / s;
            z = (m10 - m01) / s;
        } else if (m00 > m11 && m00 > m22) {
            float s = (float) Math.sqrt(1 + m00 - m11 - m22) * 2;
            w = (m21 - m12) / s;
            x = 0.25f * s;
            y = (m01 + m10) / s;
            z = (m02 + m20) / s;
        } else if (m11 > m22) {
            float s = (float) Math.sqrt(1 + m11 - m00 - m22) * 2;
            w = (m02 - m20) / s;
            x = (m01 + m10) / s;
            y = 0.25f * s;
            z = (m12 + m21) / s;
        } else {
            float s = (float) Math.sqrt(1 + m22 - m00 - m11) * 2;
            w = (m10 - m01) / s;
            x = (m02 + m20) / s;
            y = (m12 + m21) / s;
            z = 0.25f * s;
        }
        q[o] = w;
        q[o + 1] = x;
        q[o + 2] = y;
        q[o + 3] = z;
    }

    static void toMat(float[] q, int o, float[] m) {
        float w = q[o], x = q[o + 1], y = q[o + 2], z = q[o + 3];
        m[0] = 1 - 2 * (y * y + z * z);
        m[1] = 2 * (x * y + w * z);
        m[2] = 2 * (x * z - w * y);
        m[3] = 2 * (x * y - w * z);
        m[4] = 1 - 2 * (x * x + z * z);
        m[5] = 2 * (y * z + w * x);
        m[6] = 2 * (x * z + w * y);
        m[7] = 2 * (y * z - w * x);
        m[8] = 1 - 2 * (x * x + y * y);
    }

    /** Bends one limb so its end reaches the target, with the middle joint pushed towards the pole. */
    private void two(Pose o, int a, int b, int c, float tx, float ty, float tz, float px, float py, float pz,
                     float la, float lb, float[] h0) {
        float rx = o.p[a * 3], ry = o.p[a * 3 + 1], rz = o.p[a * 3 + 2];
        float dx = tx - rx, dy = ty - ry, dz = tz - rz;
        float d = Math.max(1e-4f, M4.len(dx, dy, dz));
        dx /= d;
        dy /= d;
        dz /= d;
        d = M4.clamp(d, Math.abs(la - lb) + 1e-3f, (la + lb) * 0.9985f);
        float x = (la * la - lb * lb + d * d) / (2 * d);
        float y = (float) Math.sqrt(Math.max(0f, la * la - x * x));
        float k = px * dx + py * dy + pz * dz;
        px -= dx * k;
        py -= dy * k;
        pz -= dz * k;
        float l = M4.len(px, py, pz);
        if (l < 1e-4f) {
            px = 0;
            py = 1;
            pz = 0;
            l = 1;
        }
        px /= l;
        py /= l;
        pz /= l;
        float hx = -(dy * pz - dz * py), hy = -(dz * px - dx * pz), hz = -(dx * py - dy * px);
        float ex = dx * x + px * y, ey = dy * x + py * y, ez = dz * x + pz * y;
        frame(fa, ex, ey, ez, hx, hy, hz);
        frame(fb, off[b * 3], off[b * 3 + 1], off[b * 3 + 2], h0[0], h0[1], h0[2]);
        mulT(fm, fa, fb);
        toQuat(fm, o.q, a * 4);
        frame(fa, dx * d - ex, dy * d - ey, dz * d - ez, hx, hy, hz);
        frame(fb, off[c * 3], off[c * 3 + 1], off[c * 3 + 2], h0[0], h0[1], h0[2]);
        mulT(fm, fa, fb);
        toQuat(fm, o.q, b * 4);
        o.p[b * 3] = rx + ex;
        o.p[b * 3 + 1] = ry + ey;
        o.p[b * 3 + 2] = rz + ez;
        o.p[c * 3] = rx + dx * d;
        o.p[c * 3 + 1] = ry + dy * d;
        o.p[c * 3 + 2] = rz + dz * d;
    }

    void arm(Pose o, boolean right, float x, float y, float z, float px, float py, float pz) {
        int a = right ? UARM_R : UARM_L;
        two(o, a, a + 1, a + 2, x, y, z, px, py, pz, armA, armB, hinge[right ? 1 : 0]);
        System.arraycopy(o.q, (a + 1) * 4, o.q, (a + 2) * 4, 4);
    }

    void leg(Pose o, boolean right, float x, float y, float z, float px, float py, float pz, float yaw, float pitch) {
        int a = right ? THIGH_R : THIGH_L;
        two(o, a, a + 1, a + 2, x, y, z, px, py, pz, legA, legB, hinge[right ? 3 : 2]);
        euler(o.q, (a + 2) * 4, yaw, pitch, 0);
        System.arraycopy(o.q, (a + 2) * 4, o.q, (a + 3) * 4, 4);
        joint(o, a + 3);
    }

    private final float[] gm = new float[9], gr = new float[9];

    /**
     * Closes a glove around the bat handle and bends the arm to suit. (hx,hy,hz) is the point on
     * the handle, (yx,yy,yz) the handle direction away from the blade.
     */
    void grip(Pose o, boolean right, float hx, float hy, float hz, float yx, float yy, float yz, float px, float py, float pz) {
        int s = right ? 1 : 0;
        int sh = right ? UARM_R : UARM_L;
        // the wrist sits on the shoulder side of the handle
        float ex = o.p[sh * 3] + px * 0.25f - hx, ey = o.p[sh * 3 + 1] + py * 0.25f - hy, ez = o.p[sh * 3 + 2] + pz * 0.25f - hz;
        float k = ex * yx + ey * yy + ez * yz;
        ex -= yx * k;
        ey -= yy * k;
        ez -= yz * k;
        float l = 1f / Math.max(1e-4f, M4.len(ex, ey, ez));
        ex *= l;
        ey *= l;
        ez *= l;
        gm[0] = ex;
        gm[1] = ey;
        gm[2] = ez;
        gm[3] = yx;
        gm[4] = yy;
        gm[5] = yz;
        gm[6] = ey * yz - ez * yy;
        gm[7] = ez * yx - ex * yz;
        gm[8] = ex * yy - ey * yx;
        float wx = hx + gm[0] * 0.098f - gm[6] * 0.012f, wy = hy + gm[1] * 0.098f - gm[7] * 0.012f, wz = hz + gm[2] * 0.098f - gm[8] * 0.012f;
        arm(o, right, wx, wy, wz, px, py, pz);
        mulT(gr, gm, gripAxes[s]);
        toQuat(gr, o.q, (sh + 2) * 4);
    }

    /** Writes 3 rows per bone (world from rest) for the skinning shader. */
    void palette(Pose o, float yaw, float wx, float wz, float scale, float[] out) {
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        float[] m = fm;
        for (int i = 0; i < N; i++) {
            toMat(o.q, i * 4, m);
            float rx = rest[i * 3], ry = rest[i * 3 + 1], rz = rest[i * 3 + 2];
            float tx = o.p[i * 3] - (m[0] * rx + m[3] * ry + m[6] * rz);
            float ty = o.p[i * 3 + 1] - (m[1] * rx + m[4] * ry + m[7] * rz);
            float tz = o.p[i * 3 + 2] - (m[2] * rx + m[5] * ry + m[8] * rz);
            int k = i * 12;
            for (int j = 0; j < 3; j++) {
                float a = m[j * 3], b = m[j * 3 + 1], d = m[j * 3 + 2];
                out[k + j] = (c * a + s * d) * scale;
                out[k + 4 + j] = b * scale;
                out[k + 8 + j] = (-s * a + c * d) * scale;
            }
            out[k + 3] = (c * tx + s * tz) * scale + wx;
            out[k + 7] = ty * scale;
            out[k + 11] = (-s * tx + c * tz) * scale + wz;
        }
    }

    /** World position of a joint for a figure standing at (wx, wz) with this yaw. */
    static void world(Pose o, int j, float yaw, float wx, float wz, float[] out) {
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        out[0] = c * o.p[j * 3] + s * o.p[j * 3 + 2] + wx;
        out[1] = o.p[j * 3 + 1];
        out[2] = -s * o.p[j * 3] + c * o.p[j * 3 + 2] + wz;
    }
}
