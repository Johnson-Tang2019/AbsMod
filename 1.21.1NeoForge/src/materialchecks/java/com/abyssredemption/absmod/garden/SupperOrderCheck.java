package com.abyssredemption.absmod.garden;

import static com.abyssredemption.absmod.garden.SupperOrder.Food.*;

import com.abyssredemption.absmod.garden.SupperOrder.Finish;
import com.abyssredemption.absmod.garden.SupperOrder.Food;
import java.util.UUID;

/** Deterministic server-tick and consumption checks for one serving per diner. */
public final class SupperOrderCheck {
    private static final long SERVED = 4_000_000_000L;
    private static final UUID CAT = new UUID(1, 2);
    private static final UUID OTHER = new UUID(1, 3);
    private static final Object STACK = new Object();

    private SupperOrderCheck() {}

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static void deadlines() {
        var order = new SupperOrder<>(COD, SERVED);
        check(order.seconds(SERVED) == 300 && order.seconds(SERVED + 19) == 300
                && order.seconds(SERVED + 20) == 299 && order.seconds(SERVED + 5999) == 1,
                "Plate rounds remaining ticks up");
        check(order.begin(SERVED + 5999, COD, STACK)
                && order.finish(SERVED + 6000, STACK, true, 0, CAT) == null
                && !order.readyForDrink() && order.seconds(SERVED + 6000) == 0,
                "Starting before the plate expires cannot extend it");

        var last = new SupperOrder<>(SALMON, SERVED);
        long eaten = SERVED + 5999;
        check(last.begin(eaten - 32, SALMON, STACK)
                && new Finish(SALMON, false, false, null).equals(last.finish(eaten, STACK, true, 0, CAT)),
                "Last valid plate tick");
        check(last.seconds(eaten) == 120 && last.seconds(eaten + 19) == 120
                && last.seconds(eaten + 20) == 119 && last.seconds(eaten + 2399) == 1,
                "Drink starts at the fish finish tick");
        check(last.begin(eaten + 2399, TEA, STACK)
                && last.finish(eaten + 2400, STACK, true, 0, CAT) == null
                && !last.readyForDrink() && !last.begin(eaten + 2400, CORDIAL, STACK),
                "Drink deadline is exclusive");
        check(SupperOrder.EFFECT_TICKS == 1200, "One minute serving effect");

        var rolled = new SupperOrder<>(COD, SERVED);
        check(rolled.begin(SERVED + 1, COD, STACK) && rolled.seconds(SERVED + 12) == 300
                && rolled.seconds(SERVED + 11) == 0 && rolled.finish(SERVED + 32, STACK, true, 0, CAT) == null
                && !rolled.begin(SERVED + 33, COD, STACK), "Rollback invalidates an active plate permanently");
        check(new SupperOrder<>(COD, -1).seconds(0) == 0, "Invalid start tick");
    }

    private static void interruptions() {
        var order = new SupperOrder<String>(COD, SERVED);
        String held = new String("cod");
        String copy = new String("cod");
        check(!order.begin(SERVED, TEA, held) && !order.begin(SERVED, CORDIAL, held)
                && !order.begin(SERVED, SALMON, held) && !order.begin(SERVED, null, held)
                && !order.begin(SERVED, COD, null)
                && order.finish(SERVED, held, true, 1, CAT) == null, "Require the served species first");
        check(order.begin(SERVED, COD, held) && order.finish(SERVED, held, true, 1, CAT) == null,
                "Same-tick consumption");
        check(order.begin(SERVED + 1, COD, held) && order.finish(SERVED + 2, copy, true, 1, CAT) == null
                && order.finish(SERVED + 3, held, true, 1, CAT) == null, "Equal stack replacement and replay");
        check(order.begin(SERVED + 4, COD, held) && order.finish(SERVED + 5, held, false, 1, CAT) == null
                && !order.readyForDrink() && order.diner() == null, "Unpaid bite leaves no state");
        check(order.begin(SERVED + 6, COD, held), "Begin interrupted bite");
        order.cancel();
        check(order.finish(SERVED + 7, held, true, 1, CAT) == null
                && order.begin(SERVED + 8, COD, held) && !order.begin(SERVED + 9, TEA, held)
                && order.finish(SERVED + 10, held, true, 1, CAT) == null
                && order.seconds(SERVED + 20) == 299, "Stop or restart cancels the bite without renewing time");

        long eaten = SERVED + 52;
        check(order.begin(SERVED + 20, COD, held) && order.finish(eaten, held, true, 2, OTHER) != null
                && !order.begin(eaten, COD, held) && !order.begin(eaten, SALMON, held)
                && order.begin(eaten, TEA, held), "Retry and refuse a second main course");
        order.cancel();
        check(order.finish(eaten + 1, held, true, 1, CAT) == null
                && order.begin(eaten + 2, TEA, held) && order.finish(eaten + 3, held, false, 1, CAT) == null
                && order.readyForDrink() && OTHER.equals(order.diner()) && order.seconds(eaten + 20) == 119,
                "Cancelled or unpaid drinks preserve the original diner and deadline");
        check(order.begin(eaten + 21, CORDIAL, held)
                && new Finish(CORDIAL, true, true, "cod_cordial").equals(order.finish(eaten + 53, held, true, 2, OTHER)),
                "A different drink can be retried");
    }

