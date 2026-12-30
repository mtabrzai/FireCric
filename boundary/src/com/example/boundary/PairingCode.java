package com.example.boundary;

import java.util.Locale;
import java.util.Random;

/** The 6-digit code that ties a phone to this TV. Kept for the life of the install. */
public final class PairingCode {

    public static String newCode(Random r) {
        return String.format(Locale.US, "%06d", 100000 + r.nextInt(900000));
    }

    /** Compares digits only, so spaces typed by the player don't matter. */
    public static boolean matches(String stored, String given) {
        String a = digits(stored), b = digits(given);
        return a.length() == 6 && a.equals(b);
    }

    /** "123456" -> "123 456". */
    public static String display(String code) {
        String d = digits(code);
        return d.length() == 6 ? d.substring(0, 3) + " " + d.substring(3) : "··· ···";
    }

    public static String digits(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; s != null && i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private PairingCode() {
    }
}
