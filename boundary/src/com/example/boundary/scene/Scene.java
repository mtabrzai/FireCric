package com.example.boundary.scene;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.opengl.GLES20;
import android.util.Log;

import com.example.boundary.game.BallPath;
import com.example.boundary.game.Batter;
import com.example.boundary.game.Delivery;
import com.example.boundary.game.Field;
import com.example.boundary.game.Fielder;
import com.example.boundary.game.Level;
import com.example.boundary.game.Match;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/** Draws the whole ground for the current state of the match. All calls on the GL thread. */
public final class Scene {

    private final AssetManager assets;
    private final Match match;
    private final RemoteBat remote;
    private final CameraRig cam = new CameraRig();
    private final BatPoser poser;
    private Rig rig;
    private Stadium stadium;
    private final Map<String, Model> models = new HashMap<String, Model>();
    private Model ball, stump, bail;

    private int skin, decal, shadow, stat, crowd, ground, pitch, fx, cut;
    private int tGrass, tCrowd, tBoards, tStand, tFx, tWhite, tBall, tScreen, tNumbers;
    /** The ground on screen, its own pictures, and the journey to the next one. */
    private Look look, wanted;
    private double wantedSince;
    private Sprites sprites;
    private final Map<String, Integer> local = new HashMap<String, Integer>();
    private volatile Trip trip;
    private final int[] tName = new int[2];
    private final String[] nameKey = {"", ""};
    private String screenKey = "";
    private int fxVbo;
    private final ByteBuffer fxData = Gl.direct(24 * 6 * 700);
    private int fxCount;

    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private final float[] bones = new float[63 * 4];
    private int w = 1280, h = 720;
    private double last = -1;
    private float clock;
    private float loud = 0.06f;
    private boolean ready;
    /** 0 = low detail, 1 = normal. Dropped automatically on slow hardware. */
    public volatile int quality = 1;
    /** Whether to show where the ball will land. */
    public boolean marks = true;
    /** A fixed camera {eye xyz, target xyz, fov} for taking stills; null for the live director. */
    public float[] still;

    private final Figure[] figs = new Figure[11];
    private final Figure figStriker = new Figure(), figNon = new Figure(), figOut = new Figure();
    private final Figure[] umps = {new Figure(), new Figure()};
    private final Rig.Pose pose = new Rig.Pose(), pose2 = new Rig.Pose();
    private final float[] v3 = new float[3];
    private final Random rnd = new Random(3);
    private final float[][] sparks = new float[900][10]; // x y z vx vy vz life max size kind(colour index)
    private int sparkAt;
    private float strikerRun, spin;
    private float ballHandX, ballHandY, ballHandZ;
    private boolean ballInHand;
    private float releaseBlend;

    /** Animation state for one person: the clip being shown and a cross-fade from the last. */
    private static final class Figure {
        String clip = "";
        float phase, fade;
        final Rig.Pose from = new Rig.Pose(), now = new Rig.Pose();
        boolean valid;
        float x, z, yaw;
    }

    // -------------------------------------------------------------- palettes (8 materials x 3 colours)
    private static final float[] BATTING = pal(
            0x1B57E6, 0xD7FF67, 0x0F36A6, 0x1846C4, 0xD7FF67, 0x0C2A70, 0xB07A55, 0x1C1310, 0x8A4B3C, 0xF2F2EA, 0x1B57E6, 0x20262C,
            0x123C9E, 0xD7FF67, 0x14181C, 0xF4F4F4, 0xD7FF67, 0x5A6066, 0xA6ACB2, 0xA6ACB2, 0xA6ACB2, 0xE8E6E0, 0x22140C, 0x181818);
    private static final float[] UMPIRE = pal(
            0xEDEDE6, 0xEDEDE6, 0xD0D0C8, 0x20242C, 0x20242C, 0x14171C, 0xA8734F, 0x3A3430, 0x8A4B3C, 0xF0EEE4, 0x20242C, 0x20242C,
            0xF2EFE2, 0x20242C, 0xC8C4B4, 0x24282E, 0x24282E, 0x14171C, 0xA6ACB2, 0xA6ACB2, 0xA6ACB2, 0xE8E6E0, 0x22140C, 0x181818);
    private static final float[] WOOD = pal(
            0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xEBCB92, 0xD7FF67, 0x141A20,
            0xF0D9A6, 0xF0D9A6, 0xF0D9A6, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xFF4A3A, 0xFFE9DC, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF);
    private static final int[] SKINS = {0xB07A55, 0x8E5D3F, 0xC68F6A, 0x6E452C, 0xA36C49, 0xD6A27E, 0x7F5136, 0xB98260, 0x5C3A26, 0xC08A63, 0x97663F};
    private final float[] palette = new float[72];

    static float[] pal(int... c) {
        float[] o = new float[72];
        for (int i = 0; i < 24; i++) {
            o[i * 3] = (c[i] >> 16 & 255) / 255f;
            o[i * 3 + 1] = (c[i] >> 8 & 255) / 255f;
            o[i * 3 + 2] = (c[i] & 255) / 255f;
        }
        return o;
    }

    public Scene(AssetManager a, Match m, RemoteBat r) {
        assets = a;
        match = m;
        remote = r;
        poser = new BatPoser(r);
        for (int i = 0; i < 11; i++) {
            figs[i] = new Figure();
            figs[i].phase = i * 0.37f;
        }
        umps[1].phase = 1.3f;
    }

    public boolean isReady() {
        return ready;
    }

