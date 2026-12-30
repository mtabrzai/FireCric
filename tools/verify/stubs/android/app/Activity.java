package android.app;

import android.content.Context;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

public class Activity extends Context {
    private final Window window = new Window();
    public View harnessContent;
    public boolean harnessFinished;

    protected void onCreate(Bundle b) {
    }

    protected void onResume() {
    }

    protected void onPause() {
    }

    protected void onDestroy() {
    }

    public void onWindowFocusChanged(boolean f) {
    }

    public boolean onKeyDown(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_BACK) {
            onBackPressed();
            return true;
        }
        return false;
    }

    public boolean dispatchKeyEvent(KeyEvent e) {
        return e.getAction() == KeyEvent.ACTION_DOWN && onKeyDown(e.getKeyCode(), e);
    }

    public void onBackPressed() {
        harnessFinished = true;
    }

    public Window getWindow() {
        return window;
    }

    public WindowManager getWindowManager() {
        return new WindowManager.Harness();
    }

    public void setContentView(View v) {
        harnessContent = v;
    }

    public void setVolumeControlStream(int s) {
    }

    // ---- driven by the tests, in the order Android does it
    public void harnessStart() {
        onCreate(null);
        onResume();
        onWindowFocusChanged(true);
    }

    public void harnessStop() {
        onPause();
        onDestroy();
    }

    public void harnessPause(boolean paused) {
        if (paused) {
            onPause();
        } else {
            onResume();
        }
    }

    public boolean harnessKey(int k) {
        boolean d = dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, k));
        dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, k));
        return d;
    }
}
