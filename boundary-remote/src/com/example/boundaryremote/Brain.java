package com.example.boundaryremote;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The phone app's logic: which screen is showing, what each touch means and what the TV is
 * told. No Android types, so whole matches can be played in tests with simulated phones.
 */
public final class Brain implements SessionClient.Listener, BatTracker.Out {

    /** The parts only Android can do. */
    public interface Shell {
        void refresh();

        void buzz(int kind, float strength);

        /** Remembers this TV for next time; a null host forgets it. */
        void remember(String name, String host, int port, String code);
    }

    public static final int PAIR = 0, LINKING = 1, AIM = 2, STANCE = 3, MENU = 4, PLAY = 5, LOST = 6;
    public static final int BUZZ_TICK = 0, BUZZ_SET = 1, BUZZ_HIT = 2, BUZZ_EDGE = 3, BUZZ_BLOCK = 4, BUZZ_FOUR = 5, BUZZ_SIX = 6,
            BUZZ_WICKET = 7, BUZZ_RUN = 8, BUZZ_WIN = 9, BUZZ_LOSE = 10, BUZZ_NO = 11;

    public static final class Tv {
        public final String name, host;
        public final int port;
        double seen;

        public Tv(String name, String host, int port) {
            this.name = name;
            this.host = host;
            this.port = port;
            seen = SessionClient.now();
        }
    }

    private static final int READY = 9;

    private final Shell shell;
    private final SessionClient link = new SessionClient(this);
    private final BatTracker bat = new BatTracker(this);
    private final String phoneName, deviceId;
    /** False when the phone cannot sense motion: it can still call runs. */
    private final boolean motion;

    private int stage = PAIR;
    private boolean lost;
    private double since = SessionClient.now(), lostAt;

    private final List<Tv> tvs = new ArrayList<Tv>();
    private int picked;
    private Tv target;
    private String code = "", error = "", address = "";
    private boolean manual;
    private boolean aimWrong;
    private float settle;
    private boolean resumeAfter;
    private int player = 1;
    private double hitAt = -1e9;
    private Map<String, String> st = new HashMap<String, String>();

    public Brain(Shell shell, String phoneName, String deviceId, boolean motion) {
        this.shell = shell;
        this.phoneName = phoneName;
        this.deviceId = deviceId;
        this.motion = motion;
    }

    public BatTracker bat() {
        return bat;
    }

    // =====================================================================
    // What to show
    // =====================================================================
    public synchronized int screen() {
        if (stage != READY) {
            return lost && stage >= AIM ? LOST : stage;
        }
        return lost ? LOST : get("screen").isEmpty() || get("screen").equals("LOBBY") ? MENU : PLAY;
    }

    public synchronized String get(String key) {
        String v = st.get(key);
        return v == null ? "" : v;
    }

    public synchronized boolean is(String key) {
        return "1".equals(st.get(key));
    }

    public synchronized List<Tv> tvs() {
        return new ArrayList<Tv>(tvs);
    }

    public synchronized int picked() {
        return picked;
    }

    public synchronized String tvName() {
        return target != null ? target.name : "your TV";
    }

    public synchronized String code() {
        return code;
    }

    public synchronized String error() {
        return error;
    }

    public synchronized boolean manual() {
        return manual;
    }

    public synchronized String address() {
        return address;
    }

    public synchronized boolean aimWrong() {
        return aimWrong;
    }

    public synchronized float settle() {
        return settle;
    }

    public synchronized int player() {
        return player;
    }

    public boolean hasMotion() {
        return motion;
    }

    /** Seconds spent on the current screen. */
    public synchronized double waited() {
        return (SessionClient.now() - (lost ? lostAt : since)) / 1000;
    }

    /** True while it is worth looking for TVs on the Wi-Fi. */
    public synchronized boolean searching() {
        return stage == PAIR || stage == LINKING && waited() > 3 || lost && waited() > 5;
    }

    // =====================================================================
    // Pairing
    // =====================================================================
    /** Goes straight back to a TV used before. */
    public synchronized void resume(String name, String host, int port, String savedCode) {
        code = savedCode;
        connect(new Tv(name, host, port));
    }

    private void go(int s) {
        stage = s;
        since = SessionClient.now();
        shell.refresh();
    }

    private void connect(Tv tv) {
        target = tv;
        error = "";
        lost = false;
        go(LINKING);
        link.connect(tv.host, tv.port, code, phoneName, deviceId);
    }

