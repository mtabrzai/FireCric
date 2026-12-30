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
                return m.phase() == Match.Phase.FINISHED && m.phaseTime() > 1f;
            }
        });
        settle(bot);
        look("6_end", "the result and every shot played");
        Check.done("look seed " + seed);
    }
}
