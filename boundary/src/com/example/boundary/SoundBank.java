package com.example.boundary;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;

import com.example.boundary.game.Level;
import com.example.boundary.game.Match;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Bat, stumps and a crowd that reacts. Silent (never crashing) if audio is unavailable. */
public class SoundBank {
    private static final String[] NAMES = {"bat_big", "bat_mid", "bat_soft", "edge", "bounce", "gather", "stumps", "cheer_big", "cheer_mid",
            "claps", "groan", "gasp", "crowd", "tick", "cheer_small", "birds", "crickets", "star", "levelup"};

    private SoundPool pool;
    private final Map<String, Integer> ids = new HashMap<String, Integer>();
    /** What is always there: the murmur of the crowd, and birds by day or crickets after dark. */
    private final Loop crowd = new Loop("crowd", 0.32f, 1.4f), birds = new Loop("birds", 0f, 1.2f), crickets = new Loop("crickets", 0f, 1.2f);
    private final Loop[] loops = {crowd, birds, crickets};
    private int venue = Level.ARENA;
    private boolean on = true;

    private final class Loop {
        private final String name;
        private final float pace;
        private int stream;
        private float vol, want, shown = -1f;

        Loop(String name, float vol, float pace) {
            this.name = name;
            this.vol = vol;
            this.pace = pace;
        }

        void start() {
            Integer id = ids.get(name);
            if (pool != null && stream == 0 && on && id != null) {
                stream = pool.play(id, vol, vol, 2, -1, 1f);
                shown = vol;
            }
        }

        void step(float dt) {
            vol += (want - vol) * Math.min(1f, dt * pace);
            if (stream != 0 && Math.abs(vol - shown) > 0.01f) {
                pool.setVolume(stream, vol, vol);
                shown = vol;
            }
        }
    }

    public SoundBank(Context c) {
        try {
            pool = new SoundPool.Builder().setMaxStreams(9).setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
                @Override
                public void onLoadComplete(SoundPool p, int id, int status) {
                    if (status == 0) {
                        loaded(id);
                    }
                }
            });
            for (String n : NAMES) {
                AssetFileDescriptor f = c.getAssets().openFd("sfx/" + n + ".ogg");
                synchronized (this) {                    // so that loaded() finds it, however quick
                    ids.put(n, pool.load(f, 1));
                }
                f.close();
            }
        } catch (IOException e) {
            pool = null;
        } catch (RuntimeException e) {
            pool = null;
        }
    }

    private synchronized void loaded(int id) {
        for (Loop l : loops) {
            Integer mine = ids.get(l.name);
            if (mine != null && mine == id) {
                l.start();
            }
        }
    }

    /** Tells the sound where we are: a few dozen people and birdsong, or a full arena. */
    public synchronized void place(int where, int light) {
        venue = where;
        float quiet = where == Level.VILLAGE ? 0.42f : where == Level.TOWN ? 0.20f : 0f;       // a big crowd drowns them
        birds.want = quiet * (light == Level.DAY ? 1f : light == Level.EVENING ? 0.6f : 0f);
        crickets.want = quiet * (light == Level.NIGHT ? 0.8f : light == Level.DUSK ? 0.5f : 0f);
    }

    public synchronized void play(String n, float vol, float rate) {
        Integer id = pool == null || !on ? null : ids.get(n);
        if (id != null) {
            pool.play(id, vol, vol, 1, 0, rate);
        }
    }

    /** Lets the background murmur swell and settle; call every frame. */
    public synchronized void crowd(float target, float dt) {
        target *= venue == Level.VILLAGE ? 0.22f : venue == Level.TOWN ? 0.55f : venue == Level.CITY ? 0.85f : 1f;
        crowd.want = target;
        for (Loop l : loops) {
            l.step(dt);
        }
    }

    public void event(Match.Ev e) {
        switch (e.type) {
            case Match.EV_BAT:
                play(e.value > 0.68f ? "bat_big" : e.value > 0.34f ? "bat_mid" : "bat_soft", 0.55f + 0.45f * e.value, 0.94f + 0.12f * e.value);
                break;
            case Match.EV_BLOCK:
                play("bat_soft", 0.7f, 0.9f);
                break;
            case Match.EV_EDGE:
                play("edge", 0.8f, 1f);
                break;
            case Match.EV_BOUNCE:
                play("bounce", 0.45f, 1f);
                break;
            case Match.EV_STUMPS:
                play("stumps", 1f, 1f);
                break;
            case Match.EV_CATCH:
                play("gather", 0.7f, 1f);
                break;
            case Match.EV_GATHER:
                play("gather", 0.35f, 1.05f);
                break;
            case Match.EV_DROP:
            case Match.EV_NEAR_MISS:
                play("gasp", 0.8f, 1f);
                break;
            case Match.EV_FOUR:
                cheer(false);
                break;
            case Match.EV_SIX:
                cheer(true);
                break;
            case Match.EV_WIN:
                cheer(true);
                play("levelup", 0.8f, 1f);
                break;
            case Match.EV_STAR:
                play("star", 0.85f, e.value < 0.5f ? 1f : e.value < 1.5f ? 1.26f : 1.5f);
                break;
            case Match.EV_WICKET:
            case Match.EV_LOSE:
                play("groan", venue == Level.VILLAGE ? 0.40f : venue == Level.TOWN ? 0.7f : 0.95f, 1f);
                break;
            case Match.EV_RUN:
            case Match.EV_OVER:
                play("claps", 0.5f, 1f);
                break;
            default:
                break;
        }
    }

    /** As loud as the number of people here. */
    private void cheer(boolean big) {
        if (venue == Level.VILLAGE) {
            play("cheer_small", big ? 1f : 0.75f, 1f);
        } else if (venue == Level.TOWN) {
            play("cheer_mid", big ? 1f : 0.7f, 1f);
        } else {
            play(big ? "cheer_big" : "cheer_mid", big ? 1f : 0.95f, 1f);
        }
    }

    public synchronized void pause() {
        on = false;
        if (pool != null) {
            pool.autoPause();
        }
    }

    public synchronized void resume() {
        on = true;
        if (pool != null) {
            pool.autoResume();
            for (Loop l : loops) {
                l.start();
            }
        }
    }

    public synchronized void release() {
        if (pool != null) {
            pool.release();
            pool = null;
            for (Loop l : loops) {
                l.stream = 0;
            }
        }
    }
}
