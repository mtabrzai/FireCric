import android.content.res.AssetManager;
import android.opengl.GLES20;
import android.os.SystemClock;

import com.example.boundary.game.Level;
import com.example.boundary.game.Match;
import com.example.boundary.game.Place;
import com.example.boundary.scene.RemoteBat;
import com.example.boundary.scene.Scene;

import java.io.File;
import java.util.Random;

/** Every ground at every time of day, from the back of the stands, for the phone's menu: Grounds out_dir w h */
public class Grounds {
    public static void main(String[] a) throws Exception {
        GLES20.harnessInit(16, 16);
        int ss = Integer.getInteger("ss", 3), w = Integer.parseInt(a[1]), h = Integer.parseInt(a[2]);
        Shots.target(w * ss, h * ss);
        Match m = new Match(new Random(5));
        Scene s = new Scene(new AssetManager(new File("boundary/assets")), m, new RemoteBat());
        s.init();
        s.resize(w * ss, h * ss);
        s.still = new float[]{0f, 13f, 50f, 0f, 13.5f, -40f, 36f};
        double t = 0;
        for (int g = 1; g <= Level.COUNT; g++) {
            for (int l = 0; l < Place.LIGHT.length; l++) {
                m.setGround(g);
                m.setLight(l);
                m.setPitch(Level.TRUE);
                s.settle();
                for (int i = 0; i < 40; i++) {
                    t += 1000 / 60.0;
                    SystemClock.fixedNanos = (long) (t * 1e6);
                    m.update(t);
                    if (i > 20) {
                        s.draw(t);
                    }
                }
                javax.imageio.ImageIO.write(Shots.grab(w * ss, h * ss, ss), "png", new File(a[0], "g" + g + "_" + l + ".png"));
            }
        }
    }
}
