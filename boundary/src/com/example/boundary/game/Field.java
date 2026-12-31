package com.example.boundary.game;

/** The ground: dimensions in metres, and the named fielding positions. */
public final class Field {

    public static final float ROPE = 66f;
    public static final float BOARDS = 70f;
    public static final float BOARD_H = 0.95f;
    public static final float STAND_IN = 74f;       // first row of seats
    public static final float STUMPS_Z = 10.06f;    // both ends, 22 yards apart
    public static final float CREASE_Z = 8.84f;     // popping crease
    public static final float STUMP_H = 0.711f;
    public static final float STUMP_HALF = 0.114f;

    /** Height of the terrace (or 0 on the grass) for balls hit into the crowd. */
    public static float standHeight(int venue, float x, float z) {
        float r = (float) Math.sqrt(x * x + z * z);
        if (r < STAND_IN || venue == Level.VILLAGE) {
            return 0f;
        }
        if (venue == Level.TOWN) {                       // two low stands square of the wicket, open grass elsewhere
            float a = (float) Math.abs(Math.atan2(x, -z));
            return Math.abs(a - 1.32f) < 0.52f && r < 87f ? 1.3f + (r - STAND_IN) * 0.55f : 0f;
        }
        return Math.min(26f, 1.4f + (r - STAND_IN) * 0.52f);
    }

    /** One fielding position for a right-hander; x mirrors for a left-hander. */
    static final class Pos {
        final String name;
        final float x, z;

        Pos(String name, float x, float z) {
            this.name = name;
            this.x = x;
            this.z = z;
        }
    }

    private static Pos p(String n, float x, float z) {
        return new Pos(n, x, z);
    }

    static final Pos SLIP1 = p("FIRST SLIP", 2.3f, 21.2f);
    static final Pos SLIP2 = p("SECOND SLIP", 4.1f, 20.6f);
    static final Pos SLIP_SPIN = p("SLIP", 1.9f, 13.3f);
    static final Pos GULLY = p("GULLY", 10.5f, 17.0f);
    static final Pos THIRD_MAN = p("THIRD MAN", 34f, 50f);
    static final Pos SHORT_THIRD = p("SHORT THIRD", 15f, 26f);
    static final Pos BACK_POINT = p("BACKWARD POINT", 25f, 14.5f);
    static final Pos POINT = p("POINT", 27f, 7f);
    static final Pos COVER = p("COVER", 25f, -5f);
    static final Pos EXTRA = p("EXTRA COVER", 20f, -14f);
    static final Pos MID_OFF = p("MID-OFF", 9.5f, -23f);
    static final Pos MID_ON = p("MID-ON", -9.5f, -23f);
    static final Pos MIDWICKET = p("MIDWICKET", -24f, -6f);
    static final Pos SQUARE_LEG = p("SQUARE LEG", -26f, 8f);
    static final Pos SHORT_FINE = p("SHORT FINE LEG", -17f, 24f);
    static final Pos LONG_OFF = p("LONG-OFF", 21f, -57f);
    static final Pos LONG_ON = p("LONG-ON", -21f, -57f);
    static final Pos DEEP_COVER = p("DEEP COVER", 54f, -28f);
    static final Pos DEEP_POINT = p("DEEP POINT", 60f, 9f);
    static final Pos DEEP_MID = p("DEEP MIDWICKET", -51f, -33f);
    static final Pos DEEP_SQUARE = p("DEEP SQUARE LEG", -60f, 11f);
    static final Pos FINE_LEG = p("FINE LEG", -30f, 53f);

    /** Field settings: nine fielders each; bowler and keeper are added by the match. */
    public static final class Plan {
        public final String name;
        final Pos[] at;
        final boolean keeperUp;

        Plan(String name, boolean keeperUp, Pos... at) {
            this.name = name;
            this.keeperUp = keeperUp;
            this.at = at;
        }
    }

    static final Plan ATTACK = new Plan("ATTACKING FIELD", false,
            SLIP1, SLIP2, BACK_POINT, COVER, MID_OFF, MID_ON, MIDWICKET, FINE_LEG, DEEP_SQUARE);
    static final Plan BALANCED = new Plan("BALANCED FIELD", false,
            SLIP1, POINT, EXTRA, MID_OFF, MID_ON, MIDWICKET, DEEP_SQUARE, THIRD_MAN, FINE_LEG);
    static final Plan SPIN = new Plan("SPIN FIELD", true,
            SLIP_SPIN, POINT, EXTRA, MID_OFF, MIDWICKET, SQUARE_LEG, LONG_ON, DEEP_MID, DEEP_COVER);
    static final Plan SPIN_DEEP = new Plan("SPREAD FIELD", true,
            SHORT_THIRD, POINT, COVER, LONG_OFF, LONG_ON, MIDWICKET, DEEP_MID, DEEP_SQUARE, DEEP_COVER);
    static final Plan SHORT_BALL = new Plan("SHORT-BALL TRAP", false,
            SLIP1, BACK_POINT, COVER, MID_OFF, MID_ON, SQUARE_LEG, DEEP_MID, DEEP_SQUARE, FINE_LEG);
    static final Plan DEATH = new Plan("BOUNDARY RIDERS", false,
            SHORT_THIRD, BACK_POINT, EXTRA, LONG_OFF, LONG_ON, MIDWICKET, DEEP_MID, DEEP_COVER, SHORT_FINE);

    private Field() {
    }
}
