package com.example.boundaryremote;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;

/** Feeds the phone's motion sensors into the bat tracker, on their own fast thread. */
final class Motion implements SensorEventListener {

    private static final int FAST_US = 5000;       // 200 Hz, the most allowed without a special permission

    private final SensorManager sm;
    private final Sensor game, gyro, compass;
    private final BatTracker bat;
    private HandlerThread thread;
    private boolean ranBefore;
    private final float[] q = new float[4];
    /** Per sensor: its clock to ours. The quickest delivery seen is the truest. */
    private final double[] offset = {1e18, 1e18};

    Motion(Context c, BatTracker t) {
        bat = t;
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        Sensor g = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        Sensor r = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        game = g != null ? g : r;
        compass = g != null ? r : null;
        gyro = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
    }

    static boolean available(Context c) {
        SensorManager s = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        return s != null && (s.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null
                || s.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null);
    }

    void start() {
        if (game == null || thread != null) {
            return;
        }
        thread = new HandlerThread("boundary-motion", Process.THREAD_PRIORITY_URGENT_DISPLAY);
        thread.start();
        Handler h = new Handler(thread.getLooper());
        offset[0] = offset[1] = 1e18;
        if (ranBefore) {
            bat.restarted();
        }
        ranBefore = true;
        sm.registerListener(this, game, FAST_US, h);
        if (gyro != null) {
            sm.registerListener(this, gyro, FAST_US, h);
        }
        if (compass != null) {
            sm.registerListener(this, compass, SensorManager.SENSOR_DELAY_UI, h);
        }
    }

    void stop() {
        if (thread != null) {
            sm.unregisterListener(this);
            thread.quitSafely();
            thread = null;
        }
    }

    /** When the sample was taken, on the phone's own clock. */
    private double time(int i, long stamp) {
        double now = SessionClient.now(), t = stamp / 1e6;
        offset[i] = Math.min(offset[i] + 0.002, now - t);
        return t + offset[i];
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        int type = e.sensor.getType();
        if (type == Sensor.TYPE_GYROSCOPE) {
            bat.gyro(time(1, e.timestamp), e.values[0], e.values[1], e.values[2]);
            return;
        }
        SensorManager.getQuaternionFromVector(q, e.values);
        if (type == game.getType()) {
            bat.orientation(time(0, e.timestamp), q[0], q[1], q[2], q[3]);
        } else if (compass != null && type == compass.getType()) {
            bat.magnetic(q[0], q[1], q[2], q[3]);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor s, int accuracy) {
    }
}
