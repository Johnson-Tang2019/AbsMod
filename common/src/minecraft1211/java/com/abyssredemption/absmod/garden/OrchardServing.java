package com.abyssredemption.absmod.garden;

import java.util.Objects;

/** A harvest opens a single serving. All times are measured on the server clock. */
final class OrchardServing<I, P> {
    static final int WINDOW_TICKS = 300 * 20;
    static final int EFFECT_TICKS = 90 * 20;

    enum Dish { CORDIAL, TART }
    record Result(Dish dish, boolean spring) {}

    private final long harvested;
    private long last;
    private boolean spent;
    private I held;
    private P pool;
    private Dish dish;
    private long started;

    OrchardServing(long tick) {
        harvested = last = tick;
    }

    int seconds(long tick) {
        if (spent || harvested < 0 || tick < last || tick - harvested >= WINDOW_TICKS) {
            spent = true;
            cancel();
            return 0;
        }
        last = tick;
        return (int) ((WINDOW_TICKS - (tick - harvested) + 19) / 20);
    }

    void begin(long tick, I stack, Dish meal, P spring) {
        cancel();
        if (seconds(tick) == 0 || stack == null || meal == null) return;
        started = tick;
        held = stack;
        dish = meal;
        pool = meal == Dish.CORDIAL ? spring : null;
    }

    void cancel() {
        held = null;
        pool = null;
        dish = null;
    }

    boolean drinkingInSpring() {
        return held != null && pool != null;
    }

    void observe(I using, P spring) {
        if (using != held) cancel();
        else if (!Objects.equals(pool, spring)) pool = null;
    }

    Result finish(long tick, I using, P spring, boolean consumed) {
        if (seconds(tick) == 0 || held == null || held != using || tick <= started || !consumed) {
            cancel();
            return null;
        }
        observe(using, spring);
        Result result = new Result(dish, pool != null);
        spent = true;
        cancel();
        return result;
    }
}
