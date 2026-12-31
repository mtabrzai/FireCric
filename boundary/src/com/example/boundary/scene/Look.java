package com.example.boundary.scene;

import com.example.boundary.game.Level;
import com.example.boundary.game.Place;

import java.util.HashMap;
import java.util.Map;

/** How a match looks: its ground, the light, the state of the pitch and the other side's colours. */
final class Look {

    final int number, venue, light, pitch;
    final String rival;
    /** Pictures that only some grounds need, by file name. */
    final String sky, turf, sheet, strip;
    final boolean trees, floodlit;

    /** Strength of the four lights: behind the camera on the right and left, then ahead on the left and right. */
    float[] lit;
    float[] sun, skyTone, groundTone;
    /** Shadows: direction on the ground per metre of height, and depth. */
    float[][] rays;
    float[] haze;
    float thick;
    float[] turfTone, pitchTone, stand, crowd, props, treeTone;
    /** The strip of light round the stands. */
    int ribbon0, ribbon1;
    float[] kit;

    private Look(Place at) {
        number = at.home.number;
        venue = at.home.venue;
        light = at.light;
        pitch = at.pitch;
        rival = at.home.rival;
        floodlit = at.floodlit();
        trees = venue <= Level.TOWN;
        sky = light == Level.DAY ? "sky_day" : light == Level.EVENING ? "sky_evening" : light == Level.DUSK ? "sky" : "sky_night";
        turf = venue <= Level.TOWN ? "ground_green" : "ground";
        sheet = venue == Level.VILLAGE ? floodlit ? "village_lit" : "village" : venue == Level.TOWN ? floodlit ? "town_lit" : "town"
                : venue == Level.CITY ? floodlit ? "city_lit" : light == Level.DAY ? "city_day" : "city" : "";
        strip = pitch == Level.GREEN ? "pitch_green" : pitch == Level.DRY ? "pitch_dry" : pitch == Level.HARD ? "pitch_hard" : "pitch";
        light();
        kit();
    }

    private static final Map<Integer, Look> ALL = new HashMap<Integer, Look>();

    static synchronized Look of(Place at) {
        Look l = ALL.get(at.key());
        if (l == null) {
            l = new Look(at);
            ALL.put(at.key(), l);
        }
        return l;
    }

    private static float[] c(float r, float g, float b) {
        return new float[]{r, g, b};
    }

    /** How much sun a stand gets that faces the middle from this side: 1 in the light, less in the shade. */
    float sunny(float side) {
        if (floodlit) {
            return 1f;
        }
        boolean day = light == Level.DAY;                 // the sun: behind the batter's right shoulder at noon, ahead on the right later
        float from = day ? 2.36f : 0.38f, d = (float) Math.cos(side - from);
        return day ? 0.96f - 0.17f * d : 0.95f - 0.27f * d;
    }

    /** The same ground at the same hour, whatever the pitch. */
    boolean sameGround(Look o) {
        return o != null && o.number == number && o.light == light;
    }

