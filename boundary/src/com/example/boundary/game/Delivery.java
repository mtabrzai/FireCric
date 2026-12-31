package com.example.boundary.game;

import java.util.Random;

/** One ball from the bowler: what it is, and its fully simulated path to the keeper. */
public final class Delivery {

    /** Where the timing is judged: just in front of the batting crease. */
    public static final float BAT_Z = 8.15f;
    static final float RELEASE_Z = -8.55f;
    static final float RELEASE_Y = 2.12f;

    public static final int PACE = 0, SPIN = 1, SWING = 2, BOUNCE = 3, DEATH = 4;
    public static final String[] STYLE = {"PACE", "SPIN", "SWING", "BOUNCE", "DEATH"};

    public String length = "";      // YORKER, FULL, GOOD LENGTH, SHORT, FULL TOSS
    public String variety = "";     // OUTSWINGER, LEG BREAK, SLOWER BALL ...
    public int style;
    public boolean spin;
    public int kph;
    public boolean bounces = true;
    public float pitchX, pitchZ;    // where it lands
    public float batX, batY;        // where it passes the bat
    public float stumpX, stumpY;    // where it passes the stumps
    public float moved;             // how far it darts sideways off the pitch before it reaches the bat, + to the right
    public float tBat;              // path time at BAT_Z
    public float tStumps;
    public BallPath path;
    private float grip = 0.055f;    // how sharply it can turn off the pitch
    private float lively;           // extra bounce

    public boolean hitsStumps() {
        return Math.abs(stumpX) < Field.STUMP_HALF + BallPath.R * 0.8f && stumpY < Field.STUMP_H + BallPath.R * 0.5f;
    }

    /** hand: +1 right-handed striker, -1 left-handed; ground: one of the pitches in Level. */
    static Delivery bowl(int style, int hand, float skill, float pace, int ground, Random r) {
        Delivery d = new Delivery();
        d.style = style;
        d.spin = style == SPIN;
        float roll = r.nextFloat();
        // length: how likely each is depends on the kind of over
        float[] w;
        switch (style) {
            case SPIN: w = new float[]{0.04f, 0.38f, 0.44f, 0.09f, 0.05f}; break;
            case SWING: w = new float[]{0.12f, 0.36f, 0.38f, 0.10f, 0.04f}; break;
            case BOUNCE: w = new float[]{0.05f, 0.10f, 0.27f, 0.55f, 0.03f}; break;
            case DEATH: w = new float[]{0.42f, 0.22f, 0.12f, 0.12f, 0.12f}; break;
            default: w = new float[]{0.10f, 0.22f, 0.50f, 0.14f, 0.04f}; break;
        }
        int len = 0;
        for (float acc = w[0]; len < 4 && roll > acc; ) {
            acc += w[++len];
        }
        d.length = new String[]{"YORKER", "FULL", "GOOD LENGTH", "SHORT", "FULL TOSS"}[len];
        float pz;
        switch (len) {
            case 0: pz = rnd(r, 8.45f, 9.35f); break;
            case 1: pz = d.spin ? rnd(r, 6.2f, 7.6f) : rnd(r, 5.0f, 7.4f); break;
            case 2: pz = d.spin ? rnd(r, 4.2f, 5.8f) : rnd(r, 1.9f, 4.1f); break;
            case 3: pz = d.spin ? rnd(r, 1.6f, 3.4f) : rnd(r, -1.1f, 1.0f); break;
            default: pz = 0f; break;
        }
        d.bounces = len != 4;

        // pace and movement
        float kph;
        float swing = 0f;           // sideways acceleration in the air
        float dev;                  // deviation off the pitch, metres at the stumps
        float s = r.nextBoolean() ? 1f : -1f;
        switch (style) {
            case SPIN:
                kph = rnd(r, 76f, 90f);
                if (r.nextFloat() < 0.58f) {
                    d.variety = "OFF BREAK";
                    dev = -rnd(r, 0.18f, 0.42f);       // turns in to the right-hander
                } else if (r.nextFloat() < 0.7f) {
                    d.variety = "LEG BREAK";
                    dev = rnd(r, 0.20f, 0.46f);
                } else {
                    d.variety = "ARM BALL";
                    dev = 0f;
                    kph += 9f;
                }
                break;
            case SWING:
                kph = rnd(r, 122f, 134f);
                d.variety = s > 0 ? "OUTSWINGER" : "INSWINGER";
                swing = s * rnd(r, 3.0f, 5.2f);
                dev = s * rnd(r, 0f, 0.05f);
                break;
            case DEATH:
                if (r.nextFloat() < 0.28f) {
                    d.variety = "SLOWER BALL";
                    kph = rnd(r, 100f, 112f);
                    dev = s * rnd(r, 0f, 0.10f);
                } else {
                    d.variety = "";
                    kph = rnd(r, 137f, 148f);
                    dev = s * rnd(r, 0f, 0.04f);
                }
                break;
            case BOUNCE:
                kph = rnd(r, 134f, 146f);
                d.variety = len == 3 && r.nextFloat() < 0.5f ? "BOUNCER" : "";
                dev = s * rnd(r, 0f, 0.08f);
                break;
            default:
                kph = rnd(r, 128f, 142f);
                d.variety = r.nextFloat() < 0.45f ? (s > 0 ? "LEG CUTTER" : "OFF CUTTER") : "";
                dev = d.variety.isEmpty() ? 0f : s * rnd(r, 0.05f, 0.14f);
                break;
        }
        if (len == 4) {
            kph *= 0.96f;
            dev = 0f;
        }
        kph *= d.spin ? 0.5f + 0.5f * pace : pace;
        // what the pitch does for the bowler
        d.grip = d.spin ? 0.13f : 0.055f;
        if (ground == Level.DRY) {
            dev *= d.spin ? 1.45f : 1.15f;
            d.grip *= d.spin ? 1.35f : 1.1f;
        } else if (ground == Level.GREEN && !d.spin) {
            dev = dev * 1.7f + (d.bounces ? s * rnd(r, 0.04f, 0.14f) : 0f);
            d.grip *= 1.5f;
        } else if (ground == Level.HARD) {
            d.lively = 0.11f;
            kph *= 1.03f;
        }
        d.kph = Math.round(kph);

        // line at the stumps: on the wickets, outside off, or down leg
        float q = r.nextFloat();
        float line;
        float on = 0.30f + 0.08f * Shot.clamp(skill, 0f, 1f);
        if (q < on) {
            line = rnd(r, -0.09f, 0.10f);
        } else if (q < 0.86f) {
            line = rnd(r, 0.13f, d.spin ? 0.42f : 0.50f);
        } else {
            line = -rnd(r, 0.13f, 0.26f);
        }
        float sx = line * hand;
        dev *= hand;
        swing *= hand;
        float rx = (d.spin ? 0.55f : 0.62f);       // right-arm over the wicket
        solve(d, rx, kph / 3.6f, pz, sx, dev, swing, r);
        return d;
    }

