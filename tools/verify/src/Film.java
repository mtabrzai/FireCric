import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.opengl.GLES20;
import android.os.SystemClock;

import com.example.boundary.HudView;
import com.example.boundary.PhoneLink;
import com.example.boundary.game.Match;
import com.example.boundary.game.Place;
import com.example.boundary.game.Swing;
import com.example.boundary.scene.RemoteBat;
import com.example.boundary.scene.Scene;
import com.example.boundaryremote.BatTracker;
import com.example.boundaryremote.Brain;
import com.example.boundaryremote.PhoneUiView;
import com.example.boundaryremote.Protocol;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * A preview film: the TV picture beside the phone that is making it happen. The simulated
 * person's sensor readings go through the phone app's tracker into the TV app's match and
 * scene; nothing is drawn by hand. Shots without action are left out.
 *
 *   Film scan first last [skip]               what happens in each seed, and how long it lasts
 *   Film shoot seed balls events [skip]       raw 1620x720 RGB frames on standard output, 30 a second
 *   Film levels events                        level 1 from the menu to its stars, then a ball on every other
 *   Film places events                        choosing stadium, time and pitch, then a ball at eight of them
 *
 * balls: stop after so many, 0 = play to the end. skip: balls to leave out, such as 3,4.
 */
public class Film {
    static final int W = 1280, H = 720, P = 340;
    Match m;
    PhoneLink link;
    Person person;
    Brain brain;
    RemoteBat remote = new RemoteBat();
    double t = 1000;
    int k;
    final float[] pose = {1, 0, 0, 0};

    Film(long seed) {
        m = new Match(new Random(seed));
        link = new PhoneLink(m);
        m.setRoster(true, false);
        m.setOvers(2);
        m.setDifficulty(0);
        m.setAutoRun(false);
        final BatTracker[] tr = new BatTracker[1];
        brain = Phones.fresh(true);
        brain.onWelcome("Living Room TV", 1);
        tr[0] = new BatTracker(new BatTracker.Out() {
            @Override
            public void pose(double at, float[] q, float ax, float ay, float az) {
                m.batPose(0, at, q[0], q[1], q[2], q[3], ax, ay, az);
                System.arraycopy(q, 0, pose, 0, 4);
            }

            @Override
            public void swing(double at, float speed, float vx, float vy, float vz, float dx, float dy, float dz, boolean lift) {
                Swing s = new Swing();
                s.timeMs = at;
                s.speed = speed;
                s.vx = vx;
                s.vy = vy;
                s.vz = vz;
                s.dx = dx;
                s.dy = dy;
                s.dz = dz;
                s.lift = lift;
                m.swing(0, s);
            }

            @Override
            public void settling(float q) {
            }
        });
        person = new Person(m, 0, seed, brain, new Person.Phone() {
            @Override
            public void gyro(double at, double[] w) {
                tr[0].gyro(at, (float) w[0], (float) w[1], (float) w[2]);
            }

            @Override
            public void turned(double at, double[] q) {
                tr[0].orientation(at, (float) q[0], (float) q[1], (float) q[2], (float) q[3]);
            }

            @Override
            public void compass(double at, double[] q) {
                tr[0].magnetic((float) q[0], (float) q[1], (float) q[2], (float) q[3]);
            }
        }) {
            @Override
            double now() {
                return t;
            }

            @Override
            void touch(String act) {
                if (act.equals("run")) {
                    m.callRun();
                }
            }
        };
        person.sigma = 14;
        person.greed = 0.8f;
        double[] a = person.body.aiming();
        tr[0].orientation(t, (float) a[0], (float) a[1], (float) a[2], (float) a[3]);
        tr[0].aim();
        Phones.aimed(brain);
        SwingSim s = new SwingSim(4);
        for (int i = 100; i < 2500; i += 10) {
            double[] q = s.gameRotation(i), g = s.gyro(i);
            brain.bat().gyro(i, (float) g[0], (float) g[1], (float) g[2]);
            brain.bat().orientation(i, (float) q[0], (float) q[1], (float) q[2], (float) q[3]);
        }
    }

    /** One sixtieth of a second. */
    List<Match.Ev> step() {
        double end = t + 1000 / 60.0;
        while (t + 5 <= end) {
            t += 5;
            person.sample(t, k++, t);
        }
        t = end;
        m.update(t);
        return m.drainEvents();
    }

