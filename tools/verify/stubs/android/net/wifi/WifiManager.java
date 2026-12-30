package android.net.wifi;

public class WifiManager {
    public static final int WIFI_MODE_FULL_HIGH_PERF = 3;

    private static class Lock {
        boolean held;

        public void setReferenceCounted(boolean b) {
        }

        public void acquire() {
            held = true;
        }

        public void release() {
            if (!held) {
                throw new RuntimeException("lock under-locked");
            }
            held = false;
        }

        public boolean isHeld() {
            return held;
        }
    }

    public static class WifiLock extends Lock {
    }

    public static class MulticastLock extends Lock {
    }

    public WifiLock createWifiLock(int mode, String tag) {
        return new WifiLock();
    }

    public MulticastLock createMulticastLock(String tag) {
        return new MulticastLock();
    }
}
