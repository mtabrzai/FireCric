package com.example.boundary.scene;

import android.opengl.GLES20;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

/** A skinned mesh from assets/models, in two parts: the body and the back-of-shirt print. */
final class Model {
    static final int STRIDE = 28;

    int vbo, ibo, count;
    int decalVbo, decalIbo, decalCount;
    int tex;

    Model(InputStream in) throws IOException {
        ByteBuffer b = Rig.read(in);
        b.position(4);
        int n = b.getInt();
        for (int i = 0; i < n; i++) {
            byte[] nm = new byte[b.getInt()];
            b.get(nm);
            int nv = b.getInt(), ni = b.getInt();
            int v = upload(b, nv * STRIDE, GLES20.GL_ARRAY_BUFFER);
            int x = upload(b, ni * 2, GLES20.GL_ELEMENT_ARRAY_BUFFER);
            if (ni % 2 != 0) {
                b.position(b.position() + 2);
            }
            if (i == 0) {
                vbo = v;
                ibo = x;
                count = ni;
            } else {
                decalVbo = v;
                decalIbo = x;
                decalCount = ni;
            }
        }
    }

    private Model() {
    }

    /** Builds a rigid mesh (one bone) from position/normal/uv triangles; 8 floats per vertex. */
    static Model rigid(float[] v, int mat) {
        int n = v.length / 8;
        ByteBuffer d = Gl.direct(n * STRIDE);
        ByteBuffer x = Gl.direct(n * 2);
        for (int i = 0; i < n; i++) {
            int o = i * 8;
            d.putFloat(v[o]).putFloat(v[o + 1]).putFloat(v[o + 2]);
            for (int k = 3; k < 6; k++) {
                d.put((byte) Math.round(v[o + k] * 127f));
            }
            d.put((byte) 0).put((byte) 0).put((byte) 0).put((byte) 0).put((byte) mat);
            d.put((byte) 255).put((byte) 0).put((byte) 0).put((byte) 0);
            d.putShort((short) (int) (v[o + 6] * 65535f)).putShort((short) (int) (v[o + 7] * 65535f));
            x.putShort((short) i);
        }
        d.position(0);
        x.position(0);
        Model m = new Model();
        m.vbo = Gl.buffer(GLES20.GL_ARRAY_BUFFER, d, n * STRIDE, GLES20.GL_STATIC_DRAW);
        m.ibo = Gl.buffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, x, n * 2, GLES20.GL_STATIC_DRAW);
        m.count = n;
        return m;
    }

    static Model sphere(float r, int seg, int rings, int mat) {
        float[] v = new float[seg * rings * 48];
        int o = 0;
        for (int i = 0; i < rings; i++) {
            for (int j = 0; j < seg; j++) {
                int[][] c = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j}, {i + 1, j + 1}, {i, j + 1}};
                for (int[] q : c) {
                    double a = Math.PI * q[0] / rings, b = 2 * Math.PI * q[1] / seg;
                    float x = (float) (Math.sin(a) * Math.cos(b)), y = (float) Math.cos(a), z = (float) (-Math.sin(a) * Math.sin(b));
                    float[] p = {x * r, y * r, z * r, x, y, z, q[1] / (float) seg, q[0] / (float) rings};
                    System.arraycopy(p, 0, v, o, 8);
                    o += 8;
                }
            }
        }
        return rigid(v, mat);
    }

    /** Upright cylinder from y0 to y1 with a domed top. */
    static Model post(float r, float y0, float y1, int seg, int mat) {
        java.util.ArrayList<float[]> l = new java.util.ArrayList<float[]>();
        float[][] prof = {{r, y0, 0f}, {r, y1 - r * 0.6f, 0f}, {r * 0.72f, y1 - r * 0.1f, 0.7f}, {0f, y1, 1f}};
        for (int k = 0; k < 3; k++) {
            for (int j = 0; j < seg; j++) {
                int[][] c = {{k, j}, {k, j + 1}, {k + 1, j + 1}, {k, j}, {k + 1, j + 1}, {k + 1, j}};
                for (int[] q : c) {
                    float[] p = prof[q[0]];
                    double b = 2 * Math.PI * q[1] / seg;
                    float up = p[2], h = (float) Math.sqrt(1 - up * up);
                    float cx = (float) Math.cos(b), cz = (float) -Math.sin(b);
                    l.add(new float[]{cx * p[0], p[1], cz * p[0], cx * h, up, cz * h, q[1] / (float) seg, (p[1] - y0) / (y1 - y0)});
                }
            }
        }
        float[] v = new float[l.size() * 8];
        for (int i = 0; i < l.size(); i++) {
            System.arraycopy(l.get(i), 0, v, i * 8, 8);
        }
        return rigid(v, mat);
    }

    private static int upload(ByteBuffer b, int bytes, int target) {
        ByteBuffer d = Gl.direct(bytes);
        ByteBuffer s = b.duplicate();
        s.limit(b.position() + bytes);
        d.put(s);
        d.position(0);
        b.position(b.position() + bytes);
        return Gl.buffer(target, d, bytes, GLES20.GL_STATIC_DRAW);
    }

    void draw(boolean decal) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, decal ? decalVbo : vbo);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, decal ? decalIbo : ibo);
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, STRIDE, 0);
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_BYTE, true, STRIDE, 12);
        GLES20.glVertexAttribPointer(2, 4, GLES20.GL_UNSIGNED_BYTE, false, STRIDE, 16);
        GLES20.glVertexAttribPointer(3, 4, GLES20.GL_UNSIGNED_BYTE, true, STRIDE, 20);
        GLES20.glVertexAttribPointer(4, 2, GLES20.GL_UNSIGNED_SHORT, true, STRIDE, 24);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, decal ? decalCount : count, GLES20.GL_UNSIGNED_SHORT, 0);
    }
}
