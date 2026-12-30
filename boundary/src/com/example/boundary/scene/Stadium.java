package com.example.boundary.scene;

import android.opengl.GLES20;

import com.example.boundary.game.Field;

import java.nio.ByteBuffer;
import java.util.Random;

/**
 * Builds the ground: two tiers of stands full of spectators, a cantilevered roof, LED boards,
 * big screens, sight screens, floodlight pylons and the rope. Lighting is baked into vertex
 * colours, so the whole bowl costs only a handful of draw calls.
 *
 * Vertex: position 3f, colour 4ub, uv 2f = 24 bytes. Alpha carries "emissive" for lights.
 */
final class Stadium {
    static final int STRIDE = 24;
    private static final int SEG = 72;

    static final class Batch {
        private ByteBuffer d = Gl.direct(1 << 16);
        int vbo, count;

        void v(float x, float y, float z, int rgba, float u, float v) {
            if (d.remaining() < STRIDE) {
                ByteBuffer n = Gl.direct(d.capacity() * 2);
                d.flip();
                n.put(d);
                d = n;
            }
            d.putFloat(x).putFloat(y).putFloat(z);
            d.put((byte) (rgba >> 24)).put((byte) (rgba >> 16)).put((byte) (rgba >> 8)).put((byte) rgba);
            d.putFloat(u).putFloat(v);
            count++;
        }

        void quad(float[] a, float[] b, float[] c, float[] e, int ca, int cb, int cc, int ce, float u0, float v0, float u1, float v1) {
            v(a[0], a[1], a[2], ca, u0, v0);
            v(b[0], b[1], b[2], cb, u1, v0);
            v(c[0], c[1], c[2], cc, u1, v1);
            v(a[0], a[1], a[2], ca, u0, v0);
            v(c[0], c[1], c[2], cc, u1, v1);
            v(e[0], e[1], e[2], ce, u0, v1);
        }

        void upload() {
            int n = d.position();
            d.position(0);
            vbo = Gl.buffer(GLES20.GL_ARRAY_BUFFER, d, n, GLES20.GL_STATIC_DRAW);
            d = null;
        }

