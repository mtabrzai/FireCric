package com.example.boundary.scene;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/** Where each tree and building is on its sheet, and how big it is in metres. */
final class Sprites {

    /** u0 v0 u1 v1 width height */
    private final Map<String, float[]> at = new HashMap<String, float[]>();

    static Sprites read(InputStream in) throws IOException {
        Sprites s = new Sprites();
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            for (String l = r.readLine(); l != null; l = r.readLine()) {
                String[] f = l.trim().split(" ");
                if (f.length == 8) {
                    float[] v = new float[6];
                    for (int i = 0; i < 6; i++) {
                        v[i] = Float.parseFloat(f[i + 2]);
                    }
                    s.at.put(f[0] + "/" + f[1], v);
                }
            }
        } finally {
            in.close();
        }
        return s;
    }

    float[] get(String sheet, String name) {
        float[] v = at.get(sheet + "/" + name);
        if (v == null) {
            throw new IllegalArgumentException("no picture " + sheet + "/" + name);
        }
        return v;
    }
}
