package android.graphics;

public class LinearGradient extends Shader {
    public LinearGradient(float x0, float y0, float x1, float y1, int[] c, float[] p, TileMode t) {
        paint = new java.awt.LinearGradientPaint(x0, y0, x1, y1, stops(c.length, p), cols(c));
    }

    public LinearGradient(float x0, float y0, float x1, float y1, int a, int b, TileMode t) {
        this(x0, y0, x1, y1, new int[]{a, b}, null, t);
    }
}
