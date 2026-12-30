package com.example.boundary;

import android.content.Context;
import android.opengl.GLSurfaceView;
import android.util.Log;

import com.example.boundary.scene.Scene;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.opengles.GL10;

/**
 * Hosts the 3D scene. The game itself advances on the drawing thread, so what is shown and
 * what is judged are always the same moment. Resolution adapts to the speed of the TV.
 */
public class GameView extends GLSurfaceView {

    public interface Host {
        /** Advances the game to this time (ms, SessionServer.clock()). */
        void frame(double now);

        void sceneReady();

        /** This device cannot draw the scene. */
        void sceneFailed(Throwable t);

        /** True while a change of resolution would not disturb play. */
        boolean idle();

        void saveTier(int tier, boolean settled);
    }

    private static final int[][] TIERS = {{960, 540}, {1280, 720}, {1920, 1080}};

    private final Scene scene;
    private final Host host;
    private int tier;
    private boolean settled;
    private final float period;
    private double last, sum, since;
    private int frames, slow;
    private volatile boolean ok;

    public GameView(Context c, Scene s, Host h, int savedTier, boolean settled, float refreshHz) {
        super(c);
        scene = s;
        host = h;
        tier = Math.max(0, Math.min(2, savedTier));
        this.settled = settled;
        period = 1000f / Math.max(24f, Math.min(120f, refreshHz));
        scene.quality = tier == 0 ? 0 : 1;
        setEGLContextClientVersion(2);
        setEGLConfigChooser(new Chooser());
        setPreserveEGLContextOnPause(true);
        getHolder().setFixedSize(TIERS[tier][0], TIERS[tier][1]);
        setRenderer(new Loop());
        setRenderMode(RENDERMODE_CONTINUOUSLY);
    }

    private void step(int to, final boolean done) {
        tier = to;
        settled = done;
        slow = 0;
        since = 0;
        host.saveTier(tier, settled);
        scene.quality = tier == 0 ? 0 : 1;
        final int[] s = TIERS[tier];
        post(new Runnable() {
            @Override
            public void run() {
                getHolder().setFixedSize(s[0], s[1]);
            }
        });
    }

    /** Watches the frame rate: tries full HD once in the menu, steps down if play is not smooth. */
    private void pace(double now) {
        double d = now - last;
        last = now;
        if (d > 250 || since == 0) {
            since = now;
            sum = frames = 0;
            return;
        }
        sum += d;
        frames++;
        if (now - since < 2500) {
            return;
        }
        double avg = sum / Math.max(1, frames);
        since = now;
        sum = frames = 0;
        if (avg > period * 1.45) {
            slow++;
            if (tier == 2 && !settled) {
                step(1, true);
            } else if (slow >= 2 && tier > 0) {
                step(tier - 1, true);
            }
        } else {
            slow = 0;
            if (!settled && host.idle()) {
                if (tier == 1 && avg < period * 1.08) {
                    step(2, false);
                } else if (tier == 2) {
                    settled = true;
                    host.saveTier(tier, true);
                }
            }
        }
    }

    private final class Loop implements Renderer {
        @Override
        public void onSurfaceCreated(GL10 gl, EGLConfig config) {
            try {
                scene.init();
                ok = true;
                host.sceneReady();
            } catch (Throwable t) {
                ok = false;
                Log.e("Boundary", "scene failed", t);
                host.sceneFailed(t);
            }
        }

        @Override
        public void onSurfaceChanged(GL10 gl, int w, int h) {
            scene.resize(w, h);
        }

        @Override
        public void onDrawFrame(GL10 gl) {
            double now = SessionServer.clock();
            host.frame(now);
            if (ok) {
                scene.draw(now);
                pace(now);
            }
        }
    }

    /** Prefers smooth edges and a stencil buffer, but accepts whatever the TV offers. */
    private static final class Chooser implements EGLConfigChooser {
        private static final int[][] WANT = { // r g b depth stencil samples
                {8, 8, 8, 24, 8, 4}, {8, 8, 8, 16, 8, 4}, {8, 8, 8, 24, 8, 0}, {8, 8, 8, 16, 8, 0},
                {8, 8, 8, 16, 0, 0}, {5, 6, 5, 16, 8, 0}, {5, 6, 5, 16, 0, 0}};

        @Override
        public EGLConfig chooseConfig(EGL10 egl, EGLDisplay d) {
            for (int[] w : WANT) {
                int[] a = {EGL10.EGL_RED_SIZE, w[0], EGL10.EGL_GREEN_SIZE, w[1], EGL10.EGL_BLUE_SIZE, w[2], EGL10.EGL_DEPTH_SIZE, w[3],
                        EGL10.EGL_STENCIL_SIZE, w[4], EGL10.EGL_SAMPLE_BUFFERS, w[5] > 0 ? 1 : 0, EGL10.EGL_SAMPLES, w[5],
                        EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE};
                int[] n = new int[1];
                EGLConfig[] c = new EGLConfig[1];
                if (egl.eglChooseConfig(d, a, c, 1, n) && n[0] > 0 && c[0] != null) {
                    return c[0];
                }
            }
            throw new IllegalArgumentException("no usable display configuration");
        }
    }
}
