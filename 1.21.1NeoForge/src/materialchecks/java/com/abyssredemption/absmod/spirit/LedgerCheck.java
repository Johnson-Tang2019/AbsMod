package com.abyssredemption.absmod.spirit;

import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BladeStage;
import java.util.List;
import java.util.UUID;

/** Pure in-memory contract checks using the compiled mod's actual day and route types. */
public final class LedgerCheck {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    public static void run() {
        UUID id = new UUID(1, 2);
        var book = new BladeGrowthStore();
        var before = new BladeGrowthStore.Day(id, 1, 20, 3, 4, 0, true, true, List.of(
                new UUID(2, 1), new UUID(2, 2), new UUID(2, 3), new UUID(2, 4)), false);
        book.put(before);
        book.setDirty(false);
        check(book.day(id, 1) == before && book.day(id, 0) == before, "retained or rolled back");
        var fresh = book.day(id, 2);
        check(fresh.walking() == 0 && fresh.follow() == 0 && fresh.hits() == 0 && fresh.combat() == 0, "clear remainders");
        check(fresh.targets().isEmpty() && !fresh.talked() && !fresh.gifted() && !fresh.bathed(), "clear limits");
        check(!book.isDirty() && book.day(id, 1) == before, "reading did not replace yesterday's data");
        check(book.day(new UUID(1, 3), 1).walking() == 0, "soul isolation");
        int routes = 0;
        for (var route : BladeRoute.values()) {
            int max = route == BladeRoute.NORMAL ? 9 : 8;
            for (int n = 1; n <= max; n++) {
                var stage = BladeStage.of(route, n);
                var next = stage.number() + 1;
                boolean accepts = stage.route().accepts(next);
                check(accepts == (n < max), "maximum stage");
                if (!accepts) continue;
                int required = ResonanceMenu.affection(route, next);
                check(BondAdvice.needed(false, false, required * 10 - 1, required), "deficient " + n);
                check(!BondAdvice.needed(false, false, required * 10, required), "ready " + n);
                check(!BondAdvice.needed(false, false, -1, required), "invalid or foreign " + n);
                if (next == 3) check(required == (route == BladeRoute.NORMAL ? 25 : 12), "II to III");
                if (next == 9) check(!BondAdvice.needed(false, true, 0, required), "uncleared mirror");
                routes++;
            }
        }
        check(routes == 15, "all 15 next-stage gates");
        System.out.println("Ledger rollover, soul isolation, 15 route gates and both caps passed.");
    }
}
