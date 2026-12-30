package android.graphics;

public class Shader {
    public enum TileMode {CLAMP, REPEAT, MIRROR}

    public java.awt.Paint paint;

    static float[] stops(int n, float[] p) {
        float[] o = new float[n];
        for (int i = 0; i < n; i++) {
            o[i] = p == null ? i / (float) (n - 1) : p[i];
            if (i > 0 && o[i] <= o[i - 1]) {
                o[i] = o[i - 1] + 1e-4f;
            }
            o[i] = Math.min(1f, o[i]);
        }
        return o;
    }

    static java.awt.Color[] cols(int[] c) {
        java.awt.Color[] o = new java.awt.Color[c.length];
        for (int i = 0; i < c.length; i++) {
            o[i] = new java.awt.Color(c[i], true);
        }
        return o;
    }
}
