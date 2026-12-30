package com.example.boundaryremote;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The phone's end of the link to the TV: a TCP session for commands and state, UDP for the
 * live bat, a synced clock, and automatic reconnection. No Android types.
 */
public class SessionClient {

    public interface Listener {
        void onWelcome(String tvName, int player);

        void onState(Map<String, String> state);

        void onEvent(String name, float value);

        /** CODE, VERSION or FULL: the TV said no, so stop trying. */
        void onRefused(String why);

        /** The link dropped; it keeps trying by itself. */
        void onLost();
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private final Listener listener;
    private final ClockSync clock = new ClockSync();
    private volatile Session current;

    public SessionClient(Listener l) {
        listener = l;
    }

    /** Tests set this to pretend the phone's clock differs from the TV's. */
    static double skew;

    /** Phone clock in ms; the tracker's timestamps use the same one. */
    public static double now() {
        return System.nanoTime() / 1e6 + skew;
    }

    /** One target TV; replaced as a whole when connecting elsewhere. */
    private final class Session implements Runnable {
        final String host, code, name, id;
        final int port;
        volatile boolean wanted = true, welcomed;
        volatile Socket sock;
        volatile DatagramSocket udp;
        volatile InetAddress addr;
        volatile int slot, token;
        volatile boolean udpWorks = true;
        volatile double welcomedAt;
        double lastTcpPose = -1e18;
        LinkedBlockingQueue<String> out = new LinkedBlockingQueue<String>(400);

        Session(String h, int p, String c, String n, String i) {
            host = h;
            port = p;
            code = c;
            name = n;
            id = i;
        }

        @Override
        public void run() {
            int wait = 400;
            while (wanted) {
                boolean was = false;
                try {
                    was = talk();
                } catch (IOException ignored) {
                    was = welcomed;
                }
                boolean lost = welcomed;
                welcomed = false;
                shut();
                if (!wanted) {
                    return;
                }
                if (lost || was) {
                    wait = 400;
                    listener.onLost();
                }
                nap(wait);
                wait = Math.min(3000, wait * 2);
            }
        }

