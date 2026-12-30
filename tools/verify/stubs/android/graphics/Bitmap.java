package android.graphics;

import java.awt.image.BufferedImage;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

public class Bitmap {
    public enum Config {ALPHA_8, RGB_565, ARGB_4444, ARGB_8888}

    public final BufferedImage img;

    public Bitmap(BufferedImage i) {
        img = i;
    }

    public static Bitmap createBitmap(int w, int h, Config c) {
        return new Bitmap(new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE));
    }

    public int getWidth() {
        return img.getWidth();
    }

    public int getHeight() {
        return img.getHeight();
    }

    public void recycle() {
    }

    public void eraseColor(int c) {
        java.awt.Graphics2D g = img.createGraphics();
        g.setComposite(java.awt.AlphaComposite.Src);
        g.setColor(new java.awt.Color(c, true));
        g.fillRect(0, 0, getWidth(), getHeight());
        g.dispose();
    }

    /** Straight (not premultiplied) ARGB, like Android. */
    public void getPixels(int[] px, int off, int stride, int x, int y, int w, int h) {
        img.getRGB(x, y, w, h, px, off, stride);
    }

    public void setPixels(int[] px, int off, int stride, int x, int y, int w, int h) {
        img.setRGB(x, y, w, h, px, off, stride);
    }
}
