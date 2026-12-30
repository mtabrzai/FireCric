package com.example.boundary.scene;

import com.example.boundary.game.Batter;
import com.example.boundary.game.Field;
import com.example.boundary.game.Fielder;
import com.example.boundary.game.Match;

/** The television director: behind the bat for the delivery, then follows the story. */
final class CameraRig {
    float ex = 0.6f, ey = 2f, ez = 14.6f, ax, ay = 1f, az = -4f, fov = 34f;
    /** Raised for a moment on big hits. */
    float shake;
    private int shot = -1;
    private float t, sx, sy;
    private float bx, by, bz;
    private Match.Phase lastPhase;
    private boolean cut = true;

    private static final int BEHIND = 0, FOLLOW = 1, REVERSE = 2, CREASE = 3, UMPIRE = 4, STUMPS = 5, HERO = 6, ORBIT = 7, LOBBY = 8, CATCHER = 9;

    void update(Match m, float dt, float clock) {
        Match.Phase p = m.phase();
        t += dt;
        int want = shot;
        float side = m.striker().left ? -1f : 1f;
        switch (p) {
            case LOBBY:
                want = LOBBY;
                break;
            case INTRO:
                want = ORBIT;
                break;
            case BREAK:
                want = ORBIT;
                break;
            case FINISHED:
                want = m.phaseTime() < 5f && m.won() ? HERO : ORBIT;
                break;
            case READY:
            case RUNUP:
            case DELIVERY:
                want = BEHIND;
                break;
            case INPLAY:
                if (m.shot() != null && m.shot().block) {
                    want = BEHIND;
                } else if (shot == BEHIND || shot == FOLLOW || shot == REVERSE) {
                    boolean back = Math.abs(m.shot().dirDeg) > 104f;
                    want = back ? (m.sinceHit() > 0.22f ? REVERSE : BEHIND) : FOLLOW;
                }
                if (m.throwInAir() && m.running() && dist(m.ballX(), m.ballZ(), 0, m.throwEnd() * Field.CREASE_Z) < 26f) {
                    want = CREASE;
                }
                break;
            case DEAD:
                String s = m.lastSymbol();
                float pt = m.phaseTime();
                if ("W".equals(s)) {
                    String how = m.headline();
                    if ("BOWLED".equals(how)) {
                        want = pt < 0.35f ? BEHIND : pt < 2.4f ? STUMPS : HERO;
                    } else if ("CAUGHT".equals(how)) {
                        want = pt < 0.9f ? shot : CATCHER;
                    } else {
                        want = CREASE;
                    }
                } else if ("4".equals(s) || "6".equals(s)) {
                    want = pt < 1.5f ? shot : UMPIRE;
                }
                break;
        }
        if (want != shot) {
            boolean smooth = shot == BEHIND && want == FOLLOW || shot == FOLLOW && want == FOLLOW;
            cut = !smooth;
            shot = want;
            t = 0f;
        }
        if (p != lastPhase) {
            if (p == Match.Phase.READY) {
                cut = true;
            }
            lastPhase = p;
        }
        // smoothed ball position
        float k = cut ? 1f : M4.ease(dt, 0.07f);
        bx += (m.ballX() - bx) * k;
        by += (m.ballY() - by) * k;
        bz += (m.ballZ() - bz) * k;

        float tex = ex, tey = ey, tez = ez, tax = ax, tay = ay, taz = az, tf = fov, tau = 0.25f;
        switch (shot) {
            case BEHIND: {
                float a = m.phase() == Match.Phase.DELIVERY ? M4.clamp(m.approach(), 0f, 1.1f) : 0f;
                tex = 0.62f * side;
                tey = 1.92f - 0.10f * a;
                tez = 14.35f - 0.45f * a;
                tax = 0.10f * side;
                tay = 0.42f;
                taz = -2.0f;
                tf = 34.5f - 2.0f * a;
                tau = 0.30f;
                break;
            }
            case FOLLOW: {
                double d = Math.toRadians(m.shot() == null ? 0 : m.shot().dirDeg);
                float q = M4.ss(0f, 1.1f, m.sinceHit());
                float back = 15.5f;
                tex = (float) -Math.sin(d) * back * 0.72f * q + 0.62f * side * (1 - q);
                tez = M4.lerp(14.2f, 8.8f + (float) Math.cos(d) * back * 0.62f, q);
                float far = dist(bx, bz, tex, tez);
                tey = M4.lerp(1.9f, 5.2f + Math.min(5f, far * 0.07f), q);
                tax = bx;
                tay = Math.max(0.6f, by * 0.75f);
                taz = bz;
                tf = M4.clamp(1100f / Math.max(18f, far), 15f, 38f);
                tau = 0.26f;
                break;
            }
            case REVERSE: {
                double d = Math.toRadians(m.shot() == null ? 180 : m.shot().dirDeg);
                tex = (float) -Math.sin(d) * 13f;
                tez = -9f;
                tey = 5.6f;
                float far = dist(bx, bz, tex, tez);
                tax = bx;
                tay = Math.max(0.6f, by * 0.75f);
                taz = bz;
                tf = M4.clamp(1100f / Math.max(18f, far), 15f, 40f);
                tau = 0.22f;
                break;
            }
            case CREASE: {
                int e = m.throwInAir() ? m.throwEnd() : m.stumpsEnd();
                float from = m.ballX() > 0 ? -1f : 1f;
                if (t < 0.02f) {
                    sx = from;
                }
                tex = sx * 8.6f;
                tey = 1.55f;
                tez = e * 7.4f;
                tax = 0f;
                tay = 0.72f;
                taz = e * 8.7f;
                tf = 31f - 3f * M4.ss(0f, 2f, t);
                break;
            }
            case UMPIRE:
                tex = -3.4f;
                tey = 1.62f;
                tez = -9.3f;
                tax = -0.9f;
                tay = 1.42f;
                taz = -12.7f;
                tf = 29f - 1.5f * M4.ss(0f, 2f, t);
                break;
            case STUMPS:
                tex = 2.3f * side - 0.3f * t * side;
                tey = 0.62f;
                tez = 6.2f;
                tax = 0f;
                tay = 0.62f;
                taz = 10.0f;
                tf = 30f;
                break;
            case HERO: {
                Batter b = m.striker();
                float a = 0.5f + t * 0.10f;
                tex = b.x + (float) Math.sin(a) * 4.0f * side;
                tey = 1.35f;
                tez = b.z - (float) Math.cos(a) * 4.0f;
                tax = b.x;
                tay = 1.12f;
                taz = b.z;
                tf = 33f;
                break;
            }
            case CATCHER: {
                Fielder f = m.holder();
                float x = f == null ? 0 : f.x, z = f == null ? 0 : f.z;
                float l = Math.max(1f, (float) Math.sqrt(x * x + z * z));
                float in = l > 12f ? 1f : -1f;
                tex = x - x / l * 5.2f * in + 1.6f;
                tez = z - z / l * 5.2f * in;
                tey = 1.7f;
                tax = x;
                tay = 1.0f;
                taz = z;
                tf = 34f;
                break;
            }
            case LOBBY: {
                float sway = (float) Math.sin(clock * 0.21f);
                tex = 1.55f * side + 0.30f * sway;
                tey = 1.42f;
                tez = 13.3f;
                tax = -1.18f * side;
                tay = 1.12f;
                taz = 7.6f;
                tf = 36f;
                break;
            }
            default: {
                float a = clock * 0.055f + 0.7f;
                float r = 46f;
                tex = (float) Math.sin(a) * r;
                tez = (float) Math.cos(a) * r;
                tey = 17f + 4f * (float) Math.sin(clock * 0.13f);
                tax = 0;
                tay = 5f;
                taz = 0;
                tf = 46f;
                break;
            }
        }
        float e = cut ? 1f : M4.ease(dt, tau);
        float ea = cut ? 1f : M4.ease(dt, shot == FOLLOW || shot == REVERSE ? 0.10f : tau);
        ex += (tex - ex) * e;
        ey += (tey - ey) * e;
        ez += (tez - ez) * e;
        ax += (tax - ax) * ea;
        ay += (tay - ay) * ea;
        az += (taz - az) * ea;
        fov += (tf - fov) * e;
        cut = false;
        shake = Math.max(0f, shake - dt * 2.2f);
        sy = shake * shake * 0.05f * (float) Math.sin(clock * 71f);
    }

    /** Holds the camera at {eye xyz, target xyz, fov}. */
    void fix(float[] s) {
        ex = s[0];
        ey = s[1];
        ez = s[2];
        ax = s[3];
        ay = s[4];
        az = s[5];
        fov = s[6];
    }

    void matrix(float[] view) {
        M4.lookAt(view, ex, Math.max(0.35f, ey) + sy, ez, ax, ay + sy, az);
    }

    private static float dist(float a, float b, float c, float d) {
        return (float) Math.sqrt((a - c) * (a - c) + (b - d) * (b - d));
    }
}
