import com.example.boundary.Console;
import com.example.boundary.game.Delivery;
import com.example.boundary.game.Level;
import com.example.boundary.game.Match;
import com.example.boundary.game.Place;
import com.example.boundary.game.Shot;
import com.example.boundary.game.Swing;
import com.example.boundary.scene.RemoteBat;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Choosing the stadium, the time of day and the pitch of a quick match, and what the pitch does: PlaceTest seed */
public class PlaceTest {
    static final double DT = 1000 / 60.0;
    static double t;

    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]);
        System.out.println("PlaceTest seed " + seed);
        choose(seed);
        remote();
        ball(seed * 1000);
        turn(seed * 1000 + 100);
        fair(seed * 1000 + 200);
        Check.done("places seed " + seed);
    }

    static boolean at(Match m, int ground, int light, int pitch) {
        Place p = m.place();
        return p.home.number == ground && p.light == light && p.pitch == pitch;
    }

    static void until(Match m, Bot b, Match.Phase p) {
        int guard = 0;
        while (m.phase() != p) {
            t += DT;
            m.update(t);
            if (b != null) {
                b.tick(t);
            }
            m.drainEvents();
            if (guard++ > 400000) {
                throw new IllegalStateException("stuck in " + m.phase());
            }
        }
    }

    // ------------------------------------------------------------- choosing
    static void choose(long seed) {
        Match m = new Match(new Random(seed));
        m.loadLadder("230000000000:2");
        String ladder = m.ladder().save();
        m.setLevels(false);
        int n = 0, right = 0, fixed = 0, kept = 0;
        for (int g = 1; g <= Level.COUNT; g++) {
            for (int l = 0; l < Place.LIGHT.length; l++) {
                for (int p = 0; p < Place.PITCH.length; p++) {
                    m.setGround(g);
                    m.setLight(l);
                    m.setPitch(p);
                    right += at(m, g, l, p) && m.level() == null ? 1 : 0;
                    m.start();
                    until(m, null, n % 2 == 0 ? Match.Phase.READY : Match.Phase.DELIVERY);
                    m.setGround(g % Level.COUNT + 1);
                    m.setLight((l + 1) % 4);
                    m.setPitch((p + 1) % 4);
                    fixed += at(m, g, l, p) && m.quickGround() == g ? 1 : 0;
                    m.toLobby();
                    kept += at(m, g, l, p) ? 1 : 0;
                    n++;
                }
            }
        }
        Check.that("R12", "any stadium at any time of day on any pitch can be chosen for a quick match", n == 192 && right == n, right + " of " + n + " ways");
        Check.that("R12", "nothing changes in the middle of a match, and the choice is still there afterwards", fixed == n && kept == n, fixed + " and " + kept + " of " + n);

        m.setGround(0);
        m.setLight(-3);
        m.setPitch(-1);
        boolean low = at(m, 1, 0, 0);
        m.setGround(99);
        m.setLight(17);
        m.setPitch(4);
        Check.that("R12", "a choice that does not exist gives the nearest one that does", low && at(m, 12, 3, 3), "");

        m.setGround(9);
        m.setLight(Level.DAY);
        m.setPitch(Level.GREEN);
        int own = 0;
        for (int v = 1; v <= Level.COUNT; v++) {
            m.loadLadder("333333333333:" + v);
            m.setLevels(true);
            own += at(m, v, Level.get(v).light, Level.get(v).pitch) ? 1 : 0;
        }
        m.loadLadder(ladder);
        m.setLevels(false);
        boolean back = at(m, 9, Level.DAY, Level.GREEN);
        Bot b = new Bot(m, seed, 25, 0.9, false, 0);
        m.setOvers(2);
        m.start();
        until(m, b, Match.Phase.FINISHED);
        boolean result = at(m, 9, Level.DAY, Level.GREEN) && m.ladder().save().equals(ladder);
        m.again();
        Check.that("R12", "levels keep their own stadium, time and pitch; a quick match leaves progress alone", own == Level.COUNT && back && result && at(m, 9, Level.DAY, Level.GREEN), own + " of " + Level.COUNT + " levels");
    }

    // ------------------------------------------------------------- with the TV remote alone
    static void remote() {
        Match m = new Match(new Random(3));
        m.setLevels(false);
        LevelTest.Remote r = new LevelTest.Remote();
        Console c = new Console(m, new RemoteBat(), r);
        String[] item = {"ground", "light", "pitch"};
        int[] many = {Level.COUNT, Place.LIGHT.length, Place.PITCH.length};
        boolean ok = true;
        String say = "";
        for (int i = 0; i < 3; i++) {
            r.item = item[i];
            int first = m.place().key();
            Set<Integer> seen = new HashSet<Integer>();
            for (int k = 0; k < many[i]; k++) {
                c.key(k == 0 && i == 1 ? Console.OK : Console.RIGHT, false);           // OK goes on to the next as well
                seen.add(m.place().key());
            }
            ok &= seen.size() == many[i] && m.place().key() == first;
            c.key(Console.LEFT, false);
            int before = m.place().key();
            for (int k = 1; k < many[i]; k++) {
                c.key(Console.LEFT, false);
            }
            ok &= before != first && m.place().key() == first;
            say += (i == 0 ? "" : ", ") + seen.size() + " " + item[i];
        }
        Check.that("R12", "the TV remote goes through every stadium, time and pitch, both ways round", ok && r.saves >= 2 * (12 + 4 + 4), say);
    }

    // ------------------------------------------------------------- what the pitch does
    static void ball(long seed) {
        double[][] spin = new double[4][2], seam = new double[4][2], rise = new double[4][2], pace = new double[4][2];
        int[] spinners = new int[4], fast = new int[4], told = new int[4];
        for (int p = 0; p < 4; p++) {
            for (int g = 0; g < 90; g++) {
                Match m = new Match(new Random(seed + g));
                m.setLevels(false);
                m.setPitch(p);
                m.setGround(1 + g % 12);
                m.setOvers(g % 3 == 0 ? 10 : 5);
                Bot b = new Bot(m, seed + g, 55, 0.4, false, 0.2f);
                m.start();
                int balls = -1, log = 0;
                while (m.phase() != Match.Phase.FINISHED) {
                    t += DT;
                    m.update(t);
                    b.tick(t);
                    m.drainEvents();
                    if (m.phase() == Match.Phase.DELIVERY && m.balls() != balls) {
                        balls = m.balls();
                        Delivery d = m.delivery();
                        if (d.bounces && d.style == Delivery.SPIN && !d.variety.equals("ARM BALL")) {
                            add(spin[p], Math.abs(d.moved));
                        }
                        if (d.bounces && d.style == Delivery.PACE) {
                            add(seam[p], Math.abs(d.moved));
                            add(pace[p], d.kph);
                            if (d.length.equals("GOOD LENGTH")) {
                                add(rise[p], d.batY);
                            }
                        }
                        if (balls % 6 == 0) {
                            spinners[p] += d.style == Delivery.SPIN ? 1 : 0;
                            fast[p] += d.style == Delivery.SPIN ? 0 : 1;
                        }
                    }
                    if (m.phase() == Match.Phase.DEAD && m.log().size() > log) {
                        log = m.log().size();
                        told[p] += m.detail().contains("spin.") || m.detail().contains("darted") || m.detail().contains("turned") ? 1 : 0;
                    }
                }
            }
        }
        double dry = mean(spin[Level.DRY]) / mean(spin[Level.TRUE]), green = mean(seam[Level.GREEN]) / mean(seam[Level.TRUE]);
        double up = mean(rise[Level.HARD]) - mean(rise[Level.TRUE]), quick = mean(pace[Level.HARD]) - mean(pace[Level.TRUE]);
        Check.that("R12", "dry turns more, green darts about more, hard is quicker and bounces higher", dry > 1.25 && green > 1.8 && up > 0.06 && quick > 2,
                String.format("spin %.0f cm against %.0f, seam %.0f cm against %.0f, bounce %+.0f cm, %+.0f km/h", 100 * mean(spin[Level.DRY]), 100 * mean(spin[Level.TRUE]),
                        100 * mean(seam[Level.GREEN]), 100 * mean(seam[Level.TRUE]), 100 * up, quick));
        double[] share = new double[4];
        for (int p = 0; p < 4; p++) {
            share[p] = 100.0 * spinners[p] / (spinners[p] + fast[p]);
        }
        Check.that("R12", "the other side picks its bowlers to suit the pitch", share[Level.DRY] > share[Level.TRUE] + 8 && share[Level.TRUE] > share[Level.GREEN] + 8,
                String.format("spin bowls %.0f%% of overs when dry, %.0f%% when true, %.0f%% when green", share[Level.DRY], share[Level.TRUE], share[Level.GREEN]));
        Check.that("R12", "the screen says so when it was the pitch that beat the batter", told[Level.DRY] > told[Level.TRUE] && told[Level.GREEN] > told[Level.HARD] && told[Level.DRY] > 10 && told[Level.GREEN] > 10,
                told[Level.DRY] + " times when dry, " + told[Level.GREEN] + " when green, " + told[Level.TRUE] + " when true");
    }

    static void add(double[] s, double v) {
        s[0] += v;
        s[1]++;
    }

    static double mean(double[] s) {
        return s[0] / s[1];
    }

    /** The same ball met just as well, once playing with the turn and once against it. */
    static void turn(long seed) throws Exception {
        Method bowl = Delivery.class.getDeclaredMethod("bowl", int.class, int.class, float.class, float.class, int.class, Random.class);
        bowl.setAccessible(true);
        Random r = new Random(seed);
        double[] with = new double[2], against = new double[2], still = new double[2];
        int n = 0;
        for (int i = 0; i < 60000 && n < 700; i++) {
            int hand = i % 2 == 0 ? 1 : -1;
            Delivery d = (Delivery) bowl.invoke(null, i % 3 == 0 ? Delivery.PACE : Delivery.SPIN, hand, 1f, 1f, i % 3 == 0 ? Level.GREEN : Level.DRY, r);
            float x = d.batX * hand, move = d.moved * hand;
            if (!d.bounces || x < 0.02f || x > 0.15f || d.batY < 0.2f || d.batY > 0.85f) {
                continue;                                    // a ball that suits a stroke to either side
            }
            boolean big = Math.abs(move) > (d.spin ? 0.28f : 0.17f);
            if (!big && Math.abs(move) > 0.05f) {
                continue;
            }
            for (int side = -1; side <= 1; side += 2) {
                double q = 0;
                for (int k = 0; k < 6; k++) {
                    q += Shot.play(d, Swing.of(0, 11, side * 32 * hand, 4, 0.9f), 0, hand, 13f, 15f, Shot.Windows.of(1f, false), false, r).quality / 6;
                }
                add(!big ? still : side > 0 == move > 0 ? with : against, q);
            }
            n += big ? 1 : 0;
        }
        Check.that("R12", "playing with the turn pays, playing against it costs", mean(with) > mean(against) + 0.15 && mean(still) > mean(with) - 0.02 && n >= 700,
                String.format("strike %.0f%% clean with it, %.0f%% against it, %.0f%% when the ball goes straight on", 100 * mean(with), 100 * mean(against), 100 * mean(still)));
    }

    /** Wherever it is played, the target suits the pitch. */
    static void fair(long seed) {
        int n = 260;
        double[] win = new double[4], target = new double[4];
        for (int p = 0; p < 4; p++) {
            for (int g = 0; g < n; g++) {
                Match m = new Match(new Random(seed + g));
                m.setLevels(false);
                m.setPitch(p);
                m.setGround(1 + g % 12);
                m.setLight(g % 4);
                Bot b = new Bot(m, seed + g, 55, 0.7, false, 0.2f);
                m.start();
                target[p] += m.target() / (double) n;
                until(m, b, Match.Phase.FINISHED);
                win[p] += m.won() ? 100.0 / n : 0;
            }
        }
        boolean ok = true;
        String say = "";
        for (int p = 0; p < 4; p++) {
            ok &= win[p] > 50 && win[p] < 90 && Math.abs(win[p] - win[0]) < 15;
            say += (p == 0 ? "" : ", ") + Place.PITCH[p].toLowerCase() + " " + Math.round(win[p]) + "% chasing " + Math.round(target[p]);
        }
        Check.that("R12", "a quick match is a fair chase on every pitch", ok, "an average player wins: " + say);
    }
}
