package com.example.boundary.game;

/**
 * One swing of the bat, as measured on the phone (or synthesised for the TV remote).
 * Directions are in the batter's world frame: +x right, +y up, -z towards the bowler.
 */
public final class Swing {
    /** Moment of peak bat speed, on the TV's clock (ms). */
    public double timeMs;
    /** Peak angular speed of the bat (rad/s). */
    public float speed;
    /** Which way the toe of the bat was travelling at that moment (unit vector). */
    public float vx, vy, vz = -1f;
    /** Which way the bat was pointing, handle to toe (unit vector). */
    public float dx, dy = -1f, dz;
    /** Began from the stance and not towards the bowler: possibly just the backlift. */
    public boolean lift;
    /** True when it came from the TV remote: the stroke is chosen to suit the ball. */
    public boolean remote;

    /** Horizontal direction of the swing: 0 straight back past the bowler, + to the right. */
    public float azimuth() {
        return (float) Math.toDegrees(Math.atan2(vx, -vz));
    }

    /** Upward angle of the swing in degrees. */
    public float elevation() {
        return (float) Math.toDegrees(Math.atan2(vy, Math.sqrt(vx * vx + vz * vz)));
    }

    /** 1 = bat hanging straight down, 0 = horizontal (cross-bat), below 0 = toe up. */
    public float upright() {
        return -dy;
    }

    public static Swing of(double timeMs, float speed, float azDeg, float elDeg, float upright) {
        Swing s = new Swing();
        s.timeMs = timeMs;
        s.speed = speed;
        double a = Math.toRadians(azDeg), e = Math.toRadians(elDeg);
        s.vx = (float) (Math.sin(a) * Math.cos(e));
        s.vy = (float) Math.sin(e);
        s.vz = (float) (-Math.cos(a) * Math.cos(e));
        s.dy = -upright;
        float h = (float) Math.sqrt(Math.max(0f, 1f - upright * upright));
        // a flat bat leads the swing by a quarter turn
        double lead = Math.toRadians(azDeg > 0 ? azDeg - 90 : azDeg + 90);
        s.dx = (float) Math.sin(lead) * h;
        s.dz = (float) -Math.cos(lead) * h;
        return s;
    }
}
