package com.example.boundary.game;

/** One of the eleven in the field, with just enough state to drive the animation. */
public final class Fielder {
    static final int IDLE = 0, CHASE = 1, COVER = 2, HAS_BALL = 3, THROWING = 4, DOWN = 5, PARTY = 6;

    public String pos = "";
    public final int number;
    public boolean keeper, bowler;
    public float homeX, homeZ;
    public float x, z, yaw, speed;
    int state = IDLE;
    float tx, tz;
    /** Seconds before he reacts to the shot. */
    float react;
    float vmax = 6.9f;

    /** Named animation clip, or null while standing or running (chosen from speed). */
    public String clip;
    public float clipT;
    float clipEnd, clipRate = 1f;
    /** Sideways travel built into a dive clip, applied to the position when it ends. */
    float clipShift;

    // planned interception (path time), or < 0
    float planT = -1f, planX, planZ, planY;
    boolean planDive, planCatch;

    Fielder(int number) {
        this.number = number;
    }

    void play(String c, float from, float to, float rate) {
        clip = c;
        clipT = from;
        clipEnd = to;
        clipRate = rate;
        clipShift = 0f;
    }

    void face(float px, float pz, float dt) {
        float want = (float) Math.atan2(-(px - x), -(pz - z));
        float d = want - yaw;
        while (d > Math.PI) {
            d -= 2 * Math.PI;
        }
        while (d < -Math.PI) {
            d += 2 * Math.PI;
        }
        yaw += d * Math.min(1f, dt * 11f);
    }

    /** Runs towards the target; returns the distance left. */
    float moveTo(float gx, float gz, float maxV, float dt) {
        float dx = gx - x, dz = gz - z;
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        if (d < 0.06f) {
            speed = Math.max(0f, speed - 14f * dt);
            return d;
        }
        float brake = (float) Math.sqrt(2f * 8f * d) + 0.3f;
        speed = Math.min(Math.min(maxV, brake), speed + 7f * dt);
        float s = Math.min(d, speed * dt);
        x += dx / d * s;
        z += dz / d * s;
        face(gx, gz, dt);
        return d - s;
    }

    void tick(float dt) {
        if (clip != null) {
            clipT += dt * clipRate;
            if (clipT >= clipEnd) {
                if (clipShift != 0f) {
                    x += (float) Math.cos(yaw) * clipShift;
                    z -= (float) Math.sin(yaw) * clipShift;
                    clipShift = 0f;
                }
                clip = null;
            }
        }
    }

    /** Distance he can cover in t seconds from a standing start. */
    float covers(float t) {
        if (t <= 0f) {
            return 0f;
        }
        float a = 7f, tu = vmax / a;
        return t < tu ? 0.5f * a * t * t : vmax * (t - 0.5f * tu);
    }

    float timeToCover(float d) {
        float a = 7f, tu = vmax / a, du = 0.5f * a * tu * tu;
        return d <= 0f ? 0f : d < du ? (float) Math.sqrt(2 * d / a) : tu + (d - du) / vmax;
    }
}
