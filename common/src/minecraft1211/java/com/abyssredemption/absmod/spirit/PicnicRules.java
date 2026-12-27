package com.abyssredemption.absmod.spirit;

import java.util.Random;
import java.util.UUID;

/** Stable layout: each of five foods owns four adjacent bits, one per milkshake. */
final class PicnicRules {
    static final int FOODS = 5, CUPS = 4, WINDOW_TICKS = 1200;
    private static final int MASK = (1 << (FOODS * CUPS)) - 1;

    private PicnicRules() {}

    static int index(int food, int cup) {
        if (food < 0 || food >= FOODS || cup < 0 || cup >= CUPS) throw new IllegalArgumentException("pair");
        return food * CUPS + cup;
    }

    static int foodCount(int pairs) {
        int total = 0;
        for (int i = 0; i < FOODS; i++) if ((pairs & 15 << (i * CUPS)) != 0) total++;
        return total;
    }

    static boolean valid(int pairs, int wishes, int paired, int camp, int moon, int latest) {
        return (pairs & ~MASK) == 0 && ((wishes | paired | camp | moon) & ~pairs) == 0
                && latest >= 0 && latest < FOODS * CUPS && (pairs & 1 << latest) != 0;
    }

    /** A personal six-day rotation, reshuffled by owner and soul. Cannot reroll by reopening the page. */
    static int wish(UUID owner, UUID soul, long day) {
        var random = new Random(owner.getMostSignificantBits() ^ Long.rotateLeft(owner.getLeastSignificantBits(), 9)
                ^ Long.rotateLeft(soul.getMostSignificantBits(), 17) ^ Long.rotateLeft(soul.getLeastSignificantBits(), 26));
        int shift = random.nextInt(6);
        int stride = random.nextBoolean() ? 1 : -1;
        return Math.floorMod(shift + stride * Math.floorMod(day, 6), 6);
    }

    static boolean moon(long dayTime) {
        int time = Math.floorMod(dayTime, 24000);
        return time >= 13000 && time < 23000;
    }

    static int remaining(long start, long now) {
        if (start < 0 || now < start || now - start >= WINDOW_TICKS) return 0;
        return WINDOW_TICKS - (int) (now - start);
    }
}
