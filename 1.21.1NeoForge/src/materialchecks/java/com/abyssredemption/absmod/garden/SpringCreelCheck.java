package com.abyssredemption.absmod.garden;

import static com.abyssredemption.absmod.garden.SpringCreel.Heat.*;
import static net.minecraft.world.item.Items.*;

import net.minecraft.core.BlockPos;

/** Deterministic server-clock boundaries that cannot be pressed exactly by a client. */
public final class SpringCreelCheck {
    private SpringCreelCheck() {}

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    public static void run() {
        long time = 51500;
        var pond = new BlockPos(-20, 70, 41);
        var other = pond.east(3);
        var a = new SpringCreel();
        var b = new SpringCreel();
        check(a.empty(time) && !a.spend(COD, time), "Empty or unpaid gift");
        for (var junk : new net.minecraft.world.item.Item[]{BOWL, STRING, COOKED_COD, COOKED_SALMON})
            check(!a.recordFish(junk, pond, time) && a.empty(time), "Unqualified item " + junk);
        var cursor = pond.mutable();
        check(!a.recordFish(COD, cursor, time), "First fish");
        cursor.move(3, 0, 0);
        check(a.canCook(COD, pond, time) && !a.canCook(COD, other, time), "Immutable spring");
        check(b.empty(time) && !b.canCook(COD, pond, time), "Cross-player leak");
        check(a.seconds(COD, time - 1) == 0 && !a.spend(COD, time - 1), "Clock rollback");
        check(a.seconds(COD, time) == 300 && a.seconds(COD, time + 19) == 300
                && a.seconds(COD, time + 20) == 299 && a.seconds(COD, time + 5999) == 1, "Remaining seconds");
        check(a.canStart(COD, pond, time + 5939) && !a.canStart(COD, pond, time + 5940)
                && !a.canStart(COD, other, time), "Allow enough time for heat");
        check(a.canCook(COD, pond, time + 5999) && !a.canCook(COD, pond, time + 6000)
                && !a.spend(COD, time + 6000) && a.empty(time + 6000), "Five minute deadline");
        check(SpringCreel.heat(time, time - 1) == EXPIRED && SpringCreel.heat(time, time) == WARMING
                && SpringCreel.heat(time, time + 59) == WARMING && SpringCreel.heat(time, time + 60) == READY
                && SpringCreel.heat(time, time + 299) == READY && SpringCreel.heat(time, time + 300) == EXPIRED,
                "Three and fifteen second boundaries");
        time += 6000;
        check(!a.recordFish(COD, pond, time) && !a.recordFish(COD, pond, time + 5999)
                && a.pairSeconds(time + 5999) == 1 && a.seconds(COD, time + 5999) == 300,
                "Duplicate refreshes cooking only");
        time += 6000;
        check(!a.recordFish(SALMON, pond, time) && a.recordFish(PUFFERFISH, pond, time + 5999)
                && a.pairSeconds(time + 5999) == 0 && !a.spend(PUFFERFISH, time + 5999), "Pair and reset");
        check(!b.recordFish(TROPICAL_FISH, pond, time) && !b.recordFish(SALMON, other, time + 1)
                && b.recordFish(COD, other, time + 2) && !b.canCook(TROPICAL_FISH, pond, time + 2),
                "Different heater starts another pair");
        check(b.spend(COD, time + 3) && !b.canCook(COD, other, time + 4) && !b.spend(COD, time + 4)
                && b.canCook(SALMON, other, time + 4) && b.spend(SALMON, time + 4) && b.empty(time + 4),
                "Single spends independent by species");
        check(!b.recordFish(COD, pond, time + 5) && !b.recordFish(COD, other, time + 6)
                && !b.canCook(COD, pond, time + 7) && b.canCook(COD, other, time + 7),
                "Latest catch displaces old heat source");
        System.out.println("SPRING_CREEL_PASS warm=60 deadline=300 window=6000 players=2");
    }
}
