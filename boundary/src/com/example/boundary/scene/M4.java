package com.example.boundary.scene;

/** Column-major 4x4 matrices and the few vector helpers the scene needs. */
final class M4 {

    static void identity(float[] m) {
        for (int i = 0; i < 16; i++) {
            m[i] = i % 5 == 0 ? 1f : 0f;
        }
    }

    static void mul(float[] o, float[] a, float[] b) {
        for (int c = 0; c < 4; c++) {
            float x = b[c * 4], y = b[c * 4 + 1], z = b[c * 4 + 2], w = b[c * 4 + 3];
            o[c * 4] = a[0] * x + a[4] * y + a[8] * z + a[12] * w;
            o[c * 4 + 1] = a[1] * x + a[5] * y + a[9] * z + a[13] * w;
            o[c * 4 + 2] = a[2] * x + a[6] * y + a[10] * z + a[14] * w;
            o[c * 4 + 3] = a[3] * x + a[7] * y + a[11] * z + a[15] * w;
        }
    }

    static void perspective(float[] m, float fovY, float aspect, float n, float f) {
        float t = (float) (1.0 / Math.tan(Math.toRadians(fovY) / 2));
        for (int i = 0; i < 16; i++) {
            m[i] = 0f;
        }
        m[0] = t / aspect;
        m[5] = t;
        m[10] = (f + n) / (n - f);
        m[11] = -1f;
        m[14] = 2f * f * n / (n - f);
    }

    static void lookAt(float[] m, float ex, float ey, float ez, float ax, float ay, float az) {
        float fx = ax - ex, fy = ay - ey, fz = az - ez;
        float l = 1f / len(fx, fy, fz);
        fx *= l;
        fy *= l;
        fz *= l;
        float sx = -fz, sz = fx;                       // forward x up(0,1,0)
        l = 1f / Math.max(1e-6f, (float) Math.sqrt(sx * sx + sz * sz));
        sx *= l;
        sz *= l;
        float ux = -sz * fy, uy = sz * fx - sx * fz, uz = sx * fy;
        m[0] = sx;
        m[4] = 0f;
        m[8] = sz;
        m[1] = ux;
        m[5] = uy;
        m[9] = uz;
        m[2] = -fx;
        m[6] = -fy;
        m[10] = -fz;
        m[3] = m[7] = m[11] = 0f;
        m[12] = -(sx * ex + sz * ez);
        m[13] = -(ux * ex + uy * ey + uz * ez);
        m[14] = fx * ex + fy * ey + fz * ez;
        m[15] = 1f;
    }

    static float len(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    static float clamp(float v, float a, float b) {
        return v < a ? a : v > b ? b : v;
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    static float ss(float a, float b, float v) {
        float t = clamp((v - a) / (b - a), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /** Frame-rate independent smoothing factor for a time constant tau (s). */
    static float ease(float dt, float tau) {
        return 1f - (float) Math.exp(-dt / tau);
    }

    static float angleTo(float from, float to) {
        float d = (to - from) % (2f * (float) Math.PI);
        return d > Math.PI ? d - 2f * (float) Math.PI : d < -Math.PI ? d + 2f * (float) Math.PI : d;
    }

    private M4() {
    }
}