    private double practice = 2400;
    private boolean started, waits;

    /** A practice swing in the menu, then the match. */
    List<Match.Ev> advance() {
        if (!started && practice > 0 && t > practice) {
            person.body.plan(t + 900, -60, 12, false, 12);
            practice = -1;
        }
        if (!started && t > 5600 && !waits) {
            m.start();
            started = true;
        }
        return step();
    }

    /** Waiting about, which the film leaves out; skip names balls to leave out, as ",3,4,". */
    boolean dull(String skip) {
        Match.Phase p = m.phase();
        if (!started) {
            return t < 2300 || t > 4900;
        }
        float at = m.phaseTime();
        boolean before = p == Match.Phase.READY || p == Match.Phase.RUNUP || p == Match.Phase.DELIVERY;
        return p == Match.Phase.READY && at > 0.4f || p == Match.Phase.RUNUP && m.releaseClock() < -1.2f || p == Match.Phase.DEAD && at > 2.3f
                || p == Match.Phase.INTRO && at > 2.2f || p == Match.Phase.BREAK || skip.contains("," + (before ? m.balls() + 1 : m.balls()) + ",");
    }

    static String script(long seed, String skip) {
        Film f = new Film(seed);
        int guard = 0;
        double film = 0;
        StringBuilder b = new StringBuilder();
        while (f.m.phase() != Match.Phase.FINISHED && guard++ < 60000) {
            int n = f.m.log().size();
            film += f.dull(skip) ? 0 : 1 / 60.0;
            f.advance();
            if (f.m.log().size() > n && f.m.shot() != null) {
                b.append(String.format("%s (%s %.0f) ", f.m.lastSymbol(), f.m.lastSymbol().equals("W") ? f.m.headline() : f.m.shot().name, f.m.shot().dirDeg));
            }
        }
        return b + " " + f.m.headline() + String.format(", %.0f s", film + 3);
    }

    // ------------------------------------------------------------- the phone, as the camera behind the player sees it
    static double[] turn(float[] q, double x, double y, double z) {
        double w = q[0], a = q[1], b = q[2], c = q[3];
        double tx = 2 * (b * z - c * y), ty = 2 * (c * x - a * z), tz = 2 * (a * y - b * x);
        return new double[]{x + w * tx + b * tz - c * ty, y + w * ty + c * tx - a * tz, z + w * tz + a * ty - b * tx};
    }

