package com.example.boundary;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.Enumeration;
import java.util.Random;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The TV's end of the phone link. Up to two phones hold a TCP session each; their bat
 * orientation streams in over UDP. A phone that comes back gets its old place again.
 */
public class SessionServer {

    public interface Listener {
        /** A command line from a paired phone; f[0] is the verb. Called on a network thread. */
        void onCommand(int slot, String[] f);

        /** A live bat sample: {time, w, x, y, z, ax, ay, az}. Called on a network thread. */
        void onPose(int slot, double t, float w, float x, float y, float z, float ax, float ay, float az);

        void onPhone(int slot, String name);

        void onPhoneLost(int slot);

        /** STATE line for one phone, or null to skip. */
        String stateFor(int slot, boolean udpWorks);

        /** This TV's address on the Wi-Fi, for typing in by hand; null when offline. */
        void onAddress(String ip);
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** One connected phone. */
    private final class Conn {
        final Socket sock;
        final LinkedBlockingQueue<String> out = new LinkedBlockingQueue<String>(200);
        final int token;
        int slot = -1;
        String name = "Phone", id = "";
        volatile long lastRx = now();
        volatile long lastUdp;
        volatile double lastPoseT = -1;
        volatile boolean open = true;
        String lastState = "";
        long lastStateAt;

        Conn(Socket s) {
            sock = s;
            token = tokens.nextInt();
        }

        void send(String line) {
            if (!out.offer(line)) {
                close();                       // not reading: treat it as gone
            }
        }

        void close() {
            open = false;
            try {
                sock.close();
            } catch (IOException ignored) {
            }
        }
    }

    private final int tcpPort, udpPort;
    private final String code, tvName;
    private final Listener listener;
    private final Random tokens = new Random();
    private final Conn[] slots = new Conn[2];
    /** Which phone last held each place, so it can have it back. */
    private final String[] lastId = {"", ""};
    private volatile boolean running;
    private volatile boolean stopped;
    private ServerSocket server;
    private DatagramSocket udp;

    public SessionServer(int tcpPort, int udpPort, String code, String tvName, Listener l) {
        this.tcpPort = tcpPort;
        this.udpPort = udpPort;
        this.code = code;
        this.tvName = tvName;
        listener = l;
    }

    /** The clock everything is stamped with (ms). */
    public static double clock() {
        return System.nanoTime() / 1e6;
    }

    private static long now() {
        return System.nanoTime() / 1000000L;
    }

    /**
     * Opens the door for phones, waiting while the ports are still busy: they stay taken for a
     * moment after the app is closed and opened again. Blocks; false if they never came free.
     */
    public boolean open(int seconds) {
        long until = now() + seconds * 1000L, wait = 40;
        while (true) {
            try {
                start();
                return running;
            } catch (IOException e) {
                if (stopped || now() + wait > until) {
                    return false;
                }
            }
            nap(wait);
            wait = Math.min(1000, wait * 2);
        }
    }

    public synchronized void start() throws IOException {
        if (running || stopped) {
            return;
        }
        ServerSocket s = new ServerSocket();
        s.setReuseAddress(true);
        s.bind(new InetSocketAddress(tcpPort));
        DatagramSocket u;
        try {
            u = new DatagramSocket(null);
            u.setReuseAddress(true);
            u.bind(new InetSocketAddress(udpPort));
        } catch (IOException e) {
            s.close();
            throw e;
        }
        server = s;
        udp = u;
        running = true;
        thread("boundary-accept", new Runnable() {
            @Override
            public void run() {
                acceptLoop();
            }
        });
        thread("boundary-udp", new Runnable() {
            @Override
            public void run() {
                udpLoop();
            }
        });
        thread("boundary-push", new Runnable() {
            @Override
            public void run() {
                pushLoop();
            }
        });
    }

    public synchronized void stop() {
        running = false;
        stopped = true;
        for (Conn c : slots) {
            if (c != null) {
                c.close();
            }
        }
        try {
            if (server != null) {
                server.close();
            }
        } catch (IOException ignored) {
        }
        if (udp != null) {
            udp.close();
        }
    }

