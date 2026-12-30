package com.example.boundaryremote;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Finds Boundary TVs on the Wi-Fi by asking every device who is there. No Android types. */
public final class Discovery {
    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** One search of about a second; blocking, so call it from a background thread. */
    public static List<Brain.Tv> sweep(int udpPort) {
        Map<String, Brain.Tv> found = new LinkedHashMap<String, Brain.Tv>();
        DatagramSocket s = null;
        try {
            s = new DatagramSocket();
            s.setBroadcast(true);
            s.setSoTimeout(120);
            byte[] ask = Protocol.DISCOVER_REQUEST.getBytes(UTF8);
            List<InetAddress> to = broadcasts();
            byte[] buf = new byte[512];
            for (int round = 0; round < 3; round++) {              // broadcasts are easily lost
                for (InetAddress a : to) {
                    try {
                        s.send(new DatagramPacket(ask, ask.length, a, udpPort));
                    } catch (IOException ignored) {
                        // this network does not allow it; the others may
                    }
                }
                double until = SessionClient.now() + 320;
                while (SessionClient.now() < until) {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    try {
                        s.receive(p);
                    } catch (SocketTimeoutException e) {
                        continue;
                    }
                    String[] f = Protocol.parseDiscoverReply(new String(p.getData(), 0, p.getLength(), UTF8));
                    if (f == null) {
                        continue;
                    }
                    String host = p.getAddress().getHostAddress();  // where it really came from
                    int port;
                    try {
                        port = Integer.parseInt(f[2]);
                    } catch (NumberFormatException e) {
                        continue;
                    }
                    if (f[0].equals(String.valueOf(Protocol.VERSION)) && !found.containsKey(host)) {
                        found.put(host, new Brain.Tv(f[3].isEmpty() ? "Fire TV" : f[3], host, port));
                    }
                }
            }
        } catch (IOException ignored) {
            // no network: an empty list says it all
        } finally {
            if (s != null) {
                s.close();
            }
        }
        return new ArrayList<Brain.Tv>(found.values());
    }

    private static List<InetAddress> broadcasts() throws IOException {
        List<InetAddress> l = new ArrayList<InetAddress>();
        l.add(InetAddress.getByName("255.255.255.255"));
        Enumeration<NetworkInterface> n = NetworkInterface.getNetworkInterfaces();
        while (n != null && n.hasMoreElements()) {
            NetworkInterface i = n.nextElement();
            if (!i.isUp() || i.isLoopback()) {
                continue;
            }
            for (InterfaceAddress a : i.getInterfaceAddresses()) {
                if (a.getBroadcast() != null && !l.contains(a.getBroadcast())) {
                    l.add(a.getBroadcast());
                }
            }
        }
        return l;
    }

    private Discovery() {
    }
}
