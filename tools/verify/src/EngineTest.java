import com.example.boundary.game.Batter;
import com.example.boundary.game.Fielder;
import com.example.boundary.game.Match;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/** The rules of the game, checked over thousands of balls at high speed: EngineTest seed */
public class EngineTest {
    static final double DT = 1000 / 60.0;

    /** Called after every ball. */
    interface Ball {
        void done(Match m, String result);
    }

    interface Setup {
        void apply(Match m, Bot b);
    }

    /** Called on every frame. */
    interface Frame {
        void at(Match m, double now, List<Match.Ev> ev);
    }

    static int stuck;

    static Match play(long seed, Setup s, Ball ball, Frame frame, double sigma, double sense, boolean manual, float bold) {
        Match m = new Match(new Random(seed));
        Bot b = new Bot(m, seed + 1, sigma, sense, manual, bold);
        m.setAutoRun(!manual);
        if (s != null) {
            s.apply(m, b);
        }
        m.start();
        double t = 0;
        int seen = 0, guard = 0;
        while (m.phase() != Match.Phase.FINISHED && guard++ < 400000) {
            t += DT;
            m.update(t);
            b.tick(t);
            List<Match.Ev> ev = m.drainEvents();
            if (frame != null) {
                frame.at(m, t, ev);
            }
            List<String> l = m.log();
            if (l.size() > seen) {
                seen = l.size();
                if (ball != null) {
                    ball.done(m, l.get(seen - 1));
                }
            }
        }
        stuck += guard >= 400000 ? 1 : 0;
        return m;
    }

    public static void main(String[] a) {
        final long seed = a.length > 0 ? Long.parseLong(a[0]) : 1;
        System.out.println("EngineTest seed " + seed);
        around(seed * 1000);
        strokes(seed * 1000);
        running(seed * 1000);
        chase(seed * 1000);
        partners(seed * 1000);
        field(seed * 1000);
        Check.that("R6", "no match ever gets stuck", stuck == 0, "");
        Check.done("engine seed " + seed);
    }

    static double turn(double a, double b) {
        return Math.abs(((a - b + 540) % 360 + 360) % 360 - 180);
    }

    // ------------------------------------------------------------- R2
    static void around(long seed) {
        int ways = 0, scored = 0;
        double worst = 100;
        for (int k = 0; k < 24; k++) {
            final double az = -180 + k * 15;
            final int[] n = new int[3];
            for (int g = 0; g < 5; g++) {
                play(seed + k * 100 + g, new Setup() {
                    @Override
                    public void apply(Match m, Bot b) {
                        m.setDifficulty(0);
                        b.fixedAz = az;
                        b.fixedEl = Math.abs(az) > 150 ? 50 : 14;
                        b.fixedPower = 13;
                    }
                }, new Ball() {
                    @Override
                    public void done(Match m, String r) {
                        if (m.shot() != null && m.shot().hit && !m.shot().edge && !m.shot().block) {
                            n[0]++;
                            double way = m.hitPath() == null ? m.shot().dirDeg : Math.toDegrees(Math.atan2(m.hitPath().x(0.6f) - m.hitPath().x(0f), -(m.hitPath().z(0.6f) - m.hitPath().z(0f))));
                            n[1] += turn(m.shot().dirDeg, az) < 35 && turn(way, m.shot().dirDeg) < 15 ? 1 : 0;
                            n[2] += r.equals("W") || r.equals("0") ? 0 : 1;
                        }
                    }
                }, null, 15, 1, false, 0);
            }
            double good = 100.0 * n[1] / Math.max(1, n[0]);
            worst = Math.min(worst, good);
            ways += good > 70 ? 1 : 0;
            scored += n[2] > 0 ? 1 : 0;
        }
        Check.that("R2", "a swing in any of 24 directions sends the ball that way", ways == 24, ways + " of 24, worst direction " + Math.round(worst) + "% on line");
        Check.that("R2", "runs can be scored all the way round", scored == 24, scored + " of 24");
    }

