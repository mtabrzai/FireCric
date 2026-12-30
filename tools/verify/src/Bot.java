import com.example.boundary.game.Batter;
import com.example.boundary.game.Delivery;
import com.example.boundary.game.Match;
import com.example.boundary.game.Swing;

import java.util.Random;

/** A pretend player: swings with human-like timing errors at a stroke he picks. */
public class Bot {
    final Match m;
    final Random r;
    /** Standard deviation of the swing timing (ms), and how often he picks a sensible stroke. */
    final double sigma, sense;
    final boolean manualRun;
    final float bold;            // 0 = only sure runs, 1 = reckless
    double swingAt = -1;
    /** Told just before each swing so a renderer can animate it: azimuth, lift, cross-bat. */
    interface Eye {
        void swing(float az, float el, boolean cross);
    }

    Eye eye;
    private boolean shown;
    Swing planned;
    boolean decided;
    public double fixedAz = Double.NaN;
    public double fixedEl = Double.NaN;
    public double fixedPower = Double.NaN;

    Bot(Match m, long seed, double sigma, double sense, boolean manualRun, float bold) {
        this.m = m;
        r = new Random(seed);
        this.sigma = sigma;
        this.sense = sense;
        this.manualRun = manualRun;
        this.bold = bold;
    }

    void tick(double now) {
        Match.Phase p = m.phase();
        if (p == Match.Phase.READY) {
            decided = false;
            swingAt = -1;
        }
        Batter s = m.striker();
        if (p == Match.Phase.DELIVERY && !decided) {
            decided = true;
            Delivery d = m.delivery();
            float vis = m.difficulty() == 0 ? 1.34f : m.difficulty() == 1 ? 1.10f : 0.90f;
            if (d.spin) {
                vis += 0.24f;
            }
            swingAt = now + vis * 1000 + 70 + r.nextGaussian() * sigma;
            planned = pick(d, s.left ? -1 : 1);
            shown = false;
        }
        if (eye != null && planned != null && !shown && swingAt > 0 && now >= swingAt - 190) {
            shown = true;
            eye.swing(planned.azimuth(), planned.elevation(), planned.upright() < 0.52f);
        }
        if (planned != null && swingAt > 0 && now >= swingAt + 45) {   // 45 ms of sensing and Wi-Fi
            planned.timeMs = swingAt;
            m.swing(s.slot, planned);
            swingAt = -1;
        }
        // judges a run like a person would: roughly right, sometimes greedy
        if (manualRun && p == Match.Phase.INPLAY && m.canRun() && !m.catchOn() && r.nextFloat() < 0.10f) {
            if (m.runMargin() + r.nextGaussian() * 0.45f > 0.35f - bold * 1.1f) {
                m.callRun();
            }
        }
    }

    Swing pick(Delivery d, int hand) {
        float x = d.batX * hand, h = d.batY;
        float az, el, up;
        float power = (float) (Double.isNaN(fixedPower) ? 6 + 9 * r.nextFloat() : fixedPower);
        if (r.nextFloat() < sense) {
            if (h > 0.95f) {
                boolean cut = x > 0.22f;
                az = cut ? 85 + 30 * r.nextFloat() : -(70 + 40 * r.nextFloat());
                up = 0.15f;
            } else if (d.spin && r.nextFloat() < 0.4f && x < 0.2f) {
                az = -(70 + 40 * r.nextFloat());
                up = 0.2f;
            } else {
                az = x > 0.15f ? 20 + 45 * r.nextFloat() : x < -0.08f ? -(30 + 50 * r.nextFloat()) : -20 + 40 * r.nextFloat();
                up = 0.9f;
            }
        } else {
            az = -180 + 360 * r.nextFloat();
            up = r.nextFloat();
        }
        el = r.nextFloat() < 0.4f ? 18 + 22 * r.nextFloat() : -5 + 12 * r.nextFloat();
        if (!Double.isNaN(fixedAz)) {
            az = (float) fixedAz;
            up = Math.abs(az) > 70 ? 0.2f : 0.9f;
        }
        if (!Double.isNaN(fixedEl)) {
            el = (float) fixedEl;
        }
        return Swing.of(0, power, az * hand, el, up);
    }
}