    /** Results of one search of the Wi-Fi. */
    public synchronized void found(List<Tv> now) {
        double t = SessionClient.now();
        for (Tv n : now) {
            Tv same = null;
            for (Tv o : tvs) {
                if (o.host.equals(n.host)) {
                    same = o;
                }
            }
            if (same != null) {
                tvs.set(tvs.indexOf(same), n);
            } else {
                tvs.add(n);
            }
        }
        for (int i = tvs.size() - 1; i >= 0; i--) {
            if (t - tvs.get(i).seen > 12000) {
                tvs.remove(i);
                picked = picked > i ? picked - 1 : picked;
            }
        }
        picked = Math.max(0, Math.min(picked, tvs.size() - 1));
        if (stage == PAIR) {
            tryCode();
        } else if (target != null && (stage == LINKING || lost)) {
            // the router may have given our TV a new address
            Tv moved = null;
            for (Tv o : tvs) {
                if (o.host.equals(target.host)) {
                    moved = null;
                    break;
                }
                if (o.name.equals(target.name)) {
                    moved = o;
                }
            }
            if (moved != null) {
                target = moved;
                link.connect(moved.host, moved.port, code, phoneName, deviceId);
            }
        }
        shell.refresh();
    }

    private void tryCode() {
        if (code.length() == 6 && !manual && !tvs.isEmpty()) {
            connect(tvs.get(picked));
        }
    }

    private void typed(String k) {
        error = "";
        if (manual) {
            if (k.equals("del")) {
                address = address.isEmpty() ? "" : address.substring(0, address.length() - 1);
            } else if (address.length() < 15) {
                address += k;
            }
        } else if (k.equals("del")) {
            code = code.isEmpty() ? "" : code.substring(0, code.length() - 1);
        } else if (!k.equals(".") && code.length() < 6) {
            code += k;
            tryCode();
        }
        shell.buzz(BUZZ_TICK, 0.3f);
        shell.refresh();
    }

    static boolean validAddress(String a) {
        String[] p = a.split("\\.", -1);
        if (p.length != 4) {
            return false;
        }
        for (String s : p) {
            if (s.isEmpty() || s.length() > 3 || Integer.parseInt(s) > 255) {
                return false;
            }
        }
        return true;
    }

    // =====================================================================
    // Touches
    // =====================================================================
    public synchronized void tap(String a) {
        if (a.startsWith("key:")) {
            typed(a.substring(4));
        } else if (a.startsWith("tv:")) {
            picked = Integer.parseInt(a.substring(3));
            tryCode();
        } else if (a.equals("manual")) {
            manual = true;
            error = "";
        } else if (a.equals("auto")) {
            manual = false;
            error = "";
        } else if (a.equals("address")) {
            if (validAddress(address)) {
                Tv t = new Tv("Fire TV", address, Protocol.DEFAULT_TCP_PORT);
                t.seen = SessionClient.now() + 1e9;             // typed by hand: never expires
                tvs.add(0, t);
                picked = 0;
                manual = false;
                tryCode();
            } else {
                error = "That doesn't look right. It should read like 192.168.1.20.";
            }
        } else if (a.equals("other")) {
            link.disconnect();
            shell.remember(null, null, 0, null);
            code = "";
            target = null;
            lost = false;
            st = new HashMap<String, String>();
            go(PAIR);
        } else if (a.equals("aim")) {
            aimWrong = !bat.aim();
            if (!aimWrong) {
                settle = 0f;
                go(STANCE);
                shell.buzz(BUZZ_TICK, 1f);
            } else {
                shell.buzz(BUZZ_NO, 1f);
            }
        } else if (a.equals("reaim")) {
            resumeAfter = get("screen").equals("PAUSED");
            startAim();
        } else if (a.startsWith("set:")) {
            String[] p = a.split(":");
            if (p.length == 3) {
                link.send("SET", p[1], p[2]);
                st.put("set_" + p[1], p[2]);                     // show it at once
                shell.buzz(BUZZ_TICK, 0.4f);
            }
        } else if (a.startsWith("stage:")) {
            link.send("SET", "stage", a.substring(6));
            shell.buzz(BUZZ_TICK, 0.4f);
        } else if (a.equals("start") || a.equals("again") || a.equals("onward") || a.equals("pause") || a.equals("resume") || a.equals("lobby")) {
            link.send(a.toUpperCase(java.util.Locale.US));
            shell.buzz(BUZZ_TICK, 0.8f);
        } else if (a.equals("run")) {
            call(true, false);
        } else if (a.equals("back")) {
            call(false, false);
        }
        shell.refresh();
    }

    private void startAim() {
        bat.reset();
        aimWrong = false;
        settle = 0f;
        go(AIM);
    }

    /** RUN or GO BACK. Touches made by the hand while the bat is swinging are ignored. */
    public synchronized void call(boolean run, boolean sure) {
        double t = SessionClient.now();
        if (stage != READY || lost || !get("screen").equals("INPLAY") || get("set_run").equals("auto")) {
            return;
        }
        if (!sure && (t - hitAt < 250 || bat.toeSpeed() > 7f)) {
            return;
        }
        link.send(run ? "RUN" : "BACK");
        shell.buzz(BUZZ_RUN, run ? 1f : 0.6f);
    }