    // ------------------------------------------------------------- R5
    static void strokes(long seed) {
        final Map<String, int[]> t = new LinkedHashMap<String, int[]>();     // stroke + length: balls, boundaries, wickets
        final Set<String> names = new TreeSet<String>(), outcomes = new TreeSet<String>();
        final int[] straight = new int[3];
        double[][] plays = {{0, 14}, {-90, 14}, {90, 8}};
        final String[] pn = {"straight bat", "pull", "cut"};
        for (int k = 0; k < 3; k++) {
            final int kk = k;
            final double[] pl = plays[k];
            for (int g = 0; g < 70; g++) {
                play(seed + 7000 + k * 500 + g, new Setup() {
                    @Override
                    public void apply(Match m, Bot b) {
                        m.setOvers(10);
                        m.setAssist(false);
                        b.fixedAz = pl[0];
                        b.fixedEl = pl[1];
                        b.fixedPower = 14;
                    }
                }, new Ball() {
                    @Override
                    public void done(Match m, String r) {
                        String key = pn[kk] + " v " + m.delivery().length;
                        int[] c = t.get(key);
                        if (c == null) {
                            t.put(key, c = new int[3]);
                        }
                        c[0]++;
                        c[1] += r.equals("4") || r.equals("6") ? 1 : 0;
                        c[2] += r.equals("W") ? 1 : 0;
                        if (kk == 0) {
                            straight[0]++;
                            straight[1] += r.equals("4") || r.equals("6") ? 1 : 0;
                            outcomes.add(r);
                        }
                    }
                }, null, 8, 1, false, 0);
            }
        }
        double s = 100.0 * straight[1] / straight[0];
        Check.that("R5", "hitting straight every time does not always go for 4 or 6", s < 60 && s > 10 && outcomes.size() >= 5, Math.round(s) + "% boundaries with near-perfect timing; results seen " + outcomes);
        Check.that("R5", "the pull suits a short ball, not a yorker", rate(t, "pull v SHORT") > 1.8 * rate(t, "pull v YORKER"), Math.round(rate(t, "pull v SHORT")) + "% v " + Math.round(rate(t, "pull v YORKER")) + "% boundaries");
        Check.that("R5", "a straight bat suits a full ball, not a short one", rate(t, "straight bat v FULL") > 1.5 * rate(t, "straight bat v SHORT"), Math.round(rate(t, "straight bat v FULL")) + "% v " + Math.round(rate(t, "straight bat v SHORT")) + "%");
        Check.that("R5", "the cut suits a short ball, not a full one", rate(t, "cut v SHORT") > 1.4 * rate(t, "cut v FULL"), Math.round(rate(t, "cut v SHORT")) + "% v " + Math.round(rate(t, "cut v FULL")) + "%");
        // timing matters
        final int[] good = new int[2], poor = new int[2];
        for (int g = 0; g < 60; g++) {
            final boolean late = g % 2 == 0;
            play(seed + 9000 + g, null, new Ball() {
                @Override
                public void done(Match m, String r) {
                    if (m.shot() != null && m.shot().hit && !m.shot().block) {
                        names.add(m.shot().name);
                        int[] c = Math.abs(m.shot().timingMs) < 45 ? good : Math.abs(m.shot().timingMs) > 95 ? poor : null;
                        if (c != null) {
                            c[0]++;
                            c[1] += r.equals("4") || r.equals("6") ? 1 : 0;
                        }
                    }
                }
            }, null, late ? 95 : 25, 1, false, 0);
        }
        double x = 100.0 * good[1] / Math.max(1, good[0]), y = 100.0 * poor[1] / Math.max(1, poor[0]);
        Check.that("R5", "good timing is rewarded, poor timing is not", x > 1.8 * y, Math.round(x) + "% v " + Math.round(y) + "% boundaries");
        Check.that("R5", "many different strokes are played", names.size() >= 14, names.size() + ": " + names);
    }

    static double rate(Map<String, int[]> t, String k) {
        int[] c = t.get(k);
        return c == null ? 0 : 100.0 * c[1] / c[0];
    }

