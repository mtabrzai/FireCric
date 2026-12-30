package android.os;

import android.media.AudioAttributes;

public class Vibrator {
    public int harnessBuzzes;

    public void vibrate(long[] p, int repeat, AudioAttributes a) {
        for (long v : p) {
            if (v < 0) {
                throw new IllegalArgumentException("negative duration");
            }
        }
        harnessBuzzes++;
    }
}