    /** The app has gone to the background: stop the match, keep the place. */
    public synchronized void away() {
        if (stage == READY && !lost && screen() == PLAY) {
            link.send("PAUSE");
        }
    }

    /** The app is in front again; if the phone has lost its bearings, point it at the TV once more. */
    public synchronized void back() {
        if (motion && stage == READY && bat.state() == BatTracker.NEEDS_AIM) {
            resumeAfter = get("screen").equals("PAUSED");
            startAim();
        } else if (stage == STANCE) {
            startAim();
        }
        shell.refresh();
    }

    public synchronized boolean inMatch() {
        String s = get("screen");
        return screen() == PLAY && !s.equals("FINISHED") && !s.equals("PAUSED");
    }

    public void close() {
        link.send("BYE");
        link.disconnect();
    }

    // =====================================================================
    // From the TV
    // =====================================================================
    @Override
    public synchronized void onWelcome(String tvName, int slot) {
        player = slot;
        lost = false;
        target = new Tv(tvName, target == null ? "" : target.host, target == null ? 0 : target.port);
        shell.remember(tvName, target.host, target.port, code);
        if (stage == LINKING || stage == PAIR) {
            if (motion && bat.state() != BatTracker.READY) {
                startAim();
            } else {
                go(READY);
            }
        }
        shell.refresh();
    }

    @Override
    public synchronized void onState(Map<String, String> s) {
        st = s;
        shell.refresh();
    }

    @Override
    public synchronized void onEvent(String n, float v) {
        if (n.equals("HIT")) {
            hitAt = SessionClient.now();
            shell.buzz(BUZZ_HIT, v);
        } else if (n.equals("EDGE")) {
            hitAt = SessionClient.now();
            shell.buzz(BUZZ_EDGE, v);
        } else if (n.equals("BLOCK")) {
            hitAt = SessionClient.now();
            shell.buzz(BUZZ_BLOCK, v);
        } else if (n.equals("FOUR")) {
            shell.buzz(BUZZ_FOUR, 1f);
        } else if (n.equals("SIX")) {
            shell.buzz(BUZZ_SIX, 1f);
        } else if (n.equals("WICKET")) {
            shell.buzz(BUZZ_WICKET, 1f);
        } else if (n.equals("WIN")) {
            shell.buzz(BUZZ_WIN, 1f);
        } else if (n.equals("STAR")) {
            shell.buzz(BUZZ_SET, 1f);
        } else if (n.equals("LOSE")) {
            shell.buzz(BUZZ_LOSE, 1f);
        } else if (n.equals("RAN")) {
            shell.buzz(BUZZ_TICK, 1f);
        }
    }

    @Override
    public synchronized void onRefused(String why) {
        if (why.equals("VERSION")) {
            error = "The TV has a different version of Boundary. Install the matching pair.";
        } else if (why.equals("FULL")) {
            error = "Two phones are already playing on that TV.";
        } else {
            error = "That code doesn't match. Check the number on the TV.";
            shell.remember(null, null, 0, null);
        }
        code = "";
        lost = false;
        shell.buzz(BUZZ_NO, 1f);
        go(PAIR);
    }

    @Override
    public synchronized void onLost() {
        if (!lost && stage >= AIM) {
            lost = true;
            lostAt = SessionClient.now();
        }
        shell.refresh();
    }

    // =====================================================================
    // From the bat
    // =====================================================================
    @Override
    public void pose(double t, float[] q, float ax, float ay, float az) {
        link.pose(t, q, ax, ay, az);
    }

    @Override
    public void swing(double t, float speed, float vx, float vy, float vz, float dx, float dy, float dz, boolean lift) {
        link.swing(t, speed, vx, vy, vz, dx, dy, dz, lift);
    }

    @Override
    public void settling(float q) {
        boolean done;
        synchronized (this) {
            if (stage != STANCE) {
                return;
            }
            boolean moved = Math.abs(q - settle) > 0.02f || q >= 1f;
            settle = q;
            done = q >= 1f;
            if (done) {
                go(READY);
                if (resumeAfter) {
                    link.send("RESUME");
                }
                resumeAfter = false;
            } else if (moved) {
                shell.refresh();
            }
        }
        if (done) {
            shell.buzz(BUZZ_SET, 1f);
        }
    }

    /** Last measured delay to the TV and back (ms). */
    public double roundTrip() {
        return link.roundTrip();
    }

    public boolean linked() {
        return link.isConnected();
    }
}
