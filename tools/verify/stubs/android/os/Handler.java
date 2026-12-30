package android.os;

public class Handler {
    public Handler(Looper l) {
        if (l == null) {
            throw new NullPointerException("looper");
        }
    }
}
