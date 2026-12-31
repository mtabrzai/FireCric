package com.example.boundary.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A run chase: you bat, the computer bowls and fields. One player, or two as partners (one
 * at each end). Pure Java with no Android types, so whole matches can be simulated in tests.
 *
 * Time comes from outside (update(nowMs)), swings are judged against that same clock.
 */
public final class Match {

    public enum Phase {LOBBY, INTRO, READY, RUNUP, DELIVERY, INPLAY, DEAD, BREAK, FINISHED}

    /** Things worth a sound, a buzz or a graphic. */
    public static final int EV_RUNUP = 1, EV_RELEASE = 2, EV_BOUNCE = 3, EV_BAT = 4, EV_EDGE = 5, EV_BLOCK = 6, EV_BEATEN = 7,
            EV_STUMPS = 8, EV_CATCH = 9, EV_DROP = 10, EV_THROW = 11, EV_GATHER = 12, EV_RUN = 13, EV_FOUR = 14, EV_SIX = 15,
            EV_WICKET = 16, EV_OVER = 17, EV_START = 18, EV_WIN = 19, EV_LOSE = 20, EV_RUN_CALL = 21, EV_NEAR_MISS = 22,
            EV_STAR = 23;

    /** After a win the celebration has the screen to itself for this long. */
    private static final float PARTY = 2.8f;
    /** When each star lands on the result page, seconds after it appears. */
    public static final float[] STAR_AT = {0.7f, 1.3f, 1.9f};

    public static final class Ev {
        public final int type;
        public final float value;
        public final int slot;

        Ev(int type, float value, int slot) {
            this.type = type;
            this.value = value;
            this.slot = slot;
        }
    }

    // ------------------------------------------------------------- settings
    public static final int[] OVER_CHOICES = {2, 5, 10};
    public static final String[] BOWLING = {"EASY", "MEDIUM", "HARD"};
    /** Playing up through the levels, or a quick match with these two settings. */
    private boolean levels;
    private int quickOvers = 5;
    private int difficulty = 1;
    private int quickGround = 10, quickLight = Level.DUSK, quickPitch = Level.TRUE;
    private final Ladder ladder = new Ladder();
    private boolean autoRun = true;
    private boolean assist = true;
    private int players = 1;
    private int solo;               // the only phone's place when there is one player
    private final boolean[] leftHanded = new boolean[2];
    private final boolean[] phone = new boolean[2];

    // ------------------------------------------------------------- the chase
    private Level level;            // null in a quick match
    private Place place;
    private int overs = 5;
    private float skill = 1f;
    private final boolean[] stars = new boolean[3];
    private boolean opened;         // this win opened a new level
    private Phase phase = Phase.LOBBY;
    private float phaseT;
    private boolean paused;
    private int target, runs, wickets, balls, maxWickets = 5;
    private final List<Batter> order = new ArrayList<Batter>();
    private Batter striker, nonStriker;
    private final List<String> log = new ArrayList<String>();
    /** Runs from each ball in the log; a run-out can still have added some. */
    private final List<Integer> gained = new ArrayList<Integer>();
    /** Every scoring shot: {direction deg, x, z, runs}. */
    private final List<float[]> wagon = new ArrayList<float[]>();
    private int longest, fours, sixes, dots, runOuts;
    private boolean won, tied;

    // ------------------------------------------------------------- this ball
    private Delivery delivery;
    private Field.Plan plan = Field.BALANCED;
    private float relT;             // seconds from release during the run-up (negative)
    private float pt;               // path time of the delivery
    private float rate = 1f;        // playback rate of the delivery
    private float hold, holdMax;
    private boolean resolved, bounced;
    private Shot shot;
    private Shot pending;
    private float pendingAt;
    private BallPath hit;
    private float ballT;
    private float sinceHit;
    private int ranThisBall;
    private int queued;
    private boolean sentBack;
    private boolean runningNow;
    private boolean boundaryDone;
    private Fielder chaser, holder, collector;
    private float throwT = -1f, throwDur, throwFromX, throwFromY, throwFromZ;
    private int throwEnd;
    private float holdT;
    private float breakIn = -1f;
    private float deadIn = -1f;
    private boolean throwOff;
    private float stumpsHit = -1f;  // seconds since the wicket was broken
    private int stumpsEnd = 1;
    private float ballX, ballY, ballZ;
    private String lastSymbol = "";
    private String headline = "", detail = "", kicker = "";
    private boolean wicketBall;
    private int wicketEnd;
    private Batter dismissed;
    private float deadFor;
    private float stanceFor;
    private float juice;

    private final Fielder[] team = new Fielder[11];
    private final BatState[] bats = {new BatState(), new BatState()};
    private final float[] bias = new float[3];
    private final float[] powerRef = {13f, 13f, 13f};
    /** Each player's natural swing angle; hitting above it means going aerial. */
    private final float[] liftRef = {16f, 16f, 16f};
    private final List<Ev> events = new ArrayList<Ev>();
    private final Random rng;
    private double now, last = -1;

    /** Typical delay between the TV drawing a frame and the player seeing it (ms). */
    private static final float SCREEN_LAG = 70f;

    private static final String[] NAMES = {"ARJUN", "ZAYN", "LEO", "KABIR", "NOAH", "OMAR", "FINN", "RAVI", "THEO", "DEV", "MILO"};
    private static final int[] NUMBERS = {18, 7, 45, 10, 33, 63, 99, 8, 24, 11, 3};
    /** Five bowlers for each side they meet: pace, spin, swing, bounce, death. */
    private static final String[] BOWLERS = {"BLAKE", "SAMI", "JONAH", "TITUS", "MARCO", "OTTO", "IMRAN", "EWAN", "GILES", "TOBY",
            "HUGO", "FARID", "CALEB", "BRUNO", "NIALL", "PERCY", "ANAND", "JASPER", "KOFI", "ROWAN", "DEXTER", "YUSUF", "LUCIAN", "SILAS", "VIKTOR"};
    private static final int[] BOWLER_NO = {27, 12, 41, 5, 93};

    public Match() {
        this(new Random());
    }

    public Match(Random r) {
        rng = r;
        for (int i = 0; i < 11; i++) {
            team[i] = new Fielder(new int[]{27, 1, 14, 22, 9, 31, 56, 77, 4, 88, 19}[i]);
        }
        team[0].bowler = true;
        team[0].pos = "BOWLER";
        team[1].keeper = true;
        team[1].pos = "KEEPER";
        buildOrder();
        arrange();
        prepareBall();
        phase = Phase.LOBBY;
    }

    // =====================================================================
    // Settings and lifecycle
    // =====================================================================
    /** Overs of a quick match. */
    public synchronized void setOvers(int n) {
        if (phase == Phase.LOBBY || phase == Phase.FINISHED) {
            quickOvers = n <= 2 ? 2 : n >= 10 ? 10 : 5;
            preview();
        }
    }

    /** Bowling of a quick match: 0 easy, 1 medium, 2 hard. */
    public synchronized void setDifficulty(int d) {
        if (phase == Phase.LOBBY || phase == Phase.FINISHED) {
            difficulty = Math.max(0, Math.min(2, d));
            preview();
        }
    }

    /** Ground of a quick match, 1 to 12. All of them are open here, whatever levels have been won. */
    public synchronized void setGround(int n) {
        if (phase == Phase.LOBBY || phase == Phase.FINISHED) {
            quickGround = Math.max(1, Math.min(Level.COUNT, n));
            preview();
        }
    }

    /** Time of day of a quick match: Level.DAY, EVENING, DUSK or NIGHT. */
    public synchronized void setLight(int l) {
        if (phase == Phase.LOBBY || phase == Phase.FINISHED) {
            quickLight = Math.max(0, Math.min(Place.LIGHT.length - 1, l));
            preview();
        }
    }

    /** Pitch of a quick match: Level.TRUE, GREEN, DRY or HARD. */
    public synchronized void setPitch(int p) {
        if (phase == Phase.LOBBY || phase == Phase.FINISHED) {
            quickPitch = Math.max(0, Math.min(Place.PITCH.length - 1, p));
            preview();
        }
    }

    /** True to play up through the levels, false for a quick match. */
    public synchronized void setLevels(boolean on) {
        if (phase == Phase.LOBBY || phase == Phase.FINISHED) {
            levels = on;
            preview();
        }
    }

    /** Picks a level that is open. Returns false for one that is not. */
    public synchronized boolean chooseLevel(int number) {
        if (phase != Phase.LOBBY && phase != Phase.FINISHED || !ladder.choose(number)) {
            return false;
        }
        preview();
        return true;
    }

    /** The levels already won, as Ladder.save() wrote them. */
    public synchronized void loadLadder(String saved) {
        ladder.load(saved);
        preview();
    }

    /** In the menu the ground behind it follows the choice; a finished match stays as it was. */
    private void preview() {
        if (phase == Phase.LOBBY) {
            arrange();
            prepareBall();
        }
    }

    private int venue() {
        return place.home.venue;
    }

    /** Sets up the conditions for the chosen match. */
    private void arrange() {
        level = levels ? Level.get(ladder.chosen()) : null;
        overs = level == null ? quickOvers : level.overs;
        skill = level == null ? difficulty : level.skill;
        place = level == null ? new Place(Level.get(quickGround), quickLight, quickPitch) : new Place(level, level.light, level.pitch);
    }

    public synchronized void setAutoRun(boolean on) {
        autoRun = on;
    }

    public synchronized void setAssist(boolean on) {
        assist = on;
    }

