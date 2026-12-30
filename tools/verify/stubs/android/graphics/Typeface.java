package android.graphics;

public class Typeface {
    public static final int NORMAL = 0, BOLD = 1;
    public static final Typeface SANS_SERIF = new Typeface(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 1));
    public static final Typeface DEFAULT_BOLD = new Typeface(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 1));

    public final java.awt.Font f;

    Typeface(java.awt.Font f) {
        this.f = f;
    }

    public static Typeface create(Typeface t, int style) {
        return new Typeface(t.f.deriveFont(style == BOLD ? java.awt.Font.BOLD : java.awt.Font.PLAIN));
    }

    public static Typeface createFromAsset(android.content.res.AssetManager a, String path) {
        try {
            return new Typeface(java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, a.open(path)));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
