package com.example.boundary;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

import com.example.boundary.game.BallPath;
import com.example.boundary.game.Batter;
import com.example.boundary.game.Delivery;
import com.example.boundary.game.Field;
import com.example.boundary.game.Fielder;
import com.example.boundary.game.Goal;
import com.example.boundary.game.Ladder;
import com.example.boundary.game.Level;
import com.example.boundary.game.Match;
import com.example.boundary.game.Place;
import com.example.boundary.game.Shot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Everything drawn over the 3D scene, on a 1920x1080 design canvas: the score, the chase, the
 * live field map (top right), shot results, menus and the end-of-match wagon wheel.
 * Text never goes below 24 px so it can be read from the sofa.
 */
public class HudView extends View {

    static final int INK = 0xFF061614, PANEL = 0xE6071C1A, PANEL_SOLID = 0xF5071C1A, LINE = 0x33F6F8EE;
    static final int LIME = 0xFFD7FF67, WILLOW = 0xFFF6F8EE, MUTED = 0xFFAEBFB7, CORAL = 0xFFFF7A59, AMBER = 0xFFFFC93C, BLUE = 0xFF5B8CFF;

    /** What the lobby and overlays need to know about the phones. */
    public interface Phones {
        String phoneName(int slot);
    }

    private final Match m;
    private Phones phones;
    private String code = "··· ···", tvName = "", address = "";
    private String lostPlayer = "";
    private boolean loading = true, flatView;
    private volatile boolean curtain, coming;
    private float drawn;                 // how far the curtain is across
    private long curtainAt;
    private boolean remotePlay;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    private Typeface reg, med, semi, bold;
    private int focus;
    private Match.Phase lastPhase;
    private boolean lastPaused;
    private long shownAt;
    private float aimDeg;
    private boolean aimLoft;

    public HudView(Context c, Match match) {
        super(c);
        m = match;
        try {
            reg = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-Regular.ttf");
            med = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-Medium.ttf");
            semi = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-SemiBold.ttf");
            bold = Typeface.createFromAsset(c.getAssets(), "fonts/Inter-Bold.ttf");
        } catch (RuntimeException e) {
            reg = med = Typeface.SANS_SERIF;
            semi = bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
        }
    }

    public void setPhones(Phones ph) {
        phones = ph;
    }

    public void setPairing(String c, String tv) {
        code = c;
        tvName = tv;
    }

    /** Shown small beside the code, for networks where the phone cannot find the TV by itself. */
    public void setAddress(String ip) {
        address = ip == null ? "" : ip;
    }

    public void setLoading(boolean on) {
        loading = on;
        postInvalidate();
    }

    /** The menu shows that the ground just chosen is still on its way. */
    public void setComing(boolean on) {
        coming = on;
    }

    /** Drawn across the picture while the next ground is still on its way. */
    public void setCurtain(boolean on) {
        curtain = on;
    }

    /** No OpenGL: play on a large top-down map instead. */
    public void setFlatView(boolean on) {
        flatView = on;
    }

    /** Name of the player whose phone dropped out, or "" when everyone is here. */
    public void setLostPlayer(String s) {
        lostPlayer = s;
    }

    /** Shows the aiming arrow while playing with the TV remote. */
    public void setRemoteAim(boolean on, float deg, boolean loft) {
        remotePlay = on;
        aimDeg = deg;
        aimLoft = loft;
    }

    // =====================================================================
    // Menus (D-pad)
    // =====================================================================
    private static final String[] LEVEL_MENU = {"start", "mode", "stage", "run", "assist", "hand0", "hand1"},
            QUICK_MENU = {"start", "mode", "overs", "level", "run", "assist", "hand0", "hand1", "ground", "light", "pitch"};

    private String[] items() {
        if (m.isPaused()) {
            return lostPlayer.isEmpty() ? new String[]{"resume", "lobby"}
                    : m.players() == 2 ? new String[]{"solo", "lobby"} : new String[]{"remote", "lobby"};
        }
        switch (m.phase()) {
            case LOBBY:
                List<String> l = new ArrayList<String>(Arrays.asList(m.levels() ? LEVEL_MENU : QUICK_MENU));
                if (m.players() == 1) {
                    l.remove("hand1");
                }
                return l.toArray(new String[0]);
            case FINISHED:
                return m.resultTime() < 0f ? new String[0] : m.canGoOn() ? new String[]{"next", "again", "lobby"} : new String[]{"again", "lobby"};
            default:
                return new String[0];
        }
    }

    public boolean hasMenu() {
        return items().length > 0;
    }

    public void move(int d) {
        int n = items().length;
        if (n > 0) {
            focus = (focus + d + n) % n;
            postInvalidate();
        }
    }

    public String focused() {
        String[] it = items();
        return it.length == 0 ? "" : it[Math.min(focus, it.length - 1)];
    }

    private void track() {
        Match.Phase ph = m.phase();
        if (ph != lastPhase || m.isPaused() != lastPaused) {
            boolean menu = ph == Match.Phase.LOBBY || ph == Match.Phase.FINISHED || m.isPaused();
            if (menu) {
                focus = 0;
            }
            lastPhase = ph;
            lastPaused = m.isPaused();
            shownAt = android.os.SystemClock.uptimeMillis();
        }
    }

    // =====================================================================
    // Drawing helpers
    // =====================================================================
    private void text(Canvas c, String s, float x, float y, Typeface f, float size, int col) {
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(f);
        p.setTextSize(size);
        p.setColor(col);
        c.drawText(s, x, y, p);
    }

    private float width(String s, Typeface f, float size) {
        p.setTypeface(f);
        p.setTextSize(size);
        return p.measureText(s);
    }

    private void mid(Canvas c, String s, float x, float y, Typeface f, float size, int col) {
        text(c, s, x - width(s, f, size) / 2f, y, f, size, col);
    }

    private void right(Canvas c, String s, float x, float y, Typeface f, float size, int col) {
        text(c, s, x - width(s, f, size), y, f, size, col);
    }

    /** Shrinks text to fit a width. */
    private float fit(String s, Typeface f, float size, float max) {
        float w = width(s, f, size);
        return w > max ? size * max / w : size;
    }

    /** Shortens text that would still be too long. */
    private String cut(String s, Typeface f, float size, float max) {
        if (width(s, f, size) <= max) {
            return s;
        }
        int n = s.length();
        while (n > 1 && width(s.substring(0, n).trim() + "…", f, size) > max) {
            n--;
        }
        return s.substring(0, n).trim() + "…";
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

    /** A five-pointed star; dim ones are still to be won. */
    private void star(Canvas c, float x, float y, float rad, boolean on, float a) {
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
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(alpha(on ? AMBER : 0xFF2A4A43, a));
        c.drawPath(path, p);
        if (!on && rad > 12f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2f, rad * 0.10f));
            p.setColor(alpha(0xFF7E9A92, a));
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    private void padlock(Canvas c, float x, float y, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3.5f);
        p.setColor(col);
        r.set(x - 6, y - 13, x + 6, y + 3);
        c.drawArc(r, 180, 180, false, p);
        p.setStyle(Paint.Style.FILL);
        box(c, x - 10, y - 5, 20, 15, 4, col);
    }