    private static float rnd(Random r, float a, float b) {
        return a + (b - a) * r.nextFloat();
    }

    /** Finds the launch that lands on the chosen spot, then flies it through to the keeper. */
    private static void solve(Delivery d, float rx, float speed, float pz, float sx, float dev, float swing, Random r) {
        float aimZ = d.bounces ? pz : BAT_Z;
        float aimY = d.bounces ? BallPath.R : rnd(r, 0.45f, 0.95f);
        // where it must pitch so that the straight-on line plus movement reaches sx
        float run = Field.STUMPS_Z - RELEASE_Z;
        float toAim = aimZ - RELEASE_Z;
        float base = sx - (d.bounces ? dev : 0f);
        float px = rx + (base - rx) * toAim / run;
        float vz = speed, vy = -1f, vx = (px - rx) / (toAim / speed);
        float[] o = new float[4];
        for (int it = 0; it < 10; it++) {
            fly(rx, vx, vy, vz, swing, aimZ, o);
            vy += (aimY - o[1]) / o[3];
            vx += (px - o[0]) / o[3];
        }
        BallPath p = new BallPath((int) (3.2f / BallPath.DT));
        float x = rx, y = RELEASE_Y, z = RELEASE_Z;
        boolean up = false;
        for (int i = 0; i < p.x.length; i++) {
            p.add(x, y, z);
            float v = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
            float k = BallPath.DRAG * v * BallPath.DT;
            vx -= vx * k;
            vy -= vy * k + BallPath.G * BallPath.DT;
            vz -= vz * k;
            if (!up) {
                vx += swing * BallPath.DT;
            }
            x += vx * BallPath.DT;
            y += vy * BallPath.DT;
            z += vz * BallPath.DT;
            if (y < BallPath.R && vy < 0f) {
                y = BallPath.R;
                if (!up) {
                    up = true;
                    p.firstBounce = i + 1;
                    d.pitchX = x;
                    d.pitchZ = z;
                    float e = d.lively + (d.spin ? 0.66f : 0.60f + 0.05f * r.nextFloat());
                    // back-of-a-length balls lose more of their bounce, so bouncers stay hittable
                    float dig = d.spin ? 0f : Math.max(0f, Math.min(1f, (1.6f - z) / 2.6f));
                    vy = -vy * (e - 0.13f * dig) + (d.spin ? 0.25f : 0.55f - 0.45f * dig);
                    vz *= d.spin ? 0.80f : 0.87f;
                    float t = Math.max(0.03f, (Field.STUMPS_Z - z) / vz);
                    vx = (sx - x) / t;
                    // a ball can only turn so far off the pitch
                    float max = vz * d.grip;
                    float straight = (px - rx) / toAim * vz;
                    vx = Math.max(straight - max, Math.min(straight + max, vx));
                    float turned = swing == 0f ? (vx - straight) * t : dev;
                    d.moved = turned * Math.max(0f, BAT_Z - z) / Math.max(0.5f, Field.STUMPS_Z - z);
                } else {
                    vy = -vy * 0.45f;
                    vz *= 0.8f;
                    vx *= 0.8f;
                }
            }
        }
        d.path = p;
        d.tBat = p.timeAtZ(BAT_Z);
        d.tStumps = p.timeAtZ(Field.STUMPS_Z);
        d.batX = p.x(d.tBat);
        d.batY = p.y(d.tBat);
        d.stumpX = p.x(d.tStumps);
        d.stumpY = p.y(d.tStumps);
        if (!d.bounces) {
            d.pitchX = d.batX;
            d.pitchZ = BAT_Z;
        }
    }

    private static void fly(float rx, float vx, float vy, float vz, float swing, float toZ, float[] o) {
        float x = rx, y = RELEASE_Y, z = RELEASE_Z, t = 0f;
        while (z < toZ && t < 3f) {
            float v = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
            float k = BallPath.DRAG * v * BallPath.DT;
            vx -= vx * k - swing * BallPath.DT;
            vy -= vy * k + BallPath.G * BallPath.DT;
            vz -= vz * k;
            x += vx * BallPath.DT;
            y += vy * BallPath.DT;
            z += vz * BallPath.DT;
            t += BallPath.DT;
        }
        o[0] = x;
        o[1] = y;
        o[2] = z;
        o[3] = Math.max(0.05f, t);
    }
}
