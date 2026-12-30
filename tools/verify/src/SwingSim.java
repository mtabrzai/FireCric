import java.util.Random;

/**
 * A simulated person: moves a bat through a stance, backlift, swing and follow-through, and
 * reports what a phone's sensors would read. World axes as in the game (-z towards the TV).
 */
public class SwingSim {
    /** How this person bats: when the backlift starts (ms before impact), how long it takes, how long the swing lasts (s). */
    double liftAt = 900, liftFor = 520, wid = 0.115;
    /** Unknown to the phone: which way the TV lies in the sensor world, and how the phone sits in the hand. */
    final double heading, roll;
    final Random r;
    double drift;                       // slow heading error of the game rotation vector (rad)
    double compass = 0.7;               // where the phone's compass thinks north is
    /** How differently he stands each time (rad): nobody holds the bat the same way twice. */
    double sloppy;
    private double lean, wasLean;

    // current plan: rotation of the bat about a fixed axis through the impact point
    double impact = -1;                 // ms
    double[] d0 = {0, -1, 0}, v0 = {0, 0, -1}, f0 = {0, 0, -1};
    double speed = 14;
    private static final double[] STANCE = quat(new double[]{0.05, -0.985, 0.12}, new double[]{0, -0.12, -0.99});

    SwingSim(long seed) {
        r = new Random(seed);
        heading = r.nextDouble() * 2 * Math.PI;
        roll = (r.nextDouble() - 0.5) * 2.4;
    }

    /** Plans a swing: direction and lift in degrees, bat upright (1) or flat (0), rad/s at impact. */
    void plan(double atMs, double azDeg, double elDeg, boolean cross, double radPerSec) {
        double a = Math.toRadians(azDeg), e = Math.toRadians(elDeg);
        double[] h = {Math.sin(a), 0, -Math.cos(a)};
        impact = atMs;
        speed = radPerSec;
        wasLean = lean;
        lean = r.nextGaussian() * sloppy;
        v0 = new double[]{h[0] * Math.cos(e), Math.sin(e), h[2] * Math.cos(e)};
        if (Math.abs(azDeg) > 150) {                 // scoop: toe out in front, flicked up and over
            d0 = unit(new double[]{0, 0.10, -1});
            v0 = unit(new double[]{Math.sin(a) * 1.0, 1, 0.15});
            double k = dot(d0, v0);
            v0 = unit(new double[]{v0[0] - d0[0] * k, v0[1] - d0[1] * k, v0[2] - d0[2] * k});
        } else if (cross) {
            double side = azDeg > 0 ? -1 : 1;
            d0 = unit(new double[]{-h[2] * side, 0, h[0] * side});           // toe ahead, across the swing
            if (d0[2] > 0) {
                d0 = new double[]{-d0[0], 0, -d0[2]};
            }
            d0 = unit(new double[]{d0[0], -0.18, d0[2]});
            double k = dot(d0, v0);
            v0 = unit(new double[]{v0[0] - d0[0] * k, v0[1] - d0[1] * k, v0[2] - d0[2] * k});
        } else {
            d0 = new double[]{h[0] * Math.sin(e), -Math.cos(e), h[2] * Math.sin(e)};
        }
        f0 = v0;
    }

    /** Angle past impact (rad) at time t: smooth bell of angular speed peaking at impact. */
    private double phi(double t) {
        double s = (t - impact) / 1000;
        return speed * wid * Math.sqrt(Math.PI) / 2 * erf(s / wid);
    }

    /** True orientation of the bat (w,x,y,z) at time t. */
    double[] bat(double t) {
        double side = impact >= 0 && t < impact + 440 ? wasLean : lean;
        double[] still = mul(mul(rot(new double[]{0, 1, 0}, side), STANCE), small(0.010 * Math.sin(t / 310), 0.012 * Math.sin(t / 470 + 1), 0.008 * Math.sin(t / 390 + 2)));
        if (impact < 0 || t < impact - liftAt || t > impact + 1100) {
            return still;
        }
        double[] axis = cross(d0, v0);
        double[] q0 = quat(d0, f0);
        double A = phi(impact - 330), B = phi(impact + 420);
        if (t < impact - 330) {                                      // up into the backlift
            return slerp(still, mul(rot(axis, A), q0), ease((t - (impact - liftAt)) / liftFor));
        }
        if (t > impact + 420) {                                      // back to the stance
            return slerp(mul(rot(axis, B), q0), still, ease((t - impact - 460) / 620));
        }
        return mul(rot(axis, phi(t)), q0);
    }

