package com.abyssredemption.absmod.combat;

/** PROPOSED personal practice timings in server ticks. No clocks or targets are persisted. */
final class RangedRules {
    static final int MIDDLE = 12, FAR = 24;
    static final int STEP = 3, FOLD_WINDOW = 80;
    static final int RANGE_WINDOW = 600, CLOSE_WINDOW = 240, REVERSE_WINDOW = 200;
    static final int NEAR_BIT = 1, MIDDLE_BIT = 2, FAR_BIT = 4, COMPLETE = 7;
    static final int LEFT_BIT = 1, RIGHT_BIT = 2, FOLDED = 4, REVERSED = 8;
    static final int RESULT_TICKS = 40;
    static final int MAX_DISTANCE = 85_000_000;

    private RangedRules() {}

    static boolean within(long start, long now, int limit) {
        return start >= 0 && now >= start && now - start <= limit;
    }

    static int left(long start, long now, int limit) {
        return within(start, now, limit) ? limit - (int) (now - start) : 0;
    }

    static int band(double horizontal) {
        if (!Double.isFinite(horizontal) || horizontal < 0 || horizontal > MAX_DISTANCE) return 0;
        return horizontal < MIDDLE ? NEAR_BIT : horizontal < FAR ? MIDDLE_BIT : FAR_BIT;
    }

    record Bow(long started, long lastFar, long hit, int mask, int range, boolean closedIn) {
        static final Bow EMPTY = new Bow(-1, -1, -1, 0, 0, false);

        Bow add(long now, double distance) {
            int band = band(distance);
            if (band == 0 || now < 0 || now <= hit) return this;
            boolean start = mask == COMPLETE || !within(started, now, RANGE_WINDOW);
            boolean close = band == NEAR_BIT && within(lastFar, now, CLOSE_WINDOW) && now > lastFar;
            long far = band == FAR_BIT ? now : close ? -1 : lastFar;
            return new Bow(start ? now : started, far, now, start ? band : mask | band, (int) distance, close);
        }

        int visibleMask(long now) {
            boolean visible = mask == COMPLETE ? within(hit, now, RESULT_TICKS) : within(started, now, RANGE_WINDOW);
            return visible ? mask : 0;
        }

        int rangeTicks(long now) { return mask == COMPLETE ? 0 : left(started, now, RANGE_WINDOW); }
        int closeTicks(long now) { return left(lastFar, now, CLOSE_WINDOW); }
    }

    /** Facing south, east is to the left. Positive is the right side for every horizontal facing. */
    static double side(double deltaX, double deltaZ, double facingX, double facingZ) {
        return deltaZ * facingX - deltaX * facingZ;
    }

    /** Round toward zero so the HUD never claims a three-block sidestep at 2.99 blocks. */
    static int tenths(double signed) {
        return Double.isFinite(signed) ? (int) (signed * 10) : 0;
    }

    record Fold(long tick, int side, int distance, boolean reversed) {
        static final Fold EMPTY = new Fold(-1, 0, 0, false);

        Fold add(long now, double sideways) {
            if (now <= tick || now < 0 || !Double.isFinite(sideways)
                    || Math.abs(sideways) < STEP || Math.abs(sideways) > MAX_DISTANCE) return this;
            int bit = sideways < 0 ? LEFT_BIT : RIGHT_BIT;
            return new Fold(now, bit, tenths(sideways), side != bit && within(tick, now, REVERSE_WINDOW));
        }

        int direction(long now) { return within(tick, now, REVERSE_WINDOW) ? side : 0; }
        int reverseTicks(long now) { return left(tick, now, REVERSE_WINDOW); }
        boolean justFolded(long now) { return within(tick, now, RESULT_TICKS); }
    }
}
