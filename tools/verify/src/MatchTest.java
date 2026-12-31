import com.example.boundary.game.Match;
import com.example.boundaryremote.Brain;

import java.util.Random;

/**
 * Whole matches in real time: simulated people swing simulated phones, the phone app reads the
 * sensors, and the TV app bowls, fields and keeps score. Modes: one, partners, compass, still.
 */
public class MatchTest {
    static Tv tv;
    static int port;

    static Person join(int slot, long seed, String name) {
        final Person p = new Person(tv.m, slot, seed, name);
        p.begin();
        p.brain.resume("Living Room TV", "127.0.0.1", port, "482615");
        Tv.wait(10, new Tv.Until() {
            @Override
            public boolean yes() {
                return p.brain.screen() == Brain.MENU;
            }
        });
        return p;
    }

    static boolean finish(final double minutes) {
        return Tv.wait(minutes * 60, new Tv.Until() {
            @Override
            public boolean yes() {
                return tv.m.phase() == Match.Phase.FINISHED;
            }
        });
    }

    public static void main(String[] a) throws Exception {
        String mode = a[0];
        long seed = Long.parseLong(a[1]);
        Random r = new Random(seed * 31 + mode.hashCode());
        LinkTest.phoneOnFor(60000 + r.nextDouble() * 86400000.0);
        port = 20000 + r.nextInt(12000);
        tv = new Tv(seed, port, port + 1, "482615");
        tv.m.setGround(1 + r.nextInt(12));
        tv.m.setLight(r.nextInt(4));
        tv.m.setPitch(r.nextInt(4));
        com.example.boundary.game.Place at = tv.m.place();
        System.out.println("MatchTest " + mode + " seed " + seed + ": " + at.home.ground + ", " + com.example.boundary.game.Place.LIGHT[at.light] + ", " + com.example.boundary.game.Level.PITCH[at.pitch]);
        if (mode.equals("one")) {
            one(seed);
        } else if (mode.equals("partners")) {
            partners(seed);
        } else if (mode.equals("compass")) {
            compass(seed, a.length > 2 ? Integer.parseInt(a[2]) : 36);
        } else {
            still(seed);
        }
        Check.done("match " + mode + " seed " + seed);
    }

    /** One player, auto run. */
    static void one(long seed) {
        final Person p = join(0, seed, "Alice");
        p.brain.tap("set:overs:2");
        p.brain.tap("set:level:0");
        p.brain.tap("set:run:auto");
        Person.nap(300);
        p.brain.tap("start");
        boolean end = finish(4);
        Match m = tv.m;
        Check.that("R6", "a full chase plays to a result", end, m.headline() + ", " + m.detail());
        boolean fair = m.won() == (m.runs() >= m.target()) && (m.won() || m.wickets() >= m.maxWickets() || m.balls() == m.overs() * 6);
        Check.that("R6", "the result matches the score", fair, m.runs() + "/" + m.wickets() + " chasing " + m.target() + " in " + m.oversText());
        int hit = 0;
        double t = 0;
        for (double[] s : p.played) {
            hit += s[4] > 0 ? 1 : 0;
            t += Math.abs(s[3]);
        }
        int n = p.played.size();
        Check.that("R3", "almost every real swing reaches the ball in the game", n >= m.balls() - 2 && n > 3, n + " swings read in " + m.balls() + " balls");
        Check.that("R3", "timing on the TV agrees with the person's timing", t / Math.max(1, n) < 45, String.format("average %.0f ms from perfect (person's own error is about 20)", t / Math.max(1, n)));
        Check.that("R3", "the phone buzzes when bat meets ball", p.buzzed(Brain.BUZZ_HIT) + p.buzzed(Brain.BUZZ_EDGE) >= hit && hit > 0, p.buzzed(Brain.BUZZ_HIT) + " hits felt");
        Tv.wait(5, new Tv.Until() {
            @Override
            public boolean yes() {
                return p.brain.get("screen").equals("FINISHED");
            }
        });
        Check.that("R6", "the phone shows the result", p.brain.get("screen").equals("FINISHED") && !p.brain.get("headline").isEmpty(), p.brain.get("headline"));
        p.brain.tap("again");
        boolean again = Tv.wait(3, new Tv.Until() {
            @Override
            public boolean yes() {
                return tv.m.phase() == Match.Phase.INTRO && tv.m.runs() == 0;
            }
        });
        Check.that("R6", "PLAY AGAIN starts a fresh chase", again, "");
    }

