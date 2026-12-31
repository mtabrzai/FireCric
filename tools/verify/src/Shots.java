import android.content.res.AssetManager;
import android.opengl.GLES20;
import android.os.SystemClock;

import com.example.boundary.game.Match;
import com.example.boundary.scene.RemoteBat;
import com.example.boundary.scene.Scene;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/** Renders frames of a simulated match with the real scene code: Shots out_dir seed w h t1 t2 ... */
public class Shots {
    static int fbo, tex;

    static void target(int w, int h) {
        int[] t = new int[1];
        GLES20.glGenFramebuffers(1, t, 0);
        fbo = t[0];
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
        GLES20.glGenTextures(1, t, 0);
        tex = t[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0);
        GLES20.glGenRenderbuffers(1, t, 0);
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, t[0]);
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, 0x88F0, w, h); // depth24 stencil8
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, t[0]);
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_STENCIL_ATTACHMENT, GLES20.GL_RENDERBUFFER, t[0]);
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            throw new RuntimeException("fbo");
        }
    }

    /** Reads the frame back at half size (2x supersampling). */
    static BufferedImage grab(int w, int h, int down) {
        ByteBuffer b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b);
        byte[] d = new byte[w * h * 4];
        b.get(d);
        int W = w / down, H = h / down;
        BufferedImage i = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        int[] row = new int[W];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int r = 0, g = 0, l = 0;
                for (int j = 0; j < down; j++) {
                    for (int k = 0; k < down; k++) {
                        int o = ((h - 1 - (y * down + j)) * w + x * down + k) * 4;
                        r += d[o] & 255;
                        g += d[o + 1] & 255;
                        l += d[o + 2] & 255;
                    }
                }
                int n = down * down;
                row[x] = r / n << 16 | g / n << 8 | l / n;
            }
            i.setRGB(0, y, W, 1, row, 0, W);
        }
        return i;
    }

    /** Plays the level given as -Dladder=321000000000:4 (stars so far, and the level), or a quick match at -Dplace=ground:light:pitch. */
    static void level(Match m) {
        String at = System.getProperty("place");
        if (at != null) {
            String[] q = at.split(":");
            m.setGround(Integer.parseInt(q[0]));
            m.setLight(Integer.parseInt(q[1]));
            m.setPitch(Integer.parseInt(q[2]));
        }
        String s = System.getProperty("ladder");
        if (s != null) {
            m.loadLadder(s);
            m.setLevels(true);
        }
    }

    static Bot bot(Match m, long seed) {
        if (seed >= 1000) {                 // manual running
            m.setAutoRun(false);
        }
        if (seed % 10 == 9) {
            m.setLeftHanded(0, true);
        }
        return new Bot(m, seed, 25, seed % 2 == 0 ? 0.5 : 1, seed >= 1000, 0.6f);
    }

    /** Prints when things happen, so frames can be picked. */
    static void timeline(long seed, double until) {
        Match m = new Match(new Random(seed));
        Bot bot = bot(m, seed);
        double t = 0;
        boolean lobby = true;
        while (t < until) {
            t += 1000 / 60.0;
            if (lobby && t > 1000) {
                m.start();
                lobby = false;
            }
            Match.Phase b = m.phase();
            m.update(t);
            bot.tick(t);
            for (Match.Ev e : m.drainEvents()) {
                if (e.type == Match.EV_FOUR || e.type == Match.EV_SIX || e.type == Match.EV_WICKET || e.type == Match.EV_BAT || e.type == Match.EV_EDGE || e.type == Match.EV_DROP) {
                    System.out.printf("%d %.2f %s %s dir %.0f loft %.0f%n", seed, t / 1000, e.type == Match.EV_FOUR ? "FOUR" : e.type == Match.EV_SIX ? "SIX" : e.type == Match.EV_WICKET ? "WICKET " + m.headline()
                            : e.type == Match.EV_DROP ? "DROP" : "hit", m.shot() == null ? "" : m.shot().name, m.shot() == null ? 0 : m.shot().dirDeg, m.shot() == null ? 0 : m.shot().loftDeg);
                }
            }
        }
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("timeline")) {
            for (int i = 2; i < a.length; i++) {
                timeline(Long.parseLong(a[i]), Double.parseDouble(a[1]) * 1000);
            }
            return;
        }
        String out = a[0];
        long seed = Long.parseLong(a[1]);
        int w = Integer.parseInt(a[2]), h = Integer.parseInt(a[3]);
        if (!GLES20.harnessInit(16, 16)) {
            throw new RuntimeException("no GL");
        }
        int ss = Integer.getInteger("ss", 2);
        target(w * ss, h * ss);
        Match m = new Match(new Random(seed));
        RemoteBat rb = new RemoteBat();
        Scene s = new Scene(new AssetManager(new File("boundary/assets")), m, rb);
        long t0 = System.nanoTime();
        s.init();
        System.out.println("init " + (System.nanoTime() - t0) / 1000000 + " ms, GL error " + GLES20.glGetError());
        s.resize(w * ss, h * ss);
        Bot bot = bot(m, seed);
        final RemoteBat rbf = rb;
        bot.eye = new Bot.Eye() {
            @Override
            public void swing(float az, float el, boolean cross) {
                rbf.swing(az, el, cross);
            }
        };
        double t = 0;
        int k = 4;
        double fps = 60;
        boolean lobby = true;
        while (k < a.length) {
            double want = Double.parseDouble(a[k]) * 1000;
            while (t < want) {
                t += 1000 / fps;
                SystemClock.fixedNanos = (long) (t * 1e6);
                if (lobby && t > 1000) {
                    m.start();
                    lobby = false;
                }
                m.update(t);
                bot.tick(t);
                for (Match.Ev e : m.drainEvents()) {
                    s.event(e);
                }
                if (want - t < 1200 || (int) (t / 16.67) % 6 == 0) {
                    if (want - t < 500) {
                        s.draw(t);
                    }
                }
            }
            long q = System.nanoTime();
            s.draw(t);
            GLES20.glFinish();
            BufferedImage i = grab(w * ss, h * ss, ss);
            System.out.println(a[k] + "s " + m.phase() + " " + m.headline() + "  draw " + (System.nanoTime() - q) / 1000000 + " ms err " + GLES20.glGetError());
            javax.imageio.ImageIO.write(i, "png", new File(out, "shot_" + a[k] + ".png"));
            k++;
        }
    }
}
