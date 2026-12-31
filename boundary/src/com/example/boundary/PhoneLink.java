package com.example.boundary;

import com.example.boundary.game.Batter;
import com.example.boundary.game.Delivery;
import com.example.boundary.game.Level;
import com.example.boundary.game.Match;
import com.example.boundary.game.Place;
import com.example.boundary.game.Swing;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Translates between the match and what the phones send and show. No Android types. */
public final class PhoneLink {

    private final Match m;

    public PhoneLink(Match match) {
        m = match;
    }

    /** Applies one command. Returns true if a saved setting changed. */
    public boolean command(int slot, String[] f) {
        String v = f[0];
        if (v.equals("SWING")) {
            double[] o = Protocol.numbers(f, 1, 8);
            if (o != null) {
                Swing s = new Swing();
                s.timeMs = o[0];
                s.speed = (float) o[1];
                s.vx = (float) o[2];
                s.vy = (float) o[3];
                s.vz = (float) o[4];
                s.dx = (float) o[5];
                s.dy = (float) o[6];
                s.dz = (float) o[7];
                s.lift = f.length > 9 && f[9].equals("1");
                m.swing(slot, s);
            }
        } else if (v.equals("RUN")) {
            m.callRun();
        } else if (v.equals("BACK")) {
            m.sendBack();
        } else if (v.equals("START")) {
            m.start();
        } else if (v.equals("AGAIN")) {
            m.again();
        } else if (v.equals("ONWARD")) {
            m.onward();
        } else if (v.equals("NEXT")) {
            m.next();
        } else if (v.equals("PAUSE")) {
            m.pause();
        } else if (v.equals("RESUME")) {
            m.resume();
        } else if (v.equals("LOBBY")) {
            if (m.isPaused() || m.phase() == Match.Phase.FINISHED) {
                m.toLobby();
            }
        } else if (v.equals("SET") && f.length >= 3) {
            return set(slot, f[1], f[2]);
        }
        return false;
    }

