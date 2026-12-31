package com.example.boundary.game;

/**
 * A simulated ball flight, sampled every 1/120 s. Metres and seconds, with gravity, air
 * drag, bounces and rolling. World axes: x right (as the batter sees it), y up, z from the
 * bowler (-) towards the batter (+); the origin is the middle of the pitch.
 */
public final class BallPath {

    public static final float DT = 1f / 120f;
    public static final float R = 0.036f;
    static final float G = 9.81f;
    /** 0.5 * air density * drag coefficient * area / mass. */
    static final float DRAG = 0.0061f;

    public final float[] x, y, z;
    public int n;
    /** Sample index of the first bounce, or -1. */
    public int firstBounce = -1;
    /** Sample index where the ball crosses the rope, or -1. */
    public int ropeAt = -1;
    public boolean overTheRope;

    public BallPath(int cap) {
        x = new float[cap];
        y = new float[cap];
        z = new float[cap];
    }

    void add(float px, float py, float pz) {
        if (n < x.length) {
            x[n] = px;
            y[n] = py;
            z[n] = pz;
            n++;
        }
    }

    public float duration() {
        return (n - 1) * DT;
    }

    public static float at(float[] a, int n, float t) {
        float f = t / DT;
        if (f <= 0f) {
            return a[0];
        }
        int i = (int) f;
        if (i >= n - 1) {
            return a[n - 1];
        }
        f -= i;
        return a[i] * (1f - f) + a[i + 1] * f;
    }

    public float x(float t) {
        return at(x, n, t);
    }

    public float y(float t) {
        return at(y, n, t);
    }

    public float z(float t) {
        return at(z, n, t);
    }

    /** Speed (m/s) at time t. */
    public float speed(float t) {
        int i = Math.max(0, Math.min(n - 2, (int) (t / DT)));
        float dx = x[i + 1] - x[i], dy = y[i + 1] - y[i], dz = z[i + 1] - z[i];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz) / DT;
    }

    /** First time the ball reaches depth z (moving towards the batter), or -1. */
    public float timeAtZ(float target) {
        for (int i = 1; i < n; i++) {
            if (z[i] >= target) {
                float f = (target - z[i - 1]) / Math.max(1e-6f, z[i] - z[i - 1]);
                return (i - 1 + f) * DT;
            }
        }
        return -1f;
    }

    /**
     * The ball off the bat: flight, bounces on the outfield, rolling to a stop, and what
     * happens at the boards or in the stand once it has crossed the rope.
     */
    public static BallPath hit(int venue, float px, float py, float pz, float vx, float vy, float vz, float curl) {
        BallPath p = new BallPath((int) (11f / DT));
        boolean roll = false;
        boolean dead = false;
        for (int i = 0; i < p.x.length; i++) {
            p.add(px, py, pz);
            if (dead) {
                break;
            }
            float r = (float) Math.sqrt(px * px + pz * pz);
            if (p.ropeAt < 0 && r >= Field.ROPE) {
                p.ropeAt = i;
                p.overTheRope = p.firstBounce < 0;
            }
            float v = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
            float vh = (float) Math.sqrt(vx * vx + vz * vz);
            if (roll) {
                float dec = (2.3f + 0.0035f * vh * vh) * DT;
                if (vh <= dec) {
                    dead = true;
                    continue;
                }
                float k = (vh - dec) / vh;
                vx *= k;
                vz *= k;
                vy = 0f;
                py = R;
            } else {
                float d = DRAG * v * DT;
                vx -= vx * d;
                vy -= vy * d + G * DT;
                vz -= vz * d;
                // side spin bends the flight a touch
                vx += -vz * curl * DT;
                vz += vx * curl * DT;
            }
            px += vx * DT;
            py += vy * DT;
            pz += vz * DT;
            float floor = R + Field.standHeight(venue, px, pz);
            if (!roll && py < floor && vy < 0f) {
                if (p.firstBounce < 0) {
                    p.firstBounce = i + 1;
                }
                py = floor;
                boolean stand = floor > R + 0.05f;
                boolean pitch = Math.abs(px) < 1.5f && Math.abs(pz) < 10.5f;
                float e = stand ? 0.22f : pitch ? 0.52f : 0.40f;
                float f = stand ? 0.35f : pitch ? 0.88f : 0.80f;
                vy = -vy * e;
                vx *= f;
                vz *= f;
                if (vy < 0.55f) {
                    vy = 0f;
                    roll = true;
                    if (stand) {
                        dead = true;
                    }
                }
            }
            // advertising boards ring the ground just outside the rope
            float r2 = (float) Math.sqrt(px * px + pz * pz);
            if (r < Field.BOARDS && r2 >= Field.BOARDS && py < Field.BOARD_H) {
                float nx = px / r2, nz = pz / r2;
                float vn = vx * nx + vz * nz;
                vx -= 1.25f * vn * nx;
                vz -= 1.25f * vn * nz;
                vx *= 0.35f;
                vz *= 0.35f;
                px = nx * (Field.BOARDS - 0.05f);
                pz = nz * (Field.BOARDS - 0.05f);
            }
        }
        return p;
    }
}
