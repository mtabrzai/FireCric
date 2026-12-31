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
            "claps", "groan", "gasp", "crowd", "tick", "cheer_small", "birds", "star", "levelup"};

    private SoundPool pool;
    private final Map<String, Integer> ids = new HashMap<String, Integer>();
    private int crowdStream, birdStream;
    private float crowdVol = 0.32f, crowdShown = -1f, birdVol, birdShown = -1f;
    private int venue = Level.ARENA;
    private float birds;
    private boolean on = true;

    public SoundBank(Context c) {
        try {
            pool = new SoundPool.Builder().setMaxStreams(8).setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
                @Override
                public void onLoadComplete(SoundPool p, int id, int status) {
                    Integer k = ids.get("crowd"), b = ids.get("birds");
                    if (status == 0 && k != null && k == id) {
                        startCrowd();
                    } else if (status == 0 && b != null && b == id) {
                        startBirds();
                    }
                }
            });
            for (String n : NAMES) {
                AssetFileDescriptor f = c.getAssets().openFd("sfx/" + n + ".ogg");
                synchronized (ids) {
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

    private synchronized void startCrowd() {
        if (pool != null && crowdStream == 0 && on) {
            crowdStream = pool.play(ids.get("crowd"), crowdVol, crowdVol, 2, -1, 1f);
        }
    }

    private synchronized void startBirds() {
        if (pool != null && birdStream == 0 && on) {
            birdStream = pool.play(ids.get("birds"), birdVol, birdVol, 2, -1, 1f);
        }
    }

    /** Tells the sound where we are: a few dozen people and birdsong, or a full arena. */
    public synchronized void place(int where, int light) {
        venue = where;
        float k = light == Level.DAY ? 1f : light == Level.EVENING ? 0.6f : 0f;
        birds = k * (where == Level.VILLAGE ? 0.42f : where == Level.TOWN ? 0.20f : 0f);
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
        crowdVol += (target - crowdVol) * Math.min(1f, dt * 1.4f);
        birdVol += (birds - birdVol) * Math.min(1f, dt * 1.2f);
        if (birdStream != 0 && Math.abs(birdVol - birdShown) > 0.01f) {
            pool.setVolume(birdStream, birdVol, birdVol);
            birdShown = birdVol;
        }
        if (crowdStream != 0 && Math.abs(crowdVol - crowdShown) > 0.015f) {
            pool.setVolume(crowdStream, crowdVol, crowdVol);
            crowdShown = crowdVol;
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
            if (crowdStream == 0 && ids.containsKey("crowd")) {
                startCrowd();
            }
            if (birdStream == 0 && ids.containsKey("birds")) {
                startBirds();
            }
        }
    }

    public synchronized void release() {
        if (pool != null) {
            pool.release();
            pool = null;
            crowdStream = birdStream = 0;
        }
    }
}