    /** Which phones are here. Two bat as partners; the line-up only changes between matches. */
    public synchronized void setRoster(boolean p1, boolean p2) {
        phone[0] = p1;
        phone[1] = p2;
        if (phase == Phase.LOBBY || phase == Phase.FINISHED) {
            players = p1 && p2 ? 2 : 1;
            solo = p2 && !p1 ? 1 : 0;
            if (phase == Phase.LOBBY) {
                buildOrder();
                prepareBall();
            }
        } else if (players == 1 && p1 && p2) {
            // a friend walks out mid-chase: takes the other end and half the batters to come
            players = 2;
            hand(nonStriker, 1 - striker.slot);
            int n = 0;
            for (Batter b : order) {
                if (!b.out && b != striker && b != nonStriker) {
                    hand(b, n++ % 2);
                }
            }
        } else if (players == 1 && (p1 || p2)) {
            takeOver(p1 ? 0 : 1);            // the only phone here bats, wherever it was before
        }
    }

    private void hand(Batter b, int slot) {
        b.slot = slot;
        b.left = leftHanded[slot];
    }

    public synchronized void setLeftHanded(int slot, boolean left) {
        leftHanded[slot] = left;
        if (phase == Phase.LOBBY) {
            buildOrder();
            prepareBall();
        }
    }

    /** A partner's phone has gone: the remaining phone bats for everyone. */
    public synchronized void takeOver(int slot) {
        players = 1;
        solo = slot;
        for (Batter b : order) {
            if (b == striker && (phase == Phase.DELIVERY || phase == Phase.INPLAY || phase == Phase.RUNUP)) {
                b.slot = slot;               // he does not change hands in the middle of a ball
            } else {
                hand(b, slot);
            }
        }
        if (phase == Phase.READY) {
            prepareBall();                   // he may bat the other way round
        }
    }

    private void buildOrder() {
        order.clear();
        for (int i = 0; i < 11; i++) {
            int slot = players == 2 ? i % 2 : solo;
            order.add(new Batter(NAMES[i], NUMBERS[i], slot, leftHanded[slot]));
        }
        striker = order.get(0);
        nonStriker = order.get(1);
    }

    /** Starts a new chase with the current settings. */
    public synchronized void start() {
        if (phase != Phase.LOBBY && phase != Phase.FINISHED) {
            return;
        }
        clear();
        buildOrder();
        arrange();
        if (level != null) {
            maxWickets = level.wickets;
            target = level.target;
        } else {
            maxWickets = overs == 2 ? 3 : overs == 5 ? 5 : 10;
            float rpo = Shot.by(skill, 6.8f, 8.8f, 10.4f) + (overs == 2 ? 1.4f : overs == 10 ? -0.9f : 0f);
            target = Math.round(overs * rpo * PAR[place.pitch] * (0.93f + 0.14f * rng.nextFloat())) + 1;
        }
        prepareBall();
        go(Phase.INTRO);
        headline = "CHASE " + target;
        kicker = level == null ? "THE TARGET" : "LEVEL " + level.number;
        detail = target + " to win from " + overs * 6 + " balls, " + maxWickets + " wickets in hand";
        emit(EV_START, 0, -1);
    }

    /** Plays the match that has just finished again. */
    public synchronized void again() {
        if (phase == Phase.FINISHED && level != null) {
            ladder.choose(level.number);
        }
        start();
    }

    /** After a win: goes on to the next level. */
    public synchronized boolean onward() {
        if (!canGoOn()) {
            return false;
        }
        ladder.choose(level.number + 1);
        start();
        return true;
    }

    /** Whether the result on screen leads to another level. */
    public synchronized boolean canGoOn() {
        return phase == Phase.FINISHED && won && level != null && !level.last();
    }

    private void clear() {
        paused = false;
        runs = wickets = balls = target = 0;
        longest = fours = sixes = dots = runOuts = 0;
        won = tied = opened = false;
        stars[0] = stars[1] = stars[2] = false;
        log.clear();
        gained.clear();
        wagon.clear();
    }

    private void note(String symbol, int got) {
        log.add(symbol);
        gained.add(got);
        lastSymbol = symbol;
    }

    public synchronized void toLobby() {
        clear();
        buildOrder();
        arrange();
        prepareBall();
        go(Phase.LOBBY);
    }

    public synchronized void pause() {
        if (phase != Phase.LOBBY && phase != Phase.FINISHED) {
            paused = true;
        }
    }

    public synchronized void resume() {
        if (!paused) {
            return;
        }
        paused = false;
        last = -1;
        if (phase == Phase.RUNUP || phase == Phase.DELIVERY) {
            prepareBall();       // the interrupted ball is bowled again, not counted
            go(Phase.READY);
        }
    }

    /** Skips the celebration or the over break. */
    public synchronized void next() {
        if (phase == Phase.INTRO && phaseT > 0.8f || phase == Phase.BREAK && phaseT > 0.6f
                || phase == Phase.DEAD && phaseT > 0.7f) {
            phaseT = 99f;
        } else if (phase == Phase.FINISHED && phaseT > 0.7f && resultTime() < 0f) {
            phaseT = PARTY;
        }
    }

    private void go(Phase p) {
        phase = p;
        phaseT = 0f;
    }

    private void emit(int type, float v, int slot) {
        if (events.size() < 64) {
            events.add(new Ev(type, v, slot));
        }
    }

    public synchronized List<Ev> drainEvents() {
        List<Ev> e = new ArrayList<Ev>(events);
        events.clear();
        return e;
    }

    // =====================================================================
    // Setting up a ball
    // =====================================================================
    private int styleForOver(int o) {
        if (level != null) {
            return level.style(o);
        }
        String s = ATTACK[place.pitch][overs == 2 ? 0 : overs == 5 ? 1 : 2];
        return "PTSBD".indexOf(s.charAt(Math.max(0, Math.min(s.length() - 1, o))));
    }

    /** A good score depends on the pitch: fewer where the ball turns, a few more where it comes on to the bat. */
    private static final float[] PAR = {1f, 0.975f, 0.94f, 1.01f};

    /** Who bowls in a quick match of 2, 5 or 10 overs: any captain bowls to the pitch. P pace, T spin, S swing, B bounce, D death. */
    private static final String[][] ATTACK = {
            {"PD", "PTSBD", "PSPTTBTSBD"},             // true
            {"SP", "PSBSD", "PSPSBPSTSD"},             // green: it seams and swings
            {"PT", "PTSTD", "PSTTPTTBTD"},             // dry: it turns
            {"BD", "PBTBD", "PBPSTBPTBD"},             // hard: it flies
    };

    private void prepareBall() {
        int style = styleForOver(balls / 6);
        int ballsLeft = overs * 6 - balls;
        float need = target > 0 ? (target - runs) * 6f / Math.max(1, ballsLeft) : 8f;
        switch (style) {
            case Delivery.SPIN: plan = need > 11f || balls > overs * 4 ? Field.SPIN_DEEP : Field.SPIN; break;
            case Delivery.BOUNCE: plan = Field.SHORT_BALL; break;
            case Delivery.DEATH: plan = Field.DEATH; break;
            case Delivery.SWING: plan = need > 11f ? Field.BALANCED : Field.ATTACK; break;
            default: plan = balls < 6 && skill >= 0.5f ? Field.ATTACK : Field.BALANCED; break;
        }
        int hand = striker.left ? -1 : 1;
        delivery = Delivery.bowl(style, hand, skill, level == null ? 1f : level.pace, place.pitch, rng);
        for (int i = 2; i < 11; i++) {
            Field.Pos p = plan.at[i - 2];
            Fielder f = team[i];
            f.pos = p.name;
            f.homeX = p.x * hand;
            f.homeZ = p.z;
        }
        fieldNote = "";
        protect(hand);
        Fielder k = team[1];
        k.homeX = (plan.keeperUp ? 0.62f : 0.30f) * hand;
        k.homeZ = plan.keeperUp ? Field.STUMPS_Z + 1.35f : Field.STUMPS_Z + 10.8f;
        Fielder b = team[0];
        b.homeX = 0.85f;
        b.homeZ = -9.8f - runUp();
        float vm = Shot.by(skill, 5.9f, 6.5f, 7.1f);
        for (Fielder f : team) {
            f.x = f.homeX;
            f.z = f.homeZ;
            f.speed = 0f;
            f.state = Fielder.IDLE;
            f.clip = null;
            f.vmax = vm;
            f.planT = -1f;
            f.yaw = (float) Math.atan2(f.x, f.z - 6f);
        }
        b.yaw = (float) Math.PI;
        k.yaw = 0f;
        striker.placeAt(1, true);
        nonStriker.placeAt(-1, false);
        relT = 0f;
        pt = 0f;
        rate = 1f;
        hold = 0f;
        resolved = bounced = false;
        shot = null;
        pending = null;
        maybe = null;
        tooEarly = 0f;
        hit = null;
        ballT = 0f;
        sinceHit = 0f;
        ranThisBall = 0;
        queued = 0;
        sentBack = runningNow = boundaryDone = false;
        chaser = holder = collector = null;
        throwT = -1f;
        breakIn = deadIn = -1f;
        throwOff = false;
        stumpsHit = -1f;
        wicketBall = false;
        dismissed = null;
        stanceFor = 0f;
        juice = 0f;
        lastSymbol = "";
        ballInHand();
    }

