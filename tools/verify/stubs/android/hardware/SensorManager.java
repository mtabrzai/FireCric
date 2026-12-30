package android.hardware;

import android.os.Handler;

import java.util.HashMap;
import java.util.Map;

public class SensorManager {
    public static final int SENSOR_DELAY_UI = 2;
    private final Map<Integer, Sensor> have = new HashMap<Integer, Sensor>();
    private final Map<Integer, SensorEventListener> on = new HashMap<Integer, SensorEventListener>();

    public SensorManager(int... types) {
        for (int t : types) {
            have.put(t, new Sensor(t));
        }
    }

    public Sensor getDefaultSensor(int t) {
        return have.get(t);
    }

    public synchronized boolean registerListener(SensorEventListener l, Sensor s, int us, Handler h) {
        if (us > 3 && us < 5000) {
            throw new SecurityException("needs HIGH_SAMPLING_RATE_SENSORS");
        }
        on.put(s.harnessType, l);
        return true;
    }

    public synchronized void unregisterListener(SensorEventListener l) {
        on.clear();
    }

    /** A sample from the "hardware"; time in ns on the sensors' own clock. */
    public void harnessFeed(int type, long ns, float... v) {
        SensorEventListener l;
        synchronized (this) {
            l = on.get(type);
        }
        if (l != null) {
            SensorEvent e = new SensorEvent();
            e.sensor = have.get(type);
            e.timestamp = ns;
            e.values = v;
            l.onSensorChanged(e);
        }
    }

    /** Rotation vectors carry x, y, z and (from Android 4.3) w. */
    public static void getQuaternionFromVector(float[] q, float[] v) {
        q[0] = v.length > 3 ? v[3] : (float) Math.sqrt(Math.max(0, 1 - v[0] * v[0] - v[1] * v[1] - v[2] * v[2]));
        q[1] = v[0];
        q[2] = v[1];
        q[3] = v[2];
    }
}
