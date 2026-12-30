package com.example.boundary.scene;

import com.example.boundary.game.Match;

/**
 * Bat movement when there is no phone: a stance, a backlift as the ball comes, and a full
 * stroke in the chosen direction when OK is pressed on the TV remote.
 */
public final class RemoteBat {
    private static final int VERTICAL = 0, LEG = 1, OFF = 2, SCOOP = 3;
    /** Toe direction and face direction at each key, right-handed. */
    private static final float[] STANCE = {0.03f, -0.96f, 0.26f, 0f, -0.26f, -0.96f};
    private static final float[] LIFT = {0.22f, 0.40f, 0.89f, 0.55f, 0.62f, -0.42f};

    private long start;
    private boolean active;
    private int kind;
    private float az, el;
    private float now, speed;
    private final float[] a = new float[4], b = new float[4], last = {1, 0, 0, 0};
    private float lastClock;

    /** azDeg: 0 straight, + right; loft in degrees. */
    public synchronized void swing(float azDeg, float loftDeg, boolean crossBat) {
        az = azDeg;
        el = loftDeg;
        kind = Math.abs(azDeg) > 128f ? SCOOP : crossBat ? (azDeg < 0 ? LEG : OFF) : VERTICAL;
        active = true;
        start = android.os.SystemClock.elapsedRealtimeNanos();
    }

    public float speed() {
        return speed;
    }

    synchronized void orientation(float[] q, Match m, float clock) {
        float s = m.striker().left ? -1f : 1f;
        float t = (android.os.SystemClock.elapsedRealtimeNanos() - start) / 1e9f;
        float ap = m.approach();
        float bl = m.phase() == Match.Phase.DELIVERY ? M4.ss(0.10f, 0.55f, ap) : 0f;
        if (active && t < 1.5f) {
            float r = az * s;
            double ar = Math.toRadians(r);
            float sx = (float) Math.sin(ar), cz = (float) -Math.cos(ar), up = (float) Math.sin(Math.toRadians(el));
            float[][] k;
            switch (kind) {
                case LEG:
                    k = new float[][]{{0f, .72f, .40f, .56f, -.3f, .8f, -.5f}, {.07f, .90f, .02f, -.42f, -.4f, .2f, -.9f}, {.12f, .42f, -.16f, -.90f, -.9f, up, -.4f},
                            {.22f, -.72f, .06f + up * .4f, -.68f, -.7f, .3f, .7f}, {.36f, -.80f, .45f, .38f, .3f, .3f, .9f}, {.60f, -.30f, .62f, .72f, .8f, .4f, .4f}};
                    break;
                case OFF:
                    k = new float[][]{{0f, .10f, .70f, .70f, .7f, .5f, -.5f}, {.07f, .42f, .30f, -.72f, .8f, .2f, .5f}, {.12f, .80f, -.22f, -.55f, .6f, up, -.8f},
                            {.22f, .90f, -.20f + up * .4f, .38f, -.3f, .2f, .9f}, {.38f, .45f, .35f, .82f, -.8f, .3f, .4f}, {.60f, .10f, .60f, .79f, -.6f, .6f, .4f}};
                    break;
                case SCOOP:
                    k = new float[][]{{0f, 0f, -.70f, -.71f, 0f, .71f, -.70f}, {.07f, 0f, -.45f, -.89f, 0f, .89f, -.45f}, {.12f, sx * .2f, -.10f, -.99f, 0f, .99f, -.1f},
                            {.24f, sx * .4f, .75f, -.50f, 0f, .5f, .8f}, {.42f, sx * .5f, .80f, .30f, 0f, -.3f, .9f}, {.60f, .1f, .5f, .8f, .2f, -.8f, .5f}};
                    break;
                default:
                    k = new float[][]{{0f, .20f, .25f, .94f, .4f, .8f, -.4f}, {.06f, .10f, -.72f, .68f, .3f, -.6f, -.7f}, {.12f, -.02f, -.95f, -.28f, sx, up * .6f, cz},
                            {.21f, sx * .75f, -.05f + up * .6f, cz * .90f, sx * .2f, .95f, cz * -.1f}, {.34f, -.10f, .92f, -.30f, .1f, .3f, .9f}, {.60f, -.42f, .62f, .66f, .4f, -.4f, .8f}};
                    break;
            }
            int i = 0;
            while (i < k.length - 1 && t >= k[i + 1][0]) {
                i++;
            }
            if (i >= k.length - 1) {
                quat(a, k[k.length - 1], 1);
                quat(b, STANCE, 0);
                mix(q, a, b, M4.ss(0.75f, 1.4f, t));
            } else {
                quat(a, k[i], 1);
                quat(b, k[i + 1], 1);
                mix(q, a, b, (t - k[i][0]) / (k[i + 1][0] - k[i][0]));
            }
        } else {
            active = false;
            quat(a, STANCE, 0);
            quat(b, LIFT, 0);
            mix(q, a, b, bl);
            BatPoser.spin(q, 0.04f * (float) Math.sin(clock * 2.1f), 0.03f * (float) Math.sin(clock * 1.3f), 0f);
        }
        if (s < 0) {
            q[2] = -q[2];
            q[3] = -q[3];
        }
        float dt = Math.max(0.001f, clock - lastClock);
        lastClock = clock;
        float d = Math.abs(q[0] * last[0] + q[1] * last[1] + q[2] * last[2] + q[3] * last[3]);
        speed = 2f * (float) Math.acos(Math.min(1f, d)) / dt;
        System.arraycopy(q, 0, last, 0, 4);
    }

    /** Rotation whose toe points along k[o..o+2] with the face as close as possible to k[o+3..]. */
    static void quat(float[] q, float[] k, int o) {
        float yx = -k[o], yy = -k[o + 1], yz = -k[o + 2];
        float l = 1f / M4.len(yx, yy, yz);
        yx *= l;
        yy *= l;
        yz *= l;
        float zx = -k[o + 3], zy = -k[o + 4], zz = -k[o + 5];
        float d = zx * yx + zy * yy + zz * yz;
        zx -= yx * d;
        zy -= yy * d;
        zz -= yz * d;
        l = 1f / Math.max(1e-4f, M4.len(zx, zy, zz));
        zx *= l;
        zy *= l;
        zz *= l;
        float[] m = {yy * zz - yz * zy, yz * zx - yx * zz, yx * zy - yy * zx, yx, yy, yz, zx, zy, zz};
        Rig.toQuat(m, q, 0);
    }

    private static void mix(float[] q, float[] a, float[] b, float t) {
        float d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
        float s = d < 0 ? -t : t, l = 0;
        for (int i = 0; i < 4; i++) {
            q[i] = a[i] * (1 - t) + b[i] * s;
            l += q[i] * q[i];
        }
        l = 1f / (float) Math.sqrt(Math.max(1e-9f, l));
        for (int i = 0; i < 4; i++) {
            q[i] *= l;
        }
    }
}