    public String phoneName(int slot) {
        Conn c = slots[slot];
        return c == null ? null : c.name;
    }

    /** Sends an EVENT line to one phone, or to all with slot < 0. */
    public void event(int slot, String name, String value) {
        for (int i = 0; i < 2; i++) {
            Conn c = slots[i];
            if (c != null && (slot < 0 || slot == i)) {
                c.send(Protocol.join("EVENT", name, value));
            }
        }
    }

    // ------------------------------------------------------------------ loops
    private void acceptLoop() {
        while (running) {
            try {
                final Socket s = server.accept();
                thread("boundary-phone", new Runnable() {
                    @Override
                    public void run() {
                        serve(new Conn(s));
                    }
                });
            } catch (IOException e) {
                if (running) {
                    nap(200);
                }
            }
        }
    }

    private void udpLoop() {
        byte[] buf = new byte[512];
        DatagramPacket p = new DatagramPacket(buf, buf.length);
        while (running) {
            try {
                p.setLength(buf.length);
                udp.receive(p);
                double[] o = Protocol.unpackPose(buf, p.getLength());
                if (o != null) {
                    int s = (int) o[0];
                    Conn c = s >= 0 && s < 2 ? slots[s] : null;
                    if (c != null && c.token == (int) o[1]) {
                        c.lastUdp = c.lastRx = now();
                        pose(c, o[2], (float) o[3], (float) o[4], (float) o[5], (float) o[6], (float) o[7], (float) o[8], (float) o[9]);
                    }
                    continue;
                }
                if (Protocol.isDiscover(new String(buf, 0, p.getLength(), UTF8))) {
                    // the pairing code is never broadcast
                    byte[] r = Protocol.discoverReply(localIp(), tcpPort, tvName).getBytes(UTF8);
                    udp.send(new DatagramPacket(r, r.length, p.getAddress(), p.getPort()));
                }
            } catch (IOException e) {
                if (running) {
                    nap(50);
                }
            }
        }
    }

    private void pose(Conn c, double t, float w, float x, float y, float z, float ax, float ay, float az) {
        if (t <= c.lastPoseT) {
            return;                            // late or duplicated packet
        }
        c.lastPoseT = t;
        listener.onPose(c.slot, t, w, x, y, z, ax, ay, az);
    }

    /** Pushes each phone's state when it changes, and drops phones that have gone quiet. */
    private void pushLoop() {
        int n = 0;
        while (running) {
            if (n++ % 100 == 0) {
                listener.onAddress(localIp());
            }
            nap(40);
            for (int i = 0; i < 2; i++) {
                Conn c = slots[i];
                if (c == null) {
                    continue;
                }
                long t = now();
                if (t - c.lastRx > Protocol.TIMEOUT_MS) {
                    c.close();
                    release(c);
                    continue;
                }
                String s = listener.stateFor(i, t - c.lastUdp < 1000);
                if (s != null && (!s.equals(c.lastState) || t - c.lastStateAt > 1000)) {
                    c.lastState = s;
                    c.lastStateAt = t;
                    c.send(s);
                }
            }
        }
    }

    // ------------------------------------------------------------------ one phone
    private void serve(final Conn c) {
        try {
            c.sock.setTcpNoDelay(true);
            c.sock.setSoTimeout(Protocol.TIMEOUT_MS * 2);
            final OutputStream os = c.sock.getOutputStream();
            thread("boundary-write", new Runnable() {
                @Override
                public void run() {
                    write(c, os);
                }
            });
            BufferedReader in = new BufferedReader(new InputStreamReader(c.sock.getInputStream(), UTF8), 2048);
            String line;
            while (c.open && (line = in.readLine()) != null) {
                if (line.length() > 1000) {
                    break;
                }
                String[] f = Protocol.parse(line);
                if (f.length == 0) {
                    continue;
                }
                c.lastRx = now();
                if (f[0].equals("PING")) {
                    c.send(Protocol.join("PONG", f.length > 1 ? f[1] : "0", Protocol.num(clock())));
                } else if (f[0].equals("HELLO")) {
                    if (!hello(c, f)) {
                        nap(250);              // let the reason reach the phone before closing
                        break;
                    }
                } else if (c.slot < 0) {
                    break;                     // nothing else is allowed before HELLO
                } else if (f[0].equals("POSE")) {
                    double[] o = Protocol.numbers(f, 1, 8);
                    if (o != null) {
                        pose(c, o[0], (float) o[1], (float) o[2], (float) o[3], (float) o[4], (float) o[5], (float) o[6], (float) o[7]);
                    }
                } else if (f[0].equals("BYE")) {
                    break;
                } else {
                    listener.onCommand(c.slot, f);
                }
            }
        } catch (IOException ignored) {
            // the phone went away; handled below
        } finally {
            c.close();
            release(c);
        }
    }

