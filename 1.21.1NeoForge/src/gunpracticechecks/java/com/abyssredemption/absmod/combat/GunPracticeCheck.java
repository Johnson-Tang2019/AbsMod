package com.abyssredemption.absmod.combat;

import java.util.UUID;

import static com.abyssredemption.absmod.combat.GunRules.*;

/** Standalone Java 21 checks against the exact server state machine, without game or TaCZ dependencies. */
public final class GunPracticeCheck {
    private static final UUID A = new UUID(11, 23);
    private static final UUID B = new UUID(12, 23);
    private static final UUID C = new UUID(13, 23);

    private static void check(boolean ok, String test) {
        if (!ok) throw new AssertionError(test);
    }

    private static Run opened() {
        Run run = new Run();
        check(hit(run, A, 0) == 0, "first hit only opens");
        return run;
    }

    private static int hit(Run run, UUID target, long now) {
        return run.hit(run.shoot(now), target, now);
    }

    private static void cadence() {
        for (int gap = 1; gap <= 100; gap++) {
            check(hit(opened(), A, gap) == (gap >= 8 && gap <= 24 ? TEMPO : 0), "rate");
            check(hit(opened(), B, gap) == (gap <= 40 ? SWITCH : 0), "transfer");
        }
        var miss = opened();
        miss.shoot(5);
        check(hit(miss, A, 15) == 0, "miss between taps");
        var delayed = new Run();
        var start = delayed.shoot(10);
        check(delayed.hit(start, A, 15) == 0, "first impact");
        check(delayed.hit(delayed.shoot(17), A, 24) == 0, "cadence uses launch ticks");
        check(delayed.hit(delayed.shoot(25), A, 28) == TEMPO, "cadence may use new pair");
        for (UUID mid : new UUID[]{A, B, C}) for (UUID last : new UUID[]{A, B, C}) {
            for (int firstGap = 1; firstGap <= 84; firstGap++) for (int secondGap = 1; secondGap <= 84; secondGap++) {
                var run = opened();
                hit(run, mid, firstGap);
                int result = hit(run, last, firstGap + secondGap);
                boolean loop = A.equals(last) && !mid.equals(last) && firstGap + secondGap <= 80;
                check(((result & LOOP) != 0) == loop, "adjacent A-B-A");
                check(((result & SWITCH) != 0) == (!mid.equals(last) && secondGap <= 40), "adjacent switch");
            }
        }
    }

    private static void ownership() {
        var alice = opened();
        var bob = opened();
        var round = alice.shoot(10);
        check(alice.shoot(10) == round, "one shot tick");
        check(bob.hit(round, B, 10) == 0, "other owner cannot claim");
        check(alice.hit(round, B, 10) == SWITCH, "right owner still can");
        check(alice.hit(round, A, 11) == 0 && alice.loopTicks(12) == 68, "split or piercing");
        check(hit(bob, B, 12) == SWITCH && bob.loopTicks(12) == 68, "other owner independent");
        check(hit(new Run(), A, 1) == 0, "new session");
        check(new Run().hit(alice.shoot(40), A, 40) == 0, "old epoch");
        var ordering = opened();
        var slow = ordering.shoot(10);
        check(hit(ordering, B, 12) == SWITCH && ordering.hit(slow, A, 13) == 0, "out of order");
        var stale = opened();
        check(stale.hit(stale.shoot(1), A, 42) == 0 && stale.startTicks(42) == 58, "flight expiry");
        var bad = opened();
        check(bad.shoot(-1) == null && bad.hit(null, B, 1) == 0, "bad shot");
        check(bad.hit(bad.shoot(10), B, 9) == 0 && bad.startTicks(10) == 90, "before launch");
        var together = opened();
        var first = together.shoot(1);
        var second = together.shoot(2);
        check(together.hit(first, B, 3) == SWITCH && together.hit(second, A, 3) == 0, "same tick impacts");
    }

    private static void reloads() {
        for (int before = 0; before <= 40; before++) for (int after = -1; after <= 40; after++) {
            for (int delay : new int[] {3, 100, 101}) {
                var run = opened();
                run.begin(delay, before);
                run.observe(delay + 1, true);
                boolean loaded = before > 0 && after > before && delay <= 100;
                int expected = loaded ? RELOAD | (before <= 3 ? RESERVE : 0) : 0;
                check(run.finish(delay + 15, after) == expected, "ammo, growth and start boundaries");
                check(run.finish(delay + 16, after) == 0, "finish replay");
                check(hit(run, B, delay + 75) == (loaded ? FOLLOW : 0), "follow on last tick");
                check((hit(run, A, delay + 76) & FOLLOW) == 0, "one follow");
            }
        }
        var noShot = new Run();
        noShot.begin(1, 3);
        noShot.observe(5, true);
        check(noShot.finish(10, 24) == 0, "no qualifying hit");
        var interrupted = opened();
        interrupted.begin(2, 2);
        interrupted.observe(3, true);
        interrupted.observe(4, false);
        check(!interrupted.pending(4) && interrupted.finish(5, 24) == 0, "interrupted");
        var unwitnessed = opened();
        unwitnessed.begin(4, 3);
        check(unwitnessed.finish(20, 24) == 0, "event without real loading");
        var cancelled = opened();
        cancelled.begin(5, 1);
        cancelled.observe(6, false);
        cancelled.observe(7, true);
        check(cancelled.finish(20, 24) == 0, "start cancelled");
        var expired = opened();
        expired.begin(6, 1);
        expired.observe(7, true);
        check(expired.finish(207, 24) == 0, "reload expiry");
        var raced = opened();
        var old = raced.shoot(1);
        raced.begin(3, 2);
        raced.observe(4, true);
        check(raced.finish(20, 20) == (RELOAD | RESERVE), "partial refill");
        check(raced.hit(old, C, 21) == 0 && raced.followTicks(21) == 59, "old shot not a follow");
        check(hit(raced, C, 81) == 0, "follow expired");
        var fresh = opened();
        fresh.begin(6, 2);
        fresh.observe(7, true);
        fresh.shoot(8);
        check(fresh.finish(9, 24) == 0, "shot interrupts");
        var again = opened();
        again.begin(6, 2);
        again.observe(7, true);
        again.finish(9, 24);
        check(hit(again, B, 9) == 0, "same tick as completion");
        check((hit(again, B, 13) & FOLLOW) != 0, "fresh post-reload shot");
    }

    public static void main(String[] args) {
        cadence();
        ownership();
        reloads();
        System.out.println("GUN_PRACTICE OK 63504 target sequences / 5166 reload cases / timing / isolation / replays");
    }
}
