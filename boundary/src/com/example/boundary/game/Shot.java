package com.example.boundary.game;

import java.util.Random;

/**
 * What happens when bat meets ball. The direction comes from the way the player swung (any
 * direction, 360 degrees), nudged by timing; the result depends on timing, power, and
 * whether that kind of stroke suits that kind of ball.
 */
public final class Shot {

    static final int STRAIGHT = 0, CROSS_LEG = 1, CROSS_OFF = 2, SCOOP = 3, BLOCK = 4;

    public String name = "";
    public String timing = "";
    /** Signed timing error in ms: negative = early. */
    public float timingMs;
    /** 0 = far too early, 0.5 = perfect, 1 = far too late. */
    public float meter = 0.5f;
    public float power;
    public float quality;
    /** How well the stroke suited the ball, 0..1. */
    public float suited;
    /** How much the ball did off the pitch to spoil the stroke, 0..1. */
    public float fooled;
    public boolean hit, edge, block, left;
    /** 0 = straight back past the bowler, + to the right, 180 = straight behind. */
    public float dirDeg;
    public float loftDeg;
    public float speed;
    public float curl;
    int family;

    /** Timing windows (ms either side) for the skill of the other side. */
    public static final class Windows {
        public final float perfect, good, poor;

        Windows(float p, float g, float o) {
            perfect = p;
            good = g;
            poor = o;
        }

        public static Windows of(float skill, boolean assist) {
            float k = assist ? 1.3f : 1f;
            return new Windows(by(skill, 55f, 44f, 34f) * k, by(skill, 110f, 88f, 68f) * k, by(skill, 190f, 155f, 120f) * k);
        }
    }

    /** A value for any skill from the ones for EASY (0), MEDIUM (1) and HARD (2). */
    static float by(float skill, float easy, float medium, float hard) {
        return skill <= 1f ? easy + (medium - easy) * skill : medium + (hard - medium) * (skill - 1f);
    }

    private static float band(float v, float lo, float hi, float softLo, float softHi) {
        if (v < lo) {
            return Math.max(0f, 1f - (lo - v) / softLo);
        }
        if (v > hi) {
            return Math.max(0f, 1f - (v - hi) / softHi);
        }
        return 1f;
    }

    static float clamp(float v, float a, float b) {
        return v < a ? a : v > b ? b : v;
    }