    /** The captain reacts: a man goes back to where the boundaries have been coming from. */
    private void protect(int hand) {
        int n = wagon.size();
        float bx = 0f, bz = 0f, hot = 0f;
        for (int i = Math.max(0, n - 7); i < n; i++) {
            float[] w = wagon.get(i);
            if (w[3] < 4) {
                continue;
            }
            float same = 0f;
            for (int j = Math.max(0, n - 7); j < n; j++) {
                float[] o = wagon.get(j);
                if (o[3] >= 4 && Math.abs(angle(w[1], w[2]) - angle(o[1], o[2])) < 0.45f) {
                    same += 1f;
                }
            }
            if (same >= hot) {
                hot = same;
                bx = w[1];
                bz = w[2];
            }
        }
        if (hot < Math.max(1, 3 - Math.round(skill))) {                        // sharper captains react sooner
            return;
        }
        double a = angle(bx, bz);
        float gx = (float) Math.sin(a) * 59f, gz = (float) -Math.cos(a) * 59f;
        // already covered? otherwise the least useful man moves
        Fielder pick = null;
        float bestD = 1e9f;
        for (int i = 2; i < 11; i++) {
            Fielder f = team[i];
            float d = dist(f.homeX, f.homeZ, gx, gz);
            if (d < 15f) {
                f.homeX = gx;
                f.homeZ = gz;
                return;
            }
            boolean close = f.pos.endsWith("SLIP") || f.pos.equals("GULLY");
            float cost = d - (close ? 40f : 0f) + (Math.abs(f.homeX) + Math.abs(f.homeZ) > 60f ? 12f : 0f);
            if (cost < bestD) {
                bestD = cost;
                pick = f;
            }
        }
        if (pick != null) {
            pick.homeX = gx;
            pick.homeZ = gz;
            pick.pos = deepName((float) Math.toDegrees(a) * hand);
            fieldNote = pick.pos + " GOES BACK";
        }
    }

    private static float angle(float x, float z) {
        return (float) Math.atan2(x, -z);
    }

    private static String deepName(float deg) {
        float d = Shot.wrap(deg);
        String[] off = {"LONG-OFF", "DEEP EXTRA COVER", "DEEP COVER", "DEEP POINT", "THIRD MAN", "FINE THIRD MAN"};
        String[] leg = {"LONG-ON", "DEEP MIDWICKET", "DEEP MIDWICKET", "DEEP SQUARE LEG", "FINE LEG", "FINE LONG LEG"};
        return (d >= 0f ? off : leg)[Math.min(5, (int) (Math.abs(d) / 30f))];
    }

    private float runUp() {
        return delivery != null && delivery.spin ? 4.2f : 13.5f;
    }

    private float runSpeed() {
        return delivery.spin ? 3.4f : 5.9f;
    }

    /** Length of the bowling clip before release. */
    private float clipLead() {
        return delivery.spin ? 0.95f : 0.92f;
    }

    private void ballInHand() {
        Fielder b = team[0];
        ballX = b.x - 0.25f;
        ballY = 1.0f;
        ballZ = b.z + 0.2f;
    }

    // =====================================================================
    // Input
    // =====================================================================
    /** Live bat orientation from a phone. */
    public synchronized void batPose(int slot, double t, float w, float x, float y, float z, float ax, float ay, float az) {
        bats[slot].set(t, w, x, y, z, ax, ay, az);
    }

    /** A completed swing. slot 0/1 = phones, 2 = the TV remote. */
    public synchronized void swing(int slot, Swing s) {
        if (paused || phase != Phase.DELIVERY || resolved || pending != null) {
            return;
        }
        if (slot < 2 && slot != striker.slot) {
            return;
        }
        double atBat = pt < delivery.tBat ? now + (delivery.tBat - pt) / rate * 1000.0 : now - hold * 1000.0;
        float raw = (float) (s.timeMs - atBat);
        float dt = raw - SCREEN_LAG - bias[slot];
        Shot.Windows w = Shot.Windows.of(skill, assist);
        if (dt < -Math.max(300f, w.poor * 1.6f)) {
            if (!s.lift && s.speed > powerRef[slot] * 0.6f) {
                tooEarly = dt;                          // far too soon: there is still time to swing again
            }
            return;
        }
        if (slot < 2 && dt < -w.good && s.speed < powerRef[slot] * 0.5f) {
            return;                                     // a gentle early movement: also the backlift
        }
        if (s.lift && dt < -w.perfect && maybe != s) {
            maybe = s;                                  // probably the backlift: see if the real one follows
            maybeSlot = slot;
            maybeDt = dt;
            return;
        }
        judge(slot, s, dt, w);
    }

    /** Plays the stroke: decides what the swing did to the ball. */
    private void judge(int slot, Swing s, float dt, Shot.Windows w) {
        maybe = null;
        if (s.speed > 5f) {
            float ref = powerRef[slot];
            ref += (s.speed - ref) * (s.speed > ref ? 0.35f : 0.05f);
            powerRef[slot] = Math.max(9f, Math.min(24f, ref));
        }
        int hand = striker.left ? -1 : 1;
        Shot o = Shot.play(delivery, s, dt, hand, slot == 2 ? 13f : powerRef[slot], liftRef[slot], w, assist, rng);
        if (slot < 2 && s.upright() > 0.4f && Math.abs(s.azimuth()) < 100f) {
            liftRef[slot] = Math.max(6f, Math.min(34f, liftRef[slot] + (s.elevation() - liftRef[slot]) * 0.10f));
        }
        // learn this player's and this TV's delay, so the timing feels fair on any screen
        if (Math.abs(dt) < 170f) {
            bias[slot] = Math.max(-60f, Math.min(170f, bias[slot] + dt * 0.10f));
        }
        if (!o.hit) {
            shot = o;
            resolved = true;
            o.name = dt < -w.good ? "TOO EARLY" : dt > w.good ? "TOO LATE" : "BEATEN";
            emit(EV_BEATEN, dt, striker.slot);
            return;
        }
        if (pt >= delivery.tBat) {
            contact(o);
        } else {
            // early: meet it further in front, closing the last bit of flight quickly
            float z = Delivery.BAT_Z - Math.min(1.1f, (delivery.tBat - pt) * delivery.path.speed(pt) * 0.55f);
            pending = o;
            pendingAt = Math.max(pt + 0.004f, delivery.path.timeAtZ(z));
        }
    }

    /** RUN pressed: set off, or line up another one. */
    public synchronized boolean callRun() {
        if (paused || phase != Phase.INPLAY || boundaryDone || wicketBall || deadIn >= 0f && !runningNow && holder != null && holder.keeper) {
            return false;
        }
        emit(EV_RUN_CALL, 1, -1);
        if (runningNow) {
            if (queued == 0) {
                queued = 1;
                return true;
            }
            return false;
        }
        startRun(sinceHit < 0.4f ? 0.25f : 0.02f);
        return true;
    }

    /** GO BACK pressed: only possible before the batters have crossed. */
    public synchronized boolean sendBack() {
        if (paused || phase != Phase.INPLAY || !runningNow) {
            return false;
        }
        queued = 0;
        if (sentBack) {
            return false;
        }
        boolean crossed = (striker.z - nonStriker.z) * (striker.end - nonStriker.end) > 0f;
        if (crossed) {
            return false;
        }
        sentBack = true;
        emit(EV_RUN_CALL, -1, -1);
        int a = -striker.end, b = -nonStriker.end;
        striker.go(a, 0.22f);
        nonStriker.go(b, 0.22f);
        return true;
    }

    private void startRun(float delay) {
        runningNow = true;
        sentBack = false;
        deadIn = -1f;
        striker.go(-striker.end, delay);
        nonStriker.go(-nonStriker.end, delay * 0.5f);
    }

    // =====================================================================
    // Frame update
    // =====================================================================
    public synchronized void update(double nowMs) {
        now = nowMs;
        if (last < 0) {
            last = nowMs;
        }
        float dt = (float) Math.min(0.05, Math.max(0, (nowMs - last) / 1000.0));
        last = nowMs;
        if (paused) {
            return;
        }
        phaseT += dt;
        if (stumpsHit >= 0f) {
            stumpsHit += dt;
        }
        switch (phase) {
            case LOBBY:
                break;
            case FINISHED:
                for (int i = 0; i < 3; i++) {
                    if (stars[i] && resultTime() >= STAR_AT[i] && resultTime() - dt < STAR_AT[i]) {
                        emit(EV_STAR, i, -1);
                    }
                }
                break;
            case INTRO:
                if (phaseT > (level == null ? 4.2f : 6.5f)) {
                    go(Phase.READY);
                }
                break;
            case READY:
                ready(dt);
                break;
            case RUNUP:
                runup(dt);
                break;
            case DELIVERY:
                deliver(dt);
                break;
            case INPLAY:
                inPlay(dt);
                break;
            case DEAD:
                for (Fielder f : team) {
                    f.tick(dt);
                }
                settleRunners(dt);
                if (hit != null && boundaryDone) {
                    ballT += dt;
                    ballX = hit.x(ballT);
                    ballY = hit.y(ballT);
                    ballZ = hit.z(ballT);
                }
                if (phaseT > deadFor) {
                    afterBall();
                }
                break;
            case BREAK:
                if (phaseT > 3.6f) {
                    prepareBall();
                    go(Phase.READY);
                }
                break;
        }
    }

    private void ready(float dt) {
        ballInHand();
        BatState b = bats[striker.slot];
        boolean live = phone[striker.slot] && now - b.timeMs < 1500;
        stanceFor = !live || b.inStance() ? stanceFor + dt : Math.max(0f, stanceFor - dt * 0.5f);
        if (phaseT > 1.25f && stanceFor > 0.5f || phaseT > 9f) {
            relT = -runUp() / runSpeed() - 0.27f;
            go(Phase.RUNUP);
            emit(EV_RUNUP, delivery.spin ? 0 : 1, -1);
        }
    }

