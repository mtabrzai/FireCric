package android.os;

public class SystemClock {
    /** Tests can drive time by hand; otherwise it is the real clock. */
    public static long fixedNanos = -1;

    public static long elapsedRealtimeNanos() {
        return fixedNanos >= 0 ? fixedNanos : System.nanoTime();
    }

    public static long elapsedRealtime() {
        return elapsedRealtimeNanos() / 1000000L;
    }

    public static long uptimeMillis() {
        return elapsedRealtime();
    }
}
