package com.abyssredemption.absmod.survey;

import net.minecraft.core.BlockPos;

/** One player's recent, successful reading. All positions remain server-side. */
record GeodeReading(BlockPos anchor, BlockPos start, long sampled) {
    static final int WINDOW = 120 * 20;
    static final int APPROACH = 4;
    private static final String[] BEARINGS =
            {"south", "southeast", "east", "northeast", "north", "northwest", "west", "southwest"};

    GeodeReading {
        anchor = anchor.immutable();
        start = start.immutable();
    }

    static boolean recent(long now, long then) {
        return now >= then && now - then <= WINDOW;
    }

    static boolean within(BlockPos here, BlockPos reference, int radius) {
        return here.distSqr(reference) <= radius * radius;
    }

    boolean closer(BlockPos at) {
        return Math.sqrt(start.distSqr(anchor)) - Math.sqrt(at.distSqr(anchor)) >= APPROACH;
    }

    String bearing(BlockPos at) {
        int dx = anchor.getX() - at.getX(), dz = anchor.getZ() - at.getZ();
        if (dx == 0 && dz == 0) return "here";
        return BEARINGS[Math.floorMod((int) Math.round(Math.atan2(dx, dz) * 4 / Math.PI), 8)];
    }

    String elevation(BlockPos at) {
        int delta = anchor.getY() - at.getY();
        int tolerance = at.getX() == anchor.getX() && at.getZ() == anchor.getZ() ? 0 : 2;
        return delta > tolerance ? "above" : delta < -tolerance ? "below" : "level";
    }

    String strength(BlockPos at) {
        return within(at, anchor, 8) ? "strong" : within(at, anchor, 20) ? "medium" : "soft";
    }

    record Chord(BlockPos anchor, int heard, long started) {
        Chord {
            anchor = anchor.immutable();
        }

        boolean accepts(BlockPos at, long now) {
            return recent(now, started) && within(at, anchor, GeodeSearch.CHAMBER);
        }

        Chord add(int tone) { return new Chord(anchor, heard | tone, started); }

        int count() { return Integer.bitCount(heard); }

        boolean complete() { return heard == 7; }

        String missing() {
            return (heard & 1) == 0 ? "basalt" : (heard & 2) == 0 ? "calcite" : "amethyst";
        }
    }
}
