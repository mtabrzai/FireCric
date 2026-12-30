package com.example.boundaryremote;

/**
 * Turns phone motion into a cricket bat. Pure maths, no Android types, so it is tested with
 * simulated swings.
 *
 * Setting up takes two steps: point the phone at the TV (that gives the direction of the
 * bowler), then hold it down like a bat (that gives how it sits in the hand). From then on
 * the bat has the phone's exact orientation in the room.
 *
 * Bat space: toe = -y, hitting face = -z. World: +x right, +y up, -z towards the TV.
 */
public final class BatTracker {

    public interface Out {
        /** Bat orientation (w,x,y,z) and angular velocity (rad/s, world axes). */
        void pose(double timeMs, float[] q, float ax, float ay, float az);

        /**
         * A swing: peak speed (rad/s), toe velocity direction, toe direction. "lift" means it
         * began from the stance and not towards the bowler, so it could be the backlift; the
         * TV knows where the ball is and decides.
         */
        void swing(double timeMs, float speed, float vx, float vy, float vz, float dx, float dy, float dz, boolean lift);

        /** Progress of the hold-still step, 0..1; 1 means the bat is ready. */
        void settling(float q);
    }

    public static final int NEEDS_AIM = 0, NEEDS_STANCE = 1, READY = 2;

    private static final float SWING_ON = 3.6f;
    /** A time that has not happened; clocks may start anywhere, even below zero. */
    private static final double NEVER = Double.NaN;

    private final Out out;
    private volatile int state = NEEDS_AIM;

    // latest orientation: device axes to the sensor world (z up)
    private final float[] q = {1, 0, 0, 0};
    private double qT = NEVER;
    private boolean haveGyro;
    private final float[] w = new float[3];      // angular velocity, device axes
    // heading of the TV in the sensor world (unit, horizontal), and the bat's face in device axes
    private float fx = 0, fy = 1;
    private float gripS = 0, gripC = 1;
    // drift correction, from the compass and from the player's own stance
    private boolean haveMag;
    private float magYaw, magRef;
    private boolean magRefSet;
    /** Compass readings still to collect after the sensors restarted; 0 = settled. */
    private int recheck;
    private double recheckT = NEVER;
    private boolean firstStance, stanceSeen;
    /** How far off the TV's direction he has been standing lately, and a turn still to be made (rad). */
    private float stance, turnLeft;
    private int stances;

    private float still;
    private double stillT = NEVER;
    private double lastPose = NEVER;

    // swing detector
    private boolean swinging;
    private double startT, peakT;
    private float peak;
    private final float[] peakV = new float[3], peakD = new float[3], startD = new float[3];
    private float coolBelow = 0, usual = 11f;
    private final float[] lastV = new float[3];
    private static final int N = 64;
    private final double[] rT = new double[N];
    private final float[][] rV = new float[N][4];
    private int rAt;
    /** Current speed of the toe (rad/s), for ignoring taps in mid-swing. */
    private volatile float toeSpeed;

    public BatTracker(Out o) {
        out = o;
    }

    public int state() {
        return state;
    }

    public float toeSpeed() {
        return toeSpeed;
    }

    /** Starts the set-up again. */
    public synchronized void reset() {
        state = NEEDS_AIM;
        still = 0;
        swinging = false;
        magRefSet = false;
        recheck = 0;
        firstStance = stanceSeen = false;
        stance = turnLeft = 0;
        stances = 0;
    }

    /**
     * The sensors were switched off and on again (the app was in the background), which can
     * change what they call forward. The compass puts it right; without one, aim again.
     */
    public synchronized void restarted() {
        qT = NEVER;
        haveMag = false;
        haveGyro = false;
        swinging = false;
        still = 0;
        stillT = NEVER;
        toeSpeed = 0;
        if (state == READY) {
            if (magRefSet) {
                recheck = 10;
                recheckT = NEVER;
                firstStance = true;
            } else {
                state = NEEDS_AIM;
            }
        } else if (state == NEEDS_STANCE) {
            state = NEEDS_AIM;
        }
    }

