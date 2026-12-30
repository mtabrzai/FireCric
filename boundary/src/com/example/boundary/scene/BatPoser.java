package com.example.boundary.scene;

import com.example.boundary.game.BatState;
import com.example.boundary.game.Batter;
import com.example.boundary.game.Delivery;
import com.example.boundary.game.Match;

/**
 * Turns the phone's movement into a batter: the bat takes the phone's exact orientation, the
 * hands move to wherever a batter's hands would be for that bat angle, and arms, shoulders
 * and feet follow. Everything is worked out right-handed and mirrored for left-handers.
 */
final class BatPoser {
    /** Bat angle to hand position (from mid-shoulder): toe direction xyz -> hands xyz. */
    private static final float[][] HANDS = {
            {0f, -1f, 0f, 0.31f, -0.57f, -0.02f},
            {0f, -0.6f, -0.8f, 0.24f, -0.44f, -0.36f},
            {0f, 0f, -1f, 0.24f, -0.24f, -0.44f},
            {0f, 0.72f, -0.70f, 0.10f, 0.02f, -0.44f},
            {0f, 1f, 0f, 0.16f, -0.10f, -0.06f},
            {0.1f, 0.62f, 0.78f, 0.24f, -0.30f, 0.30f},
            {0f, -0.2f, 1f, 0.24f, -0.50f, 0.24f},
            {1f, -0.1f, 0f, 0.44f, -0.30f, -0.04f},
            {-1f, 0f, 0f, 0.04f, -0.12f, -0.38f},
            {0.7f, 0.5f, 0.5f, 0.36f, -0.24f, 0.16f},
            {-0.6f, 0.6f, 0.5f, -0.02f, 0.06f, -0.26f},
    };

    final float[] batQ = {1f, 0f, 0f, 0f};
    /** World position of the grip centre. */
    float gx, gy, gz;
    private float hx = 0.31f, hy = -0.57f, hz;
    private float open, front, shift, crouch, lift;
    private final RemoteBat remote;
    private final Rig.Pose tmp = new Rig.Pose();
    private final float[] m3 = new float[9];

    BatPoser(RemoteBat r) {
        remote = r;
    }

