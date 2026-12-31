import com.example.boundary.Console;
import com.example.boundary.game.BatState;
import com.example.boundary.game.Match;
import com.example.boundaryremote.BatTracker;
import com.example.boundaryremote.Brain;
import com.example.boundaryremote.Discovery;
import com.example.boundaryremote.SessionClient;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Random;

/**
 * Pairing, staying connected, and the bat on the TV copying the phone, with the real network
 * code of both apps. The phone and the TV were switched on at different times, so their clocks differ.
 */
public class LinkTest {
    /** Phones count time from when they were switched on: sets how long ago that was (ms). */
    static void phoneOnFor(double ms) throws Exception {
        Field f = SessionClient.class.getDeclaredField("skew");
        f.setAccessible(true);
        f.setDouble(null, 0);
        f.setDouble(null, ms - SessionClient.now());
    }

    public static void main(String[] a) throws Exception {
        long seed = a.length > 0 ? Long.parseLong(a[0]) : 1;
        Random r = new Random(seed);
        double age = 60000 + Math.pow(r.nextDouble(), 3) * 30 * 86400000.0;       // a minute to a month
        phoneOnFor(age);
        int port = 20000 + r.nextInt(12000);
        final Tv tv = new Tv(seed, port, port + 1, "482615");
        final Person p = new Person(tv.m, 0, seed, "Alice");
        p.begin();
        System.out.println("LinkTest seed " + seed + ", phone switched on " + Math.round(age / 60000) + " minutes ago");

        // ---- finding the TV
        List<Brain.Tv> found = Discovery.sweep(port + 1);
        Check.that("R3", "phone finds the TV on the network by itself", !found.isEmpty() && found.get(0).port == port && found.get(0).name.equals("Living Room TV"),
                found.isEmpty() ? "nothing found" : found.get(0).name + " at " + found.get(0).host);
        Brain.Tv t = new Brain.Tv("Living Room TV", "127.0.0.1", port);

        // ---- a wrong code, then the right one
        java.util.ArrayList<Brain.Tv> l = new java.util.ArrayList<Brain.Tv>();
        l.add(t);
        p.brain.found(l);
        for (char c : "111111".toCharArray()) {
            p.brain.tap("key:" + c);
        }
        boolean refused = Tv.wait(4, new Tv.Until() {
            @Override
            public boolean yes() {
                return p.brain.screen() == Brain.PAIR && !p.brain.error().isEmpty();
            }
        });
        Check.that("R3", "a wrong code is refused with a clear message", refused && tv.m.players() == 1 && !tv.m.hasPhone(0), p.brain.error());
        for (char c : "482615".toCharArray()) {
            p.brain.tap("key:" + c);
        }
        boolean in = Tv.wait(10, new Tv.Until() {
            @Override
            public boolean yes() {
                return p.brain.screen() == Brain.MENU;
            }
        });
        Check.that("R3", "right code, point at the TV, hold it down: ready to bat", in && tv.m.hasPhone(0), "screen " + p.brain.screen());
        Check.that("R3", "the phone remembers this TV for next time", "127.0.0.1".equals(p.savedHost) && "482615".equals(p.savedCode), p.savedHost + "");

        // ---- the bat on the TV does what the phone does
        double[] e = follow(tv, p, 0, 12);
        Check.that("R3", "bat on TV matches the phone's angle in all directions", e[0] < 6 && e[2] > 200, String.format("average %.1f deg off, 95%% within %.1f, %d samples", e[0], e[1], (int) e[2]));
        Check.that("R3", "the movement arrives without lag you could notice", e[3] < 35, String.format("newest sample is %.0f ms old on average", e[3]));

        // ---- standing still must not drop the connection (it did in the old version)
        p.body.impact = -1;
        Person.nap(9000);
        Check.that("R3", "still connected after holding still for 9 s", tv.m.hasPhone(0) && p.brain.screen() == Brain.MENU && tv.m.batLive(0), "");

        // ---- settings from the phone
        p.brain.tap("set:overs:2");
        p.brain.tap("set:level:2");
        p.brain.tap("set:run:manual");
        boolean set = Tv.wait(2, new Tv.Until() {
            @Override
            public boolean yes() {
                return tv.m.overs() == 2 && tv.m.difficulty() == 2 && !tv.m.autoRun() && "manual".equals(p.brain.get("set_run"));
            }
        });
        Check.that("R4", "auto or manual running can be chosen on the phone", set && tv.saves >= 3, "");

        // ---- where and when: chosen on the phone, shown by the TV, and nonsense ignored
        String[][] choose = {{"5", "3", "2", "HARBOUR GROUND", "DOCKERS"}, {"12", "0", "3", "GRAND FINAL", "UNBEATEN"}, {"1", "1", "1", "VILLAGE GREEN", "BAKERS"}};
        int went = 0;
        for (final String[] w : choose) {
            p.brain.tap("set:ground:" + w[0]);
            p.brain.tap("set:light:" + w[1]);
            p.brain.tap("set:pitch:" + w[2]);
            went += Tv.wait(2, new Tv.Until() {
                @Override
                public boolean yes() {
                    return tv.m.place().home.ground.equals(w[3]) && tv.m.place().light == Integer.parseInt(w[1]) && tv.m.place().pitch == Integer.parseInt(w[2])
                            && p.brain.get("stadium").equals(w[3]) && p.brain.get("side").equals(w[4]) && p.brain.get("set_light").equals(w[1])
                            && p.brain.get("set_pitch").equals(w[2]) && p.brain.get("place").equals(w[0] + "_" + w[1]) && !p.brain.get("plays").isEmpty();
                }
            }) ? 1 : 0;
        }
        p.brain.tap("set:ground:many");
        p.brain.tap("set:light:");
        p.brain.tap("set:pitch:-7");
        Person.nap(400);
        Check.that("R12", "stadium, time of day and pitch are chosen on the phone and seen on both", went == 3 && tv.m.place().home.number == 1 && tv.m.place().light == 1
                && tv.m.hasPhone(0) && p.brain.screen() == Brain.MENU, went + " of 3 choices");

        // ---- levels: seen and picked on the phone, closed ones refused by the TV
        tv.m.loadLadder("320000000000:3");
        p.brain.tap("set:mode:levels");
        boolean shown = Tv.wait(2, new Tv.Until() {
            @Override
            public boolean yes() {
                return tv.m.levels() && p.brain.get("ladder").equals("320000000000") && p.brain.get("stage").equals("3") && p.brain.get("ground").equals("ORCHARD END");
            }
        });
        Check.that("R11", "the phone shows the levels, the stars won and the chosen level", shown, p.brain.get("stage") + " " + p.brain.get("ground") + ", " + p.brain.get("chase"));
        p.brain.tap("stage:7");
        Person.nap(400);
        boolean shut = tv.m.level().number == 3;
        p.brain.tap("stage:2");
        boolean picked = Tv.wait(2, new Tv.Until() {
            @Override
            public boolean yes() {
                return tv.m.level().number == 2 && p.brain.get("ground").equals("MILL MEADOW");
            }
        });
        Check.that("R11", "a level is picked on the phone; one that is not open yet is refused", shut && picked, "level " + tv.m.level().number);
        p.brain.tap("set:mode:quick");
        Tv.wait(2, new Tv.Until() {
            @Override
            public boolean yes() {
                return !tv.m.levels() && tv.m.overs() == 2;
            }
        });

        // ---- one player becomes two, and back, without restarting anything
        final Person q = new Person(tv.m, 1, seed + 77, "Bob");
        q.begin();
        q.brain.resume("Living Room TV", "127.0.0.1", port, "482615");
        boolean two = Tv.wait(8, new Tv.Until() {
            @Override
            public boolean yes() {
                return tv.m.players() == 2 && q.brain.screen() == Brain.MENU && q.brain.player() == 2;
            }
        });
        Check.that("R7", "a second phone joins with the same code as player 2", two, "players " + tv.m.players());
        final Person w = new Person(tv.m, 2, seed + 99, "Carol");
        w.begin();
        w.brain.resume("Living Room TV", "127.0.0.1", port, "482615");
        boolean full = Tv.wait(5, new Tv.Until() {
            @Override
            public boolean yes() {
                return w.brain.error().contains("Two phones");
            }
        });
        Check.that("R7", "a third phone is told the match is full", full, w.brain.error());
        w.alive = false;
        w.brain.close();

        // ---- a phone drops out mid-match and comes back to its own place
        p.brain.tap("start");
        boolean on = Tv.wait(12, new Tv.Until() {
            @Override
            public boolean yes() {
                return tv.m.phase() == Match.Phase.READY || tv.m.phase() == Match.Phase.RUNUP;
            }
        });
        Check.that("R6", "START on the phone starts the chase", on && tv.m.target() > 0, "target " + tv.m.target());
        q.brain.close();
        boolean paused = Tv.wait(7, new Tv.Until() {
            @Override
            public boolean yes() {
                return tv.m.isPaused() && tv.lost.contains("2");
            }
        });
        Check.that("R7", "a phone that drops out pauses the match and says who", paused, tv.lost);
        q.brain.resume("Living Room TV", "127.0.0.1", port, "482615");
        boolean back = Tv.wait(8, new Tv.Until() {
            @Override
            public boolean yes() {
                return tv.m.hasPhone(1) && q.brain.player() == 2 && tv.lost.isEmpty() && q.brain.get("screen").equals("PAUSED");
            }
        });
        Check.that("R7", "it comes back by itself as player 2", back, "player " + q.brain.player());
        q.brain.tap("resume");
        boolean go = Tv.wait(3, new Tv.Until() {
            @Override
            public boolean yes() {
                return !tv.m.isPaused();
            }
        });
        Check.that("R7", "RESUME carries on where it stopped", go && tv.m.players() == 2, "");
        // the partner leaves for good: the TV remote picks "one phone"
        q.alive = false;
        q.brain.close();
        Tv.wait(7, new Tv.Until() {
            @Override
            public boolean yes() {
                return tv.m.isPaused();
            }
        });
        tv.menu = "solo";
        tv.console.key(Console.OK, false);
        Check.that("R7", "one player can carry on alone", !tv.m.isPaused() && tv.m.players() == 1 && tv.m.striker().slot == 0 && tv.m.nonStriker().slot == 0, "");
        // ... and a friend can still walk in later
        final Person s = new Person(tv.m, 1, seed + 5, "Dan");
        s.begin();
        s.brain.resume("Living Room TV", "127.0.0.1", port, "482615");
        boolean joined = Tv.wait(9, new Tv.Until() {
            @Override
            public boolean yes() {
                return tv.m.players() == 2 && tv.m.striker().slot != tv.m.nonStriker().slot;
            }
        });
        Check.that("R7", "a friend can join in the middle of a chase", joined, "players " + tv.m.players());
        s.alive = p.alive = false;
        s.brain.close();
        p.brain.close();
        tv.stop();

        // ---- a router that blocks the fast path: the bat must still move
        int port2 = port + 100;
        final Tv tv2 = new Tv(seed, port2, port2 + 50, "482615");
        final Person z = new Person(tv2.m, 0, seed + 3, "Eve");
        z.begin();
        z.brain.resume("Living Room TV", "127.0.0.1", port2, "482615");
        Tv.wait(10, new Tv.Until() {
            @Override
            public boolean yes() {
                return z.brain.screen() == Brain.MENU && tv2.m.batLive(0);
            }
        });
        Person.nap(1500);
        double[] f = follow(tv2, z, 0, 6);
        Check.that("R3", "still follows the phone when the router blocks UDP", f[0] < 9 && f[2] > 50, String.format("average %.1f deg off, %.0f ms old", f[0], f[3]));

        // ---- the TV app restarts
        tv2.stop();
        boolean lostIt = Tv.wait(7, new Tv.Until() {
            @Override
            public boolean yes() {
                return z.brain.screen() == Brain.LOST;
            }
        });
        final Tv tv3 = new Tv(seed + 1, port2, port2 + 1, "482615");
        boolean again = Tv.wait(9, new Tv.Until() {
            @Override
            public boolean yes() {
                return z.brain.screen() == Brain.MENU && tv3.m.batLive(0);
            }
        });
        Check.that("R3", "reconnects by itself when the TV app is restarted", lostIt && again && z.brain.bat().state() == BatTracker.READY, "lost seen " + lostIt);
        z.alive = false;
        Check.done("link seed " + seed);
    }