    private static int alpha(int col, float a) {
        return col & 0xFFFFFF | (int) (Math.max(0f, Math.min(1f, a)) * (col >>> 24)) << 24;
    }

    private static float ss(float a, float b, float v) {
        float t = Math.max(0f, Math.min(1f, (v - a) / (b - a)));
        return t * t * (3f - 2f * t);
    }

    private void button(Canvas c, String s, float x, float y, float w, boolean primary, boolean on) {
        box(c, x, y, w, 84, 42, primary ? LIME : 0xFF14322D);
        if (on) {
            outline(c, x - 8, y - 8, w + 16, 100, 50, 6, WILLOW);
        }
        mid(c, s, x + w / 2, y + 54, bold, 32, primary ? INK : WILLOW);
    }

    // =====================================================================
    // Frame
    // =====================================================================
    @Override
    protected void onDraw(Canvas c) {
        track();
        float s = Math.min(getWidth() / 1920f, getHeight() / 1080f);
        c.save();
        c.translate((getWidth() - 1920 * s) / 2f, (getHeight() - 1080 * s) / 2f);
        c.scale(s, s);
        if (loading) {
            splash(c);
            c.restore();
            return;
        }
        if (flatView) {
            c.drawColor(0xFF0A2A1C);
            fieldMap(c, 960, 540, 470, false);
        }
        Match.Phase ph = m.phase();
        long t = android.os.SystemClock.uptimeMillis();
        drawn = curtain && !flatView ? 1f : Math.max(0f, drawn - Math.min(100, t - curtainAt) / 600f);
        curtainAt = t;
        if (drawn > 0f) {
            c.drawColor(alpha(0xFF06110F, drawn));
        }
        if (ph == Match.Phase.LOBBY) {
            lobby(c);
        } else if (ph == Match.Phase.FINISHED && m.resultTime() >= 0f) {
            finished(c);
        } else if (ph == Match.Phase.FINISHED) {
            scoreBug(c);
            banner(c, LIME, m.headline(), m.kicker(), m.detail(), ss(0f, 0.22f, m.phaseTime()));
        } else {
            scoreBug(c);
            if (!flatView) {
                fieldMap(c, 1920 - 72 - 158, 48 + 158, 158, true);
            }
            if (ph != Match.Phase.INTRO && ph != Match.Phase.BREAK) {
                thisOver(c);
            }
            if (ph == Match.Phase.INTRO) {
                intro(c);
            } else if (ph == Match.Phase.BREAK) {
                overBreak(c);
            } else {
                action(c);
            }
        }
        if (m.isPaused()) {
            paused(c);
        }
        c.restore();
    }

    private void splash(Canvas c) {
        c.drawColor(0xFF06110F);
        mid(c, "BOUNDARY", 960, 560, bold, 150, LIME);
        mid(c, "Opening the gates…", 960, 640, med, 36, MUTED);
    }

    // --------------------------------------------------------------- score
    private void scoreBug(Canvas c) {
        float x = 72, y = 48;
        box(c, x, y, 700, 112, 24, PANEL);
        box(c, x, y, 14, 112, 7, LIME);
        String score = m.liveRuns() + "/" + m.wickets();
        text(c, score, x + 38, y + 82, bold, 76, WILLOW);
        float w = width(score, bold, 76);
        float ox = x + 38 + Math.max(150, w) + 30;
        text(c, "OVERS", ox, y + 42, semi, 24, MUTED);
        text(c, m.oversText(), ox, y + 88, bold, 40, WILLOW);
        text(c, "/ " + m.overs(), ox + width(m.oversText(), bold, 40) + 10, y + 88, med, 28, MUTED);
        float nx = x + 430;
        p.setColor(LINE);
        c.drawRect(nx - 22, y + 22, nx - 20, y + 90, p);
        int need = m.needed(), left = m.ballsLeft();
        text(c, "TARGET " + m.target(), nx, y + 42, semi, 24, LIME);
        String n = need > 0 ? need + " off " + left : "Done!";
        text(c, n, nx, y + 88, bold, fit(n, bold, 40, 235), WILLOW);
        // the two batters
        Batter a = m.striker(), b = m.nonStriker();
        box(c, x, y + 122, 700, 56, 20, PANEL);
        batter(c, a, x + 30, y + 160, true);
        batter(c, b, x + 372, y + 160, false);
    }

    private void batter(Canvas c, Batter b, float x, float y, boolean strike) {
        if (strike) {
            path.reset();
            path.moveTo(x - 6, y - 20);
            path.lineTo(x + 10, y - 10);
            path.lineTo(x - 6, y);
            path.close();
            p.setColor(LIME);
            p.setStyle(Paint.Style.FILL);
            c.drawPath(path, p);
        }
        float nx = x + 22;
        if (m.players() == 2) {
            box(c, nx, y - 26, 44, 34, 9, b.slot == 0 ? LIME : BLUE);
            mid(c, "P" + (b.slot + 1), nx + 22, y - 1, bold, 24, INK);
            nx += 54;
        }
        text(c, b.name, nx, y, semi, 28, strike ? WILLOW : MUTED);
        nx += width(b.name, semi, 28) + 14;
        text(c, String.valueOf(b.runs), nx, y, bold, 30, strike ? LIME : WILLOW);
        nx += width(String.valueOf(b.runs), bold, 30) + 8;
        text(c, "(" + b.balls + ")", nx, y, reg, 24, MUTED);
    }