    void phone(Graphics2D g, int cx, int cy, double scale) {
        double hw = 0.44, len = 2.0, d = 0.075;                 // a phone, held at its bottom edge
        double[][] c = new double[8][];
        for (int i = 0; i < 8; i++) {
            double[] v = turn(pose, (i & 1) == 0 ? -hw : hw, (i & 2) == 0 ? 0.25 : 0.25 - len, (i & 4) == 0 ? -d : d);
            double z = 6.5 + v[2] * -0.9 + 0.0;                    // towards the TV is away from us
            c[i] = new double[]{cx + v[0] * scale * 6 / z, cy - (v[1] + 0.12 * v[2] * -1) * scale * 6 / z, z};
        }
        int[][] faces = {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}};
        final double[] depth = new double[6];
        List<Integer> order = new ArrayList<Integer>();
        for (int i = 0; i < 6; i++) {
            for (int j : faces[i]) {
                depth[i] += c[j][2] / 4;
            }
            order.add(i);
        }
        Collections.sort(order, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return Double.compare(depth[b], depth[a]);
            }
        });
        for (int i : order) {
            Polygon p = new Polygon();
            for (int j : faces[i]) {
                p.addPoint((int) Math.round(c[j][0] * 8), (int) Math.round(c[j][1] * 8));
            }
            Graphics2D h = (Graphics2D) g.create();
            h.scale(0.125, 0.125);
            h.setColor(i == 1 ? new Color(0x2A3A44) : i == 0 ? new Color(0x1C7A46) : new Color(0x0B1418));
            h.fill(p);
            h.setStroke(new BasicStroke(18, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            h.setColor(new Color(i < 2 ? 0xF6F8EE : 0x5A6A70));
            h.draw(p);
            h.dispose();
        }
        // a hand round the bottom edge
        g.setColor(new Color(0xB07A55));
        double[] hand = turn(pose, 0, 0.12, 0);
        double hz = 6.5 - 0.9 * hand[2];
        double hx = cx + hand[0] * scale * 6 / hz, hy = cy - (hand[1] - 0.12 * hand[2]) * scale * 6 / hz;
        g.fill(new RoundRectangle2D.Double(hx - scale * 0.58, hy - scale * 0.26, scale * 1.16, scale * 0.52, scale * 0.5, scale * 0.5));
    }

    static Font font(String n, float size) throws Exception {
        return Font.createFont(Font.TRUETYPE_FONT, new File("boundary/assets/fonts/Inter-" + n + ".ttf")).deriveFont(size);
    }

    /** Which stretch of a match to show; null shows it all. */
    interface Cut {
        /** -1 = not yet, 0 = leave out, 1 = show, 2 = that was the end. */
        int show(Film f);
    }

    static OutputStream out;
    static PrintWriter ev;
    static double film;
    static int ss = Integer.getInteger("ss", 1);

    static void open(String eventsFile) throws Exception {
        GLES20.harnessInit(16, 16);
        Shots.target(W * ss, H * ss);
        out = new BufferedOutputStream(System.out, 1 << 20);
        ev = new PrintWriter(eventsFile);
        film = 0;
    }

    static void close() throws Exception {
        out.flush();
        ev.printf(java.util.Locale.US, "%.3f 0 0%n", film);
        ev.close();
    }

    void shoot(int balls, String skip, Cut cut, String caption) throws Exception {
        AssetManager am = new AssetManager(new File("boundary/assets"));
        Scene scene = new Scene(am, m, remote);
        scene.init();
        scene.resize(W * ss, H * ss);
        HudView hud = new HudView(new Context(am), m);
        hud.setPairing("482 615", "Living Room TV");
        hud.setAddress("192.168.1.20");
        hud.setPhones(new HudView.Phones() {
            @Override
            public String phoneName(int slot) {
                return slot == 0 ? "Galaxy S24" : null;
            }
        });
        hud.setLoading(false);
        hud.harnessLayout(W, H);
        PhoneUiView ui = new PhoneUiView(new Context(new AssetManager(new File("boundary-remote/assets"))), brain);
        int uw = 170, uh = 368;
        ui.harnessLayout(uw * 2, uh * 2);
        Font big = font("Bold", 20), small = font("Medium", 15);
        int here = -1;
        byte[] raw = new byte[(W + P) * H * 3];
        int i = 0, tail = 0;
        while (true) {
            Match.Phase p = m.phase();
            int say = cut == null ? 1 : cut.show(this);
            if (say == 2) {
                return;
            }
            Place at = m.place();
            if (at.home.venue * 10 + at.light != here) {
                here = at.home.venue * 10 + at.light;
                ev.printf(java.util.Locale.US, "%.3f 100 %d%n", film, here);
            }
            scene.settle();
            boolean dull = say < 1 || cut == null && dull(skip);
            List<Match.Ev> es = advance();
            for (Match.Ev e : es) {
                scene.event(e);
            }
            i++;
            if (dull) {
                if (i % 8 == 0 && say >= 0) {
                    scene.draw(t);
                }
                continue;
            }
            for (Match.Ev e : es) {
                ev.printf(java.util.Locale.US, "%.3f %d %.3f%n", film, e.type, e.value);
            }
            film += 1 / 60.0;
            if (i % 2 != 0) {
                continue;
            }
            scene.draw(t);
            SystemClock.fixedNanos = (long) (t * 1e6);
            brain.onState(Protocol.parseState(Protocol.parse(link.state(0, true))));
            BufferedImage s = Shots.grab(W * ss, H * ss, ss);
            Bitmap hb = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888), pb = Bitmap.createBitmap(uw * 2, uh * 2, Bitmap.Config.ARGB_8888);
            hud.harnessDraw(new Canvas(hb));
            ui.harnessDraw(new Canvas(pb));
            BufferedImage f = new BufferedImage(W + P, H, BufferedImage.TYPE_3BYTE_BGR);
            Graphics2D g = f.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(s, 0, 0, null);
            g.drawImage(hb.img, 0, 0, null);
            if (caption != null) {
                g.setFont(big.deriveFont(18f));
                int wide = Math.max(300, g.getFontMetrics().stringWidth(caption) + 48), mid = 767;
                g.setColor(new Color(0xD7FF67));
                g.fillRoundRect(mid - wide / 2, 32, wide, 50, 50, 50);      // in the gap between the score and the field map
                g.setColor(new Color(0x061614));
                g.drawString(caption, mid - g.getFontMetrics().stringWidth(caption) / 2, 63);
            }
            g.setColor(new Color(0x0C2723));
            g.fillRect(W, 0, P, H);
            g.setFont(big);
            g.setColor(new Color(0xD7FF67));
            g.drawString("The phone in your hand", W + 24, 38);
            phone(g, W + P / 2, 150, 84);
            g.setFont(small);
            g.setColor(new Color(0xB9C8C1));
            g.drawString("Its screen", W + 24, 338);
            g.drawImage(pb.img, W + (P - uw) / 2, 344, uw, uh, null);
            g.dispose();
            byte[] d = ((java.awt.image.DataBufferByte) f.getRaster().getDataBuffer()).getData();
            for (int o = 0; o < d.length; o += 3) {
                raw[o] = d[o + 2];
                raw[o + 1] = d[o + 1];
                raw[o + 2] = d[o];
            }
            out.write(raw);
            if (cut == null && p == Match.Phase.FINISHED && ++tail > 200 || balls > 0 && m.balls() >= balls && p == Match.Phase.DEAD && ++tail > 66) {
                break;
            }
        }
    }

    // ------------------------------------------------------------- the levels
    static Film level(int n, long seed) {
        Film f = new Film(seed);
        StringBuilder won = new StringBuilder();
        for (int i = 1; i <= com.example.boundary.game.Level.COUNT; i++) {
            won.append(i < n ? "23123231232".charAt(i - 1) : '0');
        }
        f.m.loadLadder(won + ":" + n);
        f.m.setLevels(true);
        return f;
    }

    /** Runs a match without drawing: {balls, runs, wickets, first ball's runs, won}. */
    static int[] outcome(int n, long seed) {
        Film f = level(n, seed);
        int guard = 0, first = -1;
        while (f.m.phase() != Match.Phase.FINISHED && guard++ < 90000) {
            f.advance();
            if (first < 0 && f.m.log().size() == 1) {
                first = f.m.log().get(0).equals("W") ? -9 : Integer.parseInt(f.m.log().get(0));
            }
        }
        return new int[]{f.m.balls(), f.m.runs(), f.m.wickets(), first, f.m.won() ? 1 : 0, f.m.starsWon()};
    }

    static void levels(String events) throws Exception {
        open(events);
        // level 1: a quick win with all three stars
        long seed = 1;
        for (; ; seed++) {
            int[] o = outcome(1, seed);
            if (o[4] == 1 && o[5] == 3 && o[0] == 3) {
                break;
            }
        }
        System.err.println("level 1 seed " + seed);
        level(1, seed).shoot(0, ",,", new Cut() {
            @Override
            public int show(Film f) {
                Match.Phase p = f.m.phase();
                float at = f.m.phaseTime();
                if (p == Match.Phase.FINISHED) {
                    return f.m.resultTime() > 4.2f ? 2 : 1;
                }
                return f.started && p == Match.Phase.INTRO ? at < 3f ? 1 : 0 : f.dull(",,") ? 0 : 1;
            }
        }, null);
        // one good ball on each of the others
        for (int n = 2; n <= com.example.boundary.game.Level.COUNT; n++) {
            final boolean last = n == com.example.boundary.game.Level.COUNT, name = n == 2;
            int want = new int[]{0, 0, 4, 6, 4, 6, 4, 2, 6, 4, 6, 4}[n - 1];
            seed = 100 * n;
            int[] o;
            for (; ; seed++) {
                o = outcome(n, seed);
                if (last ? o[4] == 1 && o[0] <= 28 : o[3] == want) {
                    break;
                }
            }
            System.err.println("level " + n + " seed " + seed);
            final int end = o[0];
            level(n, seed).shoot(0, ",,", new Cut() {
                @Override
                public int show(Film f) {
                    Match.Phase p = f.m.phase();
                    float at = f.m.phaseTime();
                    if (!f.started) {
                        return -1;
                    }
                    if (last) {                                  // the winning ball, and the party
                        if (p == Match.Phase.FINISHED) {
                            return f.m.resultTime() > 3.6f ? 2 : 1;
                        }
                        return f.m.balls() < end - (p == Match.Phase.INPLAY || p == Match.Phase.DEAD ? 0 : 1) ? -1 : f.dull(",,") ? 0 : 1;
                    }
                    if (name && p == Match.Phase.INTRO) {
                        return at < 2.6f ? 1 : 0;
                    }
                    if (p == Match.Phase.INTRO || p == Match.Phase.READY || p == Match.Phase.RUNUP && f.m.releaseClock() < -0.7f) {
                        return p == Match.Phase.RUNUP ? 0 : -1;
                    }
                    return p == Match.Phase.DEAD && at > 1.0f ? 2 : 1;
                }
            }, "LEVEL " + n + "  ·  " + com.example.boundary.game.Level.get(n).ground);
        }
        close();
    }

    // ------------------------------------------------------------- the choices
    static Film place(int ground, int light, int pitch, long seed) {
        Film f = new Film(seed);
        f.m.setLevels(false);
        f.m.setOvers(5);
        f.m.setDifficulty(1);
        f.m.setGround(ground);
        f.m.setLight(light);
        f.m.setPitch(pitch);
        return f;
    }

    static void places(String events) throws Exception {
        open(events);
        // the menu: one change after another, as if tapped on the phone
        final int[][] tap = {{1200, 5, 2, 0}, {2500, 5, 3, 0}, {3800, 5, 0, 0}, {5100, 8, 0, 0}, {6400, 8, 1, 0}, {7700, 8, 1, 2}, {8800, 8, 1, 1}, {10100, 1, 1, 1}, {11400, 1, 3, 1}, {12700, 12, 3, 1}, {14000, 12, 3, 3}};
        Film menu = place(10, 2, 0, 4);
        menu.practice = -1;
        menu.waits = true;
        menu.shoot(0, ",,", new Cut() {
            @Override
            public int show(Film f) {
                double at = f.t - 1000;
                for (int[] s : tap) {
                    if (at >= s[0]) {
                        f.m.setGround(s[1]);
                        f.m.setLight(s[2]);
                        f.m.setPitch(s[3]);
                    }
                }
                return at > 15400 ? 2 : 1;
            }
        }, null);
        // a ball at each of these: ground, light, pitch, runs
        int[][] go = {{1, 3, 1, 4}, {5, 2, 2, 6}, {8, 0, 0, 4}, {7, 3, 3, 6}, {4, 1, 2, 4}, {10, 0, 1, 6}, {6, 3, 3, 4}, {12, 3, 2, 6}};
        for (int[] q : go) {
            long seed = 100;
            for (; ; seed++) {
                Film f = place(q[0], q[1], q[2], seed);
                int guard = 0;
                while (f.m.log().isEmpty() && guard++ < 90000) {
                    f.advance();
                }
                if (f.m.log().get(0).equals(String.valueOf(q[3])) && !f.m.shot().edge) {
                    break;
                }
            }
            System.err.println("ground " + q[0] + " seed " + seed);
            place(q[0], q[1], q[2], seed).shoot(0, ",,", new Cut() {
                @Override
                public int show(Film f) {
                    Match.Phase p = f.m.phase();
                    if (!f.started || p == Match.Phase.INTRO || p == Match.Phase.READY) {
                        return -1;
                    }
                    return p == Match.Phase.RUNUP && f.m.releaseClock() < -0.8f ? 0 : p == Match.Phase.DEAD && f.m.phaseTime() > 1.4f ? 2 : 1;
                }
            }, com.example.boundary.game.Level.get(q[0]).ground + "  ·  " + Place.LIGHT[q[1]] + "  ·  " + com.example.boundary.game.Level.PITCH[q[2]]);
        }
        close();
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("places")) {
            places(a[1]);
            System.exit(0);
        }
        if (a[0].equals("scan")) {
            for (long s = Long.parseLong(a[1]); s <= Long.parseLong(a[2]); s++) {
                System.out.println(s + ": " + script(s, "," + (a.length > 3 ? a[3] : "") + ","));
            }
            System.exit(0);
        }
        if (a[0].equals("levels")) {
            levels(a[1]);
            System.exit(0);
        }
        open(a[3]);
        new Film(Long.parseLong(a[1])).shoot(Integer.parseInt(a[2]), "," + (a.length > 4 ? a[4] : "") + ",", null, null);
        close();
        System.exit(0);
    }
}
