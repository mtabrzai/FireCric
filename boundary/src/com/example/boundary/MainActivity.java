package com.example.boundary;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.example.boundary.game.Match;
import com.example.boundary.game.Place;
import com.example.boundary.scene.RemoteBat;
import com.example.boundary.scene.Scene;

import java.util.Random;

/** Boundary on the TV: joins the game logic to the 3D scene, the screens, the sound and the remote. */
public class MainActivity extends Activity implements GameView.Host, Console.Screen, HudView.Phones {

    private final Match match = new Match();
    private final RemoteBat remoteBat = new RemoteBat();
    private final Console console = new Console(match, remoteBat, this);
    private Scene scene;
    private GameView view;
    private HudView hud;
    private SoundBank sound;
    private SessionServer server;
    private SharedPreferences prefs;
    private float loud;
    private double lastFrame, lastHud;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("boundary", MODE_PRIVATE);
        String code = prefs.getString("code", null);
        if (code == null || PairingCode.digits(code).length() != 6) {
            code = PairingCode.newCode(new Random());
            prefs.edit().putString("code", code).apply();
        }
        match.loadLadder(prefs.getString("ladder", ""));
        match.setLevels(prefs.getBoolean("levels", true));
        match.setGround(prefs.getInt("ground", match.quickGround()));
        match.setLight(prefs.getInt("light", match.quickLight()));
        match.setPitch(prefs.getInt("pitch", match.quickPitch()));
        match.setOvers(prefs.getInt("overs", 5));
        match.setDifficulty(prefs.getInt("level", 0));
        match.setAutoRun(prefs.getBoolean("auto", true));
        match.setAssist(prefs.getBoolean("assist", true));
        match.setLeftHanded(0, prefs.getBoolean("left0", false));
        match.setLeftHanded(1, prefs.getBoolean("left1", false));

        hud = new HudView(this, match);
        hud.setPhones(this);
        hud.setPairing(PairingCode.display(code), tvName());
        scene = new Scene(getAssets(), match, remoteBat);
        FrameLayout root = new FrameLayout(this);
        float hz = getWindowManager().getDefaultDisplay().getRefreshRate();
        view = new GameView(this, scene, this, prefs.getInt("tier", 1), prefs.getBoolean("settled", false), hz);
        root.addView(view);
        root.addView(hud);
        setContentView(root);
        sound = new SoundBank(this);

        final SessionServer s = new SessionServer(Protocol.DEFAULT_TCP_PORT, Protocol.DEFAULT_UDP_PORT, code, tvName(), console);
        server = s;
        console.attach(s);
        new Thread(new Runnable() {
            @Override
            public void run() {
                if (!s.open(120)) {
                    Log.w("Boundary", "phones cannot connect; playing with the remote only");
                }
            }
        }, "boundary-listen").start();
    }

    private String tvName() {
        try {
            String n = Settings.Global.getString(getContentResolver(), "device_name");
            if (n != null && !n.trim().isEmpty()) {
                return n.trim();
            }
        } catch (RuntimeException ignored) {
            // fall back to the model
        }
        return Build.MODEL == null || Build.MODEL.isEmpty() ? "Fire TV" : Build.MODEL;
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideBars();
        view.onResume();
        sound.resume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        match.pause();
        view.onPause();
        sound.pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        scene.close();
        server.stop();
        sound.release();
    }

    @Override
    public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) {
            hideBars();
        }
    }

    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    // =====================================================================
    // GameView.Host: the drawing thread runs the game
    // =====================================================================
    @Override
    public void frame(double now) {
        float dt = (float) Math.min(0.1, Math.max(0, (now - lastFrame) / 1000));
        lastFrame = now;
        for (Match.Ev e : console.frame(now)) {
            scene.event(e);
            sound.event(e);
            loud = e.type == Match.EV_SIX || e.type == Match.EV_WIN ? 0.75f : e.type == Match.EV_FOUR ? 0.6f
                    : e.type == Match.EV_BAT ? Math.max(loud, 0.4f) : loud;
        }
        loud = Math.max(0f, loud - dt * 0.16f);
        Place at = match.place();
        sound.place(at.home.venue, at.light);
        boolean coming = scene.arriving();
        hud.setComing(coming);
        hud.setCurtain(match.phase() == Match.Phase.INTRO && coming);
        sound.crowd(match.isPaused() ? 0.10f : 0.26f + loud * 0.5f + (match.phase() == Match.Phase.DELIVERY ? 0.05f : 0f), dt);
        if (now - lastHud > 32) {
            lastHud = now;
            hud.postInvalidate();
        }
    }

    @Override
    public void sceneReady() {
        hud.setLoading(false);
    }

    @Override
    public void sceneFailed(Throwable t) {
        // no usable 3D: carry on with the top-down map so the game is still playable
        hud.setFlatView(true);
        hud.setLoading(false);
    }

    @Override
    public boolean idle() {
        return match.phase() == Match.Phase.LOBBY;
    }

    @Override
    public void saveTier(int tier, boolean settled) {
        prefs.edit().putInt("tier", tier).putBoolean("settled", settled).apply();
    }

    // =====================================================================
    // Console.Screen
    // =====================================================================
    @Override
    public boolean hasMenu() {
        return hud.hasMenu();
    }

    @Override
    public String focused() {
        return hud.focused();
    }

    @Override
    public void move(int d) {
        hud.move(d);
    }

    @Override
    public void lost(String who) {
        hud.setLostPlayer(who);
    }

    @Override
    public void aim(boolean remotePlaying, float deg, boolean loft) {
        hud.setRemoteAim(remotePlaying, deg, loft);
    }

    @Override
    public void address(String ip) {
        hud.setAddress(ip);
    }

    @Override
    public void refresh() {
        hud.postInvalidate();
    }

    @Override
    public void click() {
        sound.play("tick", 0.6f, 1f);
    }

    @Override
    public void save() {
        prefs.edit().putBoolean("levels", match.levels()).putString("ladder", match.ladder().save())
                .putInt("ground", match.quickGround()).putInt("light", match.quickLight()).putInt("pitch", match.quickPitch())
                .putInt("overs", match.quickOvers()).putInt("level", match.difficulty()).putBoolean("auto", match.autoRun())
                .putBoolean("assist", match.assist()).putBoolean("left0", match.leftHanded(0)).putBoolean("left1", match.leftHanded(1)).apply();
    }

    @Override
    public String phoneName(int slot) {
        return console.phoneName(slot);
    }

    // =====================================================================
    // Fire TV remote
    // =====================================================================
    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        int key;
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: key = Console.UP; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: key = Console.DOWN; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: key = Console.LEFT; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: key = Console.RIGHT; break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A: key = Console.OK; break;
            case KeyEvent.KEYCODE_BACK: key = Console.BACK; break;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE: key = Console.PLAY; break;
            default: return super.onKeyDown(k, e);
        }
        return console.key(key, e.getRepeatCount() > 0) || super.onKeyDown(k, e);
    }
}