    private void thisOver(Canvas c) {
        float x = 72, y = 1080 - 48 - 84;
        Match.Phase ph = m.phase();
        boolean done = ph == Match.Phase.DEAD || ph == Match.Phase.BREAK;
        int over = Math.min(m.overs() - 1, done && m.balls() > 0 ? (m.balls() - 1) / 6 : m.balls() / 6);
        List<String> l = m.thisOver();
        String what = "OVER " + (over + 1) + "/" + m.overs() + "  ·  " + m.styleName();
        float w = 56 + 6 * 54;
        y = 1080 - 48 - 152;
        box(c, x, y, w, 152, 24, PANEL);
        text(c, what, x + 28, y + 44, bold, fit(what, bold, 27, w - 56), WILLOW);
        String who = (m.level() == null ? "" : "Level " + m.level().number + "  ·  ") + title(m.bowlerName(over)) + " bowls";
        text(c, who, x + 28, y + 76, med, fit(who, med, 24, w - 56), MUTED);
        y += 72;
        for (int i = 0; i < 6; i++) {
            float cx = x + 28 + 26 + i * 54;
            String v = i < l.size() ? l.get(i) : null;
            if (v == null) {
                outline(c, cx - 19, y + 23, 38, 38, 19, 3, 0x55AEBFB7);
                continue;
            }
            boolean big = v.equals("4") || v.equals("6"), wk = v.equals("W");
            dot(c, cx, y + 42, 22, big ? LIME : wk ? CORAL : 0xFF1C3F38);
            if (v.equals("0")) {
                dot(c, cx, y + 42, 5, MUTED);
            } else {
                mid(c, v, cx, y + 51, bold, 26, big || wk ? INK : WILLOW);
            }
        }
    }