    // ------------------------------------------------------------- what the sensors say
    /** Phone orientation in the sensor world for a bat orientation: world mapping, grip, axes. */
    private double[] device(double[] bat, double extraYaw) {
        // game world -> sensor world: x right, y up, z back  ->  heading rotated, z up
        double[] m = mul(rot(new double[]{0, 0, 1}, heading + extraYaw), rot(new double[]{1, 0, 0}, Math.PI / 2));
        // bat -> phone: toe is +Y of the phone, face is +Z, then rolled in the hand
        double[] g = mul(rot(new double[]{1, 0, 0}, Math.PI), rot(new double[]{0, 1, 0}, roll));
        return mul(mul(m, bat), g);
    }

    double[] gameRotation(double t) {
        double[] q = device(bat(t), drift);
        return mul(q, small(n(0.004), n(0.004), n(0.004)));
    }

    double[] magRotation(double t) {
        return mul(device(bat(t), compass), small(n(0.03), n(0.03), n(0.03)));
    }

    /** Pointing the phone like a remote control at the TV. */
    double[] aiming() {
        double[] flat = quat(new double[]{0.04, 0.05, -1}, new double[]{0, 1, 0.05});
        return device(flat, drift);
    }

    double[] gyro(double t) {
        double h = 2;
        double[] a = device(bat(t - h), 0), b = device(bat(t + h), 0);
        double[] d = mul(conj(a), b);
        double s = (d[0] < 0 ? -2 : 2) / (2 * h / 1000);
        return new double[]{d[1] * s + n(0.03) + 0.01, d[2] * s + n(0.03), d[3] * s + n(0.03) - 0.008};
    }

    private double n(double s) {
        return r.nextGaussian() * s;
    }

    // ------------------------------------------------------------- maths
    static double[] quat(double[] toe, double[] face) {
        double[] y = unit(new double[]{-toe[0], -toe[1], -toe[2]});
        double[] z = {-face[0], -face[1], -face[2]};
        double k = dot(z, y);
        z = unit(new double[]{z[0] - y[0] * k, z[1] - y[1] * k, z[2] - y[2] * k});
        double[] x = cross(y, z);
        double t = x[0] + y[1] + z[2];
        if (t > 0) {
            double s = Math.sqrt(t + 1) * 2;
            return new double[]{s / 4, (y[2] - z[1]) / s, (z[0] - x[2]) / s, (x[1] - y[0]) / s};
        }
        if (x[0] > y[1] && x[0] > z[2]) {
            double s = Math.sqrt(1 + x[0] - y[1] - z[2]) * 2;
            return new double[]{(y[2] - z[1]) / s, s / 4, (y[0] + x[1]) / s, (z[0] + x[2]) / s};
        }
        if (y[1] > z[2]) {
            double s = Math.sqrt(1 + y[1] - x[0] - z[2]) * 2;
            return new double[]{(z[0] - x[2]) / s, (y[0] + x[1]) / s, s / 4, (z[1] + y[2]) / s};
        }
        double s = Math.sqrt(1 + z[2] - x[0] - y[1]) * 2;
        return new double[]{(x[1] - y[0]) / s, (z[0] + x[2]) / s, (z[1] + y[2]) / s, s / 4};
    }

    static double[] mul(double[] a, double[] b) {
        return new double[]{a[0] * b[0] - a[1] * b[1] - a[2] * b[2] - a[3] * b[3], a[0] * b[1] + a[1] * b[0] + a[2] * b[3] - a[3] * b[2],
                a[0] * b[2] - a[1] * b[3] + a[2] * b[0] + a[3] * b[1], a[0] * b[3] + a[1] * b[2] - a[2] * b[1] + a[3] * b[0]};
    }

    static double[] conj(double[] q) {
        return new double[]{q[0], -q[1], -q[2], -q[3]};
    }

    static double[] rot(double[] ax, double a) {
        double[] u = unit(ax);
        double s = Math.sin(a / 2);
        return new double[]{Math.cos(a / 2), u[0] * s, u[1] * s, u[2] * s};
    }

    static double[] small(double x, double y, double z) {
        double l = Math.sqrt(1 + (x * x + y * y + z * z) / 4);
        return new double[]{1 / l, x / 2 / l, y / 2 / l, z / 2 / l};
    }

    static double[] slerp(double[] a, double[] b, double t) {
        double d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
        double s = d < 0 ? -1 : 1;
        d = Math.min(1, Math.abs(d));
        double th = Math.acos(d);
        double x = th < 1e-4 ? 1 - t : Math.sin((1 - t) * th) / Math.sin(th), y = th < 1e-4 ? t : Math.sin(t * th) / Math.sin(th);
        double[] o = new double[4];
        for (int i = 0; i < 4; i++) {
            o[i] = a[i] * x + b[i] * y * s;
        }
        return o;
    }

    static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double[] unit(double[] a) {
        double l = Math.sqrt(dot(a, a));
        return new double[]{a[0] / l, a[1] / l, a[2] / l};
    }

    static double ease(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private static double erf(double x) {
        double t = 1 / (1 + 0.3275911 * Math.abs(x));
        double y = 1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * Math.exp(-x * x);
        return x < 0 ? -y : y;
    }
}