    // ------------------------------------------------------------- R4
    static void running(long seed) {
        // nobody presses RUN: nobody runs
        final int[] c = new int[8];
        for (int g = 0; g < 20; g++) {
            play(seed + 11000 + g, new Setup() {
                @Override
                public void apply(Match m, Bot b) {
                    m.setAutoRun(false);
                }
            }, new Ball() {
                @Override
                public void done(Match m, String r) {
                    c[0]++;
                    c[1] += r.equals("1") || r.equals("2") || r.equals("3") ? 1 : 0;
                }
            }, null, 25, 1, false, 0);
        }
        Check.that("R4", "manual: no RUN pressed, no run taken", c[1] == 0, c[0] + " balls");
        // someone who always runs gets run out; someone sensible rarely does
        final int[] rash = new int[3], wise = new int[3];
        final double[] gap = new double[2];
        for (int g = 0; g < 60; g++) {
            final int[] n = g % 2 == 0 ? rash : wise;
            final double[] got = {-1};
            play(seed + 12000 + g, null, new Ball() {
                @Override
                public void done(Match m, String r) {
                    n[0]++;
                    n[1] += r.equals("W") && m.headline().equals("RUN OUT") ? 1 : 0;
                    n[2] += r.equals("1") || r.equals("2") || r.equals("3") ? 1 : 0;
                    got[0] = -1;
                }
            }, new Frame() {
                @Override
                public void at(Match m, double now, List<Match.Ev> ev) {
                    for (Match.Ev e : ev) {
                        if (e.type == Match.EV_GATHER) {
                            got[0] = m.running() ? now : -1;
                        } else if (e.type == Match.EV_THROW && got[0] > 0) {
                            gap[0] += now - got[0];
                            gap[1]++;
                            got[0] = -1;
                        }
                    }
                }
            }, 25, 1, true, g % 2 == 0 ? 1f : 0.05f);
        }
        double p = 100.0 * rash[1] / rash[0], q = 100.0 * wise[1] / wise[0];
        Check.that("R4", "manual: rash running gets batters run out", rash[1] > 5 && p > 3 * q, String.format("run out on %.1f%% of balls when rash, %.1f%% when careful", p, q));
        Check.that("R4", "manual: pressing RUN at the right time scores runs", wise[2] > wise[0] * 0.15, wise[2] + " scoring runs in " + wise[0] + " balls");
        Check.that("R4", "fielders throw at once when the batters are running", gap[1] > 20 && gap[0] / gap[1] < 1100, String.format("%.2f s from pick-up to throw", gap[0] / Math.max(1, gap[1]) / 1000));
        // auto run
        final int[] auto = new int[3];
        for (int g = 0; g < 40; g++) {
            play(seed + 13000 + g, null, new Ball() {
                @Override
                public void done(Match m, String r) {
                    auto[0]++;
                    auto[1] += r.equals("W") && m.headline().equals("RUN OUT") ? 1 : 0;
                    auto[2] += r.equals("1") || r.equals("2") || r.equals("3") ? 1 : 0;
                }
            }, null, 30, 1, false, 0);
        }
        Check.that("R4", "auto: the batters take the safe runs themselves", auto[2] > auto[0] * 0.15 && auto[1] <= auto[0] * 0.012, auto[2] + " runs taken, " + auto[1] + " run-outs in " + auto[0] + " balls");
        // GO BACK
        final int[] back = new int[3];
        for (int g = 0; g < 30; g++) {
            final double[] at = {-1};
            play(seed + 14000 + g, new Setup() {
                @Override
                public void apply(Match m, Bot b) {
                    m.setAutoRun(false);
                }
            }, new Ball() {
                @Override
                public void done(Match m, String r) {
                    if (at[0] > 0) {
                        back[0]++;
                        back[1] += r.equals("0") || r.equals("4") || r.equals("6") || r.equals("W") ? 1 : 0;
                    }
                    at[0] = -1;
                }
            }, new Frame() {
                @Override
                public void at(Match m, double now, List<Match.Ev> ev) {
                    if (m.phase() == Match.Phase.INPLAY && at[0] < 0 && m.sinceHit() > 0.5f && m.canRun()) {
                        m.callRun();
                        at[0] = now;
                    } else if (at[0] > 0 && now - at[0] > 500 && m.canGoBack()) {
                        back[2] += m.sendBack() ? 1 : 0;
                    }
                }
            }, 25, 1, false, 0);
        }
        Check.that("R4", "GO BACK turns the batters round and no run counts", back[2] > 20 && back[0] - back[1] <= back[0] * 0.02, back[2] + " turned back, " + (back[0] - back[1]) + " still scored of " + back[0]);
    }

    // ------------------------------------------------------------- R6
    static void chase(long seed) {
        double[] tgt = new double[3];
        int[] won = new int[3];
        int wrong = 0, n = 40, over = 0;
        for (int d = 0; d < 3; d++) {
            final int dd = d;
            for (int g = 0; g < n; g++) {
                Match m = play(seed + 15000 + d * 100 + g, new Setup() {
                    @Override
                    public void apply(Match m, Bot b) {
                        m.setDifficulty(dd);
                    }
                }, null, null, 40, 0.7, false, 0);
                tgt[d] += m.target() / (double) n;
                won[d] += m.won() ? 1 : 0;
                boolean end = m.runs() >= m.target() || m.wickets() == m.maxWickets() || m.balls() == m.overs() * 6;
                boolean right = m.won() == m.runs() >= m.target() && m.tied() == (m.runs() == m.target() - 1) && end;
                wrong += right ? 0 : 1;
                over += m.won() && m.runs() > m.target() + 5 ? 1 : 0;
                int sum = 0;
                for (int o = 0; o < m.overs(); o++) {
                    sum += m.overRuns(o);
                }
                int bat = 0;
                for (Batter b : m.battingOrder()) {
                    bat += b.runs;
                }
                wrong += sum == m.runs() && bat == m.runs() ? 0 : 1;
            }
        }
        Check.that("R6", "every match has a target and the right winner", wrong == 0 && over == 0 && tgt[0] > 10, "120 matches");
        Check.that("R6", "harder levels set bigger targets and are won less often", tgt[0] < tgt[1] && tgt[1] < tgt[2] && won[0] > won[1] && won[1] >= won[2],
                String.format("5 overs, target %.0f / %.0f / %.0f, an average player wins %d%% / %d%% / %d%%", tgt[0], tgt[1], tgt[2], won[0] * 100 / n, won[1] * 100 / n, won[2] * 100 / n));
    }

