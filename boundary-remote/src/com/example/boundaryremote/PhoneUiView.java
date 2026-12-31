package com.example.boundaryremote;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every screen of the phone app, drawn on a 390-wide canvas. While batting your eyes are on
 * the TV, so in play the screen is a few huge areas that can be hit without looking.
 */
public class PhoneUiView extends View {

    static final int INK = 0xFF061614, PANEL = 0xE00C2723, LINE = 0x33F6F8EE;
    static final int LIME = 0xFFD7FF67, WILLOW = 0xFFF6F8EE, MUTED = 0xFFB9C8C1, CORAL = 0xFFFF7A59, AMBER = 0xFFFFC93C, BLUE = 0xFF7DA3FF;
    private static final float W = 390f, M = 24f;
    private static final int HOLD_MS = 650;

    private final Brain b;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), img = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();
    private final Rect src = new Rect();
    private final Path path = new Path();
    private Typeface reg, med, semi, bold;
    private Bitmap home, stance, bat;
    /** Pictures of stadiums and pitches: only the last few looked at are kept. */
    private final Map<String, Bitmap> photos = new LinkedHashMap<String, Bitmap>(16, 0.75f, true);
    private final Context context;
    private float s = 1f, ox, H = 844f;

    /** Something that can be touched: what it does and where it is. */
    private static final class Hit {
        final String act;
        final float x0, y0, x1, y1;
        final int how;

        Hit(String act, float x0, float y0, float x1, float y1, int how) {
            this.act = act;
            this.x0 = x0;
            this.y0 = y0;
            this.x1 = x1;
            this.y1 = y1;
            this.how = how;
        }

        boolean in(float x, float y) {
            return x >= x0 && x <= x1 && y >= y0 && y <= y1;
        }
    }

    private static final int ON_UP = 0, AT_ONCE = 1, HOLD = 2;
    private List<Hit> hits = new ArrayList<Hit>();
    private Hit down;
    private long downAt;

    public PhoneUiView(Context c, Brain brain) {
        super(c);
        context = c;
        b = brain;
        try {
            reg = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-Regular.ttf");
            med = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-Medium.ttf");
            semi = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-SemiBold.ttf");
            bold = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-Bold.ttf");
        } catch (RuntimeException e) {
            reg = med = Typeface.SANS_SERIF;
            semi = bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
        }
        home = load(c, "img/home.jpg");
        stance = load(c, "img/stance.jpg");
        bat = load(c, "img/bat.jpg");
    }

    private static Bitmap load(Context c, String path) {
        try {
            InputStream in = c.getAssets().open(path);
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.RGB_565;
                return BitmapFactory.decodeStream(in, null, o);
            } finally {
                in.close();
            }
        } catch (IOException e) {
            return null;
        }
    }

    private Bitmap photo(String name) {
        if (!photos.containsKey(name)) {
            photos.put(name, load(context, "img/" + name + ".jpg"));
            if (photos.size() > 10) {
                photos.remove(photos.keySet().iterator().next());        // the one not seen for longest
            }
        }
        return photos.get(name);
    }

    // =====================================================================
    // Touch
    // =====================================================================
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked(), i = e.getActionIndex();
        float x = (e.getX(i) - ox) / s, y = e.getY(i) / s;
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            // the hand holding the "bat" may already be touching the glass, so every finger counts
            Hit h = at(x, y);
            if (h == null) {
                return true;
            }
            if (h.how == AT_ONCE) {
                b.tap(h.act);
                return true;
            }
            down = h;
            downAt = SystemClock.uptimeMillis();
            invalidate();
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) {
            Hit h = down;
            if (h != null && h.how == ON_UP && h.in(x, y)) {
                down = null;
                b.tap(h.act);
            }
            down = null;
            invalidate();
        } else if (a == MotionEvent.ACTION_CANCEL) {
            down = null;
            invalidate();
        }
        return true;
    }

    private Hit at(float x, float y) {
        List<Hit> l = hits;
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).in(x, y)) {
                return l.get(i);
            }
        }
        return null;
    }

    private void hit(String act, float x, float y, float w, float h, int how) {
        hits.add(new Hit(act, x, y, x + w, y + h, how));
    }

    private boolean pressed(String act) {
        return down != null && down.act.equals(act);
    }

    // =====================================================================
    // Drawing helpers
    // =====================================================================
    private void text(Canvas c, String t, float x, float y, Typeface f, float size, int col) {
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(f);
        p.setTextSize(size);
        p.setColor(col);
        c.drawText(t, x, y, p);
    }

    private float width(String t, Typeface f, float size) {
        p.setTypeface(f);
        p.setTextSize(size);
        return p.measureText(t);
    }

    private float fit(String t, Typeface f, float size, float max) {
        float w = width(t, f, size);
        return w > max ? size * max / w : size;
    }

    private void mid(Canvas c, String t, float x, float y, Typeface f, float size, int col) {
        text(c, t, x - width(t, f, size) / 2f, y, f, size, col);
    }

    /** Wrapped text; returns the baseline after the last line. */
    private float para(Canvas c, String t, float x, float y, float max, Typeface f, float size, float lead, int col, boolean centre) {
        StringBuilder line = new StringBuilder();
        for (String w : t.split(" ")) {
            String next = line.length() == 0 ? w : line + " " + w;
            if (line.length() > 0 && width(next, f, size) > max) {
                put(c, line.toString(), x, y, f, size, col, centre);
                y += lead;
                line = new StringBuilder(w);
            } else {
                line = new StringBuilder(next);
            }
        }
        put(c, line.toString(), x, y, f, size, col, centre);
        return y + lead;
    }

    private void put(Canvas c, String t, float x, float y, Typeface f, float size, int col, boolean centre) {
        if (centre) {
            mid(c, t, x, y, f, size, col);
        } else {
            text(c, t, x, y, f, size, col);
        }
    }

    private void box(Canvas c, float x, float y, float w, float h, float rad, int col) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        r.set(x, y, x + w, y + h);
        c.drawRoundRect(r, rad, rad, p);
    }

    private void outline(Canvas c, float x, float y, float w, float h, float rad, float stroke, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(stroke);
        p.setColor(col);
        r.set(x, y, x + w, y + h);
        c.drawRoundRect(r, rad, rad, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void dot(Canvas c, float x, float y, float rad, int col) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        c.drawCircle(x, y, rad, p);
    }

    private static int alpha(int col, float a) {
        return col & 0xFFFFFF | (int) (Math.max(0f, Math.min(1f, a)) * (col >>> 24)) << 24;
    }

    private void button(Canvas c, String act, String label, float x, float y, float w, float h, int bg, int fg) {
        boolean on = pressed(act);
        box(c, x, y, w, h, h / 2f, on ? alpha(bg, 0.7f) : bg);
        float size = fit(label, bold, h > 56 ? 18f : 16f, w - 32);
        mid(c, label, x + w / 2, y + h / 2 + size * 0.36f, bold, size, fg);
        hit(act, x, y, w, h, ON_UP);
    }

    private void link(Canvas c, String act, String label, float cx, float y) {
        float w = width(label, semi, 16) + 32;
        mid(c, label, cx, y, semi, 16, pressed(act) ? WILLOW : LIME);
        hit(act, cx - w / 2, y - 30, w, 48, ON_UP);
    }

    /** A photo of the ground filling the screen, darkened top and bottom for the words. */
    private void backdrop(Canvas c, Bitmap im, float dim, float top, float bottom) {
        c.drawColor(INK);
        float w = getWidth() / s, x0 = -ox / s;
        if (im != null) {
            float k = Math.max(w / im.getWidth(), H / im.getHeight());
            float iw = w / k, ih = H / k;
            src.set((int) ((im.getWidth() - iw) / 2), (int) ((im.getHeight() - ih) / 2), (int) ((im.getWidth() + iw) / 2), (int) ((im.getHeight() + ih) / 2));
            r.set(x0, 0, x0 + w, H);
            c.drawBitmap(im, src, r, img);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(alpha(INK, dim));
        c.drawRect(x0, 0, x0 + w, H, p);
        p.setColor(0xFFFFFFFF);
        if (top > 0) {
            p.setShader(new LinearGradient(0, 0, 0, top, 0xF0061614, 0x00061614, Shader.TileMode.CLAMP));
            c.drawRect(x0, 0, x0 + w, top, p);
        }
        if (bottom > 0) {
            p.setShader(new LinearGradient(0, H - bottom, 0, H, new int[]{0x00061614, 0xE6061614, 0xFA061614}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(x0, H - bottom, x0 + w, H, p);
        }
        p.setShader(null);
    }

    /** Begins a rounded frame with a picture in it; whatever is drawn until c.restore() stays inside. */
    private void frame(Canvas c, Bitmap im, float x, float y, float w, float h, float rad) {
        c.save();
        path.reset();
        r.set(x, y, x + w, y + h);
        path.addRoundRect(r, rad, rad, Path.Direction.CW);
        c.clipPath(path);
        if (im == null) {
            box(c, x, y, w, h, 0, PANEL);
            return;
        }
        float k = Math.max(w / im.getWidth(), h / im.getHeight()), iw = w / k, ih = h / k;
        src.set((int) ((im.getWidth() - iw) / 2), (int) ((im.getHeight() - ih) / 2), (int) ((im.getWidth() + iw) / 2), (int) ((im.getHeight() + ih) / 2));
        c.drawBitmap(im, src, r, img);
    }

    private void fill(Canvas c, int col, float y0, float y1) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        c.drawRect(-ox / s, y0, (getWidth() - ox) / s, y1, p);
    }

    private void again(long ms) {
        postInvalidateDelayed(ms);
    }

    // =====================================================================
    // Frame
    // =====================================================================
    @Override
    protected void onDraw(Canvas c) {
        s = Math.min(getWidth() / W, getHeight() / 700f);
        ox = (getWidth() - W * s) / 2f;
        H = getHeight() / s;
        hits = new ArrayList<Hit>();
        c.save();
        c.translate(ox, 0);
        c.scale(s, s);
        switch (b.screen()) {
            case Brain.PAIR: pair(c); break;
            case Brain.LINKING: linking(c); break;
            case Brain.AIM: aim(c); break;
            case Brain.STANCE: stance(c); break;
            case Brain.MENU: menu(c); break;
            case Brain.LOST: lost(c); break;
            default: play(c); break;
        }
        c.restore();
    }

    // --------------------------------------------------------------- pairing
    private void pair(Canvas c) {
        backdrop(c, home, 0.62f, 0, 0);
        boolean manual = b.manual();
        text(c, "Boundary", M - 2, 88, bold, 44, LIME);
        text(c, "Your phone is the bat.", M, 114, med, 17, WILLOW);
        float y = 138;
        List<Brain.Tv> tvs = b.tvs();
        if (manual) {
            text(c, "Type the address shown on the TV", M, y + 18, semi, 17, WILLOW);
            box(c, M, y + 34, W - 2 * M, 64, 16, PANEL);
            outline(c, M, y + 34, W - 2 * M, 64, 16, 1.5f, b.error().isEmpty() ? LIME : CORAL);
            String a = b.address();
            text(c, a.isEmpty() ? "192.168.…" : a, M + 20, y + 76, bold, 28, a.isEmpty() ? 0x66F6F8EE : WILLOW);
            y += 112;
        } else {
            if (tvs.isEmpty()) {
                box(c, M, y, W - 2 * M, 64, 16, PANEL);
                int n = (int) (SystemClock.uptimeMillis() / 350 % 3);
                for (int i = 0; i < 3; i++) {
                    dot(c, M + 24 + i * 12, y + 32, 4, i == n ? LIME : 0x55F6F8EE);
                }
                text(c, "Looking for your TV", M + 72, y + 28, semi, 16, WILLOW);
                text(c, "Open Boundary on it. Same Wi-Fi.", M + 72, y + 49, reg, 14.5f, MUTED);
                y += 64;
                again(180);
            }
            for (int i = 0; i < Math.min(3, tvs.size()); i++) {
                boolean on = i == b.picked();
                float h = tvs.size() == 1 ? 64 : 50;
                box(c, M, y, W - 2 * M, h, 16, on ? 0xF014403A : PANEL);
                dot(c, M + 24, y + h / 2, 6, on ? LIME : 0x55F6F8EE);
                String nm = tvs.get(i).name;
                if (tvs.size() == 1) {
                    text(c, nm, M + 44, y + 28, semi, fit(nm, semi, 17, 270), WILLOW);
                    text(c, "Found on your Wi-Fi", M + 44, y + 49, reg, 14.5f, LIME);
                } else {
                    text(c, nm, M + 44, y + 31, semi, fit(nm, semi, 17, 270), on ? WILLOW : MUTED);
                }
                hit("tv:" + i, M, y, W - 2 * M, h, ON_UP);
                y += h + 6;
            }
            y += 26;
            text(c, "Type the code on your TV", M, y, semi, 17, WILLOW);
            y += 14;
            String code = b.code();
            float bw = (W - 2 * M - 5 * 8 - 10) / 6f;
            for (int i = 0; i < 6; i++) {
                float x = M + i * (bw + 8) + (i > 2 ? 10 : 0);
                box(c, x, y, bw, 56, 12, PANEL);
                outline(c, x, y, bw, 56, 12, i == code.length() ? 2f : 1f, !b.error().isEmpty() ? CORAL : i == code.length() ? LIME : LINE);
                if (i < code.length()) {
                    mid(c, code.substring(i, i + 1), x + bw / 2, y + 40, bold, 30, WILLOW);
                }
            }
            y += 56;
        }
        if (!b.error().isEmpty()) {
            y = para(c, b.error(), M, y + 24, W - 2 * M, med, 15, 19, 0xFFFFB09C, false) - 14;
        } else if (!manual && b.code().length() == 6 && tvs.isEmpty()) {
            text(c, "It will connect as soon as the TV is found.", M, y + 24, med, 15, MUTED);
            y += 14;
        }
        // number pad
        float bottom = H - 56, gap = 8;
        float kh = Math.min(62, (bottom - (y + 14) - 3 * gap) / 4f), kw = (W - 2 * M - 2 * gap) / 3f;
        float ky = bottom - 4 * kh - 3 * gap;
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", manual ? "." : "", "0", "del"};
        for (int i = 0; i < 12; i++) {
            if (keys[i].isEmpty()) {
                continue;
            }
            float x = M + i % 3 * (kw + gap), yy = ky + i / 3 * (kh + gap);
            box(c, x, yy, kw, kh, 16, pressed("key:" + keys[i]) ? 0xFF2A5A50 : 0xCC14322D);
            if (keys[i].equals("del")) {
                backspace(c, x + kw / 2, yy + kh / 2);
            } else {
                mid(c, keys[i], x + kw / 2, yy + kh / 2 + 9, semi, 26, WILLOW);
            }
            hit("key:" + keys[i], x, yy, kw, kh, AT_ONCE);
        }
        if (manual) {
            link(c, "auto", "Search instead", W * 0.27f, H - 24);
            link(c, "address", "Use this address", W * 0.72f, H - 24);
        } else {
            link(c, "manual", "TV not listed? Type its address", W / 2, H - 24);
        }
    }

    private void backspace(Canvas c, float x, float y) {
        path.reset();
        path.moveTo(x - 16, y);
        path.lineTo(x - 7, y - 10);
        path.lineTo(x + 14, y - 10);
        path.lineTo(x + 14, y + 10);
        path.lineTo(x - 7, y + 10);
        path.close();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.2f);
        p.setColor(WILLOW);
        c.drawPath(path, p);
        c.drawLine(x - 2, y - 4, x + 6, y + 4, p);
        c.drawLine(x - 2, y + 4, x + 6, y - 4, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void spinner(Canvas c, float x, float y, float rad, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(0x33F6F8EE);
        c.drawCircle(x, y, rad, p);
        p.setColor(col);
        r.set(x - rad, y - rad, x + rad, y + rad);
        c.drawArc(r, SystemClock.uptimeMillis() * 0.3f % 360, 90, false, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
        again(16);
    }

    private void linking(Canvas c) {
        backdrop(c, home, 0.62f, 0, 0);
        float y = H * 0.40f;
        spinner(c, W / 2, y, 30, LIME);
        mid(c, "Connecting to", W / 2, y + 78, med, 17, MUTED);
        mid(c, b.tvName(), W / 2, y + 112, bold, fit(b.tvName(), bold, 28, W - 60), WILLOW);
        if (b.waited() > 5) {
            para(c, "Still trying. Check that Boundary is open on the TV and that this phone is on the same Wi-Fi.", W / 2, y + 156, W - 70, med, 16, 23, WILLOW, true);
        }
        link(c, "other", "Use a different TV", W / 2, H - 48);
    }

    private void lost(Canvas c) {
        backdrop(c, home, 0.74f, 0, 0);
        float y = H * 0.36f;
        spinner(c, W / 2, y, 30, AMBER);
        mid(c, "Reconnecting", W / 2, y + 88, bold, 32, WILLOW);
        para(c, "Lost touch with " + b.tvName() + ". Your match is waiting.", W / 2, y + 122, W - 70, med, 17, 24, MUTED, true);
        if (b.waited() > 6) {
            para(c, "Check that Boundary is still open on the TV and that both are on the same Wi-Fi.", W / 2, y + 190, W - 70, med, 16, 23, WILLOW, true);
        }
        link(c, "other", "Pair again", W / 2, H - 48);
    }

    // --------------------------------------------------------------- setting up the bat
    private void aim(Canvas c) {
        backdrop(c, home, 0.74f, 0, 0);
        float by = H - 48 - 64, ty = by - (H > 760 ? 130 : 118);
        // the TV, and the phone pointing at it like a remote; smaller on short screens
        float cx = W / 2, top = Math.max(52, H * 0.10f), k = Math.min(1f, (ty - 44 - top) / 366f);
        final float y = 0;
        c.save();
        c.translate(cx, top);
        c.scale(k, k);
        box(c, -92, y, 184, 106, 10, 0xFF0C2723);
        outline(c, -92, y, 184, 106, 10, 3, WILLOW);
        box(c, -34, y + 112, 68, 5, 2.5f, WILLOW);
        mid(c, "TV", 0, y + 64, bold, 28, LIME);
        float t = SystemClock.uptimeMillis() % 1400 / 1400f;
        float py = y + 262;
        for (int i = 0; i < 3; i++) {
            float q = (t + i / 3f) % 1f, rr = 20 + 70 * q;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(4);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(alpha(LIME, (1 - q) * 0.9f));
            r.set(-rr, py - rr, rr, py + rr);
            c.drawArc(r, 245, 50, false, p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
        path.reset();                                  // phone lying flat, seen from behind
        path.moveTo(-30, py);
        path.lineTo(30, py);
        path.lineTo(46, py + 104);
        path.lineTo(-46, py + 104);
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF14403A);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(WILLOW);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        box(c, -12, py + 7, 24, 4, 2, WILLOW);
        c.restore();
        again(33);

        text(c, "Point your phone at the TV", M, ty, bold, fit("Point your phone at the TV", bold, 28, W - 2 * M), WILLOW);
        if (b.aimWrong()) {
            para(c, "Hold it flatter, like a TV remote. The top edge should face the screen.", M, ty + 30, W - 2 * M, semi, 16, 22, AMBER, false);
        } else {
            para(c, "Stand where you'll bat and hold it flat, like a TV remote, with the top edge facing the screen.", M, ty + 30, W - 2 * M, med, 16, 22, MUTED, false);
        }
        button(c, "aim", "I'M POINTING AT IT", M, by, W - 2 * M, 64, LIME, INK);
    }

    private void stance(Canvas c) {
        backdrop(c, stance, 0.10f, 0, 330);
        float y = H - 238;
        text(c, "Now hold it like this bat", M, y, bold, fit("Now hold it like this bat", bold, 28, W - 2 * M), WILLOW);
        para(c, "Top edge down to the floor. Side-on to the TV, just as you'd face a bowler.", M, y + 30, W - 2 * M, med, 16, 22, MUTED, false);
        float cx = M + 38, cy = y + 128, q = b.settle();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(8);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(0x44F6F8EE);
        c.drawCircle(cx, cy, 34, p);
        p.setColor(LIME);
        r.set(cx - 34, cy - 34, cx + 34, cy + 34);
        c.drawArc(r, -90, 360 * q, false, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
        boolean low = b.bat().pointingDown();
        text(c, low ? "Hold still…" : "Lower the phone", cx + 58, cy - 2, bold, 22, low ? LIME : WILLOW);
        text(c, "It buzzes when the bat is ready.", cx + 58, cy + 22, med, 15, MUTED);
        text(c, "Grip it tightly and give yourself room.", M, H - 34, semi, 15.5f, AMBER);
        link(c, "reaim", "Back", W - M - 22, 64);
        again(60);
    }

    // --------------------------------------------------------------- menu
    private void badge(Canvas c, float x, float y) {
        int n = b.player();
        box(c, x, y, 44, 30, 9, n == 1 ? LIME : BLUE);
        mid(c, "P" + n, x + 22, y + 21, bold, 17, INK);
    }

    private void menu(Canvas c) {
        backdrop(c, home, 0.70f, 0, 0);
        boolean two = b.get("players").equals("2");
        boolean older = b.get("set_mode").isEmpty();              // a TV app from before there were levels
        boolean levels = b.get("set_mode").equals("levels"), quick = !levels && !b.get("set_ground").isEmpty();
        badge(c, M, 44);
        text(c, "Player " + b.player(), M + 56, 65, semi, 17, WILLOW);
        String tv = b.tvName();
        float ts = fit(tv, med, 15, 170);
        text(c, tv, W - M - width(tv, med, ts), 65, med, ts, LIME);
        // whatever height is left over is shared out between the blocks
        float spare = Math.max(0, H - 700), gap = quick ? 11 + spare * 0.03f : 12 + spare * 0.07f, y = 100 + spare * (quick ? 0.06f : 0.10f);
        if (spare > 70 || !levels && !quick) {
            text(c, levels ? "Win to move up" : quick ? "Choose your match" : "Chase the target", M, y + 6, bold, 30, WILLOW);
            y += 32;
        }
        String sub = !b.hasMotion() ? "This phone can't sense movement. Bat with the TV remote and call the runs here."
                : two ? "Two players, batting together as partners." : "A friend can join with the same code.";
        y = para(c, sub, M, y, W - 2 * M, med, 14.5f, 19, MUTED, false) - 12 + gap * 0.5f;
        if (!older) {
            choice(c, "mode", new String[]{"levels", "quick"}, new String[]{"Levels", "Quick match"}, M, y, W - 2 * M);
            y += 44 + gap;
        }
        if (levels) {
            y = grid(c, y) + gap;
            y = level(c, y) + gap;
        } else if (quick) {
            float rest = 64 + 78 + 64 + 58 + 60 + 6 * gap + 46;            // everything below the picture
            y = place(c, y, gap, Math.max(84, Math.min(176, H - y - rest))) + gap;
        } else {
            seg(c, "Overs", "overs", new String[]{"2", "5", "10"}, new String[]{"2", "5", "10"}, y);
            seg(c, "Bowling", "level", new String[]{"0", "1", "2"}, new String[]{"Easy", "Medium", "Hard"}, y + 76);
            y += 152 + gap;
        }
        float w = (W - 2 * M - 16) / 3;
        flip(c, "run", "Running", new String[]{"auto", "manual"}, new String[]{"Auto", "I tap RUN"}, M, y, w);
        flip(c, "assist", "Timing help", new String[]{"1", "0"}, new String[]{"On", "Off"}, M + w + 8, y, w);
        flip(c, "hand", "You bat", new String[]{"R", "L"}, new String[]{"Right-handed", "Left-handed"}, M + 2 * (w + 8), y, w);
        y += 58 + gap;
        float by = Math.min(H - 60 - 58, y + (levels || quick ? 0 : 20 + spare * 0.2f));
        button(c, "start", levels ? "PLAY LEVEL " + b.get("stage") : "START THE CHASE", M, by, W - 2 * M, 60, LIME, INK);
        if (b.hasMotion()) {
            link(c, "reaim", "Set up the bat again", W * 0.29f, H - 20);
            link(c, "other", "Change TV", W * 0.80f, H - 20);
        } else {
            link(c, "other", "Change TV", W / 2, H - 20);
        }
    }

    /** Where, when, on what and for how long a quick match is played. */
    private float place(Canvas c, float y, float gap, float tall) {
        float w = W - 2 * M, left = (w - 10) * 0.42f;
        int n = Math.max(1, (int) num(b.get("set_ground"))), all = 12;
        frame(c, photo("g" + n + "_" + b.get("set_light")), M, y, w, tall, 18);
        p.setShader(new LinearGradient(0, y + tall - 84, 0, y + tall, 0x00061614, 0xF0061614, Shader.TileMode.CLAMP));
        p.setColor(0xFFFFFFFF);
        c.drawRect(M, y + tall - 84, M + w, y + tall, p);
        p.setShader(null);
        c.restore();
        outline(c, M, y, w, tall, 18, 1.5f, LINE);
        String g = b.get("stadium");
        mid(c, g, W / 2, y + tall - 31, bold, fit(g, bold, 21, w - 40), WILLOW);
        mid(c, "Stadium " + n + " of " + all + ", home of the " + name(b.get("side")), W / 2, y + tall - 12, med, 13.5f, WILLOW);
        arrow(c, "set:ground:" + (n == 1 ? all : n - 1), M, y, tall, -1);
        arrow(c, "set:ground:" + (n == all ? 1 : n + 1), W - M - 76, y, tall, 1);
        y += tall + gap;
        seg(c, "Time of day", "light", new String[]{"0", "1", "2", "3"}, new String[]{"Day", "Evening", "Dusk", "Night"}, y);
        y += 64 + gap;
        text(c, "Pitch", M, y + 12, semi, 14.5f, MUTED);
        String plays = b.get("plays");
        text(c, plays, W - M - width(plays, med, 13.5f), y + 12, med, 13.5f, AMBER);
        String[] kinds = {"True", "Green", "Dry", "Hard"};
        float each = (w - 24) / 4;
        for (int i = 0; i < 4; i++) {
            float x = M + i * (each + 8);
            boolean on = b.get("set_pitch").equals(String.valueOf(i));
            frame(c, photo("pitch" + i), x, y + 20, each, 58, 14);
            p.setStyle(Paint.Style.FILL);
            p.setColor(on ? LIME : pressed("set:pitch:" + i) ? 0xFF2F6A5E : 0xE6061614);
            c.drawRect(x, y + 53, x + each, y + 78, p);
            c.restore();
            outline(c, x, y + 20, each, 58, 14, on ? 3f : 1.5f, on ? LIME : LINE);
            mid(c, kinds[i], x + each / 2, y + 71, on ? bold : semi, 15.5f, on ? INK : WILLOW);
            hit("set:pitch:" + i, x - 4, y + 16, each + 8, 66, ON_UP);
        }
        y += 78 + gap;
        text(c, "Overs", M, y + 12, semi, 14.5f, MUTED);
        choice(c, "overs", new String[]{"2", "5", "10"}, new String[]{"2", "5", "10"}, M, y + 20, left);
        text(c, "Bowling", M + left + 10, y + 12, semi, 14.5f, MUTED);
        choice(c, "level", new String[]{"0", "1", "2"}, new String[]{"Easy", "Medium", "Hard"}, M + left + 10, y + 20, w - left - 10);
        return y + 64;
    }

    private void arrow(Canvas c, String act, float x, float y, float h, int way) {
        float cx = x + (way < 0 ? 28 : 48), cy = y + (h - 40) / 2 + 4;
        dot(c, cx, cy, 19, pressed(act) ? 0xFF2F6A5E : 0xC8061614);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3.5f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(LIME);
        path.reset();
        path.moveTo(cx - way * 3.5f, cy - 8);
        path.lineTo(cx + way * 4.5f, cy);
        path.lineTo(cx - way * 3.5f, cy + 8);
        c.drawPath(path, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
        hit(act, x, y, 76, h, ON_UP);
    }

    /** All the levels: stars for those won, a lock on those still to be opened. */
    private float grid(Canvas c, float y) {
        String l = b.get("ladder");
        int at = (int) num(b.get("stage")), cols = 6;
        float each = (W - 2 * M + 6) / cols, w = each - 6, h = 56;
        for (int i = 0; i < l.length(); i++) {
            float x = M + i % cols * each, yy = y + i / cols * (h + 6);
            int stars = l.charAt(i) - '0';
            boolean open = i == 0 || l.charAt(i - 1) > '0', on = i + 1 == at;
            box(c, x, yy, w, h, 13, on ? LIME : open ? 0xF01C4A43 : 0xB00C2723);
            mid(c, String.valueOf(i + 1), x + w / 2, yy + 28, bold, 20, on ? INK : open ? WILLOW : 0xFF7E9A92);
            if (open) {
                for (int k = 0; k < 3; k++) {
                    star(c, x + w / 2 + (k - 1) * 14, yy + 42, 6.5f, k < stars, on);
                }
                hit("stage:" + (i + 1), x - 3, yy - 3, w + 6, h + 6, ON_UP);
            } else {
                padlock(c, x + w / 2, yy + 43, 0xFF6B857D);
            }
        }
        return y + (l.length() + cols - 1) / cols * (h + 6) - 6;
    }

    /** What the chosen level asks for. */
    private float level(Canvas c, float y) {
        float w = W - 2 * M;
        String at = b.get("place");
        if (at.isEmpty()) {                                       // a TV app that sends no picture
            box(c, M, y, w, 140, 18, PANEL);
        } else {
            frame(c, photo("g" + at), M, y, w, 140, 18);
            p.setShader(new LinearGradient(M, 0, M + w, 0, new int[]{0xEB061614, 0xD2061614, 0x5A061614}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            p.setColor(0xFFFFFFFF);
            c.drawRect(M, y, M + w, y + 140, p);
            p.setShader(null);
            c.restore();
            outline(c, M, y, w, 140, 18, 1.5f, LINE);
        }
        String g = b.get("ground");
        text(c, g, M + 18, y + 33, bold, fit(g, bold, 23, w - 36), WILLOW);
        text(c, "Against the " + name(b.get("rival")), M + 18, y + 54, med, 14.5f, MUTED);
        text(c, "Chase " + b.get("chase"), M + 18, y + 80, bold, 18.5f, LIME);
        for (int i = 1; i <= 2; i++) {
            String t = b.get("goal" + i);
            star(c, M + 26, y + 77 + i * 23, 8, false, false);
            text(c, t, M + 42, y + 82 + i * 23, med, fit(t, med, 15, w - 60), WILLOW);
        }
        return y + 140;
    }

    /** STATION ROAD becomes Station Road. */
    private static String name(String s) {
        StringBuilder sb = new StringBuilder();
        for (String w : s.split(" ")) {
            sb.append(sb.length() == 0 ? "" : " ").append(w.isEmpty() ? w : w.charAt(0) + w.substring(1).toLowerCase(java.util.Locale.US));
        }
        return sb.toString();
    }

    private void star(Canvas c, float x, float y, float rad, boolean won, boolean onLime) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double t = Math.PI * i / 5;
            float q = i % 2 == 0 ? rad : rad * 0.46f;
            float px = x + (float) Math.sin(t) * q, py = y - (float) Math.cos(t) * q;
            if (i == 0) {
                path.moveTo(px, py);
            } else {
                path.lineTo(px, py);
            }
        }
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(won ? onLime ? INK : AMBER : onLime ? 0x33061614 : 0x44F6F8EE);
        c.drawPath(path, p);
    }

    private void padlock(Canvas c, float x, float y, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setColor(col);
        r.set(x - 4, y - 8, x + 4, y + 2);
        c.drawArc(r, 180, 180, false, p);
        p.setStyle(Paint.Style.FILL);
        box(c, x - 6.5f, y - 3, 13, 10, 2.5f, col);
    }

    /** A setting with two values: a tap changes it. */
    private void flip(Canvas c, String key, String label, String[] vals, String[] names, float x, float y, float w) {
        boolean first = !vals[1].equals(b.get("set_" + key));
        String act = "set:" + key + ":" + vals[first ? 1 : 0], v = names[first ? 0 : 1];
        box(c, x, y, w, 58, 14, pressed(act) ? 0xFF2F6A5E : PANEL);
        text(c, label, x + 12, y + 23, med, 13.5f, MUTED);
        text(c, v, x + 12, y + 45, bold, fit(v, bold, 16.5f, w - 22), LIME);
        hit(act, x, y, w, 58, ON_UP);
    }

    private void seg(Canvas c, String label, String key, String[] vals, String[] names, float y) {
        text(c, label, M, y + 12, semi, 14.5f, MUTED);
        choice(c, key, vals, names, M, y + 20, W - 2 * M);
    }

    private void choice(Canvas c, String key, String[] vals, String[] names, float x, float yy, float w) {
        float h = 44, each = w / vals.length, size = 16.5f;
        for (String n : names) {
            size = Math.min(size, fit(n, bold, 16.5f, each - 12));
        }
        box(c, x, yy, w, h, 14, PANEL);
        String now = b.get("set_" + key);
        for (int i = 0; i < vals.length; i++) {
            boolean on = vals[i].equals(now);
            if (on) {
                box(c, x + each * i + 3, yy + 3, each - 6, h - 6, 11, LIME);
            }
            mid(c, names[i], x + each * (i + 0.5f), yy + h / 2 + 6, on ? bold : semi, size, on ? INK : WILLOW);
            hit("set:" + key + ":" + vals[i], x + each * i, yy - 2, each, h + 4, ON_UP);
        }
    }

    // --------------------------------------------------------------- in the match
    private void scoreRow(Canvas c) {
        badge(c, M, 48);
        text(c, b.get("score"), M + 58, 74, bold, 30, WILLOW);
        String n = "Need " + b.get("need") + " off " + b.get("left");
        text(c, n, W - M - width(n, semi, 18), 71, semi, 18, LIME);
    }

    private void play(Canvas c) {
        String sc = b.get("screen");
        boolean strike = b.is("strike");
        if (sc.equals("INPLAY")) {
            if (b.get("set_run").equals("manual")) {
                running(c);
            } else {
                watching(c);
            }
            return;
        }
        if (sc.equals("PAUSED")) {
            paused(c);
            return;
        }
        if (sc.equals("FINISHED")) {
            finished(c);
            return;
        }
        if (sc.equals("DEAD")) {
            result(c);
            return;
        }
        backdrop(c, bat, 0.84f, 0, 0);
        float y = H * 0.38f;
        if (sc.equals("INTRO")) {
            String g = b.get("ground");
            if (g.isEmpty()) {
                mid(c, "THE TARGET", W / 2, y, bold, 18, LIME);
            } else {
                mid(c, "LEVEL " + b.get("stage"), W / 2, y - 66, bold, 18, LIME);
                mid(c, g, W / 2, y - 26, bold, fit(g, bold, 34, W - 48), WILLOW);
            }
            mid(c, b.get("target"), W / 2, y + 124, bold, 130, g.isEmpty() ? WILLOW : LIME);
            float e = para(c, b.get("detail"), W / 2, y + 172, W - 70, med, 18, 26, MUTED, true);
            if (!g.isEmpty()) {
                para(c, b.get("tip"), W / 2, e + 18, W - 70, semi, 18, 26, AMBER, true);
            }
            return;
        }
        scoreRow(c);
        if (sc.equals("BREAK")) {
            mid(c, "END OF THE OVER", W / 2, y, bold, 18, LIME);
            mid(c, b.get("headline"), W / 2, y + 54, bold, fit(b.get("headline"), bold, 40, W - 40), WILLOW);
            para(c, b.get("detail"), W / 2, y + 92, W - 70, med, 17, 25, MUTED, true);
            return;
        }
        boolean two = b.get("players").equals("2");
        String chip = strike ? "ON STRIKE" : "AT THE OTHER END";
        float cw = width(chip, bold, 16) + 32;
        box(c, W / 2 - cw / 2, y - 62, cw, 36, 18, strike ? LIME : BLUE);
        mid(c, chip, W / 2, y - 38, bold, 16, INK);
        String big, small;
        if (!b.hasMotion() && strike) {
            big = "Bat with the remote";
            small = "Aim with the arrows on the TV remote and press OK to swing.";
        } else if (strike && b.is("stance")) {
            big = "Bat down";
            small = "Hold the phone down like a bat. The bowler is waiting for you.";
        } else if (strike) {
            big = sc.equals("BOWLING") ? "Watch the ball" : "Eyes on the TV";
            small = b.get("bowler").isEmpty() ? "Swing as it reaches you." : b.get("bowler") + ". Swing as it reaches you.";
        } else {
            big = "Be ready to run";
            small = (two ? "Your partner is facing. " : "") + (b.get("set_run").equals("manual") ? "Either of you can call the run." : "The batters run by themselves.");
        }
        mid(c, big, W / 2, y + 34, bold, fit(big, bold, 46, W - 40), WILLOW);
        para(c, small, W / 2, y + 74, W - 70, med, 18, 26, MUTED, true);
        holdToPause(c);
    }

    private void holdToPause(Canvas c) {
        float w = 200, h = 54, x = W / 2 - w / 2, y = H - 48 - h;
        boolean on = pressed("pause");
        float q = on ? Math.min(1f, (SystemClock.uptimeMillis() - downAt) / (float) HOLD_MS) : 0;
        box(c, x, y, w, h, h / 2, PANEL);
        if (q > 0) {
            c.save();
            c.clipRect(x, y, x + w * q, y + h);
            box(c, x, y, w, h, h / 2, 0xFF2F6A5E);
            c.restore();
            if (q >= 1f) {
                down = null;
                b.tap("pause");
            }
            again(16);
        }
        mid(c, "Hold to pause", W / 2, y + 33, semi, 16.5f, WILLOW);
        hit("pause", x, y, w, h, HOLD);
    }

    /** Manual running: the whole phone is two buttons. */
    private void running(Canvas c) {
        String hint = b.get("hint");
        boolean run = b.is("canrun"), back = b.is("canback"), going = b.is("running"), more = b.is("queued");
        boolean safe = hint.equals("safe"), risky = hint.equals("risky");
        int bg = !run ? 0xFF14322D : safe ? LIME : risky ? AMBER : hint.equals("air") ? BLUE : CORAL;
        int fg = run ? INK : MUTED;
        float split = H * 0.30f;
        c.drawColor(INK);
        fill(c, back ? 0xFF7A2A1C : 0xFF0C2723, 0, split - 4);
        fill(c, bg, split + 4, H);
        mid(c, "GO BACK", W / 2, split * 0.5f + 26, bold, 40, back ? WILLOW : 0x55F6F8EE);
        mid(c, back ? "Before you cross" : going ? "Too late to turn" : " ", W / 2, split * 0.5f + 52, med, 16, back ? WILLOW : MUTED);
        float cy = split + (H - split) * 0.48f;
        String label = more ? "ONE MORE!" : going ? "AGAIN" : "RUN";
        mid(c, label, W / 2, cy + 30, bold, fit(label, bold, 116, W - 48), fg);
        String say = !run ? (more ? "Called. Keep going!" : "Nothing to run for") : going ? (safe ? "There's another in it" : risky ? "Another would be tight" : "Settle for this one")
                : hint.equals("air") ? "In the air! Wait…" : safe ? "It's there" : risky ? "Risky" : "Stay home";
        mid(c, say, W / 2, cy + 78, bold, 24, fg);
        int n = (int) num(b.get("ran"));
        if (n > 0) {
            mid(c, n == 1 ? "1 run so far" : n + " runs so far", W / 2, cy + 112, semi, 18, fg);
        }
        mid(c, "or press volume up", W / 2, H - 40, semi, 15, alpha(fg, 0.75f));
        hit("back", -ox / s, 0, getWidth() / s, split, AT_ONCE);
        hit("run", -ox / s, split, getWidth() / s, H - split, AT_ONCE);
    }

    private static double num(String v) {
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void watching(Canvas c) {
        backdrop(c, bat, 0.84f, 0, 0);
        scoreRow(c);
        float y = H * 0.40f;
        boolean going = b.is("running");
        String shot = b.get("shot");
        if (!shot.isEmpty()) {
            mid(c, shot, W / 2, y - 36, bold, fit(shot, bold, 20, W - 60), LIME);
        }
        String big = going ? "Running!" : b.get("hint").equals("air") ? "In the air!" : "In play";
        mid(c, big, W / 2, y + 26, bold, 52, WILLOW);
        int n = (int) num(b.get("ran"));
        mid(c, n == 0 ? "The batters judge the run" : n == 1 ? "1 run" : n + " runs", W / 2, y + 66, med, 18, MUTED);
    }

    private void result(Canvas c) {
        backdrop(c, bat, 0.84f, 0, 0);
        scoreRow(c);
        String v = b.get("symbol");
        boolean out = v.equals("W"), four = v.equals("4"), six = v.equals("6");
        float y = H * 0.36f;
        dot(c, W / 2, y, 88, out ? CORAL : four || six ? LIME : v.equals("0") ? 0xFF14322D : WILLOW);
        mid(c, v.equals("0") ? "•" : v, W / 2, y + 40, bold, 112, v.equals("0") ? MUTED : INK);
        String h = b.get("headline");
        mid(c, h, W / 2, y + 146, bold, fit(h, bold, 40, W - 40), out ? 0xFFFFB09C : WILLOW);
        float e = para(c, b.get("detail"), W / 2, y + 180, W - 60, med, 17.5f, 25, MUTED, true);
        String t = b.get("timing");
        if (!t.isEmpty() && !t.equals("SOLID") && !h.equals("RUN OUT")) {
            boolean good = t.equals("PERFECT") || t.equals("GOOD");
            String say = good ? t.charAt(0) + t.substring(1).toLowerCase(java.util.Locale.US) + " timing" : t.equals("EARLY") ? "Swing a touch later" : "Swing a touch sooner";
            mid(c, say, W / 2, e + 14, semi, 17.5f, good ? LIME : AMBER);
        }
        holdToPause(c);
    }

    private void paused(Canvas c) {
        backdrop(c, home, 0.74f, 0, 0);
        scoreRow(c);
        float y = H * 0.32f;
        text(c, "Paused", M, y, bold, 44, WILLOW);
        para(c, "If a ball was on its way, it will be bowled again.", M, y + 34, W - 2 * M, med, 17, 24, MUTED, false);
        float by = H - 48 - 60;
        button(c, "lobby", "LEAVE THE MATCH", M, by, W - 2 * M, 60, 0xFF14322D, WILLOW);
        by -= 74;
        if (b.hasMotion()) {
            button(c, "reaim", "SET UP THE BAT AGAIN", M, by, W - 2 * M, 60, 0xFF14322D, WILLOW);
            by -= 74;
        }
        button(c, "resume", "RESUME", M, by, W - 2 * M, 60, LIME, INK);
    }

    private void finished(Canvas c) {
        backdrop(c, home, 0.66f, 0, 0);
        String h = b.get("headline"), ground = b.get("ground"), next = b.get("onward"), stars = b.get("stars");
        boolean level = !ground.isEmpty();
        boolean won = level || !b.get("won").isEmpty() ? b.is("won") : h.equals("YOU WIN");
        float y = level ? 158 + Math.max(0, H - 700) * 0.42f : H * 0.34f;
        if (level) {
            text(c, "LEVEL " + b.get("stage") + (won ? " COMPLETE" : "") + "  ·  " + ground, M, y - 84, bold, fit("LEVEL 12 COMPLETE  ·  " + ground, bold, 15, W - 2 * M), won ? LIME : 0xFFFFB09C);
        }
        text(c, b.get("score") + "  chasing " + b.get("target"), M, y - 56, semi, 19, won ? LIME : 0xFFFFB09C);
        text(c, h, M - 2, y, bold, fit(h, bold, 60, W - 2 * M), WILLOW);
        float e = para(c, b.get("detail"), M, y + 36, W - 2 * M, med, 17.5f, 25, MUTED, false);
        if (level && stars.length() == 3) {
            String[] say = {"Win the match", b.get("goal1"), b.get("goal2")};
            for (int i = 0; i < 3; i++) {
                boolean on = stars.charAt(i) == '1';
                star(c, M + 13, e + 6 + i * 34, 13, on, false);
                text(c, say[i], M + 38, e + 12 + i * 34, med, fit(say[i], med, 17, W - 2 * M - 40), on ? WILLOW : MUTED);
            }
        }
        float by = H - 40 - 58;
        button(c, "lobby", level ? "ALL LEVELS" : "CHANGE SETTINGS", M, by, W - 2 * M, 58, 0xFF14322D, WILLOW);
        by -= 70;
        boolean on = !next.isEmpty();
        button(c, "again", won || !level ? "PLAY AGAIN" : "TRY AGAIN", M, by, W - 2 * M, 58, on ? 0xFF14322D : LIME, on ? WILLOW : INK);
        if (on) {
            by -= 76;
            button(c, "onward", "NEXT LEVEL", M, by, W - 2 * M, 64, LIME, INK);
            mid(c, "Next: " + name(next), W / 2, by - 14, semi, 16, LIME);
        }
    }
}
