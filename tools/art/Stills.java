import android.content.res.AssetManager;
import android.opengl.GLES20;
import android.os.SystemClock;

import com.example.boundary.game.Match;
import com.example.boundary.scene.RemoteBat;
import com.example.boundary.scene.Scene;

import java.io.File;
import java.util.Random;

/** Portrait stills of the game's own scene: Stills out.png w h seconds seed ex ey ez tx ty tz fov [left] */
public class Stills {
    public static void main(String[] a) throws Exception {
        GLES20.harnessInit(16, 16);
        int ss = Integer.getInteger("ss", 2), w = Integer.parseInt(a[1]), h = Integer.parseInt(a[2]);
        Shots.target(w * ss, h * ss);
        long seed = Long.parseLong(a[4]);
        Match m = new Match(new Random(seed));
        Shots.level(m);
        final RemoteBat rb = new RemoteBat();
        Scene s = new Scene(new AssetManager(new File("boundary/assets")), m, rb);
        s.init();
        s.resize(w * ss, h * ss);
        if (a.length > 12) {
            m.setLeftHanded(0, true);
        }
        s.still = new float[7];
        for (int i = 0; i < 7; i++) {
            s.still[i] = Float.parseFloat(a[5 + i]);
        }
        Bot bot = Shots.bot(m, seed);
        bot.eye = new Bot.Eye() {
            @Override
            public void swing(float az, float el, boolean cross) {
                rb.swing(az, el, cross);
            }
        };
        double end = Double.parseDouble(a[3]) * 1000, t = 0;
        boolean lobby = true;
        while (t < end) {
            t += 1000 / 60.0;
            SystemClock.fixedNanos = (long) (t * 1e6);
            if (lobby && t > 1000 && !Boolean.getBoolean("stay")) {
                m.start();
                lobby = false;
            }
            m.update(t);
            bot.tick(t);
            for (Match.Ev e : m.drainEvents()) {
                s.event(e);
            }
            if (t > end - 1200) {
                GLES20.glViewport(0, 0, w * ss, h * ss);
                s.draw(t);
            }
        }
        javax.imageio.ImageIO.write(Shots.grab(w * ss, h * ss, ss), "png", new File(a[0]));
    }
}
