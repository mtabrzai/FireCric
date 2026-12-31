import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;

import com.example.boundary.HudView;
import com.example.boundary.PhoneLink;
import com.example.boundary.game.Level;
import com.example.boundary.game.Match;
import com.example.boundary.game.Place;
import com.example.boundaryremote.Brain;
import com.example.boundaryremote.PhoneUiView;
import com.example.boundaryremote.Protocol;

import java.awt.geom.Rectangle2D;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/**
 * Reads every page both apps can show, on every level and for one and two players: nothing may
 * be cut off, overlap or be too small to read, and the right words must be there. PageTest seed
 */
public class PageTest {
    static final int[][] PHONES = {{1080, 2340}, {720, 1280}, {1080, 1920}, {1600, 2560}};
    static final List<String> WRONG = new ArrayList<String>();
    static final Map<String, Integer> PAGES = new TreeMap<String, Integer>();
    static final Map<String, Set<String>> SAID = new HashMap<String, Set<String>>();
    static double smallTv = 999, smallPhone = 999;
    static List<Object[]> last;

    static void read(String page, List<Object[]> words, double w, double h, double scale, double least, boolean tv) throws Exception {
        String device = tv ? "TV" : "phone";
        last = tv ? words : last;
        PAGES.put(device, PAGES.containsKey(device) ? PAGES.get(device) + 1 : 1);
        Set<String> said = SAID.get(page);
        if (said == null) {
            SAID.put(page, said = new HashSet<String>());
        }
        for (int i = 0; i < words.size(); i++) {
            String s = (String) words.get(i)[0];
            Rectangle2D b = (Rectangle2D) words.get(i)[1];
            double size = (Float) words.get(i)[2] / scale;
            said.add(s);
            if (tv) {
                smallTv = Math.min(smallTv, size);
            } else {
                smallPhone = Math.min(smallPhone, size);
            }
            if (size < least - 0.05) {
                note(page + ": \"" + s + "\" is only " + String.format("%.1f", size));
            }
            if (b.getMinX() < 4 * scale || b.getMaxX() > w - 4 * scale || b.getMinY() < 4 * scale || b.getMaxY() > h - 4 * scale) {
                note(page + ": \"" + s + "\" runs off the screen");
            }
            for (int j = 0; j < i; j++) {
                Rectangle2D o = (Rectangle2D) words.get(j)[1], x = b.createIntersection(o);
                if (x.getWidth() > 2 * scale && x.getHeight() > 2 * scale) {
                    note(page + ": \"" + s + "\" runs into \"" + words.get(j)[0] + "\"");
                }
            }
        }
    }

    static void note(String s) {
        if (!WRONG.contains(s)) {
            WRONG.add(s);
        }
    }

    static boolean says(String page, String... want) {
        Set<String> s = SAID.get(page);
        for (String w : want) {
            boolean ok = false;
            for (String x : s == null ? new HashSet<String>() : s) {
                ok |= x.contains(w);
            }
            if (!ok) {
                System.out.println("          " + page + " does not say \"" + w + "\" but " + s);
                return false;
            }
        }
        return true;
    }

    /** On the result page: under the heading, a line for each over with its number, bowling and runs. */
    static boolean listed(Match m) {
        Rectangle2D head = null;
        for (Object[] w : last) {
            head = w[0].equals("OVER BY OVER") ? (Rectangle2D) w[1] : head;
        }
        if (head == null) {
            return false;
        }
        double below = head.getMaxY();
        for (int o = 0; o < m.oversBowled(); o++) {
            Rectangle2D line = null;
            for (Object[] w : last) {
                Rectangle2D b = (Rectangle2D) w[1];
                if (w[0].equals(m.styleOf(o)) && b.getMinY() > below && b.getMinX() < head.getMaxX() && b.getMaxX() > head.getMinX() && (line == null || b.getMinY() < line.getMinY())) {
                    line = b;
                }
            }
            if (line == null) {
                return false;
            }
            boolean number = false, runs = false;
            for (Object[] w : last) {
                Rectangle2D b = (Rectangle2D) w[1];
                boolean same = Math.abs(b.getMaxY() - line.getMaxY()) < 8 && Math.abs(b.getCenterX() - line.getCenterX()) < 330;
                number |= same && b.getMaxX() < line.getMinX() && w[0].equals(String.valueOf(o + 1));
                runs |= same && b.getMinX() > line.getMaxX() && w[0].equals(String.valueOf(m.overRuns(o)));
            }
            if (!number || !runs) {
                return false;
            }
            below = line.getMaxY();
        }
        return true;
    }

    static HudView hud;
    static Bitmap tvPage = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
    static final Bitmap[] phonePage = new Bitmap[PHONES.length];

    static List<Object[]> words(Runnable draw) {
        List<Object[]> l = new ArrayList<Object[]>();
        Canvas.harnessWords = l;
        draw.run();
        Canvas.harnessWords = null;
        return l;
    }

