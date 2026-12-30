import com.example.boundary.game.Batter;
import com.example.boundary.game.Delivery;
import com.example.boundary.game.Match;
import com.example.boundary.game.Swing;
import com.example.boundaryremote.BatTracker;
import com.example.boundaryremote.Brain;
import com.example.boundaryremote.SessionClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Someone standing in front of the TV with a phone. He sees the match, moves the phone the way
 * a person would, and the phone's real code gets only what its sensors would report.
 */
public class Person implements Brain.Shell {
    final Brain brain;
    final SwingSim body;
    final Match eyes;
    final int slot;
    final Random r;
    /** Human timing error (ms, one standard deviation) and reaction when calling runs. */
    double sigma = 25;
    /** Taps for runs himself; 0 = careful .. 1 = greedy. */
    float greed = 0.4f;
    boolean taps = true, swings = true;
    /** Set to always swing in one direction: {azimuth, lift}. */
    double[] aim;
    String savedHost, savedCode;
    int forgot;
    final List<Integer> buzzes = new ArrayList<Integer>();
    /** One entry per swing: {intended azimuth, intended lift, resulting direction, timing error ms, bat angle error deg}. */
    final List<double[]> played = new ArrayList<double[]>();
    volatile boolean alive = true;
    /** Sudden error in the phone's idea of forward (rad), as after the app was in the background. */
    volatile double jump;
    /** Where sensor readings go: straight into the tracker, or through a phone's sensor service. */
    interface Phone {
        void gyro(double t, double[] w);

        void turned(double t, double[] q);

        void compass(double t, double[] q);
    }

    Phone phone;
    private boolean decided;
    private double[] plan;
    private Thread thread;
    private double nextTap;

    Person(Match m, int slot, long seed, String name) {
        eyes = m;
        this.slot = slot;
        r = new Random(seed);
        body = new SwingSim(seed);
        body.liftAt = 850;
        body.liftFor = 480;
        brain = new Brain(this, name, "id-" + name, true);
        phone = direct(brain.bat());
    }

    /** Someone holding a phone that already runs the app. */
    Person(Match m, int slot, long seed, Brain b, Phone sensors) {
        eyes = m;
        this.slot = slot;
        r = new Random(seed);
        body = new SwingSim(seed);
        body.liftAt = 850;
        body.liftFor = 480;
        brain = b;
        phone = sensors;
    }

    private static Phone direct(final BatTracker b) {
        return new Phone() {
            @Override
            public void gyro(double t, double[] w) {
                b.gyro(t, (float) w[0], (float) w[1], (float) w[2]);
            }

            @Override
            public void turned(double t, double[] q) {
                b.orientation(t, (float) q[0], (float) q[1], (float) q[2], (float) q[3]);
            }

            @Override
            public void compass(double t, double[] q) {
                b.magnetic((float) q[0], (float) q[1], (float) q[2], (float) q[3]);
            }
        };
    }

    /** Taps on the phone; replaced when there is a real screen to touch. */
    void touch(String act) {
        brain.tap(act);
    }

    /** Points the phone at the TV and lets the sensors run. */
    void begin() {
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                live();
            }
        }, "person" + slot);
        thread.setDaemon(true);
        thread.start();
    }

    private void live() {
        double t = SessionClient.now(), start = t;
        int k = 0;
        while (alive) {
            t += 5;
            double wait = t - SessionClient.now();
            if (wait > 0) {
                nap((long) wait);
            } else if (wait < -200) {
                t = SessionClient.now();                    // this machine was busy
            }
            sample(t, k++, t - start);
        }
    }

    /** The time as he sees it; films run on their own clock. */
    double now() {
        return SessionClient.now();
    }

    /** One moment of a phone's life, called every 5 ms. */
    void sample(double t, int k, double since) {
        if (brain.bat().state() == BatTracker.NEEDS_AIM) {
            body.drift = jump;
            phone.gyro(t, new double[3]);
            phone.turned(t, body.aiming());
            if (k % 40 == 0 && brain.screen() == Brain.AIM) {
                touch("aim");
            }
            return;
        }
        body.drift = since / 60000 * 0.05 + jump;          // sensors wander 3 degrees a minute
        think();
        phone.gyro(t, body.gyro(t));
        if (k % 2 == 0) {
            phone.turned(t, body.gameRotation(t));
        }
        if (k % 12 == 0) {
            phone.compass(t, body.magRotation(t));
        }
    }

    /** Watches the TV: when the ball is bowled, decides on a stroke and swings to meet it. */
    private void think() {
        Match.Phase p = eyes.phase();
        double now = now();
        if (p != Match.Phase.DELIVERY && p != Match.Phase.INPLAY && p != Match.Phase.DEAD) {
            decided = false;
            plan = null;
        }
        if (p == Match.Phase.DELIVERY && !decided && eyes.striker().slot == slot && swings) {
            decided = true;
            Delivery d = eyes.delivery();
            float vis = eyes.difficulty() == 0 ? 1.34f : eyes.difficulty() == 1 ? 1.10f : 0.90f;
            vis += d.spin ? 0.24f : 0f;
            int hand = eyes.striker().left ? -1 : 1;
            double[] s = aim != null ? new double[]{aim[0], aim[1]} : stroke(d, hand);
            boolean cross = Math.abs(s[0]) > 70 && Math.abs(s[0]) < 150;
            plan = s;
            // 70 ms for the picture to reach the eye, plus being human
            body.plan(now + vis * 1000 + 70 + r.nextGaussian() * sigma, s[0], s[1], cross, 9 + 8 * r.nextDouble());
        }
        if (plan != null && (p == Match.Phase.INPLAY || p == Match.Phase.DEAD) && eyes.shot() != null) {
            played.add(new double[]{plan[0], plan[1], eyes.shot().dirDeg, eyes.shot().timingMs, eyes.shot().hit && !eyes.shot().edge && !eyes.shot().block ? 1 : 0, eyes.shot().quality});
            plan = null;
        }
        if (taps && !eyes.autoRun() && p == Match.Phase.INPLAY && now > nextTap && eyes.canRun() && !eyes.catchOn()) {
            nextTap = now + 90;
            if (eyes.runMargin() + r.nextGaussian() * 0.35 > 0.4 - greed * 1.2 && now > body.impact + 350) {
                touch("run");
                nextTap = now + 600;
            }
        }
    }

    private double[] stroke(Delivery d, int hand) {
        double x = d.batX * hand, h = d.batY, az;
        if (h > 0.95) {
            az = x > 0.2 ? 80 + 25 * r.nextDouble() : -(75 + 30 * r.nextDouble());
        } else {
            az = x > 0.15 ? 15 + 45 * r.nextDouble() : x < -0.08 ? -(25 + 40 * r.nextDouble()) : -15 + 30 * r.nextDouble();
        }
        return new double[]{az * hand, r.nextDouble() < 0.4 ? 24 + 14 * r.nextDouble() : 2 + 12 * r.nextDouble()};
    }

    static void nap(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------- Brain.Shell
    @Override
    public void refresh() {
    }

    @Override
    public void buzz(int kind, float strength) {
        synchronized (buzzes) {
            buzzes.add(kind);
        }
    }

    int buzzed(int kind) {
        synchronized (buzzes) {
            int n = 0;
            for (int b : buzzes) {
                n += b == kind ? 1 : 0;
            }
            return n;
        }
    }

    @Override
    public void remember(String name, String host, int port, String code) {
        if (host == null) {
            forgot++;
        }
        savedHost = host;
        savedCode = code;
    }
}
