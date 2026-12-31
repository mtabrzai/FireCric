import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.opengl.GLES20;
import android.os.SystemClock;

import com.example.boundary.HudView;
import com.example.boundary.game.Fielder;
import com.example.boundary.game.Match;
import com.example.boundary.scene.RemoteBat;
import com.example.boundary.scene.Scene;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Draws the real TV picture at the key moments of a match, checks what a machine can check
 * about it, and saves the frames for a person to look at. LookTest out_dir seed
 */
public class LookTest {
    static final int W = 1280, H = 720;
    static Scene scene;
    static HudView hud;
    static Match m;
    static double t;
    static String out;

    static BufferedImage frame(String name) throws Exception {
        scene.draw(t);
        GLES20.glFinish();
        BufferedImage i = Shots.grab(W, H, 1);
        if (name == null) {
            return i;
        }
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        hud.harnessDraw(new Canvas(b));
        BufferedImage o = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = o.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(i, 0, 0, 1920, 1080, null);
        g.drawImage(b.img, 0, 0, null);
        g.dispose();
        javax.imageio.ImageIO.write(o, "jpg", new File(out, "look_" + name + ".jpg"));
        return o;
    }

    /** {average brightness, contrast, how many different colours (of 4096)}. */
    static double[] stats(BufferedImage i) {
        double s = 0, q = 0;
        int n = 0;
        boolean[] seen = new boolean[4096];
        for (int y = 0; y < i.getHeight(); y += 3) {
            for (int x = 0; x < i.getWidth(); x += 3) {
                int c = i.getRGB(x, y), r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
                double l = 0.3 * r + 0.59 * g + 0.11 * b;
                s += l;
                q += l * l;
                n++;
                seen[(r >> 4) << 8 | (g >> 4) << 4 | b >> 4] = true;
            }
        }
        int k = 0;
        for (boolean v : seen) {
            k += v ? 1 : 0;
        }
        return new double[]{s / n, Math.sqrt(q / n - s / n * s / n), k};
    }

    static void look(String name, String what) throws Exception {
        BufferedImage i = frame(name);
        double[] s = stats(i);
        int err = GLES20.glGetError();
        Check.that("R1", what, err == 0 && s[0] > 28 && s[0] < 190 && s[1] > 22 && s[2] > 150, String.format("brightness %.0f, contrast %.0f, %d colours, GL error %d", s[0], s[1], (int) s[2], err));
    }

    /** Every fielder must have a dot on the map, exactly where he stands. */
    static void map(String when) {
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        hud.harnessDraw(new Canvas(b));
        float cx = 1920 - 72 - 158, cy = 48 + 158, k = 158f / 71f;
        int ok = 0;
        for (Fielder f : m.team()) {
            int x = Math.round(cx + f.x * k), y = Math.round(cy + f.z * k), best = 0;
            for (int dy = -4; dy <= 4; dy++) {
                for (int dx = -4; dx <= 4; dx++) {
                    int c = b.img.getRGB(x + dx, y + dy), r = c >> 16 & 255, g = c >> 8 & 255, l = c & 255;
                    // coral, amber or white dot, unlike the green of the ground
                    best += r > 200 && (g > 90 && l < 120 || g > 200 && l > 200) ? 1 : 0;
                }
            }
            ok += best >= 8 ? 1 : 0;
        }
        Check.that("R8", "field map, top right, shows every fielder where he stands (" + when + ")", ok >= 10, ok + " of 11 dots found (two may overlap)");
    }

    static void go(double seconds, Bot bot) {
        double end = t + seconds * 1000;
        while (t < end) {
            step(bot);
        }
    }

    static void step(Bot bot) {
        t += 1000 / 60.0;
        SystemClock.fixedNanos = (long) (t * 1e6);
        m.update(t);
        if (bot != null) {
            bot.tick(t);
        }
        for (Match.Ev e : m.drainEvents()) {
            scene.event(e);
        }
    }

    interface When {
        boolean now();
    }

    static boolean until(Bot bot, double max, When w) {
        double end = t + max * 1000;
        while (t < end) {
            step(bot);
            if (w.now()) {
                return true;
            }
        }
        return false;
    }

    static void settle(Bot bot) {
        for (int i = 0; i < 24; i++) {
            step(bot);
            scene.draw(t);
        }
    }

    /** Fixed camera behind the bat, as during play. */
    static final float[] MAIN = {0.62f, 1.92f, 14.35f, 0.10f, 0.42f, -2.0f, 34.5f};

