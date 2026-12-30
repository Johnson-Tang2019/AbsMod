package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.DuelWindow.Step;

/** Replays the server's event order with reference-sensitive weapon and projectile stand-ins. */
public final class DuelWindowCheck {
    private record Token(int value) {}
    private static final Token ITEM = new Token(1);
    private static final Token BULLET = new Token(2);
    private static final int SLOT = 4;
    // Game time is a long even though the result is a small relative duration.
    private static final long START = (long) Integer.MAX_VALUE + 100;
    private static final long LAND = START + 38;
    private static final long RESUME = START + 35;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void expect(DuelWindow<Token, Token> window, Step step, int ticks) {
        check(window.step() == step && window.ticks() == ticks,
                "Expected " + step + "/" + ticks + ", got " + window.step() + "/" + window.ticks());
    }

    private static void sample(DuelWindow<Token, Token> window, long when) {
        check(window.sample(when, ITEM, SLOT), "Lost live window at " + when + " in " + window.step());
    }

    private static void inactive(DuelWindow<Token, Token> window, long when) {
        expect(window, Step.IDLE, -1);
        check(!window.sample(when, ITEM, SLOT), "Original hand must not revive an invalidated window");
    }

    private static void secured(DuelWindow<Token, Token> window, long when, int ticks) {
        expect(window, Step.COMPLETE, ticks);
        check(!window.sample(when, ITEM, SLOT), "Duplicate hit in the winning tick");
        window.cancel();
        window.stars(when + 1, new Token(1), SLOT);
        window.shield(when + 2, ITEM, SLOT, 8);
        check(!window.sample(when + 3, ITEM, SLOT), "A second success could overwrite the first");
        expect(window, Step.COMPLETE, ticks);
    }

    private static DuelWindow<Token, Token> stars() {
        var window = new DuelWindow<Token, Token>();
        window.stars(START, ITEM, SLOT);
        expect(window, Step.STARS, -1);
        return window;
    }

    private static DuelWindow<Token, Token> landed() {
        var window = stars();
        sample(window, LAND);
        window.land(true);
        expect(window, Step.RETURN, -1);
        return window;
    }

    private static DuelWindow<Token, Token> shield() {
        var window = new DuelWindow<Token, Token>();
        window.shield(START, ITEM, SLOT, 8);
        expect(window, Step.MAGAZINE, -1);
        return window;
    }

    private static DuelWindow<Token, Token> loading() {
        var window = shield();
        sample(window, START + 2);
        window.beginReload(8);
        expect(window, Step.LOADING, -1);
        return window;
    }

    private static DuelWindow<Token, Token> waiting() {
        var window = loading();
        sample(window, START + 26);
        window.finishReload(28, true);
        expect(window, Step.WAIT, -1);
        return window;
    }

    private static DuelWindow<Token, Token> vulnerable() {
        var window = waiting();
        sample(window, RESUME);
        window.vulnerable();
        expect(window, Step.FIRE, -1);
        return window;
    }

    private static void starts() {
        for (int slot : new int[] {-1, 0, 8, 9}) {
            boolean allowed = slot >= 0 && slot <= 8;
            var window = new DuelWindow<Token, Token>();
            window.stars(0, ITEM, slot);
            check(window.sample(0, ITEM, slot) == allowed, "Blade hotbar slot " + slot);
            window.cancel();
            window.shield(0, ITEM, slot, 1);
            check(window.sample(0, ITEM, slot) == allowed, "Gun hotbar slot " + slot);
        }
        var window = new DuelWindow<Token, Token>();
        window.stars(-1, ITEM, SLOT);
        inactive(window, 0);
        window.stars(0, null, SLOT);
        inactive(window, 0);
        window.shield(-1, ITEM, SLOT, 1);
        inactive(window, 0);
        window.shield(0, null, SLOT, 1);
        inactive(window, 0);
        for (int ammo : new int[] {-1, 0}) {
            window.shield(START, ITEM, SLOT, ammo);
            inactive(window, START);
            var partial = shield();
            sample(partial, START + 1);
            partial.beginReload(ammo);
            inactive(partial, START + 1);
        }
    }

