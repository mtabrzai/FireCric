package com.example.boundary.game;

/** Where and when a match is played: one of the grounds, the time of day and the state of the pitch. */
public final class Place {

    public static final String[] LIGHT = {"DAY", "EVENING", "DUSK", "NIGHT"};
    public static final String[] PITCH = {"TRUE", "GREEN", "DRY", "HARD"};
    /** What each pitch does, in plain words. */
    public static final String[] PLAYS = {"Even bounce, fair to bat and ball.", "Fast bowling that darts about.",
            "Lots of spin, and it turns much more.", "Quicker, and the ball bounces higher."};

    /** The ground, named after the level that is played there; its side is the one to beat. */
    public final Level home;
    public final int light, pitch;

    public Place(Level home, int light, int pitch) {
        this.home = home;
        this.light = Math.max(0, Math.min(LIGHT.length - 1, light));
        this.pitch = Math.max(0, Math.min(PITCH.length - 1, pitch));
    }

    /** One number for each combination. */
    public int key() {
        return home.number * 16 + light * 4 + pitch;
    }

    /** True once the floodlights are on. */
    public boolean floodlit() {
        return light >= Level.DUSK;
    }
}