    /** Waves the bat about and compares the TV's bat with the true one: {mean, p95, samples, mean age ms}. */
    static double[] follow(Tv tv, Person p, int slot, double seconds) {
        return follow(tv.m, p, slot, seconds);
    }

    static double[] follow(Match m, Person p, int slot, double seconds) {
        double end = SessionClient.now() + seconds * 1000, next = 0, sum = 0, age = 0;
        java.util.ArrayList<Double> all = new java.util.ArrayList<Double>();
        Random r = new Random(5);
        double seen = -1;
        while (SessionClient.now() < end) {
            double now = SessionClient.now();
            if (now > next) {
                double az = -180 + 360 * r.nextDouble();
                p.body.plan(now + 950, az, -5 + 40 * r.nextDouble(), Math.abs(az) > 70 && Math.abs(az) < 150, 8 + 8 * r.nextDouble());
                next = now + 2000;
            }
            BatState b = m.bat(slot);
            double tb = b.timeMs, tvNow = com.example.boundary.SessionServer.clock();
            if (tb > 0 && tb != seen) {
                seen = tb;
                double[] q = {b.qw, b.qx, b.qy, b.qz};
                double[] w = p.body.bat(tb - tvNow + SessionClient.now());
                double d = Math.abs(q[0] * w[0] + q[1] * w[1] + q[2] * w[2] + q[3] * w[3]);
                double deg = Math.toDegrees(2 * Math.acos(Math.min(1, d)));
                all.add(deg);
                sum += deg;
                age += tvNow - tb;
            }
            Person.nap(8);
        }
        java.util.Collections.sort(all);
        int n = all.size();
        return n == 0 ? new double[]{999, 999, 0, 999} : new double[]{sum / n, all.get((int) (n * 0.95)), n, age / n};
    }
}
