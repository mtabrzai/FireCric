package com.example.boundary;

import com.example.boundary.game.Level;
import com.example.boundary.game.Match;
import com.example.boundary.game.Place;
import com.example.boundary.game.Swing;
import com.example.boundary.scene.RemoteBat;

import java.util.List;

/**
 * The TV app's logic: the match, the phones that join it, and playing with the TV remote.
 * No Android types, so it is tested with simulated phones over a real network connection.
 */
public final class Console implements SessionServer.Listener {

    public static final int UP = 0, DOWN = 1, LEFT = 2, RIGHT = 3, OK = 4, BACK = 5, PLAY = 6;

    /** The picture on the TV, as far as the logic needs it. */
    public interface Screen {
        boolean hasMenu();

        String focused();

        void move(int d);

        /** Who has dropped out, or "" when nobody has. */
        void lost(String who);

        void aim(boolean remotePlaying, float deg, boolean loft);

        void address(String ip);

        void refresh();

        void click();

        /** A setting changed: keep it for next time. */
        void save();
    }

    private final Match match;
    private final RemoteBat remoteBat;
    private final Screen screen;
    private final PhoneLink link;
    private volatile SessionServer server;
    private float aim;
    private boolean loft;
    private int aimShown = -1;

    public Console(Match m, RemoteBat b, Screen s) {
        match = m;
        remoteBat = b;
        screen = s;
        link = new PhoneLink(m);
    }

    /** The phones' way in, or null if the network could not be opened. */
    public void attach(SessionServer s) {
        server = s;
    }

    /** Advances everything to this moment; returns what happened, for the scene and the sound. */
    public List<Match.Ev> frame(double now) {
        match.update(now);
        List<Match.Ev> ev = match.drainEvents();
        for (Match.Ev e : ev) {
            link.event(e, server);
            if (e.type == Match.EV_WIN) {
                screen.save();               // a level won is kept at once
            }
        }
        int want = remotePlays() ? 1 : 0;
        if (want != aimShown) {
            aimShown = want;
            showAim();
        }
        return ev;
    }

    // =====================================================================
    // Phones (called on network threads; Match is thread-safe)
    // =====================================================================
    public String phoneName(int slot) {
        SessionServer s = server;
        return s == null ? null : s.phoneName(slot);
    }

    @Override
    public void onCommand(int slot, String[] f) {
        if (link.command(slot, f)) {
            screen.save();
        }
        if (!match.isPaused()) {
            screen.lost("");
        }
        screen.refresh();
    }

    @Override
    public void onPose(int slot, double t, float w, float x, float y, float z, float ax, float ay, float az) {
        match.batPose(slot, t, w, x, y, z, ax, ay, az);
    }

    @Override
    public void onPhone(int slot, String name) {
        roster();
        if (phoneName(match.striker().slot) != null && phoneName(match.nonStriker().slot) != null) {
            screen.lost("");
        }
        screen.refresh();
    }

    @Override
    public void onPhoneLost(int slot) {
        Match.Phase p = match.phase();
        boolean batting = match.striker().slot == slot || match.nonStriker().slot == slot;
        roster();
        if (p != Match.Phase.LOBBY && p != Match.Phase.FINISHED && batting) {
            screen.lost(match.players() == 2 ? "PLAYER " + (slot + 1) : "YOUR PHONE");
            match.pause();
        }
        screen.refresh();
    }

    private void roster() {
        match.setRoster(phoneName(0) != null, phoneName(1) != null);
    }

    @Override
    public String stateFor(int slot, boolean udpWorks) {
        return link.state(slot, udpWorks);
    }

    @Override
    public void onAddress(String ip) {
        screen.address(ip);
    }

    // =====================================================================
    // The TV remote
    // =====================================================================
    /** The remote bats when the striker has no phone moving the bat. */
    private boolean remotePlays() {
        return !match.batLive(match.striker().slot);
    }

    private void showAim() {
        screen.aim(remotePlays(), aim, loft);
        screen.refresh();
    }