    // ------------------------------------------------------------- R7
    static void partners(long seed) {
        final int[] c = new int[6];
        for (int g = 0; g < 40; g++) {
            final int[] want = {-1};
            final int[] slots = new int[2];
            play(seed + 16000 + g, new Setup() {
                @Override
                public void apply(Match m, Bot b) {
                    m.setRoster(true, true);
                }
            }, new Ball() {
                @Override
                public void done(Match m, String r) {
                    slots[m.striker().slot]++;
                    c[0]++;
                    want[0] = -1;
                    if (!r.equals("W")) {
                        int k = Integer.parseInt(r);
                        boolean ran = m.ranThisBall() % 2 == 1 && k < 4;
                        boolean over = m.balls() % 6 == 0;
                        want[0] = ran != over ? 1 - m.striker().slot : m.striker().slot;
                    } else {
                        c[4]++;
                    }
                }
            }, new Frame() {
                Match.Phase was = Match.Phase.LOBBY;

                @Override
                public void at(Match m, double now, List<Match.Ev> ev) {
                    if (m.phase() == Match.Phase.READY && was != Match.Phase.READY) {
                        c[1] += m.striker().slot == m.nonStriker().slot ? 1 : 0;
                        if (want[0] >= 0) {
                            c[2]++;
                            c[3] += m.striker().slot == want[0] ? 1 : 0;
                        }
                    }
                    was = m.phase();
                }
            }, 30, 1, false, 0);
            c[5] += slots[0] > 0 && slots[1] > 0 ? 1 : 0;
        }
        Check.that("R7", "partners always stand at opposite ends, each with his own batters", c[1] == 0 && c[4] >= 5, c[0] + " balls, " + c[4] + " wickets");
        Check.that("R7", "they change ends after odd runs and at the end of an over", c[2] > 100 && c[2] == c[3], c[3] + " of " + c[2] + " correct");
        Check.that("R7", "both players get the strike", c[5] >= 36, c[5] + " of 40 matches");
    }

    // ------------------------------------------------------------- R8
    static void field(long seed) {
        final Set<String> plans = new HashSet<String>(), notes = new HashSet<String>();
        final int[] c = new int[4];
        final List<String> bad = new ArrayList<String>();
        for (int g = 0; g < 30; g++) {
            final int gg = g;
            play(seed + 17000 + g, new Setup() {
                @Override
                public void apply(Match m, Bot b) {
                    m.setOvers(gg % 3 == 0 ? 10 : 5);
                    m.setLeftHanded(0, gg % 2 == 1);
                    b.fixedAz = gg % 4 == 0 ? 25 : Double.NaN;
                    b.fixedEl = gg % 4 == 0 ? 26 : Double.NaN;
                }
            }, null, new Frame() {
                Match.Phase was = Match.Phase.LOBBY;

                @Override
                public void at(Match m, double now, List<Match.Ev> ev) {
                    if (m.phase() == Match.Phase.READY && was != Match.Phase.READY) {
                        c[0]++;
                        plans.add(m.fieldName());
                        if (!m.fieldNote().isEmpty()) {
                            notes.add(m.fieldNote());
                        }
                        int in = 0, keep = 0;
                        for (Fielder f : m.team()) {
                            double r = Math.hypot(f.homeX, f.homeZ);
                            in += r < 65.5 ? 1 : 0;
                            keep += f.keeper && f.homeZ > 10.5 && Math.abs(f.homeX) < 1.5 ? 1 : 0;
                        }
                        if (in != 11 || keep != 1) {
                            bad.add(m.fieldName() + " " + in + " inside, keeper " + keep);
                        }
                    }
                    was = m.phase();
                }
            }, 20, 1, false, 0);
        }
        Check.that("R8", "eleven fielders, all inside the rope, keeper behind the stumps", bad.isEmpty(), c[0] + " settings" + (bad.isEmpty() ? "" : " " + bad.get(0)));
        Check.that("R8", "the field changes with the bowling", plans.size() >= 5, plans + "");
        Check.that("R8", "the captain moves men to where you keep hitting", !notes.isEmpty(), notes.size() + " different moves, such as " + (notes.isEmpty() ? "none" : notes.iterator().next()));
    }
}
