package android.provider;

import android.content.ContentResolver;

public class Settings {
    public static class Global {
        public static String harnessName = null;

        public static String getString(ContentResolver r, String k) {
            return harnessName;
        }
    }
}