    /** Returns false if the key means nothing here (BACK in the menu leaves the app). */
    public boolean key(int k, boolean repeat) {
        Match.Phase p = match.phase();
        if (k == BACK) {
            if (match.isPaused() || p == Match.Phase.FINISHED) {
                match.toLobby();
                roster();
            } else if (p == Match.Phase.LOBBY) {
                return false;
            } else {
                match.pause();
            }
            screen.lost("");
            screen.refresh();
            return true;
        }
        if (k == PLAY) {
            if (match.isPaused()) {
                screen.lost("");
                match.resume();
            } else {
                match.pause();
            }
            screen.refresh();
            return true;
        }
        if (screen.hasMenu()) {
            menu(k, repeat);
            return true;
        }
        if (k == OK) {
            if (!repeat) {
                if (p == Match.Phase.INPLAY) {
                    match.callRun();
                } else if (p == Match.Phase.DELIVERY && remotePlays()) {
                    swing();
                } else {
                    match.next();
                }
            }
            return true;
        }
        if (p == Match.Phase.INPLAY && k == DOWN) {
            match.sendBack();
            return true;
        }
        if (remotePlays()) {
            if (k == LEFT || k == RIGHT) {
                aim += k == LEFT ? -15f : 15f;
                aim = aim > 180f ? aim - 360f : aim <= -180f ? aim + 360f : aim;
            } else {
                loft = k == UP;
            }
            showAim();
        }
        return true;
    }

    private void menu(int k, boolean repeat) {
        if (k == OK && match.phase() == Match.Phase.FINISHED && match.resultTime() < 0.7f) {
            return;                                  // a press meant for the last ball
        }
        String f = screen.focused();
        boolean buttons = f.equals("next") || f.equals("again") || f.equals("lobby") || f.equals("resume") || f.equals("solo") || f.equals("remote");
        if (k == UP || k == DOWN) {
            screen.move(k == UP ? -1 : 1);
        } else if (k != OK && buttons) {
            screen.move(k == LEFT ? -1 : 1);
        } else if (k != OK && f.equals("start")) {
            return;
        } else if (!repeat) {
            choose(f, k == LEFT ? -1 : 1);
        }
        screen.click();
        screen.refresh();
    }

    private void choose(String f, int d) {
        if (f.equals("start")) {
            roster();
            match.start();
        } else if (f.equals("again")) {
            roster();
            match.again();
        } else if (f.equals("next")) {
            roster();
            match.onward();
        } else if (f.equals("mode")) {
            match.setLevels(!match.levels());
        } else if (f.equals("stage")) {
            int top = match.ladder().highest(), n = match.ladder().chosen() + d;
            match.chooseLevel(n < 1 ? top : n > top ? 1 : n);
        } else if (f.equals("ground")) {
            match.setGround((match.quickGround() - 1 + d + Level.COUNT) % Level.COUNT + 1);
        } else if (f.equals("light")) {
            match.setLight((match.quickLight() + d + Place.LIGHT.length) % Place.LIGHT.length);
        } else if (f.equals("pitch")) {
            match.setPitch((match.quickPitch() + d + Place.PITCH.length) % Place.PITCH.length);
        } else if (f.equals("overs")) {
            int i = match.quickOvers() == 2 ? 0 : match.quickOvers() == 5 ? 1 : 2;
            match.setOvers(Match.OVER_CHOICES[(i + d + 3) % 3]);
        } else if (f.equals("level")) {
            match.setDifficulty((match.difficulty() + d + 3) % 3);
        } else if (f.equals("run")) {
            match.setAutoRun(!match.autoRun());
        } else if (f.equals("assist")) {
            match.setAssist(!match.assist());
        } else if (f.startsWith("hand")) {
            int s = f.equals("hand1") ? 1 : match.players() == 1 ? match.striker().slot : 0;
            match.setLeftHanded(s, !match.leftHanded(s));
        } else if (f.equals("resume") || f.equals("remote")) {
            screen.lost("");
            match.resume();
        } else if (f.equals("solo")) {
            match.takeOver(phoneName(0) != null ? 0 : 1);
            screen.lost("");
            match.resume();
        } else if (f.equals("lobby")) {
            screen.lost("");
            match.toLobby();
            roster();
        }
        screen.save();
    }

    /** OK while the ball is on its way: plays the aimed stroke. */
    private void swing() {
        boolean cross = Math.abs(aim) > 45f && match.delivery().batY > 0.62f || Math.abs(aim) > 75f;
        remoteBat.swing(aim, loft ? 32f : 2f, cross);
        Swing s = Swing.of(SessionServer.clock() + 90, 14f, aim, loft ? 32f : 2f, cross ? 0.2f : 0.95f);
        s.remote = true;
        match.swing(2, s);
    }
}