    /** Builds the striker's pose (relative to his feet) and the world transform of the bat. */
    void pose(Match m, Rig rig, Rig.Pose o, double now, float dt, float clock) {
        Batter b = m.striker();
        boolean lh = b.left;
        float s = lh ? -1f : 1f;
        BatState bs = m.bat(b.slot);
        boolean live = m.hasPhone(b.slot) && now - bs.timeMs < 1200;
        float[] q = batQ;
        Match.Phase ph = m.phase();
        if (live) {
            // bring the sample forward by its age so the bat doesn't trail the hand
            float age = (float) M4.clamp((float) (now - bs.timeMs) / 1000f + 0.012f, 0f, 0.055f);
            q[0] = bs.qw;
            q[1] = bs.qx;
            q[2] = bs.qy;
            q[3] = bs.qz;
            spin(q, bs.wx * age, bs.wy * age, bs.wz * age);
        } else {
            remote.orientation(q, m, clock);
        }
        if (lh) {
            q[2] = -q[2];
            q[3] = -q[3];
        }
        float speed = live ? bs.speed : remote.speed();

        Rig.toMat(q, 0, m3);
        float tx = -m3[3], ty = -m3[4], tz = -m3[5];

        // hands for this bat angle
        float wsum = 0, ax = 0, ay = 0, az = 0;
        for (float[] k : HANDS) {
            float l = M4.len(k[0], k[1], k[2]);
            float w = (float) Math.exp(5.5f * ((tx * k[0] + ty * k[1] + tz * k[2]) / l - 1f));
            wsum += w;
            ax += w * k[3];
            ay += w * k[4];
            az += w * k[5];
        }
        ax /= wsum;
        ay /= wsum;
        az /= wsum;
        float e = M4.ease(dt, speed > 6f ? 0.035f : 0.07f);
        hx += (ax - hx) * e;
        hy += (ay - hy) * e;
        hz += (az - hz) * e;

        // footwork: forward to the full ball, back to the short one, across to the line
        float ap = m.approach();
        Delivery d = m.delivery();
        boolean facing = ph == Match.Phase.DELIVERY;
        boolean after = ph == Match.Phase.INPLAY && m.sinceHit() < 0.8f || ph == Match.Phase.DEAD && m.phaseTime() < 0.8f && !m.running();
        float wantFront = 0f, wantShift = 0f, wantCrouch = 0f;
        if (facing || after) {
            float k = facing ? M4.ss(0.30f, 0.85f, ap) : 1f;
            float f = "SHORT".equals(d.length) ? -0.85f : "GOOD LENGTH".equals(d.length) ? 0.55f : 1f;
            wantFront = f * k;
            float line = d.batX * s;
            wantShift = M4.clamp(line - 0.02f, -0.26f, 0.38f) * (facing ? M4.ss(0.2f, 0.75f, ap) : 1f);
            wantCrouch = (d.batY < 0.35f ? 0.10f : 0f) * k;
        }
        front += (wantFront - front) * M4.ease(dt, 0.11f);
        shift += (wantShift - shift) * M4.ease(dt, 0.12f);
        crouch += (wantCrouch - crouch) * M4.ease(dt, 0.12f);
        boolean cheer = ph == Match.Phase.FINISHED && m.won();
        lift += ((cheer ? 1f : 0f) - lift) * M4.ease(dt, 0.25f);

        // chest turns with the hands: closed in the backlift, open through the shot
        float wantOpen = M4.clamp((-hz + 0.10f) / 0.46f, -0.35f, 1.2f) + (tx < -0.35f ? 0.25f : 0f);
        open += (wantOpen - open) * M4.ease(dt, 0.07f);
        float breathe = (float) Math.sin(clock * 1.7f);
        float tap = ph == Match.Phase.READY || ph == Match.Phase.RUNUP ? 0.5f + 0.5f * breathe : 0f;

        float pz = -0.02f - 0.26f * Math.max(0f, front) + 0.20f * Math.max(0f, -front);
        float py = rig.hip - 0.105f - 0.05f * Math.abs(front) - crouch - 0.004f * breathe;
        float pxl = shift * 0.72f;
        o.x = pxl;
        o.y = py;
        o.z = pz;
        float pelvisYaw = -80f + 34f * open;
        float chestYaw = -72f + 66f * open;
        float lean = 26f - 12f * M4.clamp(open, 0f, 1f) + 6f * front + crouch * 60f;
        Rig.euler(o.q, Rig.PELVIS * 4, pelvisYaw, lean * 0.45f, 0f);
        Rig.euler(o.q, Rig.CHEST * 4, chestYaw, lean, -5f + 9f * front);
        // eyes level, on the ball
        float look = ph == Match.Phase.INPLAY || ph == Match.Phase.DEAD ? headTo(m, b, s) : -9f;
        look = M4.clamp(look, chestYaw - 78f, chestYaw + 78f);
        Rig.euler(o.q, Rig.HEAD * 4, look, 7f, 0f);
        rig.torso(o);

        // feet
        float fz = -0.29f - 0.46f * Math.max(0f, front) + 0.10f * Math.max(0f, -front);
        float bz = 0.25f + 0.06f * Math.max(0f, front) + 0.34f * Math.max(0f, -front);
        float ffx = 0.02f + shift * (front > 0f ? 0.85f : 0.55f), bfx = 0.0f + shift * (front < 0f ? 0.8f : 0.45f);
        float step = facing ? (float) Math.sin(M4.clamp((ap - 0.35f) / 0.45f, 0f, 1f) * Math.PI) * 0.09f * Math.abs(wantFront) : 0f;
        rig.leg(o, false, ffx, rig.ankle + step, fz, 0.75f, 0f, -0.75f, -62f + 26f * Math.max(0f, front), 0f);
        rig.leg(o, true, bfx, rig.ankle, bz, 0.95f, 0f, 0.1f, -88f, front > 0.3f ? 24f * front : 0f);

        // mid-shoulder is the anchor for the hands
        float sx = (o.p[Rig.UARM_L * 3] + o.p[Rig.UARM_R * 3]) / 2f;
        float sy = (o.p[Rig.UARM_L * 3 + 1] + o.p[Rig.UARM_R * 3 + 1]) / 2f;
        float sz = (o.p[Rig.UARM_L * 3 + 2] + o.p[Rig.UARM_R * 3 + 2]) / 2f;
        float X = sx + hx, Y = sy + hy + 0.012f * tap, Z = sz + hz;

        // steer the sweet spot onto the ball around contact
        float cx = b.x * s, cz = b.z;
        float wBall = 0f;
        if (facing && ap > 0.80f && ap < 1.12f && speed > 3.2f && m.canStillHit()) {
            wBall = M4.ss(0.80f, 0.98f, ap);
        } else if (ph == Match.Phase.INPLAY && m.sinceHit() < 0.24f) {
            wBall = 1f - M4.ss(0.05f, 0.24f, m.sinceHit());
        }
        if (wBall > 0f) {
            float bx, by, bzz;
            if (facing) {
                bx = m.ballX() * s;
                by = m.ballY();
                bzz = Math.max(m.ballZ(), Delivery.BAT_Z - 0.9f);
            } else {
                bx = m.hitPath().x[0] * s;
                by = m.hitPath().y[0];
                bzz = m.hitPath().z[0];
            }
            float px = bx - cx + tx * -0.56f - X, pyy = by + ty * -0.56f - Y, pzz = bzz - cz + tz * -0.56f - Z;
            float l = M4.len(px, pyy, pzz);
            float k = wBall * Math.min(1f, 0.62f / Math.max(0.01f, l));
            X += px * k;
            Y += pyy * k;
            Z += pzz * k;
        }
        // never through the turf
        float toe = Y + ty * 0.85f;
        if (toe < 0.02f) {
            Y += 0.02f - toe;
        }
        if (lift > 0.01f) {                       // bat raised to the crowd
            X = M4.lerp(X, sx + 0.12f, lift);
            Y = M4.lerp(Y, sy + 0.42f, lift);
            Z = M4.lerp(Z, sz - 0.18f, lift);
        }
        // top hand above, bottom hand next to the blade
        float hxu = m3[3], hyu = m3[4], hzu = m3[5];
        rig.grip(o, false, X + hxu * 0.088f, Y + hyu * 0.088f, Z + hzu * 0.088f, hxu, hyu, hzu, 0.15f, 0.25f + 0.35f * open, -1f);
        rig.grip(o, true, X - hxu * 0.020f, Y - hyu * 0.020f, Z - hzu * 0.020f, hxu, hyu, hzu, 0.35f, -0.75f, 0.75f);
        gx = X + cx;
        gy = Y;
        gz = Z + cz;
        if (lh) {
            rig.mirror(o, tmp);
            q[2] = -q[2];
            q[3] = -q[3];
            gx = -gx;
        }
    }

    private float headTo(Match m, Batter b, float s) {
        float a = (float) Math.toDegrees(Math.atan2(-(m.ballX() - b.x) * s, -(m.ballZ() - b.z)));
        return a > 60f ? a - 0f : a;
    }

    /** q = exp(w) * q for a small world-space rotation. */
    static void spin(float[] q, float x, float y, float z) {
        float a = M4.len(x, y, z);
        if (a < 1e-5f) {
            return;
        }
        float s = (float) Math.sin(a / 2) / a, c = (float) Math.cos(a / 2);
        x *= s;
        y *= s;
        z *= s;
        float w0 = q[0], x0 = q[1], y0 = q[2], z0 = q[3];
        q[0] = c * w0 - x * x0 - y * y0 - z * z0;
        q[1] = c * x0 + x * w0 + y * z0 - z * y0;
        q[2] = c * y0 - x * z0 + y * w0 + z * x0;
        q[3] = c * z0 + x * y0 - y * x0 + z * w0;
    }
}