    private void light() {
        boolean small = venue <= Level.TOWN;
        ribbon0 = 0x1A6B66D9;
        ribbon1 = 0x8CD94DFF;
        switch (light) {
            case Level.DAY:                        // high sun over the right shoulder
                lit = new float[]{1.62f, 0.16f, 0.06f, 0.22f};
                sun = c(1.02f, 0.99f, 0.90f);
                skyTone = c(0.46f, 0.56f, 0.70f);
                groundTone = c(0.24f, 0.29f, 0.15f);
                rays = new float[][]{{0.93f, 0.93f, 0.52f}};
                haze = c(0.74f, 0.83f, 0.90f);
                thick = 0.0013f;
                turfTone = small ? c(1.34f, 1.13f, 1.16f) : c(1.22f, 1.02f, 1.04f);
                stand = c(1.22f, 1.20f, 1.12f);
                crowd = c(1.24f, 1.22f, 1.16f);
                props = c(1.06f, 1.05f, 1.00f);
                break;
            case Level.EVENING:                    // low sun ahead on the right, long shadows
                lit = new float[]{0.34f, 0.30f, 0.16f, 1.62f};
                sun = c(1.16f, 0.90f, 0.58f);
                skyTone = c(0.50f, 0.45f, 0.50f);
                groundTone = c(0.28f, 0.24f, 0.13f);
                rays = new float[][]{{1.05f, -2.65f, 0.44f}};
                haze = c(0.90f, 0.72f, 0.52f);
                thick = small ? 0.0018f : 0.0011f;
                turfTone = small ? c(1.30f, 1.03f, 0.84f) : c(1.20f, 1.00f, 0.84f);
                stand = c(1.20f, 1.00f, 0.82f);
                crowd = c(1.22f, 1.00f, 0.82f);
                props = c(1.04f, 0.86f, 0.68f);
                break;
            case Level.NIGHT:
                lit = new float[]{0.98f, 0.48f, 0.86f, 0.66f};
                sun = c(0.98f, 0.98f, 0.95f);
                skyTone = c(0.20f, 0.25f, 0.38f);
                groundTone = c(0.09f, 0.16f, 0.09f);
                rays = new float[][]{{0.93f, 0.93f, .32f}, {-0.93f, -0.93f, .28f}, {0.93f, -0.93f, .22f}, {-0.93f, 0.93f, .17f}};
                haze = small ? c(0.040f, 0.052f, 0.105f) : c(0.055f, 0.070f, 0.140f);
                thick = small ? 0.0026f : 0.0030f;
                turfTone = small ? c(0.96f, 0.96f, 1.02f) : c(1.00f, 1.05f, 1.02f);
                stand = c(0.92f, 0.95f, 1.02f);
                crowd = small ? c(0.94f, 0.97f, 1.08f) : c(1.24f, 1.26f, 1.36f);
                props = small ? c(0.96f, 0.96f, 1.04f) : c(1.55f, 1.50f, 1.45f);
                treeTone = c(0.27f, 0.33f, 0.42f);
                break;
            default:                               // floodlights under a dusk sky
                lit = new float[]{0.92f, 0.44f, 0.80f, 0.62f};
                sun = c(1.0f, 0.97f, 0.90f);
                skyTone = c(0.27f, 0.32f, 0.44f);
                groundTone = c(0.10f, 0.17f, 0.09f);
                rays = new float[][]{{0.93f, 0.93f, .30f}, {-0.93f, -0.93f, .26f}, {0.93f, -0.93f, .20f}, {-0.93f, 0.93f, .15f}};
                haze = small ? c(0.26f, 0.24f, 0.34f) : c(0.105f, 0.125f, 0.215f);
                thick = small ? 0.0022f : 0.0030f;
                turfTone = c(1.02f, 1.02f, 1.02f);
                stand = c(1f, 1f, 1f);
                crowd = c(1f, 1f, 1f);
                props = small ? c(1.0f, 1.0f, 1.0f) : c(1.16f, 1.12f, 1.14f);
                treeTone = c(0.46f, 0.50f, 0.62f);
                break;
        }
        if (treeTone == null) {
            treeTone = props;
        }
        // the hard pitch is pale already, and would glare at noon
        float k = (light == Level.DAY ? 1.12f : light == Level.EVENING ? 1.05f : 0.98f) * (pitch == Level.HARD ? 0.93f : 1f);
        pitchTone = c(k, k * (light == Level.EVENING ? 0.92f : 1f), k * (light == Level.EVENING ? 0.78f : 1f));
        // the great arenas have colours of their own, which fill the place once the lights are on
        float night = light == Level.NIGHT ? 1f : 0.86f;
        if (number == 10) {                        // violet for the Night Owls
            ribbon0 = 0x5A30C0D9;
            ribbon1 = 0xD8B8FFFF;
            if (floodlit) {
                crowd = c(1.46f * night, 1.28f * night, 1.74f * night);
            }
        } else if (number == 11) {                 // the Furnace glows red
            ribbon0 = 0xB02A10D9;
            ribbon1 = 0xFFA030FF;
            if (floodlit) {
                crowd = c(1.72f * night, 1.06f * night, 0.90f * night);
                haze = c(0.150f, 0.050f, 0.060f);
            }
        } else if (number == 12) {                 // gold for the final
            ribbon0 = 0xB88A20D9;
            ribbon1 = 0xFFF0B0FF;
            if (floodlit) {
                crowd = c(1.74f * night, 1.50f * night, 1.10f * night);
                turfTone = c(1.10f, 1.12f, 1.04f);
                haze = c(0.120f, 0.095f, 0.080f);
            }
        } else if (venue == Level.CITY) {
            ribbon0 = 0x2050C8D9;
            ribbon1 = 0x8CC8FFFF;
        }
    }

    /** Shirt, trim, darker shade, trousers and cap, for the side at home on each ground. */
    private static final int[][] KITS = {
            {0xF1EBDC, 0xB4643A, 0xD8CDB6, 0xEFE9DA, 0x8A4A2C},     // bakers: whites with brown
            {0x8E2B3C, 0xF1EBDC, 0x651C2A, 0xEFE9DA, 0x8E2B3C},     // millers: claret
            {0xE2AE35, 0x5A3A22, 0xB98620, 0x5A3A22, 0x5A3A22},     // farmhands: mustard and brown
            {0xE4702A, 0x22262C, 0xB04E16, 0x2A2E36, 0x22262C},     // enginemen: orange and coal
            {0xE9E4D8, 0xC8283C, 0xB8B2A6, 0x3A2028, 0xC8283C},     // dockers: white and red
            {0x7A3A9A, 0xFFD25A, 0x55246E, 0x2C1C3A, 0x7A3A9A},     // traders: purple and gold
            {0xF2F2EE, 0x1F2A30, 0xC6CACA, 0x1F2A30, 0x1F2A30},     // ferrymen: white and black
            {0x3C4148, 0xFF8A3C, 0x24282E, 0x3C4148, 0xFF8A3C},     // sentinels: slate and orange
            {0xF0641E, 0xFFFFFF, 0xB84410, 0x20222A, 0x20222A},     // comets: bright orange
            {0x2A2140, 0xB58CFF, 0x18122A, 0x2A2140, 0xB58CFF},     // night owls: midnight and violet
            {0x9AA2AA, 0xE03A2A, 0x6C747C, 0x3A3E46, 0xE03A2A},     // ironclads: steel and red
            {0x16161A, 0xF2C14A, 0x08080A, 0x16161A, 0xF2C14A},     // unbeaten: black and gold
    };

    private void kit() {
        int[] k = KITS[number - 1];
        kit = Scene.pal(
                k[0], k[1], k[2], k[3], k[1], k[2], 0xB07A55, 0x1C1310, 0x8A4B3C, 0xF0EEE4, k[1], k[3],
                k[4], k[1], k[2], 0xF4F4F4, k[1], 0x5A6066, 0xA6ACB2, 0xA6ACB2, 0xA6ACB2, 0xE8E6E0, 0x22140C, 0x181818);
    }

    /** Colour of the number on their backs: the trim, unless it would vanish against the shirt. */
    int numberColour() {
        return 0xFF000000 | KITS[number - 1][1];
    }

    int nameColour() {
        int s = KITS[number - 1][0];
        int lum = (s >> 16 & 255) * 3 + (s >> 8 & 255) * 6 + (s & 255);
        return lum > 1500 ? 0xFF22262C : 0xFFFFFFFF;
    }
}
