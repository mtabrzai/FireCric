package com.example.boundaryremote;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

/**
 * Boundary wire protocol v4. This file is identical in the TV and phone apps below the
 * package line (the verification suite checks that).
 *
 * TCP 8771: one line per message, UTF-8, fields separated by tabs.
 *   phone -> TV  HELLO 4 code phoneName deviceId | PING t | SWING t speed vx vy vz dx dy dz
 *                POSE t w x y z ax ay az (only if UDP is blocked) | RUN | BACK | START | NEXT
 *                PAUSE | RESUME | AGAIN | ONWARD (the next level) | LOBBY | SET key value | BYE
 *   TV -> phone  WELCOME tvName slot token | ERR CODE|VERSION|FULL | PONG t tvTime
 *                STATE key=value ... | EVENT name value
 * UDP 8772: discovery probe and reply, and the live bat orientation as 32-byte packets.
 *
 * All times are milliseconds on the TV's clock; the phone converts using PING/PONG.
 */
public final class Protocol {

    public static final int VERSION = 4;
    public static final int DEFAULT_TCP_PORT = 8771;
    public static final int DEFAULT_UDP_PORT = 8772;
    public static final String DISCOVER_REQUEST = "BOUNDARY_DISCOVER " + VERSION;
    public static final String DISCOVER_REPLY = "BOUNDARY";

    /** Silence for this long means the phone has gone. */
    public static final int TIMEOUT_MS = 4000;

    public static String join(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                sb.append('\t');
            }
            sb.append(clean(parts[i]));
        }
        return sb.toString();
    }

    /** Names and values must not contain the separators. */
    public static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    public static String[] parse(String line) {
        return line == null || line.isEmpty() ? new String[0] : line.split("\t", -1);
    }

    // ------------------------------------------------------------ discovery
    public static boolean isDiscover(String line) {
        return line != null && line.trim().equals(DISCOVER_REQUEST);
    }

    public static String discoverReply(String ip, int tcpPort, String tvName) {
        return DISCOVER_REPLY + " " + VERSION + " " + (ip == null ? "" : ip) + " " + tcpPort + " " + clean(tvName);
    }

    /** {version, ip, port, name}, or null if it is not a reply. */
    public static String[] parseDiscoverReply(String line) {
        if (line == null || !line.startsWith(DISCOVER_REPLY + " ")) {
            return null;
        }
        String[] p = line.trim().split(" ", 5);
        return p.length < 4 ? null : new String[]{p[1], p[2], p[3], p.length > 4 ? p[4] : "Fire TV"};
    }

    // ------------------------------------------------------------ state
    public static String state(Map<String, String> kv) {
        StringBuilder sb = new StringBuilder("STATE");
        for (Map.Entry<String, String> e : kv.entrySet()) {
            sb.append('\t').append(e.getKey()).append('=').append(clean(e.getValue()));
        }
        return sb.toString();
    }

    public static Map<String, String> parseState(String[] f) {
        Map<String, String> out = new HashMap<String, String>();
        for (int i = 1; i < f.length; i++) {
            int eq = f[i].indexOf('=');
            if (eq > 0) {
                out.put(f[i].substring(0, eq), f[i].substring(eq + 1));
            }
        }
        return out;
    }

    // ------------------------------------------------------------ bat motion
    private static final byte MAGIC0 = 0x01, MAGIC1 = (byte) 0xB4;
    public static final int POSE_BYTES = 32;

    /** Orientation (w,x,y,z), angular velocity (rad/s) and time, packed for UDP. */
    public static byte[] packPose(int slot, int token, double t, float[] q, float ax, float ay, float az) {
        ByteBuffer b = ByteBuffer.allocate(POSE_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        b.put(MAGIC0).put(MAGIC1).put((byte) slot).put((byte) VERSION).putInt(token).putDouble(t);
        for (int i = 0; i < 4; i++) {
            b.putShort((short) Math.round(Math.max(-1f, Math.min(1f, q[i])) * 32767f));
        }
        b.putShort(rate(ax)).putShort(rate(ay)).putShort(rate(az)).putShort((short) 0);
        return b.array();
    }

    private static short rate(float v) {
        return (short) Math.round(Math.max(-120f, Math.min(120f, v)) * 256f);
    }

    /** {slot, token, time, w, x, y, z, ax, ay, az}, or null if it is not a pose packet. */
    public static double[] unpackPose(byte[] d, int n) {
        if (n != POSE_BYTES || d[0] != MAGIC0 || d[1] != MAGIC1 || d[3] != VERSION) {
            return null;
        }
        ByteBuffer b = ByteBuffer.wrap(d, 0, n).order(ByteOrder.LITTLE_ENDIAN);
        double[] o = new double[10];
        o[0] = b.get(2);
        o[1] = b.getInt(4);
        o[2] = b.getDouble(8);
        for (int i = 0; i < 4; i++) {
            o[3 + i] = b.getShort(16 + i * 2) / 32767.0;
        }
        for (int i = 0; i < 3; i++) {
            o[7 + i] = b.getShort(24 + i * 2) / 256.0;
        }
        return Double.isNaN(o[2]) || Double.isInfinite(o[2]) ? null : o;
    }

    /** Numbers always travel with a dot, whatever the phone's language. */
    public static String num(double v) {
        return String.format(java.util.Locale.US, "%.4f", v);
    }

    /** Parses n numbers starting at field i; null if any is missing or not finite. */
    public static double[] numbers(String[] f, int i, int n) {
        if (f.length < i + n) {
            return null;
        }
        double[] o = new double[n];
        for (int k = 0; k < n; k++) {
            try {
                o[k] = Double.parseDouble(f[i + k]);
            } catch (NumberFormatException e) {
                return null;
            }
            if (Double.isNaN(o[k]) || Double.isInfinite(o[k])) {
                return null;
            }
        }
        return o;
    }

    private Protocol() {
    }
}
