package android.view;

public interface WindowManager {
    Display getDefaultDisplay();

    class LayoutParams {
        public static final int FLAG_KEEP_SCREEN_ON = 128;
        public int layoutInDisplayCutoutMode;
    }

    class Harness implements WindowManager {
        public Display getDefaultDisplay() {
            return new Display();
        }
    }
}