    // ------------------------------------------------------------- where the ball will land
    static void marker(long seed) throws Exception {
        int[] right = new int[2], tried = new int[2];
        String far = "";
        for (int g = 0; g < 500 && (tried[0] < 6 || tried[1] < 2); g++) {
            m.toLobby();
            m.setLevels(false);
            m.setOvers(2);
            m.start();
            Bot idle = new Bot(m, seed + g, 20, 1, false, 0);
            idle.fixedPower = 0.1;
            until(idle, 20, new When() {
                @Override
                public boolean now() {
                    return m.phase() == Match.Phase.DELIVERY && m.approach() > 0.30f;
                }
            });
            int k = m.delivery().bounces ? 0 : 1;
            if (tried[k] >= (k == 0 ? 6 : 2)) {
                continue;
            }
            tried[k]++;
            for (int i = 0; i < 12; i++) {
                scene.draw(t);                               // lets the camera arrive
            }
            BufferedImage on = frame(k == 0 && tried[0] == 1 ? "7_marker" : k == 1 && tried[1] == 1 ? "7_marker_full" : null);
            on = frame(null);
            scene.marks = false;
            BufferedImage off = frame(null);
            scene.marks = true;
            int x0 = W, x1 = 0, y0 = H, y1 = 0, n = 0;
            for (int y = H * 42 / 100; y < H; y++) {             // below the crowd, where cameras flash
                for (int x = 0; x < W; x++) {
                    int p = on.getRGB(x, y), q = off.getRGB(x, y);
                    if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) > 40) {
                        x0 = Math.min(x0, x);
                        x1 = Math.max(x1, x);
                        y0 = Math.min(y0, y);
                        y1 = Math.max(y1, y);
                        n++;
                    }
                }
            }
            float[] want = m.delivery().bounces ? scene.onScreen(m.delivery().pitchX, 0.03f, m.delivery().pitchZ) : scene.onScreen(m.delivery().batX, m.delivery().batY, 8.15f);
            // the spot is inside the ring, though the bat or a leg may hide some of it
            boolean in = n > 60 && want[0] * W > x0 - 4 && want[0] * W < x1 + 4 && want[1] * H > y0 - 4 && want[1] * H < y1 + 4 && x1 - x0 < W / 3;
            right[k] += in ? 1 : 0;
            far += in ? "" : String.format(" %s %d points, %d-%d by %d-%d, should be round %.0f, %.0f;", m.delivery().length, n, x0, x1, y0, y1, want[0] * W, want[1] * H);
        }
        Check.that("R1", "a marker shows where the ball will land, and hangs in the air for a full toss", right[0] == tried[0] && tried[0] >= 6 && right[1] == tried[1] && tried[1] >= 1, right[0] + " of " + tried[0] + " bouncing, " + right[1] + " of " + tried[1] + " full" + far);
    }

    // ------------------------------------------------------------- a ground for every level
    static void levels() throws Exception {
        m.toLobby();
        m.setLevels(true);
        int n = com.example.boundary.game.Level.COUNT, fine = 0, longest = 0, kept = 0, errors = 0;
        BufferedImage[] f = new BufferedImage[n + 1];
        StringBuilder bad = new StringBuilder();
        for (int v = 1; v <= n; v++) {
            m.toLobby();
            m.loadLadder("333333333333:" + v);
            // as in the app: the next ground is fetched in the background while drawing goes on
            int frames = 0;
            do {
                step(null);
                scene.draw(t);
                Thread.sleep(5);
            } while (scene.arriving() && ++frames < 3000);
            longest = Math.max(longest, frames);
            m.start();
            go(1.2, null);
            scene.still = MAIN;
            f[v] = frame(null);
            frame("8_level" + (v < 10 ? "0" : "") + v);
            scene.still = null;
            double[] s = stats(f[v]);
            errors += GLES20.glGetError() == 0 ? 0 : 1;
            boolean ok = !scene.arriving() && s[0] > 28 && s[0] < 200 && s[1] > 22 && s[2] > 150;
            fine += ok ? 1 : 0;
            if (!ok) {
                bad.append(String.format(" level %d: %.0f/%.0f/%.0f", v, s[0], s[1], s[2]));
            }
            java.lang.reflect.Field l = Scene.class.getDeclaredField("local");
            l.setAccessible(true);
            kept = Math.max(kept, ((java.util.Map<?, ?>) l.get(scene)).size());
        }
        Check.that("R11", "every level is drawn at its own ground", fine == n && errors == 0, fine + " of " + n + ", GL errors " + errors + bad);
        double least = 999;
        String pair = "";
        for (int i = 1; i <= n; i++) {
            for (int j = 1; j < i; j++) {
                double d = 0;
                int c = 0;
                for (int y = 0; y < H * 0.40; y += 3) {
                    for (int x = 0; x < W; x += 3) {
                        int p = f[i].getRGB(x, y), q = f[j].getRGB(x, y);
                        d += Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255));
                        c += 3;
                    }
                }
                if (d / c < least) {
                    least = d / c;
                    pair = j + " and " + i;
                }
            }
        }
        Check.that("R11", "no two levels look the same", least > 9, String.format("most alike: %s, %.0f of 255 apart", pair, least));
        Check.that("R1", "the next ground loads in the background, and the last one is cleared away", longest < 3000 && kept <= 4, "at most " + kept + " large pictures held");

        // changing one's mind half way must not leave the wrong ground
        m.toLobby();
        m.loadLadder("333333333333:2");
        for (int i = 0; i < 25; i++) {
            step(null);
            scene.draw(t);
        }
        m.chooseLevel(9);
        int frames = 0;
        do {
            step(null);
            scene.draw(t);
            Thread.sleep(5);
        } while (scene.arriving() && ++frames < 3000);
        java.lang.reflect.Field k = Scene.class.getDeclaredField("look"), num = Class.forName("com.example.boundary.scene.Look").getDeclaredField("number");
        k.setAccessible(true);
        num.setAccessible(true);
        Check.that("R11", "flicking quickly through the levels ends at the right ground", num.get(k.get(scene)).equals(9) && GLES20.glGetError() == 0, "level " + num.get(k.get(scene)));
        // and back to a quick match, in the big stadium
        m.setLevels(false);
        frames = 0;
        do {
            step(null);
            scene.draw(t);
            Thread.sleep(5);
        } while (scene.arriving() && ++frames < 3000);
        Check.that("R1", "a quick match is played in the big stadium", num.get(k.get(scene)).equals(0), "");
    }

    public static void main(String[] a) throws Exception {
        out = a[0];
        long seed = Long.parseLong(a[1]);
        System.out.println("LookTest seed " + seed);
        GLES20.harnessInit(16, 16);
        Shots.target(W, H);
        m = new Match(new Random(seed));
        final RemoteBat rb = new RemoteBat();
        AssetManager am = new AssetManager(new File("boundary/assets"));
        scene = new Scene(am, m, rb);
        scene.init();
        scene.resize(W, H);
        hud = new HudView(new Context(am), m);
        hud.setPairing("482 615", "Living Room TV");
        hud.setAddress("192.168.1.20");
        hud.setPhones(new HudView.Phones() {
            @Override
            public String phoneName(int slot) {
                return slot == 0 ? "Galaxy S24" : null;
            }
        });
        hud.setLoading(false);
        hud.harnessLayout(1920, 1080);
        m.setRoster(true, false);
        SwingSim body = new SwingSim(seed);

        // ---- the batter copies the phone: hold the bat in different positions and compare
        double[][] ways = {{0, 0}, {-85, 0}, {85, 0}, {0, 60}};
        BufferedImage[] f = new BufferedImage[ways.length];
        for (int w = 0; w < ways.length; w++) {
            body.plan(1e6, ways[w][0], ways[w][1], Math.abs(ways[w][0]) > 70, 12);
            double[] q = w == 0 ? body.bat(0) : body.bat(1e6);
            for (int i = 0; i < 40; i++) {
                step(null);
                m.batPose(0, t, (float) q[0], (float) q[1], (float) q[2], (float) q[3], 0, 0, 0);
                if (i > 10) {
                    scene.draw(t);
                }
            }
            f[w] = frame(null);
            frame("0_pose" + w);
        }
        int least = Integer.MAX_VALUE;
        for (int i = 0; i < f.length; i++) {
            for (int j = 0; j < i; j++) {
                int d = 0;
                for (int y = 0; y < H; y += 2) {
                    for (int x = W * 40 / 100; x < W * 80 / 100; x += 2) {
                        int p = f[i].getRGB(x, y), q = f[j].getRGB(x, y);
                        d += Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p >> 16 & 255) - (q >> 16 & 255)) > 60 ? 1 : 0;
                    }
                }
                least = Math.min(least, d);
            }
        }
        Check.that("R3", "the batter on screen takes a visibly different pose for each way the phone is held", least > 900, "smallest difference " + least + " points");

        look("1_lobby", "menu with the batter in front of the ground");
        final Bot bot = new Bot(m, seed, 20, 1, false, 0);
        bot.eye = new Bot.Eye() {
            @Override
            public void swing(float az, float el, boolean cross) {
                rb.swing(az, el, cross);
            }
        };
        m.setRoster(false, false);
        m.setOvers(5);
        m.start();
        go(2, bot);
        settle(bot);
        look("2_target", "the target, over the stadium");
        until(bot, 20, new When() {
            @Override
            public boolean now() {
                return m.phase() == Match.Phase.DELIVERY && m.approach() > 0.25f;
            }
        });
        settle(bot);
        look("3_ball", "the ball on its way");
        map("as the ball is bowled");
        until(bot, 20, new When() {
            @Override
            public boolean now() {
                return m.phase() == Match.Phase.INPLAY && m.sinceHit() > 0.35f;
            }
        });
        settle(bot);
        look("4_hit", "following the shot");
        map("while they field");
        String[] want = {"4", "6", "W"};
        String[] say = {"a four", "a six", "a wicket"};
        for (int i = 0; i < 3; i++) {
            final String v = want[i];
            boolean ok = until(bot, 900, new When() {
                @Override
                public boolean now() {
                    if (m.phase() == Match.Phase.FINISHED) {
                        m.start();
                    }
                    return m.phase() == Match.Phase.DEAD && m.lastSymbol().equals(v) && m.phaseTime() > 0.5f;
                }
            });
            if (ok) {
                settle(bot);
                look("5_" + v, say[i]);
            }
        }
        until(bot, 2000, new When() {
            @Override
            public boolean now() {
                return m.resultTime() > 1f;
            }
        });
        settle(bot);
        look("6_end", "the result and every shot played");
        marker(seed);
        levels();
        Check.done("look seed " + seed);
    }
}