    // ----------------------------------------------------------------- set-up
    /** Step 1: the player says the phone is pointing at the TV. False if it clearly is not. */
    public synchronized boolean aim() {
        if (Double.isNaN(qT)) {
            return false;
        }
        float[] y = axis(1);
        float h = (float) Math.sqrt(y[0] * y[0] + y[1] * y[1]);
        if (h < 0.55f) {
            return false;                        // pointing at the floor or ceiling
        }
        fx = y[0] / h;
        fy = y[1] / h;
        still = 0;
        stillT = NEVER;
        state = NEEDS_STANCE;
        return true;
    }

    /** True while the phone's top edge points down, as a bat would. */
    public synchronized boolean pointingDown() {
        return !Double.isNaN(qT) && axis(1)[2] < -0.74f;
    }

    private float settle(double t) {
        float dt = Double.isNaN(stillT) ? 0 : (float) Math.min(0.1, (t - stillT) / 1000);
        stillT = t;
        boolean ok = axis(1)[2] < -0.74f && Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]) < (haveGyro ? 0.9 : 1.5);
        still = ok ? still + dt : Math.max(0f, still - dt * 2f);
        float q = Math.min(1f, still / 0.8f);
        if (q >= 1f) {
            takeGrip();
            state = READY;
            still = 0;
        }
        return q;
    }

    /** Whatever side of the phone faces the TV in the stance becomes the face of the bat. */
    private void takeGrip() {
        float[] x = axis(0), z = axis(2);
        float a = x[0] * fx + x[1] * fy, c = z[0] * fx + z[1] * fy;
        float l = (float) Math.sqrt(a * a + c * c);
        if (l > 0.2f) {
            gripS = a / l;
            gripC = c / l;
        }
        if (haveMag) {
            magRef = magYaw;
            magRefSet = true;
        }
    }

    // ----------------------------------------------------------------- sensors
    /** Game rotation vector: device to world, drift-free tilt, slowly drifting heading. */
    public void orientation(double t, float qw, float qx, float qy, float qz) {
        float s = turned(t, qw, qx, qy, qz);
        if (s >= 0f) {
            out.settling(s);                     // outside the lock: the listener has its own
        }
    }

    /** Returns the progress of the hold-still step, or -1 outside it. */
    private synchronized float turned(double t, float qw, float qx, float qy, float qz) {
        float n = (float) Math.sqrt(qw * qw + qx * qx + qy * qy + qz * qz);
        if (!(n > 0.5f) || Float.isInfinite(n)) {
            return -1f;
        }
        qw /= n;
        qx /= n;
        qy /= n;
        qz /= n;
        if (!haveGyro && t > qT + 1) {
            // no gyroscope: angular velocity from two orientations, in device axes
            float dt = (float) (t - qT) / 1000f;
            float iw = q[0], ix = -q[1], iy = -q[2], iz = -q[3];
            float dw = iw * qw - ix * qx - iy * qy - iz * qz;
            float s = dw < 0 ? -2f / dt : 2f / dt;
            float k = Math.min(1f, dt / 0.022f);
            w[0] += (s * (iw * qx + ix * qw + iy * qz - iz * qy) - w[0]) * k;
            w[1] += (s * (iw * qy - ix * qz + iy * qw + iz * qx) - w[1]) * k;
            w[2] += (s * (iw * qz + ix * qy - iy * qx + iz * qw) - w[2]) * k;
        }
        q[0] = qw;
        q[1] = qx;
        q[2] = qy;
        q[3] = qz;
        qT = t;
        if (state == NEEDS_STANCE) {
            return settle(t);
        }
        if (recheck > 0) {
            recheckT = Double.isNaN(recheckT) ? t : recheckT;
            if (t - recheckT > 2500) {
                recheck = 0;                     // the compass is not answering: carry on without it
            }
        }
        if (state == READY && recheck == 0) {
            recentre(t);
            if (!haveGyro) {
                motion(t);
            }
            emitPose(t);
        }
        return -1f;
    }

    /** Gyroscope, device axes, rad/s. */
    public synchronized void gyro(double t, float x, float y, float z) {
        if (Float.isNaN(x + y + z)) {
            return;
        }
        haveGyro = true;
        w[0] = x;
        w[1] = y;
        w[2] = z;
        if (state == READY && !Double.isNaN(qT) && recheck == 0) {
            motion(t);
        }
    }

    /** Absolute rotation vector (with compass), used only to cancel slow heading drift. */
    public synchronized void magnetic(float qw, float qx, float qy, float qz) {
        if (Double.isNaN(qT)) {
            return;
        }
        // yaw of (magnetic * inverse(game)): the angle between the two sensor worlds
        float iw = q[0], ix = -q[1], iy = -q[2], iz = -q[3];
        float dw = qw * iw - qx * ix - qy * iy - qz * iz;
        float dz = qw * iz + qx * iy - qy * ix + qz * iw;
        float yaw = 2f * (float) Math.atan2(dz, dw);
        magYaw = haveMag ? magYaw + wrap(yaw - magYaw) * (recheck > 0 ? 0.25f : 0.08f) : yaw;
        haveMag = true;
        if (recheck > 0 && --recheck == 0 && magRefSet) {
            float slip = wrap(magYaw - magRef);
            if (Math.abs(slip) > 0.17f) {        // more than the compass itself wobbles
                turnForward(-slip);
                magRef = magYaw;
            }
        }
    }

    private void turnForward(float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        float nx = fx * c - fy * s, ny = fx * s + fy * c;
        fx = nx;
        fy = ny;
    }

    /** Signed angle from the TV's direction to where the bat's face points (0 as calibrated). */
    private float faceYaw() {
        float[] x = axis(0), z = axis(2);
        float hx = x[0] * gripS + z[0] * gripC, hy = x[1] * gripS + z[1] * gripC;
        return hx * hx + hy * hy < 0.2f ? 0f : (float) Math.atan2(fx * hy - fy * hx, fx * hx + fy * hy);
    }

    /**
     * Cancels slow drift of the heading while the player stands ready. The compass alone is
     * not to be trusted (phones recalibrate it in the middle of things) and nor is one stance
     * (nobody stands the same way twice), so once a ball it takes a small step, and only as far
     * as the compass and his usual stance agree.
     */
    private void recentre(double t) {
        float dt = Double.isNaN(stillT) ? 0 : (float) Math.min(0.1, (t - stillT) / 1000);
        stillT = t;
        boolean ok = axis(1)[2] < -0.80f && toeSpeed < 0.8f;
        still = ok ? still + dt : 0;
        if (still < 0.5f) {
            stanceSeen = false;
            return;
        }
        if (!stanceSeen) {
            stanceSeen = true;
            settled(faceYaw(), haveMag && magRefSet);
        }
        if (turnLeft != 0f) {                    // spread over a moment, so the bat does not jump
            float a = Math.max(-0.004f, Math.min(0.004f, turnLeft));
            turnLeft -= a;
            magRef -= a;
            stance -= a;
            turnForward(a);
        }
    }

    /** He has taken his stance for another ball, this far off the TV's direction. */
    private void settled(float off, boolean compass) {
        boolean first = firstStance;
        firstStance = false;
        if (Math.abs(off) > 1.05f) {
            return;                              // not a stance: just holding it
        }
        if (first) {
            // straight after a restart: a gross mismatch says the compass led us wrong, a small
            // one that the compass sees too is what is left to put right
            float n = compass ? -wrap(magYaw - magRef) : 0f;
            turnLeft = Math.abs(off) > 0.45f ? off * 0.8f : n * off > 0f ? Math.signum(off) * Math.min(Math.abs(n), Math.abs(off)) : 0f;
            return;
        }
        stances++;
        stance += (off - stance) * Math.max(0.25f, 1f / stances);
        float north = compass ? -wrap(magYaw - magRef) : stance;
        turnLeft = north * stance <= 0f ? 0f
                : Math.signum(stance) * Math.min(Math.abs(north), Math.abs(stance)) * (compass ? 0.25f : 0.10f);
    }

    private static float wrap(float a) {
        a = (float) (a % (2 * Math.PI));
        return a > Math.PI ? a - 2f * (float) Math.PI : a < -Math.PI ? a + 2f * (float) Math.PI : a;
    }

    // ----------------------------------------------------------------- frames
    /** Device axis i (0 x, 1 y, 2 z) in the sensor world. */
    private float[] axis(int i) {
        float a = q[0], b = q[1], c = q[2], d = q[3];
        switch (i) {
            case 0: return new float[]{1 - 2 * (c * c + d * d), 2 * (b * c + a * d), 2 * (b * d - a * c)};
            case 1: return new float[]{2 * (b * c - a * d), 1 - 2 * (b * b + d * d), 2 * (c * d + a * b)};
            default: return new float[]{2 * (b * d + a * c), 2 * (c * d - a * b), 1 - 2 * (b * b + c * c)};
        }
    }

    /** Sensor world to game world: right = f x up, up = z, back = -f. */
    private void toGame(float x, float y, float z, float[] o) {
        o[0] = fy * x - fx * y;
        o[1] = z;
        o[2] = -(fx * x + fy * y);
    }

    private void emitPose(double t) {
        boolean fast = toeSpeed > 3f;
        if (t - lastPose < (fast ? 7 : 15)) {
            return;
        }
        lastPose = t;
        float[] X = axis(0), Y = axis(1), Z = axis(2);
        // bat axes in the sensor world: y = -Y, z = -(X sin + Z cos), x = y cross z
        float[] by = new float[3], bz = new float[3], g = new float[3];
        toGame(-Y[0], -Y[1], -Y[2], by);
        toGame(-(X[0] * gripS + Z[0] * gripC), -(X[1] * gripS + Z[1] * gripC), -(X[2] * gripS + Z[2] * gripC), bz);
        float[] bx = {by[1] * bz[2] - by[2] * bz[1], by[2] * bz[0] - by[0] * bz[2], by[0] * bz[1] - by[1] * bz[0]};
        float[] r = quat(bx, by, bz);
        toGame(X[0] * w[0] + Y[0] * w[1] + Z[0] * w[2], X[1] * w[0] + Y[1] * w[1] + Z[1] * w[2], X[2] * w[0] + Y[2] * w[1] + Z[2] * w[2], g);
        out.pose(t, r, g[0], g[1], g[2]);
    }

    private static float[] quat(float[] x, float[] y, float[] z) {
        float m00 = x[0], m10 = x[1], m20 = x[2], m01 = y[0], m11 = y[1], m21 = y[2], m02 = z[0], m12 = z[1], m22 = z[2];
        float t = m00 + m11 + m22, s;
        if (t > 0) {
            s = (float) Math.sqrt(t + 1) * 2;
            return new float[]{0.25f * s, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s};
        }
        if (m00 > m11 && m00 > m22) {
            s = (float) Math.sqrt(1 + m00 - m11 - m22) * 2;
            return new float[]{(m21 - m12) / s, 0.25f * s, (m01 + m10) / s, (m02 + m20) / s};
        }
        if (m11 > m22) {
            s = (float) Math.sqrt(1 + m11 - m00 - m22) * 2;
            return new float[]{(m02 - m20) / s, (m01 + m10) / s, 0.25f * s, (m12 + m21) / s};
        }
        s = (float) Math.sqrt(1 + m22 - m00 - m11) * 2;
        return new float[]{(m10 - m01) / s, (m02 + m20) / s, (m12 + m21) / s, 0.25f * s};
    }

    // ----------------------------------------------------------------- swings
    /** Follows the toe of the bat and reports each forward swing at its fastest moment. */
    private void motion(double t) {
        float[] X = axis(0), Y = axis(1), Z = axis(2);
        float[] wg = new float[3], d = new float[3];
        toGame(X[0] * w[0] + Y[0] * w[1] + Z[0] * w[2], X[1] * w[0] + Y[1] * w[1] + Z[1] * w[2], X[2] * w[0] + Y[2] * w[1] + Z[2] * w[2], wg);
        toGame(Y[0], Y[1], Y[2], d);
        // bring the toe forward from the last orientation sample to this instant
        float age = (float) Math.max(0, Math.min(0.04, (t - qT) / 1000));
        float px = d[0] + (wg[1] * d[2] - wg[2] * d[1]) * age, py = d[1] + (wg[2] * d[0] - wg[0] * d[2]) * age, pz = d[2] + (wg[0] * d[1] - wg[1] * d[0]) * age;
        float l = (float) Math.sqrt(px * px + py * py + pz * pz);
        d[0] = px / l;
        d[1] = py / l;
        d[2] = pz / l;
        // toe velocity = angular velocity x toe direction (spin about the handle drops out)
        float vx = wg[1] * d[2] - wg[2] * d[1], vy = wg[2] * d[0] - wg[0] * d[2], vz = wg[0] * d[1] - wg[1] * d[0];
        float s = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        toeSpeed = s;
        rT[rAt] = t;
        rV[rAt][0] = vx;
        rV[rAt][1] = vy;
        rV[rAt][2] = vz;
        rV[rAt][3] = s;
        rAt = (rAt + 1) % N;

        if (!swinging) {
            float turn = vx * lastV[0] + vy * lastV[1] + vz * lastV[2];
            if (s < coolBelow || turn < 0) {
                coolBelow = 0;
            }
            if (s > SWING_ON && coolBelow == 0) {
                swinging = true;
                startT = t;
                peak = 0;
                System.arraycopy(d, 0, startD, 0, 3);
            }
        }
        if (!swinging) {
            return;
        }
        if (s > peak) {
            peak = s;
            peakT = t;
            peakV[0] = vx;
            peakV[1] = vy;
            peakV[2] = vz;
            System.arraycopy(d, 0, peakD, 0, 3);
        }
        boolean reversed = vx * peakV[0] + vy * peakV[1] + vz * peakV[2] < 0;
        // a swing as hard as this player's usual ones is called as soon as it eases off;
        // anything gentler waits a little longer in case it is still building
        float drop = peak > usual * 0.7f ? 0.90f : 0.70f;
        if (reversed || s < peak * drop && t - peakT > 8 || t - peakT > 90) {
            finish();
        }
    }

    private void finish() {
        swinging = false;
        // average the direction around the peak; one sample is noisy
        float ax = 0, ay = 0, az = 0;
        double at = 0, aw = 0;
        for (int i = 0; i < N; i++) {
            double dt = rT[i] - peakT;
            if (rT[i] >= startT - 1 && Math.abs(dt) <= 32) {
                float k = rV[i][3];
                ax += rV[i][0] * k;
                ay += rV[i][1] * k;
                az += rV[i][2] * k;
                if (k > peak * 0.90f) {
                    at += dt * k;
                    aw += k;
                }
            }
        }
        float l = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        coolBelow = peak * 0.45f;
        System.arraycopy(peakV, 0, lastV, 0, 3);
        if (l < 1e-3f) {
            return;
        }
        ax /= l;
        ay /= l;
        az /= l;
        // taking the bat back is not a shot (a scoop starts with the toe out in front)
        if (az > 0.30f && peakD[2] > -0.30f) {
            return;
        }
        usual += (Math.min(26f, peak) - usual) * (peak > usual ? 0.4f : 0.08f);
        boolean lift = startD[1] < -0.75f && az > -0.5f;
        out.swing(peakT + (aw > 0 ? at / aw : 0), peak, ax, ay, az, peakD[0], peakD[1], peakD[2], lift);
    }
}