    /** Two partners, tapping their own runs. */
    static void partners(long seed) {
        Person p = join(0, seed, "Alice"), q = join(1, seed + 500, "Bob");
        p.greed = 0.55f;
        q.greed = 0.35f;
        p.brain.tap("set:overs:2");
        p.brain.tap("set:level:0");
        p.brain.tap("set:run:manual");
        Person.nap(300);
        q.brain.tap("start");
        int matches = 0, called = 0, ran = 0, outs = 0;
        boolean ends = true;
        while (matches < 3 && ends && (matches == 0 || p.played.isEmpty() || q.played.isEmpty() || ran == 0)) {
            ends = finish(4.5);
            matches++;
            called = tv.count(Match.EV_RUN_CALL);
            ran = tv.count(Match.EV_RUN);
            outs += tv.m.runOuts();
            if (ends && (p.played.isEmpty() || q.played.isEmpty() || ran == 0)) {
                p.brain.tap("again");
                Person.nap(500);
            }
        }
        Check.that("R7", "two players finish a chase as partners", ends && tv.m.players() == 2, tv.m.headline() + ", " + tv.m.runs() + "/" + tv.m.wickets() + " chasing " + tv.m.target());
        Check.that("R7", "both of them get to bat", !p.played.isEmpty() && !q.played.isEmpty(), p.played.size() + " and " + q.played.size() + " balls");
        Check.that("R4", "RUN on the phone makes the batters run", called > 0 && ran > 0, called + " calls, " + ran + " runs, " + outs + " run-outs");
        Check.that("R4", "fielders throw the ball in", tv.count(Match.EV_THROW) > 0, tv.count(Match.EV_THROW) + " throws");
    }

    /** Swings at every point of the compass in turn: does the ball go where the bat goes? */
    static void compass(long seed, int balls) {
        Person p = join(0, seed, "Alice");
        p.sigma = 12;
        p.brain.tap("set:overs:5");
        p.brain.tap("set:level:0");
        p.brain.tap("set:run:auto");
        Person.nap(300);
        p.brain.tap("start");
        double[] want = {0, 30, 60, 90, 120, 172, -172, -120, -90, -60, -30, 15};
        int[] good = new int[want.length], tried = new int[want.length];
        double off = 0;
        int n = 0, seen = 0;
        double until = com.example.boundaryremote.SessionClient.now() + balls * 13000.0;
        while (seen < balls && com.example.boundaryremote.SessionClient.now() < until) {
            p.aim = new double[]{want[seen % want.length], seen % 3 == 0 ? 24 : 6};
            if (tv.m.phase() == Match.Phase.FINISHED) {
                p.brain.tap("again");
                Person.nap(500);
            }
            if (p.played.size() > seen) {
                double[] s = p.played.get(seen);
                int i = seen++ % want.length;
                if (s[4] > 0) {
                    double d = Math.abs(((s[2] - s[0] + 540) % 360 + 360) % 360 - 180);
                    tried[i]++;
                    off += d;
                    n++;
                    good[i] += d < 40 ? 1 : 0;
                }
            }
            Person.nap(20);
        }
        int ways = 0;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < want.length; i++) {
            ways += good[i] > 0 ? 1 : 0;
            b.append((int) want[i]).append(":").append(good[i]).append("/").append(tried[i]).append(" ");
        }
        Check.that("R2", "the ball goes the way the phone was swung, all the way round", ways >= want.length - 2, ways + " of " + want.length + " directions, " + b);
        Check.that("R2", "direction is close to the swing", n > 0 && off / n < 28, String.format("average %.0f deg over %d clean hits", off / Math.max(1, n), n));
    }

    /** Someone who never swings: blocks straight ones, is bowled or beaten otherwise, never scores. */
    static void still(long seed) {
        Person p = join(0, seed, "Statue");
        p.swings = false;
        p.brain.tap("set:overs:2");
        p.brain.tap("set:run:auto");
        Person.nap(300);
        p.brain.tap("start");
        boolean end = finish(4);
        Check.that("R5", "standing still does not score boundaries", end && tv.m.fours() + tv.m.sixes() == 0 && !tv.m.won(), tv.m.runs() + "/" + tv.m.wickets() + ", " + tv.m.headline());
        Check.that("R3", "fidgeting in the stance is not read as a swing", p.played.isEmpty() && tv.count(Match.EV_BEATEN) == 0, tv.count(Match.EV_BEATEN) + " false swings, " + tv.count(Match.EV_BLOCK) + " blocks");
    }
}
