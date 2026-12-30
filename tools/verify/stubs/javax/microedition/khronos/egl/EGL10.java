package javax.microedition.khronos.egl;

public interface EGL10 {
    int EGL_ALPHA_SIZE = 0x3021, EGL_BLUE_SIZE = 0x3022, EGL_GREEN_SIZE = 0x3023, EGL_RED_SIZE = 0x3024, EGL_DEPTH_SIZE = 0x3025,
            EGL_STENCIL_SIZE = 0x3026, EGL_SAMPLES = 0x3031, EGL_SAMPLE_BUFFERS = 0x3032, EGL_NONE = 0x3038, EGL_RENDERABLE_TYPE = 0x3040;

    boolean eglChooseConfig(EGLDisplay d, int[] a, EGLConfig[] c, int size, int[] n);
}
