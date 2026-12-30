package android.graphics;

public class RadialGradient extends Shader {
    public RadialGradient(float x, float y, float r, int[] c, float[] p, TileMode t) {
        paint = new java.awt.RadialGradientPaint(x, y, r, stops(c.length, p), cols(c));
    }

    public RadialGradient(float x, float y, float r, int a, int b, TileMode t) {
        this(x, y, r, new int[]{a, b}, null, t);
    }
}