    // =====================================================================
    // Set-up
    // =====================================================================
    /** Compiles shaders and loads everything. Throws if this GPU cannot run the scene. */
    public void init() throws IOException {
        ready = false;
        models.clear();
        locs.clear();                            // a new surface means new programs
        String[] sk = {"aPos", "aNrm", "aBone", "aWgt", "aUv"};
        String[] st = {"aPos", "aCol", "aUv"};
        skin = need(Gl.program(Shaders.SKIN_VS, Shaders.SKIN_FS, sk), "skin");
        decal = need(Gl.program(Shaders.SKIN_VS, Shaders.DECAL_FS, sk), "decal");
        shadow = need(Gl.program(Shaders.SHADOW_VS, Shaders.SHADOW_FS, sk), "shadow");
        stat = need(Gl.program(Shaders.STATIC_VS, Shaders.STATIC_FS, st), "static");
        pitch = need(Gl.program(Shaders.STATIC_VS, Shaders.PITCH_FS, st), "pitch");
        crowd = need(Gl.program(Shaders.CROWD_VS, Shaders.CROWD_FS, st), "crowd");
        ground = need(Gl.program(Shaders.GROUND_VS, Shaders.GROUND_FS, st), "ground");
        fx = need(Gl.program(Shaders.FX_VS, Shaders.FX_FS, st), "fx");
        cut = need(Gl.program(Shaders.STATIC_VS, Shaders.CUT_FS, st), "cut");

        rig = new Rig(assets.open("models/skeleton.bin"), assets.open("models/anims.bin"));
        for (String n : new String[]{"batsman0", "batsman1", "batsman2", "fielder0", "fielder1", "fielder2", "bowler0", "keeper0", "keeper1", "umpire1", "bat"}) {
            Model m = new Model(assets.open("models/" + n + ".mdl"));
            m.tex = load("models/" + n + ".png", false, true, n.endsWith("0") && quality == 0 ? 2 : 1);
            models.put(n, m);
        }
        ball = Model.sphere(1f, 20, 14, 6);
        stump = Model.post(0.019f, 0f, 0.711f, 10, 4);
        bail = Model.post(0.0115f, -0.055f, 0.055f, 8, 4);
        tGrass = load("tex/grass.jpg", true, true, 1);
        tCrowd = load("tex/crowd.png", true, true, 1);
        tBoards = load("tex/boards.jpg", true, true, 1);
        tStand = load("tex/stand.jpg", true, true, 1);
        tFx = load("tex/fx.png", false, true, 1);
        Bitmap b = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFFBDBDBD);       // full light through the atlas' shading channel
        tWhite = Gl.texture(b, true, false);
        tBall = Gl.texture(ballArt(), true, true);
        b.eraseColor(0xFFFFFFFF);
        tWhiteFull = Gl.texture(b, true, false);
        int[] max = new int[1];
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, max, 0);
        widest = max[0];
        sprites = Sprites.read(assets.open("tex/sprites.txt"));
        if (trip != null) {
            trip.cancelled = true;
        }
        trip = null;
        look = null;
        stadium = null;
        local.clear();                           // the old ones went with the old surface
        tNumbers = tScreen = 0;
        settle();
        for (int i = 0; i < 2; i++) {
            tName[i] = Gl.texture(shirt("", 0), false, true);
            nameKey[i] = "";
        }
        int[] v = new int[1];
        GLES20.glGenBuffers(1, v, 0);
        fxVbo = v[0];
        ready = true;
    }

    private int tWhiteFull;
    private int widest = 2048;           // the largest picture this graphics chip takes

    private static int need(int p, String what) throws IOException {
        if (p == 0) {
            throw new IOException("shader " + what);
        }
        return p;
    }

    private int load(String path, boolean repeat, boolean mips, int shrink) throws IOException {
        return Gl.texture(decode(path, shrink), repeat, mips);
    }

    private Gl.Pixels decode(String path, int shrink) throws IOException {
        InputStream in = assets.open(path);
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = shrink;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            o.inPremultiplied = false;
            o.inScaled = false;
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            if (b == null) {
                throw new IOException("cannot decode " + path);
            }
            Gl.Pixels p = Gl.pixels(b);
            b.recycle();
            return p;
        } finally {
            in.close();
        }
    }

    // =====================================================================
    // Going from one ground to the next
    // =====================================================================
    /** Pictures this ground needs that are not loaded yet. */
    private List<String> missing(Look to) {
        List<String> l = new ArrayList<String>();
        String[] all = {to.sky, to.turf, to.sheet, to.strip, to.trees ? "trees" : ""};
        for (String n : all) {
            if (!n.isEmpty() && !local.containsKey(n)) {
                l.add(n);
            }
        }
        return l;
    }

    private Gl.Pixels picture(String name) throws IOException {
        boolean photo = name.startsWith("sky") || name.startsWith("ground");
        boolean sky = name.startsWith("sky"), near = name.startsWith("pitch");        // the pitch is right in front of the camera
        Gl.Pixels p = decode("tex/" + name + (photo ? ".jpg" : ".png"), sky && widest < 4096 || !sky && !near && quality == 0 ? 2 : 1);
        p.name = name;
        return p;
    }

    private static int keep(Gl.Pixels p) {
        boolean sky = p.name.startsWith("sky");
        return Gl.texture(p, !p.name.startsWith("ground") && !p.name.startsWith("pitch"), !sky);
    }

    /** Builds and decodes the next ground in the background, one picture at a time, to keep memory low. */
    private final class Trip extends Thread {
        final Look to;
        final List<String> need;
        final Map<String, Integer> got = new HashMap<String, Integer>();
        final BlockingQueue<Gl.Pixels> ready = new ArrayBlockingQueue<Gl.Pixels>(1);
        final Stadium keep;                      // only the pitch is different: the stands stay
        volatile Stadium built;
        volatile boolean cancelled, failed;

        Trip(Look to) {
            super("boundary-ground");
            this.to = to;
            need = missing(to);
            keep = to.sameGround(look) ? stadium : null;
            setPriority(Thread.NORM_PRIORITY - 1);
        }

        @Override
        public void run() {
            try {
                Stadium s = keep != null ? keep : new Stadium(to, sprites);
                for (String n : need) {
                    Gl.Pixels p = picture(n);
                    while (!cancelled && !ready.offer(p, 100, TimeUnit.MILLISECONDS)) {
                        // the drawing thread takes one a frame
                    }
                    if (cancelled) {
                        return;
                    }
                }
                built = s;
            } catch (Throwable t) {
                Log.w("Boundary", "ground " + to.number, t);
                failed = true;
            }
        }
    }

    /** True while the ground for the chosen match is still on its way. */
    public boolean arriving() {
        Look l = look, want = Look.of(match.place());
        return l == null || l != want && want != stuck;
    }

    private volatile Look stuck;     // a ground that could not be loaded: play on where we are

    /** Moves on towards the chosen ground; call once a frame. */
    private void travel(double now) {
        Look want = Look.of(match.place());
        if (trip == null) {
            if (want == look || want == stuck) {
                return;
            }
            if (want != wanted) {
                wanted = want;
                wantedSince = now;
            }
            if (match.phase() == Match.Phase.LOBBY && now - wantedSince < 250) {
                return;                       // still flicking through the menu
            }
            trip = new Trip(want);
            trip.start();
            return;
        }
        Trip t = trip;
        if (t.to != want || t.failed) {
            t.cancelled = true;
            for (int id : t.got.values()) {
                GLES20.glDeleteTextures(1, new int[]{id}, 0);
            }
            if (t.failed) {
                stuck = t.to;
            }
            trip = null;
            return;
        }
        Gl.Pixels p = t.ready.poll();
        if (p != null) {
            t.got.put(p.name, keep(p));
        } else if (t.built != null && t.got.size() == t.need.size()) {
            local.putAll(t.got);
            trip = null;
            arrive(t.to, t.built);
        }
    }

    /** The app is closing: stops fetching. */
    public void close() {
        Trip t = trip;
        if (t != null) {
            t.cancelled = true;
        }
    }

    /** Loads the ground for the chosen match at once. */
    public void settle() throws IOException {
        Look want = Look.of(match.place());
        if (want == look) {
            return;
        }
        for (String n : missing(want)) {
            local.put(n, keep(picture(n)));
        }
        arrive(want, want.sameGround(look) ? stadium : new Stadium(want, sprites));
    }

    private void arrive(Look l, Stadium s) {
        if (s != stadium) {
            s.upload();
            if (stadium != null) {
                stadium.release();
            }
            stadium = s;
        }
        look = l;
        sweep();
        for (String n : new ArrayList<String>(local.keySet())) {
            if (!n.equals(l.sky) && !n.equals(l.turf) && !n.equals(l.sheet) && !n.equals(l.strip) && !(l.trees && n.equals("trees"))) {
                GLES20.glDeleteTextures(1, new int[]{local.remove(n)}, 0);
            }
        }
        if (tNumbers == 0) {
            tNumbers = Gl.texture(numbers(), false, true);
            tScreen = Gl.texture(screenArt(), false, true);
        } else {
            Gl.upload(tNumbers, numbers(), false, true);
        }
        screenKey = "";
    }

    public void resize(int width, int height) {
        w = Math.max(1, width);
        h = Math.max(1, height);
    }

    // =====================================================================
    // Runtime artwork
    // =====================================================================
    private Typeface bold() {
        try {
            return Typeface.createFromAsset(assets, "fonts/Inter-Bold.ttf");
        } catch (RuntimeException e) {
            return Typeface.DEFAULT_BOLD;
        }
    }

    private Bitmap shirt(String name, int number) {
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        b.eraseColor(0x00FFFFFF);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(bold());
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(name.length() > 7 ? 30f : 36f);
        c.drawText(name, 128, 78, p);
        p.setTextSize(128f);
        p.setColor(0xFFD7FF67);
        if (number > 0) {
            c.drawText(String.valueOf(number), 128, 196, p);
        }
        return b;
    }

    /** Sixteen shirt numbers in one texture for the fielding side. */
    private Bitmap numbers() {
        Bitmap b = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
        b.eraseColor(0x00FFFFFF);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(bold());
        p.setTextAlign(Paint.Align.CENTER);
        Fielder[] t = match.team();
        int[] extra = {27, 12, 41, 5, 93};
        for (int i = 0; i < 16; i++) {
            float x = (i % 4) * 128, y = (i / 4) * 128;
            int n = i < 11 ? t[i].number : extra[i - 11];
            p.setColor(look.nameColour());
            p.setTextSize(look.rival.length() > 8 ? 15f : 17f);
            c.drawText(look.rival, x + 64, y + 36, p);
            p.setColor(look.numberColour());
            p.setTextSize(66f);
            c.drawText(String.valueOf(n), x + 64, y + 98, p);
        }
        return b;
    }

    private static Bitmap ballArt() {
        // R = shading, G = seam mask (see the atlas convention)
        Bitmap b = Bitmap.createBitmap(256, 128, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFFBD0000);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFC8FF00);
        for (int k = -1; k <= 1; k++) {
            c.drawRect(0, 62 + k * 7, 256, 65 + k * 7, p);
        }
        for (int i = 0; i < 64; i++) {
            c.drawRect(i * 4, 52, i * 4 + 1.6f, 75, p);
        }
        return b;
    }

    /** The big screens in the stand: score, or a splash for boundaries and wickets. */
    private Bitmap screenArt() {
        Bitmap b = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(bold());
        String s = match.phase() == Match.Phase.DEAD ? match.lastSymbol() : "";
        boolean four = s.equals("4"), six = s.equals("6"), out = s.equals("W");
        p.setTextAlign(Paint.Align.CENTER);
        if (look.venue == Level.VILLAGE) {                 // painted numbers hung on a black board
            c.drawColor(0xFF151A1A);
            String[] l = {"RUNS", "WKTS", match.target() == 0 ? "" : "TO WIN"};
            String[] n = {String.valueOf(match.runs()), String.valueOf(match.wickets()), match.target() == 0 ? "" : String.valueOf(match.needed())};
            for (int i = 0; i < 3; i++) {
                float x = 92 + i * 164;
                p.setColor(0xFFE9E4D2);
                p.setTextSize(34f);
                c.drawText(l[i], x, 58, p);
                p.setColor(four || six ? 0xFFD7FF67 : out ? 0xFFFF7A59 : 0xFFF6F4E6);
                p.setTextSize(n[i].length() > 2 ? 96f : 128f);
                c.drawText(n[i], x, 192, p);
            }
            return b;
        }
        c.drawColor(four || six ? 0xFFD7FF67 : out ? 0xFFFF6A4A : 0xFF071C1A);
        if (four || six || out) {
            p.setColor(0xFF061614);
            p.setTextSize(170f);
            c.drawText(four ? "FOUR" : six ? "SIX!" : "OUT", 256, 188, p);
        } else if (match.target() == 0) {
            p.setColor(0xFFD7FF67);
            p.setTextSize(84f);
            c.drawText("BOUNDARY", 256, 158, p);
        } else {
            p.setColor(0xFFF6F8EE);
            p.setTextSize(132f);
            c.drawText(match.runs() + "/" + match.wickets(), 256, 130, p);
            p.setColor(0xFFD7FF67);
            p.setTextSize(50f);
            c.drawText(match.needed() > 0 ? "NEED " + match.needed() + " OFF " + match.ballsLeft() : "TARGET REACHED", 256, 214, p);
        }
        return b;
    }

    private void refreshArt() {
        Batter[] b = {match.striker(), match.nonStriker()};
        for (Batter x : b) {
            int i = x == b[0] ? 0 : 1;
            String k = x.name + x.number;
            if (!k.equals(nameKey[0]) && !k.equals(nameKey[1])) {
                // reuse the texture nobody is wearing any more
                String other = b[1 - i].name + b[1 - i].number;
                int slot = nameKey[0].equals(other) ? 1 : 0;
                Gl.upload(tName[slot], shirt(x.name, x.number), false, true);
                nameKey[slot] = k;
            }
        }
        String s = match.phase() == Match.Phase.DEAD ? match.lastSymbol() : "";
        String key = match.runs() + "/" + match.wickets() + "/" + match.balls() + "/" + match.target() + ("46W".contains(s) && !s.isEmpty() ? s : "");
        if (!key.equals(screenKey)) {
            screenKey = key;
            Gl.upload(tScreen, screenArt(), false, true);
        }
    }

    // =====================================================================
    // Effects
    // =====================================================================
    private void spark(float x, float y, float z, float vx, float vy, float vz, float life, float size, int kind) {
        float[] s = sparks[sparkAt];
        sparkAt = (sparkAt + 1) % sparks.length;
        s[0] = x;
        s[1] = y;
        s[2] = z;
        s[3] = vx;
        s[4] = vy;
        s[5] = vz;
        s[6] = s[7] = life;
        s[8] = size;
        s[9] = kind;
    }

    private float r() {
        return rnd.nextFloat() * 2f - 1f;
    }

    /** Reacts to a match event; call for every event drained from the match. */
    public synchronized void event(Match.Ev e) {
        if (look == null) {
            return;                                  // no 3D on this device
        }
        switch (e.type) {
            case Match.EV_START:
                sweep();
                break;
            case Match.EV_BOUNCE: {
                float x = match.delivery().pitchX, z = match.delivery().pitchZ;
                boolean dry = look.pitch == Level.DRY, green = look.pitch == Level.GREEN;
                // a dry pitch goes up in dust, a green one gives a few blades of grass, a hard one hardly anything
                for (int i = 0; i < (dry ? 26 : green ? 4 : look.pitch == Level.HARD ? 3 : 9); i++) {
                    float k = dry ? 1f + 0.9f * rnd.nextFloat() : 1f;
                    spark(x + r() * .05f * k, .04f, z, r() * .5f * k, (.5f + .5f * rnd.nextFloat()) * (dry ? 1.3f : 1f), .6f + r() * .6f * k, .45f * k, .16f * k, 1);
                }
                for (int i = 0; i < (green ? 10 : 0); i++) {
                    spark(x + r() * .04f, .05f, z, r() * .7f, .9f + .8f * rnd.nextFloat(), .9f + r() * .8f, .5f, .022f, 12);
                }
                break;
            }
            case Match.EV_BAT:
            case Match.EV_EDGE: {
                cam.shake = 0.5f + e.value * 0.6f;
                float x = match.ballX(), y = match.ballY(), z = match.ballZ();
                spark(x, y, z, 0, 0, 0, .15f, .30f + .35f * e.value, 0);
                spark(x, y, z, 0, 0, 0, .26f, .20f + .22f * e.value, 2);
                for (int i = 0; i < 14; i++) {
                    spark(x, y, z, r() * 3.2f, r() * 2.6f + 1f, r() * 3f, .22f + .16f * rnd.nextFloat(), .05f, 0);
                }
                loud = Math.max(loud, 0.18f + 0.25f * e.value);
                break;
            }
            case Match.EV_STUMPS:
                cam.shake = 0.8f;
                for (int i = 0; i < 16; i++) {
                    spark(r() * .1f, .7f, match.stumpsEnd() * Field.STUMPS_Z, r() * 2.4f, 1f + 2f * rnd.nextFloat(), r() * 2.4f, .5f, .07f, 4);
                }
                break;
            case Match.EV_FOUR:
                loud = 0.72f;
                break;
            case Match.EV_SIX:
                loud = 0.96f;
                for (int i = 0; i < (look.floodlit && look.venue >= Level.CITY ? 6 : 0); i++) {
                    float a = rnd.nextFloat() * 6.28f;
                    burst((float) Math.sin(a) * 96f, 52f + 14f * rnd.nextFloat(), (float) Math.cos(a) * 96f, i % 3);
                }
                break;
            case Match.EV_WIN:
                loud = 0.98f;
                for (int i = 0; i < 260; i++) {            // paper raining down on the batters
                    paper(1f + 5.5f * rnd.nextFloat());
                }
                for (int i = 0; i < (look.floodlit ? 9 : 0); i++) {
                    float a = rnd.nextFloat() * 6.28f;
                    burst((float) Math.sin(a) * 90f, 50f + 18f * rnd.nextFloat(), (float) Math.cos(a) * 90f, i % 3);
                }
                break;
            case Match.EV_WICKET:
                loud = 0.42f;
                break;
            case Match.EV_CATCH:
                loud = Math.max(loud, 0.35f);
                break;
            case Match.EV_GATHER:
                for (int i = 0; i < 4; i++) {
                    spark(match.ballX(), .05f, match.ballZ(), r() * .8f, .6f, r() * .8f, .4f, .2f, 3);
                }
                break;
            default:
                break;
        }
    }

    /** Clears away sparks and paper left over from the last match. */
    private synchronized void sweep() {
        for (float[] s : sparks) {
            s[6] = 0f;
        }
    }

    private void burst(float x, float y, float z, int c) {
        for (int i = 0; i < 22; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, b = Math.acos(r());
            float s = 9f + 4f * rnd.nextFloat();
            spark(x, y, z, (float) (Math.sin(b) * Math.cos(a)) * s, (float) Math.cos(b) * s + 2f, (float) (Math.sin(b) * Math.sin(a)) * s,
                    1.3f + .6f * rnd.nextFloat(), 1.5f, 5 + c);
        }
    }

    private static final float[][] KIND = { // r g b a, channel, gravity, additive
            {1f, .96f, .72f, 1f, 0, 0f}, {.80f, .68f, .46f, .55f, 1, -.2f}, {.95f, 1f, .60f, .9f, 2, 0f}, {.45f, .72f, .35f, .4f, 1, -.3f},
            {1f, .45f, .30f, 1f, 0, -5f}, {.84f, 1f, .40f, 1f, 0, -4f}, {.45f, .70f, 1f, 1f, 0, -4f}, {1f, .62f, .35f, 1f, 0, -4f},
            {.84f, 1f, .40f, 2f, 3, 0f}, {1f, .48f, .35f, 2f, 3, 0f}, {.36f, .56f, 1f, 2f, 3, 0f}, {1f, .80f, .26f, 2f, 3, 0f}, {.46f, .68f, .26f, 2f, 3, -7f}};

    private void quad(float x, float y, float z, float s, float r, float g, float b, float a) {
        if (fxCount >= 700) {
            return;
        }
        float rx = view[0] * s, ry = view[4] * s, rz = view[8] * s, ux = view[1] * s, uy = view[5] * s, uz = view[9] * s;
        int c = (int) (M4.clamp(r, 0, 1) * 255), d = (int) (M4.clamp(g, 0, 1) * 255), e = (int) (M4.clamp(b, 0, 1) * 255), f = (int) (M4.clamp(a, 0, 1) * 255);
        for (int i = 0; i < 6; i++) {
            int k = i == 0 || i == 3 ? 0 : i == 1 ? 1 : i == 5 ? 3 : 2;
            float sx = k == 0 || k == 3 ? -1 : 1, sy = k < 2 ? -1 : 1;
            fxData.putFloat(x + rx * sx + ux * sy).putFloat(y + ry * sx + uy * sy).putFloat(z + rz * sx + uz * sy);
            fxData.put((byte) c).put((byte) d).put((byte) e).put((byte) f);
            fxData.putFloat(sx * .5f + .5f).putFloat(.5f - sy * .5f);
        }
        fxCount++;
    }

    private void flushFx(int channel, boolean add) {
        if (fxCount == 0) {
            return;
        }
        GLES20.glUseProgram(fx);
        GLES20.glUniformMatrix4fv(u(fx, "uVP"), 1, false, vp, 0);
        GLES20.glUniform4f(u(fx, "uCh"), channel == 0 ? 1 : 0, channel == 1 ? 1 : 0, channel == 2 ? 1 : 0, channel == 3 ? 1 : 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tFx);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, add ? GLES20.GL_ONE : GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, fxVbo);
        fxData.position(0);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, fxCount * 144, fxData, GLES20.GL_DYNAMIC_DRAW);
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, 24, 0);
        GLES20.glVertexAttribPointer(1, 4, GLES20.GL_UNSIGNED_BYTE, true, 24, 12);
        GLES20.glVertexAttribPointer(2, 2, GLES20.GL_FLOAT, false, 24, 16);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, fxCount * 6);
        fxCount = 0;
        fxData.position(0);
    }

    private final Map<String, Integer> locs = new HashMap<String, Integer>();

    private int u(int prog, String n) {
        String k = prog + n;
        Integer i = locs.get(k);
        if (i == null) {
            i = GLES20.glGetUniformLocation(prog, n);
            locs.put(k, i);
        }
        return i;
    }

    // =====================================================================
    // Frame
    // =====================================================================
    public void draw(double nowMs) {
        if (last < 0) {
            last = nowMs;
        }
        float dt = (float) M4.clamp((float) (nowMs - last) / 1000f, 0f, 0.05f);
        last = nowMs;
        if (match.isPaused()) {
            dt = 0f;
        }
        clock += dt;
        travel(nowMs);
        Match.Phase ph = match.phase();
        float calm = ph == Match.Phase.DELIVERY ? 0.10f : ph == Match.Phase.LOBBY ? 0.05f : 0.07f;
        loud += (calm - loud) * M4.ease(dt, 1.9f);
        refreshArt();
        cam.update(match, dt, clock);
        if (still != null) {
            cam.fix(still);
        }
        cam.matrix(view);
        M4.perspective(proj, cam.fov, (float) w / h, 0.12f, 480f);          // far enough to see the sky from the back of the stands
        M4.mul(vp, proj, view);

        GLES20.glViewport(0, 0, w, h);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthFunc(GLES20.GL_LEQUAL);
        GLES20.glDepthMask(true);
        GLES20.glClearColor(look.haze[0], look.haze[1], look.haze[2], 1f);
        GLES20.glClearStencil(0);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT | GLES20.GL_STENCIL_BUFFER_BIT);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        for (int i = 0; i < 5; i++) {
            GLES20.glEnableVertexAttribArray(i);
        }
        people = 0;
        poseEveryone(nowMs, dt);
        drawPeople();
        drawWickets();
        drawBall(dt);
        GLES20.glDisableVertexAttribArray(3);
        GLES20.glDisableVertexAttribArray(4);
        drawGround();
        drawStatics();
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);
        drawPitch();
        GLES20.glEnableVertexAttribArray(3);
        GLES20.glEnableVertexAttribArray(4);
        drawShadows();
        drawDecals();
        GLES20.glDisableVertexAttribArray(3);
        GLES20.glDisableVertexAttribArray(4);
        drawFx(dt);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    // --------------------------------------------------------------- people
    private static final class Person {
        final float[] bones = new float[63 * 4];
        String body, low;
        float[] pal;
        int skinTone, decalTex, cell = -1;
        float dist;
        boolean shadow = true;
    }

    private final Person[] crew = new Person[20];
    private int people;

    private Person add(String body, String low, float[] p, int tone, Rig.Pose o, float yaw, float x, float z) {
        if (crew[people] == null) {
            crew[people] = new Person();
        }
        Person n = crew[people++];
        n.body = body;
        n.low = low;
        n.pal = p;
        n.skinTone = SKINS[Math.abs(tone) % SKINS.length];
        n.decalTex = 0;
        n.cell = -1;
        rig.palette(o, yaw, x, z, 1f, n.bones);
        n.dist = M4.len(x - cam.ex, 1f - cam.ey, z - cam.ez);
        return n;
    }

    /** Samples the right clip for a figure, cross-fading whenever it changes. */
    private Rig.Pose animate(Figure f, String clip, float t, float dt, float fadeTime) {
        if (!clip.equals(f.clip)) {
            if (f.valid) {
                f.from.copy(f.now);
                f.fade = 1f;
            }
            f.clip = clip;
        }
        rig.sample(rig.clip(clip), t, f.now);
        if (f.fade > 0f) {
            f.fade -= dt / fadeTime;
            if (f.fade > 0f) {
                float k = f.fade * f.fade * (3f - 2f * f.fade);
                f.from.x = f.now.x;
                f.from.z = f.now.z;
                rig.blend(f.now, f.from, k);
            }
        }
        f.valid = true;
        return f.now;
    }

    private void poseEveryone(double nowMs, float dt) {
        Match m = match;
        Match.Phase ph = m.phase();
        Fielder[] team = m.team();
        Fielder holder = m.holder();
        ballInHand = false;
        for (int i = 0; i < 11; i++) {
            Fielder f = team[i];
            Figure g = figs[i];
            String clip;
            float t;
            if (f.clip != null) {
                clip = f.clip;
                t = f.clipT;
            } else if (f.speed > 0.35f) {
                clip = f.speed > 3.3f ? "run" : f.speed > 2.1f ? "jog" : "walk";
                Rig.Clip c = rig.clip(clip);
                g.phase += dt * f.speed / c.speed * (clip.equals("run") ? 0.80f : 1f);
                t = g.phase;
            } else {
                boolean live = ph == Match.Phase.DELIVERY || ph == Match.Phase.RUNUP;
                clip = f.keeper && (live || ph == Match.Phase.READY) ? "keeper"
                        : ph == Match.Phase.DELIVERY && !f.bowler ? "crouch" : i % 3 == 1 ? "hips" : "idle";
                g.phase += dt;
                t = g.phase;
            }
            boolean quick = clip.startsWith("bowl") || clip.startsWith("dive") || clip.startsWith("catch") || clip.startsWith("pickup") || clip.startsWith("throw");
            Rig.Pose o = animate(g, clip, t, dt, quick ? 0.14f : 0.24f);
            String body = f.keeper ? "keeper0" : f.bowler ? "bowler0" : "fielder0";
            Person p = add(body, f.keeper ? "keeper1" : "fielder1", look.kit, f.bowler ? m.bowlerNumber() : f.number, o, f.yaw, f.x, f.z);
            p.decalTex = tNumbers;
            p.cell = f.bowler ? bowlerCell() : i;
            // where the ball sits if this man has it
            boolean mine = holder == f || f.bowler && (ph == Match.Phase.READY || ph == Match.Phase.RUNUP) || f.bowler && (ph == Match.Phase.LOBBY || ph == Match.Phase.INTRO);
            if (mine) {
                palm(o, true, f.yaw, f.x, f.z);
                if (clip.startsWith("catch") || clip.startsWith("keeper") || clip.equals("wicket_break")) {
                    float x = v3[0], y = v3[1], z = v3[2];
                    palm(o, false, f.yaw, f.x, f.z);
                    v3[0] = (v3[0] + x) / 2f;
                    v3[1] = (v3[1] + y) / 2f;
                    v3[2] = (v3[2] + z) / 2f;
                }
                ballHandX = v3[0];
                ballHandY = v3[1];
                ballHandZ = v3[2];
                ballInHand = true;
            }
        }
        // umpires: behind the bowler's stumps, and at square leg
        String s = m.lastSymbol();
        String sig = "ump_idle";
        float st = clock + 0.4f;
        if (ph == Match.Phase.DEAD) {
            boolean out = "W".equals(s) && !"BOWLED".equals(m.headline());
            float pt = m.phaseTime() - (out ? 0.7f : 1.35f);
            if (pt > 0f && ("4".equals(s) || "6".equals(s) || out)) {
                sig = "4".equals(s) ? "ump_four" : "6".equals(s) ? "ump_six" : "ump_out";
                st = pt;
            }
        }
        add("umpire1", "umpire1", UMPIRE, 5, animate(umps[0], sig, st, dt, 0.25f), (float) Math.PI, -0.9f, -12.7f);
        float leg = m.striker().left ? 1f : -1f;
        add("umpire1", "umpire1", UMPIRE, 1, animate(umps[1], "ump_idle", clock, dt, 0.25f), leg * (float) -Math.PI / 2f, leg * 19f, 9.4f);

        // batters
        Batter a = m.striker(), b = m.nonStriker();
        boolean running = a.running || Math.abs(a.z) < 8.2f;
        strikerRun += ((running ? 1f : 0f) - strikerRun) * M4.ease(dt, running ? 0.10f : 0.16f);
        if (ph == Match.Phase.READY || ph == Match.Phase.LOBBY || ph == Match.Phase.INTRO) {
            strikerRun = 0f;
        }
        Batter out = m.dismissed();
        if (strikerRun < 0.98f) {
            poser.pose(m, rig, pose, nowMs, dt, clock);
            if (strikerRun < 0.02f) {
                Person p = add("batsman0", "batsman1", BATTING, a.number, pose, 0f, a.x, a.z);
                name(p, a);
                bat(poser.batQ, poser.gx, poser.gy, poser.gz);
            }
        }
        if (strikerRun >= 0.02f) {
            runner(figStriker, a, dt);
        }
        runner(figNon, b, dt);
        if (out != null && out != a && out != b && ph == Match.Phase.DEAD) {
            runner(figOut, out, dt);
        }
    }

    private int bowlerCell() {
        int[] extra = {27, 12, 41, 5, 93};
        for (int i = 0; i < 5; i++) {
            if (extra[i] == match.bowlerNumber()) {
                return 11 + i;
            }
        }
        return 0;
    }

    private void name(Person p, Batter b) {
        p.decalTex = (b.name + b.number).equals(nameKey[0]) ? tName[0] : tName[1];
    }

    /** Palm position of one hand in the world, into v3. */
    private void palm(Rig.Pose o, boolean right, float yaw, float x, float z) {
        int hnd = right ? Rig.HAND_R : Rig.HAND_L;
        float hx = o.p[hnd * 3], hy = o.p[hnd * 3 + 1], hz = o.p[hnd * 3 + 2];
        float ex = hx - o.p[(hnd - 1) * 3], ey = hy - o.p[(hnd - 1) * 3 + 1], ez = hz - o.p[(hnd - 1) * 3 + 2];
        float l = 0.105f / Math.max(0.01f, M4.len(ex, ey, ez));
        hx += ex * l;
        hy += ey * l;
        hz += ez * l;
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        v3[0] = c * hx + s * hz + x;
        v3[1] = hy;
        v3[2] = -s * hx + c * hz + z;
    }

    /** A batter away from the crease: waiting at the other end, or running with the bat in one hand. */
    private void runner(Figure g, Batter b, float dt) {
        boolean moving = b.v > 0.4f;
        String clip = moving ? "run" : "nonstriker";
        Rig.Clip c = rig.clip(clip);
        g.phase += moving ? dt * b.v / c.speed * 0.78f : dt;
        Rig.Pose o = animate(g, clip, g.phase, dt, 0.18f);
        // the right hand carries the bat: low by the side at rest, thrust out near the crease
        float reach = moving ? M4.ss(2.6f, 0.6f, (Field.CREASE_Z - b.z * b.end)) : 0f;
        float sx = o.p[Rig.UARM_R * 3], sy = o.p[Rig.UARM_R * 3 + 1], sz = o.p[Rig.UARM_R * 3 + 2];
        float swing = moving ? (float) Math.sin(g.phase / c.period() * 2 * Math.PI) * 0.12f : 0f;
        float px = sx + 0.10f, py = M4.lerp(moving ? sy - 0.42f : sy - 0.50f, sy - 0.62f, reach), pz = M4.lerp(moving ? sz - 0.26f + swing : sz - 0.16f, sz - 0.42f, reach);
        float dx = 0.10f, dy = moving ? M4.lerp(-0.30f, -0.62f, reach) : -0.88f, dz = moving ? -0.95f : -0.40f;
        float l = 1f / M4.len(dx, dy, dz);
        dx *= l;
        dy *= l;
        dz *= l;
        if (py + dy * 0.80f < 0.03f) {
            py = 0.03f - dy * 0.80f;
        }
        rig.grip(o, true, px, py, pz, -dx, -dy, -dz, 0.6f, -0.4f, 0.7f);
        Person p = add("batsman0", "batsman1", BATTING, b.number, o, b.yaw, b.x, b.z);
        name(p, b);
        float[] k = {0f, dx, dy, dz, 0.9f, 0.1f, 0f};
        RemoteBat.quat(q4, k, 1);
        float cy = (float) Math.cos(b.yaw), s = (float) Math.sin(b.yaw);
        yawQuat(q4, b.yaw);
        bat(q4, cy * px + s * pz + b.x, py, -s * px + cy * pz + b.z);
    }

    private final float[] q4 = new float[4];

    private static void yawQuat(float[] q, float yaw) {
        float c = (float) Math.cos(yaw / 2), s = (float) Math.sin(yaw / 2);
        float w = q[0], x = q[1], y = q[2], z = q[3];
        q[0] = c * w - s * y;
        q[1] = c * x + s * z;
        q[2] = c * y + s * w;
        q[3] = c * z - s * x;
    }

    private final float[][] bats = new float[3][8];
    private int batCount;

    private void bat(float[] q, float x, float y, float z) {
        if (batCount < 3) {
            float[] b = bats[batCount++];
            System.arraycopy(q, 0, b, 0, 4);
            b[4] = x;
            b[5] = y;
            b[6] = z;
        }
    }

    private final float[] m9 = new float[9];

    /** Loads bone 0 with a rigid transform. */
    private void rigid(float[] q, float x, float y, float z, float scale) {
        Rig.toMat(q, 0, m9);
        for (int r = 0; r < 3; r++) {
            bones[r * 4] = m9[r] * scale;
            bones[r * 4 + 1] = m9[3 + r] * scale;
            bones[r * 4 + 2] = m9[6 + r] * scale;
        }
        bones[3] = x;
        bones[7] = y;
        bones[11] = z;
    }

    private void useSkin(int prog) {
        GLES20.glUseProgram(prog);
        GLES20.glUniformMatrix4fv(u(prog, "uVP"), 1, false, vp, 0);
        GLES20.glUniform3f(u(prog, "uEye"), cam.ex, cam.ey, cam.ez);
        GLES20.glUniform4f(u(prog, "uUv"), 1f, 1f, 0f, 0f);
        // floodlights: two behind the camera, two behind the bowler; by day the sun is one of them
        GLES20.glUniform4f(u(prog, "uLit"), look.lit[0], look.lit[1], look.lit[2], look.lit[3]);
        three(prog, "uSun", look.sun);
        three(prog, "uSky", look.skyTone);
        three(prog, "uGnd", look.groundTone);
    }

    private void three(int prog, String name, float[] v) {
        GLES20.glUniform3f(u(prog, name), v[0], v[1], v[2]);
    }

    private static float detail(float dist, float fov) {
        return 1.8f / (2f * dist * (float) Math.tan(Math.toRadians(fov) / 2));
    }

    private void drawPeople() {
        useSkin(skin);
        for (int i = 0; i < people; i++) {
            Person p = crew[i];
            float size = detail(p.dist, cam.fov);
            if (p.dist < 2.3f) {
                continue;                                  // don't let anyone block the lens
            }
            Model m = models.get(size > (quality == 0 ? 0.42f : 0.27f) ? p.body : p.low);
            if (size < 0.05f && !p.body.startsWith("ump")) {
                m = models.get(p.body.startsWith("bats") ? "batsman2" : "fielder2");
            }
            System.arraycopy(p.pal, 0, palette, 0, 72);
            palette[18] = (p.skinTone >> 16 & 255) / 255f;
            palette[19] = (p.skinTone >> 8 & 255) / 255f;
            palette[20] = (p.skinTone & 255) / 255f;
            GLES20.glUniform3fv(u(skin, "uPal"), 24, palette, 0);
            GLES20.glUniform4fv(u(skin, "uBones"), 63, p.bones, 0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, m.tex);
            m.draw(false);
        }
        Model b = models.get("bat");
        GLES20.glUniform3fv(u(skin, "uPal"), 24, WOOD, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, b.tex);
        for (int i = 0; i < batCount; i++) {
            rigid(bats[i], bats[i][4], bats[i][5], bats[i][6], 1f);
            GLES20.glUniform4fv(u(skin, "uBones"), 63, bones, 0);
            b.draw(false);
        }
    }

    private void drawDecals() {
        useSkin(decal);
        GLES20.glEnable(GLES20.GL_POLYGON_OFFSET_FILL);
        GLES20.glPolygonOffset(-1.5f, -3f);
        for (int i = 0; i < people; i++) {
            Person p = crew[i];
            float size = detail(p.dist, cam.fov);
            if (p.decalTex == 0 || size < 0.05f || p.dist < 2.3f) {
                continue;
            }
            Model m = models.get(size > (quality == 0 ? 0.42f : 0.27f) ? p.body : p.low);
            if (m.decalCount == 0) {
                continue;
            }
            if (p.cell >= 0) {
                GLES20.glUniform4f(u(decal, "uUv"), 0.25f, 0.25f, (p.cell % 4) * 0.25f, (p.cell / 4) * 0.25f);
            } else {
                GLES20.glUniform4f(u(decal, "uUv"), 1f, 1f, 0f, 0f);
            }
            GLES20.glUniform4fv(u(decal, "uBones"), 63, p.bones, 0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, p.decalTex);
            m.draw(true);
        }
        GLES20.glDisable(GLES20.GL_POLYGON_OFFSET_FILL);
    }

    /** One shadow from the sun, or the four crossed ones every floodlit player casts. */
    private void drawShadows() {
        GLES20.glUseProgram(shadow);
        GLES20.glUniformMatrix4fv(u(shadow, "uVP"), 1, false, vp, 0);
        GLES20.glEnable(GLES20.GL_STENCIL_TEST);
        GLES20.glStencilOp(GLES20.GL_KEEP, GLES20.GL_KEEP, GLES20.GL_REPLACE);
        int n = Math.min(quality == 0 ? 2 : 4, look.rays.length);
        for (int l = 0; l < n; l++) {
            float[] r = look.rays[l];
            GLES20.glStencilFunc(GLES20.GL_NOTEQUAL, l + 1, 0xFF);
            GLES20.glUniform3f(u(shadow, "uRay"), r[0], 1f, r[1]);
            GLES20.glUniform4f(u(shadow, "uCol"), 0.01f, 0.05f, look.floodlit ? 0.04f : 0.07f, r[2]);
            for (int i = 0; i < people; i++) {
                Person p = crew[i];
                if (l > 1 && p.dist > 45f) {
                    continue;
                }
                GLES20.glUniform4fv(u(shadow, "uBones"), 63, p.bones, 0);
                boolean bats = p.body.startsWith("bats");
                boolean near = detail(p.dist, cam.fov) > 0.3f;
                models.get(near ? (bats ? "batsman1" : "fielder1") : bats ? "batsman2" : "fielder2").draw(false);
            }
            Model b = models.get("bat");
            for (int i = 0; i < batCount; i++) {
                rigid(bats[i], bats[i][4], bats[i][5], bats[i][6], 1f);
                GLES20.glUniform4fv(u(shadow, "uBones"), 63, bones, 0);
                b.draw(false);
            }
            for (int e = -1; e <= 1; e += 2) {
                if (match.stumpsBroken() >= 0f && match.stumpsEnd() == e) {
                    continue;
                }
                for (int k = -1; k <= 1; k++) {
                    rigid(UPRIGHT, k * 0.094f, 0f, e * Field.STUMPS_Z, 1f);
                    GLES20.glUniform4fv(u(shadow, "uBones"), 63, bones, 0);
                    stump.draw(false);
                }
            }
        }
        batCount = 0;
        GLES20.glDisable(GLES20.GL_STENCIL_TEST);
    }

    private static final float[] UPRIGHT = {1f, 0f, 0f, 0f};

    // --------------------------------------------------------------- wickets and ball
    private void drawWickets() {
        GLES20.glUseProgram(skin);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tWhite);
        float broken = match.stumpsBroken();
        for (int e = -1; e <= 1; e += 2) {
            boolean hit = broken >= 0f && match.stumpsEnd() == e;
            float t = hit ? broken : 0f;
            boolean flash = hit && t < 2.2f && (int) (t * 9f) % 2 == 0;
            System.arraycopy(WOOD, 0, palette, 0, 72);
            if (flash) {                                  // light-up stumps
                palette[36] = 1.9f;
                palette[37] = 0.5f;
                palette[38] = 0.35f;
            }
            GLES20.glUniform3fv(u(skin, "uPal"), 24, palette, 0);
            boolean bowled = hit && "BOWLED".equals(match.headline());
            for (int k = -1; k <= 1; k++) {
                float lean = 0f, out = 0f, up = 0f;
                if (hit) {
                    float f = bowled ? (k == 0 ? 1f : 0.5f) : 0.25f;
                    lean = Math.min(1.45f, t * 6.5f) * f * (bowled ? 1f : 0.4f);
                    if (bowled && k == 0) {              // middle stump cartwheels away
                        lean = t * 9f;
                        out = Math.min(3.4f, t * 5.2f);
                        up = Math.max(0.06f, 0.9f * t * 3f - 4.9f * t * t);
                        if (t > 0.62f) {
                            lean = 0.62f * 9f + (float) (Math.PI * 0.5 - (0.62 * 9) % Math.PI) * Math.min(1f, (t - 0.62f) * 5f);
                            up = 0.06f;
                        }
                    }
                }
                float a = lean / 2f * e;
                q4[0] = (float) Math.cos(a);
                q4[1] = (float) Math.sin(a);
                q4[2] = 0f;
                q4[3] = k * 0.06f * Math.min(1f, lean);
                rigid(q4, k * 0.094f + k * 0.1f * Math.min(1f, out), up, e * (Field.STUMPS_Z + out), 1f);
                GLES20.glUniform4fv(u(skin, "uBones"), 63, bones, 0);
                stump.draw(false);
            }
            for (int k = 0; k < 2; k++) {
                float s = k == 0 ? -1f : 1f, sp = hit ? t * 15f : 0f;
                float y = 0.716f, x = s * 0.047f, z = 0f;
                if (hit) {
                    float ft = Math.min(t, 0.85f);
                    x += s * 0.9f * ft;
                    z = (bowled ? 2.6f : 0.7f) * ft;
                    y = Math.max(0.02f, 0.72f + 2.7f * ft - 4.9f * ft * ft * 1.1f);
                    sp = ft * 15f;
                }
                double b = Math.PI / 4 + sp * s * 0.5;
                q4[0] = (float) (Math.cos(b) * Math.cos(sp * .2));
                q4[1] = (float) (Math.sin(sp * .2) * 0.6);
                q4[2] = (float) (Math.sin(sp * .2) * 0.4);
                q4[3] = (float) (Math.sin(b) * Math.cos(sp * .2));
                float l = 1f / (float) Math.sqrt(q4[0] * q4[0] + q4[1] * q4[1] + q4[2] * q4[2] + q4[3] * q4[3]);
                for (int i = 0; i < 4; i++) {
                    q4[i] *= l;
                }
                rigid(q4, x, y, e * (Field.STUMPS_Z + z), 1f);
                GLES20.glUniform4fv(u(skin, "uBones"), 63, bones, 0);
                bail.draw(false);
            }
        }
    }

    private float showX, showY, showZ;

    private void drawBall(float dt) {
        Match m = match;
        Match.Phase ph = m.phase();
        float x, y, z;
        boolean free = m.ballFree();
        if (free) {
            x = m.ballX();
            y = m.ballY();
            z = m.ballZ();
            // the first instant after release still belongs to the bowler's hand
            releaseBlend = ph == Match.Phase.DELIVERY ? Math.max(0f, releaseBlend - dt * 9f) : 0f;
            if (releaseBlend > 0f) {
                x = M4.lerp(x, ballHandX, releaseBlend);
                y = M4.lerp(y, ballHandY, releaseBlend);
                z = M4.lerp(z, ballHandZ, releaseBlend);
            }
        } else if (ballInHand) {
            x = ballHandX;
            y = ballHandY;
            z = ballHandZ;
            releaseBlend = 1f;
        } else {
            x = m.ballX();
            y = m.ballY();
            z = m.ballZ();
        }
        showX = x;
        showY = y;
        showZ = z;
        float d = M4.len(x - cam.ex, y - cam.ey, z - cam.ez);
        // drawn a little larger with distance so it can be followed from the sofa
        float px = BallPath.R * h / (d * (float) Math.tan(Math.toRadians(cam.fov) / 2));
        float want = ph == Match.Phase.DELIVERY ? h * 0.0105f : h * (0.0074f + 0.0022f * M4.ss(2f, 12f, y));
        float r = BallPath.R * Math.max(1f, Math.min(7f, want / Math.max(0.5f, px)));
        spin += dt * (ph == Match.Phase.DELIVERY ? 16f : 22f);
        float a = spin / 2f;
        q4[0] = (float) Math.cos(a);
        q4[1] = (float) Math.sin(a) * 0.95f;
        q4[2] = (float) Math.sin(a) * 0.2f;
        q4[3] = (float) Math.sin(a) * 0.24f;
        GLES20.glUseProgram(skin);
        System.arraycopy(WOOD, 0, palette, 0, 72);
        palette[54] = 1.0f;
        palette[55] = 0.20f;
        palette[56] = 0.16f;
        GLES20.glUniform3fv(u(skin, "uPal"), 24, palette, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tBall);
        rigid(q4, x, Math.max(y, r * 0.9f), z, r);
        GLES20.glUniform4fv(u(skin, "uBones"), 63, bones, 0);
        ball.draw(false);
    }

    // --------------------------------------------------------------- the ground
    private void drawGround() {
        GLES20.glUseProgram(ground);
        GLES20.glUniformMatrix4fv(u(ground, "uVP"), 1, false, vp, 0);
        GLES20.glUniform3f(u(ground, "uEye"), cam.ex, cam.ey, cam.ez);
        three(ground, "uFog", look.haze);
        GLES20.glUniform1f(u(ground, "uHaze"), look.thick * (look.venue >= Level.CITY ? 0.55f : 0.8f));
        three(ground, "uTint", look.turfTone);
        GLES20.glUniform1i(u(ground, "uTex"), 0);
        GLES20.glUniform1i(u(ground, "uDet"), 1);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tGrass);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, local.get(look.turf));
        stadium.ground.draw();
    }

    private static final float[] PLAIN = {1f, 1f, 1f};

    private void useStatic(int prog, float glow, float haze, float[] tint) {
        GLES20.glUseProgram(prog);
        GLES20.glUniformMatrix4fv(u(prog, "uVP"), 1, false, vp, 0);
        GLES20.glUniform3f(u(prog, "uEye"), cam.ex, cam.ey, cam.ez);
        three(prog, "uFog", look.haze);
        three(prog, "uTint", tint);
        GLES20.glUniform1f(u(prog, "uHaze"), haze);
        GLES20.glUniform1f(u(prog, "uGlow"), glow);
        GLES20.glUniform4f(u(prog, "uUv"), 1f, 1f, 0f, 0f);
    }

    private void drawStatics() {
        useStatic(stat, 0f, look.thick, look.turfTone);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tGrass);
        stadium.land.draw();
        three(stat, "uTint", look.stand);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tWhiteFull);
        stadium.plain.draw();
        stadium.rope.draw();
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tStand);
        stadium.seats.draw();
        GLES20.glUniform1f(u(stat, "uGlow"), look.venue == Level.VILLAGE ? look.floodlit ? 0.18f : 0f : 0.25f);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tScreen);
        stadium.screens.draw();
        // LED boards slide along and swap artwork every few seconds; a town's are only painted
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tBoards);
        boolean led = look.venue >= Level.CITY;
        float row = led ? (int) (clock / 9f) % 2 * 0.5f : 0f;
        GLES20.glUniform4f(u(stat, "uUv"), 1f, 1f, led ? clock * 0.012f : 0f, row);
        GLES20.glUniform1f(u(stat, "uGlow"), led ? 0.12f : 0f);
        stadium.boards.draw();

        GLES20.glUseProgram(crowd);
        GLES20.glUniformMatrix4fv(u(crowd, "uVP"), 1, false, vp, 0);
        GLES20.glUniform3f(u(crowd, "uEye"), cam.ex, cam.ey, cam.ez);
        three(crowd, "uFog", look.haze);
        three(crowd, "uTint", look.crowd);
        GLES20.glUniform1f(u(crowd, "uHaze"), look.thick * 0.87f);
        GLES20.glUniform1f(u(crowd, "uTime"), clock % 600f);
        GLES20.glUniform1f(u(crowd, "uLoud"), loud);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tCrowd);
        stadium.crowd.draw();

        // lit windows carry through the dark; trees do not
        useStatic(cut, 0f, look.thick * (look.light == Level.NIGHT ? 0.25f : !look.floodlit ? 1f : look.trees ? 0.6f : 0.3f), look.props);
        if (!look.sheet.isEmpty()) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, local.get(look.sheet));
            stadium.props.draw();
        }
        if (look.trees) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, local.get("trees"));
            three(cut, "uTint", look.treeTone);
            GLES20.glUniform1f(u(cut, "uHaze"), look.thick);
            stadium.trees.draw();
        }

        useStatic(stat, 0f, 0f, PLAIN);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, local.get(look.sky));
        stadium.sky.draw();
    }

    private void drawPitch() {
        useStatic(pitch, 0f, look.thick * 0.7f, look.pitchTone);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, local.get(look.strip));
        GLES20.glEnable(GLES20.GL_POLYGON_OFFSET_FILL);
        GLES20.glPolygonOffset(-1f, -2f);
        stadium.pitch.draw();
        GLES20.glDisable(GLES20.GL_POLYGON_OFFSET_FILL);
    }

    // --------------------------------------------------------------- sprites
    private synchronized void drawFx(float dt) {
        // soft contact shadow under the ball, and a marker where a lofted ball will land
        Match m = match;
        Match.Phase ph = m.phase();
        boolean free = m.ballFree();
        flat(showX, showZ, 0.07f + 0.05f * Math.min(4f, showY), free ? 0.55f / (1f + showY * 0.35f) : 0f, 0f, 0.03f, 0.02f, 3);
        BallPath hp = m.hitPath();
        if (free && showY > 1.6f && (ph == Match.Phase.INPLAY || ph == Match.Phase.DEAD)) {
            // a soft halo so a skied ball stands out against the crowd
            float d = M4.len(showX - cam.ex, showY - cam.ey, showZ - cam.ez);
            quad(showX, showY, showZ, d * (float) Math.tan(Math.toRadians(cam.fov) / 2) * 0.075f, 1f, 0.72f, 0.55f, 0.85f * M4.ss(1.6f, 6f, showY));
            flushFx(0, true);
        }
        if (ph == Match.Phase.INPLAY && hp != null && hp.firstBounce > 0 && m.hitTime() < hp.firstBounce * BallPath.DT && free && !m.throwInAir()
                && showY > 2.2f && hp.y[hp.firstBounce] < 0.3f) {
            float lx = hp.x[hp.firstBounce], lz = hp.z[hp.firstBounce];
            float pulse = 0.7f + 0.3f * (float) Math.sin(clock * 9f);
            flat(lx, lz, 1.25f * pulse, 0.85f, 0.84f, 1f, 0.40f, 2);
        }
        if (marks && ph == Match.Phase.DELIVERY && !m.ballBounced() && m.approach() < 0.98f) {
            landing(m);
        }
        // glow of the lamps, brightest when they face the camera
        for (float[] l : stadium.lamps) {
            float d = M4.len(l[0] - cam.ex, l[1] - cam.ey, l[2] - cam.ez);
            boolean warm = l.length > 4;                   // a bulb on a string, not a floodlight
            float near = warm ? 1f : 4f;
            quad(l[0] - (l[0] - cam.ex) / d * near, l[1] - (l[1] - cam.ey) / d * near, l[2] - (l[2] - cam.ez) / d * near, l[3],
                    warm ? 1f : 0.86f, warm ? 0.76f : 0.93f, warm ? 0.42f : 1f, warm ? l[4] : l[3] > 20f ? 0.62f : 0.42f);
        }
        if (ph == Match.Phase.FINISHED && m.won() && m.phaseTime() < 16f) {
            party(m, dt);
        }
        flushFx(0, true);
        if (look.floodlit && look.number > 10) {
            beams();
        } else if (look.floodlit && look.number == 5) {
            lighthouse();
        }
        // camera flashes in the crowd, more of them when something happens
        int n = !look.floodlit || stadium.flashes.length == 0 ? 0 : (int) ((2 + 26 * loud) * Math.min(1f, 0.15f + stadium.flashes.length / 420f));
        for (int i = 0; i < n; i++) {
            if (rnd.nextFloat() < 0.10f) {
                float[] f = stadium.flashes[rnd.nextInt(stadium.flashes.length)];
                quad(f[0], f[1], f[2], 1.5f + rnd.nextFloat(), 1f, 1f, 1f, 0.9f);
            }
        }
        flushFx(0, true);
        if (look.light == Level.NIGHT) {                   // phones held up in the stands
            for (int i = 0; i < stadium.flashes.length; i++) {
                float[] f = stadium.flashes[i];
                float on = 0.5f + 0.5f * (float) Math.sin(clock * (0.6f + i % 7 * 0.13f) + i * 2.4f);
                quad(f[0], f[1], f[2], 0.75f, 0.90f, 0.95f, 1f, on);
            }
            for (int i = 0; i < (look.venue == Level.VILLAGE ? 70 : 0); i++) {       // fireflies along the hedge
                float a = i * 2.399f + 0.05f * (float) Math.sin(clock * 0.31f + i), far = 71.5f + i * 7 % 13 + 0.6f * (float) Math.sin(clock * 0.5f + i * 1.7f);
                float on = Math.max(0f, (float) Math.sin(clock * (0.9f + i % 5 * 0.16f) + i * 1.9f));
                quad((float) Math.sin(a) * far, 0.6f + i % 6 * 0.42f + 0.25f * (float) Math.sin(clock * 0.8f + i), (float) -Math.cos(a) * far, 0.42f, 0.80f, 1f, 0.34f, on * on);
            }
        }
        flushFx(0, true);
        int[] order = {1, 3, 2, 0};
        for (int ch : order) {
            for (float[] s : sparks) {
                if (s[6] <= 0f || (int) KIND[(int) s[9]][4] != ch) {
                    continue;
                }
                float[] k = KIND[(int) s[9]];
                float q = s[6] / s[7] * M4.clamp(M4.len(s[0] - cam.ex, s[1] - cam.ey, s[2] - cam.ez) - 2f, 0f, 1f);   // not against the lens
                // paper turns as it falls, so it flickers between broad and thin
                float size = ch == 3 ? s[8] * (0.55f + 0.45f * (float) Math.sin(s[6] * 11f + s[8] * 900f)) : ch == 0 ? s[8] * (0.4f + 0.6f * q) : s[8] * (1.6f - q);
                quad(s[0], s[1], s[2], size, k[0], k[1], k[2], k[3] * q);
                s[4] += k[5] * dt;
                s[0] += s[3] * dt;
                s[1] = Math.max(0.02f, s[1] + s[4] * dt);
                s[2] += s[5] * dt;
                s[6] -= dt;
            }
            flushFx(ch, ch != 1 && ch != 3);
        }
    }

    /** Shows where the ball will land, closing in as it gets there; a full toss is marked in the air by the bat. */
    private void landing(Match m) {
        Delivery d = m.delivery();
        float q = M4.clamp(d.bounces ? m.releaseClock() / Math.max(0.05f, d.path.firstBounce * BallPath.DT) : m.approach(), 0f, 1f);
        float a = M4.ss(0.03f, 0.16f, q), s = 0.26f + 0.50f * (1f - q) * (1f - q);
        if (d.bounces) {
            flat(d.pitchX, d.pitchZ, s * 1.7f, a * 0.42f, 0.02f, 0.05f, 0.03f, 3);
            flat(d.pitchX, d.pitchZ, s, a, 0.90f, 1f, 0.30f, 2);
            flat(d.pitchX, d.pitchZ, 0.24f, a, 0.90f, 1f, 0.30f, 2);
            flat(d.pitchX, d.pitchZ, 0.12f, a, 1f, 1f, 0.80f, 3);
        } else {
            quad(d.batX, d.batY, Delivery.BAT_Z, s * 0.8f, 1f, 0.80f, 0.24f, a);
            flushFx(2, false);
            quad(d.batX, d.batY, Delivery.BAT_Z, 0.05f, 1f, 0.90f, 0.60f, a);
            flushFx(3, false);
        }
    }

    private float nextPaper, nextRocket;

    /** One piece, round the winning batter and behind him, where the camera looks. */
    private void paper(float y) {
        Batter b = match.striker();
        spark(b.x + r() * 4.8f, y, b.z - 1.5f + 8.5f * rnd.nextFloat(), r() * .5f, -0.9f - 0.6f * rnd.nextFloat(), r() * .4f, 2.5f + y / 1.4f,
                .026f + .016f * rnd.nextFloat(), 8 + rnd.nextInt(4));
    }

    /** Paper keeps falling after a win; the champions get fireworks too. */
    private void party(Match m, float dt) {
        boolean top = m.level() != null && m.level().last();
        nextPaper -= dt;
        nextRocket -= dt;
        for (int i = 0; i < 6 && nextPaper <= 0f; i++) {
            paper(5f + 1.5f * rnd.nextFloat());
            nextPaper += top ? 0.018f : 0.030f;
        }
        nextPaper = Math.max(-0.05f, nextPaper);
        if (top && nextRocket <= 0f) {
            float a = rnd.nextFloat() * 6.28f;
            burst((float) Math.sin(a) * 96f, 52f + 22f * rnd.nextFloat(), (float) Math.cos(a) * 96f, rnd.nextInt(3));
            nextRocket = 0.45f;
        }
    }

    /** The lamp of the harbour lighthouse going round, and flashing as it passes. */
    private void lighthouse() {
        float x = (float) Math.sin(-0.215f) * 144f, y = 30.4f, z = (float) -Math.cos(-0.215f) * 144f;
        float ex = cam.ex - x, ey = cam.ey - y, ez = cam.ez - z, d = M4.len(ex, ey, ez);
        for (int i = 0; i < 2; i++) {
            float a = clock * 0.7f + i * 3.1416f, dx = (float) Math.sin(a), dz = (float) Math.cos(a), len = 95f;
            float px = -ey * dz, py = ez * dx - ex * dz, pz = ey * dx, l = Math.max(0.001f, M4.len(px, py, pz));      // across the line of sight
            px /= l;
            py /= l;
            pz /= l;
            float w0 = 0.7f, w1 = 8.5f, tx = x + dx * len, tz = z + dz * len, toward = (dx * ex + dz * ez) / d;
            float[][] v = {{x - px * w0, y - py * w0, z - pz * w0, 120}, {x + px * w0, y + py * w0, z + pz * w0, 120},
                    {tx + px * w1, y + py * w1, tz + pz * w1, 0}, {tx - px * w1, y - py * w1, tz - pz * w1, 0}};
            int[] idx = {0, 1, 2, 0, 2, 3};
            for (int k : idx) {
                fxData.putFloat(v[k][0]).putFloat(v[k][1]).putFloat(v[k][2]);
                fxData.put((byte) 255).put((byte) 240).put((byte) 200).put((byte) (int) v[k][3]);
                fxData.putFloat(k == 0 || k == 3 ? 0.02f : 0.98f).putFloat(0.5f);
            }
            fxCount++;
            flushFx(3, true);
            quad(x + ex / d * 3f, y + ey / d * 3f, z + ez / d * 3f, 7f + 22f * M4.ss(0.90f, 1f, toward), 1f, 0.94f, 0.76f, 0.35f + 0.6f * M4.ss(0.86f, 1f, toward));
            flushFx(0, true);
        }
    }

    /** Searchlights sweeping the sky above the biggest nights. */
    private void beams() {
        for (int i = 0; i < 8; i++) {
            float a = i * 0.785f + 0.39f, t = clock * 0.23f + i * 1.7f;
            float x = (float) Math.sin(a) * 104f, y = 50f, z = (float) -Math.cos(a) * 104f;
            float lean = 0.42f * (float) Math.sin(t), turn = a + 0.8f * (float) Math.sin(t * 0.7f + 1f);
            float dx = (float) Math.sin(turn) * lean, dz = (float) -Math.cos(turn) * lean, len = 95f;
            float ex = x + dx * len, ey = y + len * 0.9f, ez = z + dz * len;
            // widened across the line of sight
            float vx = x - cam.ex, vz = z - cam.ez, l = Math.max(1f, (float) Math.sqrt(vx * vx + vz * vz));
            float px = -vz / l, pz = vx / l, w0 = 0.8f, w1 = 10f;
            boolean gold = look.number == 12;
            int r = 255, g = gold ? 226 : 150, b = gold ? 170 : 110;
            float[][] v = {{x - px * w0, y, z - pz * w0, 70}, {x + px * w0, y, z + pz * w0, 70}, {ex + px * w1, ey, ez + pz * w1, 0}, {ex - px * w1, ey, ez - pz * w1, 0}};
            int[] idx = {0, 1, 2, 0, 2, 3};
            for (int k : idx) {
                fxData.putFloat(v[k][0]).putFloat(v[k][1]).putFloat(v[k][2]);
                fxData.put((byte) r).put((byte) g).put((byte) b).put((byte) (int) v[k][3]);
                fxData.putFloat(k == 0 || k == 3 ? 0.02f : 0.98f).putFloat(0.5f);        // soft at both sides
            }
            fxCount++;
        }
        flushFx(3, true);
    }

    /** A sprite lying on the turf. */
    private void flat(float x, float z, float s, float a, float r, float g, float b, int channel) {
        if (a <= 0.01f) {
            return;
        }
        int c = (int) (r * 255), d = (int) (g * 255), e = (int) (b * 255), f = (int) (M4.clamp(a, 0, 1) * 255);
        for (int i = 0; i < 6; i++) {
            int k = i == 0 || i == 3 ? 0 : i == 1 ? 1 : i == 5 ? 3 : 2;
            float sx = k == 0 || k == 3 ? -1 : 1, sz = k < 2 ? 1 : -1;
            fxData.putFloat(x + s * sx).putFloat(0.03f).putFloat(z + s * sz);
            fxData.put((byte) c).put((byte) d).put((byte) e).put((byte) f);
            fxData.putFloat(sx * .5f + .5f).putFloat(.5f + sz * .5f);
        }
        fxCount++;
        flushFx(channel, false);
    }

    /** Where a point on the ground is in the picture: 0..1 across and down. */
    public float[] onScreen(float x, float y, float z) {
        float k = vp[3] * x + vp[7] * y + vp[11] * z + vp[15];
        return new float[]{0.5f + 0.5f * (vp[0] * x + vp[4] * y + vp[8] * z + vp[12]) / k, 0.5f - 0.5f * (vp[1] * x + vp[5] * y + vp[9] * z + vp[13]) / k};
    }

    public CameraInfo camera() {
        return new CameraInfo(cam.ex, cam.ey, cam.ez, cam.fov);
    }

    /** Where the camera is, for the crowd sound and tests. */
    public static final class CameraInfo {
        public final float x, y, z, fov;

        CameraInfo(float x, float y, float z, float fov) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.fov = fov;
        }
    }
}
