package com.abyssredemption.absmod.growth;

/** Proposed timing and damage rules. Coordinates and yaw come from the server player. */
final class GuardRules {
    static final int STANCE_TICKS = 6, COOLDOWN_TICKS = 40, ANSWER_TICKS = 60;
    static final int STREAK_TICKS = 200;
    private static final double REACH = 3.5;

    private GuardRules() {}

    static int remaining(long started, long now, int duration) {
        long elapsed = now - started;
        return elapsed < 0 || elapsed >= duration ? 0 : duration - (int) elapsed;
    }

    static boolean night(long dayTime) {
        long time = Math.floorMod(dayTime, 24000L);
        return time >= 13000L && time < 23000L;
    }

    static boolean sidestep(long stepped, long now) {
        long age = now - stepped;
        return age >= STANCE_TICKS && age < MineralStepRules.FOLLOW_UP_TICKS;
    }

    static boolean consecutive(long previous, long now) {
        long age = now - previous;
        return age > 0 && age <= STREAK_TICKS;
    }

    static boolean acceptsUse(long observed, long now, int requested, int selected) {
        return requested >= 0 && requested < 9 && requested == selected && remaining(observed, now, 4) > 0;
    }

    static boolean frontal(float yaw, double dx, double dy, double dz) {
        double horizontal = dx * dx + dz * dz;
        if (horizontal < 1.0e-8 || !Double.isFinite(horizontal) || !Double.isFinite(dy)
                || !Float.isFinite(yaw) || horizontal + dy * dy > REACH * REACH) return false;
        double angle = Math.toRadians(yaw % 360);
        double dot = dz * Math.cos(angle) - dx * Math.sin(angle);
        return dot >= .5 * Math.sqrt(horizontal) - 1.0e-10;
    }

    static float reduce(float damage) {
        if (!Float.isFinite(damage) || damage <= 0) return damage;
        float reduced = damage * .55F;
        return reduced > 0 ? reduced : damage;
    }

    /** A source may be reused for nested damage. Only the same non-null frame can close a pending hit. */
    static boolean matches(Object savedFrame, Object frame, Object savedSource, Object source, long before, long now) {
        return savedFrame != null && savedFrame == frame && savedSource == source && before == now;
    }

    static boolean applied(float before, float hit, float absorbed, boolean healthFell, boolean absorptionFell) {
        return Float.isFinite(hit) && Float.isFinite(absorbed) && hit >= 0 && absorbed >= 0
                && hit + absorbed < before && (hit > 0 && healthFell || absorbed > 0 && absorptionFell);
    }
}