    static float ss(float a, float b, float v) {
        float t = clamp((v - a) / (b - a), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    static float wrap(float deg) {
        float d = deg % 360f;
        return d > 180f ? d - 360f : d < -180f ? d + 360f : d;
    }

    public static Shot play(Delivery d, Swing s, float dtMs, int hand, float powerRef, float liftRef,
                            Windows w, boolean assist, Random r) {
        Shot o = new Shot();
        o.timingMs = dtMs;
        o.meter = clamp(0.5f + 0.5f * dtMs / w.poor, 0f, 1f);
        float e = Math.abs(dtMs);
        o.timing = e <= w.perfect ? "PERFECT" : e <= w.good ? "GOOD" : dtMs < 0 ? "EARLY" : "LATE";
        o.power = clamp((s.speed - 3f) / Math.max(4f, powerRef - 3f), 0.05f, 1f);

        // work in a right-hander's frame: + is the off side
        float a = wrap(s.azimuth() * hand);
        float el = s.elevation();
        float up = s.upright();
        float h = d.batY;
        float x = d.batX * hand;
        boolean low = h < 0.62f;
        int fam;
        if (s.remote) {
            // the remote only chooses a direction: play the right stroke for this ball
            if (Math.abs(a) > 128f) {
                fam = SCOOP;
            } else if (a < -45f && (h > 0.66f || d.spin)) {
                fam = CROSS_LEG;
            } else if (a > 58f && h > 0.42f) {
                fam = CROSS_OFF;
            } else {
                fam = STRAIGHT;
            }
        } else if (Math.abs(a) > 122f && el > -25f || el > 62f) {
            fam = SCOOP;
        } else if (up >= 0.52f) {
            fam = STRAIGHT;
        } else {
            fam = a < 0f ? CROSS_LEG : CROSS_OFF;
        }
        o.family = fam;
        if (fam == SCOOP && !s.remote) {
            // the toe comes up in front, so the ball goes over the shoulder: read which one
            a = wrap((float) Math.toDegrees(Math.atan2(s.vx, -(s.vz + 0.9f * Math.max(0f, s.vy)))) * hand);
        }

        float sh;
        switch (fam) {
            case STRAIGHT:
                sh = band(h, 0.12f, 0.92f, 0.12f, 0.34f);
                break;
            case CROSS_LEG:
                sh = low ? band(h, 0.12f, 0.62f, 0.12f, 0.2f) * (d.spin ? 1f : 0.66f) : band(h, 0.62f, 1.55f, 0.3f, 0.4f);
                break;
            case CROSS_OFF:
                sh = low ? band(h, 0.14f, 0.62f, 0.12f, 0.2f) * (d.spin ? 0.92f : 0.55f) : band(h, 0.55f, 1.5f, 0.3f, 0.4f);
                break;
            default:
                sh = h > 1.05f && a > 60f ? 0.85f : band(h, 0.10f, 0.95f, 0.1f, 0.4f) * 0.92f;
                break;
        }
        float sl;
        if (fam == SCOOP) {
            sl = band(x, -0.30f, 0.25f, 0.3f, 0.35f);
        } else if (a > 16f) {
            sl = band(x, 0.00f, 0.62f, 0.38f, 0.3f);
        } else if (a < -16f) {
            sl = band(x, -0.42f, 0.17f, 0.3f, 0.55f);
        } else {
            sl = band(x, -0.20f, 0.36f, 0.3f, 0.4f);
        }
        float suit = clamp(sh * (0.35f + 0.65f * sl), 0.08f, 1f);
        if (s.remote) {
            suit = Math.max(suit, 0.86f);
        }
        if (assist) {
            suit = 0.42f + 0.58f * suit;
        }
        o.suited = suit;

        float t;
        if (e <= w.perfect) {
            t = 1f;
        } else if (e <= w.good) {
            t = lerp(1f, 0.80f, (e - w.perfect) / (w.good - w.perfect));
        } else if (e <= w.poor) {
            t = lerp(0.74f, 0.28f, (e - w.good) / (w.poor - w.good));
        } else {
            t = 0f;
        }
        // a ball that turns or darts is hard to middle, above all when the stroke goes against the movement
        float move = d.moved * hand;
        boolean with = fam == SCOOP || (a > 0f) == (move > 0f) || Math.abs(a) < 12f;
        o.fooled = ss(d.spin ? 0.15f : 0.07f, d.spin ? 0.36f : 0.22f, Math.abs(move)) * (with ? 0.35f : 1f);
        float q = clamp(t * (0.30f + 0.70f * suit) * (1f - 0.36f * o.fooled) + (float) r.nextGaussian() * 0.04f, 0f, 1f);
        o.quality = q;
        if (t <= 0f) {
            return o;                                  // beaten
        }
        float pMiss = ss(0.40f, 0.14f, q) * 0.85f;
        float pEdge = ss(0.66f, 0.28f, q) * 0.60f;
        if (fam == SCOOP) {
            pMiss += 0.07f;                            // always a gamble
        }
        float dice = r.nextFloat();
        if (dice < pMiss) {
            return o;
        }
        float ballV = d.path.speed(d.tBat);
        if (dice < pMiss + pEdge) {
            edge(o, d, a, fam, ballV, r);
        } else {
            clean(o, d, a, el, liftRef, fam, q, dtMs / w.good, ballV, r);
        }
        o.dirDeg = wrap(o.dirDeg);
        name(o, d, low);
        o.dirDeg = wrap(o.dirDeg * hand);
        o.curl *= hand;
        return o;
    }

    private static void clean(Shot o, Delivery d, float a, float el, float liftRef, int fam, float q, float t, float ballV, Random r) {
        o.hit = true;
        t = clamp(t, -1.6f, 1.6f);
        // early drags it round to the leg side, late sends it squarer on the off side
        float steer = fam == SCOOP ? 8f * t : 24f * t;
        o.dirDeg = a + steer + (float) r.nextGaussian() * (3f + 13f * (1f - q));

        float v = (7f + 30f * o.power) * (0.44f + 0.56f * q) * (1f + 0.055f * (float) r.nextGaussian());
        if (Math.abs(wrap(o.dirDeg)) > 98f) {
            v = Math.max(v * 0.80f, ballV * (fam == SCOOP ? 0.34f + 0.16f * q : 0.38f + 0.20f * q));   // deflections use the bowler's pace
        }
        float base = fam == STRAIGHT ? liftRef : liftRef * 0.6f;
        float lift = ss(base - 8f, base + 26f, el);
        float loft;
        switch (fam) {
            case CROSS_LEG: loft = lerp(-4f, 38f, lift) + (d.batY > 1.25f ? 5f : 0f); break;
            case CROSS_OFF: loft = lerp(-7f, 28f, lift) + (d.batY > 1.25f ? 6f : 0f); break;
            case SCOOP: loft = lerp(20f, 44f, clamp(el / 60f, 0f, 1f)); break;
            default: loft = lerp(-5f, 40f, lift); break;
        }
        loft += t < 0f ? 9f * -t * (0.35f + lift) : -5f * t;
        loft += (float) r.nextGaussian() * (1.5f + 8f * (1f - q));
        if ("YORKER".equals(d.length)) {
            v *= 0.74f;                                              // dug out, not smashed
            loft = Math.min(loft, 14f);
        } else if ("FULL TOSS".equals(d.length)) {
            v *= 1.05f;
        } else if (d.spin || d.kph < 115) {
            v *= 0.95f;                                              // no pace to work with
        }
        o.speed = v;
        o.loftDeg = clamp(loft, -12f, 68f);
        o.curl = clamp(o.dirDeg / 90f, -1f, 1f) * 0.04f;
    }

    private static void edge(Shot o, Delivery d, float a, int fam, float ballV, Random r) {
        o.edge = true;
        o.hit = true;
        float k = r.nextFloat();
        boolean cross = fam == CROSS_LEG || fam == CROSS_OFF;
        if (!cross && fam != SCOOP) {
            if (k < 0.62f) {          // outside edge, behind on the off side
                o.dirDeg = 148f + 27f * r.nextFloat();
                o.loftDeg = -7f + 20f * r.nextFloat();
                o.speed = ballV * (0.40f + 0.25f * r.nextFloat());
            } else if (k < 0.82f) {   // inside edge past leg stump
                o.dirDeg = -(136f + 38f * r.nextFloat());
                o.loftDeg = -9f + 10f * r.nextFloat();
                o.speed = ballV * (0.34f + 0.2f * r.nextFloat());
            } else {                  // skied off the splice
                o.dirDeg = a * 0.7f + 70f * (r.nextFloat() - 0.5f);
                o.loftDeg = 52f + 18f * r.nextFloat();
                o.speed = 12f + 9f * o.power + 2f * r.nextFloat();
            }
        } else if (k < 0.55f) {       // top edge, straight up
            float side = a < 0f || fam == SCOOP ? -1f : 1f;
            o.dirDeg = side * (55f + 115f * r.nextFloat());
            o.loftDeg = 46f + 24f * r.nextFloat();
            o.speed = 13f + 9f * o.power;
        } else if (k < 0.82f) {       // bottom edge into the ground
            o.dirDeg = a * 0.6f + 50f * (r.nextFloat() - 0.5f);
            o.loftDeg = -12f;
            o.speed = 5f + 5f * r.nextFloat();
        } else {                      // thin one, fine
            o.dirDeg = (a < 0f ? -1f : 1f) * (150f + 26f * r.nextFloat());
            o.loftDeg = 3f + 16f * r.nextFloat();
            o.speed = ballV * (0.42f + 0.2f * r.nextFloat());
        }
    }

    /** Bat held straight in front without a swing: a dead-bat defence. */
    public static Shot block(Delivery d, int hand, Random r) {
        Shot o = new Shot();
        o.hit = true;
        o.block = true;
        o.family = BLOCK;
        o.name = "DEFENCE";
        o.timing = "SOLID";
        o.quality = 0.7f;
        o.dirDeg = wrap((-20f + 85f * r.nextFloat()) * hand);
        o.loftDeg = -8f;
        o.speed = 2.2f + 4.2f * r.nextFloat();
        return o;
    }

    private static void name(Shot o, Delivery d, boolean low) {
        float a = o.dirDeg;
        boolean up = o.loftDeg > 13f;
        if (o.edge) {
            o.name = o.loftDeg > 40f ? "TOP EDGE" : a > 110f ? "OUTSIDE EDGE" : a < -110f ? "INSIDE EDGE" : "MISTIMED";
            return;
        }
        String l = up ? "LOFTED " : "";
        switch (o.family) {
            case STRAIGHT:
                if (a > 112f) {
                    o.name = "LATE DAB";
                } else if (a > 76f) {
                    o.name = "SQUARE DRIVE";
                } else if (a > 40f) {
                    o.name = up ? "INSIDE-OUT DRIVE" : "COVER DRIVE";
                } else if (a > 17f) {
                    o.name = l + "OFF DRIVE";
                } else if (a > -17f) {
                    o.name = l + "STRAIGHT DRIVE";
                } else if (a > -44f) {
                    o.name = l + "ON DRIVE";
                } else if (a > -104f) {
                    o.name = up ? "PICK-UP FLICK" : "FLICK";
                } else {
                    o.name = "LEG GLANCE";
                }
                break;
            case CROSS_LEG:
                if (low) {
                    o.name = up ? (a > -60f ? "SLOG" : "SLOG SWEEP") : a > -45f ? "HEAVE" : "SWEEP";
                } else {
                    o.name = d.batY > 1.25f && a < -88f ? "HOOK SHOT" : a > -45f ? "SHORT-ARM JAB" : "PULL SHOT";
                }
                break;
            case CROSS_OFF:
                if (low) {
                    o.name = a > 60f ? "REVERSE SWEEP" : "SLASH";
                } else if (a > 116f) {
                    o.name = up ? "UPPER CUT" : "LATE CUT";
                } else {
                    o.name = a > 62f ? (up ? "SLASHED CUT" : "SQUARE CUT") : "BACK-FOOT PUNCH";
                }
                break;
            default:
                o.name = d.batY > 1.05f ? "RAMP SHOT" : a > 0f && a < 160f ? "REVERSE SCOOP" : "SCOOP";
                break;
        }
    }

    /** Launch velocity in world axes. */
    float[] launch() {
        double a = Math.toRadians(dirDeg), l = Math.toRadians(loftDeg);
        return new float[]{(float) (Math.sin(a) * Math.cos(l) * speed), (float) (Math.sin(l) * speed),
                (float) (-Math.cos(a) * Math.cos(l) * speed)};
    }
}
