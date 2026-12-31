package com.example.boundary.scene;

import android.graphics.Bitmap;
import android.opengl.GLES20;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Small wrappers over OpenGL ES 2.0. */
final class Gl {

    static int program(String vs, String fs, String... attribs) {
        int p = GLES20.glCreateProgram();
        int v = shader(GLES20.GL_VERTEX_SHADER, vs), f = shader(GLES20.GL_FRAGMENT_SHADER, fs);
        if (v == 0 || f == 0) {
            return 0;
        }
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        for (int i = 0; i < attribs.length; i++) {
            GLES20.glBindAttribLocation(p, i, attribs[i]);
        }
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) {
            Log.w("Boundary", "link: " + GLES20.glGetProgramInfoLog(p));
            return 0;
        }
        GLES20.glDeleteShader(v);
        GLES20.glDeleteShader(f);
        return p;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            Log.w("Boundary", "shader: " + GLES20.glGetShaderInfoLog(s) + "\n" + src);
            return 0;
        }
        return s;
    }

    static ByteBuffer direct(int bytes) {
        return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
    }

    static int buffer(int target, ByteBuffer data, int bytes, int usage) {
        int[] b = new int[1];
        GLES20.glGenBuffers(1, b, 0);
        GLES20.glBindBuffer(target, b[0]);
        GLES20.glBufferData(target, bytes, data, usage);
        return b[0];
    }

    /** Uploads a bitmap with straight alpha (GLUtils would premultiply) and mipmaps. */
    static int texture(Bitmap bmp, boolean repeat, boolean mips) {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        upload(t[0], bmp, repeat, mips);
        return t[0];
    }

    /** A decoded picture, ready to be handed to the graphics chip. */
    static final class Pixels {
        String name;
        int w, h;
        ByteBuffer data;
    }

    static void upload(int tex, Bitmap bmp, boolean repeat, boolean mips) {
        upload(tex, pixels(bmp), repeat, mips);
    }

    static int texture(Pixels p, boolean repeat, boolean mips) {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        upload(t[0], p, repeat, mips);
        return t[0];
    }

    /** Unpacks a bitmap. Any thread may do this. */
    static Pixels pixels(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w];
        ByteBuffer d = direct(w * h * 4);
        byte[] row = new byte[w * 4];
        for (int y = 0; y < h; y++) {
            bmp.getPixels(px, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                int c = px[x];
                row[x * 4] = (byte) (c >> 16);
                row[x * 4 + 1] = (byte) (c >> 8);
                row[x * 4 + 2] = (byte) c;
                row[x * 4 + 3] = (byte) (c >>> 24);
            }
            d.put(row);
        }
        d.position(0);
        Pixels o = new Pixels();
        o.w = w;
        o.h = h;
        o.data = d;
        return o;
    }

    private static void upload(int tex, Pixels p, boolean repeat, boolean mips) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        int wrap = repeat ? GLES20.GL_REPEAT : GLES20.GL_CLAMP_TO_EDGE;
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER,
                mips ? GLES20.GL_LINEAR_MIPMAP_LINEAR : GLES20.GL_LINEAR);
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, p.w, p.h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, p.data);
        if (mips) {
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
        }
    }

    private Gl() {
    }
}
