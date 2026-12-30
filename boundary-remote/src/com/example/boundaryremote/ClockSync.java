package com.example.boundaryremote;

/**
 * Estimates the TV's clock from ping round trips. The quickest recent round trip is the most
 * trustworthy, because Wi-Fi delays only ever add time.
 */
public final class ClockSync {
    private static final int N = 14;
    private final double[] rtt = new double[N], off = new double[N];
    private int n;
    private volatile double offset;
    private volatile double bestRtt = 1e9;

    /** sent and received on the phone's clock, tv on the TV's clock (all ms). */
    public synchronized void sample(double sent, double tv, double received) {
        double r = received - sent;
        if (r < 0 || r > 3000) {
            return;
        }
        rtt[n % N] = r;
        off[n % N] = tv - (sent + received) / 2;
        n++;
        int best = 0;
        for (int i = 1; i < Math.min(n, N); i++) {
            if (rtt[i] < rtt[best]) {
                best = i;
            }
        }
        offset = off[best];
        bestRtt = rtt[best];
    }

    public boolean ready() {
        return n > 0;
    }

    public double toTv(double phoneMs) {
        return phoneMs + offset;
    }

    public double roundTrip() {
        return bestRtt;
    }

    public synchronized void reset() {
        n = 0;
        bestRtt = 1e9;
    }
}
