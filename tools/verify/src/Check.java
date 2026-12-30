import java.util.LinkedHashMap;
import java.util.Map;

/** Keeps score of what was checked, per requirement (R1..R10). */
public class Check {
    private static final Map<String, int[]> SCORE = new LinkedHashMap<String, int[]>();
    private static int bad;

    /** One check: which requirement, what should be true, and what was actually seen. */
    static synchronized void that(String req, String what, boolean ok, String seen) {
        int[] s = SCORE.get(req);
        if (s == null) {
            SCORE.put(req, s = new int[2]);
        }
        s[ok ? 0 : 1]++;
        bad += ok ? 0 : 1;
        System.out.println((ok ? "  ok    " : "  FAIL  ") + req + "  " + what + (seen.isEmpty() ? "" : "  [" + seen + "]"));
    }

    static void done(String suite) {
        StringBuilder b = new StringBuilder("RESULT " + suite);
        for (Map.Entry<String, int[]> e : SCORE.entrySet()) {
            b.append("  ").append(e.getKey()).append(":").append(e.getValue()[0]).append("/").append(e.getValue()[0] + e.getValue()[1]);
        }
        System.out.println(b + (bad == 0 ? "  PASS" : "  FAILED " + bad));
        System.out.flush();
        Runtime.getRuntime().halt(bad == 0 ? 0 : 1);
    }
}
