import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.opengl.GLES20;
import android.os.SystemClock;

import com.example.boundary.HudView;
import com.example.boundary.game.Match;
import com.example.boundary.scene.RemoteBat;
import com.example.boundary.scene.Scene;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/** Full TV frames, scene plus HUD: Screens out_dir seed [name=time ...] (time "lobby", or seconds). */
public class Screens {
    public static void main(String[] a) throws Exception {
        GLES20.harnessInit(16, 16);
        int W = 1920, H = 1080, SS = Integer.getInteger("ss", 1);
        Shots.target(W * SS, H * SS);
        long seed = Long.parseLong(a[1]);
        Match m = new Match(new Random(seed));
        Shots.level(m);
        final RemoteBat rb = new RemoteBat();
        AssetManager am = new AssetManager(new File("boundary/assets"));
        Scene s = new Scene(am, m, rb);
        s.init();
        s.resize(W * SS, H * SS);
        final boolean two = Boolean.getBoolean("two"), nophone = Boolean.getBoolean("nophone");
        HudView hud = new HudView(new Context(am), m);
        hud.setPairing("482 615", "Living Room TV");
        hud.setAddress("192.168.1.20");
        hud.setPhones(new HudView.Phones() {
            @Override
            public String phoneName(int slot) {
                return nophone ? null : slot == 0 ? "Galaxy S24" : two ? "Pixel 9" : null;
            }
        });
        hud.setLoading(false);
        hud.setFlatView(Boolean.getBoolean("flat"));
        hud.harnessLayout(W, H);
        if (two) {
            m.setRoster(true, true);
        }
        if (Integer.getInteger("overs", 0) > 0) {
            m.setOvers(Integer.getInteger("overs"));
        }
        if (nophone) {
            hud.setRemoteAim(true, 40, true);
        }
        Bot bot = Shots.bot(m, seed);
        bot.eye = new Bot.Eye() {
            @Override
            public void swing(float az, float el, boolean cross) {
                rb.swing(az, el, cross);
            }
        };
        double t = 0;
        boolean lobby = true;
        for (int k = 2; k < a.length; k++) {
            String[] q = a[k].split("=");
            // a time in seconds, "lobby", "end", or a phase to wait for such as BREAK or DEAD6 (a six)
            String until = Character.isUpperCase(q[1].charAt(0)) ? q[1] : null;
            double want = (q[1].equals("lobby") ? 0.9 : q[1].startsWith("end") || until != null ? 1e9 : Double.parseDouble(q[1])) * 1000;
            double endAt = -1;
            while (t < want) {
                t += 1000 / 60.0;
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
                if (until != null && endAt < 0 && until.equals(m.phase() + (m.phase() == Match.Phase.DEAD ? m.lastSymbol() : ""))) {
                    endAt = t + (m.phase() == Match.Phase.DELIVERY ? Integer.getInteger("into", 600) : 1300);
                }
                if (want - t < 450 || endAt > 0) {
                    s.draw(t);
                }
                if (want > 1e10 && m.phase() == Match.Phase.FINISHED && endAt < 0) {
                    endAt = t + (m.level() == null ? 4000 : Integer.getInteger("after", 5800));
                }
                if (endAt > 0 && t > endAt) {
                    break;
                }
            }
            if (q.length > 2 && q[2].equals("pause")) {
                m.pause();
            }
            if (q.length > 2 && q[2].equals("lost")) {
                m.pause();
                hud.setLostPlayer("PLAYER 1");
            }
            s.draw(t);
            GLES20.glFinish();
            BufferedImage i = Shots.grab(W * SS, H * SS, SS);
            Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            hud.harnessDraw(new Canvas(b));
            Graphics2D g = i.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(b.img, 0, 0, null);
            g.dispose();
            javax.imageio.ImageIO.write(i, Boolean.getBoolean("jpg") ? "jpg" : "png", new File(a[0], "tv_" + q[0] + (Boolean.getBoolean("jpg") ? ".jpg" : ".png")));
            System.out.println(q[0] + " " + String.format("%.1f", t / 1000) + "s " + m.phase() + " " + m.runs() + "/" + m.wickets() + " target " + m.target() + " " + m.headline());
        }
    }
}