    private void runup(float dt) {
        Fielder b = team[0];
        // ease into the slowed-down delivery over the last strides
        float vis = visibleTime();
        float base = delivery.tBat / vis;
        rate = relT < -0.30f ? 1f : Shot.lerp(1f, base, Shot.ss(-0.30f, 0f, relT));
        float dw = dt * rate;
        float before = relT;
        relT += dw;
        float lead = clipLead();
        if (before < -lead && relT >= -lead) {
            b.play(delivery.spin ? "bowl_spin" : "bowl_fast", relT, delivery.spin ? 0.72f : 1.0f, 1f);
        }
        float back = Math.max(0f, -0.27f - relT) * runSpeed();
        b.z = -9.8f - back;
        b.speed = relT < -0.27f ? runSpeed() : 0f;
        if (b.clip != null) {
            b.clipT = relT;
        }
        for (int i = 1; i < 11; i++) {
            Fielder f = team[i];
            if (f.clip == null && relT > -1.3f && !f.keeper) {
                f.play("ready", relT, 0.55f, 1f);
            }
            f.tick(dw);
        }
        nonStriker.z = -8.45f + 0.9f * Shot.ss(-0.6f, 0.05f, relT);     // backing up
        ballInHand();
        if (relT >= 0f) {
            pt = relT;
            rate = base;
            Shot.Windows w = Shot.Windows.of(skill, assist);
            holdMax = (w.poor + SCREEN_LAG + Math.max(0f, bias[striker.slot]) + 85f) / 1000f;
            go(Phase.DELIVERY);
            emit(EV_RELEASE, delivery.kph, striker.slot);
        }
    }

    /** How long the ball takes to arrive as seen on screen: slowed down so people can react. */
    public synchronized float visibleTime() {
        float t = Shot.by(skill, 1.34f, 1.10f, 0.90f);
        return delivery.spin ? t + 0.24f : t;
    }

    private void deliver(float dt) {
        float r = rate;
        if (pending != null) {
            r = Math.max(rate, (pendingAt - pt) / Math.max(dt, 0.055f - phaseTSincePending));
            phaseTSincePending += dt;
        } else if (!resolved && pt >= delivery.tBat) {
            // the ball hangs in the hitting zone while a late swing can still arrive
            float v = delivery.path.speed(delivery.tBat);
            r = Math.min(rate, 1.25f / (holdMax * v));
            hold += dt;
        }
        float dw = dt * r;
        pt += dw;
        team[0].tick(dt * rate);
        if (team[0].clip == null && team[0].z < -9f) {
            team[0].z = -9.8f + (delivery.spin ? 1.42f : 2.36f);
        }
        for (int i = 1; i < 11; i++) {
            team[i].tick(dt * rate);
        }
        if (!bounced && delivery.bounces && pt >= delivery.path.firstBounce * BallPath.DT) {
            bounced = true;
            emit(EV_BOUNCE, 0, -1);
        }
        BallPath p = delivery.path;
        ballX = p.x(pt);
        ballY = p.y(pt);
        ballZ = p.z(pt);
        if (pending != null && pt >= pendingAt - 1e-4f) {
            Shot s = pending;
            pending = null;
            contact(s);
            return;
        }
        if (!resolved && hold >= holdMax && maybe != null) {
            judge(maybeSlot, maybe, maybeDt, Shot.Windows.of(skill, assist));
            if (phase != Phase.DELIVERY) {
                return;
            }
        }
        if (!resolved && hold >= holdMax) {
            resolved = true;
            BatState b = bats[striker.slot];
            boolean live = phone[striker.slot] && now - b.timeMs < 1500;
            boolean onLine = Math.abs(delivery.stumpX) < 0.30f && delivery.batY < 1.05f;
            if (onLine && (live ? b.canBlock() : false)) {
                contact(Shot.block(delivery, striker.left ? -1 : 1, rng));
                return;
            }
            shot = new Shot();
            if (tooEarly < 0f) {
                shot.name = "TOO EARLY";
                shot.timing = "EARLY";
                shot.timingMs = tooEarly;
                shot.meter = 0f;
            } else {
                shot.left = true;
                shot.name = "LEFT ALONE";
            }
        }
        if (resolved && pt >= delivery.tStumps && delivery.hitsStumps()) {
            stumpsHit = 0f;
            stumpsEnd = 1;
            emit(EV_STUMPS, 0, -1);
            wicket(striker, "BOWLED", shot != null && shot.left ? "Never offered a shot. Timber!"
                    : fooled() ? (delivery.spin ? "It turned through the gate. Timber!" : "It darted back through the gate. Timber!") : "Through the gate. Timber!", 1);
            team[1].play("appeal", 0f, 1.7f, 1f);
            team[0].play("celebrate", 0f, 2.4f, 1f);
            return;
        }
        Fielder k = team[1];
        if (resolved) {
            k.x += (ballX - k.x) * Math.min(1f, dt * 5f);
            if (k.clip == null) {
                k.play("keeper_up", 0f, 0.95f, 1.1f);
            }
            if (ballZ >= k.z - 0.45f) {
                boolean close = Math.abs(delivery.stumpX) < 0.24f && delivery.stumpY < 0.95f;
                holder = k;
                dots++;
                balls++;
                striker.balls++;
                note("0", 0);
                boolean swung = shot != null && !shot.left;
                kicker = delivery.kph + " KM/H";
                headline = swung ? shot.name : "LEFT ALONE";
                detail = !swung ? "Through to the keeper. No run."
                        : shot.timingMs < -20f ? "You swung " + Math.round(-shot.timingMs) + " ms early."
                        : shot.timingMs > 20f ? "You swung " + Math.round(shot.timingMs) + " ms late."
                        : fooled() ? (delivery.spin ? "It turned past the bat. Play with the spin." : "It darted past the bat off the pitch.")
                        : "Good timing, wrong shot for a " + ballName() + " ball.";
                if (close) {
                    emit(EV_NEAR_MISS, 0, -1);
                }
                deadFor = 1.9f;
                go(Phase.DEAD);
            }
        }
    }

    private float phaseTSincePending;
    private Swing maybe;            // an early movement that could be the backlift
    private int maybeSlot;
    private float maybeDt;
    private float tooEarly;         // a full swing long before the ball arrived (ms, negative)
    private String fieldNote = "";

    private String ballName() {
        return delivery.length.toLowerCase(java.util.Locale.US);
    }

    // =====================================================================
    // Bat on ball
    // =====================================================================
    private void contact(Shot s) {
        shot = s;
        resolved = true;
        phaseTSincePending = 0f;
        float y = Math.max(0.12f, ballY);
        float z0 = Math.min(ballZ, 9.4f);
        for (Fielder f : team) {
            boolean close = f.keeper || f.pos.endsWith("SLIP") || f.pos.equals("GULLY");
            f.react = f.bowler ? 0.60f : close ? 0.12f + 0.08f * rng.nextFloat() : 0.32f + 0.16f * rng.nextFloat();
            if (f.bowler) {
                f.clip = null;
                f.z = -9.8f + (delivery.spin ? 1.42f : 2.36f);
            }
        }
        place(s, y, z0);
        float[] v = s.launch();
        hit = BallPath.hit(venue(), ballX, y, z0, v[0], v[1], v[2], s.curl);
        ballT = 0f;
        sinceHit = 0f;
        juice = s.block ? 0f : 0.26f;
        striker.balls++;
        balls++;
        emit(s.block ? EV_BLOCK : s.edge ? EV_EDGE : EV_BAT, s.quality * (0.4f + 0.6f * s.power), striker.slot);
        go(Phase.INPLAY);
        planField();
    }

    /** A well-timed shot threads the gap: tries small changes of angle and keeps the best one. */
    private void place(Shot s, float y, float z0) {
        if (s.block || s.edge || s.quality < 0.62f) {
            return;
        }
        float reach = (assist ? 11f : 7f) * Shot.ss(0.62f, 0.95f, s.quality);
        float base = s.dirDeg, best = base, bestScore = -1e9f;
        for (int i = -2; i <= 2; i++) {
            s.dirDeg = base + reach * i / 2f;
            float[] v = s.launch();
            hit = BallPath.hit(venue(), ballX, y, z0, v[0], v[1], v[2], s.curl);
            float first = 99f, danger = 0f;
            for (Fielder f : team) {
                intercept(f, 0f);
                if (f.planT >= 0f) {
                    first = Math.min(first, f.planT + (f.planDive ? 0.4f : 0f));
                    if (f.planCatch) {
                        danger = Math.max(danger, f.planDive ? 1.5f : 3.5f);
                    }
                }
            }
            float score = Math.min(first, 6f) - danger - Math.abs(i) * 0.25f;
            if (score > bestScore) {
                bestScore = score;
                best = s.dirDeg;
            }
        }
        s.dirDeg = Shot.wrap(best);
    }

    /** Works out who can cut the ball off first, and sends everyone where they are needed. */
    private void planField() {
        chaser = null;
        float best = 1e9f;
        for (Fielder f : team) {
            if (f.state == Fielder.DOWN || f.state == Fielder.PARTY) {
                continue;
            }
            intercept(f, ballT);
            if (f.planT >= 0f) {
                float cost = f.planT + (f.planDive ? 0.35f : 0f);
                if (cost < best) {
                    best = cost;
                    chaser = f;
                }
            }
        }
        boolean goingForFour = chaser == null;
        if (chaser == null) {
            // nobody gets there: the closest man still gives chase
            float rt = hit.ropeAt >= 0 ? hit.ropeAt * BallPath.DT : hit.duration();
            float rx = hit.x(rt), rz = hit.z(rt), bd = 1e9f;
            for (Fielder f : team) {
                if (f.keeper || f.bowler) {
                    continue;
                }
                float d = dist(f.x, f.z, rx, rz);
                if (d < bd) {
                    bd = d;
                    chaser = f;
                }
            }
            chaser.planX = rx * 0.975f;
            chaser.planZ = rz * 0.975f;
        }
        for (Fielder f : team) {
            if (f == chaser) {
                f.state = Fielder.CHASE;
            } else if (f.state != Fielder.DOWN && f.state != Fielder.PARTY) {
                f.state = Fielder.COVER;
                f.tx = f.x;
                f.tz = f.z;
            }
        }
        if (goingForFour) {
            chaser.planT = -1f;
        }
        // someone at each set of stumps, and one man backing up the chaser
        cover(team[1], 1, chaser);
        cover(team[0], -1, chaser);
        Fielder back = null;
        float bd = 1e9f;
        for (int i = 2; i < 11; i++) {
            Fielder f = team[i];
            if (f == chaser || f.state != Fielder.COVER || f.tx != f.x) {
                continue;
            }
            float d = dist(f.x, f.z, chaser.planX, chaser.planZ);
            if (d < bd) {
                bd = d;
                back = f;
            }
        }
        if (back != null && bd < 45f) {
            float l = Math.max(1f, (float) Math.sqrt(chaser.planX * chaser.planX + chaser.planZ * chaser.planZ));
            back.tx = Shot.clamp(chaser.planX * (1f + 7f / l), -62f, 62f);
            back.tz = Shot.clamp(chaser.planZ * (1f + 7f / l), -62f, 62f);
        }
    }

