package android.view;

import android.content.Context;
import android.graphics.Canvas;

public class View {
    public static final int SYSTEM_UI_FLAG_FULLSCREEN = 4, SYSTEM_UI_FLAG_HIDE_NAVIGATION = 2, SYSTEM_UI_FLAG_IMMERSIVE_STICKY = 4096,
            SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN = 1024, SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION = 512, SYSTEM_UI_FLAG_LAYOUT_STABLE = 256;
    private int w, h;

    public View(Context c) {
    }

    public void harnessLayout(int w, int h) {
        this.w = w;
        this.h = h;
        onSizeChanged(w, h, 0, 0);
    }

    protected void onSizeChanged(int w, int h, int ow, int oh) {
    }

    public void harnessDraw(Canvas c) {
        onDraw(c);
    }

    public boolean harnessTouch(MotionEvent e) {
        return onTouchEvent(e);
    }

    protected void onDraw(Canvas c) {
    }

    public boolean onTouchEvent(MotionEvent e) {
        return false;
    }

    public int getWidth() {
        return w;
    }

    public int getHeight() {
        return h;
    }

    public void invalidate() {
    }

    public void postInvalidate() {
    }

    public void postInvalidateDelayed(long ms) {
    }

    public void setSystemUiVisibility(int f) {
    }

    public boolean post(Runnable r) {
        r.run();
        return true;
    }
}