    private static void hart() {
        // Damage before the landing callback invalidates the warning, even in that very tick.
        for (long tick : new long[] {START, LAND - 1, LAND}) {
            for (boolean primary : new boolean[] {false, true}) {
                var early = stars();
                sample(early, tick);
                early.bladeDamage(primary, false);
                inactive(early, LAND);
            }
        }
        var inside = stars();
        sample(inside, LAND);
        inside.land(false);
        inactive(inside, LAND);

        var retry = stars();
        sample(retry, START + 4);
        retry.bladeDamage(false, false);
        inactive(retry, LAND);
        retry.stars(START + 160, ITEM, SLOT);
        sample(retry, LAND + 160);
        retry.land(true);
        sample(retry, LAND + 160);
        retry.bladeDamage(true, true);
        secured(retry, LAND + 160, 0);

        var proper = landed();
        sample(proper, LAND);
        proper.bladeDamage(false, true);
        expect(proper, Step.RETURN, -1);
        sample(proper, LAND + 1);
        proper.bladeDamage(true, false);
        expect(proper, Step.RETURN, -1);
        sample(proper, LAND + 12);
        proper.bladeDamage(true, true);
        secured(proper, LAND + 12, 12);

        // The encounter owns the REST transition. Its order within the last tick matters.
        var last = landed();
        sample(last, LAND + 20);
        last.bladeDamage(true, true);
        secured(last, LAND + 20, 20);
        var missed = landed();
        sample(missed, LAND + 20);
        missed.cancel();
        inactive(missed, LAND + 20);
    }

    private static int reloads() {
        int pairs = 0;
        // A finish in the transition tick counts only if the shield is still up at callback time.
        for (int start = 0; start < 35; start++) {
            for (int finish = start + 1; finish <= 35; finish++) {
                var window = shield();
                sample(window, START + start);
                window.beginReload(1);
                sample(window, START + finish);
                window.finishReload(2, true);
                sample(window, RESUME);
                window.vulnerable();
                expect(window, Step.FIRE, -1);
                pairs++;
            }
        }
        var lateStart = shield();
        sample(lateStart, RESUME);
        lateStart.vulnerable();
        inactive(lateStart, RESUME);
        var lateFinish = loading();
        sample(lateFinish, RESUME);
        lateFinish.vulnerable();
        inactive(lateFinish, RESUME);
        var noStart = shield();
        sample(noStart, START + 24);
        noStart.finishReload(28, true);
        inactive(noStart, RESUME);
        var immediate = loading();
        sample(immediate, START + 2);
        immediate.finishReload(28, true);
        inactive(immediate, RESUME);
        var repeated = loading();
        sample(repeated, START + 3);
        repeated.beginReload(8);
        inactive(repeated, RESUME);
        var duplicate = waiting();
        sample(duplicate, START + 27);
        duplicate.finishReload(28, true);
        inactive(duplicate, RESUME);
        for (int ammo : new int[] {-1, 0, 7, 8, 28}) {
            var invalid = loading();
            sample(invalid, START + 26);
            invalid.finishReload(ammo, ammo != 28);
            inactive(invalid, RESUME);
        }
        return pairs;
    }

