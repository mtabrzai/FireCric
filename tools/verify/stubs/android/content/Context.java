package android.content;

import android.content.res.AssetManager;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

public class Context {
    public static final int MODE_PRIVATE = 0;
    public static final String SENSOR_SERVICE = "sensor", WIFI_SERVICE = "wifi", VIBRATOR_SERVICE = "vibrator";
    /** Where the next app started finds its assets, and what its system services are. */
    public static String harnessAssets = ".";
    public static Map<String, Object> harnessServices = new HashMap<String, Object>();
    /** Kept per app name so a "restart" remembers its settings. */
    public static final Map<String, SharedPreferences> HARNESS_PREFS = new HashMap<String, SharedPreferences>();

    private final AssetManager a;
    private final Map<String, Object> services;

    public Context(AssetManager a) {
        this.a = a;
        services = harnessServices;
    }

    public Context() {
        this(new AssetManager(new File(harnessAssets)));
    }

    public AssetManager getAssets() {
        return a;
    }

    public Object getSystemService(String n) {
        return services.get(n);
    }

    public Context getApplicationContext() {
        return this;
    }

    public ContentResolver getContentResolver() {
        return new ContentResolver();
    }

    public SharedPreferences getSharedPreferences(String n, int mode) {
        synchronized (HARNESS_PREFS) {
            SharedPreferences p = HARNESS_PREFS.get(n);
            if (p == null) {
                HARNESS_PREFS.put(n, p = new SharedPreferences.Harness());
            }
            return p;
        }
    }
}
