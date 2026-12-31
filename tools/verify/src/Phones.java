import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;

import com.example.boundaryremote.BatTracker;
import com.example.boundaryremote.Brain;
import com.example.boundaryremote.PhoneUiView;
import com.example.boundaryremote.Protocol;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Draws every phone screen with the real app code: Phones out_dir w h */
public class Phones {
    static int W, H;
    static String out;
    static AssetManager am;

    static Brain fresh(boolean motion) {
        return new Brain(new Brain.Shell() {
            @Override
            public void refresh() {
            }

            @Override
            public void buzz(int kind, float strength) {
            }

            @Override
            public void remember(String name, String host, int port, String code) {
            }
        }, "Galaxy S24", "id", motion);
    }

    static Brain ready(int player) {
        Brain b = fresh(true);
        b.onWelcome("Living Room TV", player);
        aimed(b);
        SwingSim s = new SwingSim(4);
        for (int t = 100; t < 2500; t += 10) {
            double[] q = s.gameRotation(t), g = s.gyro(t);
            b.bat().gyro(t, (float) g[0], (float) g[1], (float) g[2]);
            b.bat().orientation(t, (float) q[0], (float) q[1], (float) q[2], (float) q[3]);
        }
        return b;
    }

    static void aimed(Brain b) {
        double[] a = new SwingSim(4).aiming();
        b.bat().orientation(1, (float) a[0], (float) a[1], (float) a[2], (float) a[3]);
        b.tap("aim");
    }

    static void state(Brain b, String kv) {
        b.onState(Protocol.parseState(("STATE|" + kv).split("\\|")));
    }

    static void shot(Brain b, String name) throws Exception {
        PhoneUiView v = new PhoneUiView(new Context(am), b);
        v.harnessLayout(W, H);
        Bitmap m = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        v.harnessDraw(new Canvas(m));
        java.awt.image.BufferedImage i = new java.awt.image.BufferedImage(W, H, 1);
        i.createGraphics().drawImage(m.img, 0, 0, null);
        javax.imageio.ImageIO.write(i, "png", new File(out, "ph_" + name + ".png"));
    }

