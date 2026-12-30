package android.graphics;

import java.io.InputStream;

public class BitmapFactory {
    public static class Options {
        public int inSampleSize = 1;
        public Bitmap.Config inPreferredConfig;
        public boolean inScaled = true, inPremultiplied = true, inDither;
        public boolean inJustDecodeBounds;
        public int outWidth, outHeight;
    }

    public static Bitmap decodeStream(InputStream in) {
        return decodeStream(in, null, null);
    }

    public static Bitmap decodeStream(InputStream in, Rect pad, Options o) {
        try {
            java.awt.image.BufferedImage i = javax.imageio.ImageIO.read(in);
            int s = o == null ? 1 : Math.max(1, o.inSampleSize);
            java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(i.getWidth() / s, i.getHeight() / s, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = b.createGraphics();
            g.setComposite(java.awt.AlphaComposite.Src);
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(i, 0, 0, b.getWidth(), b.getHeight(), null);
            g.dispose();
            return new Bitmap(b);
        } catch (java.io.IOException e) {
            return null;
        }
    }
}
