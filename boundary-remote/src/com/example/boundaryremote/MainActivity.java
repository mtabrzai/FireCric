package com.example.boundaryremote;

import android.app.Activity;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.List;

/** Boundary Companion: joins the screens, the motion sensors, the Wi-Fi and the vibration motor. */
public class MainActivity extends Activity implements Brain.Shell {

    private Brain brain;
    private Motion motion;
    private PhoneUiView ui;
    private PairingPrefs prefs;
    private Vibrator vibrator;
    private AudioAttributes feel;
    private WifiManager.WifiLock wifiLock;
    private WifiManager.MulticastLock castLock;
    private volatile boolean visible;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        useWholeScreen();
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        prefs = new PairingPrefs(this);
        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        feel = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wifi != null) {
            // without this many phones let the Wi-Fi doze between packets, and the bat stutters
            wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "boundary:bat");
            wifiLock.setReferenceCounted(false);
            castLock = wifi.createMulticastLock("boundary:find");
            castLock.setReferenceCounted(false);
        }
        brain = new Brain(this, phoneName(), prefs.deviceId(), Motion.available(this));
        motion = new Motion(this, brain.bat());
        ui = new PhoneUiView(this, brain);
        setContentView(ui);
        if (prefs.has()) {
            brain.resume(prefs.name(), prefs.host(), prefs.port(), prefs.code());
        }
    }

    private String phoneName() {
        String n = null;
        try {
            n = Settings.Global.getString(getContentResolver(), "device_name");
        } catch (RuntimeException ignored) {
            // not every phone lets apps read it
        }
        return n != null && !n.trim().isEmpty() ? n.trim() : Build.MODEL == null || Build.MODEL.isEmpty() ? "Phone" : Build.MODEL;
    }

    /** Draws under a camera cut-out too, on the Android versions that have the setting. */
    private void useWholeScreen() {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                WindowManager.LayoutParams.class.getField("layoutInDisplayCutoutMode").setInt(lp, 1);
                getWindow().setAttributes(lp);
            } catch (ReflectiveOperationException ignored) {
                // the screen is simply a little shorter
            }
        }
        hideBars();
    }

    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            hideBars();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        motion.start();
        brain.back();
        if (wifiLock != null) {
            wifiLock.acquire();
        }
        search();
    }

    @Override
    protected void onPause() {
        super.onPause();
        visible = false;
        brain.away();
        motion.stop();
        if (wifiLock != null && wifiLock.isHeld()) {
            wifiLock.release();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        brain.close();
    }

    /** Looks for TVs in the background for as long as the app needs one. */
    private void search() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (visible) {
                    if (brain.searching()) {
                        if (castLock != null) {
                            castLock.acquire();
                        }
                        List<Brain.Tv> l = Discovery.sweep(Protocol.DEFAULT_UDP_PORT);
                        if (castLock != null && castLock.isHeld()) {
                            castLock.release();
                        }
                        brain.found(l);
                    }
                    try {
                        Thread.sleep(700);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }, "boundary-search");
        t.setDaemon(true);
        t.start();
    }

    // =====================================================================
    // Keys: volume up runs, volume down turns back
    // =====================================================================
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean up = k == KeyEvent.KEYCODE_VOLUME_UP;
        if ((up || k == KeyEvent.KEYCODE_VOLUME_DOWN) && brain.inMatch()) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                brain.call(up, true);
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (brain.inMatch()) {
            brain.tap("pause");
        } else {
            super.onBackPressed();
        }
    }

    // =====================================================================
    // Brain.Shell
    // =====================================================================
    @Override
    public void refresh() {
        PhoneUiView v = ui;
        if (v != null) {
            v.postInvalidate();
        }
    }

    @Override
    public void remember(String name, String host, int port, String code) {
        prefs.save(name, host, port, code);
    }

    @Override
    public void buzz(int kind, float strength) {
        long[] p;
        switch (kind) {
            case Brain.BUZZ_TICK: p = new long[]{0, 8 + Math.round(12 * strength)}; break;
            case Brain.BUZZ_SET: p = new long[]{0, 60, 70, 120}; break;
            case Brain.BUZZ_HIT: p = new long[]{0, 25 + Math.round(75 * strength)}; break;
            case Brain.BUZZ_EDGE: p = new long[]{0, 18, 35, 18}; break;
            case Brain.BUZZ_BLOCK: p = new long[]{0, 30}; break;
            case Brain.BUZZ_FOUR: p = new long[]{0, 70, 60, 70, 60, 160}; break;
            case Brain.BUZZ_SIX: p = new long[]{0, 80, 50, 80, 50, 80, 50, 320}; break;
            case Brain.BUZZ_WICKET: p = new long[]{0, 420}; break;
            case Brain.BUZZ_RUN: p = new long[]{0, 30}; break;
            case Brain.BUZZ_WIN: p = new long[]{0, 90, 60, 90, 60, 90, 60, 90, 60, 420}; break;
            case Brain.BUZZ_LOSE: p = new long[]{0, 260, 120, 420}; break;
            default: p = new long[]{0, 45, 55, 45}; break;
        }
        try {
            if (vibrator != null) {
                vibrator.vibrate(p, -1, feel);
            }
        } catch (RuntimeException ignored) {
            // feedback only
        }
    }
}
