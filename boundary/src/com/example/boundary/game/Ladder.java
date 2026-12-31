package com.example.boundary.game;

/** How far up the levels the players have got, and which one is chosen. */
public final class Ladder {

    private final int[] stars = new int[Level.COUNT];
    private int chosen = 1;

    /** Best result on a level: 0 = not won yet, then one to three stars. */
    public synchronized int stars(int number) {
        return number < 1 || number > Level.COUNT ? 0 : stars[number - 1];
    }

    /** A level is open once the one before it has been won. */
    public synchronized boolean isOpen(int number) {
        return number == 1 || number > 1 && number <= Level.COUNT && stars[number - 2] > 0;
    }

    /** The highest level that can be played. */
    public synchronized int highest() {
        int n = 1;
        while (n < Level.COUNT && stars[n - 1] > 0) {
            n++;
        }
        return n;
    }

    public synchronized int chosen() {
        return chosen;
    }

    /** Picks a level; closed ones cannot be picked. */
    public synchronized boolean choose(int number) {
        if (!isOpen(number)) {
            return false;
        }
        chosen = number;
        return true;
    }

    /** Notes a win, keeping the best number of stars. Returns true if it opened a new level. */
    synchronized boolean won(int number, int got) {
        boolean first = stars[number - 1] == 0;
        stars[number - 1] = Math.max(stars[number - 1], Math.max(1, Math.min(3, got)));
        return first && number < Level.COUNT;
    }

    public synchronized int total() {
        int s = 0;
        for (int v : stars) {
            s += v;
        }
        return s;
    }

    public synchronized boolean complete() {
        return stars[Level.COUNT - 1] > 0;
    }

    /** One digit per level, for the phone. */
    public synchronized String digits() {
        StringBuilder sb = new StringBuilder();
        for (int v : stars) {
            sb.append(v);
        }
        return sb.toString();
    }

    /** For keeping between visits: the stars and the chosen level. */
    public synchronized String save() {
        return digits() + ":" + chosen;
    }

    /** Reads what save() wrote. Anything unreadable leaves a fresh start. */
    public synchronized void load(String s) {
        int[] v = new int[Level.COUNT];
        int pick = 1;
        if (s != null) {
            int c = s.indexOf(':');
            String d = c < 0 ? s : s.substring(0, c);
            for (int i = 0; i < d.length() && i < v.length; i++) {
                int x = d.charAt(i) - '0';
                if (x < 0 || x > 3) {
                    break;
                }
                v[i] = x;
            }
            try {
                pick = c < 0 ? 1 : Integer.parseInt(s.substring(c + 1).trim());
            } catch (NumberFormatException e) {
                pick = 1;
            }
        }
        System.arraycopy(v, 0, stars, 0, v.length);
        chosen = 1;
        choose(pick);
    }
}
