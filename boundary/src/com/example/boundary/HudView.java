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
import com.example.boundary.game.Match;
import com.example.boundary.game.Shot;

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
    private static final int START = 0, OVERS = 1, LEVEL = 2, RUN = 3, HELP = 4, HAND1 = 5, HAND2 = 6;

    private String[] items() {
        if (m.isPaused()) {
            return lostPlayer.isEmpty() ? new String[]{"resume", "lobby"}
                    : m.players() == 2 ? new String[]{"solo", "lobby"} : new String[]{"remote", "lobby"};
        }
        switch (m.phase()) {
            case LOBBY:
                return m.players() == 2 ? new String[]{"start", "overs", "level", "run", "assist", "hand0", "hand1"}
                        : new String[]{"start", "overs", "level", "run", "assist", "hand0"};
            case FINISHED:
                return new String[]{"again", "lobby"};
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
        if (ph == Match.Phase.LOBBY) {
            lobby(c);
        } else if (ph == Match.Phase.FINISHED) {
            finished(c);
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
        String who = m.bowlerName(over) + "  ·  " + m.styleName();
        float w = 56 + 6 * 54;
        y = 1080 - 48 - 120;
        box(c, x, y, w, 120, 24, PANEL);
        text(c, who, x + 28, y + 44, semi, fit(who, semi, 26, w - 56), WILLOW);
        y += 40;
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
        box(c, cx - 2.6f * k, cy - 11.5f * k, 5.2f * k, 23f * k, 2, 0xFFD9BE86);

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

    private void result(Canvas c, float t) {
        String v = m.lastSymbol();
        boolean four = v.equals("4"), six = v.equals("6"), out = v.equals("W");
        float in = ss(0f, 0.22f, t);
        if (four || six || out) {
            float slide = (1 - in) * 500;
            int band = out ? CORAL : LIME;
            float y = 566;
            path.reset();
            path.moveTo(-40 - slide, y);
            path.lineTo(1250 - slide, y);
            path.lineTo(1170 - slide, y + 230);
            path.lineTo(-40 - slide, y + 230);
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(alpha(band, 0.97f));
            c.drawPath(path, p);
            float size = out ? fit(m.headline(), bold, 180, 1000) : 210;
            text(c, m.headline(), 84 - slide, y + 182, bold, size, INK);
            box(c, 72 - slide, y + 246, Math.max(560, width(m.detail(), med, 34) + 64), 78, 22, PANEL_SOLID);
            text(c, m.detail(), 104 - slide, y + 297, med, 34, WILLOW);
            if (!m.kicker().isEmpty()) {
                String k = m.kicker();
                float w = width(k, bold, 30) + 48;
                box(c, 72 - slide, y - 74, w, 60, 18, PANEL_SOLID);
                text(c, k, 96 - slide, y - 34, bold, 30, band);
            }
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
        p.setShader(new LinearGradient(0, 560, 0, 1080, 0x00061614, 0xF2061614, Shader.TileMode.CLAMP));
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.FILL);
        c.drawRect(0, 560, 1920, 1080, p);
        p.setShader(null);
        text(c, "THE TARGET", 96, 742, bold, 34, alpha(LIME, in));
        text(c, String.valueOf(m.target()), 90, 926, bold, 200, alpha(WILLOW, in));
        float x = 90 + width(String.valueOf(m.target()), bold, 200) + 50;
        text(c, "to win from " + m.overs() * 6 + " balls", x, 846, bold, 54, alpha(WILLOW, in));
        text(c, m.maxWickets() + " wickets in hand  ·  " + title(Match.LEVELS[m.difficulty()]) + "  ·  " + (m.autoRun() ? "Auto run" : "Manual run")
                + (m.players() == 2 ? "  ·  Two players" : ""), x, 910, med, 34, alpha(MUTED, in));
    }

    private void overBreak(Canvas c) {
        float in = ss(0f, 0.25f, m.phaseTime());
        float w = 1100, h = 420, x = 960 - w / 2, y = 330 + (1 - in) * 40;
        box(c, x, y, w, h, 34, alpha(PANEL_SOLID, in));
        text(c, m.kicker(), x + 56, y + 78, bold, 30, alpha(LIME, in));
        text(c, m.headline(), x + 56, y + 160, bold, fit(m.headline(), bold, 66, w - 112), alpha(WILLOW, in));
        text(c, m.detail(), x + 56, y + 214, med, fit(m.detail(), med, 30, w - 112), alpha(MUTED, in));
        bars(c, x + 56, y + 390, w - 112, 130, in);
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

    // --------------------------------------------------------------- lobby
    private void lobby(Canvas c) {
        p.setShader(new LinearGradient(0, 0, 1180, 0, new int[]{0xFF061614, 0xFA061614, 0x00061614}, new float[]{0f, 0.74f, 1f}, Shader.TileMode.CLAMP));
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, 1180, 1080, p);
        p.setShader(null);
        float x = 72;
        text(c, "BOUNDARY", x - 4, 128, bold, 84, LIME);
        text(c, "Your phone is the bat. Chase the target.", x, 176, med, 30, MUTED);

        // pairing
        box(c, x, 208, 800, 190, 26, 0xF00C2723);
        text(c, "Open Boundary Companion on your phone and enter", x + 32, 254, med, 26, MUTED);
        p.setLetterSpacing(0.08f);
        text(c, code, x + 28, 352, bold, 96, WILLOW);
        p.setLetterSpacing(0f);
        if (!tvName.isEmpty()) {
            right(c, tvName, x + 768, 318, semi, fit(tvName, semi, 28, 250), WILLOW);
            right(c, address.isEmpty() ? "Not on Wi-Fi" : address, x + 768, 354, med, 24, address.isEmpty() ? AMBER : MUTED);
        }
        // players
        for (int i = 0; i < 2; i++) {
            float px = x + i * 408;
            String n = phones == null ? null : phones.phoneName(i);
            boolean on = n != null;
            box(c, px, 414, 392, 100, 22, on ? 0xFF14403A : 0xC80C2723);
            dot(c, px + 36, 464, 11, on ? LIME : 0xFF46605A);
            text(c, "PLAYER " + (i + 1), px + 64, 454, bold, 26, on ? WILLOW : MUTED);
            String sub = on ? n : i == 0 ? "Waiting for a phone" : "Optional second phone";
            text(c, sub, px + 64, 490, med, fit(sub, med, 26, 300), on ? LIME : MUTED);
        }
        // settings
        String[] it = items();
        String f = focused();
        String[] lab = {"Overs", "Level", "Running", "Timing help", m.players() == 2 ? "Player 1 bats" : "You bat", "Player 2 bats"};
        String[] val = {m.overs() + " overs", title(Match.LEVELS[m.difficulty()]), m.autoRun() ? "Auto" : "Manual", m.assist() ? "On" : "Off",
                m.leftHanded(0) ? "Left-handed" : "Right-handed", m.leftHanded(1) ? "Left-handed" : "Right-handed"};
        float y = 534;
        for (int i = 1; i < it.length; i++) {
            boolean on = it[i].equals(f);
            box(c, x, y, 800, 58, 18, on ? 0xFF1C4A43 : 0xB00C2723);
            if (on) {
                outline(c, x, y, 800, 58, 18, 4, WILLOW);
            }
            text(c, lab[i - 1], x + 32, y + 39, med, 28, on ? WILLOW : MUTED);
            String v = val[i - 1];
            float vw = width(v, bold, 28);
            right(c, v, x + 736, y + 39, bold, 28, on ? LIME : WILLOW);
            if (on) {
                chevron(c, x + 716 - vw, y + 29, -1);
                chevron(c, x + 762, y + 29, 1);
            }
            y += 66;
        }
        button(c, "START THE CHASE", x, 966, 520, true, "start".equals(f));
        boolean any = phones != null && phones.phoneName(0) != null;
        if (!any) {
            text(c, "No phone? Play with this remote.", x + 556, 1018, med, 26, MUTED);
        } else {
            String say = "The batter copies you. Try a swing.";
            float w = width(say, semi, 28) + 56;
            box(c, 1920 - 72 - w, 1080 - 48 - 64, w, 64, 32, PANEL);
            text(c, say, 1920 - 72 - w + 28, 1080 - 48 - 22, semi, 28, WILLOW);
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
        float in = ss(0f, 0.5f, m.phaseTime());
        c.drawColor(alpha(0xD6061614, in));
        boolean won = m.won();
        text(c, m.kicker(), 96, 150, bold, 32, won ? LIME : CORAL);
        text(c, m.headline(), 90, 300, bold, 160, WILLOW);
        text(c, m.detail(), 96, 362, med, 36, MUTED);

        text(c, m.runs() + "/" + m.wickets(), 96, 488, bold, 84, won ? LIME : WILLOW);
        float sx = 96 + width(m.runs() + "/" + m.wickets(), bold, 84) + 28;
        text(c, "from " + m.oversText() + " overs", sx, 456, med, 30, MUTED);
        text(c, "chasing " + m.target(), sx, 492, med, 30, MUTED);

        String[] l = {"FOURS", "SIXES", "LONGEST SIX", "RUN OUTS"};
        String[] v = {"" + m.fours(), "" + m.sixes(), m.longest() == 0 ? "–" : m.longest() + " m", "" + m.runOuts()};
        for (int i = 0; i < 4; i++) {
            float x = 96 + i * 232;
            box(c, x, 530, 216, 124, 22, PANEL_SOLID);
            text(c, l[i], x + 24, 574, semi, 24, MUTED);
            text(c, v[i], x + 24, 630, bold, 44, WILLOW);
        }
        // batting card: whoever has faced a ball
        float y = 714;
        int row = 0;
        for (Batter b : m.battingOrder()) {
            if (b.balls == 0 && !b.out && b != m.striker() && b != m.nonStriker() || row >= 4) {
                continue;
            }
            text(c, b.name, 96, y, semi, 30, b.out ? MUTED : WILLOW);
            text(c, b.out ? title(b.howOut) : "not out", 330, y, med, 26, MUTED);
            right(c, String.valueOf(b.runs), 640, y, bold, 32, WILLOW);
            text(c, "(" + b.balls + ")", 654, y, reg, 26, MUTED);
            row++;
            y += 48;
        }
        String f = focused();
        button(c, "PLAY AGAIN", 96, 946, 380, true, "again".equals(f));
        button(c, "MAIN MENU", 506, 946, 340, false, "lobby".equals(f));
        wagonWheel(c, 1440, 500, 330);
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
        String[] t = {"1, 2, 3", "Fours", "Sixes"};
        float x = cx - 250;
        for (int i = 0; i < 3; i++) {
            box(c, x, y - 14, 40, 10, 5, col[i]);
            text(c, t[i], x + 54, y, semi, 28, WILLOW);
            x += 190;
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
