package android.graphics;

import java.awt.font.TextAttribute;
import java.util.HashMap;
import java.util.Map;

public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1, FILTER_BITMAP_FLAG = 2;

    public enum Style {FILL, STROKE, FILL_AND_STROKE}

    public enum Cap {BUTT, ROUND, SQUARE}

    public enum Join {MITER, ROUND, BEVEL}

    public enum Align {LEFT, CENTER, RIGHT}

    int color = 0xFF000000;
    Style style = Style.FILL;
    float stroke = 1, size = 12, spacing;
    Cap cap = Cap.BUTT;
    Join join = Join.MITER;
    Align align = Align.LEFT;
    Typeface face = Typeface.SANS_SERIF;
    Shader shader;
    static final java.awt.font.FontRenderContext FRC = new java.awt.font.FontRenderContext(null, true, true);

    public Paint() {
    }

    public Paint(int flags) {
    }

    public void setColor(int c) {
        color = c;
    }

    public int getColor() {
        return color;
    }

    public void setAlpha(int a) {
        color = color & 0xFFFFFF | a << 24;
    }

    public void setStyle(Style s) {
        style = s;
    }

    public void setStrokeWidth(float w) {
        stroke = w;
    }

    public void setStrokeCap(Cap c) {
        cap = c;
    }

    public void setStrokeJoin(Join j) {
        join = j;
    }

    public void setTextSize(float s) {
        size = s;
    }

    public float getTextSize() {
        return size;
    }

    public Typeface setTypeface(Typeface t) {
        face = t == null ? Typeface.SANS_SERIF : t;
        return t;
    }

    public void setTextAlign(Align a) {
        align = a;
    }

    public void setLetterSpacing(float s) {
        spacing = s;
    }

    public Shader setShader(Shader s) {
        shader = s;
        return s;
    }

    public void setAntiAlias(boolean b) {
    }

    public void setFilterBitmap(boolean b) {
    }

    public void setShadowLayer(float r, float dx, float dy, int c) {
    }

    java.awt.Font font() {
        Map<TextAttribute, Object> m = new HashMap<TextAttribute, Object>();
        m.put(TextAttribute.KERNING, TextAttribute.KERNING_ON);
        if (spacing != 0) {
            m.put(TextAttribute.TRACKING, spacing);
        }
        return face.f.deriveFont(size).deriveFont(m);
    }

    public float measureText(String t) {
        return t.isEmpty() ? 0 : (float) font().getStringBounds(t, FRC).getWidth();
    }

    public void getTextBounds(String t, int a, int b, Rect r) {
        java.awt.geom.Rectangle2D d = font().createGlyphVector(FRC, t.substring(a, b)).getVisualBounds();
        r.set((int) Math.floor(d.getMinX()), (int) Math.floor(d.getMinY()), (int) Math.ceil(d.getMaxX()), (int) Math.ceil(d.getMaxY()));
    }

    java.awt.Stroke awtStroke() {
        return new java.awt.BasicStroke(stroke, cap == Cap.ROUND ? 1 : cap == Cap.SQUARE ? 2 : 0, join == Join.ROUND ? 1 : join == Join.BEVEL ? 2 : 0);
    }
}