        /** One connection from start to finish. */
        private boolean talk() throws IOException {
            Socket s = new Socket();
            sock = s;
            s.setTcpNoDelay(true);
            s.connect(new InetSocketAddress(host, port), 3000);
            s.setSoTimeout(Protocol.TIMEOUT_MS);
            addr = s.getInetAddress();
            udp = new DatagramSocket();
            clock.reset();
            final LinkedBlockingQueue<String> q = new LinkedBlockingQueue<String>(400);
            out = q;
            q.offer(Protocol.join("HELLO", String.valueOf(Protocol.VERSION), code, name, id));
            final OutputStream os = s.getOutputStream();
            final Socket mine = s;
            Thread w = new Thread(new Runnable() {
                @Override
                public void run() {
                    write(mine, os, q);
                }
            }, "boundary-write");
            w.setDaemon(true);
            w.start();
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), UTF8), 4096);
            String line;
            boolean any = false;
            while (wanted && (line = in.readLine()) != null) {
                String[] f = Protocol.parse(line);
                if (f.length == 0) {
                    continue;
                }
                if (f[0].equals("PONG") && f.length > 2) {
                    double[] o = Protocol.numbers(f, 1, 2);
                    if (o != null) {
                        clock.sample(o[0], o[1], now());
                    }
                } else if (f[0].equals("WELCOME") && f.length > 3) {
                    slot = parse(f[2], 1) - 1;
                    token = parse(f[3], 0);
                    udpWorks = true;
                    welcomedAt = now();
                    welcomed = any = true;
                    listener.onWelcome(f[1], slot + 1);
                } else if (f[0].equals("ERR")) {
                    wanted = false;
                    listener.onRefused(f.length > 1 ? f[1] : "CODE");
                } else if (f[0].equals("STATE")) {
                    Map<String, String> m = Protocol.parseState(f);
                    if (now() - welcomedAt > 1500) {
                        udpWorks = !"0".equals(m.get("udp"));
                    }
                    listener.onState(m);
                } else if (f[0].equals("EVENT") && f.length > 1) {
                    double[] o = Protocol.numbers(f, 2, 1);
                    listener.onEvent(f[1], o == null ? 0 : (float) o[0]);
                }
            }
            return any;
        }

        /** Sends queued lines, plus a ping: often at first to sync clocks, then once a second. */
        private void write(Socket s, OutputStream os, LinkedBlockingQueue<String> q) {
            double next = now();
            int pings = 0;
            try {
                while (wanted && !s.isClosed()) {
                    String l = q.poll(20, TimeUnit.MILLISECONDS);
                    if (l != null) {
                        os.write((l + "\n").getBytes(UTF8));
                    }
                    double t = now();
                    if (t >= next) {
                        next = t + (pings++ < 12 ? 90 : 800);
                        os.write((Protocol.join("PING", Protocol.num(now())) + "\n").getBytes(UTF8));
                    }
                }
            } catch (IOException e) {
                close(s);
            } catch (InterruptedException e) {
                close(s);
            }
        }

        void shut() {
            close(sock);
            DatagramSocket u = udp;
            if (u != null) {
                u.close();
            }
        }

        private void close(Socket s) {
            try {
                if (s != null) {
                    s.close();
                }
            } catch (IOException ignored) {
            }
        }
    }

    private static int parse(String s, int or) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return or;
        }
    }

    private static void nap(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // =====================================================================
    public synchronized void connect(String host, int port, String code, String phoneName, String deviceId) {
        disconnect();
        Session s = new Session(host, port, code, phoneName, deviceId);
        current = s;
        Thread t = new Thread(s, "boundary-link");
        t.setDaemon(true);
        t.start();
    }

    public synchronized void disconnect() {
        final Session s = current;
        current = null;
        if (s != null) {
            s.wanted = false;
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    s.shut();                    // closing a socket is network work on Android
                }
            }, "boundary-close");
            t.setDaemon(true);
            t.start();
        }
    }

    public boolean isConnected() {
        Session s = current;
        return s != null && s.welcomed;
    }

    /** Queues a command; ignored while offline so nothing stale is replayed later. */
    public void send(String... parts) {
        Session s = current;
        if (s != null && s.welcomed) {
            s.out.offer(Protocol.join(parts));
        }
    }

    /** Streams the bat. Call from a background thread; the time is on the phone's clock. */
    public void pose(double t, float[] q, float ax, float ay, float az) {
        Session s = current;
        if (s == null || !s.welcomed || !clock.ready()) {
            return;
        }
        double tv = clock.toTv(t);
        try {
            byte[] b = Protocol.packPose(s.slot, s.token, tv, q, ax, ay, az);
            s.udp.send(new DatagramPacket(b, b.length, s.addr, s.port + 1));
        } catch (IOException e) {
            s.udpWorks = false;
        } catch (RuntimeException e) {
            s.udpWorks = false;
        }
        if (!s.udpWorks && t - s.lastTcpPose > 30) {      // some routers block UDP between devices
            s.lastTcpPose = t;
            send("POSE", Protocol.num(tv), Protocol.num(q[0]), Protocol.num(q[1]), Protocol.num(q[2]), Protocol.num(q[3]),
                    Protocol.num(ax), Protocol.num(ay), Protocol.num(az));
        }
    }

    public void swing(double t, float speed, float vx, float vy, float vz, float dx, float dy, float dz, boolean lift) {
        send("SWING", Protocol.num(clock.toTv(t)), Protocol.num(speed), Protocol.num(vx), Protocol.num(vy), Protocol.num(vz),
                Protocol.num(dx), Protocol.num(dy), Protocol.num(dz), lift ? "1" : "0");
    }

    /** Last measured network round trip in ms. */
    public double roundTrip() {
        return clock.roundTrip();
    }
}
