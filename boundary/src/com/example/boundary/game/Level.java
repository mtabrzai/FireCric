package com.example.boundary.game;

/**
 * One step on the way from the village green to the grand final: a ground, a side to beat and
 * a target. Winning opens the next one.
 */
public final class Level {

    /** Grounds. */
    public static final int VILLAGE = 0, TOWN = 1, CITY = 2, ARENA = 3;
    /** Time of day. */
    public static final int DAY = 0, EVENING = 1, DUSK = 2, NIGHT = 3;
    /** Pitches: plays true, seams about, turns more, bounces higher. */
    public static final int TRUE = 0, GREEN = 1, DRY = 2, HARD = 3;
    public static final String[] PITCH = {"TRUE PITCH", "GREEN PITCH", "DRY PITCH", "HARD PITCH"};

    public final int number;
    public final String ground, rival, lesson;
    public final int venue, light, pitch;
    public final int overs, wickets, target;
    /** 0 = a quick match on EASY, 1 = MEDIUM, 2 = HARD; levels fall in between. */
    public final float skill;
    /** How quick the bowlers are, against a full-time fast bowler. */
    public final float pace;
    private final int[] attack;
    private final Goal[] goals;

    private Level(int number, String ground, String rival, int venue, int light, int pitch, float skill, float pace,
                  int wickets, int target, int[] attack, Goal second, Goal third, String lesson) {
        this.number = number;
        this.ground = ground;
        this.rival = rival;
        this.venue = venue;
        this.light = light;
        this.pitch = pitch;
        this.skill = skill;
        this.pace = pace;
        this.overs = attack.length;
        this.wickets = wickets;
        this.target = target;
        this.attack = attack;
        this.goals = new Goal[]{new Goal(Goal.WIN, 0), second, third};
        this.lesson = lesson;
    }

    private static final int P = Delivery.PACE, T = Delivery.SPIN, S = Delivery.SWING, B = Delivery.BOUNCE, D = Delivery.DEATH;

    private static int[] by(int... styles) {
        return styles;
    }

    private static Goal lose(int n) {
        return new Goal(Goal.WICKETS, n);
    }

    private static Goal spare(int n) {
        return new Goal(Goal.BALLS, n);
    }

    private static Goal fours(int n) {
        return new Goal(Goal.FOURS, n);
    }

    private static Goal sixes(int n) {
        return new Goal(Goal.SIXES, n);
    }

    private static Goal quarters(int n) {
        return new Goal(Goal.QUARTERS, n);
    }

    private static final Level[] ALL = {
            new Level(1, "VILLAGE GREEN", "BAKERS", VILLAGE, DAY, TRUE, -0.30f, 0.76f, 3, 10, by(P, P), lose(1), fours(1),
                    "Gentle and straight. Swing as the ball reaches you."),
            new Level(2, "MILL MEADOW", "MILLERS", VILLAGE, DAY, TRUE, -0.10f, 0.80f, 3, 12, by(P, T), lose(1), spare(2),
                    "New: spin. It is slower and turns after it lands. Wait for it."),
            new Level(3, "ORCHARD END", "FARMHANDS", VILLAGE, EVENING, TRUE, 0.10f, 0.84f, 3, 13, by(P, S), sixes(1), quarters(3),
                    "New: swing. The ball curves in the air. Follow it late."),
            new Level(4, "STATION ROAD", "ENGINEMEN", TOWN, DAY, TRUE, 0.30f, 0.87f, 3, 22, by(P, T, B), lose(1), fours(3),
                    "New: short balls. They rise to your chest. Swing across the line."),
            new Level(5, "HARBOUR GROUND", "DOCKERS", TOWN, EVENING, TRUE, 0.42f, 0.90f, 3, 23, by(S, T, D), spare(2), sixes(2),
                    "New: yorkers. They land at your feet. Bring the bat down straight."),
            new Level(6, "CLOCK TOWER", "TRADERS", TOWN, DUSK, TRUE, 0.65f, 0.93f, 3, 25, by(P, B, D), lose(1), quarters(4),
                    "Sharper fielders. Look for the gaps on the field map."),
            new Level(7, "BRIDGE STADIUM", "FERRYMEN", CITY, EVENING, DRY, 0.85f, 0.95f, 4, 32, by(S, T, T, D), lose(2), spare(2),
                    "A dry pitch. Spin turns much more, so hit with the turn."),
            new Level(8, "OLD FORT", "SENTINELS", CITY, DUSK, GREEN, 1.10f, 0.97f, 4, 37, by(P, S, S, B), sixes(2), lose(1),
                    "A green pitch. The ball darts about after it lands."),
            new Level(9, "CITY STADIUM", "COMETS", CITY, NIGHT, HARD, 1.25f, 1.00f, 4, 39, by(P, B, B, D), quarters(4), spare(2),
                    "A hard pitch. Faster, and it bounces higher."),
            new Level(10, "CROWN ARENA", "NIGHT OWLS", ARENA, DUSK, TRUE, 1.45f, 1.01f, 5, 45, by(P, T, S, B, D), lose(2), sixes(3),
                    "All five kinds of bowling, an over of each."),
            new Level(11, "THE FURNACE", "IRONCLADS", ARENA, NIGHT, DRY, 1.65f, 1.02f, 5, 46, by(S, B, T, P, D), quarters(4), spare(2),
                    "Under the lights, on a dry pitch. Score before the spinner comes on."),
            new Level(12, "GRAND FINAL", "UNBEATEN", ARENA, NIGHT, HARD, 1.85f, 1.04f, 5, 48, by(P, S, T, B, D), lose(2), sixes(4),
                    "Nobody has beaten them yet."),
    };

    public static final int COUNT = ALL.length;

    /** Level 1 to COUNT; anything else gives the nearest. */
    public static Level get(int number) {
        return ALL[Math.max(1, Math.min(COUNT, number)) - 1];
    }

    public int style(int over) {
        return attack[Math.max(0, Math.min(attack.length - 1, over))];
    }

    /** Three goals, one star each; the first is to win. */
    public Goal goal(int i) {
        return goals[i];
    }

    public int balls() {
        return overs * 6;
    }

    public boolean last() {
        return number == COUNT;
    }
}
