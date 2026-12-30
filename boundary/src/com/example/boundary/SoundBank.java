package com.example.boundary;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;

import com.example.boundary.game.Match;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Bat, stumps and a crowd that reacts. Silent (never crashing) if audio is unavailable. */
public class SoundBank {
    private static final String[] NAMES = {"bat_big", "bat_mid", "bat_soft", "edge", "bounce", "gather", "stumps", "cheer_big", "cheer_mid",
            "claps", "groan", "gasp", "crowd", "tick"};

    private SoundPool pool;
    private final Map<String, Integer> ids = new HashMap<String, Integer>();
    private int crowdStream;
    private float crowdVol = 0.32f, crowdShown = -1f;
    private boolean on = true;

    public SoundBank(Context c) {
        try {
            pool = new SoundPool.Builder().setMaxStreams(8).setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
                @Override
                public void onLoadComplete(SoundPool p, int id, int status) {
                    Integer k = ids.get("crowd");
                    if (status == 0 && k != null && k == id) {
                        startCrowd();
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

    public synchronized void play(String n, float vol, float rate) {
        Integer id = pool == null || !on ? null : ids.get(n);
        if (id != null) {
            pool.play(id, vol, vol, 1, 0, rate);
        }
    }

    /** Lets the background murmur swell and settle; call every frame. */
    public synchronized void crowd(float target, float dt) {
        crowdVol += (target - crowdVol) * Math.min(1f, dt * 1.4f);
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
                play("cheer_mid", 0.95f, 1f);
                break;
            case Match.EV_SIX:
            case Match.EV_WIN:
                play("cheer_big", 1f, 1f);
                break;
            case Match.EV_WICKET:
            case Match.EV_LOSE:
                play("groan", 0.95f, 1f);
                break;
            case Match.EV_RUN:
            case Match.EV_OVER:
                play("claps", 0.5f, 1f);
                break;
            default:
                break;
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
        }
    }

    public synchronized void release() {
        if (pool != null) {
            pool.release();
            pool = null;
            crowdStream = 0;
        }
    }
}
