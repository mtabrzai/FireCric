package com.example.boundaryremote;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

/** Remembers the TV, so the code is only typed once, and this phone's own identity. */
final class PairingPrefs {
    private final SharedPreferences p;

    PairingPrefs(Context c) {
        p = c.getSharedPreferences("boundary_companion", Context.MODE_PRIVATE);
    }

    void save(String name, String host, int port, String code) {
        SharedPreferences.Editor e = p.edit();
        if (host == null) {
            e.remove("name").remove("host").remove("port").remove("code");
        } else {
            e.putString("name", name).putString("host", host).putInt("port", port).putString("code", code);
        }
        e.apply();
    }

    boolean has() {
        return p.getString("host", null) != null && p.getString("code", null) != null;
    }

    String name() {
        return p.getString("name", "Fire TV");
    }

    String host() {
        return p.getString("host", "");
    }

    int port() {
        return p.getInt("port", Protocol.DEFAULT_TCP_PORT);
    }

    String code() {
        return p.getString("code", "");
    }

    /** A random id, so the TV gives this phone its old place back after a dropout. */
    String deviceId() {
        String id = p.getString("id", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            p.edit().putString("id", id).apply();
        }
        return id;
    }
}