    static HudView page(AssetManager am, Match m, final int players) {
        HudView h = new HudView(new Context(am), m);
        h.setPairing("482 615", "Family Room Fire TV Stick");
        h.setAddress("192.168.100.200");
        h.setPhones(new HudView.Phones() {
            @Override
            public String phoneName(int slot) {
                return slot < players ? "Galaxy S24 Ultra 5G" : null;
            }
        });
        h.setLoading(false);
        h.harnessLayout(1920, 1080);
        return h;
    }

    static void look(final Match m, String page, PhoneUiView[][] phones, Brain[] brains, PhoneLink link, int players) throws Exception {
        read("TV " + page, words(new Runnable() {
            @Override
            public void run() {
                hud.harnessDraw(new Canvas(tvPage));
            }
        }), 1920, 1080, 1, 24, true);
        for (int p = 0; p < players; p++) {
            brains[p].onState(Protocol.parseState(link.state(p, true).split("\t")));
            for (int k = 0; k < PHONES.length; k++) {
                final PhoneUiView v = phones[p][k];
                final int kk = k;
                double s = Math.min(PHONES[k][0] / 390.0, PHONES[k][1] / 700.0);
                read("phone " + page, words(new Runnable() {
                    @Override
                    public void run() {
                        v.harnessDraw(new Canvas(phonePage[kk]));
                    }
                }), PHONES[k][0], PHONES[k][1], s, 13, false);
            }
        }
    }

    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]);
        System.out.println("PageTest seed " + seed);
        AssetManager am = new AssetManager(new File("boundary/assets")), pm = new AssetManager(new File("boundary-remote/assets"));
        for (int k = 0; k < PHONES.length; k++) {
            phonePage[k] = Bitmap.createBitmap(PHONES[k][0], PHONES[k][1], Bitmap.Config.ARGB_8888);
        }
        final Brain[] brains = {Phones.fresh(true), Phones.fresh(true)};
        PhoneUiView[][] phones = new PhoneUiView[2][PHONES.length];
        for (int p = 0; p < 2; p++) {
            brains[p] = Phones.ready(p + 1);
            for (int k = 0; k < PHONES.length; k++) {
                phones[p][k] = new PhoneUiView(new Context(pm), brains[p]);
                phones[p][k].harnessLayout(PHONES[k][0], PHONES[k][1]);
            }
        }
        double t = 0;
        int lists = 0, right = 0;
        // the menu and the target page for every choice of stadium, time and pitch
        for (int i = 0; i < 48; i++) {
            final int players = 1 + i / 4 % 2;
            final Match m = new Match(new Random(seed + i));
            m.setLevels(false);
            m.setGround(1 + i / 4);
            m.setLight(i % 4);
            m.setPitch((i + i / 4) % 4);
            m.setOvers(i % 3 == 0 ? 10 : i % 3 == 1 ? 5 : 2);
            m.setDifficulty((int) (i + seed) % 3);
            m.setRoster(true, players == 2);
            hud = page(am, m, players);
            for (int k = i % 5; k > 0; k--) {
                hud.move(-1);                                // the remote is on one of the choices
            }
            PhoneLink link = new PhoneLink(m);
            look(m, "choice menu", phones, brains, link, players);
            m.start();
            while (m.phaseTime() < 1.2f) {
                t += 1000 / 60.0;
                SystemClock.fixedNanos = (long) (t * 1e6);
                m.update(t);
            }
            look(m, "choice intro", phones, brains, link, players);
        }
        for (int lv = 0; lv <= Level.COUNT; lv++) {
            for (final int players : new int[]{1, 2}) {
                final Match m = lv == 0 ? new Match(new Random(seed)) : LevelTest.at(lv, seed + lv * 10 + players);
                if (lv == 0) {
                    m.setLevels(false);
                    m.setOvers(players == 1 ? 10 : 5);
                }
                m.setRoster(true, players == 2);
                m.setAutoRun((lv + players) % 2 == 0);
                m.setLeftHanded(0, lv % 3 == 2);
                hud = page(am, m, players);
                PhoneLink link = new PhoneLink(m);
                // a poor player loses some levels, a good one wins others
                boolean good = (lv + players) % 2 == 1;
                Bot bot = new Bot(m, seed + lv, good ? 25 : 85, good ? 0.95 : 0.4, !m.autoRun(), 0.8f);
                String kind = lv == 0 ? "quick" : "level";
                look(m, kind + " menu", phones, brains, link, players);
                m.start();
                Set<String> seen = new HashSet<String>();
                int guard = 0;
                boolean paused = false;
                while (guard++ < 400000) {
                    t += 1000 / 60.0;
                    SystemClock.fixedNanos = (long) (t * 1e6);
                    m.update(t);
                    bot.tick(t);
                    m.drainEvents();
                    Match.Phase ph = m.phase();
                    String key = ph + (ph == Match.Phase.DEAD ? m.lastSymbol() + (m.lastSymbol().equals("W") ? m.headline() : "") : ph == Match.Phase.INPLAY ? "" + m.running() + m.canGoBack() : "");
                    boolean ripe = ph == Match.Phase.DELIVERY ? m.approach() > 0.4f : ph == Match.Phase.INPLAY ? m.sinceHit() > 0.7f : ph == Match.Phase.FINISHED ? m.resultTime() > 3f : m.phaseTime() > 0.9f;
                    if (ripe && seen.add(key)) {
                        String name = ph == Match.Phase.FINISHED ? m.won() ? lv == Level.COUNT ? "champions" : "won" : "lost" : ph == Match.Phase.DEAD ? "result" : ph.name().toLowerCase();
                        look(m, kind + " " + name, phones, brains, link, players);
                        if (ph == Match.Phase.FINISHED) {
                            lists++;
                            right += listed(m) ? 1 : 0;
                        }
                        if (ph == Match.Phase.READY && !paused) {
                            paused = true;
                            m.pause();
                            look(m, kind + " paused", phones, brains, link, players);
                            hud.setLostPlayer("PLAYER 2");
                            look(m, kind + " dropped out", phones, brains, link, players);
                            hud.setLostPlayer("");
                            m.resume();
                        }
                    }
                    if (ph == Match.Phase.FINISHED && m.won() && m.resultTime() < -1f && m.phaseTime() > 0.9f && seen.add("party")) {
                        look(m, kind + " party", phones, brains, link, players);
                    }
                    if (ph == Match.Phase.FINISHED && m.resultTime() > 3.2f) {
                        break;
                    }
                }
            }
        }
        Check.that("R1", "no words cut off, overlapping or too small on any page of either app", WRONG.isEmpty(),
                PAGES + " pages read, smallest letters " + String.format("%.0f of 1080 on the TV, %.1f of 390 on the phone", smallTv, smallPhone));
        for (String s : WRONG.subList(0, Math.min(25, WRONG.size()))) {
            System.out.println("          " + s);
        }
        Check.that("R11", "the TV menu shows the levels, the chosen one and what earns its stars", says("TV level menu", "PLAY LEVEL 1", "PLAY LEVEL 12", "VILLAGE GREEN", "GRAND FINAL", "ARENA", "Win the match", "Lose no more than"), "");
        Check.that("R11", "the phone shows them too", says("phone level menu", "PLAY LEVEL 1", "PLAY LEVEL 12", "VILLAGE GREEN", "GRAND FINAL", "Quick match", "Lose no more than"), "");
        Check.that("R11", "a win says so and offers the next level on both", says("TV level party", "COMPLETE", "YOU WIN") && says("TV level won", "COMPLETE", "YOU WIN", "NEXT LEVEL", "IS OPEN") && says("phone level won", "COMPLETE", "NEXT LEVEL", "PLAY AGAIN", "ALL LEVELS"), "");
        Check.that("R11", "a defeat offers another try, and not the next level", says("TV level lost", "TRY AGAIN", "WIN HERE TO OPEN LEVEL") && says("phone level lost", "TRY AGAIN") && !SAID.get("TV level lost").contains("NEXT LEVEL")
                && !SAID.get("phone level lost").contains("NEXT LEVEL"), "");
        Check.that("R6", "the result lists the innings over by over with the kind of bowling", right == lists && lists == 26, right + " of " + lists + " results");
        Check.that("R6", "the over number and the kind of bowling are on screen during play", says("TV level delivery", "OVER 1/2", "OVER 1/5", "PACE"), "");
        Check.that("R12", "the TV menu offers every stadium, time and pitch, and says what the pitch does", says("TV choice menu", "Stadium", "Village Green", "Harbour Ground", "City Stadium", "Grand Final", "Day", "Evening", "Dusk", "Night",
                "True", "Green", "Dry", "Hard", Place.PLAYS[0], Place.PLAYS[1], Place.PLAYS[2], Place.PLAYS[3], "Against the Unbeaten") && says("TV level menu", "set Play to Quick match"), "");
        Check.that("R12", "so does the phone", says("phone choice menu", "VILLAGE GREEN", "GRAND FINAL", "Stadium 1 of 12", "Stadium 12 of 12", "Time of day", "Day", "Evening", "Dusk", "Night", "Pitch", "True", "Green", "Dry", "Hard",
                Place.PLAYS[0], Place.PLAYS[1], Place.PLAYS[2], Place.PLAYS[3]), "");
        Check.that("R12", "the target page names the place", says("TV choice intro", "CROWN ARENA", "NIGHT", "DRY PITCH", "GREEN PITCH", Place.PLAYS[2]), "");
        Check.done("pages seed " + seed);
    }
}