    // --------------------------------------------------------------- field map
    /** Top-down view of the ground: every fielder, both batters, the ball and the shot. */
    private void fieldMap(Canvas c, float cx, float cy, float rad, boolean captions) {
        float k = rad / (Field.ROPE + 5f);
        dot(c, cx, cy, rad + 7, 0xE6061614);
        dot(c, cx, cy, rad, 0xF01B6A35);
        for (int i = 0; i < 4; i++) {                       // mown rings
            dot(c, cx, cy, rad * (0.93f - i * 0.21f), i % 2 == 0 ? 0xF0238241 : 0xF01E7439);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(rad * 0.016f);
        p.setColor(0xE6F6F8EE);
        c.drawCircle(cx, cy, Field.ROPE * k, p);
        p.setStrokeWidth(rad * 0.009f);
        p.setColor(0x88F6F8EE);
        float ir = 27.4f * k, iz = 10f * k;
        r.set(cx - ir, cy - ir - iz, cx + ir, cy + ir + iz);
        c.drawRoundRect(r, ir, ir, p);
        p.setStyle(Paint.Style.FILL);
        box(c, cx - 2.6f * k, cy - 11.5f * k, 5.2f * k, 23f * k, 2, TURF[m.place().pitch]);

        Match.Phase ph = m.phase();
        BallPath hp = m.hitPath();
        Shot s = m.shot();
        if (remotePlay && (ph == Match.Phase.READY || ph == Match.Phase.RUNUP || ph == Match.Phase.DELIVERY)) {
            double a = Math.toRadians(aimDeg);
            float bx = cx, by = cy + 8.5f * k, l = (aimLoft ? 58f : 38f) * k;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(rad * 0.035f);
            p.setColor(aimLoft ? AMBER : LIME);
            c.drawLine(bx, by, bx + (float) Math.sin(a) * l, by - (float) Math.cos(a) * l, p);
            p.setStyle(Paint.Style.FILL);
            dot(c, bx + (float) Math.sin(a) * l, by - (float) Math.cos(a) * l, rad * 0.045f, aimLoft ? AMBER : LIME);
        }
        if (hp != null && s != null && (ph == Match.Phase.INPLAY || ph == Match.Phase.DEAD)) {
            float to = Math.min(m.hitTime(), hp.duration());
            path.reset();
            path.moveTo(cx + hp.x[0] * k, cy + hp.z[0] * k);
            for (float t = 0.1f; t <= to; t += 0.1f) {
                float x = hp.x(t), z = hp.z(t);
                if (x * x + z * z > 71f * 71f) {
                    break;
                }
                path.lineTo(cx + x * k, cy + z * k);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(rad * 0.022f);
            p.setColor(LIME);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }
        for (Fielder f : m.team()) {
            if (f.bowler && (ph == Match.Phase.LOBBY)) {
                continue;
            }
            float x = cx + f.x * k, y = cy + f.z * k;
            dot(c, x, y, rad * 0.050f, 0xCC061614);
            dot(c, x, y, rad * 0.038f, f == m.chaser() && ph == Match.Phase.INPLAY ? WILLOW : f.keeper || f.bowler ? AMBER : CORAL);
        }
        Batter[] bs = {m.striker(), m.nonStriker()};
        for (Batter b : bs) {
            float x = cx + b.x * k * 1.6f, y = cy + b.z * k;
            dot(c, x, y, rad * 0.042f, 0xCC061614);
            dot(c, x, y, rad * 0.031f, BLUE);
        }
        if (ph == Match.Phase.INPLAY || ph == Match.Phase.DELIVERY || ph == Match.Phase.DEAD) {
            float bx = m.ballX(), bz = m.ballZ(), l = (float) Math.sqrt(bx * bx + bz * bz);
            if (l > 70f) {
                bx *= 70f / l;
                bz *= 70f / l;
            }
            dot(c, cx + bx * k, cy + bz * k, rad * 0.038f, INK);
            dot(c, cx + bx * k, cy + bz * k, rad * 0.028f, 0xFFFFFFFF);
        }
        if (captions) {
            String note = m.fieldNote();
            boolean show = !note.isEmpty() && (ph == Match.Phase.READY || ph == Match.Phase.RUNUP);
            String t = show ? note : m.fieldName();
            float size = fit(t, semi, 24, 330);
            float w = width(t, semi, size) + 40;
            box(c, cx - w / 2, cy + rad + 14, w, 44, 22, show ? AMBER : PANEL);
            mid(c, t, cx, cy + rad + 45, semi, size, show ? INK : WILLOW);
        }
    }

    // --------------------------------------------------------------- during a ball
    private void action(Canvas c) {
        Match.Phase ph = m.phase();
        float t = m.phaseTime();
        Shot s = m.shot();
        Delivery d = m.delivery();
        if (ph == Match.Phase.READY) {
            String who = m.players() == 2 ? "Player " + (m.striker().slot + 1) : "";
            if (m.waitingForStance()) {
                pill(c, (who.isEmpty() ? "Hold" : who + ", hold") + " your phone down like a bat, top edge to the floor", 960, 900, AMBER, INK);
            } else if (remotePlay) {
                pill(c, "Arrows aim  ·  Up lofts, Down keeps it low  ·  OK swings", 960, 900, PANEL_SOLID, WILLOW);
            } else if (!who.isEmpty()) {
                pill(c, who + " to face", 960, 900, m.striker().slot == 0 ? LIME : BLUE, INK);
            }
            return;
        }
        if (ph == Match.Phase.DELIVERY && m.releaseClock() > 0.02f) {
            speed(c, d);
        }
        if (ph == Match.Phase.INPLAY && s != null) {
            speed(c, d);
            float k = ss(0f, 0.18f, m.sinceHit());
            shotCard(c, s, k);
            runBar(c);
            return;
        }
        if (ph == Match.Phase.DEAD) {
            result(c, t);
        }
    }

    private void speed(Canvas c, Delivery d) {
        String a = d.kph + " km/h", b = d.variety.isEmpty() ? d.length : d.length + "  ·  " + d.variety;
        float w = Math.max(width(a, bold, 40), width(b, semi, 24)) + 56;
        float x = 1920 - 72 - w, y = 1080 - 48 - 112;
        box(c, x, y, w, 112, 24, PANEL);
        right(c, a, 1920 - 72 - 28, y + 52, bold, 40, WILLOW);
        right(c, b, 1920 - 72 - 28, y + 90, semi, 24, LIME);
    }

    /** Shot name, and where on the early-late scale the swing landed. */
    private void shotCard(Canvas c, Shot s, float k) {
        float w = 620, h = s.block ? 96 : 150, x = 960 - w / 2, y = 1080 - 48 - h + (1 - k) * 60;
        box(c, x, y, w, h, 26, alpha(PANEL_SOLID, k));
        mid(c, s.name, 960, y + 62, bold, fit(s.name, bold, 50, w - 60), alpha(WILLOW, k));
        if (s.block) {
            return;
        }
        meter(c, s, 960 - 200, y + 92, 400, k);
    }

    private void meter(Canvas c, Shot s, float x, float y, float w, float k) {
        box(c, x, y, w, 14, 7, alpha(0xFF2A4A43, k));
        box(c, x + w * 0.36f, y, w * 0.28f, 14, 7, alpha(LIME, k));
        float mx = x + w * s.meter;
        box(c, mx - 5, y - 9, 10, 32, 5, alpha(WILLOW, k));
        boolean good = "PERFECT".equals(s.timing) || "GOOD".equals(s.timing);
        text(c, "EARLY", x - 96, y + 16, semi, 24, alpha("EARLY".equals(s.timing) ? CORAL : MUTED, k));
        text(c, "LATE", x + w + 24, y + 16, semi, 24, alpha("LATE".equals(s.timing) ? CORAL : MUTED, k));
        if (good) {
            mid(c, s.timing, x + w / 2, y + 44, bold, 24, alpha(LIME, k));
        }
    }

    /** Running between the wickets: what's been run and what the players can do. */
    private void runBar(Canvas c) {
        if (m.canRun() || m.running()) {
            int n = m.ranThisBall();
            boolean manual = !m.autoRun();
            String s = null;
            int bg = PANEL_SOLID, fg = WILLOW;
            if (m.running()) {
                s = m.goingBack() ? "Sent back!" : n == 0 ? "Running…" : "Back for " + (n == 1 ? "two" : n == 2 ? "three" : "more") + "…";
                if (m.runQueued()) {
                    s = "And another one!";
                }
            } else if (manual && !m.catchOn() && m.sinceHit() > 0.35f) {
                float g = m.runMargin();
                boolean safe = g > 0.35f, risky = g > -0.45f;
                s = safe ? "RUN!  It's there" : risky ? "Quick single?  Risky" : "Wait";
                bg = safe ? LIME : risky ? AMBER : PANEL_SOLID;
                fg = safe || risky ? INK : WILLOW;
            } else if (n > 0) {
                s = n == 1 ? "One run" : n + " runs";
            }
            if (s != null) {
                pill(c, s, 960, 810, bg, fg);
            }
        }
    }

    private void pill(Canvas c, String s, float cx, float cy, int bg, int fg) {
        float size = 34, w = width(s, semi, size) + 72;
        box(c, cx - w / 2, cy - 38, w, 76, 38, bg);
        mid(c, s, cx, cy + 12, semi, size, fg);
    }

    /** The big slanted band for the great moments. */
    private void banner(Canvas c, int band, String big, String over, String under, float in) {
        float slide = (1 - in) * 500, y = 544;
        path.reset();
        path.moveTo(-40 - slide, y);
        path.lineTo(1250 - slide, y);
        path.lineTo(1170 - slide, y + 230);
        path.lineTo(-40 - slide, y + 230);
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(alpha(band, 0.97f));
        c.drawPath(path, p);
        text(c, big, 84 - slide, y + 182, bold, big.length() < 5 ? 210 : fit(big, bold, 180, 1000), INK);
        box(c, 72 - slide, y + 246, Math.max(560, width(under, med, 34) + 64), 78, 22, PANEL_SOLID);
        text(c, under, 104 - slide, y + 297, med, 34, WILLOW);
        if (!over.isEmpty()) {
            float w = width(over, bold, 30) + 48;
            box(c, 72 - slide, y - 74, w, 60, 18, PANEL_SOLID);
            text(c, over, 96 - slide, y - 34, bold, 30, band);
        }
    }

    private void result(Canvas c, float t) {
        String v = m.lastSymbol();
        boolean four = v.equals("4"), six = v.equals("6"), out = v.equals("W");
        float in = ss(0f, 0.22f, t);
        if (four || six || out) {
            banner(c, out ? CORAL : LIME, m.headline(), m.kicker(), m.detail(), in);
            return;
        }
        Shot s = m.shot();
        float w = Math.max(660, width(m.detail(), med, 32) + 100), x = 960 - w / 2, h = 176, y = 1080 - 48 - h + (1 - in) * 60;
        box(c, x, y, w, h, 26, alpha(PANEL_SOLID, in));
        mid(c, m.headline(), 960, y + 74, bold, fit(m.headline(), bold, 58, w - 60), alpha(v.equals("0") ? WILLOW : LIME, in));
        mid(c, m.detail(), 960, y + 132, med, 32, alpha(MUTED, in));
        if (s != null && !s.hit && !s.left) {
            box(c, 960 - 330, y - 86, 660, 70, 22, alpha(PANEL_SOLID, in));
            meter(c, s, 960 - 200, y - 60, 400, in);
        }
    }

    // --------------------------------------------------------------- between balls
    private void intro(Canvas c) {
        float t = m.phaseTime(), in = ss(0f, 0.4f, t);
        Level v = m.level();
        float top = v == null ? 560 : 380;
        p.setShader(new LinearGradient(0, top, 0, 1080, new int[]{0x00061614, 0xC8061614, 0xF6061614}, new float[]{0f, 0.40f, 1f}, Shader.TileMode.CLAMP));
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.FILL);
        c.drawRect(0, top, 1920, 1080, p);
        p.setShader(null);
        if (v == null) {
            Place at = m.place();
            text(c, at.home.ground + "  ·  " + Place.LIGHT[at.light] + "  ·  " + Level.PITCH[at.pitch], 96, 742, bold, 34, alpha(LIME, in));
        } else {
            text(c, "LEVEL " + v.number + "  ·  AGAINST THE " + v.rival, 96, 606, bold, 34, alpha(LIME, in));
            text(c, v.ground, 91, 704, bold, 100, alpha(WILLOW, in));
            text(c, v.lesson, 96, 760, semi, fit(v.lesson, semi, 34, 1080), alpha(AMBER, in));
            float gx = 1236, gy = 640;
            box(c, gx, gy, 612, 236, 26, alpha(PANEL_SOLID, in));
            text(c, "THREE STARS TO WIN", gx + 34, gy + 50, bold, 26, alpha(LIME, in));
            for (int i = 0; i < 3; i++) {
                star(c, gx + 52, gy + 91 + i * 50, 16, false, in);
                String g = v.goal(i).text();
                text(c, g, gx + 84, gy + 101 + i * 50, med, fit(g, med, 28, 500), alpha(WILLOW, in));
            }
        }
        text(c, String.valueOf(m.target()), 90, v == null ? 926 : 958, bold, v == null ? 200 : 190, alpha(WILLOW, in));
        float x = 90 + width(String.valueOf(m.target()), bold, v == null ? 200 : 190) + 50, y = v == null ? 846 : 884;
        text(c, "to win from " + m.overs() * 6 + " balls", x, y, bold, 54, alpha(WILLOW, in));
        text(c, m.maxWickets() + " wickets in hand  ·  " + (v == null ? title(Match.BOWLING[m.difficulty()]) : title(Level.PITCH[v.pitch])) + "  ·  "
                + (m.autoRun() ? "Auto run" : "Manual run") + (m.players() == 2 ? "  ·  Two players" : ""), x, y + 62, med, 32, alpha(MUTED, in));
        if (v == null) {
            text(c, Place.PLAYS[m.place().pitch], x, y + 116, semi, 32, alpha(AMBER, in));
        }
    }

    private void overBreak(Canvas c) {
        float in = ss(0f, 0.25f, m.phaseTime());
        Level v = m.level();
        float w = 1100, h = v == null ? 420 : 500, x = 960 - w / 2, y = (v == null ? 330 : 290) + (1 - in) * 40;
        box(c, x, y, w, h, 34, alpha(PANEL_SOLID, in));
        text(c, m.kicker(), x + 56, y + 78, bold, 30, alpha(LIME, in));
        text(c, m.headline(), x + 56, y + 160, bold, fit(m.headline(), bold, 66, w - 112), alpha(WILLOW, in));
        text(c, m.detail(), x + 56, y + 214, med, fit(m.detail(), med, 30, w - 112), alpha(MUTED, in));
        bars(c, x + 56, y + 390, w - 112, 130, in);
        for (int i = 1; v != null && i < 3; i++) {
            Goal g = v.goal(i);
            float gx = x + 56 + (i - 1) * 506;
            star(c, gx + 18, y + 440, 17, g.kind >= Goal.FOURS && g.met(m), in);
            String say = g.text();
            text(c, say, gx + 50, y + 438, semi, fit(say, semi, 26, 440), alpha(WILLOW, in));
            text(c, g.progress(m), gx + 50, y + 470, med, 24, alpha(MUTED, in));
        }
    }

    /** Runs per over as columns, with a tick for each over still to come. */
    private void bars(Canvas c, float x, float base, float w, float h, float a) {
        int n = m.overs(), done = (m.balls() + 5) / 6;
        float step = w / n, top = 12;
        for (int i = 0; i < done; i++) {
            top = Math.max(top, m.overRuns(i));
        }
        for (int i = 0; i < n; i++) {
            float cx = x + step * i, bw = Math.min(120, step - 24);
            if (i < done) {
                float bh = Math.max(8, h * m.overRuns(i) / top);
                box(c, cx, base - 34 - bh, bw, bh, 10, alpha(LIME, a));
                text(c, String.valueOf(m.overRuns(i)), cx + bw + 8, base - 34 - bh / 2 + 9, bold, 26, alpha(WILLOW, a));
            } else {
                box(c, cx, base - 42, bw, 8, 4, alpha(0xFF2A4A43, a));
            }
            text(c, String.valueOf(i + 1), cx, base, semi, 24, alpha(MUTED, a));
        }
    }

    private static String title(String s) {
        return s.isEmpty() ? s : s.charAt(0) + s.substring(1).toLowerCase(Locale.US);
    }

    /** STATION ROAD becomes Station Road. */
    private static String name(String s) {
        StringBuilder sb = new StringBuilder();
        for (String w : s.split(" ")) {
            sb.append(sb.length() == 0 ? "" : " ").append(title(w));
        }
        return sb.toString();
    }

    // --------------------------------------------------------------- lobby
    private void lobby(Canvas c) {
        p.setShader(new LinearGradient(0, 0, 1180, 0, new int[]{0xFF061614, 0xFA061614, 0x00061614}, new float[]{0f, 0.74f, 1f}, Shader.TileMode.CLAMP));
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, 1180, 1080, p);
        p.setShader(null);
        float x = 72;
        text(c, "BOUNDARY", x - 4, 120, bold, 84, LIME);
        text(c, "Your phone is the bat. Chase the target.", x, 166, med, 29, MUTED);

        // pairing
        box(c, x, 192, 800, 172, 26, 0xF00C2723);
        text(c, "Open Boundary Companion on your phone and enter", x + 32, 236, med, 26, MUTED);
        p.setLetterSpacing(0.08f);
        text(c, code, x + 28, 330, bold, 92, WILLOW);
        p.setLetterSpacing(0f);
        if (!tvName.isEmpty()) {
            float size = Math.max(24, fit(tvName, semi, 28, 270));
            right(c, cut(tvName, semi, size, 270), x + 768, 296, semi, size, WILLOW);
            right(c, address.isEmpty() ? "Not on Wi-Fi" : address, x + 768, 332, med, 24, address.isEmpty() ? AMBER : MUTED);
        }
        // players
        for (int i = 0; i < 2; i++) {
            float px = x + i * 408;
            String n = phones == null ? null : phones.phoneName(i);
            boolean on = n != null;
            box(c, px, 378, 392, 94, 22, on ? 0xFF14403A : 0xC80C2723);
            dot(c, px + 36, 425, 11, on ? LIME : 0xFF46605A);
            text(c, "PLAYER " + (i + 1), px + 64, 416, bold, 26, on ? WILLOW : MUTED);
            String sub = on ? n : i == 0 ? "Waiting for a phone" : "Optional second phone";
            float size = Math.max(24, fit(sub, med, 26, 300));
            text(c, cut(sub, med, size, 300), px + 64, 451, med, size, on ? LIME : MUTED);
        }
        // settings
        String[] it = items();
        String f = focused();
        float y = 490;
        for (int i = 1; i < it.length && !it[i].equals("ground"); i++) {
            row(c, it[i], x, y, 800, it[i].equals(f));
            y += 61;
        }
        Level v = m.level();
        if (v == null) {
            conditions(c, 1216, 690, 632, f);
        } else {
            text(c, "To choose the stadium, time and pitch, set Play to Quick match.", x + 32, y + 32, med, 25, MUTED);
        }
        button(c, v == null ? "START THE CHASE" : "PLAY LEVEL " + v.number, x, 940, 520, true, "start".equals(f));
        float say = 48;
        if (v != null) {
            ladder(c, 950, 48, 898);
            card(c, v, 1216, 670, 632);
            say = 276;
        }
        if (phones == null || phones.phoneName(0) == null && phones.phoneName(1) == null) {
            text(c, "No phone? Play with", x + 552, 976, med, 26, MUTED);
            text(c, "this remote.", x + 552, 1008, med, 26, MUTED);
        } else {
            String t = "The batter copies you. Try a swing.";
            float w = width(t, semi, 28) + 56;
            box(c, 1920 - 72 - w, say, w, 64, 32, PANEL);
            text(c, t, 1920 - 72 - w + 28, say + 42, semi, 28, WILLOW);
        }
    }

