package android.content;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public interface SharedPreferences {
    String getString(String k, String d);

    int getInt(String k, int d);

    boolean getBoolean(String k, boolean d);

    Editor edit();

    interface Editor {
        Editor putString(String k, String v);

        Editor putInt(String k, int v);

        Editor putBoolean(String k, boolean v);

        Editor remove(String k);

        void apply();
    }

    class Harness implements SharedPreferences, Editor {
        private final Map<String, Object> m = new ConcurrentHashMap<String, Object>();

        public String getString(String k, String d) {
            return m.containsKey(k) ? (String) m.get(k) : d;
        }

        public int getInt(String k, int d) {
            return m.containsKey(k) ? (Integer) m.get(k) : d;
        }

        public boolean getBoolean(String k, boolean d) {
            return m.containsKey(k) ? (Boolean) m.get(k) : d;
        }

        public Editor edit() {
            return this;
        }

        public Editor putString(String k, String v) {
            if (v == null) {
                return remove(k);
            }
            m.put(k, v);
            return this;
        }

        public Editor putInt(String k, int v) {
            m.put(k, v);
            return this;
        }

        public Editor putBoolean(String k, boolean v) {
            m.put(k, v);
            return this;
        }

        public Editor remove(String k) {
            m.remove(k);
            return this;
        }

        public void apply() {
        }
    }
}