    private void cover(Fielder usual, int end, Fielder busy) {
        Fielder f = usual;
        if (f == busy) {
            float bd = 1e9f;
            for (int i = 2; i < 11; i++) {
                Fielder c = team[i];
                float d = dist(c.x, c.z, 0, end * Field.STUMPS_Z);
                if (c != busy && c.state == Fielder.COVER && d < bd) {
                    bd = d;
                    f = c;
                }
            }
        }
        f.tx = 0.05f;
        f.tz = end * (Field.STUMPS_Z + 0.62f);
    }

    /** The fielder at the stumps, closest first. */
    private Fielder atStumps(int end) {
        Fielder b = null;
        float bd = 1e9f;
        for (Fielder f : team) {
            if (f == holder || f.state == Fielder.DOWN) {
                continue;
            }
            float d = dist(f.x, f.z, 0, end * Field.STUMPS_Z);
            if (d < bd) {
                bd = d;
                b = f;
            }
        }
        return b;
    }

    private static float dist(float ax, float az, float bx, float bz) {
        float dx = ax - bx, dz = az - bz;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    private void intercept(Fielder f, float from) {
        f.planT = -1f;
        f.planDive = false;
        float start = from + f.react;
        float end = hit.ropeAt >= 0 ? hit.ropeAt * BallPath.DT : hit.duration();
        float land = hit.firstBounce < 0 ? 1e9f : hit.firstBounce * BallPath.DT;
        float dT = -1f, dX = 0, dZ = 0, dY = 0;
        for (float t = from + 0.03f; t < end; t += 1f / 40f) {
            if (t < start - 0.12f) {
                continue;                                  // too quick to get a hand to
            }
            float py = hit.y(t);
            if (py > 2.35f) {
                continue;
            }
            float px = hit.x(t), pz = hit.z(t);
            float d = dist(f.x, f.z, px, pz);
            float can = f.covers(t - start);
            if (d - 0.55f <= can) {
                f.planT = t;
                f.planX = px;
                f.planZ = pz;
                f.planY = py;
                f.planCatch = t < land;
                break;
            }
            if (dT < 0f && py < 1.5f && t - from > 0.22f && d - 1.95f <= can) {
                dT = t;
                dX = px;
                dZ = pz;
                dY = py;
            }
        }
        if (f.planT < 0f && hit.ropeAt < 0) {
            float px = hit.x(end), pz = hit.z(end);
            f.planT = Math.max(end, start + f.timeToCover(dist(f.x, f.z, px, pz) - 0.4f));
            f.planX = px;
            f.planZ = pz;
            f.planY = 0f;
            f.planCatch = false;
        }
        if (dT >= 0f && (f.planT < 0f || f.planT - dT > 0.9f || dT < land && f.planT >= land)) {
            f.planT = dT;
            f.planX = dX;
            f.planZ = dZ;
            f.planY = dY;
            f.planDive = true;
            f.planCatch = dT < land;
        }
    }

    // =====================================================================
    // Ball in play: fielding and running
    // =====================================================================
    private void inPlay(float dtReal) {
        float w = 1f;
        if (juice > 0f) {                                 // a beat of slow motion on contact
            juice -= dtReal;
            w = Shot.lerp(1f, 0.16f, Shot.clamp(juice / 0.26f, 0f, 1f));
        }
        float dt = dtReal * w;
        sinceHit += dt;
        for (Fielder f : team) {
            f.tick(dt);
        }
        moveField(dt);
        moveBall(dt);
        if (phase != Phase.INPLAY) {
            return;
        }
        moveRunners(dt);
        if (phase != Phase.INPLAY) {
            return;
        }
        if (breakIn >= 0f) {
            breakIn -= dt;
            if (breakIn < 0f) {
                breakWicket();
                if (phase != Phase.INPLAY) {
                    return;
                }
            }
        }
        if (deadIn >= 0f && !runningNow) {
            deadIn -= dt;
            if (deadIn < 0f) {
                finishRuns();
                return;
            }
        }
        if (sinceHit > 16f && !runningNow) {
            finishRuns();
        }
    }

    private void moveField(float dt) {
        for (Fielder f : team) {
            if (f.state == Fielder.CHASE && holder == null) {
                chase(f, dt);
            } else if (f.state == Fielder.COVER) {
                if (sinceHit > f.react + 0.05f) {
                    if (f.clip != null && f.clip.equals("ready")) {
                        f.clip = null;
                    }
                    if (f.clip == null) {
                        float d = f.moveTo(f.tx, f.tz, f.vmax * 0.85f, dt);
                        if (d < 0.3f) {
                            f.face(ballX, ballZ, dt);
                        }
                    }
                }
            } else if (f.state == Fielder.HAS_BALL && f == holder) {
                withBall(f, dt);
            }
        }
    }

    private void chase(Fielder f, float dt) {
        if (sinceHit < f.react) {
            f.face(ballX, ballZ, dt);
            return;
        }
        if (f.clip != null && f.clip.equals("ready")) {
            f.clip = null;
        }
        if (f.planT < 0f) {
            f.moveTo(f.planX, f.planZ, f.vmax, dt);
            return;
        }
        float rem = f.planT - ballT;
        boolean diving = f.clip != null && f.clip.startsWith("dive");
        if (f.planDive) {
            if (!diving && rem <= 0.42f) {
                float ux = f.planX - f.x, uz = f.planZ - f.z;
                float l = Math.max(0.01f, (float) Math.sqrt(ux * ux + uz * uz));
                ux /= l;
                uz /= l;
                // dive sideways, facing back towards the bat
                float yr = (float) Math.atan2(-uz, ux);
                float fx = -(float) Math.sin(yr), fz = -(float) Math.cos(yr);
                boolean right = fx * -f.x + fz * (8f - f.z) >= 0f;
                f.yaw = right ? yr : (float) Math.atan2(uz, -ux);
                f.play(right ? "dive_r" : "dive_l", -Math.max(0.02f, rem), 1.30f, 1f);
                f.clipShift = right ? 1.52f : -1.52f;
                f.tx = f.planX - ux * 1.85f;
                f.tz = f.planZ - uz * 1.85f;
                f.speed = 0f;
                diving = true;
            }
            if (diving) {
                float k = Math.min(1f, dt / Math.max(dt, rem));
                f.x += (f.tx - f.x) * k;
                f.z += (f.tz - f.z) * k;
            } else {
                f.moveTo(f.planX, f.planZ, f.vmax, dt);
            }
        } else {
            float dx = f.planX - f.x, dz = f.planZ - f.z;
            float d = (float) Math.sqrt(dx * dx + dz * dz);
            if (rem > dt && d > 0.05f) {
                float need = Math.min(f.vmax * 1.08f, d / rem);
                // attack the ball at pace, then steady under it
                float v = Math.min(f.speed + 9f * dt, Math.max(need, Math.min(f.vmax * 0.9f, d / Math.max(0.1f, rem - 0.35f))));
                f.speed = v;
                float s = Math.min(d, v * dt);
                f.x += dx / d * s;
                f.z += dz / d * s;
                if (d > 1.2f) {
                    f.face(f.planX, f.planZ, dt);
                } else {
                    f.face(ballX, ballZ, dt);
                }
            } else {
                f.speed = Math.max(0f, f.speed - 12f * dt);
                f.face(ballX, ballZ, dt);
            }
            if (f.clip == null) {
                if (f.planCatch && rem < 0.55f) {
                    if (f.planY > 1.25f) {
                        f.play("catch_high", -rem, 0.55f, 1f);
                    } else {
                        f.play("catch_low", -Math.min(0.35f, rem), 0.55f, 1f);
                    }
                } else if (!f.planCatch && rem < 0.27f) {
                    f.play("pickup", 0.27f - rem, 0.62f, 1f);
                }
            }
        }
        if (ballT >= f.planT) {
            reached(f);
        }
    }

    /** The ball gets to a fielder: catch, stop, drop or misfield. */
    private void reached(Fielder f) {
        float v = ballT < hit.duration() ? hit.speed(ballT) : 0f;
        if (f.planCatch) {
            float p = Math.min(0.88f, Shot.by(skill, 0.60f, 0.74f, 0.85f));
            float spare = f.covers(f.planT - f.react) - dist(f.homeX, f.homeZ, f.planX, f.planZ);
            p += f.planDive ? -0.34f : Shot.clamp(spare * 0.045f, -0.12f, 0.12f);
            float gap = dist(f.homeX, f.homeZ, 0f, 8.8f);
            if (v > 24f && gap < 34f) {
                p -= 0.22f;
            }
            if (f.keeper) {
                p += 0.05f;
            }
            if (shot.block) {
                p = 0.02f;
            }
            if (rng.nextFloat() < p) {
                holder = f;
                f.state = Fielder.HAS_BALL;
                emit(EV_CATCH, 0, -1);
                caught(f);
                return;
            }
            emit(EV_DROP, 0, -1);
            detail = "Dropped by " + f.pos.toLowerCase(java.util.Locale.US) + "!";
            deflect(f, 0.22f);
            return;
        }
        float ok = Math.min(0.99f, Shot.by(skill, 0.90f, 0.95f, 0.98f)) - (f.planDive ? 0.16f : 0f) - (v > 26f ? 0.10f : 0f);
        if (rng.nextFloat() < ok) {
            holder = f;
            f.state = Fielder.HAS_BALL;
            holdT = 0f;
            f.speed = Math.min(f.speed, 2.5f);
            emit(EV_GATHER, v, -1);
        } else {
            emit(EV_DROP, 1, -1);
            deflect(f, 0.45f);
        }
    }

    private void deflect(Fielder f, float keep) {
        float t2 = Math.min(hit.duration(), ballT + 0.02f);
        float vx = (hit.x(t2) - hit.x(ballT)) / 0.02f, vz = (hit.z(t2) - hit.z(ballT)) / 0.02f;
        double a = (rng.nextFloat() - 0.5) * 1.1;
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        float nx = (vx * c - vz * s) * keep, nz = (vx * s + vz * c) * keep;
        float px = hit.x(ballT), pz = hit.z(ballT), py = Math.max(0.05f, hit.y(ballT) * 0.7f);
        hit = BallPath.hit(venue(), px, py, pz, nx, 0.8f, nz, 0f);
        ballT = 0f;
        for (Fielder o : team) {
            o.react = o == f ? (f.planDive ? 1.1f : 0.7f) : 0.12f;
        }
        boolean wasDive = f.planDive;
        float shift = f.clipShift;
        planField();
        if (wasDive && f.clip != null) {
            f.clipShift = shift;
        }
        sinceHit = Math.max(sinceHit, 0.6f);
        f.react = 0f;
    }

    /** What the man with the ball does: throw to the end in danger, or lob it back. */
    private void withBall(Fielder f, float dt) {
        holdT += dt;
        if (f.clip == null) {
            f.speed = Math.max(0f, f.speed - 10f * dt);
        }
        if (throwT >= 0f || breakIn >= 0f) {
            return;
        }
        if (f.state == Fielder.HAS_BALL && !throwOff) {
            int end = chooseEnd(f);
            float d = dist(f.x, f.z, 0f, end * Field.STUMPS_Z);
            boolean danger = threatened(end) != null;
            if (d < 4.5f) {
                // close enough to do it himself
                if (danger) {
                    f.clip = f.clip != null && f.clip.equals("wicket_break") ? f.clip : null;
                    float left = f.moveTo(0.05f, end * (Field.STUMPS_Z + 0.45f), f.vmax, dt);
                    if (left < 0.5f && breakIn < 0f) {
                        throwEnd = end;
                        breakIn = 0.12f;
                        f.play("wicket_break", -0.12f, 0.55f, 1f);
                    }
                } else if (deadIn < 0f) {
                    deadIn = autoRun ? 0.35f : 0.8f;
                }
                return;
            }
            float wait = f.planDive ? 0.95f : 0.34f;
            if (!runningNow && deadIn < 0f && holdT > 0.1f) {
                deadIn = autoRun ? 0.9f : 1.5f;           // the batters have settled for what they have
            }
            if (holdT > wait) {
                throwOff = true;
                throwEnd = end;
                f.yaw = (float) Math.atan2(-(0f - f.x), -(end * Field.STUMPS_Z - f.z));
                f.play("throw", -0.46f, 0.42f, 1.3f);
                f.clipShift = 0f;
            }
            return;
        }
        if (throwOff && throwT < 0f) {
            f.speed = 0f;
            f.yaw = (float) Math.atan2(f.x, f.z - throwEnd * Field.STUMPS_Z);
            if (f.clip == null || f.clipT >= 0f) {
                throwT = 0f;
                throwFromX = f.x;
                throwFromY = 1.95f;
                throwFromZ = f.z;
                float d = dist(f.x, f.z, 0f, throwEnd * Field.STUMPS_Z);
                throwDur = d / Shot.by(skill, 26f, 28.5f, 31f) + 0.08f;
                emit(EV_THROW, d, -1);
                f.state = Fielder.THROWING;
                collector = atStumps(throwEnd);
                holder = null;
                chaser = null;
            }
        }
    }

    /** The end where a throw has the better chance of a run-out. */
    private int chooseEnd(Fielder f) {
        int best = 1;
        float bm = -1e9f;
        for (int e = -1; e <= 1; e += 2) {
            Batter b = threatened(e);
            float d = dist(f.x, f.z, 0f, e * Field.STUMPS_Z);
            float m = b == null ? -50f - d * 0.1f + (e > 0 ? 1f : 0f) : b.eta() - (d / 28f + 0.6f);
            if (m > bm) {
                bm = m;
                best = e;
            }
        }
        return best;
    }

    /** The batter who would be out if the wicket at this end were broken now, or null. */
    private Batter threatened(int end) {
        if (!runningNow) {
            return null;
        }
        Batter a = striker, b = nonStriker;
        Batter near = Math.abs(a.z - end * Field.CREASE_Z) < Math.abs(b.z - end * Field.CREASE_Z) ? a : b;
        // once they have crossed, each belongs to the end he is running to
        Batter owner = a.end == end ? a : b;
        Batter who = owner.running && !owner.grounded ? owner : near;
        return Math.abs(who.z) < Field.CREASE_Z - Batter.REACH && !who.grounded ? who : null;
    }

    private void moveBall(float dt) {
        if (throwT >= 0f) {
            throwT += dt;
            float q = Math.min(1f, throwT / throwDur);
            float ez = throwEnd * Field.STUMPS_Z;
            ballX = Shot.lerp(throwFromX, 0f, q);
            ballZ = Shot.lerp(throwFromZ, ez, q);
            float arc = Math.min(6.5f, 0.125f * 9.81f * throwDur * throwDur * 1.05f);
            ballY = Shot.lerp(throwFromY, 0.72f, q) + arc * 4f * q * (1f - q);
            if (collector != null) {
                float d = collector.moveTo(0.05f, throwEnd * (Field.STUMPS_Z + 0.62f), collector.vmax, dt);
                if (d < 0.8f) {
                    collector.face(ballX, ballZ, dt);
                }
                if (throwDur - throwT < 0.40f && collector.clip == null && d < 3f) {
                    collector.play("wicket_break", -(throwDur - throwT) - 0.05f, 0.55f, 1f);
                }
            }
            if (q >= 1f) {
                throwT = -1f;
                arrived();
            }
            return;
        }
        if (holder != null) {
            ballX = holder.x;
            ballZ = holder.z;
            ballY = 1.0f;
            return;
        }
        ballT += dt;
        ballX = hit.x(ballT);
        ballY = hit.y(ballT);
        ballZ = hit.z(ballT);
        if (!boundaryDone && hit.ropeAt >= 0 && ballT >= hit.ropeAt * BallPath.DT) {
            boundary(hit.overTheRope);
        }
    }

    /** The throw reaches the stumps. */
    private void arrived() {
        boolean danger = threatened(throwEnd) != null;
        Fielder c = collector;
        float d = c == null ? 9f : dist(c.x, c.z, 0f, throwEnd * Field.STUMPS_Z);
        if (danger) {
            float direct = Shot.by(skill, 0.16f, 0.24f, 0.34f);
            if (rng.nextFloat() < direct) {
                breakIn = 0f;                              // direct hit
            } else {
                breakIn = 0.16f + Math.min(1.5f, Math.max(0f, d - 0.8f) / 5f) + 0.10f * rng.nextFloat();
            }
        }
        holder = c;
        if (c != null) {
            c.state = Fielder.HAS_BALL;
        }
        holdT = 0f;
        throwOff = false;
        if (!danger) {
            // a last look for a cheeky single, then the ball is dead
            deadIn = 0.30f;
        }
    }

    private void breakWicket() {
        breakIn = -1f;
        Batter b = threatened(throwEnd);
        stumpsHit = 0f;
        stumpsEnd = throwEnd;
        emit(EV_STUMPS, 1, -1);
        if (b != null) {
            runOuts++;
            scoreRan();
            String by = String.format(java.util.Locale.US, "%.1f", Math.max(0.1f, b.toSafety()));
            wicket(b, "RUN OUT", b.name + " was " + by + " m short.", throwEnd);
        } else {
            emit(EV_NEAR_MISS, 1, -1);
            deadIn = 0.5f;
        }
    }

    private void moveRunners(float dt) {
        if (!runningNow) {
            if (autoRun && deadIn < 0f && sinceHit > 0.30f) {
                considerRun();
            }
            if (!runningNow) {
                return;
            }
        }
        boolean more = queued > 0;
        striker.update(dt, more);
        nonStriker.update(dt, more);
        if (!striker.grounded || !nonStriker.grounded) {
            return;
        }
        // both safely home
        if (!sentBack) {
            ranThisBall++;
            emit(EV_RUN, ranThisBall, -1);
            if (runs + ranThisBall >= target) {
                finishRuns();
                return;
            }
        }
        sentBack = false;
        if (queued > 0 && ranThisBall < 5) {
            queued = 0;
            startRun(0.28f);
        } else {
            runningNow = false;
            queued = 0;
            if (autoRun) {
                considerRun();
            }
            if (!runningNow && holder != null && (holder.keeper || holder.bowler || dist(holder.x, holder.z, 0, throwEnd * Field.STUMPS_Z) < 3f)) {
                deadIn = 0.30f;
            }
        }
    }

    /**
     * Seconds to spare if the batters set off for one more run now; below zero someone would
     * be short against a good throw. Large when nobody can stop the ball.
     */
    public synchronized float runMargin() {
        if (hit == null || phase != Phase.INPLAY) {
            return -9f;
        }
        float free = 99f;
        for (int e = -1; e <= 1; e += 2) {
            float t;
            if (throwT >= 0f) {
                t = e == throwEnd ? throwDur - throwT + 0.2f : throwDur - throwT + 1.6f;
            } else {
                Fielder f = holder != null ? holder : chaser;
                if (f == null || holder == null && f.planT < 0f) {
                    return 9f;
                }
                float px = holder != null ? f.x : f.planX, pz = holder != null ? f.z : f.planZ;
                float wait = holder != null ? Math.max(0f, 0.7f - holdT) : f.planT - ballT + (f.planDive ? 1.35f : 0.72f);
                t = wait + dist(px, pz, 0f, e * Field.STUMPS_Z) / 28f + 0.25f;
            }
            free = Math.min(free, t);
        }
        float need = runningNow ? Math.max(striker.eta(), nonStriker.eta()) + 3.45f : 3.30f + (ranThisBall == 0 ? 0.15f : 0.25f);
        return free - need;
    }

    /** True when the shot is in the air and a fielder is under it. */
    public synchronized boolean catchOn() {
        return phase == Phase.INPLAY && holder == null && throwT < 0f && chaser != null && chaser.planCatch && ballT < chaser.planT;
    }

    /** Auto run: the batters judge a run themselves and only take the safe ones. */
    private void considerRun() {
        if (ranThisBall >= 3 || boundaryDone || hit == null || catchOn()) {
            return;
        }
        if (chaser != null && holder == null && throwT < 0f && chaser.planT < 0f) {
            return;                                        // running away for four
        }
        if (runMargin() > 0.30f) {
            startRun(ranThisBall == 0 ? 0.12f : 0.24f);
        }
    }

    private void settleRunners(float dt) {
        striker.update(dt, true);
        nonStriker.update(dt, true);
    }

    // =====================================================================
    // Outcomes
    // =====================================================================
    private void scoreRan() {
        if (ranThisBall > 0) {
            runs += ranThisBall;
            striker.runs += ranThisBall;
        }
    }

    /** True when it was the movement off the pitch that spoiled the stroke. */
    private boolean fooled() {
        return shot != null && shot.fooled > 0.5f;
    }

    private void finishRuns() {
        scoreRan();
        int n = ranThisBall;
        note(String.valueOf(n), n);
        if (n == 0) {
            dots++;
        }
        addWagon(n);
        kicker = shot.timing.isEmpty() ? "" : shot.timing + (shot.block || shot.edge ? "" : " TIMING");
        String[] w = {"NO RUN", "ONE RUN", "TWO RUNS", "THREE RUNS", "FOUR RUNS", "FIVE RUNS"};
        headline = w[Math.min(5, n)];
        String who = chaser != null ? chaser.pos.toLowerCase(java.util.Locale.US) : "";
        detail = title(shot.name) + (n < 2 && fooled() && !shot.edge ? delivery.spin ? ", hit against the spin." : ", off a ball that darted about."
                : n == 0 && !who.isEmpty() && !shot.block ? ", straight to " + who + "." : ".");
        deadFor = n == 0 ? 1.7f : 1.9f;
        go(Phase.DEAD);
    }

    private void boundary(boolean six) {
        boundaryDone = true;
        int n = six ? 6 : 4;
        n = Math.max(n, ranThisBall);
        runs += n;
        striker.runs += n;
        if (six) {
            sixes++;
            striker.sixes++;
        } else {
            fours++;
            striker.fours++;
        }
        note(String.valueOf(n), n);
        ranThisBall = 0;
        queued = 0;
        runningNow = false;
        striker.end = 1;                 // a boundary sends the batters back to where they began
        nonStriker.end = -1;
        int m = carry();
        if (six) {
            longest = Math.max(longest, m);
        }
        addWagon(n);
        kicker = shot.edge ? "OFF THE EDGE" : shot.timing + " TIMING";
        headline = six ? "SIX" : "FOUR";
        detail = title(shot.name) + (six ? ", " + m + " m into the crowd." : shot.edge ? " runs away to the rope." : " races to the rope.");
        emit(six ? EV_SIX : EV_FOUR, m, striker.slot);
        for (Fielder f : team) {
            if (f == chaser) {
                f.play("despair", 0f, 2.1f, 1f);
                f.speed = 0f;
            }
        }
        deadFor = six ? 3.9f : 3.2f;
        go(Phase.DEAD);
    }

    /** How far a six would have carried on flat ground. */
    private int carry() {
        float[] v = shot.launch();
        float x = 0, y = 0.8f, z = 0, vx = v[0], vy = v[1], vz = v[2];
        for (int i = 0; i < 1500 && y > 0f; i++) {
            float s = (float) Math.sqrt(vx * vx + vy * vy + vz * vz) * BallPath.DRAG * BallPath.DT;
            vx -= vx * s;
            vy -= vy * s + 9.81f * BallPath.DT;
            vz -= vz * s;
            x += vx * BallPath.DT;
            y += vy * BallPath.DT;
            z += vz * BallPath.DT;
        }
        return Math.round((float) Math.sqrt(x * x + z * z));
    }

    private void caught(Fielder f) {
        String at = f.keeper ? "behind" : "at " + title(f.pos).toLowerCase(java.util.Locale.US);
        addWagon(0);
        runningNow = false;
        String why = shot.timingMs < -45f ? "A little early on the " + title(shot.name).toLowerCase(java.util.Locale.US) + "."
                : shot.timingMs > 45f ? "A little late on it." : fooled() ? (delivery.spin ? "Hit against the spin." : "It darted off the pitch.")
                : shot.edge ? "Found the edge." : "Picked out the fielder.";
        wicket(striker, "CAUGHT", "Caught " + at + ". " + why, 1);
        for (Fielder o : team) {
            if (o != f && !(o.clip != null && o.clip.startsWith("dive"))) {
                o.play("celebrate", -0.3f * rng.nextFloat(), 2.4f, 1f);
            }
        }
    }

    private void wicket(Batter b, String how, String text, int end) {
        wickets++;
        b.out = true;
        b.howOut = how;
        dismissed = b;
        wicketBall = true;
        wicketEnd = end;
        if ("BOWLED".equals(how)) {
            balls++;
            striker.balls++;
        }
        note("W", "RUN OUT".equals(how) ? ranThisBall : 0);
        kicker = b.name + "  " + b.runs + " (" + b.balls + ")";
        headline = how;
        detail = text;
        runningNow = false;
        emit(EV_WICKET, "RUN OUT".equals(how) ? 2 : "CAUGHT".equals(how) ? 1 : 0, b.slot);
        deadFor = 4.0f;
        go(Phase.DEAD);
    }

    private void addWagon(int n) {
        if (hit != null) {
            float t = hit.ropeAt >= 0 ? hit.ropeAt * BallPath.DT : Math.min(ballT, hit.duration());
            wagon.add(new float[]{shot.dirDeg, hit.x(t), hit.z(t), n});
        }
    }

    private void afterBall() {
        // who is where for the next ball
        Batter a = striker, b = nonStriker;
        if (wicketBall && dismissed != null) {
            Batter in = nextBatter(dismissed.slot);
            int at = "RUN OUT".equals(dismissed.howOut) ? wicketEnd : 1;
            Batter stay = dismissed == a ? b : a;
            if (in != null) {
                in.end = at;
                stay.end = -at;
                a = in;
                b = stay;
            }
        }
        if (runs >= target) {
            won = true;
        } else if (wickets >= maxWickets || balls >= overs * 6 || a.out || b.out) {
            tied = runs == target - 1;
        } else {
            boolean over = balls > 0 && balls % 6 == 0;
            Batter onStrike = a.end == 1 ? a : b;
            Batter other = onStrike == a ? b : a;
            striker = over ? other : onStrike;
            nonStriker = over ? onStrike : other;
            if (over) {
                int o = balls / 6;
                int got = overRuns(o - 1);
                kicker = "END OF OVER " + o;
                headline = need();
                detail = got + (got == 1 ? " run" : " runs") + " off the over. " + bowlerName(o) + " to bowl " + Delivery.STYLE[styleForOver(o)].toLowerCase(java.util.Locale.US) + " next.";
                emit(EV_OVER, o, -1);
                go(Phase.BREAK);
            } else {
                prepareBall();
                go(Phase.READY);
            }
            return;
        }
        int left = overs * 6 - balls, wl = maxWickets - wickets;
        kicker = won ? "CHASE COMPLETE" : tied ? "SCORES LEVEL" : "CHASE OVER";
        headline = won ? "YOU WIN" : tied ? "IT'S A TIE" : target - 1 - runs <= 8 ? "SO CLOSE" : "NOT THIS TIME";
        if (level != null) {
            int got = 0;
            for (int i = 0; i < 3 && won; i++) {
                stars[i] = level.goal(i).met(this);
                got += stars[i] ? 1 : 0;
            }
            if (won) {
                opened = ladder.won(level.number, got);
                ladder.choose(Math.min(Level.COUNT, level.number + 1));      // the menu waits at the next one
                kicker = "LEVEL " + level.number + " COMPLETE";
                headline = level.last() ? "CHAMPIONS" : "YOU WIN";
            } else {
                kicker = "LEVEL " + level.number;
            }
        }
        detail = won ? "Won by " + wl + (wl == 1 ? " wicket" : " wickets") + " with " + left + (left == 1 ? " ball" : " balls") + " to spare."
                : tied ? "One more run would have done it." : "Short by " + (target - 1 - runs) + (target - 1 - runs == 1 ? " run." : " runs.");
        emit(won ? EV_WIN : EV_LOSE, 0, -1);
        go(Phase.FINISHED);
    }

    private Batter nextBatter(int slot) {
        Batter any = null;
        for (Batter b : order) {
            if (b.out || b == striker || b == nonStriker) {
                continue;
            }
            if (b.slot == slot) {
                return b;
            }
            if (any == null) {
                any = b;
            }
        }
        return any;
    }

    private String need() {
        int n = Math.max(0, target - runs), left = overs * 6 - balls;
        return n + " NEEDED FROM " + left;
    }

    static String title(String s) {
        return s.isEmpty() ? s : s.substring(0, 1) + s.substring(1).toLowerCase(java.util.Locale.US);
    }

    // =====================================================================
    // Read-outs for the scene, the screens and the phones
    // =====================================================================
    public synchronized Phase phase() {
        return phase;
    }

    public synchronized float phaseTime() {
        return phaseT;
    }

    /** Seconds the result page has been up; negative while a win is being celebrated, or before the end. */
    public synchronized float resultTime() {
        return phase == Phase.FINISHED ? phaseT - (won ? PARTY : 0f) : -9f;
    }

    public synchronized boolean isPaused() {
        return paused;
    }

    /** Overs in this match, or in the one chosen in the menu. */
    public synchronized int overs() {
        return overs;
    }

    public synchronized int quickOvers() {
        return quickOvers;
    }

    /** Where and when this match is played, or the one chosen in the menu. */
    public synchronized Place place() {
        return place;
    }

    /** The conditions chosen for quick matches. */
    public synchronized int quickGround() {
        return quickGround;
    }

    public synchronized int quickLight() {
        return quickLight;
    }

    public synchronized int quickPitch() {
        return quickPitch;
    }

    /** The bowling chosen for quick matches. */
    public synchronized int difficulty() {
        return difficulty;
    }

    /** How good the other side is: 0 easy, 1 medium, 2 hard, and anything around and between. */
    public synchronized float skill() {
        return skill;
    }

    public synchronized boolean levels() {
        return levels;
    }

    /** The level being played or chosen, or null for a quick match. */
    public synchronized Level level() {
        return level;
    }

    public synchronized Ladder ladder() {
        return ladder;
    }

    /** Whether this win earned a star: 0 for winning, 1 and 2 for the other goals. */
    public synchronized boolean star(int i) {
        return stars[i];
    }

    public synchronized int starsWon() {
        return (stars[0] ? 1 : 0) + (stars[1] ? 1 : 0) + (stars[2] ? 1 : 0);
    }

    /** True when this win opened a level for the first time. */
    public synchronized boolean openedNew() {
        return opened;
    }

    public synchronized boolean autoRun() {
        return autoRun;
    }

    public synchronized boolean assist() {
        return assist;
    }

    public synchronized int players() {
        return players;
    }

    public synchronized boolean leftHanded(int slot) {
        return leftHanded[slot];
    }

    public synchronized boolean hasPhone(int slot) {
        return phone[slot];
    }

    /** True while this player's phone is actively moving the bat; otherwise the TV remote may bat. */
    public synchronized boolean batLive(int slot) {
        return phone[slot] && now - bats[slot].timeMs < 3000;
    }

    public synchronized int target() {
        return target;
    }

    public synchronized int runs() {
        return runs;
    }

    /** Score including runs already completed on the ball in play. */
    public synchronized int liveRuns() {
        return phase == Phase.INPLAY ? runs + ranThisBall : runs;
    }

    public synchronized int wickets() {
        return wickets;
    }

    public synchronized int maxWickets() {
        return maxWickets;
    }

    public synchronized int balls() {
        return balls;
    }

    public synchronized int ballsLeft() {
        return overs * 6 - balls;
    }

    public synchronized int needed() {
        return Math.max(0, target - liveRuns());
    }

    public synchronized Batter striker() {
        return striker;
    }

    public synchronized Batter nonStriker() {
        return nonStriker;
    }

    public synchronized Batter dismissed() {
        return dismissed;
    }

    public synchronized List<Batter> battingOrder() {
        return new ArrayList<Batter>(order);
    }

    public synchronized Delivery delivery() {
        return delivery;
    }

    public synchronized Shot shot() {
        return shot;
    }

    public synchronized Fielder[] team() {
        return team;
    }

    public synchronized Fielder holder() {
        return holder;
    }

    public synchronized Fielder chaser() {
        return chaser;
    }

    public synchronized BatState bat(int slot) {
        return bats[slot];
    }

    public synchronized String fieldName() {
        return plan.name;
    }

    /** What the captain just changed, e.g. "LONG-ON GOES BACK", or empty. */
    public synchronized String fieldNote() {
        return fieldNote;
    }

    public synchronized String bowlerName(int over) {
        return BOWLERS[(place.home.number - 1) % 5 * 5 + styleForOver(over)];
    }

    /** The kind of bowling in an over: PACE, SPIN ... */
    public synchronized String styleOf(int over) {
        return Delivery.STYLE[styleForOver(over)];
    }

    public synchronized int bowlerNumber() {
        return BOWLER_NO[styleForOver(balls / 6)];
    }

    public synchronized String styleName() {
        return Delivery.STYLE[styleForOver(Math.min(overs - 1, phase == Phase.DEAD ? Math.max(0, balls - 1) / 6 : balls / 6))];
    }

    public synchronized float ballX() {
        return ballX;
    }

    public synchronized float ballY() {
        return ballY;
    }

    public synchronized float ballZ() {
        return ballZ;
    }

    /** True while the ball should be drawn on its own rather than in someone's hand. */
    public synchronized boolean ballFree() {
        return phase == Phase.DELIVERY || phase == Phase.INPLAY && holder == null || phase == Phase.DEAD && holder == null;
    }

    public synchronized boolean ballBounced() {
        return bounced;
    }

    /** Path of the current hit, or null before contact. */
    public synchronized BallPath hitPath() {
        return hit;
    }

    public synchronized float hitTime() {
        return ballT;
    }

    public synchronized float sinceHit() {
        return sinceHit;
    }

    public synchronized boolean throwInAir() {
        return throwT >= 0f;
    }

    public synchronized int throwEnd() {
        return throwEnd;
    }

    /** Seconds from release: negative in the run-up, then the delivery's own clock. */
    public synchronized float releaseClock() {
        return phase == Phase.RUNUP ? relT : phase == Phase.DELIVERY ? pt : phase.ordinal() > Phase.DELIVERY.ordinal() ? 9f : -9f;
    }

    /** 0 at release, 1 when the ball reaches the bat, a little over 1 while it can still be hit. */
    public synchronized float approach() {
        return phase == Phase.DELIVERY ? pt / delivery.tBat : phase == Phase.RUNUP || phase == Phase.READY ? 0f : 2f;
    }

    public synchronized boolean canStillHit() {
        return phase == Phase.DELIVERY && !resolved;
    }

    public synchronized boolean running() {
        return phase == Phase.INPLAY && runningNow;
    }

    public synchronized boolean goingBack() {
        return sentBack;
    }

    public synchronized boolean runQueued() {
        return queued > 0;
    }

    /** Whether pressing RUN would do something right now. */
    public synchronized boolean canRun() {
        return !paused && phase == Phase.INPLAY && !boundaryDone && !wicketBall && queued == 0
                && !(hit != null && hit.ropeAt >= 0 && hit.overTheRope);
    }

    public synchronized boolean canGoBack() {
        return !paused && phase == Phase.INPLAY && runningNow && !sentBack
                && (striker.z - nonStriker.z) * (striker.end - nonStriker.end) <= 0f;
    }

    public synchronized int ranThisBall() {
        return ranThisBall;
    }

    /** Seconds since the stumps at stumpsEnd() were hit, or -1. */
    public synchronized float stumpsBroken() {
        return stumpsHit;
    }

    public synchronized int stumpsEnd() {
        return stumpsEnd;
    }

    public synchronized String headline() {
        return headline;
    }

    public synchronized String detail() {
        return detail;
    }

    public synchronized String kicker() {
        return kicker;
    }

    public synchronized String lastSymbol() {
        return lastSymbol;
    }

    public synchronized boolean won() {
        return won;
    }

    public synchronized boolean tied() {
        return tied;
    }

    public synchronized int fours() {
        return fours;
    }

    public synchronized int sixes() {
        return sixes;
    }

    public synchronized int longest() {
        return longest;
    }

    public synchronized int runOuts() {
        return runOuts;
    }

    public synchronized List<float[]> wagon() {
        return new ArrayList<float[]>(wagon);
    }

    public synchronized List<String> log() {
        return new ArrayList<String>(log);
    }

    public synchronized int overRuns(int over) {
        int s = 0;
        for (int i = over * 6; i < Math.min(gained.size(), over * 6 + 6); i++) {
            s += gained.get(i);
        }
        return s;
    }

    /** Wickets that fell in an over. */
    public synchronized int overWickets(int over) {
        int s = 0;
        for (int i = over * 6; i < Math.min(log.size(), over * 6 + 6); i++) {
            s += log.get(i).equals("W") ? 1 : 0;
        }
        return s;
    }

    /** Overs that have had at least one ball. */
    public synchronized int oversBowled() {
        return (log.size() + 5) / 6;
    }

    /** Symbols of the balls bowled so far in the current over. */
    public synchronized List<String> thisOver() {
        int from = log.size() - 1;
        from = from < 0 ? 0 : from / 6 * 6;
        if (log.size() % 6 == 0 && phase != Phase.DEAD && phase != Phase.BREAK && phase != Phase.FINISHED) {
            from = log.size();
        }
        return new ArrayList<String>(log.subList(Math.min(from, log.size()), log.size()));
    }

    public synchronized String oversText() {
        return balls / 6 + "." + balls % 6;
    }

    /** Runs needed per over from here. */
    public synchronized float requiredRate() {
        return ballsLeft() <= 0 ? 0f : needed() * 6f / ballsLeft();
    }

    public synchronized boolean waitingForStance() {
        return phase == Phase.READY && phone[striker.slot] && phaseT > 1.6f && stanceFor < 0.4f;
    }

    public synchronized float timingBias(int slot) {
        return bias[slot];
    }
}