    private void write(Conn c, OutputStream os) {
        try {
            while (c.open || !c.out.isEmpty()) {
                String s = c.out.poll(500, TimeUnit.MILLISECONDS);
                if (s != null) {
                    os.write((s + "\n").getBytes(UTF8));
                    os.flush();
                }
            }
        } catch (IOException e) {
            c.close();
        } catch (InterruptedException e) {
            c.close();
        }
    }

    private boolean hello(Conn c, String[] f) {
        int v = -1;
        try {
            v = Integer.parseInt(f.length > 1 ? f[1] : "");
        } catch (NumberFormatException ignored) {
        }
        if (v != Protocol.VERSION) {
            c.send(Protocol.join("ERR", "VERSION"));
            return false;
        }
        if (f.length < 3 || !PairingCode.matches(code, f[2])) {
            c.send(Protocol.join("ERR", "CODE"));
            return false;
        }
        c.name = f.length > 3 && !f[3].isEmpty() ? f[3] : "Phone";
        c.id = f.length > 4 ? f[4] : "";
        Conn old = null;
        synchronized (slots) {
            int s = -1;
            for (int i = 0; i < 2; i++) {      // same phone again, even if its old session lingers
                if (!c.id.isEmpty() && c.id.equals(lastId[i])) {
                    s = i;
                }
            }
            for (int i = 0; i < 2 && s < 0; i++) {
                if (slots[i] == null) {
                    s = i;
                }
            }
            if (s < 0 || slots[s] != null && !slots[s].id.equals(c.id)) {
                s = slots[0] == null ? 0 : slots[1] == null ? 1 : -1;
            }
            if (s < 0) {
                c.send(Protocol.join("ERR", "FULL"));
                return false;
            }
            old = slots[s];
            c.slot = s;
            slots[s] = c;
            lastId[s] = c.id;
        }
        if (old != null && old != c) {
            old.close();
        }
        c.send(Protocol.join("WELCOME", tvName, String.valueOf(c.slot + 1), String.valueOf(c.token)));
        listener.onPhone(c.slot, c.name);
        return true;
    }

    private void release(Conn c) {
        boolean gone = false;
        synchronized (slots) {
            if (c.slot >= 0 && slots[c.slot] == c) {
                slots[c.slot] = null;
                gone = true;
            }
        }
        if (gone && running) {
            listener.onPhoneLost(c.slot);
        }
    }

    // ------------------------------------------------------------------ helpers
    private static void nap(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void thread(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
    }

    /** This TV's address on the home network. */
    public static String localIp() {
        String any = null;
        try {
            Enumeration<NetworkInterface> n = NetworkInterface.getNetworkInterfaces();
            while (n != null && n.hasMoreElements()) {
                NetworkInterface i = n.nextElement();
                if (!i.isUp() || i.isLoopback()) {
                    continue;
                }
                Enumeration<InetAddress> a = i.getInetAddresses();
                while (a.hasMoreElements()) {
                    InetAddress x = a.nextElement();
                    if (x instanceof Inet4Address && !x.isLoopbackAddress()) {
                        if (i.getName().startsWith("wlan") || i.getName().startsWith("eth")) {
                            return x.getHostAddress();
                        }
                        any = x.getHostAddress();
                    }
                }
            }
        } catch (IOException ignored) {
        }
        return any;
    }
}
