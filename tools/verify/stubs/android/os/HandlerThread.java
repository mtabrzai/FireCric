package android.os;

public class HandlerThread extends Thread {
    private Looper l;

    public HandlerThread(String n, int pri) {
        super(n);
        setDaemon(true);
    }

    @Override
    public void run() {
    }

    @Override
    public synchronized void start() {
        super.start();
        l = new Looper();
    }

    public Looper getLooper() {
        return l;
    }

    public boolean quitSafely() {
        return true;
    }
}
