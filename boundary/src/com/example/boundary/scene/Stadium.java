package com.example.boundary.scene;

import android.opengl.GLES20;

import com.example.boundary.game.Field;
import com.example.boundary.game.Level;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Builds the ground for a level: a village green with a pavilion and trees, a town ground among
 * the houses, a city stadium, or a full arena with two tiers, a roof and big screens. Lighting
 * is baked into vertex colours, so even the largest costs only a handful of draw calls.
 * Building is plain arithmetic and may run on any thread; upload() needs the drawing thread.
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
            if (count > 0) {
                vbo = Gl.buffer(GLES20.GL_ARRAY_BUFFER, d, n, GLES20.GL_STATIC_DRAW);
            }
            d = null;
        }

        void draw() {
            if (count == 0) {
                return;
            }
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
            GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, STRIDE, 0);
            GLES20.glVertexAttribPointer(1, 4, GLES20.GL_UNSIGNED_BYTE, true, STRIDE, 12);
            GLES20.glVertexAttribPointer(2, 2, GLES20.GL_FLOAT, false, STRIDE, 16);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count);
        }
    }

    final Batch seats = new Batch(), plain = new Batch(), crowd = new Batch(), boards = new Batch(), sky = new Batch(),
            ground = new Batch(), pitch = new Batch(), rope = new Batch(), screens = new Batch(), land = new Batch(),
            trees = new Batch(), props = new Batch();
    /** Lamps for the glow sprites: x, y, z, size, and for a warm bulb its strength. */
    float[][] lamps = new float[0][];
    /** A sample of the spectators, for camera flashes. */
    float[][] flashes = new float[420][3];
    private final Look look;
    private final Sprites art;
    private final Random rnd = new Random(12);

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

    Stadium(Look k, Sprites sprites) {
        look = k;
        art = sprites;
        for (int i = 0; i < SEG; i++) {
            // ground plane: u,v are computed in the shader from x,z
            float a0 = i * 2f * (float) Math.PI / SEG, a1 = (i + 1) * 2f * (float) Math.PI / SEG;
            float[] r = {0f, 24f, 50f, 77.5f};
            for (int j = 0; j < 3; j++) {
                int c = grey(1f);
                ground.quad(at(a0, r[j], 0), at(a1, r[j], 0), at(a1, r[j + 1], 0), at(a0, r[j + 1], 0), c, c, c, c, 0, 0, 0, 0);
            }
        }
        float px = 1.525f, pz = 11.8f, py = 0.012f;
        int w = grey(1f);
        pitch.quad(new float[]{-px, py, pz}, new float[]{px, py, pz}, new float[]{px, py, -pz}, new float[]{-px, py, -pz}, w, w, w, w, 0, 1, 1, 0);
        rope();
        skyDome();
        switch (k.venue) {
            case Level.VILLAGE: village(); break;
            case Level.TOWN: town(); break;
            case Level.CITY: city(); break;
            default: arena(); break;
        }
        List<float[]> seen = new ArrayList<float[]>();
        for (float[] f : flashes) {
            if (f[1] != 0f) {
                seen.add(f);                                 // a small crowd fills only some of the places
            }
        }
        flashes = seen.toArray(new float[0][]);
    }

    private Batch[] all() {
        return new Batch[]{seats, plain, crowd, boards, sky, ground, pitch, rope, screens, land, trees, props};
    }

    void upload() {
        for (Batch b : all()) {
            b.upload();
        }
    }

    void release() {
        for (Batch b : all()) {
            if (b.vbo != 0) {
                GLES20.glDeleteBuffers(1, new int[]{b.vbo}, 0);
                b.vbo = 0;
                b.count = 0;
            }
        }
    }

    // =====================================================================
    // The grounds
    // =====================================================================
    private static final float PI = (float) Math.PI;

    /** Two full tiers under a roof. */
    private void arena() {
        ring(plain, 73.5f, 0f, 73.5f, 1.35f, col(.16f, .20f, .22f, 0), col(.30f, .36f, .38f, 0), 0, 0);
        // lower tier, concourse, upper tier, back wall
        tier(74f, 1.35f, 96f, 12.8f, 24, 0.94f, 0.62f, null, 0.955f);
        ring(plain, 96f, 12.8f, 96.6f, 16.0f, col(.10f, .13f, .16f, 0), col(.14f, .18f, .22f, 0), 0, 0);
        tier(94.5f, 16.8f, 114f, 30.5f, 21, 0.72f, 0.42f, null, 0.955f);
        ring(plain, 94.5f, 15.3f, 94.5f, 16.8f, look.ribbon0, look.ribbon1, 0, 0);
        if (look.number > 10) {                              // a second strip of light under the roof
            ring(plain, 73.4f, 1.0f, 73.4f, 1.5f, look.ribbon0, look.ribbon1, 0, 0);
            ring(plain, 113.6f, 30.6f, 113.6f, 31.8f, look.ribbon0, look.ribbon1, 0, 0);
        }
        ring(plain, 114f, 30.5f, 115.5f, 36f, col(.10f, .12f, .15f, 0), col(.05f, .06f, .09f, 0), 0, 0);
        roof(null);
        sightScreens();
        bigScreens(new float[]{0.62f, -0.62f, 3.14f - 0.62f, 3.14f + 0.62f}, 92f, 17.5f, 10f);
        boardRing();
        lamps = pylons(128f, 58f, 1f, look.floodlit);
    }

    /** One tier all round, taller stands along the sides, and the city beyond the open end. */
    private void city() {
        float[][] open = {{0f, 0.80f}};                      // nothing above the first tier behind the bowler
        ring(plain, 73.5f, 0f, 73.5f, 1.35f, col(.16f, .20f, .22f, 0), col(.30f, .36f, .38f, 0), 0, 0);
        tier(74f, 1.35f, 90f, 9.3f, 17, 0.94f, 0.66f, null, 0.955f);
        ring(plain, 90f, 9.3f, 90.4f, 11.2f, col(.10f, .13f, .16f, 0), col(.20f, .25f, .30f, 0), 0, 0);
        ring(plain, 89.9f, 10.1f, 89.9f, 11.0f, look.ribbon0, look.ribbon1, 0, 0);
        arcs(plain, 90f, 11.0f, 90f, 13.4f, col(.09f, .12f, .15f, 0), col(.14f, .18f, .22f, 0), open);
        tier(89f, 13.4f, 108f, 26.0f, 19, 0.74f, 0.46f, open, 0.955f);
        arcs(plain, 108f, 26f, 109f, 33f, col(.10f, .12f, .15f, 0), col(.05f, .06f, .09f, 0), open);
        ends(open, 89f, 13.4f, 108f, 26f, 33f);
        roof(open);
        sightScreens();
        bigScreens(new float[]{0.66f, -0.66f}, 94f, 12.2f, 9f);
        boardRing();
        // the skyline, twice for depth, and this ground's own landmark
        land(look.light == Level.DAY ? col(.40f, .56f, .34f, 0) : col(.20f, .24f, .26f, 0), look.light == Level.DAY ? col(.42f, .50f, .46f, 0) : col(.16f, .20f, .24f, 0), 0f);
        for (int i = 0; i < 5; i++) {
            strip(props, "skyline", 262f, -4f, 1.0f, 300f, i * 2 * PI / 5, 2 * PI / 5, look.light == Level.NIGHT ? 1.15f : 1f);
        }
        if (look.number == 7) {
            sprite(props, "bridge", 0f, 212f, -7f, 1.0f, 1f);
            water(0f, 0.95f, 104f, 210f);
        } else if (look.number == 8) {
            sprite(props, "fort", 0f, 122f, 5.5f, 0.86f, 1f);
        }
        lamps = pylons(118f, 52f, 0.9f, look.floodlit);
    }

    /** Houses, a small stand on one side, and grass banks where people sit. */
    private void town() {
        land(col(.50f, .82f, .36f, 0), col(.46f, .70f, .38f, 0), 5f);
        boardRing();
        sightScreens();
        // two small covered stands, square of the wicket
        for (int e = -1; e <= 1; e += 2) {
            float mid = e * 1.32f, half = 0.52f;
            float[][] gap = {{mid + PI, PI - half}};
            arcs(plain, 73.8f, 0f, 73.8f, 1.3f, col(.42f, .24f, .20f, 0), col(.56f, .34f, .28f, 0), gap);
            tier(74.2f, 1.3f, 86f, 8.0f, 13, 0.92f, 0.70f, gap, 0.90f);
            arcs(plain, 86f, 8.0f, 86.3f, 12.6f, col(.46f, .27f, .22f, 0), col(.36f, .20f, .17f, 0), gap);
            arcs(plain, 86.8f, 12.4f, 76.5f, 13.8f, col(.24f, .38f, .36f, 0), col(.34f, .52f, .48f, 0), gap);
            arcs(plain, 76.5f, 13.8f, 76.4f, 13.2f, col(.92f, .92f, .86f, .2f), col(.80f, .80f, .74f, .2f), gap);
            for (int i = 0; i <= 6; i++) {
                float a = mid - half + i * 2 * half / 6;
                post(a, 77.4f, 0.2f, 13.6f, 0.14f, col(.86f, .87f, .82f, 0));
            }
        }
        float[][] stands = {{1.32f, 0.56f}, {-1.32f, 0.56f}, {0f, 0.12f}, {PI, 0.12f}};
        banks(stands, 120, 5);
        // streets of houses all round, trees between them and the ground
        for (int i = 0; i < 8; i++) {
            if (look.number == 5 && Math.abs(M4.angleTo((i + 0.5f) * PI / 4, 0f)) < 1.0f) {
                continue;                                    // the harbour mouth
            }
            strip(props, "terraces", 140f, 1.0f, 1.0f, 110f, i * PI / 4, PI / 4, 1f);
        }
        if (look.number == 4) {
            sprite(props, "station", 0.27f, 101f, 0f, 1f, 1f);
            sprite(props, "viaduct", -0.36f, 122f, 0f, 1.12f, 1f);
        } else if (look.number == 5) {
            water(0f, 1.02f, 92f, 330f);
            sprite(props, "lighthouse", -0.215f, 146f, 0.6f, 1.15f, 1f);
            sprite(props, "warehouses", 0.52f, 112f, 0f, 1f, 1f);
            float[][] sails = {{-0.40f, 128f, 1f}, {-0.33f, 190f, 1f}, {-0.05f, 205f, 1f}, {0.13f, 150f, 1.1f}, {0.21f, 230f, 1f}, {-0.52f, 118f, 1.1f}, {0.05f, 260f, 1f}};
            for (int i = 0; i < sails.length; i++) {
                sprite(props, i % 2 == 0 ? "boat0" : "boat1", sails[i][0], sails[i][1], -0.5f, sails[i][2], 1f);
            }
        } else {
            sprite(props, "clocktower", 0.21f, 112f, 0f, 1.05f, 1f);
            sprite(props, "station", -0.36f, 108f, 0f, 0.95f, 1f);
        }
        for (int i = 0; i < 26; i++) {
            float a = i * 2 * PI / 26 + 0.09f * (rnd.nextFloat() - 0.5f);
            float front = Math.abs(M4.angleTo(a, 0f));
            if (front < 0.10f || look.number == 5 && front < 0.95f || rnd.nextFloat() < 0.25f || front < 0.5f && rnd.nextFloat() < 0.5f) {
                continue;
            }
            tree(a, 96f + 12f * rnd.nextFloat(), 0.62f + 0.24f * rnd.nextFloat());
        }
        lamps = pylons(104f, 34f, 0.55f, look.floodlit);
    }

    /** A pavilion, trees, a church or a mill, and people on the grass. */
    private void village() {
        int n = look.number;
        float yard = n == 2 ? 0.40f : 0.33f;                 // where the pavilion stands
        List<float[]> bulbs = new ArrayList<float[]>();
        land(col(.52f, .88f, .36f, 0), col(.50f, .76f, .36f, 0), 26f);
        int white = grey(1f);
        float[] f = art.get(look.sheet, "fence");
        for (int i = 0; i < 108; i++) {                      // picket fence where the boards would be
            float a0 = i * 2 * PI / 108, a1 = (i + 1) * 2 * PI / 108;
            props.quad(at(a0, Field.BOARDS, 0f), at(a1, Field.BOARDS, 0f), at(a1, Field.BOARDS + 0.03f, 1.05f), at(a0, Field.BOARDS + 0.03f, 1.05f),
                    white, white, white, white, f[0], f[3] - 0.0005f, f[2], f[1] + 0.0005f);
        }
        sightScreens();
        float[][] clear = new float[][]{{0f, 0.10f}, {PI, 0.10f}, {n == 2 ? 0.40f : 0.33f, 0.17f}, {-0.50f, 0.10f}};
        banks(clear, n == 1 ? 74 : 58, 0);
        sprite(props, "pavilion", n == 2 ? 0.40f : 0.33f, 84f, 0f, 1f, 1f);
        score(-0.50f, 80f);
        if (n == 1) {
            sprite(props, "church", -0.20f, 176f, 5.5f, 1.05f, 1f);
            sprite(props, "marquee", -0.255f, 83f, 0f, 1f, 1f);
            sprite(props, "cottage0", 0.165f, 112f, 0.2f, 1f, 1f);
            sprite(props, "cottage1", -0.37f, 116f, 0.4f, 1f, 1f);
            sprite(props, "cottage0", 0.62f, 104f, 0f, 1f, 1f);
        } else if (n == 2) {
            sprite(props, "windmill", -0.235f, 118f, 2.2f, 1.18f, 1f);
            sprite(props, "barn", 0.165f, 118f, 0.4f, 1f, 1f);
            sprite(props, "cottage1", -0.66f, 108f, 0f, 1f, 1f);
        } else {
            sprite(props, "barn", 0.085f, 122f, 0.6f, 1f, 1f);
            sprite(props, "cottage0", -0.42f, 118f, 0.4f, 1f, 1f);
            for (int r = 0; r < 4; r++) {                    // the orchard, in rows
                for (int i = 0; i < 9; i++) {
                    float a = -0.62f + i * 0.062f + (r % 2) * 0.03f;
                    if (Math.abs(a + 0.50f) > 0.07f && a < -0.115f) {
                        sprite(trees, "apple", a, 82f + r * 7.5f, 0f, 0.92f + 0.2f * rnd.nextFloat(), 0.92f + 0.12f * rnd.nextFloat());
                    }
                }
            }
        }
        for (int i = 0; i < 5; i++) {                        // round the rest of the ground
            sprite(props, i % 2 == 0 ? "cottage1" : "cottage0", 1.5f + i * 0.75f, 112f + 8 * rnd.nextFloat(), 0f, 1f, 1f);
        }
        for (int i = 0; i < 4; i++) {                        // bunting by the pavilion
            float a = yard + (i - 1.5f) * 0.158f;
            sprite(props, "bunting", a, 75.5f, 2.3f, 1f, 1f);
            post(a - 0.079f, 75.5f, 0f, 3.9f, 0.05f, grey(0.85f));
            for (int k = 0; k < 8; k++) {
                float q = (k + 0.5f) / 8f - 0.5f;
                bulb(bulbs, a + q * 0.158f, 75.2f, 3.08f + 2.48f * q * q, 0.85f, 0.75f);
            }
        }
        for (int i = 0; i < 5; i++) {
            bulb(bulbs, yard + (i - 2) * 0.062f, 82f, 3.0f, 3.4f, 0.50f);
        }
        if (n == 1) {
            bulb(bulbs, -0.255f, 81f, 2.4f, 9f, 0.34f);          // the marquee glows from inside
        }
        bulb(bulbs, -0.50f, 78.5f, 6.4f, 5f, 0.45f);
        float[][] tall = n == 1 ? new float[][]{{0.09f, 98f, .86f}, {0.56f, 88f, 1f}, {-0.13f, 108f, .78f}, {-0.62f, 90f, 1.05f}, {0.215f, 104f, .74f}, {-0.335f, 100f, .82f}}
                : n == 2 ? new float[][]{{0.11f, 112f, .80f}, {0.66f, 90f, 1f}, {-0.115f, 104f, .70f}, {-0.36f, 96f, .92f}, {-0.63f, 92f, 1f}}
                : new float[][]{{0.18f, 104f, .84f}, {0.56f, 90f, 1.02f}, {0.13f, 112f, .7f}, {0.69f, 96f, .95f}};
        for (float[] t : tall) {
            tree(t[0], t[1], t[2]);
        }
        for (int i = 0; i < 30; i++) {
            float a = 0.85f + i * (2 * PI - 1.7f) / 30 + 0.08f * (rnd.nextFloat() - 0.5f);
            if (Math.abs(M4.angleTo(a, PI)) > 0.11f) {
                tree(a, 86f + 16f * rnd.nextFloat(), 0.72f + 0.34f * rnd.nextFloat());
            }
        }
        // woods behind everything, lower in front so that the sky opens up behind the bowler
        for (int i = 0; i < 10; i++) {
            float a = i * 2 * PI / 10;
            strip(trees, "treeline", 134f, 0.6f, 0.62f + 0.16f * (1f - (float) Math.cos(a + PI / 10)) / 2f, 86f, a, 2 * PI / 10, 0.96f);
        }
        if (look.floodlit) {                                 // slim masts among the trees
            for (float[] p : pylons(84f, 22f, 0.42f, true)) {
                bulbs.add(p);
            }
            lamps = bulbs.toArray(new float[0][]);
        }
    }

    private void bulb(List<float[]> to, float ang, float r, float y, float size, float glow) {
        float[] p = at(ang, r, y);
        if (Math.abs(ang) > 0.10f) {                         // the sight screen would hide it
            to.add(new float[]{p[0], p[1], p[2], size, glow});
        }
    }

    // =====================================================================
    // Pieces
    // =====================================================================
    /** A picture standing upright, facing the middle. */
    private void sprite(Batch b, String name, float ang, float r, float y, float k, float light) {
        float[] s = art.get(b == trees ? "trees" : look.sheet, name);
        float x = (float) Math.sin(ang) * r, z = (float) -Math.cos(ang) * r;
        float tx = (float) Math.cos(ang) * s[4] * k / 2, tz = (float) Math.sin(ang) * s[4] * k / 2, h = s[5] * k;
        int c = grey(Math.min(1f, light));
        b.quad(new float[]{x - tx, y, z - tz}, new float[]{x + tx, y, z + tz}, new float[]{x + tx, y + h, z + tz}, new float[]{x - tx, y + h, z - tz},
                c, c, c, c, s[0], s[3], s[2], s[1]);
    }

    private void tree(float ang, float r, float k) {
        float q = rnd.nextFloat();
        sprite(trees, q < .38f ? "oak" : q < .66f ? "chestnut" : q < .86f ? "birch" : "poplar", ang, r, 0f, k, 0.84f + 0.16f * rnd.nextFloat());
    }

    /** Part of a row that repeats sideways, bent round the ground. */
    private void strip(Batch b, String name, float r, float y, float k, float metres, float from, float sweep, float light) {
        float[] s = art.get(b == trees ? "trees" : look.sheet, name);
        int n = 8;
        float repeats = Math.max(1f, Math.round(sweep * r / (metres * k))), h = s[5] * k * (sweep * r / repeats) / (metres * k);
        int c = grey(Math.min(1f, light));
        for (int i = 0; i < n; i++) {
            float a0 = from + sweep * i / n, a1 = from + sweep * (i + 1) / n;
            b.quad(at(a0, r, y), at(a1, r, y), at(a1, r, y + h), at(a0, r, y + h), c, c, c, c, repeats * i / n, s[3] - 0.001f, repeats * (i + 1) / n, s[1] + 0.001f);
        }
    }

    private void post(float ang, float r, float y0, float y1, float w, int c) {
        float a = w / r;
        plain.quad(at(ang - a, r, y0), at(ang + a, r, y0), at(ang + a, r, y1), at(ang - a, r, y1), c, c, c, c, .5f, .5f, .5f, .5f);
    }

    /** Fields and hills beyond the ground. The grass picture gives them grain. */
    private void land(int near, int far, float hills) {
        float[] r = {77.2f, 92f, 112f, 145f, 190f, 250f, 330f};
        if (look.venue <= Level.TOWN && look.floodlit) {     // the floodlights only reach so far
            boolean night = look.light == Level.NIGHT;
            near = mixed(near, near, 0f, night ? 0.62f : 0.80f);
            far = mixed(far, far, 0f, night ? 0.13f : 0.42f);
        }
        for (int i = 0; i < SEG; i++) {
            float a0 = i * 2f * PI / SEG, a1 = (i + 1) * 2f * PI / SEG;
            for (int k = 0; k < r.length - 1; k++) {
                float[][] q = {at(a0, r[k], 0), at(a1, r[k], 0), at(a1, r[k + 1], 0), at(a0, r[k + 1], 0)};
                int[] c = new int[4];
                for (int j = 0; j < 4; j++) {
                    float a = j == 0 || j == 3 ? a0 : a1, d = r[j < 2 ? k : k + 1];
                    float up = Math.max(0f, (d - 125f) / 205f);
                    q[j][1] = -0.02f + hills * up * up * (0.55f + 0.45f * (float) Math.sin(a * 3 + 1) + 0.25f * (float) Math.sin(a * 7));
                    float t = M4.clamp((d - 77f) / 200f, 0f, 1f), field = 0.90f + 0.12f * (float) Math.sin((int) (a * 4.1f) * 2.7f + (int) (d / 58f) * 1.9f);
                    c[j] = mixed(near, far, t, d < 80f ? 1f : field);
                }
                float u = r[k] / 9f;
                land.quad(q[0], q[1], q[2], q[3], c[0], c[1], c[2], c[3], a0 * u, r[k] / 9f, a1 * u, r[k + 1] / 9f);
            }
        }
    }

    private static int mixed(int a, int b, float t, float k) {
        int o = 0;
        for (int s = 24; s >= 8; s -= 8) {
            float v = ((a >>> s & 255) * (1 - t) + (b >>> s & 255) * t) * k;
            o |= (int) M4.clamp(v, 0f, 255f) << s;
        }
        return o;
    }

    /** Open water over a sector, bright towards the horizon. */
    private void water(float mid, float half, float r0, float r1) {
        float[] r = {r0, r0 + 14f, r0 + 40f, r0 + 90f, r1};
        int n = 24;
        int[] c;
        switch (look.light) {
            case Level.EVENING:
                c = new int[]{col(.30f, .34f, .40f, 0), col(.36f, .38f, .42f, 0), col(.52f, .46f, .42f, 0), col(.78f, .62f, .46f, 0), col(.98f, .80f, .56f, .3f)};
                break;
            case Level.DUSK:
                c = new int[]{col(.10f, .12f, .20f, 0), col(.15f, .16f, .26f, 0), col(.25f, .23f, .35f, 0), col(.42f, .32f, .42f, 0), col(.66f, .45f, .44f, .2f)};
                break;
            case Level.NIGHT:
                c = new int[]{col(.04f, .06f, .11f, 0), col(.05f, .08f, .14f, 0), col(.07f, .11f, .18f, 0), col(.10f, .14f, .23f, 0), col(.15f, .18f, .28f, 0)};
                break;
            default:
                c = new int[]{col(.18f, .32f, .42f, 0), col(.22f, .38f, .48f, 0), col(.30f, .46f, .56f, 0), col(.42f, .58f, .66f, 0), col(.62f, .74f, .80f, 0)};
                break;
        }
        for (int i = 0; i < (look.floodlit ? 46 : 0); i++) {          // lamps on the far shore, drawn out by the ripples
            float a = mid + (rnd.nextFloat() - 0.5f) * 1.9f * half, w = 0.0012f + 0.0016f * rnd.nextFloat(), from = r0 + (r1 - r0) * (0.20f + 0.25f * rnd.nextFloat());
            float to = Math.min(r1 - 2f, from + (r1 - r0) * (0.18f + 0.30f * rnd.nextFloat())), g = 0.35f + 0.45f * rnd.nextFloat();
            boolean cool = rnd.nextInt(4) == 0;
            int dim = c[1] & 0xFFFFFF00, lamp = cool ? col(.70f * g, .85f * g, g, .5f) : col(g, .76f * g, .42f * g, .5f);
            plain.quad(at(a - w, from, 0.13f), at(a + w, from, 0.13f), at(a + w, to, 0.13f), at(a - w, to, 0.13f), dim, dim, lamp, lamp, .5f, .5f, .5f, .5f);
        }
        for (int i = 0; i < n; i++) {
            float a0 = mid - half + 2 * half * i / n, a1 = mid - half + 2 * half * (i + 1) / n;
            for (int k = 0; k < r.length - 1 && r[k] < r1; k++) {
                float o = Math.min(r1, r[k + 1]);
                plain.quad(at(a0, r[k], 0.10f), at(a1, r[k], 0.10f), at(a1, o, 0.10f), at(a0, o, 0.10f), c[k], c[k], c[k + 1], c[k + 1], .5f, .5f, .5f, .5f);
            }
            int wall = col(.44f, .40f, .36f, 0);                  // quay
            plain.quad(at(a0, r0 - .8f, 0f), at(a1, r0 - .8f, 0f), at(a1, r0, 0.9f), at(a0, r0, 0.9f), wall, wall, wall, wall, .5f, .5f, .5f, .5f);
        }
    }

    /** Small groups of people sitting on the grass behind the boundary. */
    private void banks(float[][] keepClear, int groups, int rows) {
        for (int g = 0; g < groups; g++) {
            float a = g * 2 * PI / groups + 0.03f * rnd.nextFloat();
            for (int k = 0; k <= rows; k++) {
                int people = 3 + rnd.nextInt(rows == 0 ? 6 : 9);
                float r = 73.4f + k * 1.5f + 2.2f * rnd.nextFloat() * (rows == 0 ? 1f : 0.3f), half = people * 0.55f / r / 2f;
                float at0 = a + (rows == 0 ? 0f : 0.03f * (rnd.nextFloat() - 0.5f));
                boolean ok = rnd.nextFloat() < 0.86f;
                for (float[] c : keepClear) {
                    ok &= Math.abs(M4.angleTo(at0, c[0])) > c[1] + half;
                }
                if (ok) {
                    people(at0 - half, at0 + half, r, 0.02f + (rows == 0 ? 0f : k * 0.10f), people / 20f, 0.95f);
                }
            }
        }
    }

    private void people(float a0, float a1, float r, float y, float width, float l) {
        float u0 = rnd.nextInt(20) / 20f, v0 = rnd.nextInt(2) * 0.25f, h = 1.28f;
        int c0 = col(l * 0.84f, l * 0.86f, l * 0.90f, rnd.nextFloat());
        int c = (c0 & 0xFF) | col(l, l * 0.98f, l * 0.95f, 0);
        crowd.quad(at(a0, r, y), at(a1, r, y), at(a1, r + 0.12f, y + h), at(a0, r + 0.12f, y + h), c0, c0, c, c, u0, v0 + 0.248f, u0 + width, v0 + 0.004f);
        if (rnd.nextInt(6) == 0) {
            flashes[rnd.nextInt(flashes.length)] = at((a0 + a1) / 2, r - 0.2f, y + 1.0f);
        }
    }

    /** The scoreboard hut: the live score is drawn where its black board is. */
    private void score(float ang, float r) {
        sprite(props, "scorehut", ang, r, 0f, 1f, 1f);
        float w = 4.8f / r, q = r - 0.15f;
        int c = grey(1f);
        screens.quad(at(ang - w, q, 1.7f), at(ang + w, q, 1.7f), at(ang + w, q, 6.3f), at(ang - w, q, 6.3f), c, c, c, c, 0, 1, 1, 0);
    }

    /** The sight screens behind the bowler's arm: white by day, dark under lights. */
    private void sightScreens() {
        if (look.venue == Level.VILLAGE) {
            sprite(props, "sightscreen", 0f, 73.2f, 0f, 1f, 1f);
            sprite(props, "sightscreen", PI, 73.2f, 0f, 1f, 1f);
            return;
        }
        for (int e = 0; e < 2; e++) {
            float a = e * PI, w = 0.088f;
            int c = look.floodlit ? col(.085f, .125f, .135f, 0) : col(.70f, .71f, .69f, 0), d = look.floodlit ? col(.125f, .18f, .19f, 0) : col(.79f, .79f, .77f, 0);
            plain.quad(at(a - w, 73.2f, 0.2f), at(a + w, 73.2f, 0.2f), at(a + w, 73.2f, 6.6f), at(a - w, 73.2f, 6.6f), c, c, d, d, .5f, .5f, .5f, .5f);
            for (int i = 0; i <= 14 && !look.floodlit; i++) {       // the slats
                float y = 0.2f + i * 6.36f / 14;
                int s = col(.60f, .61f, .60f, 0);
                plain.quad(at(a - w, 73.05f, y), at(a + w, 73.05f, y), at(a + w, 73.05f, y + 0.12f), at(a - w, 73.05f, y + 0.12f), s, s, s, s, .5f, .5f, .5f, .5f);
            }
        }
    }

    private void boardRing() {
        for (int i = 0; i < 80; i++) {
            float a0 = i * 2f * PI / 80, a1 = (i + 1) * 2f * PI / 80;
            float u0 = (i % 4) * 0.25f, u1 = u0 + 0.25f;
            int c = grey(1f);
            boards.quad(at(a0, Field.BOARDS, 0.02f), at(a1, Field.BOARDS, 0.02f), at(a1, Field.BOARDS + 0.25f, 1.0f), at(a0, Field.BOARDS + 0.25f, 1.0f),
                    c, c, c, c, u0, 0.5f, u1, 0f);
        }
        ring(plain, 70.25f, 1.0f, 70.6f, 0f, col(.06f, .07f, .08f, 0), col(.03f, .03f, .04f, 0), 0, 0);
    }

    /** True where an angle falls in one of the gaps {centre, half width}. */
    private static boolean gap(float a, float[][] gaps) {
        if (gaps != null) {
            for (float[] g : gaps) {
                if (Math.abs(M4.angleTo(a, g[0])) < g[1]) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A ring with gaps in it. */
    private void arcs(Batch b, float r0, float y0, float r1, float y1, int c0, int c1, float[][] gaps) {
        for (int i = 0; i < SEG; i++) {
            float a0 = i * 2f * PI / SEG, a1 = (i + 1) * 2f * PI / SEG;
            if (!gap((a0 + a1) / 2, gaps)) {
                b.quad(at(a0, r0, y0), at(a1, r0, y0), at(a1, r1, y1), at(a0, r1, y1), c0, c0, c1, c1, .5f, .5f, .5f, .5f);
            }
        }
    }

    /** End walls where a stand stops. */
    private void ends(float[][] gaps, float r0, float y0, float r1, float y1, float top) {
        int c = col(.16f, .20f, .24f, 0), d = col(.26f, .31f, .36f, 0);
        for (int i = 0; i < SEG; i++) {
            float a0 = i * 2f * PI / SEG, step = 2f * PI / SEG;
            if (gap(a0 - step / 2, gaps) != gap(a0 + step / 2, gaps)) {
                plain.quad(at(a0, r0, y0 - 2.4f), at(a0, r1, y0 - 2.4f), at(a0, r1, top), at(a0, r0, y0 + 1f), c, c, d, d, .5f, .5f, .5f, .5f);
            }
        }
    }

    private void ring(Batch b, float r0, float y0, float r1, float y1, int c0, int c1, float v0, float v1) {
        for (int i = 0; i < SEG; i++) {
            float a0 = i * 2f * (float) Math.PI / SEG, a1 = (i + 1) * 2f * (float) Math.PI / SEG;
            b.quad(at(a0, r0, y0), at(a1, r0, y0), at(a1, r1, y1), at(a0, r1, y1), c0, c0, c1, c1, 0.5f, 0.5f, 0.5f, 0.5f);
        }
    }

    /** One bank of seating with its spectators. */
    private void tier(float r0, float y0, float r1, float y1, int rows, float lit0, float lit1, float[][] gaps, float full) {
        for (int i = 0; i < SEG; i++) {
            float a0 = i * 2f * (float) Math.PI / SEG, a1 = (i + 1) * 2f * (float) Math.PI / SEG;
            if (gap((a0 + a1) / 2, gaps)) {
                continue;
            }
            float bay = i % 6 == 0 ? 0.80f : 1f;
            float u = 1f;
            float v = rows / 8f;
            float side = look.floodlit ? 0.90f + 0.10f * (float) Math.cos(a0 * 4) : look.sunny((a0 + a1) / 2);         // brighter under each pylon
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
                if (r0 < 88f && r < 9 && fromEnd < 0.115f || rnd.nextFloat() > full || gap(a0, gaps) || gap(a1, gaps)) {
                    continue;
                }
                float u0 = rnd.nextInt(20) / 20f;
                int row = rnd.nextInt(2);
                float v0 = row * 0.25f;
                float l = lit * (0.86f + 0.24f * rnd.nextFloat()) * (look.floodlit ? 0.90f + 0.10f * (float) Math.cos(mid * 4) : look.sunny(mid));
                // alpha = this strip's random phase, used by the crowd shader
                int c0 = col(l * 0.80f, l * 0.82f, l * 0.90f, rnd.nextFloat());
                int c = (c0 & 0xFF) | col(l, l * 0.98f, l * 0.95f, 0);
                float h = 1.28f;
                float[] p0 = at(a0, rr, y), p1 = at(a1, rr, y);
                float[] p2 = at(a1, rr + 0.12f, y + h), p3 = at(a0, rr + 0.12f, y + h);
                crowd.quad(p0, p1, p2, p3, c0, c0, c, c, u0, v0 + 0.248f, u0 + 1f, v0 + 0.004f);
                if (rnd.nextInt(3) == 0) {
                    int k = rnd.nextInt(flashes.length);
                    flashes[k] = at(a0 + (a1 - a0) * rnd.nextFloat(), rr - 0.2f, y + 1.0f);
                }
            }
        }
    }

    private void roof(float[][] gaps) {
        boolean small = look.venue == Level.CITY, noon = look.light == Level.DAY;
        float in = small ? 88f : 90f, out = small ? 110f : 116f, yi = small ? 36.5f : 42.5f, yo = small ? 33f : 37f;
        for (int i = 0; i < SEG; i++) {
            float a0 = i * 2f * (float) Math.PI / SEG, a1 = (i + 1) * 2f * (float) Math.PI / SEG;
            if (gap((a0 + a1) / 2, gaps)) {
                continue;
            }
            float rib = i % 2 == 0 ? 1f : 0.90f;
            // underside glows with bounced floodlight, or lets a little daylight through
            int back = noon ? col(.34f * rib, .38f * rib, .43f * rib, 0) : col(.20f * rib, .24f * rib, .30f * rib, 0);
            int lip = noon ? col(.60f * rib, .65f * rib, .70f * rib, .1f) : col(.62f * rib, .68f * rib, .74f * rib, .15f);
            plain.quad(at(a0, out, yo), at(a1, out, yo), at(a1, in, yi), at(a0, in, yi), back, back, lip, lip, .5f, .5f, .5f, .5f);
            // lamp strip round the inner lip
            int l0 = noon ? col(.74f, .78f, .80f, 0) : col(1f, 1f, .92f, 1f), l1 = noon ? col(.86f, .90f, .92f, 0) : col(.80f, .86f, .88f, 1f);
            plain.quad(at(a0, in, yi), at(a1, in, yi), at(a1, in - 0.4f, yi + 1.3f), at(a0, in - 0.4f, yi + 1.3f), l0, l0, l1, l1, .5f, .5f, .5f, .5f);
            // steel masts
            if (i % 3 == 0) {
                float w = 0.004f;
                int c = col(.30f, .34f, .40f, 0);
                float m = out - 14f, t = yi + 9.5f;
                plain.quad(at(a0 - w, out - 1f, yo - 3f), at(a0 + w, out - 1f, yo - 3f), at(a0 + w, m, t), at(a0 - w, m, t), c, c, c, c, .5f, .5f, .5f, .5f);
                plain.quad(at(a0 - w * .4f, m, t), at(a0 + w * .4f, m, t), at(a0 + w * .4f, in + 1, yi + .4f), at(a0 - w * .4f, in + 1, yi + .4f), c, c, c, c, .5f, .5f, .5f, .5f);
            }
        }
    }

    /** Giant screens showing the score. */
    private void bigScreens(float[] where, float r, float y0, float tall) {
        for (float a : where) {
            float w = tall * 0.0095f * 92f / r, y1 = y0 + tall;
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
        // most of the picture belongs to the sky just above the horizon (tools/art/build_textures.py, dome)
        float[] el = {-2f, 8f, 20f, 38f, 62f, 90f}, at = {1f, 0.72f, 0.47f, 0.24f, 0.06f, 0f};
        for (int i = 0; i < seg; i++) {
            float a0 = i * 2f * (float) Math.PI / seg, a1 = (i + 1) * 2f * (float) Math.PI / seg;
            for (int k = 0; k < el.length - 1; k++) {
                double e0 = Math.toRadians(el[k]), e1 = Math.toRadians(el[k + 1]);
                float R = 380f;
                float r0 = (float) Math.cos(e0) * R, y0 = (float) Math.sin(e0) * R, r1 = (float) Math.cos(e1) * R, y1 = (float) Math.sin(e1) * R;
                float v0 = at[k], v1 = at[k + 1];
                int c = grey(1f);
                // the sunset (u = 0.5) sits behind the bowler
                float u0 = i / (float) seg + 0.5f, u1 = (i + 1) / (float) seg + 0.5f;
                sky.quad(at(a0, r0, y0), at(a1, r0, y0), at(a1, r1, y1), at(a0, r1, y1), c, c, c, c, u0, v0 * 0.99f, u1, v1 * 0.99f);
            }
        }
    }

    /** Four floodlight towers; on = the lamps are lit. */
    private float[][] pylons(float r, float high, float size, boolean on) {
        int rim = on && look.venue >= Level.CITY ? 24 : 0;
        List<float[]> l = new ArrayList<float[]>();
        for (int i = 0; i < 4; i++) {
            float a = PI / 4 + i * PI / 2;
            float w = 1.5f * size / r;
            int d = col(.10f, .12f, .15f, 0), m = look.floodlit ? col(.32f, .36f, .42f, 0) : col(.62f, .66f, .70f, 0);
            if (!look.floodlit) {
                d = col(.48f, .52f, .56f, 0);
            }
            plain.quad(at(a - w, r, 0), at(a + w, r, 0), at(a + w * .6f, r, high), at(a - w * .6f, r, high), d, d, m, m, .5f, .5f, .5f, .5f);
            float hw = 7.9f * size / r, hh = 13f * size;
            int f = look.floodlit ? col(.12f, .14f, .16f, 0) : col(.36f, .39f, .42f, 0);
            plain.quad(at(a - hw * 1.05f, r - .5f, high - 1f), at(a + hw * 1.05f, r - .5f, high - 1f), at(a + hw * 1.05f, r - 3.0f, high - 1f + hh), at(a - hw * 1.05f, r - 3.0f, high - 1f + hh),
                    f, f, f, f, .5f, .5f, .5f, .5f);
            int lamp = on ? col(1f, 1f, .94f, 1f) : col(.80f, .84f, .86f, 0);
            for (int y = 0; y < 5; y++) {
                for (int x = 0; x < 8; x++) {
                    float b0 = a - hw + (x + .12f) * hw / 4f, b1 = a - hw + (x + .88f) * hw / 4f;
                    float y0 = high - 0.2f + y * 2.4f * size, y1 = y0 + 1.8f * size, r0 = r - 1.0f - y * 0.46f, r1 = r0 - 0.35f;
                    plain.quad(at(b0, r0, y0), at(b1, r0, y0), at(b1, r1, y1), at(b0, r1, y1), lamp, lamp, lamp, lamp, .5f, .5f, .5f, .5f);
                }
            }
            if (on) {
                float[] p = at(a, r - 3.5f, high + 5.8f * size);
                l.add(new float[]{p[0], p[1], p[2], 34f * (0.45f + 0.55f * size)});
            }
        }
        float[][] open = look.venue == Level.CITY ? new float[][]{{0f, 0.80f}} : null;
        for (int i = 0; i < rim; i++) {
            float a = i * 2f * PI / 24 + 0.05f;
            if (!gap(a, open)) {
                float[] p = look.venue == Level.CITY ? at(a, 87.4f, 37.1f) : at(a, 89.4f, 43.1f);
                l.add(new float[]{p[0], p[1], p[2], 7f});
            }
        }
        return l.toArray(new float[0][]);
    }
}
