package android.media;

import android.content.res.AssetFileDescriptor;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class SoundPool {
    public static final ConcurrentHashMap<String, Integer> HARNESS_PLAYED = new ConcurrentHashMap<String, Integer>();
    /** How loud each looping sound is now. */
    public static final ConcurrentHashMap<String, Float> HARNESS_LOUD = new ConcurrentHashMap<String, Float>();
    private final List<String> streams = new ArrayList<String>();
    private final List<String> names = new ArrayList<String>();
    private OnLoadCompleteListener l;

    public interface OnLoadCompleteListener {
        void onLoadComplete(SoundPool p, int id, int status);
    }

    public static class Builder {
        public Builder setMaxStreams(int n) {
            return this;
        }

        public Builder setAudioAttributes(AudioAttributes a) {
            return this;
        }

        public SoundPool build() {
            return new SoundPool();
        }
    }

    public void setOnLoadCompleteListener(OnLoadCompleteListener x) {
        l = x;
    }

    public int load(AssetFileDescriptor f, int pri) {
        names.add(f.harnessName);
        final int id = names.size();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    return;
                }
                if (l != null) {
                    l.onLoadComplete(SoundPool.this, id, 0);
                }
            }
        });
        t.setDaemon(true);
        t.start();
        return id;
    }

    public int play(int id, float a, float b, int pri, int loop, float rate) {
        if (a < 0 || a > 1 || rate < 0.5f || rate > 2f) {
            throw new IllegalArgumentException("volume " + a + " rate " + rate);
        }
        String n = names.get(id - 1);
        Integer k = HARNESS_PLAYED.get(n);
        HARNESS_PLAYED.put(n, k == null ? 1 : k + 1);
        if (loop == -1) {
            HARNESS_LOUD.put(n, a);
        }
        synchronized (streams) {
            streams.add(n);
            return streams.size();
        }
    }

    public void setVolume(int s, float a, float b) {
        synchronized (streams) {
            HARNESS_LOUD.put(streams.get(s - 1), a);
        }
    }

    public void autoPause() {
    }

    public void autoResume() {
    }

    public void release() {
    }
}