    private static void pairing(Food fish, Food drink, String key) {
        // Day zero is valid. Missing light uses -1. Equal UUIDs may be separate objects.
        long[] lights = {-1, 0, 1};
        UUID[] cats = {null, CAT, OTHER};
        for (long start : lights) for (long end : lights) {
            for (UUID first : cats) for (UUID second : cats) {
                var order = new SupperOrder<>(fish, SERVED);
                long eaten = SERVED + 32;
                check(order.fish() == fish && order.begin(SERVED, fish, STACK)
                        && new Finish(fish, false, false, null).equals(order.finish(eaten, STACK, true, start, first))
                        && order.readyForDrink(), "Fish does not settle " + key);
                UUID guest = second == null ? null : UUID.fromString(second.toString());
                long finish = eaten + 2399;
                check(order.begin(finish - 32, drink, STACK), "Last drink " + key);
                var result = order.finish(finish, STACK, true, end, guest);
                var expected = new Finish(drink, start >= 0 && start == end, first != null && first == second, key);
                check(expected.equals(result), "Expected " + expected + " but received " + result);
                check(order.seconds(finish) == 0 && !order.readyForDrink()
                        && !order.begin(finish, drink, STACK)
                        && order.finish(finish + 1, STACK, true, end, guest) == null, "Single payment " + key);
            }
        }
    }

    private static void independentOrders() {
        var a = new SupperOrder<>(COD, SERVED);
        var b = new SupperOrder<>(SALMON, SERVED);
        check(a.begin(SERVED, COD, STACK) && b.begin(SERVED, SALMON, STACK), "Two plates at the same tick");
        b.cancel();
        check(a.finish(SERVED + 32, STACK, true, 0, CAT) != null
                && b.finish(SERVED + 32, STACK, true, 0, OTHER) == null
                && a.readyForDrink() && !b.readyForDrink() && b.diner() == null, "Independent cancellation");
        check(b.begin(SERVED + 33, SALMON, STACK) && b.finish(SERVED + 65, STACK, true, 0, OTHER) != null
                && a.seconds(SERVED + 2432) == 0 && b.seconds(SERVED + 2432) == 2
                && b.begin(SERVED + 2432, TEA, STACK)
                && new Finish(TEA, true, false, "salmon_tea").equals(b.finish(SERVED + 2464, STACK, true, 0, CAT)),
                "First order expires while the other still has time and a different cat");
    }

    public static void run() {
        deadlines();
        interruptions();
        pairing(COD, TEA, "cod_tea");
        pairing(COD, CORDIAL, "cod_cordial");
        pairing(SALMON, TEA, "salmon_tea");
        pairing(SALMON, CORDIAL, "salmon_cordial");
        independentOrders();
        System.out.println("SUPPER_ORDER_PASS plate=6000 drink=2400 pairings=4 guestLightCases=324 players=2");
    }
}