    private boolean set(int slot, String key, String val) {
        try {
            if (key.equals("overs")) {
                m.setOvers(Integer.parseInt(val));
            } else if (key.equals("level")) {
                m.setDifficulty(Integer.parseInt(val));
            } else if (key.equals("ground")) {
                m.setGround(Integer.parseInt(val));
            } else if (key.equals("light")) {
                m.setLight(Integer.parseInt(val));
            } else if (key.equals("pitch")) {
                m.setPitch(Integer.parseInt(val));
            } else if (key.equals("mode")) {
                m.setLevels(val.equals("levels"));
            } else if (key.equals("stage")) {
                return m.chooseLevel(Integer.parseInt(val));
            } else if (key.equals("run")) {
                m.setAutoRun(val.equals("auto"));
            } else if (key.equals("assist")) {
                m.setAssist(val.equals("1"));
            } else if (key.equals("hand")) {
                m.setLeftHanded(slot, val.equals("L"));
            } else {
                return false;
            }
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** What one phone should show right now. */
    public String state(int slot, boolean udpWorks) {
        Map<String, String> k = new LinkedHashMap<String, String>();
        Match.Phase p = m.phase();
        String s = m.isPaused() ? "PAUSED" : p == Match.Phase.FINISHED && m.resultTime() < 0f ? "DEAD" : p == Match.Phase.RUNUP || p == Match.Phase.DELIVERY ? "BOWLING" : p.name();
        Batter a = m.striker(), b = m.nonStriker();
        k.put("screen", s);
        k.put("you", String.valueOf(slot + 1));
        k.put("players", String.valueOf(m.players()));
        k.put("strike", a.slot == slot ? "1" : "0");
        k.put("striker", a.name);
        k.put("other", b.name);
        k.put("score", m.liveRuns() + "/" + m.wickets());
        k.put("overs", m.oversText());
        k.put("target", String.valueOf(m.target()));
        k.put("need", String.valueOf(m.needed()));
        k.put("left", String.valueOf(m.ballsLeft()));
        k.put("set_mode", m.levels() ? "levels" : "quick");
        k.put("set_overs", String.valueOf(m.quickOvers()));
        if (p == Match.Phase.LOBBY) {
            Place here = m.place();
            k.put("place", here.home.number + "_" + here.light);          // names the picture that the phone shows
            Level at = Level.get(m.quickGround());
            k.put("set_ground", String.valueOf(m.quickGround()));
            k.put("set_light", String.valueOf(m.quickLight()));
            k.put("set_pitch", String.valueOf(m.quickPitch()));
            k.put("stadium", at.ground);
            k.put("side", at.rival);
            k.put("plays", Place.PLAYS[m.quickPitch()]);
        }
        k.put("set_level", String.valueOf(m.difficulty()));
        k.put("set_run", m.autoRun() ? "auto" : "manual");
        k.put("set_assist", m.assist() ? "1" : "0");
        k.put("set_hand", m.leftHanded(slot) ? "L" : "R");
        k.put("udp", udpWorks ? "1" : "0");
        k.put("stance", m.waitingForStance() ? "1" : "0");
        if (p == Match.Phase.INPLAY) {
            float g = m.runMargin();
            k.put("canrun", m.canRun() ? "1" : "0");
            k.put("canback", m.canGoBack() ? "1" : "0");
            k.put("running", m.running() ? "1" : "0");
            k.put("ran", String.valueOf(m.ranThisBall()));
            k.put("queued", m.runQueued() ? "1" : "0");
            k.put("hint", m.catchOn() ? "air" : g > 0.35f ? "safe" : g > -0.45f ? "risky" : "no");
        }
        if (p == Match.Phase.DEAD || p == Match.Phase.FINISHED || p == Match.Phase.BREAK || p == Match.Phase.INTRO) {
            k.put("symbol", m.lastSymbol());
            k.put("headline", m.headline());
            k.put("detail", m.detail());
        }
        Level v = m.level();
        if (v != null && (p == Match.Phase.LOBBY || p == Match.Phase.INTRO || p == Match.Phase.FINISHED)) {
            k.put("stage", String.valueOf(v.number));
            k.put("ladder", m.ladder().digits());
            k.put("ground", v.ground);
            k.put("rival", v.rival);
            k.put("chase", v.target + " from " + v.balls() + " balls");
            k.put("goal1", v.goal(1).text());
            k.put("goal2", v.goal(2).text());
            k.put("tip", v.lesson);
        }
        if (p == Match.Phase.FINISHED) {
            k.put("won", m.won() ? "1" : "0");
            if (v != null) {
                k.put("stars", (m.star(0) ? "1" : "0") + (m.star(1) ? "1" : "0") + (m.star(2) ? "1" : "0"));
                k.put("onward", m.canGoOn() ? Level.get(v.number + 1).ground : "");
            }
        }
        if (p == Match.Phase.READY || p == Match.Phase.RUNUP) {
            Delivery d = m.delivery();
            k.put("bowler", m.bowlerName(m.balls() / 6) + ", " + Delivery.STYLE[d.style].toLowerCase(Locale.US));
        }
        if (p == Match.Phase.INPLAY || p == Match.Phase.DEAD) {
            k.put("shot", m.shot() == null ? "" : m.shot().name);
            k.put("timing", m.shot() == null ? "" : m.shot().timing);
        }
        return Protocol.state(k);
    }

    /** Buzzes for the phones: the batter feels the ball, both feel the big moments. */
    public void event(Match.Ev e, SessionServer server) {
        if (server == null) {
            return;
        }
        String v = Protocol.num(e.value);
        switch (e.type) {
            case Match.EV_RELEASE: server.event(e.slot, "RELEASE", v); break;
            case Match.EV_BAT: server.event(e.slot, "HIT", v); break;
            case Match.EV_EDGE: server.event(e.slot, "EDGE", v); break;
            case Match.EV_BLOCK: server.event(e.slot, "BLOCK", v); break;
            case Match.EV_FOUR: server.event(-1, "FOUR", v); break;
            case Match.EV_SIX: server.event(-1, "SIX", v); break;
            case Match.EV_WICKET: server.event(-1, "WICKET", v); break;
            case Match.EV_RUN: server.event(-1, "RAN", v); break;
            case Match.EV_RUN_CALL: server.event(-1, e.value > 0 ? "GO" : "SENTBACK", v); break;
            case Match.EV_WIN: server.event(-1, "WIN", v); break;
            case Match.EV_STAR: server.event(-1, "STAR", v); break;
            case Match.EV_LOSE: server.event(-1, "LOSE", v); break;
            default: break;
        }
    }
}