    /** One setting: its name, its value, and arrows while the remote is on it. */
    private void row(Canvas c, String item, float x, float y, float w, boolean on) {
        box(c, x, y, w, 54, 17, on ? 0xFF1C4A43 : 0xB00C2723);
        if (on) {
            outline(c, x, y, w, 54, 17, 4, WILLOW);
        }
        text(c, label(item), x + 32, y + 37, med, 28, on ? WILLOW : MUTED);
        String v = value(item);
        float vw = width(v, bold, 28);
        right(c, v, x + w - 64, y + 37, bold, 28, on ? LIME : WILLOW);
        if (on) {
            chevron(c, x + w - 84 - vw, y + 27, -1);
            chevron(c, x + w - 38, y + 27, 1);
        }
    }

    /** Where and when a quick match is played: the ground behind the menu follows it at once. */
    private void conditions(Canvas c, float x, float y, float w, String f) {
        box(c, x, y, w, 342, 28, PANEL_SOLID);
        text(c, "WHERE AND WHEN", x + 34, y + 48, bold, 28, LIME);
        coming(c, x + w - 84, y + 39);
        String[] it = {"ground", "light", "pitch"};
        for (int i = 0; i < 3; i++) {
            float ry = y + 70 + i * 61;
            row(c, it[i], x + 18, ry, w - 36, it[i].equals(f));
            if (i > 0) {
                float ix = x + 18 + 32 + width(label(it[i]), med, 28) + 34;
                if (i == 1) {
                    hour(c, ix, ry + 27, m.quickLight());
                } else {
                    box(c, ix - 17, ry + 18, 34, 18, 6, TURF[m.quickPitch()]);
                }
            }
        }
        text(c, Place.PLAYS[m.quickPitch()], x + 36, y + 288, med, 27, AMBER);
        text(c, "Against the " + name(Level.get(m.quickGround()).rival), x + 36, y + 322, med, 26, MUTED);
    }

