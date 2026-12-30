import com.example.boundaryremote.BatTracker;
import com.example.boundaryremote.ClockSync;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Does the phone read swings correctly? Simulated people with different styles, phones held
 * different ways, noisy sensors at different speeds, and headings that drift. BatTest seed
 */
public class BatTest {
    static final double[][] PLANS = {{0, 5}, {0, 30}, {40, 5}, {-40, 10}, {85, 0}, {-90, 5}, {-90, 30}, {-130, 5}, {130, 10}, {172, 0}, {20, 0}, {-20, 35}, {-172, 0}, {60, 3}, {-60, 12}};

    static void people(long seed, String name, double liftAt, double liftFor, double wid, double lo, double hi, int gyroMs, int turnMs, double maxDir) {
        double sumDir = 0, sumT = 0, sumLat = 0, maxLat = 0, err = 0;
        int n = 0, miss = 0, risky = 0, samples = 0, notReady = 0;
        for (int s = 0; s < 14; s++) {
            final SwingSim sim = new SwingSim(seed * 1000 + s);
            sim.liftAt = liftAt;
            sim.liftFor = liftFor;
            sim.wid = wid;
            final List<double[]> got = new ArrayList<double[]>();
            final double[] now = {0}, pe = {0, 0};
            BatTracker tr = new BatTracker(new BatTracker.Out() {
                @Override
                public void pose(double t, float[] q, float x, float y, float z) {
                    double[] b = sim.bat(t);
                    pe[0] += Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(b[0] * q[0] + b[1] * q[1] + b[2] * q[2] + b[3] * q[3]))));
                    pe[1]++;
                }

                @Override
                public void swing(double t, float sp, float vx, float vy, float vz, float dx, float dy, float dz, boolean lift) {
                    got.add(new double[]{t, vx, vy, vz, now[0] - t, lift ? 1 : 0});
                }

                @Override
                public void settling(float q) {
                }
            });
            double[] aim = sim.aiming();
            tr.orientation(1, (float) aim[0], (float) aim[1], (float) aim[2], (float) aim[3]);
            tr.aim();
            double next = 4000;
            int pi = s, before = 0;
            boolean busy = false;
            for (double t = 10; t < 60000; t += 5) {
                now[0] = t;
                int k = (int) (t / 5);
                if (gyroMs > 0 && k % (gyroMs / 5) == 0) {
                    double[] g = sim.gyro(t);
                    tr.gyro(t, (float) g[0], (float) g[1], (float) g[2]);
                }
                if (k % (turnMs / 5) == 0) {
                    double[] q = sim.gameRotation(t);
                    tr.orientation(t, (float) q[0], (float) q[1], (float) q[2], (float) q[3]);
                }
                if (k % 12 == 0) {
                    double[] q = sim.magRotation(t);
                    tr.magnetic((float) q[0], (float) q[1], (float) q[2], (float) q[3]);
                }
                sim.drift = t / 60000 * 0.10;                      // 6 degrees a minute
                if (t >= next && !busy) {
                    double[] p = PLANS[pi++ % PLANS.length];
                    sim.plan(t + liftAt + 100, p[0], p[1], Math.abs(p[0]) > 70 && Math.abs(p[0]) < 150, lo + sim.r.nextDouble() * (hi - lo));
                    before = got.size();
                    busy = true;
                }
                if (busy && t > sim.impact + 900) {
                    double[] best = null;
                    for (int i = before; i < got.size(); i++) {
                        if (best == null || Math.abs(got.get(i)[0] - sim.impact) < Math.abs(best[0] - sim.impact)) {
                            best = got.get(i);
                        }
                    }
                    if (best == null || Math.abs(best[0] - sim.impact) > 90) {
                        miss++;
                    } else {
                        n++;
                        sumDir += Math.toDegrees(Math.acos(Math.min(1, best[1] * sim.v0[0] + best[2] * sim.v0[1] + best[3] * sim.v0[2])));
                        sumT += Math.abs(best[0] - sim.impact);
                        sumLat += best[4];
                        maxLat = Math.max(maxLat, best[4]);
                        for (int i = before; i < got.size(); i++) {
                            // a backlift reported as a stroke, close enough to the ball to be taken for one
                            double lead = sim.impact - got.get(i)[0];
                            risky += got.get(i) != best && got.get(i)[5] == 0 && lead > 90 && lead < 300 ? 1 : 0;
                        }
                    }
                    busy = false;
                    next = t + 700 + sim.r.nextInt(1500);
                }
            }
            err += pe[0];
            samples += pe[1];
            notReady += tr.state() == BatTracker.READY ? 0 : 1;
        }
        Check.that("R3", "swings read correctly: " + name, notReady == 0 && miss <= n * 0.02 && sumDir / n < maxDir && sumT / n < 25 && risky <= n * 0.02 && err / samples < 4,
                String.format("%d swings, %d missed, %d backlifts mistaken; %.1f deg and %.0f ms off; told %.0f ms after; bat within %.1f deg", n, miss, risky, sumDir / n, sumT / n, sumLat / n, err / samples));
    }

    /** The app was in the background: the sensors restart and call a different way forward. */
    static void background(long seed) {
        double worst = 0;
        int bad = 0;
        for (int s = 0; s < 30; s++) {
            final SwingSim sim = new SwingSim(seed * 2000 + s);
            final double[] pe = {0, 0};
            final boolean[] count = {false};
            BatTracker tr = new BatTracker(new BatTracker.Out() {
                @Override
                public void pose(double t, float[] q, float x, float y, float z) {
                    if (count[0]) {
                        double[] b = sim.bat(t);
                        pe[0] += Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(b[0] * q[0] + b[1] * q[1] + b[2] * q[2] + b[3] * q[3]))));
                        pe[1]++;
                    }
                }

                @Override
                public void swing(double t, float sp, float vx, float vy, float vz, float dx, float dy, float dz, boolean lift) {
                }

                @Override
                public void settling(float q) {
                }
            });
            double[] aim = sim.aiming();
            tr.orientation(1, (float) aim[0], (float) aim[1], (float) aim[2], (float) aim[3]);
            tr.aim();
            for (double t = 10; t < 16000; t += 5) {
                int k = (int) (t / 5);
                if (t == 8000) {
                    tr.restarted();
                    sim.drift = (sim.r.nextDouble() - 0.5) * 6;          // up to half a turn out
                }
                count[0] = t > 10000;
                double[] g = sim.gyro(t);
                tr.gyro(t, (float) g[0], (float) g[1], (float) g[2]);
                if (k % 2 == 0) {
                    double[] q = sim.gameRotation(t);
                    tr.orientation(t, (float) q[0], (float) q[1], (float) q[2], (float) q[3]);
                }
                if (k % 12 == 0) {
                    double[] q = sim.magRotation(t);
                    tr.magnetic((float) q[0], (float) q[1], (float) q[2], (float) q[3]);
                }
            }
            double e = pe[1] == 0 ? 999 : pe[0] / pe[1];
            worst = Math.max(worst, e);
            bad += e > 8 ? 1 : 0;
        }
        Check.that("R3", "the bat still points the right way after the app was in the background", bad == 0, String.format("worst of 30 phones %.1f deg", worst));
    }

    /** Five minutes of play: how far out is the bat's direction by the end? */
    static void minutes(long seed, String name, double driftDegPerMin, double sloppyDeg, double compassJumpDeg, boolean hasCompass, double limit) {
        double sum = 0, worst = 0;
        int runs = 16;
        for (int s = 0; s < runs; s++) {
            final SwingSim sim = new SwingSim(seed * 3000 + s);
            sim.sloppy = Math.toRadians(sloppyDeg);
            final double[] pe = {0, 0};
            final boolean[] count = {false};
            BatTracker tr = new BatTracker(new BatTracker.Out() {
                @Override
                public void pose(double t, float[] q, float x, float y, float z) {
                    if (count[0]) {
                        double[] b = sim.bat(t);
                        pe[0] += Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(b[0] * q[0] + b[1] * q[1] + b[2] * q[2] + b[3] * q[3]))));
                        pe[1]++;
                    }
                }

                @Override
                public void swing(double t, float sp, float vx, float vy, float vz, float dx, float dy, float dz, boolean lift) {
                }

                @Override
                public void settling(float q) {
                }
            });
            double[] aim = sim.aiming();
            tr.orientation(1, (float) aim[0], (float) aim[1], (float) aim[2], (float) aim[3]);
            tr.aim();
            double sign = s % 2 == 0 ? 1 : -1, next = 6000;
            for (double t = 10; t < 300000; t += 10) {
                int k = (int) (t / 10);
                sim.drift = sign * Math.toRadians(driftDegPerMin) * t / 60000;
                if (t == 120000) {
                    sim.compass += sign * Math.toRadians(compassJumpDeg);
                }
                if (t >= next) {                                       // a ball about every eleven seconds
                    sim.plan(t + 1000, -90 + 180 * sim.r.nextDouble(), 10, false, 9 + 8 * sim.r.nextDouble());
                    next = t + 9000 + sim.r.nextInt(4000);
                }
                count[0] = t > 240000;
                double[] g = sim.gyro(t);
                tr.gyro(t, (float) g[0], (float) g[1], (float) g[2]);
                double[] q = sim.gameRotation(t);
                tr.orientation(t, (float) q[0], (float) q[1], (float) q[2], (float) q[3]);
                if (hasCompass && k % 6 == 0) {
                    double[] c = sim.magRotation(t);
                    tr.magnetic((float) c[0], (float) c[1], (float) c[2], (float) c[3]);
                }
            }
            double e = pe[1] == 0 ? 999 : pe[0] / pe[1];
            sum += e;
            worst = Math.max(worst, e);
        }
        Check.that("R3", "after five minutes the bat still points the right way: " + name, sum / runs < limit && worst < limit * 2,
                String.format("%.1f deg out on average, %.1f at worst", sum / runs, worst));
    }

    static void clock(long seed) {
        Random r = new Random(seed);
        double worst = 0;
        for (int k = 0; k < 200; k++) {
            ClockSync c = new ClockSync();
            double off = (r.nextDouble() - 0.5) * 1e9, t = r.nextDouble() * 1e6;
            for (int i = 0; i < 12; i++) {
                double up = 1.5 + -Math.log(1 - r.nextDouble()) * 9, down = 1.5 + -Math.log(1 - r.nextDouble()) * 9;   // jittery Wi-Fi
                c.sample(t, t + up + off, t + up + down);
                t += 90;
            }
            worst = Math.max(worst, Math.abs(c.toTv(t) - (t + off)));
        }
        Check.that("R3", "phone and TV clocks agree over jittery Wi-Fi", worst < 12, String.format("never more than %.1f ms apart", worst));
    }

    public static void main(String[] a) {
        long seed = a.length > 0 ? Long.parseLong(a[0]) : 1;
        System.out.println("BatTest seed " + seed);
        clock(seed);
        people(seed, "textbook batter", 900, 520, .115, 8, 20, 5, 10, 6);
        people(seed, "early high backlift", 1800, 600, .115, 10, 20, 5, 10, 6);
        people(seed, "late quick backlift", 650, 330, .10, 10, 20, 5, 10, 6);
        people(seed, "gentle wrists", 800, 450, .10, 5, 9, 5, 10, 6);
        people(seed, "very hard hitter", 900, 480, .10, 18, 28, 5, 10, 6);
        people(seed, "phone with slow sensors", 900, 520, .115, 8, 20, 10, 20, 7);
        people(seed, "phone without a gyroscope", 900, 520, .115, 8, 20, 0, 10, 20);
        minutes(seed, "drifting sensors, careless stance", 6, 12, 0, true, 9);
        minutes(seed, "the compass suddenly recalibrates", 1, 12, 40, true, 10);
        minutes(seed, "a phone without a compass", 2, 10, 0, false, 10);
        background(seed);
        Check.done("bat seed " + seed);
    }
}