    public static void main(String[] a) throws Exception {
        out = a[0];
        W = Integer.parseInt(a[1]);
        H = Integer.parseInt(a[2]);
        am = new AssetManager(new File("boundary-remote/assets"));
        String set = "you=1|players=1|strike=1|striker=ARJUN|other=ZAYN|score=24/1|overs=2.0|target=47|need=23|left=18|set_overs=5|set_level=1|set_run=manual|set_assist=1|set_hand=R|udp=1";

        Brain b = fresh(true);
        shot(b, "01_search");
        List<Brain.Tv> l = new ArrayList<Brain.Tv>();
        l.add(new Brain.Tv("Living Room TV", "127.0.0.1", 9));
        b.found(l);
        for (char k : "482".toCharArray()) {
            b.tap("key:" + k);
        }
        shot(b, "02_code");
        l.add(new Brain.Tv("Bedroom Fire TV Stick", "127.0.0.2", 9));
        b.found(l);
        b.onRefused("CODE");
        shot(b, "03_wrong");
        b.tap("manual");
        for (char k : "192.168.1".toCharArray()) {
            b.tap("key:" + k);
        }
        shot(b, "04_address");
        b = fresh(true);
        b.resume("Living Room TV", "127.0.0.1", 9, "482615");
        shot(b, "05_linking");
        b.onWelcome("Living Room TV", 1);
        shot(b, "06_aim");
        aimed(b);
        SwingSim s = new SwingSim(4);
        for (int t = 100; t < 600; t += 10) {
            double[] q = s.gameRotation(t), g = s.gyro(t);
            b.bat().gyro(t, (float) g[0], (float) g[1], (float) g[2]);
            b.bat().orientation(t, (float) q[0], (float) q[1], (float) q[2], (float) q[3]);
        }
        shot(b, "07_stance");
        b = ready(1);
        if (b.bat().state() != BatTracker.READY) {
            throw new IllegalStateException("bat not ready");
        }
        state(b, "screen=LOBBY|" + set);
        shot(b, "08_menu");
        Brain two = ready(2);
        state(two, "screen=LOBBY|" + set.replace("players=1", "players=2"));
        shot(two, "09_menu_two");
        // what the TV adds when playing up through the levels
        String lev = "|set_mode=levels|stage=4|ladder=232000000000|ground=STATION ROAD|rival=ENGINEMEN|chase=22 from 18 balls|place=4_0"
                + "|goal1=Lose no more than 1 wicket|goal2=Hit 3 fours|tip=New: short balls. They rise to your chest. Swing across the line.";
        state(b, "screen=LOBBY|" + set + lev);
        shot(b, "08_levels");
        state(two, "screen=LOBBY|" + set.replace("players=1", "players=2").replace("hand=R", "hand=L") + lev.replace("stage=4", "stage=2").replace("232000000000", "232311221312"));
        shot(two, "09_levels_two");
        state(b, "screen=LOBBY|" + set + "|set_mode=quick|set_ground=5|set_light=3|set_pitch=2|stadium=HARBOUR GROUND|side=DOCKERS|plays=Lots of spin, and it turns much more.");
        shot(b, "08_quick");
        state(b, "screen=INTRO|" + set.replace("target=47", "target=22") + lev + "|detail=22 to win from 18 balls, 3 wickets in hand");
        shot(b, "10_level");
        String end = "screen=FINISHED|" + set.replace("score=24/1", "score=24/0").replace("target=47", "target=22") + lev;
        state(b, end + "|headline=YOU WIN|detail=Won by 3 wickets with 1 ball to spare.|won=1|stars=110|onward=HARBOUR GROUND");
        shot(b, "22_level_won");
        state(b, end + "|headline=SO CLOSE|detail=Short by 4 runs.|won=0|stars=000|onward=");
        shot(b, "22_level_lost");
        state(b, end.replace("stage=4", "stage=12").replace("STATION ROAD", "GRAND FINAL") + "|headline=CHAMPIONS|detail=Won by 2 wickets with 3 balls to spare.|won=1|stars=111|onward=");
        shot(b, "22_champions");
        state(b, "screen=INTRO|" + set + "|detail=47 to win from 30 balls, 5 wickets in hand");
        shot(b, "10_target");
        state(b, "screen=READY|" + set + "|stance=1");
        shot(b, "11_batdown");
        state(b, "screen=BOWLING|" + set + "|bowler=SAMI, spin");
        shot(b, "12_watch");
        state(two, "screen=BOWLING|" + set.replace("players=1", "players=2").replace("strike=1", "strike=0"));
        shot(two, "13_partner");
        state(b, "screen=INPLAY|" + set + "|canrun=1|canback=0|running=0|ran=0|queued=0|hint=safe");
        shot(b, "14_run_safe");
        state(b, "screen=INPLAY|" + set + "|canrun=1|canback=1|running=1|ran=1|queued=0|hint=risky");
        shot(b, "15_run_again");
        state(b, "screen=INPLAY|" + set + "|canrun=1|canback=0|running=0|ran=0|queued=0|hint=no");
        shot(b, "16_stay");
        state(b, "screen=INPLAY|" + set.replace("manual", "auto") + "|canrun=1|canback=0|running=1|ran=1|hint=safe|shot=COVER DRIVE");
        shot(b, "17_auto");
        state(b, "screen=DEAD|" + set + "|symbol=6|headline=SIX|detail=Lofted on drive, 84 m into the crowd.|timing=PERFECT|shot=X");
        shot(b, "18_six");
        state(b, "screen=DEAD|" + set + "|symbol=W|headline=RUN OUT|detail=ARJUN was 1.2 m short.|timing=LATE|shot=X");
        shot(b, "19_out");
        state(b, "screen=BREAK|" + set + "|headline=23 NEEDED FROM 18|detail=11 runs off the over. MARCO to bowl swing next.");
        shot(b, "20_break");
        state(b, "screen=PAUSED|" + set);
        shot(b, "21_paused");
        state(b, "screen=FINISHED|" + set + "|headline=YOU WIN|detail=Won by 4 wickets with 7 balls to spare.");
        shot(b, "22_win");
        b.onLost();
        shot(b, "23_lost");
        b = fresh(false);
        b.onWelcome("Living Room TV", 1);
        state(b, "screen=LOBBY|" + set);
        shot(b, "24_nomotion");
        System.exit(0);
    }
}