        void draw() {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
            GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, STRIDE, 0);
            GLES20.glVertexAttribPointer(1, 4, GLES20.GL_UNSIGNED_BYTE, true, STRIDE, 12);
            GLES20.glVertexAttribPointer(2, 2, GLES20.GL_FLOAT, false, STRIDE, 16);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count);
        }
    }

    final Batch seats = new Batch(), plain = new Batch(), crowd = new Batch(), boards = new Batch(), sky = new Batch(),
            ground = new Batch(), pitch = new Batch(), rope = new Batch(), screens = new Batch();
    /** Lamp positions for the glow sprites: x, y, z, size. */
    final float[][] lamps;
    /** A sample of seats, for camera flashes. */
    final float[][] flashes = new float[160][3];

    private static int col(float r, float g, float b, float e) {
        return ((int) (M4.clamp(r, 0, 1) * 255) << 24) | ((int) (M4.clamp(g, 0, 1) * 255) << 16)
                | ((int) (M4.clamp(b, 0, 1) * 255) << 8) | (int) (M4.clamp(e, 0, 1) * 255);
    }

    private static int grey(float v) {
        return col(v, v, v, 0);
    }

    private static float[] at(float ang, float r, float y) {
        return new float[]{(float) Math.sin(ang) * r, y, (float) -Math.cos(ang) * r};
    }

    Stadium() {
        Random rnd = new Random(12);
        ring(plain, 73.5f, 0f, 73.5f, 1.35f, col(.16f, .20f, .22f, 0), col(.30f, .36f, .38f, 0), 0, 0);
        // lower tier, concourse, upper tier, back wall
        tier(74f, 1.35f, 96f, 12.8f, 24, rnd, 0.94f, 0.62f);
        ring(plain, 96f, 12.8f, 96.6f, 16.0f, col(.10f, .13f, .16f, 0), col(.14f, .18f, .22f, 0), 0, 0);
        tier(94.5f, 16.8f, 114f, 30.5f, 21, rnd, 0.72f, 0.42f);
        ring(plain, 94.5f, 15.3f, 94.5f, 16.8f, col(.10f, .42f, .40f, .85f), col(.55f, .85f, .30f, 1f), 0, 0);   // LED ribbon
        ring(plain, 114f, 30.5f, 115.5f, 36f, col(.10f, .12f, .15f, 0), col(.05f, .06f, .09f, 0), 0, 0);
        roof();
        screens();
        // boards and rope
        for (int i = 0; i < 80; i++) {
            float a0 = i * 2f * (float) Math.PI / 80, a1 = (i + 1) * 2f * (float) Math.PI / 80;
            float u0 = (i % 4) * 0.25f, u1 = u0 + 0.25f;
            int c = grey(1f);
            boards.quad(at(a0, Field.BOARDS, 0.02f), at(a1, Field.BOARDS, 0.02f), at(a1, Field.BOARDS + 0.25f, 1.0f), at(a0, Field.BOARDS + 0.25f, 1.0f),
                    c, c, c, c, u0, 0.5f, u1, 0f);
        }
        ring(plain, 70.25f, 1.0f, 70.6f, 0f, col(.06f, .07f, .08f, 0), col(.03f, .03f, .04f, 0), 0, 0);
        rope();
        // ground plane: u,v are computed in the shader from x,z
        for (int i = 0; i < SEG; i++) {
            float a0 = i * 2f * (float) Math.PI / SEG, a1 = (i + 1) * 2f * (float) Math.PI / SEG;
            float[] r = {0f, 24f, 50f, 77.5f};
            for (int k = 0; k < 3; k++) {
                int c = grey(1f);
                ground.quad(at(a0, r[k], 0), at(a1, r[k], 0), at(a1, r[k + 1], 0), at(a0, r[k + 1], 0), c, c, c, c, 0, 0, 0, 0);
            }
        }
        float px = 1.525f, pz = 11.8f, py = 0.012f;
        int w = grey(1f);
        pitch.quad(new float[]{-px, py, pz}, new float[]{px, py, pz}, new float[]{px, py, -pz}, new float[]{-px, py, -pz}, w, w, w, w, 0, 1, 1, 0);
        skyDome();
        lamps = pylons();
        for (Batch b : new Batch[]{seats, plain, crowd, boards, sky, ground, pitch, rope, screens}) {
            b.upload();
        }
    }

    private void ring(Batch b, float r0, float y0, float r1, float y1, int c0, int c1, float v0, float v1) {
        for (int i = 0; i < SEG; i++) {
            float a0 = i * 2f * (float) Math.PI / SEG, a1 = (i + 1) * 2f * (float) Math.PI / SEG;
            b.quad(at(a0, r0, y0), at(a1, r0, y0), at(a1, r1, y1), at(a0, r1, y1), c0, c0, c1, c1, 0.5f, 0.5f, 0.5f, 0.5f);
        }
    }

    /** One bank of seating with its spectators. */
    private void tier(float r0, float y0, float r1, float y1, int rows, Random rnd, float lit0, float lit1) {
        for (int i = 0; i < SEG; i++) {
            float a0 = i * 2f * (float) Math.PI / SEG, a1 = (i + 1) * 2f * (float) Math.PI / SEG;
            float bay = i % 6 == 0 ? 0.80f : 1f;
            float u = 1f;
            float v = rows / 8f;
            float side = 0.90f + 0.10f * (float) Math.cos(a0 * 4);         // brighter under each pylon
            seats.quad(at(a0, r0, y0), at(a1, r0, y0), at(a1, r1, y1), at(a0, r1, y1),
                    grey(lit0 * bay * side), grey(lit0 * bay * side), grey(lit1 * bay * side), grey(lit1 * bay * side),
                    0, v, u * 0.88f * (r0 + r1) / 160f * 2f, 0);
        }
        for (int r = 0; r < rows; r++) {
            float t = (r + 0.35f) / rows;
            float rr = M4.lerp(r0, r1, t), y = M4.lerp(y0, y1, t) + 0.10f;
            float lit = M4.lerp(lit0, lit1, t);
            float circ = 2f * (float) Math.PI * rr;
            int strips = Math.round(circ / 11f);
            for (int s = 0; s < strips; s++) {
                float a0 = s * 2f * (float) Math.PI / strips, a1 = a0 + 2f * (float) Math.PI / strips * 0.965f;
                float mid = (a0 + a1) / 2f;
                // sight screens and the dressing-room balcony stay clear
                float fromEnd = Math.min(Math.abs(M4.angleTo(mid, 0f)), Math.abs(M4.angleTo(mid, (float) Math.PI)));
                if (r0 < 90f && r < 9 && fromEnd < 0.115f || rnd.nextFloat() < 0.045f) {
                    continue;
                }
                float u0 = rnd.nextInt(20) / 20f;
                int row = rnd.nextInt(2);
                float v0 = row * 0.25f;
                float l = lit * (0.86f + 0.24f * rnd.nextFloat()) * (0.90f + 0.10f * (float) Math.cos(mid * 4));
                // alpha = this strip's random phase, used by the crowd shader
                int c0 = col(l * 0.80f, l * 0.82f, l * 0.90f, rnd.nextFloat());
                int c = (c0 & 0xFF) | col(l, l * 0.98f, l * 0.95f, 0);
                float h = 1.28f;
                float[] p0 = at(a0, rr, y), p1 = at(a1, rr, y);
                float[] p2 = at(a1, rr + 0.12f, y + h), p3 = at(a0, rr + 0.12f, y + h);
                crowd.quad(p0, p1, p2, p3, c0, c0, c, c, u0, v0 + 0.248f, u0 + 1f, v0 + 0.004f);
                if (rnd.nextInt(6) == 0) {
                    int k = rnd.nextInt(flashes.length);
                    flashes[k] = at(a0 + (a1 - a0) * rnd.nextFloat(), rr - 0.2f, y + 1.0f);
                }
            }
        }
        for (float[] f : flashes) {
            if (f[1] == 0f) {
                float[] p = at(rnd.nextFloat() * 6.28f, 90f, 10f);
                f[0] = p[0];
                f[1] = p[1];
                f[2] = p[2];
            }
        }
    }

    private void roof() {
        float in = 90f, out = 116f, yi = 42.5f, yo = 37f;
        for (int i = 0; i < SEG; i++) {
            float a0 = i * 2f * (float) Math.PI / SEG, a1 = (i + 1) * 2f * (float) Math.PI / SEG;
            float rib = i % 2 == 0 ? 1f : 0.90f;
            // underside glows with bounced floodlight; top catches the dusk
            plain.quad(at(a0, out, yo), at(a1, out, yo), at(a1, in, yi), at(a0, in, yi),
                    col(.20f * rib, .24f * rib, .30f * rib, 0), col(.20f * rib, .24f * rib, .30f * rib, 0),
                    col(.62f * rib, .68f * rib, .74f * rib, .15f), col(.62f * rib, .68f * rib, .74f * rib, .15f), .5f, .5f, .5f, .5f);
            // lamp strip round the inner lip
            plain.quad(at(a0, in, yi), at(a1, in, yi), at(a1, in - 0.4f, yi + 1.3f), at(a0, in - 0.4f, yi + 1.3f),
                    col(1f, 1f, .92f, 1f), col(1f, 1f, .92f, 1f), col(.80f, .86f, .88f, 1f), col(.80f, .86f, .88f, 1f), .5f, .5f, .5f, .5f);
            // steel masts
            if (i % 3 == 0) {
                float w = 0.004f;
                int c = col(.30f, .34f, .40f, 0);
                plain.quad(at(a0 - w, 115f, 34f), at(a0 + w, 115f, 34f), at(a0 + w, 102f, 52f), at(a0 - w, 102f, 52f), c, c, c, c, .5f, .5f, .5f, .5f);
                plain.quad(at(a0 - w * .4f, 102f, 52f), at(a0 + w * .4f, 102f, 52f), at(a0 + w * .4f, in + 1, yi + .4f), at(a0 - w * .4f, in + 1, yi + .4f), c, c, c, c, .5f, .5f, .5f, .5f);
            }
        }
    }

    /** Sight screens at both ends and two giant screens on the upper tier. */
    private void screens() {
        for (int e = 0; e < 2; e++) {
            float a = e == 0 ? 0f : (float) Math.PI;
            float w = 0.088f;
            int c = col(.085f, .125f, .135f, 0), d = col(.125f, .18f, .19f, 0);
            plain.quad(at(a - w, 73.2f, 0.2f), at(a + w, 73.2f, 0.2f), at(a + w, 73.2f, 6.6f), at(a - w, 73.2f, 6.6f), c, c, d, d, .5f, .5f, .5f, .5f);
        }
        float[] at = {0.62f, -0.62f, 3.14f - 0.62f, 3.14f + 0.62f};
        for (float a : at) {
            float w = 0.095f, r = 92f, y0 = 17.5f, y1 = 27.5f;
            int f = col(.03f, .04f, .05f, 0), c = grey(1f);
            plain.quad(at(a - w * 1.07f, r + .3f, y0 - .7f), at(a + w * 1.07f, r + .3f, y0 - .7f), at(a + w * 1.07f, r + .3f, y1 + .7f), at(a - w * 1.07f, r + .3f, y1 + .7f), f, f, f, f, .5f, .5f, .5f, .5f);
            screens.quad(at(a - w, r, y0), at(a + w, r, y0), at(a + w, r, y1), at(a - w, r, y1), c, c, c, c, 0, 1, 1, 0);
        }
    }

    private void rope() {
        int n = 144;
        for (int i = 0; i < n; i++) {
            float a0 = i * 2f * (float) Math.PI / n, a1 = (i + 1) * 2f * (float) Math.PI / n;
            float r = Field.ROPE, w = 0.24f, h = 0.20f;
            boolean mark = i % 6 == 0;
            int lo = mark ? col(.42f, .52f, .14f, 0) : col(.52f, .54f, .55f, 0), hi = mark ? col(.86f, 1f, .42f, .3f) : col(1f, 1f, .97f, .3f);
            rope.quad(at(a0, r - w, 0f), at(a1, r - w, 0f), at(a1, r, h), at(a0, r, h), lo, lo, hi, hi, .5f, .5f, .5f, .5f);
            rope.quad(at(a0, r, h), at(a1, r, h), at(a1, r + w, 0f), at(a0, r + w, 0f), hi, hi, lo, lo, .5f, .5f, .5f, .5f);
        }
    }

    private void skyDome() {
        int seg = 36;
        float[] el = {-2f, 8f, 20f, 38f, 62f, 90f};
        for (int i = 0; i < seg; i++) {
            float a0 = i * 2f * (float) Math.PI / seg, a1 = (i + 1) * 2f * (float) Math.PI / seg;
            for (int k = 0; k < el.length - 1; k++) {
                double e0 = Math.toRadians(el[k]), e1 = Math.toRadians(el[k + 1]);
                float R = 380f;
                float r0 = (float) Math.cos(e0) * R, y0 = (float) Math.sin(e0) * R, r1 = (float) Math.cos(e1) * R, y1 = (float) Math.sin(e1) * R;
                float v0 = 1f - M4.clamp((el[k] + 2f) / 80f, 0, 1), v1 = 1f - M4.clamp((el[k + 1] + 2f) / 80f, 0, 1);
                int c = grey(1f);
                // the sunset (u = 0.5) sits behind the bowler
                float u0 = i / (float) seg + 0.5f, u1 = (i + 1) / (float) seg + 0.5f;
                sky.quad(at(a0, r0, y0), at(a1, r0, y0), at(a1, r1, y1), at(a0, r1, y1), c, c, c, c, u0, v0 * 0.99f, u1, v1 * 0.99f);
            }
        }
    }

    private float[][] pylons() {
        float[][] l = new float[4 + 24][4];
        for (int i = 0; i < 4; i++) {
            float a = (float) Math.PI / 4 + i * (float) Math.PI / 2;
            float r = 128f, w = 0.012f;
            int d = col(.10f, .12f, .15f, 0), m = col(.32f, .36f, .42f, 0);
            plain.quad(at(a - w, r, 0), at(a + w, r, 0), at(a + w * .6f, r, 58f), at(a - w * .6f, r, 58f), d, d, m, m, .5f, .5f, .5f, .5f);
            float hw = 0.062f;
            int f = col(.12f, .14f, .16f, 0);
            plain.quad(at(a - hw * 1.05f, r - .5f, 57f), at(a + hw * 1.05f, r - .5f, 57f), at(a + hw * 1.05f, r - 3.0f, 70f), at(a - hw * 1.05f, r - 3.0f, 70f), f, f, f, f, .5f, .5f, .5f, .5f);
            int on = col(1f, 1f, .94f, 1f);
            for (int y = 0; y < 5; y++) {
                for (int x = 0; x < 8; x++) {
                    float b0 = a - hw + (x + .12f) * hw / 4f, b1 = a - hw + (x + .88f) * hw / 4f;
                    float y0 = 57.8f + y * 2.4f, y1 = y0 + 1.8f, r0 = r - 1.0f - y * 0.46f, r1 = r0 - 0.35f;
                    plain.quad(at(b0, r0, y0), at(b1, r0, y0), at(b1, r1, y1), at(b0, r1, y1), on, on, on, on, .5f, .5f, .5f, .5f);
                }
            }
            float[] p = at(a, r - 3.5f, 63.8f);
            l[i] = new float[]{p[0], p[1], p[2], 34f};
        }
        for (int i = 0; i < 24; i++) {
            float[] p = at(i * 2f * (float) Math.PI / 24 + 0.05f, 89.4f, 43.1f);
            l[4 + i] = new float[]{p[0], p[1], p[2], 7f};
        }
        return l;
    }
}
