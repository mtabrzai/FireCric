import com.example.boundary.Console;
import com.example.boundary.game.Ladder;
import com.example.boundary.game.Level;
import com.example.boundary.game.Match;
import com.example.boundary.game.Shot;
import com.example.boundary.scene.RemoteBat;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Moving up through the levels, checked over thousands of balls at high speed: LevelTest seed */
public class LevelTest {
    static final double DT = 1000 / 60.0;
    static double t;

    public static void main(String[] a) throws Exception {
        long seed = a.length > 0 ? Long.parseLong(a[0]) : 1;
        System.out.println("LevelTest seed " + seed);
        table();
        written();
        locks();
        climb(seed * 1000);
        curve(seed * 1000 + 300);
        save();
        overs(seed * 1000 + 600);
        Check.done("levels seed " + seed);
    }

    /** A match on this level, with everything below it won. */
    static Match at(int level, long seed) {
        Match m = new Match(new Random(seed));
        StringBuilder won = new StringBuilder();
        for (int i = 1; i <= Level.COUNT; i++) {
            won.append(i < level ? '1' : '0');
        }
        m.loadLadder(won + ":" + level);
        m.setLevels(true);
        return m;
    }

    /** Plays the match that has just begun to its end; a null bot never moves the bat. */
    static int sixes, fours;

    static void play(Match m, Bot b) {
        int guard = 0;
        sixes = fours = 0;
        while (m.phase() != Match.Phase.FINISHED && guard++ < 400000) {
            t += DT;
            m.update(t);
            if (b != null) {
                b.tick(t);
            }
            for (Match.Ev e : m.drainEvents()) {
                sixes += e.type == Match.EV_SIX ? 1 : 0;
                fours += e.type == Match.EV_FOUR ? 1 : 0;
            }
        }
        if (guard >= 400000) {
            throw new IllegalStateException("stuck on level " + m.level());
        }
    }

    // ------------------------------------------------------------- what the levels are
    static void table() {
        Set<String> names = new HashSet<String>(), grounds = new HashSet<String>();
        Set<Integer> styles = new HashSet<Integer>();
        boolean harder = true, told = true, longer = true, places = true;
        int most = 0;
        for (int i = 1; i <= Level.COUNT; i++) {
            Level v = Level.get(i), w = Level.get(Math.max(1, i - 1));
            names.add(v.rival);
            grounds.add(v.ground);
            int fresh = 0;
            for (int o = 0; o < v.overs; o++) {
                fresh += styles.add(v.style(o)) ? 1 : 0;
            }
            most = Math.max(most, i == 1 ? 0 : fresh);
            told &= i == 1 || fresh == 0 || v.lesson.startsWith("New:");
            harder &= i == 1 || v.skill > w.skill && v.pace >= w.pace;
            longer &= v.overs >= w.overs && v.target > (i == 1 ? 0 : w.target);
            places &= v.venue >= w.venue;
        }
        Check.that("R11", "12 levels, each with its own ground and side to beat", Level.COUNT == 12 && names.size() == 12 && grounds.size() == 12, Level.COUNT + " levels");
        Check.that("R11", "every level bowls, fields and sets a target harder than the last", harder && longer && places, "targets " + Level.get(1).target + " to " + Level.get(12).target);
        Check.that("R11", "new kinds of bowling come one at a time, with a word of advice", most == 1 && told && styles.size() == 5, styles.size() + " kinds");
    }