    /** Three dots that light up in turn while the new ground is being fetched. */
    private void coming(Canvas c, float x, float y) {
        if (coming && !flatView) {
            int n = (int) (android.os.SystemClock.uptimeMillis() / 240 % 3);
            for (int i = 0; i < 3; i++) {
                dot(c, x + i * 21, y, 6.5f, i == n ? LIME : 0x50F6F8EE);
            }
        }
    }

    /** The four pitches in one colour each: straw, grass, dust and clay. */
    private static final int[] TURF = {0xFFC7B07E, 0xFF9CBC62, 0xFFC48C5C, 0xFFE2D6B0};

    /** A small sign for the time of day: sun, low sun, floodlight, moon. */
    private void hour(Canvas c, float x, float y, int light) {
        if (light == Level.DAY || light == Level.EVENING) {
            int col = light == Level.DAY ? 0xFFFFD75E : 0xFFFF9A4A;
            float cy = light == Level.DAY ? y : y + 6;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3);
            p.setColor(col);
            for (int i = 0; i < 8; i++) {
                double t = Math.PI * i / 4;
                if (light == Level.DAY || Math.cos(t) > -0.1) {
                    c.drawLine(x + (float) Math.sin(t) * 12, cy - (float) Math.cos(t) * 12, x + (float) Math.sin(t) * 17, cy - (float) Math.cos(t) * 17, p);
                }
            }
            p.setStyle(Paint.Style.FILL);
            if (light == Level.DAY) {
                dot(c, x, y, 8, col);
            } else {
                r.set(x - 9, cy - 9, x + 9, cy + 9);
                p.setColor(col);
                c.drawArc(r, 180, 180, true, p);
                box(c, x - 18, cy + 2, 36, 3, 1, col);
            }
        } else if (light == Level.DUSK) {
            for (int i = 0; i < 6; i++) {
                dot(c, x - 11 + i % 3 * 11, y - 9 + i / 3 * 9, 4, 0xFFFFF3C4);
            }
            box(c, x - 1.5f, y + 5, 3, 13, 1, 0xFFAEBFB7);
        } else {
            path.reset();
            path.addCircle(x, y, 13, Path.Direction.CW);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFE8ECF4);
            c.drawPath(path, p);
            dot(c, x + 7, y - 4, 11, 0xFF0C2723);
        }
    }

    private String label(String item) {
        return item.equals("ground") ? "Stadium" : item.equals("light") ? "Time" : item.equals("pitch") ? "Pitch"
                : item.equals("mode") ? "Play" : item.equals("stage") ? "Level" : item.equals("overs") ? "Overs" : item.equals("level") ? "Bowling"
                : item.equals("run") ? "Running" : item.equals("assist") ? "Timing help"
                : item.equals("hand1") ? "Player 2 bats" : m.players() == 2 ? "Player 1 bats" : "You bat";
    }

    private String value(String item) {
        if (item.equals("mode")) {
            return m.levels() ? "Levels" : "Quick match";
        } else if (item.equals("ground")) {
            return name(Level.get(m.quickGround()).ground);
        } else if (item.equals("light")) {
            return title(Place.LIGHT[m.quickLight()]);
        } else if (item.equals("pitch")) {
            return title(Place.PITCH[m.quickPitch()]);
        } else if (item.equals("stage")) {
            return m.level() == null ? "" : m.level().number + "  " + name(m.level().ground);
        } else if (item.equals("overs")) {
            return m.quickOvers() + " overs";
        } else if (item.equals("level")) {
            return title(Match.BOWLING[m.difficulty()]);
        } else if (item.equals("run")) {
            return m.autoRun() ? "Auto" : "Manual";
        } else if (item.equals("assist")) {
            return m.assist() ? "On" : "Off";
        }
        int slot = item.equals("hand1") ? 1 : m.players() == 1 ? m.striker().slot : 0;
        return m.leftHanded(slot) ? "Left-handed" : "Right-handed";
    }

    private static final String[] PLACES = {"VILLAGE", "TOWN", "CITY", "ARENA"};

    /** The way up: every level in a row, with its stars, or a lock on those still to be opened. */
    private void ladder(Canvas c, float x, float y, float w) {
        Ladder l = m.ladder();
        box(c, x, y, w, 212, 28, PANEL);
        float step = (w - 104) / (Level.COUNT - 1), cy = y + 58;
        for (int i = 1; i < Level.COUNT; i++) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(6);
            p.setColor(l.isOpen(i + 1) ? LIME : 0xFF2A4A43);
            c.drawLine(x + 52 + (i - 1) * step, cy, x + 52 + i * step, cy, p);
        }
        p.setStyle(Paint.Style.FILL);
        for (int i = 1; i <= Level.COUNT; i++) {
            float cx = x + 52 + (i - 1) * step;
            boolean open = l.isOpen(i), won = l.stars(i) > 0, on = i == l.chosen();
            if (on) {
                dot(c, cx, cy, 36, WILLOW);
                dot(c, cx, cy, 31, INK);
            }
            dot(c, cx, cy, 26, won ? LIME : open ? WILLOW : 0xFF23413B);
            if (open && !won) {
                dot(c, cx, cy, 22, 0xFF14322D);
            }
            mid(c, String.valueOf(i), cx, cy + 9, bold, 26, won ? INK : open ? WILLOW : 0xFF7E9A92);
            if (open) {
                for (int k = 0; k < 3; k++) {
                    star(c, cx + (k - 1) * 20, cy + 54, 10.5f, k < l.stars(i), 1f);
                }
            } else {
                padlock(c, cx, cy + 54, 0xFF5E7B73);
            }
        }
        for (int i = 0; i < 4; i++) {
            float a = x + 52 + i * 3 * step - 24, b = a + 2 * step + 48;
            boolean open = l.isOpen(i * 3 + 1);
            box(c, a, y + 140, b - a, 4, 2, open ? 0xFF4F7F73 : 0xFF23413B);
            mid(c, PLACES[i], (a + b) / 2, y + 180, semi, 24, open ? WILLOW : 0xFF7E9A92);
        }
    }

    /** The chosen level: where, against whom, and what earns its stars. */
    private void card(Canvas c, Level v, float x, float y, float w) {
        box(c, x, y, w, 362, 28, PANEL_SOLID);
        text(c, "LEVEL " + v.number, x + 34, y + 52, bold, 28, LIME);
        coming(c, x + 54 + width("LEVEL " + v.number, bold, 28), y + 43);
        right(c, Level.PITCH[v.pitch], x + w - 34, y + 52, semi, 24, v.pitch == Level.TRUE ? MUTED : AMBER);
        text(c, v.ground, x + 32, y + 116, bold, fit(v.ground, bold, 58, w - 64), WILLOW);
        String vs = "Against the " + name(v.rival) + ", " + v.wickets + " wickets in hand";
        text(c, vs, x + 34, y + 156, med, fit(vs, med, 27, w - 68), MUTED);
        text(c, "Chase " + v.target + " from " + v.balls() + " balls", x + 34, y + 206, bold, 36, WILLOW);
        for (int i = 0; i < 3; i++) {
            float ly = y + 246 + i * 38;
            star(c, x + 48, ly, 14, false, 1f);
            String g = v.goal(i).text();
            text(c, g, x + 76, ly + 10, med, fit(g, med, 27, w - 110), WILLOW);
        }
    }

    private void chevron(Canvas c, float x, float y, int dir) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(LIME);
        c.drawLine(x - 5 * dir, y - 10, x + 5 * dir, y, p);
        c.drawLine(x + 5 * dir, y, x - 5 * dir, y + 10, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
    }

    // --------------------------------------------------------------- full time
    private void finished(Canvas c) {
        float t = m.resultTime(), in = ss(0f, 0.5f, t);
        c.drawColor(alpha(0xD6061614, in));
        boolean won = m.won();
        Level v = m.level();
        text(c, m.kicker(), 96, 112, bold, 32, won ? LIME : CORAL);
        boolean stars = v != null && won;
        text(c, m.headline(), 90, 240, bold, fit(m.headline(), bold, 140, stars ? 640 : 1060), WILLOW);
        for (int i = 0; stars && i < 3; i++) {
            // each star lands with a little bounce
            float k = (t - Match.STAR_AT[i]) / 0.32f;
            boolean on = m.star(i) && k > 0f;
            float pop = on && k < 1f ? 1f + 0.55f * (float) Math.sin(Math.PI * k) : 1f;
            star(c, 830 + i * 124, 194, 54 * pop, on, in);
        }
        text(c, m.detail(), 96, 300, med, fit(m.detail(), med, 34, 1060), MUTED);

        String sc = m.runs() + "/" + m.wickets();
        text(c, sc, 94, 412, bold, 84, won ? LIME : WILLOW);
        float sx = 96 + width(sc, bold, 84) + 26;
        text(c, "from " + m.oversText() + " overs", sx, 380, med, 28, MUTED);
        text(c, "chasing " + m.target(), sx, 414, med, 28, MUTED);

        float y = 664;
        if (v != null) {
            for (int i = 0; i < 3; i++) {
                Goal g = v.goal(i);
                float ly = 472 + i * 50;
                boolean got = won && m.star(i);
                star(c, 114, ly, 18, got, in);
                String say = g.brief();
                text(c, say, 148, ly + 10, med, fit(say, med, 28, 380), got ? WILLOW : MUTED);
                if (!got && i > 0 || !won && i == 0) {
                    right(c, i == 0 ? "not yet" : g.progress(m), 640, ly + 10, med, 24, MUTED);
                }
            }
        } else {
            String[] l = {"FOURS", "SIXES", "LONGEST", "RUN OUTS"};
            String[] n = {"" + m.fours(), "" + m.sixes(), m.longest() == 0 ? "–" : m.longest() + " m", "" + m.runOuts()};
            for (int i = 0; i < 4; i++) {
                float x = 96 + i % 2 * 280, by = 444 + i / 2 * 84;
                box(c, x, by, 264, 72, 18, PANEL_SOLID);
                text(c, l[i], x + 22, by + 45, semi, 24, MUTED);
                right(c, n[i], x + 244, by + 49, bold, 36, WILLOW);
            }
        }
        // batting card: whoever has faced a ball
        int row = 0;
        for (Batter b : m.battingOrder()) {
            if (b.balls == 0 && !b.out && b != m.striker() && b != m.nonStriker() || row >= 5) {
                continue;
            }
            text(c, b.name, 96, y, semi, 30, b.out ? MUTED : WILLOW);
            text(c, b.out ? title(b.howOut) : "not out", 300, y, med, 26, MUTED);
            right(c, String.valueOf(b.runs), 562, y, bold, 32, WILLOW);
            text(c, "(" + b.balls + ")", 574, y, reg, 26, MUTED);
            row++;
            y += 48;
        }
        overs(c, 716, 370, 440);
        wagonWheel(c, 1545, 428, 272);

        String f = focused();
        boolean on = m.canGoOn();
        float x = 96;
        if (on) {
            button(c, "NEXT LEVEL", x, 944, 380, true, "next".equals(f));
            x += 410;
        }
        button(c, won || v == null ? "PLAY AGAIN" : "TRY AGAIN", x, 944, 340, !on, "again".equals(f));
        button(c, "MAIN MENU", x + 370, 944, 320, false, "lobby".equals(f));
        if (v != null && !v.last()) {
            Level n = Level.get(v.number + 1);
            boolean open = m.ladder().isOpen(n.number);
            String a = open ? "LEVEL " + n.number + " IS OPEN" : "WIN HERE TO OPEN LEVEL " + n.number;
            String b = name(n.ground) + ", against the " + name(n.rival);
            text(c, a, 1273, 976, bold, 28, open ? LIME : MUTED);
            text(c, b, 1273, 1014, med, fit(b, med, 28, 575), WILLOW);
        } else if (v != null && won) {
            text(c, "ALL " + Level.COUNT + " LEVELS WON", 1273, 976, bold, 28, LIME);
            text(c, m.ladder().total() + " of " + Level.COUNT * 3 + " stars collected", 1273, 1014, med, 28, WILLOW);
        }
    }

    /** The innings over by over, with the kind of bowling faced in each. */
    private void overs(Canvas c, float x, float y, float w) {
        text(c, "OVER BY OVER", x, y, bold, 26, LIME);
        int n = m.oversBowled(), most = 8;
        for (int i = 0; i < n; i++) {
            most = Math.max(most, m.overRuns(i));
        }
        float step = Math.min(56, 520f / Math.max(1, m.overs()));
        y += 12;
        for (int i = 0; i < n; i++) {
            y += step;
            int got = m.overRuns(i), out = m.overWickets(i);
            text(c, String.valueOf(i + 1), x, y, bold, 26, MUTED);
            text(c, m.styleOf(i), x + 42, y, semi, 26, WILLOW);
            float room = 146;
            box(c, x + 170, y - 18, room, 18, 9, 0xFF14322D);
            if (got > 0) {
                box(c, x + 170, y - 18, Math.max(18, room * got / most), 18, 9, LIME);
            }
            right(c, String.valueOf(got), x + 366, y, bold, 30, WILLOW);
            for (int k = 0; k < Math.min(3, out); k++) {
                dot(c, x + 392 + k * 24, y - 9, 9, CORAL);
            }
        }
        if (m.wickets() > 0) {
            dot(c, x + 210, y + 38, 7, CORAL);
            text(c, "a wicket", x + 226, y + 46, med, 24, MUTED);
        }
    }

    /** Every scoring shot of the innings, all the way round the wicket. */
    private void wagonWheel(Canvas c, float cx, float cy, float rad) {
        dot(c, cx, cy, rad + 12, 0xF0061614);
        dot(c, cx, cy, rad, 0xFF1B6A35);
        dot(c, cx, cy, rad * 0.72f, 0xFF1F7539);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5);
        p.setColor(WILLOW);
        c.drawCircle(cx, cy, rad * 0.965f, p);
        float k = rad * 0.965f / Field.ROPE, bx = cx, by = cy + 8.5f * k;
        p.setStrokeCap(Paint.Cap.ROUND);
        for (float[] w : m.wagon()) {
            int n = (int) w[3];
            if (n == 0) {
                continue;
            }
            float x = w[1], z = w[2], l = (float) Math.sqrt(x * x + z * z);
            if (l > Field.ROPE) {
                x *= Field.ROPE / l;
                z *= Field.ROPE / l;
            }
            p.setStrokeWidth(n >= 4 ? 8 : 5);
            p.setColor(n == 6 ? CORAL : n == 4 ? LIME : 0xCCF6F8EE);
            c.drawLine(bx, by, cx + x * k, cy + z * k, p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
        box(c, cx - 2.5f * k, cy - 11f * k, 5f * k, 22f * k, 3, 0xFFD9BE86);
        float y = cy + rad + 66;
        int[] col = {0xCCF6F8EE, LIME, CORAL};
        String[] t = {"1, 2, 3", m.fours() + (m.fours() == 1 ? " four" : " fours"), m.sixes() + (m.sixes() == 1 ? " six" : " sixes")};
        float x = cx - 262;
        for (int i = 0; i < 3; i++) {
            box(c, x, y - 14, 40, 10, 5, col[i]);
            text(c, t[i], x + 54, y, semi, 28, WILLOW);
            x += 184;
        }
        if (m.longest() > 0) {
            mid(c, "Longest six " + m.longest() + " m", cx, y + 46, med, 28, MUTED);
        }
        mid(c, "YOUR SHOTS", cx, cy - rad - 34, bold, 30, LIME);
    }

    // --------------------------------------------------------------- paused
    private void paused(Canvas c) {
        c.drawColor(0xB8061110);
        float w = 1000, h = 520, x = 960 - w / 2, y = 280;
        box(c, x, y, w, h, 36, PANEL_SOLID);
        boolean lost = !lostPlayer.isEmpty();
        text(c, lost ? lostPlayer + " DROPPED OUT" : "PAUSED", x + 64, y + 90, bold, 32, lost ? CORAL : LIME);
        text(c, lost ? "Waiting for the phone" : m.needed() + " needed off " + m.ballsLeft(), x + 64, y + 170, bold, 64, WILLOW);
        String[] l = lost ? new String[]{"Open Boundary Companion again and it will reconnect by itself.", "Check the phone is on the same Wi-Fi as this TV."}
                : new String[]{"If a ball was on its way, it will be bowled again.", "Tap Resume on your phone, or press OK here."};
        text(c, l[0], x + 64, y + 236, med, 30, MUTED);
        text(c, l[1], x + 64, y + 282, med, 30, MUTED);
        String f = focused();
        String first = !lost ? "RESUME" : m.players() == 2 ? "ONE PHONE" : "USE REMOTE";
        button(c, first, x + 64, y + 366, 400, true, !"lobby".equals(f));
        button(c, "MAIN MENU", x + 494, y + 366, 360, false, "lobby".equals(f));
    }
}
