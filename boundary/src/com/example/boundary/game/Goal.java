package com.example.boundary.game;

import java.util.List;

/** Something to do in a level that earns a star. The first star is always for winning. */
public final class Goal {

    public static final int WIN = 0, WICKETS = 1, BALLS = 2, FOURS = 3, SIXES = 4, QUARTERS = 5;

    public final int kind, n;

    Goal(int kind, int n) {
        this.kind = kind;
        this.n = n;
    }

    /** The goal in plain words. */
    public String text() {
        switch (kind) {
            case WICKETS: return n == 0 ? "Do not lose a wicket" : "Lose no more than " + n + (n == 1 ? " wicket" : " wickets");
            case BALLS: return "Win with " + n + (n == 1 ? " ball" : " balls") + " to spare";
            case FOURS: return n == 1 ? "Hit a four" : "Hit " + n + " fours";
            case SIXES: return n == 1 ? "Hit a six" : "Hit " + n + " sixes";
            case QUARTERS: return n == 4 ? "Score in all 4 quarters of the ground" : "Score in " + n + " quarters of the ground";
            default: return "Win the match";
        }
    }

    /** The same in fewer words, where there is little room. */
    public String brief() {
        return kind == QUARTERS ? n == 4 ? "Score in all 4 quarters" : "Score in " + n + " quarters" : text();
    }

    /** Whether it is done as things stand. The stars only count once the match is won. */
    public boolean met(Match m) {
        switch (kind) {
            case WICKETS: return m.wickets() <= n;
            case BALLS: return m.ballsLeft() >= n;
            case FOURS: return m.fours() >= n;
            case SIXES: return m.sixes() >= n;
            case QUARTERS: return quarters(m.wagon()) >= n;
            default: return m.won();
        }
    }

    /** How it is going, for the screens between overs. */
    public String progress(Match m) {
        switch (kind) {
            case WICKETS: return m.wickets() + " lost";
            case BALLS: return m.ballsLeft() + (m.ballsLeft() == 1 ? " ball left" : " balls left");
            case FOURS: return m.fours() + " of " + n;
            case SIXES: return m.sixes() + " of " + n;
            case QUARTERS: return quarters(m.wagon()) + " of " + n;
            default: return m.needed() + " to get";
        }
    }

    /** In how many quarters runs have been scored: off or leg side, in front of or behind the bat. */
    static int quarters(List<float[]> wagon) {
        int seen = 0;
        for (float[] w : wagon) {
            if (w[3] > 0f) {
                seen |= 1 << ((w[0] >= 0f ? 1 : 0) + (Math.abs(w[0]) >= 90f ? 2 : 0));
            }
        }
        return Integer.bitCount(seen);
    }
}
