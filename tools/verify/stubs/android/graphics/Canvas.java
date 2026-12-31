package android.graphics;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayDeque;

public class Canvas {
    /** When set, notes every piece of text on show: {text, box in pixels, letter size in pixels}. */
    public static java.util.List<Object[]> harnessWords;

    /** Something solid was drawn: words under it can no longer be read. */
    private void cover(Shape s, float alpha) {
        if (harnessWords != null && alpha > 0.8f) {
            Shape o = s == null ? null : g.getTransform().createTransformedShape(s);
            for (int i = harnessWords.size() - 1; i >= 0; i--) {
                Rectangle2D b = (Rectangle2D) harnessWords.get(i)[1];
                if (o == null || o.contains(b.getCenterX(), b.getCenterY())) {
                    harnessWords.remove(i);
                }
            }
        }
    }

    final Graphics2D g;
    private final ArrayDeque<Object[]> stack = new ArrayDeque<Object[]>();
    private final int w, h;

    public Canvas(Bitmap b) {
        w = b.getWidth();
        h = b.getHeight();
        g = b.img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }

    public int getWidth() {
        return w;
    }

    public int getHeight() {
        return h;
    }

    public int save() {
        stack.push(new Object[]{g.getTransform(), g.getClip()});
        return stack.size();
    }

    public void restore() {
        Object[] s = stack.pop();
        g.setTransform((AffineTransform) s[0]);
        g.setClip((Shape) s[1]);
    }

    public void translate(float x, float y) {
        g.translate(x, y);
    }

    public void scale(float x, float y) {
        g.scale(x, y);
    }

    public void scale(float x, float y, float px, float py) {
        g.translate(px, py);
        g.scale(x, y);
        g.translate(-px, -py);
    }

    public void rotate(float d) {
        g.rotate(Math.toRadians(d));
    }

    public void rotate(float d, float x, float y) {
        g.rotate(Math.toRadians(d), x, y);
    }

    public boolean clipRect(float l, float t, float r, float b) {
        g.clip(new Rectangle2D.Float(l, t, r - l, b - t));
        return true;
    }

    public boolean clipPath(Path p) {
        g.clip(p.p);
        return true;
    }

    public void drawColor(int c) {
        cover(null, (c >>> 24) / 255f);
        AffineTransform t = g.getTransform();
        g.setTransform(new AffineTransform());
        g.setColor(new java.awt.Color(c, true));
        g.fillRect(0, 0, w, h);
        g.setTransform(t);
    }

    private void draw(Shape s, Paint p) {
        float a = (p.color >>> 24) / 255f;
        if (p.shader != null) {
            g.setPaint(p.shader.paint);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
        } else {
            g.setColor(new java.awt.Color(p.color, true));
        }
        if (p.style != Paint.Style.STROKE) {
            if (p.shader == null) {
                cover(s, a);
            }
            g.fill(s);
        }
        if (p.style != Paint.Style.FILL) {
            g.setStroke(p.awtStroke());
            g.draw(s);
        }
        g.setComposite(AlphaComposite.SrcOver);
    }

    public void drawRect(float l, float t, float r, float b, Paint p) {
        draw(new Rectangle2D.Float(l, t, r - l, b - t), p);
    }

    public void drawRect(RectF r, Paint p) {
        drawRect(r.left, r.top, r.right, r.bottom, p);
    }

    public void drawRoundRect(RectF r, float rx, float ry, Paint p) {
        draw(new RoundRectangle2D.Float(r.left, r.top, r.width(), r.height(), rx * 2, ry * 2), p);
    }

    public void drawCircle(float x, float y, float r, Paint p) {
        draw(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r), p);
    }

    public void drawOval(RectF r, Paint p) {
        draw(new Ellipse2D.Float(r.left, r.top, r.width(), r.height()), p);
    }

    public void drawArc(RectF r, float start, float sweep, boolean center, Paint p) {
        draw(new Arc2D.Float(r.left, r.top, r.width(), r.height(), -start, -sweep, center ? Arc2D.PIE : Arc2D.OPEN), p);
    }

    public void drawLine(float a, float b, float c, float d, Paint p) {
        Paint.Style s = p.style;
        p.style = Paint.Style.STROKE;
        draw(new Line2D.Float(a, b, c, d), p);
        p.style = s;
    }

    public void drawPath(Path path, Paint p) {
        draw(path.p, p);
    }

    public void drawText(String t, float x, float y, Paint p) {
        if (t.isEmpty()) {
            return;
        }
        if (p.align != Paint.Align.LEFT) {
            float m = p.measureText(t);
            x -= p.align == Paint.Align.CENTER ? m / 2 : m;
        }
        Shape s = new java.awt.font.TextLayout(t, p.font(), Paint.FRC).getOutline(AffineTransform.getTranslateInstance(x, y));
        java.util.List<Object[]> words = harnessWords;
        harnessWords = null;
        draw(s, p);
        harnessWords = words;
        if (words != null && (p.color >>> 24) > 60) {
            Rectangle2D b = g.getTransform().createTransformedShape(s).getBounds2D();
            if (b.getWidth() > 0 && (g.getClipBounds() == null || g.getClip().intersects(s.getBounds2D()))) {
                words.add(new Object[]{t, b, p.getTextSize() * (float) g.getTransform().getScaleY()});
            }
        }
    }

    public void drawBitmap(Bitmap b, Rect src, RectF d, Paint p) {
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, p == null ? 1f : (p.color >>> 24) / 255f));
        java.awt.image.BufferedImage i = src == null ? b.img : b.img.getSubimage(src.left, src.top, src.width(), src.height());
        g.drawImage(i, new AffineTransform(d.width() / i.getWidth(), 0, 0, d.height() / i.getHeight(), d.left, d.top), null);
        g.setComposite(AlphaComposite.SrcOver);
    }

    public void drawBitmap(Bitmap b, float x, float y, Paint p) {
        drawBitmap(b, null, new RectF(x, y, x + b.getWidth(), y + b.getHeight()), p);
    }
}