    private static void projectiles() {
        var window = new DuelWindow<Token, Token>();
        var old = new Token(2);
        // The half-health bullet was launched before the window existed.
        check(!window.sample(START - 1, ITEM, SLOT), "Old shot recorded before the shield");
        window.shield(START, ITEM, SLOT, 1);
        sample(window, START);
        window.gunDamage(old);
        sample(window, START + 2);
        window.beginReload(1);
        sample(window, START + 26);
        window.finishReload(28, true);
        sample(window, RESUME);
        window.fire(BULLET);
        sample(window, RESUME);
        window.vulnerable();
        sample(window, RESUME);
        window.gunDamage(old);
        sample(window, RESUME);
        window.gunDamage(BULLET);
        expect(window, Step.FIRE, -1);
        sample(window, RESUME);
        window.fire(null);
        sample(window, RESUME);
        window.gunDamage(null);
        expect(window, Step.FIRE, -1);

        var fresh = new Token(2);
        sample(window, RESUME);
        window.fire(fresh);
        sample(window, RESUME);
        window.gunDamage(new Token(2));
        expect(window, Step.FIRE, -1);
        sample(window, RESUME);
        window.gunDamage(fresh);
        secured(window, RESUME, 0);

        // Multiple rounds in flight can arrive out of order. Only the first effective hit counts.
        var burst = vulnerable();
        var second = new Token(3);
        sample(burst, RESUME + 2);
        burst.fire(BULLET);
        sample(burst, RESUME + 3);
        burst.fire(second);
        sample(burst, RESUME + 4);
        burst.gunDamage(second);
        secured(burst, RESUME + 4, 4);

        var reset = vulnerable();
        sample(reset, RESUME + 1);
        reset.fire(BULLET);
        reset.cancel();
        inactive(reset, RESUME + 1);
        reset.shield(RESUME + 2, ITEM, SLOT, 5);
        sample(reset, RESUME + 3);
        reset.beginReload(5);
        sample(reset, RESUME + 26);
        reset.finishReload(28, true);
        sample(reset, RESUME + 37);
        reset.vulnerable();
        sample(reset, RESUME + 39);
        reset.gunDamage(BULLET);
        expect(reset, Step.FIRE, -1);
    }

    private static int shotTimes() {
        int pairs = 0;
        for (int launch = 0; launch <= 40; launch++) {
            for (int hit = launch; hit <= 40; hit++) {
                var window = vulnerable();
                sample(window, RESUME + launch);
                window.fire(BULLET);
                sample(window, RESUME + hit);
                window.gunDamage(BULLET);
                secured(window, RESUME + hit, hit);
                pairs++;
            }
            var expired = vulnerable();
            sample(expired, RESUME + launch);
            expired.fire(BULLET);
            inactiveAfter(expired, RESUME + 41, ITEM, SLOT);
        }
        inactiveAfter(vulnerable(), RESUME + 41, ITEM, SLOT);
        inactiveAfter(vulnerable(), Long.MAX_VALUE, ITEM, SLOT);
        return pairs;
    }

    private static void inactiveAfter(DuelWindow<Token, Token> window, long at, Token item, int slot) {
        check(!window.sample(at, item, slot), "Unexpected acceptance after " + window.step() + " at " + at);
        inactive(window, at + (at == Long.MAX_VALUE ? 0 : 1));
    }

    private static int interruptions() {
        int total = 0;
        for (int change = 0; change < 5; change++) {
            var armed = vulnerable();
            sample(armed, RESUME);
            armed.fire(BULLET);
            for (var window : java.util.List.of(stars(), landed(), shield(), loading(), waiting(), vulnerable(), armed)) {
                sample(window, LAND);
                switch (change) {
                    case 0 -> inactiveAfter(window, LAND, new Token(1), SLOT);
                    case 1 -> inactiveAfter(window, LAND, null, SLOT);
                    case 2 -> inactiveAfter(window, LAND, ITEM, SLOT + 1);
                    case 3 -> inactiveAfter(window, LAND, ITEM, -1);
                    case 4 -> inactiveAfter(window, LAND - 1, ITEM, SLOT);
                    default -> throw new AssertionError("Unknown interruption");
                }
                total++;
            }
        }
        return total;
    }

    public static void main(String[] args) {
        starts();
        hart();
        projectiles();
        System.out.println("DUEL_WINDOW_PASS reloadPairs=" + reloads()
                + " shotHitPairs=" + shotTimes() + " interruptions=" + interruptions());
    }
}
