package com.example.boundary.game;

/**
 * The live orientation of one player's bat. The quaternion turns bat space (toe = -y, hitting
 * face = -z) into the world, so identity is a straight bat, toe down, facing the bowler.
 */
public final class BatState {
    public float qw = 1f, qx, qy, qz;
    /** Angular velocity (rad/s, world axes) for smoothing between samples. */
    public float wx, wy, wz;
    /** TV-clock time of the sample (ms); 0 until the first one arrives. */
    public double timeMs;
    public float toeX, toeY = -1f, toeZ;
    public float faceX, faceY, faceZ = -1f;
    public float speed;

    public void set(double t, float w, float x, float y, float z, float ax, float ay, float az) {
        float n = (float) Math.sqrt(w * w + x * x + y * y + z * z);
        if (!(n > 0.2f) || Float.isInfinite(n)) {
            return;
        }
        qw = w / n;
        qx = x / n;
        qy = y / n;
        qz = z / n;
        wx = ax;
        wy = ay;
        wz = az;
        speed = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        timeMs = t;
        // columns of the rotation matrix
        toeX = -(2 * (qx * qy - qw * qz));
        toeY = -(1 - 2 * (qx * qx + qz * qz));
        toeZ = -(2 * (qy * qz + qw * qx));
        faceX = -(2 * (qx * qz + qw * qy));
        faceY = -(2 * (qy * qz - qw * qx));
        faceZ = -(1 - 2 * (qx * qx + qy * qy));
    }

    /** Ready to face: bat down, or lifted and held. A phone lying on the table is neither. */
    public boolean inStance() {
        return (-toeY > 0.62f || toeY > 0.35f) && speed < 2.6f;
    }

    /** Bat straight and still enough to defend with. */
    public boolean canBlock() {
        return -toeY > 0.70f && speed < 3.6f;
    }
}