    /** The table in requirement.md must say what the game does. */
    static void written() throws Exception {
        int same = 0;
        for (String l : new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("requirement.md")), "UTF-8").split("\n")) {
            String[] c = l.trim().split("\\s*\\|\\s*");
            if (c.length >= 5 && c[1].matches("\\d+")) {
                Level v = Level.get(Integer.parseInt(c[1]));
                same += c[2].equalsIgnoreCase(v.ground) && c[3].equalsIgnoreCase(v.rival) && c[4].equals(v.target + " from " + v.balls()) ? 1 : 0;
            }
        }
        Check.that("R11", "the levels are as written in requirement.md", same == Level.COUNT, same + " of " + Level.COUNT);
    }

    // ------------------------------------------------------------- closed levels stay closed
    static class Remote implements Console.Screen {
        String item = "start";
        int saves;

        @Override
        public boolean hasMenu() {
            return true;
        }

        @Override
        public String focused() {
            return item;
        }

        @Override
        public void move(int d) {
        }

        @Override
        public void lost(String who) {
        }

        @Override
        public void aim(boolean remotePlaying, float deg, boolean loft) {
        }

        @Override
        public void address(String ip) {
        }

        @Override
        public void refresh() {
        }

        @Override
        public void click() {
        }

        @Override
        public void save() {
            saves++;
        }
    }

    static void locks() {
        Match m = new Match(new Random(1));
        m.setLevels(true);
        int refused = 0;
        for (int i = 2; i <= Level.COUNT; i++) {
            refused += !m.chooseLevel(i) && m.level().number == 1 ? 1 : 0;
        }
        refused += m.chooseLevel(0) || m.chooseLevel(13) || m.chooseLevel(-1) ? 0 : 1;
        Remote r = new Remote();
        Console c = new Console(m, new RemoteBat(), r);
        r.item = "stage";
        boolean stays = true;
        for (int i = 0; i < 15; i++) {
            c.key(i % 3 == 0 ? Console.LEFT : Console.RIGHT, false);
            stays &= m.level().number == 1;
        }
        Check.that("R11", "only level 1 is open at first, from the menu, the remote or a phone", refused == Level.COUNT && stays, "");
        m.loadLadder("321200000000:2");
        Set<Integer> seen = new HashSet<Integer>();
        for (int i = 0; i < 12; i++) {
            c.key(Console.RIGHT, false);
            seen.add(m.level().number);
        }
        Check.that("R11", "the remote steps through all open levels and no others", seen.size() == 5 && seen.contains(1) && seen.contains(5), seen + " with four won");
        r.item = "mode";
        c.key(Console.OK, false);
        boolean quick = !m.levels() && m.level() == null;
        r.item = "overs";
        c.key(Console.RIGHT, false);
        c.key(Console.RIGHT, false);
        boolean own = m.overs() == m.quickOvers();
        r.item = "mode";
        c.key(Console.OK, false);
        Check.that("R11", "a quick match with your own overs and bowling is still there", quick && own && m.levels() && m.level() != null && r.saves > 10, "");
    }

    // ------------------------------------------------------------- the climb
    static void climb(long seed) {
        Match m = new Match(new Random(seed));
        m.setLevels(true);
        // someone who never swings must not get anywhere
        m.start();
        play(m, null);
        boolean shut = !m.won() && !m.canGoOn() && !m.onward() && m.ladder().highest() == 1 && m.starsWon() == 0;
        Check.that("R11", "losing does not open the next level", shut && m.phase() == Match.Phase.FINISHED, "scored " + m.runs() + " chasing " + m.target());
        m.again();
        Check.that("R11", "TRY AGAIN plays the same level", m.level().number == 1 && m.phase() == Match.Phase.INTRO && m.target() == Level.get(1).target, "");

        Bot b = new Bot(m, seed + 1, 28, 0.9, false, 0);
        int tries = 0, wins = 0;
        StringBuilder bad = new StringBuilder(), way = new StringBuilder();
        while (tries++ < 300) {
            int n = m.level().number, top = m.ladder().highest();
            String before = m.ladder().digits();
            play(m, b);
            if (!m.won()) {
                if (m.canGoOn() || !m.ladder().digits().equals(before)) {
                    bad.append(" lost but moved from ").append(n);
                }
                m.again();
                if (m.level().number != n) {
                    bad.append(" again changed ").append(n);
                }
                continue;
            }
            wins++;
            way.append(way.length() == 0 ? "" : ", ").append(m.starsWon());
            // the stars, worked out afresh from what happened
            boolean[] want = {true, earned(m, 1), earned(m, 2)};
            for (int i = 0; i < 3; i++) {
                if (m.star(i) != want[i]) {
                    bad.append(" star ").append(i).append(" on level ").append(n);
                }
            }
            if (m.ladder().stars(n) != m.starsWon()) {
                bad.append(" stars not kept on ").append(n);
            }
            if (m.ladder().highest() != Math.min(Level.COUNT, Math.max(top, n + 1)) || n < Level.COUNT && !m.openedNew()) {
                bad.append(" next not opened after ").append(n);
            }
            if (n == Level.COUNT) {
                break;
            }
            if (!m.canGoOn() || !m.onward() || m.level().number != n + 1 || m.phase() != Match.Phase.INTRO || m.runs() + m.wickets() + m.balls() != 0 || m.starsWon() != 0) {
                bad.append(" could not go on from ").append(n);
                break;
            }
        }
        boolean top = wins == Level.COUNT && m.headline().equals("CHAMPIONS") && !m.canGoOn() && m.ladder().complete();
        Check.that("R11", "winning a match opens the next level, all the way to the final", top && bad.length() == 0, wins + " levels won in " + tries + " matches" + bad);
        Check.that("R11", "one star for winning, two more for the level's own goals", bad.length() == 0 && m.ladder().total() > Level.COUNT, "stars per level: " + way);

        // an old level can be played again, and a worse result does not take stars away
        m.toLobby();
        m.loadLadder("333333333333:4");
        m.chooseLevel(4);
        m.start();
        play(m, null);
        Check.that("R11", "an earlier level can be played again without losing its stars", m.level().number == 4 && !m.won() && m.ladder().stars(4) == 3 && m.ladder().total() == 36, "");
    }

    /** Whether goal i was met, from the events and the log rather than the game's own counters. */
    static boolean earned(Match m, int i) {
        String g = m.level().goal(i).text();
        int out = 0;
        List<String> log = m.log();
        for (String s : log) {
            out += s.equals("W") ? 1 : 0;
        }
        int n = 1;
        for (String w : g.split(" ")) {
            if (w.matches("\\d+")) {
                n = Integer.parseInt(w);
            }
        }
        if (g.contains("wicket")) {
            return out <= n;
        } else if (g.contains("to spare")) {
            return m.level().overs * 6 - log.size() >= n;
        } else if (g.contains("four")) {
            return fours >= n;
        } else if (g.contains("six")) {
            return sixes >= n;
        } else if (g.contains("quarter")) {
            Set<String> q = new HashSet<String>();
            for (float[] w : m.wagon()) {
                if (w[3] > 0) {
                    double d = Math.toRadians(w[0]);
                    q.add((Math.sin(d) >= 0) + "/" + (Math.cos(d) > 0));
                }
            }
            return q.size() >= n;
        }
        throw new IllegalStateException("unknown goal " + g);
    }

    // ------------------------------------------------------------- how hard they are
    static void curve(long seed) {
        int n = 260, ties = 0, wrong = 0;
        double[] win = new double[Level.COUNT + 1];
        double[] minutes = new double[2];
        double[][] turn = new double[4][2], seam = new double[4][2], rise = new double[4][2];
        StringBuilder say = new StringBuilder();
        double react = 9, perfect = 999;
        boolean quicker = true, applied = true;
        for (int v = 1; v <= Level.COUNT; v++) {
            Level lv = Level.get(v);
            for (int g = 0; g < n; g++) {
                Match m = at(v, seed + v * 1000 + g);
                Bot b = new Bot(m, seed + g, 55, 0.7, false, 0.2f);
                m.start();
                applied &= m.level() == lv && m.overs() == lv.overs && m.target() == lv.target && m.maxWickets() == lv.wickets;
                if (g == 0) {
                    float vis = m.visibleTime() - (m.delivery().spin ? 0.24f : 0f), w = Shot.Windows.of(m.skill(), true).perfect;
                    quicker &= vis < react && w < perfect;
                    react = vis;
                    perfect = w;
                }
                double t0 = t;
                int guard = 0;
                Match.Phase was = null;
                while (m.phase() != Match.Phase.FINISHED && guard++ < 400000) {
                    t += DT;
                    m.update(t);
                    b.tick(t);
                    m.drainEvents();
                    if (m.phase() == Match.Phase.READY && was != Match.Phase.READY) {
                        applied &= m.delivery().style == lv.style(m.balls() / 6);
                        measure(m, lv.pitch, turn, seam, rise);
                    }
                    was = m.phase();
                }
                win[v] += m.won() ? 100.0 / n : 0;
                minutes[0] += (t - t0) / 60000;
                minutes[1]++;
                ties += m.tied() ? 1 : 0;
                wrong += m.won() != (m.ladder().highest() > v || v == Level.COUNT && m.ladder().complete()) ? 1 : 0;
            }
            say.append(v == 1 ? "" : " ").append(Math.round(win[v]));
        }
        double jump = -99;
        for (int v = 2; v <= Level.COUNT; v++) {
            jump = Math.max(jump, win[v] - win[v - 1]);
        }
        double a = 0, b = 0, c = 0;
        for (int v = 1; v <= 4; v++) {
            a += win[v] / 4;
            b += win[v + 4] / 4;
            c += win[v + 8] / 4;
        }
        Check.that("R11", "each level plays with its own overs, target, wickets and bowling", applied, Level.COUNT * n + " matches");
        Check.that("R11", "levels get steadily harder", win[1] >= 90 && win[12] >= 12 && win[12] <= 60 && jump < 14 && a > b + 8 && b > c + 8, "an average player wins " + say + " % of the time");
        Check.that("R11", "less time to react and a finer sense of timing needed at every level", quicker, String.format("%.2f s down to %.2f s from hand to bat", at(1, 1).visibleTime(), react));
        Check.that("R11", "only a win counts: not a loss, not a tie", wrong == 0 && ties > 0, ties + " ties among " + Level.COUNT * n + " matches");
        double dry = turn[Level.DRY][0] / turn[Level.DRY][1] / (turn[Level.TRUE][0] / turn[Level.TRUE][1]);
        double green = seam[Level.GREEN][0] / seam[Level.GREEN][1] / (seam[Level.TRUE][0] / seam[Level.TRUE][1]);
        double hard = rise[Level.HARD][0] / rise[Level.HARD][1] - rise[Level.TRUE][0] / rise[Level.TRUE][1];
        Check.that("R11", "a dry pitch turns more, a green one moves more, a hard one bounces higher", dry > 1.15 && green > 1.3 && hard > 0.05,
                String.format("spin %.0f%%, seam %.0f%%, bounce %+.0f cm", dry * 100, green * 100, hard * 100));
        Check.that("R11", "a level takes a few minutes", minutes[0] / minutes[1] > 1 && minutes[0] / minutes[1] < 7, String.format("%.1f minutes on average", minutes[0] / minutes[1]));
    }

    /** What the pitch did to this ball: sideways turn for spin and pace, and height at the bat. */
    static void measure(Match m, int pitch, double[][] turn, double[][] seam, double[][] rise) {
        com.example.boundary.game.Delivery d = m.delivery();
        if (!d.bounces) {
            return;
        }
        int i = d.path.firstBounce;
        float dt = com.example.boundary.game.BallPath.DT;
        double before = (d.path.x[i - 2] - d.path.x[i - 10]) / (8 * dt), after = (d.path.x[i + 9] - d.path.x[i + 1]) / (8 * dt);
        double[] q = d.spin ? turn[pitch] : seam[pitch];
        q[0] += Math.abs(after - before);
        q[1]++;
        if (!d.spin && d.length.equals("GOOD LENGTH")) {
            rise[pitch][0] += d.batY;
            rise[pitch][1]++;
        }
    }

    // ------------------------------------------------------------- remembered
    static void save() {
        Match m = new Match(new Random(5));
        m.setLevels(true);
        m.loadLadder("321300000000:3");
        String s = m.ladder().save();
        Ladder l = new Ladder();
        l.load(s);
        boolean same = l.save().equals(s) && l.stars(4) == 3 && l.highest() == 5 && l.chosen() == 3 && l.total() == 9;
        String[] junk = {null, "", ":", "x", "4:1", "9999", "-1", "321:99", "00300:3", "3x3:2", "33333333333333333:12", ":::", "3:abc"};
        boolean safe = true;
        for (String j : junk) {
            Ladder q = new Ladder();
            q.load(j);
            safe &= q.isOpen(1) && q.isOpen(q.chosen()) && q.highest() >= 1 && q.highest() <= Level.COUNT;
        }
        Check.that("R11", "progress can be kept and read back", same, s);
        Check.that("R11", "damaged saved progress never breaks the game", safe, junk.length + " bad examples");
    }

    // ------------------------------------------------------------- the innings, over by over
    static void overs(long seed) {
        int wrong = 0, mixed = 0, n = 60, balls = 0;
        for (int g = 0; g < n; g++) {
            Match m = new Match(new Random(seed + g));
            m.setLevels(false);
            m.setAutoRun(false);
            m.setOvers(5);
            Bot b = new Bot(m, seed + g, 25, 1, true, 1f);
            m.start();
            int runs = 0, seen = 0, guard = 0;
            int[] want = new int[m.overs()];
            while (m.phase() != Match.Phase.FINISHED && guard++ < 400000) {
                t += DT;
                m.update(t);
                b.tick(t);
                m.drainEvents();
                if (m.log().size() > seen) {
                    int got = m.runs() - runs;
                    mixed += got > 0 && m.lastSymbol().equals("W") ? 1 : 0;
                    want[seen / 6] += got;
                    runs = m.runs();
                    seen++;
                }
            }
            balls += seen;
            for (int o = 0; o < m.overs(); o++) {
                wrong += m.overRuns(o) == want[o] ? 0 : 1;
            }
            wrong += m.oversBowled() == (seen + 5) / 6 && m.styleOf(0).equals("PACE") && m.styleOf(1).equals("SPIN") ? 0 : 1;
        }
        Check.that("R6", "the over-by-over list adds up, run-outs included", wrong == 0 && mixed > 0, balls + " balls, " + mixed + " run-outs after a completed run");
    }
}
