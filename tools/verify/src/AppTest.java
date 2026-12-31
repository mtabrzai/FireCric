import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.media.SoundPool;
import android.net.wifi.WifiManager;
import android.opengl.GLSurfaceView;
import android.os.Vibrator;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.example.boundary.HudView;
import com.example.boundary.game.Match;
import com.example.boundaryremote.Brain;
import com.example.boundaryremote.PhoneUiView;
import com.example.boundaryremote.SessionClient;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Random;

/**
 * Both apps exactly as installed, from their launcher activity on: the TV app draws and the
 * phone app is operated by touching its real screens and moving its sensors. Only Android
 * itself is replaced by stand-ins. AppTest out_dir seed
 */
public class AppTest {
    static String out;
    static com.example.boundary.MainActivity tv;
    static com.example.boundaryremote.MainActivity phone;
    static HudView hud;
    static GLSurfaceView gl;
    static PhoneUiView ui;
    static Match m;
    static com.example.boundary.scene.Scene scene;
    static Brain brain;

    static Object field(Object o, String n) throws Exception {
        Field f = o.getClass().getDeclaredField(n);
        f.setAccessible(true);
        return f.get(o);
    }

    /** Draws the phone's screen, finds the control and touches the middle of it. */
    static synchronized boolean touch(String act) {
        try {
            Bitmap b = Bitmap.createBitmap(540, 1170, Bitmap.Config.ARGB_8888);
            ui.harnessDraw(new Canvas(b));
            float s = (Float) field(ui, "s"), ox = (Float) field(ui, "ox");
            for (Object h : (List<?>) field(ui, "hits")) {
                if (act.equals(field(h, "act"))) {
                    float x = ((Float) field(h, "x0") + (Float) field(h, "x1")) / 2 * s + ox, y = ((Float) field(h, "y0") + (Float) field(h, "y1")) / 2 * s;
                    ui.harnessTouch(new MotionEvent(MotionEvent.ACTION_DOWN, x, y));
                    ui.harnessTouch(new MotionEvent(MotionEvent.ACTION_UP, x, y));
                    return true;
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return false;
    }

    static boolean until(double sec, Tv.Until u) {
        return Tv.wait(sec, u);
    }

    /** The TV picture (scene and overlay) with the phone's screen beside it. */
    static void picture(String name) throws Exception {
        int[] p = gl.harnessGrab();
        BufferedImage scene = new BufferedImage(p[0], p[1], BufferedImage.TYPE_INT_RGB);
        scene.setRGB(0, 0, p[0], p[1], p, 2, p[0]);
        Bitmap h = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888), f = Bitmap.createBitmap(540, 1170, Bitmap.Config.ARGB_8888);
        hud.harnessDraw(new Canvas(h));
        ui.harnessDraw(new Canvas(f));
        BufferedImage i = new BufferedImage(1920 + 20 + 498, 1080, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(scene, 0, 0, 1920, 1080, null);
        g.drawImage(h.img, 0, 0, null);
        g.drawImage(f.img, 1940, 0, 498, 1080, null);
        g.dispose();
        javax.imageio.ImageIO.write(i, "jpg", new File(out, "app_" + name + ".jpg"));
    }

    static void startPhone(SensorManager sm, Vibrator vib) throws Exception {
        Context.harnessAssets = "boundary-remote/assets";
        Context.harnessServices.put(Context.SENSOR_SERVICE, sm);
        Context.harnessServices.put(Context.VIBRATOR_SERVICE, vib);
        Context.harnessServices.put(Context.WIFI_SERVICE, new WifiManager());
        phone = new com.example.boundaryremote.MainActivity();
        phone.harnessStart();
        ui = (PhoneUiView) phone.harnessContent;
        ui.harnessLayout(540, 1170);
        brain = (Brain) field(phone, "brain");
    }

    public static void main(String[] a) throws Exception {
        out = a[0];
        long seed = Long.parseLong(a[1]);
        final Random r = new Random(seed);
        GLSurfaceView.harnessEvery = Integer.MAX_VALUE;
        GLSurfaceView.harnessMaxSamples = seed % 2 == 0 ? 4 : 0;
        LinkTest.phoneOnFor(60000 + r.nextDouble() * 86400000.0);
        System.out.println("AppTest seed " + seed);

        // ---- the TV app starts
        Context.harnessAssets = "boundary/assets";
        tv = new com.example.boundary.MainActivity();
        tv.harnessStart();
        FrameLayout root = (FrameLayout) tv.harnessContent;
        gl = (GLSurfaceView) root.harnessKids.get(0);
        hud = (HudView) root.harnessKids.get(1);
        hud.harnessLayout(1920, 1080);
        m = (Match) field(tv, "match");
        scene = (com.example.boundary.scene.Scene) field(tv, "scene");
        boolean up = until(40, new Tv.Until() {
            @Override
            public boolean yes() {
                try {
                    return !(Boolean) field(hud, "loading") || gl.harnessCrash != null;
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        });
        Check.that("R1", "TV app starts and its 3D ground loads", up && gl.harnessCrash == null && !(Boolean) field(hud, "flatView"), gl.harnessCrash + "");
        SharedPreferences prefs = Context.HARNESS_PREFS.get("boundary");
        String code = prefs.getString("code", "");
        Check.that("R3", "TV makes a 6-digit pairing code", code.matches("\\d{6}"), code);

        // ---- the phone app starts, finds the TV and is paired by touch
        final SensorManager sm = new SensorManager(Sensor.TYPE_GYROSCOPE, Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GAME_ROTATION_VECTOR);
        Vibrator vib = new Vibrator();
        startPhone(sm, vib);
        boolean found = until(8, new Tv.Until() {
            @Override
            public boolean yes() {
                return !brain.tvs().isEmpty();
            }
        });
        Check.that("R3", "phone app starts and lists the TV", found && brain.screen() == Brain.PAIR, brain.tvs().size() + " found");
        for (char c : code.toCharArray()) {
            touch("key:" + c);
        }
        final double base = r.nextDouble() * 1e6;          // the sensors keep their own time
        Person.Phone sensors = new Person.Phone() {
            private long at(double t) {
                return (long) ((t + base) * 1e6);
            }

            @Override
            public void gyro(double t, double[] w) {
                sm.harnessFeed(Sensor.TYPE_GYROSCOPE, at(t), (float) w[0], (float) w[1], (float) w[2]);
            }

            @Override
            public void turned(double t, double[] q) {
                sm.harnessFeed(Sensor.TYPE_GAME_ROTATION_VECTOR, at(t), (float) q[1], (float) q[2], (float) q[3], (float) q[0]);
            }

            @Override
            public void compass(double t, double[] q) {
                sm.harnessFeed(Sensor.TYPE_ROTATION_VECTOR, at(t), (float) q[1], (float) q[2], (float) q[3], (float) q[0], 0.1f);
            }
        };
        final Person p = new Person(m, 0, seed, brain, sensors) {
            @Override
            void touch(String act) {
                AppTest.touch(act);
            }
        };
        p.greed = 0.6f;
        p.begin();
        boolean paired = until(12, new Tv.Until() {
            @Override
            public boolean yes() {
                return brain.screen() == Brain.MENU && m.batLive(0);
            }
        });
        Check.that("R3", "paired by typing the code, then aimed and held down", paired, "screen " + brain.screen());
        picture("1_menu");
        double[] e = LinkTest.follow(m, p, 0, 8);
        Check.that("R3", "the batter on TV mirrors the phone through the whole app", e[0] < 7, String.format("average %.1f deg off, %d samples", e[0], (int) e[2]));

        // ---- a new game begins on level 1, and only that one can be touched
        Check.that("R11", "installed fresh, both apps show level 1 with the rest still closed", m.levels() && m.level().number == 1 && brain.get("ladder").equals("000000000000") && !touch("stage:2") && !touch("stage:12"), "");
        touch("set:mode:quick");
        touch("set:overs:10");
        touch("set:level:2");
        boolean quick = until(3, new Tv.Until() {
            @Override
            public boolean yes() {
                return !m.levels() && m.overs() == 10 && m.difficulty() == 2 && brain.get("set_mode").equals("quick");
            }
        });
        Check.that("R6", "a quick match can be set up by touch", quick, m.overs() + " overs, " + Match.BOWLING[m.difficulty()]);
        // through the arrows of the picture on the phone: from the 10th stadium to the 9th and 8th
        boolean arrows = true;
        for (final int g : new int[]{9, 8}) {
            arrows &= touch("set:ground:" + g) && until(3, new Tv.Until() {
                @Override
                public boolean yes() {
                    return m.quickGround() == g && brain.get("set_ground").equals(String.valueOf(g));
                }
            });
        }
        arrows &= touch("set:light:3") && touch("set:pitch:2");
        boolean there = until(25, new Tv.Until() {
            @Override
            public boolean yes() {
                try {
                    Object l = field(scene, "look");
                    return !scene.arriving() && field(l, "number").equals(8) && field(l, "light").equals(3) && field(l, "pitch").equals(2) && brain.get("place").equals("8_3");
                } catch (Exception x) {
                    throw new RuntimeException(x);
                }
            }
        });
        Person.nap(700);
        picture("1_quick");
        Check.that("R12", "stadium, time and pitch are touched on the phone and appear on the TV", arrows && there, m.place().home.ground + ", " + com.example.boundary.game.Place.LIGHT[m.place().light] + ", "
                + com.example.boundary.game.Place.PITCH[m.place().pitch]);
        touch("set:mode:levels");
        touch("set:run:manual");
        until(3, new Tv.Until() {
            @Override
            public boolean yes() {
                return m.levels() && !m.autoRun() && brain.get("stage").equals("1");
            }
        });
        touch("start");
        boolean started = until(3, new Tv.Until() {
            @Override
            public boolean yes() {
                return m.phase() == Match.Phase.INTRO && m.overs() == 2 && !m.autoRun() && m.level().number == 1;
            }
        });
        Check.that("R6", "settings and START work from the phone", started, "target " + m.target());
        until(20, new Tv.Until() {
            @Override
            public boolean yes() {
                return !scene.arriving() && m.phaseTime() > 1.5f;
            }
        });
        picture("1_target");

        // ---- play it, pausing once from the TV remote and once by leaving each app
        boolean shotPlay = false, shotRun = false, shotDone = false, remotePause = false, tvLeft = false, phoneLeft = false;
        double end = SessionClient.now() + 240000;
        while (SessionClient.now() < end && m.phase() != Match.Phase.FINISHED) {
            Match.Phase ph = m.phase();
            if (ph == Match.Phase.INPLAY && !shotPlay && m.sinceHit() > 0.5f) {
                shotPlay = true;
                picture("2_hit");
            } else if (ph == Match.Phase.INPLAY && !shotRun && m.running() && m.sinceHit() > 1.4f) {
                shotRun = true;
                picture("3_running");
            } else if (ph == Match.Phase.DEAD && !shotDone && m.phaseTime() > 1f && ("4".equals(m.lastSymbol()) || "6".equals(m.lastSymbol()) || "W".equals(m.lastSymbol()))) {
                shotDone = true;
                picture("4_result");
            } else if (ph == Match.Phase.READY && !remotePause) {
                remotePause = true;
                tv.harnessKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                boolean on = m.isPaused();
                boolean told = until(2, new Tv.Until() {
                    @Override
                    public boolean yes() {
                        return brain.get("screen").equals("PAUSED");
                    }
                });
                picture("5_paused");
                touch("resume");
                boolean off = until(2, new Tv.Until() {
                    @Override
                    public boolean yes() {
                        return !m.isPaused();
                    }
                });
                Check.that("R10", "pause on the TV remote, resume on the phone", on && told && off, "");
            } else if (ph == Match.Phase.READY && m.balls() >= 1 && remotePause && !tvLeft) {
                tvLeft = true;
                tv.harnessPause(true);
                Person.nap(1500);
                boolean held = m.isPaused();
                tv.harnessPause(false);
                Person.nap(500);
                tv.harnessKey(KeyEvent.KEYCODE_DPAD_CENTER);
                Check.that("R10", "leaving the TV app pauses the match; OK resumes it", held && !m.isPaused(), "");
            } else if (ph == Match.Phase.READY && m.balls() >= 1 && tvLeft && !phoneLeft) {
                phoneLeft = true;
                phone.harnessPause(true);
                boolean held = until(2, new Tv.Until() {
                    @Override
                    public boolean yes() {
                        return m.isPaused();
                    }
                });
                p.jump += 1.3;                                        // restarted sensors call another way forward
                phone.harnessPause(false);
                Person.nap(900);
                touch("resume");
                boolean off = until(2, new Tv.Until() {
                    @Override
                    public boolean yes() {
                        return !m.isPaused();
                    }
                });
                Check.that("R10", "leaving the phone app pauses the match too", held && off, "");
            }
            Person.nap(15);
        }
        Check.that("R6", "a whole match plays through both apps", m.phase() == Match.Phase.FINISHED, m.runs() + "/" + m.wickets() + " chasing " + m.target() + ", " + m.headline());
        int firstRuns = m.runs(), firstOvers = m.overRuns(0) + m.overRuns(1);
        List<String> firstLog = m.log();
        // the level has to be won to go on: whoever loses tries again
        int tries = 1;
        while (!m.won() && tries < 5) {
            Person.nap(1500);
            boolean closed = !touch("onward") && m.ladder().highest() == 1;
            if (!closed) {
                Check.that("R11", "a lost level does not open the next", false, "");
                break;
            }
            touch("again");
            tries++;
            until(5, new Tv.Until() {
                @Override
                public boolean yes() {
                    return m.phase() != Match.Phase.FINISHED;
                }
            });
            until(240, new Tv.Until() {
                @Override
                public boolean yes() {
                    return m.phase() == Match.Phase.FINISHED;
                }
            });
        }
        Person.nap(5600);
        picture("6_end");
        String kept = prefs.getString("ladder", "");
        Check.that("R11", "winning level 1 opens level 2, and the TV remembers it", m.won() && m.ladder().isOpen(2) && kept.equals(m.ladder().save()) && kept.endsWith(":2"), tries + (tries == 1 ? " match" : " matches") + ", saved " + kept);
        Object before = field(field(scene, "look"), "number");
        boolean offered = touch("onward");
        boolean next = until(4, new Tv.Until() {
            @Override
            public boolean yes() {
                return m.phase() == Match.Phase.INTRO && m.level().number == 2 && m.runs() == 0;
            }
        });
        boolean moved = until(25, new Tv.Until() {
            @Override
            public boolean yes() {
                try {
                    return !scene.arriving() && field(field(scene, "look"), "number").equals(2);
                } catch (Exception x) {
                    throw new RuntimeException(x);
                }
            }
        });
        Check.that("R11", "NEXT LEVEL on the phone starts level 2, at its own ground", offered && next && moved && before.equals(1), m.level() == null ? "" : m.level().ground + ", target " + m.target());
        Person.nap(700);
        picture("7_next");
        tv.harnessKey(KeyEvent.KEYCODE_BACK);
        Person.nap(300);
        tv.harnessKey(KeyEvent.KEYCODE_BACK);
        boolean menu = until(3, new Tv.Until() {
            @Override
            public boolean yes() {
                return brain.screen() == Brain.MENU && brain.get("stage").equals("2") && !brain.get("ladder").startsWith("0");
            }
        });
        picture("8_menu");
        Check.that("R11", "back in the menu, both apps show level 1 won and level 2 open", menu && m.level().number == 2 && touch("stage:1") && !touch("stage:3"), brain.get("ladder"));
        Check.that("R1", "nothing crashed", gl.harnessCrash == null, gl.harnessFrames + " frames");
        Check.that("R1", "sound: crowd, bat and ball", SoundPool.HARNESS_PLAYED.containsKey("sfx/crowd.ogg") && (SoundPool.HARNESS_PLAYED.containsKey("sfx/bat_mid.ogg")
                || SoundPool.HARNESS_PLAYED.containsKey("sfx/bat_big.ogg") || SoundPool.HARNESS_PLAYED.containsKey("sfx/bat_soft.ogg")), SoundPool.HARNESS_PLAYED.keySet() + "");
        Check.that("R3", "the phone vibrates with the game", vib.harnessBuzzes > 10, vib.harnessBuzzes + " buzzes");
        if (seed % 2 == 0) {
            Check.that("R4", "tapping RUN on the phone's screen scores runs", p.brain.get("set_run").equals("manual") && firstOvers == firstRuns, firstLog + "");
        }

        double[] f = LinkTest.follow(m, p, 0, 5);
        Check.that("R3", "the bat still follows the phone after a match and a spell in the background", f[0] < 8, String.format("average %.1f deg off", f[0]));

        // ---- next time, no code is needed
        phone.harnessStop();
        until(6, new Tv.Until() {
            @Override
            public boolean yes() {
                return !m.hasPhone(0);
            }
        });
        startPhone(sm, vib);
        boolean straight = until(6, new Tv.Until() {
            @Override
            public boolean yes() {
                return brain.linked() && m.hasPhone(0);
            }
        });
        Check.that("R3", "opened again, the phone goes straight back to its TV", straight, "screen " + brain.screen());
        phone.harnessStop();
        gl.harnessStop();
        Person.nap(200);
        tv.harnessStop();

        // ---- the TV app closed and opened again: still on level 2
        Context.harnessAssets = "boundary/assets";
        com.example.boundary.MainActivity later = new com.example.boundary.MainActivity();
        later.harnessStart();
        Match n = (Match) field(later, "match");
        Check.that("R11", "progress is still there after the TV app is closed and opened again", n.levels() && n.ladder().isOpen(2) && !n.ladder().isOpen(3) && n.ladder().save().equals(prefs.getString("ladder", "")), n.ladder().save());
        Check.that("R12", "so are the stadium, time and pitch of quick matches", n.quickGround() == 8 && n.quickLight() == 3 && n.quickPitch() == 2 && n.quickOvers() == 10, "");
        ((GLSurfaceView) ((FrameLayout) later.harnessContent).harnessKids.get(0)).harnessStop();
        later.harnessStop();
        Check.done("apps seed " + seed);
    }
}
