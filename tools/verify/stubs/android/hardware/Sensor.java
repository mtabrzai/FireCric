package android.hardware;

public class Sensor {
    public static final int TYPE_GYROSCOPE = 4, TYPE_ROTATION_VECTOR = 11, TYPE_GAME_ROTATION_VECTOR = 15;
    public final int harnessType;

    public Sensor(int t) {
        harnessType = t;
    }

    public int getType() {
        return harnessType;
    }
}
