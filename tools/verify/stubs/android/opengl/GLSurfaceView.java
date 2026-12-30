package android.opengl;

import android.content.Context;
import android.view.SurfaceHolder;
import android.view.View;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.opengles.GL10;

/** Runs the app's renderer on its own thread, against software GLES2. */
public class GLSurfaceView extends View {
    public static final int RENDERMODE_CONTINUOUSLY = 1;

    public interface Renderer {
        void onSurfaceCreated(GL10 gl, EGLConfig c);

        void onSurfaceChanged(GL10 gl, int w, int h);

        void onDrawFrame(GL10 gl);
    }

    public interface EGLConfigChooser {
        EGLConfig chooseConfig(EGL10 e, EGLDisplay d);
    }

    /** Set by the tests: which attribute lists this "GPU" accepts. */
    public static int harnessMaxSamples = 4;
    /** Draw only every n-th frame for real, so the game keeps real time on a slow machine. */
    public static int harnessEvery = 1;

    private Renderer r;
    private EGLConfigChooser chooser;
    private volatile boolean paused = true, stop;
    private volatile int w = 640, h = 360;
    public volatile int harnessFrames;
    public volatile Throwable harnessCrash;
    private final Object grab = new Object();
    private int[] shot;
    private boolean want;

    public GLSurfaceView(Context c) {
        super(c);
    }

    public void setEGLContextClientVersion(int v) {
    }

    public void setEGLConfigChooser(EGLConfigChooser c) {
        chooser = c;
    }

    public void setPreserveEGLContextOnPause(boolean b) {
    }

    public void setRenderMode(int m) {
        if (r == null) {
            throw new NullPointerException("setRenderer first");
        }
    }

    public SurfaceHolder getHolder() {
        return new SurfaceHolder() {
            @Override
            public void setFixedSize(int a, int b) {
                w = a;
                h = b;
            }
        };
    }

    public void setRenderer(Renderer x) {
        if (r != null) {
            throw new IllegalStateException("setRenderer has already been called");
        }
        r = x;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    loop();
                } catch (Throwable e) {
                    harnessCrash = e;
                    e.printStackTrace();
                }
            }
        }, "GLThread");
        t.setDaemon(true);
        t.start();
    }

    public void onResume() {
        paused = false;
    }

    public void onPause() {
        paused = true;
    }

    public void harnessStop() {
        stop = true;
    }

    private void loop() throws InterruptedException {
        while (paused) {
            Thread.sleep(5);
        }
        chooser.chooseConfig(new EGL10() {
            @Override
            public boolean eglChooseConfig(EGLDisplay d, int[] a, EGLConfig[] c, int size, int[] n) {
                for (int i = 0; a[i] != EGL_NONE; i += 2) {
                    if (a[i] == EGL_SAMPLES && a[i + 1] > harnessMaxSamples) {
                        n[0] = 0;
                        return true;
                    }
                }
                n[0] = 1;
                c[0] = new EGLConfig();
                return true;
            }
        }, new EGLDisplay());
        if (!GLES20.harnessInit(16, 16)) {
            throw new RuntimeException("no GL");
        }
        int cw = 0, ch = 0;
        boolean made = false;
        long next = System.nanoTime();
        while (!stop) {
            if (paused) {
                Thread.sleep(10);
                continue;
            }
            if (cw != w || ch != h) {
                cw = w;
                ch = h;
                target(cw, ch);
                if (!made) {
                    made = true;
                    r.onSurfaceCreated(null, null);
                }
                r.onSurfaceChanged(null, cw, ch);
            }
            boolean real = harnessFrames % harnessEvery == 0 || want;
            GLES20.harnessSkip(!real);
            r.onDrawFrame(null);
            if (want) {
                GLES20.harnessSkip(false);
                ByteBuffer b = ByteBuffer.allocateDirect(cw * ch * 4).order(ByteOrder.nativeOrder());
                GLES20.glReadPixels(0, 0, cw, ch, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b);
                synchronized (grab) {
                    shot = new int[cw * ch + 2];
                    shot[0] = cw;
                    shot[1] = ch;
                    for (int y = 0; y < ch; y++) {
                        for (int x = 0; x < cw; x++) {
                            int o = ((ch - 1 - y) * cw + x) * 4;
                            shot[2 + y * cw + x] = 0xFF000000 | (b.get(o) & 255) << 16 | (b.get(o + 1) & 255) << 8 | b.get(o + 2) & 255;
                        }
                    }
                    want = false;
                    grab.notifyAll();
                }
            }
            harnessFrames++;
            next += 16666667L;
            long wait = next - System.nanoTime();
            if (wait > 0) {
                Thread.sleep(wait / 1000000L, (int) (wait % 1000000L));
            } else {
                next = System.nanoTime();
            }
        }
    }

    private int fbo;

    private void target(int w, int h) {
        int[] t = new int[1];
        GLES20.glGenFramebuffers(1, t, 0);
        fbo = t[0];
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, t[0], 0);
        GLES20.glGenRenderbuffers(1, t, 0);
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, t[0]);
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, 0x88F0, w, h);
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, t[0]);
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_STENCIL_ATTACHMENT, GLES20.GL_RENDERBUFFER, t[0]);
    }

    /** The next frame as {width, height, argb...}. */
    public int[] harnessGrab() throws InterruptedException {
        synchronized (grab) {
            shot = null;
            want = true;
            while (shot == null) {
                grab.wait(200);
            }
            return shot;
        }
    }
}
