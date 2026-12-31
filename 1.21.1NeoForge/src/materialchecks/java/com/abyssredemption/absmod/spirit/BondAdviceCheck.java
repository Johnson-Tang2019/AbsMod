package com.abyssredemption.absmod.spirit;

import static com.abyssredemption.absmod.spirit.BondAdvice.Step.*;

/** Offline checks. No game thread, saves or simulated reward grants. */
public final class BondAdviceCheck {
    private static int checks;
    private static void expect(boolean ok, String label) {
        ++checks;
        if (!ok) throw new AssertionError(label);
    }

    private static void stageGates() {
        expect(!BondAdvice.needed(false, false, -1, 25), "foreign or invalid soul");
        expect(!BondAdvice.needed(true, false, 100, 25), "one upgrade has already committed");
        expect(!BondAdvice.needed(false, false, 0, 0), "normal IX and dark VIII have no next requirement");
        expect(!BondAdvice.needed(false, true, 10, 250), "mirror trial has priority");
        expect(BondAdvice.needed(false, false, 2499, 250), "mirror cleared but still short");
        expect(BondAdvice.needed(false, false, 100, 25), "normal II to III");
        expect(BondAdvice.needed(false, false, 100, 12), "dark II to III");
        expect(!BondAdvice.needed(false, false, 120, 12), "dark III ready");
        expect(BondAdvice.needed(false, false, 249, 25), "normal III 24.9");
        expect(!BondAdvice.needed(false, false, 250, 25), "normal III ready");
        expect(BondAdvice.NONE.step() == HIDDEN, "empty preview");
        expect(BondAdvice.FIRST.step() == MANIFEST, "never initialized");
        expect(BondAdvice.UNKNOWN.step() == UNKNOWN && !BondAdvice.UNKNOWN.available(), "ledger unreadable");
    }

    private static void archivedDay() {
        var old = BondAdvice.daily(44534, 1, true, true, false, true, true, false, 3, 20, 0, 0);
        expect(old.step() == BATH, "archived 1798734715546 still has one bath");
        expect(old.shortWalk() && old.walkingSeconds() == 299 && old.secondsLeft() == 174, "walk cannot fit today");
        expect(old.follow() == 3 && old.combat() == 0 && old.talked() && old.gifted() && !old.bathed(), "stored day");
        var done = BondAdvice.daily(44634, 1, true, true, false, true, true, true, 3, 20, 0, 0);
        expect(done.step() == PREPARE && done.bathed(), "do not repeat bath or recommend peaceful fighting");
        var last = BondAdvice.daily(47901, 1, true, true, false, true, true, false, 3, 20, 0, 0);
        expect(last.step() == PREPARE && last.secondsLeft() == 5 && last.shortBath(), "99 ticks do not fit 100 even if rounded up");
        var lastChance = BondAdvice.daily(47900, 1, true, true, false, true, true, false, 3, 20, 0, 0);
        expect(lastChance.step() == BATH, "100 tick lower bound; time to leave inventory not guaranteed");
        // The caller receives Day.empty from BladeGrowthStore.day on a strictly later day.
        var tomorrow = BondAdvice.daily(48000, 2, true, true, false, false, false, false, 0, 0, 0, 0);
        expect(tomorrow.step() == TALK && tomorrow.follow() == 0 && tomorrow.combat() == 0, "fresh day");
        expect(!tomorrow.shortWalk() && tomorrow.walkingSeconds() == 300 && tomorrow.secondsLeft() == 1200, "partial progress expires");
        var reverse = BondAdvice.daily(23999, 1, true, true, false, true, true, true, 3, 20, 0, 0);
        expect(reverse.rewound() && !reverse.locked() && !reverse.shortWalk() && reverse.step() == WALK, "rewind keeps earned credits");
        var frozen = BondAdvice.daily(47999, 1, false, true, false, true, true, false, 3, 20, 0, 0);
        expect(frozen.locked() && frozen.secondsLeft() == 0 && !frozen.shortWalk() && frozen.step() == BATH, "no automatic midnight");
        var both = BondAdvice.daily(23999, 1, false, true, false, true, true, true, 4, 0, 4, 0);
        expect(both.locked() && both.rewound() && both.step() == REST, "both calendar caveats");
    }

    private static void choices() {
        var gift = BondAdvice.daily(48000, 2, true, false, true, true, false, false, 0, 0, 0, 0);
        expect(gift.step() == GIFT, "use cod already in the pack");
        var water = BondAdvice.daily(48000, 2, true, false, false, true, false, false, 0, 0, 0, 0);
        expect(water.step() == BATH, "cod not on hand");
        var fish = BondAdvice.daily(48000, 2, true, false, false, true, false, true, 4, 0, 4, 0);
        expect(fish.step() == GIFT, "one gift remains");
        var walk = BondAdvice.daily(48000, 2, true, false, true, true, true, true, 3, 5990, 3, 9);
        expect(walk.step() == WALK && walk.walkingSeconds() == 1, "round up half-second sample");
        var hunt = BondAdvice.daily(48000, 2, true, false, true, true, true, true, 4, 0, 3, 9);
        expect(hunt.step() == HUNT && hunt.uniqueTargets() == 1, "only one new target left");
        var safe = BondAdvice.daily(48000, 2, true, true, true, true, true, true, 4, 0, 3, 9);
        expect(safe.step() == REST, "no peaceful combat suggestion");
        var all = BondAdvice.daily(48000, 2, true, false, true, true, true, true, 4, 0, 4, 0);
        expect(all.step() == REST && !all.shortWalk(), "daily maxima");
        var shortDay = BondAdvice.daily(71981, 2, true, false, false, true, true, true, 3, 5990, 0, 0);
        expect(shortDay.shortWalk() && shortDay.step() == HUNT, "fresh manifestation needs a position sample");
    }

    private static void menuBounds() {
        for (int walk = 0; walk < 6000; walk += 10) {
            for (int hits = 0; hits < 10; ++hits) {
                var view = BondAdvice.daily(44000, 1, true, false, false, true, true, true, 3, walk, 3, hits);
                var copy = new BondAdvice((short) view.flags(), (short) view.followTicks(),
                        (short) view.combatHits(), (short) view.secondsLeft());
                expect(copy.equals(view) && copy.follow() == 3 && copy.combat() == 3, "signed menu data");
                expect(copy.walkingSeconds() == (6019 - walk) / 20 && copy.uniqueTargets() == 10 - hits, "remaining units");
            }
        }
    }

    public static void run() {
        stageGates();
        archivedDay();
        choices();
        menuBounds();
        System.out.println("Bond advice checks passed: " + checks);
    }
}
