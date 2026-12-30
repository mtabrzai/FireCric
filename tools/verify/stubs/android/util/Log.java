package android.util;

public class Log {
    public static int i(String t, String m) {
        System.out.println("[" + t + "] " + m);
        return 0;
    }

    public static int w(String t, String m) {
        return i(t, m);
    }

    public static int e(String t, String m, Throwable e) {
        e.printStackTrace();
        return i(t, m);
    }

    public static int w(String t, String m, Throwable e) {
        return e(t, m, e);
    }
}
