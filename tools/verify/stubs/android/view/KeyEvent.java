package android.view;

public class KeyEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1;
    public static final int KEYCODE_BACK = 4, KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20, KEYCODE_DPAD_LEFT = 21, KEYCODE_DPAD_RIGHT = 22,
            KEYCODE_DPAD_CENTER = 23, KEYCODE_VOLUME_UP = 24, KEYCODE_VOLUME_DOWN = 25, KEYCODE_ENTER = 66, KEYCODE_MEDIA_PLAY_PAUSE = 85,
            KEYCODE_BUTTON_A = 96, KEYCODE_MEDIA_PLAY = 126, KEYCODE_MEDIA_PAUSE = 127;
    private final int a, k;

    public KeyEvent(int a, int k) {
        this.a = a;
        this.k = k;
    }

    public int getAction() {
        return a;
    }

    public int getKeyCode() {
        return k;
    }

    public int getRepeatCount() {
        return 0;
    }
}
