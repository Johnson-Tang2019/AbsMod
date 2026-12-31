package com.abyssredemption.absmod.garden;

import java.util.UUID;

/** A single personal two-course supper. All timestamps use Overworld game ticks. */
final class SupperOrder<I> {
    static final int PLATE_TICKS = 5 * 60 * 20;
    static final int DRINK_TICKS = 2 * 60 * 20;
    static final int EFFECT_TICKS = 60 * 20;

    enum Food {
        COD,
        SALMON,
        TEA,
        CORDIAL
    }

    record Finish(Food food, boolean lantern, boolean cat, String combination) {}

    private final Food fish;
    private long course, last, started;
    private Food eating;
    private I original;
    private UUID diner;
    private boolean drank, ate;
    private long lanternDay;

    SupperOrder(Food fish, long now) {
        if (fish != Food.COD && fish != Food.SALMON)
            throw new IllegalArgumentException("Missing fish");
        this.fish = fish;
        course = last = now;
    }

    Food fish() {
        return fish;
    }

    boolean readyForDrink() {
        return ate && !drank;
    }

    int seconds(long now) {
        int limit = ate ? DRINK_TICKS : PLATE_TICKS;
        if (drank || course < 0 || now < last || now - course >= limit) {
            drank = true;
            cancel();
            return 0;
        }
        last = now;
        return (int) ((limit - (now - course) + 19) / 20);
    }

    boolean begin(long now, Food food, I held) {
        cancel();
        if (held == null
                || seconds(now) == 0
                || !(ate ? food == Food.TEA || food == Food.CORDIAL : food == fish)) return false;
        started = now;
        eating = food;
        original = held;
        return true;
    }

    void cancel() {
        original = null;
        eating = null;
    }

    boolean sameNight(long day) {
        return readyForDrink() && day >= 0 && lanternDay == day;
    }

    UUID diner() {
        return diner;
    }

    Finish finish(long now, I held, boolean consumed, long light, UUID cat) {
        Food done = eating;
        boolean valid =
                seconds(now) > 0 && held != null && held == original && consumed && now > started;
        cancel();
        if (!valid) return null;
        if (!ate) {
            ate = true;
            course = now;
            diner = cat;
            lanternDay = light;
            return new Finish(done, false, false, null);
        }
        drank = true;
        String combo =
                (fish == Food.COD ? "cod" : "salmon") + (done == Food.TEA ? "_tea" : "_cordial");
        return new Finish(
                done, light >= 0 && lanternDay == light, diner != null && diner.equals(cat), combo);
    }
}
