package com.example.boundary.game;

/** A batter: score, controlling phone, and position while running between the wickets. */
public final class Batter {
    public final String name;
    public final int number;
    /** Which phone controls this batter (0 or 1). */
    public int slot;
    public boolean left;
    public int runs, balls, fours, sixes;
    public boolean out;
    public String howOut = "";

    /** The end this batter belongs to: +1 striker's end, -1 bowler's end. */
    public int end;
    public float x, z, v;
    public boolean running;
    float turn;             // seconds before setting off
    boolean grounded = true;
    public float yaw;

    Batter(String name, int number, int slot, boolean left) {
        this.name = name;
        this.number = number;
        this.slot = slot;
        this.left = left;
    }

    /** Bat reaches out ahead of the runner. */
    static final float REACH = 1.15f;

    void placeAt(int e, boolean onStrike) {
        end = e;
        v = 0f;
        running = false;
        grounded = true;
        turn = 0f;
        if (onStrike) {
            x = left ? 0.42f : -0.42f;
            z = 8.95f;
            yaw = 0f;
        } else {
            x = -1.55f;
            z = e * (Field.CREASE_Z - 0.35f);
            yaw = e < 0 ? (float) Math.PI : 0f;
        }
    }

    void go(int to, float delay) {
        end = to;
        running = true;
        grounded = false;
        turn = delay;
        v = 0f;
    }

    void update(float dt, boolean stopAtCrease) {
        if (!running) {
            return;
        }
        // run just outside the pitch, one batter each side
        float lane = x < 0f ? -1.45f : 1.45f;
        x += (lane - x) * Math.min(1f, dt * 2.2f);
        yaw = end < 0 ? 0f : (float) Math.PI;
        if (turn > 0f) {
            turn -= dt;
            return;
        }
        float goal = end * (Field.CREASE_Z + (stopAtCrease ? 0.1f : 0.9f));
        float left = (goal - z) * end;
        float vmax = 6.7f;
        float brake = (float) Math.sqrt(2f * 7f * Math.max(0f, left)) + 0.6f;
        v = Math.min(Math.min(vmax, brake), v + 6.2f * dt);
        z += end * v * dt;
        if (z * end >= Field.CREASE_Z - REACH) {
            grounded = true;
        }
        if (left <= 0.06f) {
            running = false;
            v = 0f;
        }
    }

    /** Metres still to run before the bat is grounded behind the crease. */
    float toSafety() {
        return Math.max(0f, Field.CREASE_Z - REACH - z * end);
    }

    /** Seconds to make good the current run. */
    float eta() {
        float d = toSafety();
        if (d <= 0f) {
            return 0f;
        }
        float a = 6.2f, vm = 6.7f;
        float tUp = Math.max(0f, (vm - v) / a);
        float dUp = v * tUp + 0.5f * a * tUp * tUp;
        if (d <= dUp) {
            return Math.max(0f, turn) + (float) ((-v + Math.sqrt(v * v + 2 * a * d)) / a);
        }
        return Math.max(0f, turn) + tUp + (d - dUp) / vm;
    }
}
