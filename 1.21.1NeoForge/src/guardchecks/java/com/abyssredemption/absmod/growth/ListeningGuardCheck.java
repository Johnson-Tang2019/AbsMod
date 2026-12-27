package com.abyssredemption.absmod.growth;

/** Pure checks for production timing, horizontal facing, partial reduction and damage-frame identity. */
public final class ListeningGuardCheck {
    private ListeningGuardCheck() {}

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void clocks() {
        long start = 6_000_000_000L;
        for (int offset = -1; offset <= 202; offset++) {
            long now = start + offset;
            require(GuardRules.acceptsUse(start, now, 4, 4) == (offset >= 0 && offset <= 3), "proof clock");
            require(!GuardRules.acceptsUse(start, now, 1, 4), "wrong slot");
            require(!GuardRules.acceptsUse(start, now, 9, 9), "out of range");
            require(!GuardRules.acceptsUse(start, now, -1, -1), "negative slot");
            require((GuardRules.remaining(start, now, GuardRules.STANCE_TICKS) > 0)
                    == (offset >= 0 && offset < 6), "stance clock");
            require((GuardRules.remaining(start, now, GuardRules.COOLDOWN_TICKS) > 0)
                    == (offset >= 0 && offset < 40), "cooldown");
            require((GuardRules.remaining(start, now, GuardRules.ANSWER_TICKS) > 0)
                    == (offset >= 0 && offset < 60), "pursuit");
            require(GuardRules.sidestep(start, now) == (offset >= 6 && offset < 60), "step clock");
            require(GuardRules.consecutive(start, now) == (offset > 0 && offset <= 200), "streak");
        }
        for (int day = -1; day <= 1; ++day) {
            for (int t = 0; t < 24000; t++) {
                require(GuardRules.night(24000L * day + t) == (13000 <= t && t < 23000), "night clock");
            }
        }
    }

    private static void directions() {
        for (int yaw = -360; yaw <= 360; yaw += 15) {
            for (int offset = -180; offset <= 180; offset++) {
                double bearing = Math.toRadians(yaw + offset);
                double dx = -Math.sin(bearing), dz = Math.cos(bearing);
                require(GuardRules.frontal(yaw, dx, 0, dz) == (Math.abs(offset) <= 60), "wrong facing");
                require(!GuardRules.frontal(yaw, dx, 3.5, dz), "vertical range");
            }
        }
        require(GuardRules.frontal(0, 0, 0, 3.5), "exact reach");
        require(!GuardRules.frontal(0, 0, 0, 3.50001), "outside reach");
        require(!GuardRules.frontal(0, 0, 3, 0), "no horizontal bearing");
        require(!GuardRules.frontal(Float.NaN, 0, 0, 1), "invalid yaw");
        require(!GuardRules.frontal(0, Double.NaN, 0, 1), "invalid position");
    }

    private static void damage() {
        for (float before : new float[] { .01F, 1F, 4F, 8F, 20F, 80F, 2048F }) {
            float after = GuardRules.reduce(before);
            require(Math.abs(after / before - .55F) < 1.0e-6F, "partial reduction");
            require(after > 0 && after < before, "positive damage preserved");
            require(GuardRules.applied(before, after, 0, true, false), "health");
            require(GuardRules.applied(before, 0, after, false, true), "absorption only");
            require(GuardRules.applied(before, after / 2, after / 2, true, true), "both");
            require(!GuardRules.applied(before, after, 0, false, false), "no health loss");
            require(!GuardRules.applied(before, 0, after, false, false), "no absorption loss");
            require(!GuardRules.applied(before, 0, 0, true, true), "cancelled");
            require(!GuardRules.applied(before, before, 0, true, false), "overridden reduction");
        }
        require(GuardRules.reduce(0) == 0 && GuardRules.reduce(-1) == -1, "nonpositive input");
        require(GuardRules.reduce(Float.MIN_VALUE) > 0, "underflow immunity");
        require(!GuardRules.applied(9, Float.NaN, 0, true, true), "invalid loss");
        var outer = new Object();
        var nested = new Object();
        var source = new Object();
        require(GuardRules.matches(outer, outer, source, source, 200, 200), "same frame");
        require(!GuardRules.matches(outer, nested, source, source, 200, 200), "nested same source");
        require(!GuardRules.matches(outer, outer, source, new Object(), 200, 200), "other source");
        require(!GuardRules.matches(outer, outer, source, source, 200, 201), "late damage");
        require(!GuardRules.matches(null, null, source, source, 200, 200), "outside damage");
    }

    public static void main(String[] args) {
        clocks();
        directions();
        damage();
        System.out.println("LISTENING_GUARD_RULES_OK clocks=204 dayTicks=72000 bearings=17689 frames=5");
    }
}
