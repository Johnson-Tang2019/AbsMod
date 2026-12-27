package com.abyssredemption.absmod.spirit;

import java.util.UUID;

/** Standalone arithmetic checks. No game, player, NBT or FTB classes are loaded here. */
public final class PicnicCheck {
    private static void check(boolean pass, String label) {
        if (!pass) throw new AssertionError(label);
    }

    private static void invalid(int food, int cup) {
        try {
            PicnicRules.index(food, cup);
            throw new AssertionError("accepted invalid pairing");
        } catch (IllegalArgumentException expected) {
            // Invalid coordinates must not alias bits used by any valid meal.
        }
    }

    public static void main(String[] args) {
        int bits = 0;
        int plain = 0;
        for (int food = 0; food < 5; food++) {
            int first = 1 << PicnicRules.index(food, 0);
            plain |= first;
            check(PicnicRules.foodCount(plain) == food + 1, "one plain shake per food");
            for (int cup = 0; cup < 4; cup++) {
                int index = PicnicRules.index(food, cup);
                int bit = 1 << index;
                check((bits & bit) == 0 && index == 4 * food + cup, "saved index");
                bits |= bit;
                check(PicnicRules.foodCount(bits) == food + 1, "more flavors, same food");
                check(PicnicRules.valid(bits, bit, bits, first, bit, index), "valid scene flags");
            }
        }
        check(bits == 0xFFFFF && PicnicRules.foodCount(0) == 0, "twenty stories");
        invalid(-1, 0);
        invalid(5, 0);
        invalid(0, -1);
        invalid(0, 4);
        check(!PicnicRules.valid(1 << 20, 0, 0, 0, 0, 20), "future combinations");
        check(!PicnicRules.valid(bits | 1 << 23, 0, 0, 0, 0, 0), "unknown flags");
        check(!PicnicRules.valid(1, 2, 0, 0, 0, 0), "wish outside known stories");
        check(!PicnicRules.valid(1, 0, 2, 0, 0, 0), "pair outside known stories");
        check(!PicnicRules.valid(1, 0, 0, 2, 0, 0), "camp outside known stories");
        check(!PicnicRules.valid(1, 0, 0, 0, 2, 0), "night outside known stories");
        check(!PicnicRules.valid(1, 0, 0, 0, 0, 1), "latest absent");
        check(!PicnicRules.valid(0, 0, 0, 0, 0, -1), "empty stored row");
        for (int n = 0; n < 48; n++) {
            UUID owner = new UUID(n, -n);
            UUID soul = new UUID(n * 11L + 5, n * 7L);
            int wishes = 0;
            for (long day = -2; day < 4; day++) {
                int pick = PicnicRules.wish(owner, soul, day);
                check(pick >= 0 && pick < 6 && pick == PicnicRules.wish(owner, soul, day + 6),
                        "stable six-day rotation");
                wishes |= 1 << (pick % 3 * 2 + pick % 2);
            }
            check(wishes == 63, "all snack and drink wishes");
        }
        check(!PicnicRules.moon(12999) && PicnicRules.moon(13000) && PicnicRules.moon(22999)
                && !PicnicRules.moon(23000) && PicnicRules.moon(37000), "night boundaries");
        check(PicnicRules.remaining(-1, 5) == 0 && PicnicRules.remaining(5, 4) == 0
                && PicnicRules.remaining(5, 5) == 1200 && PicnicRules.remaining(5, 1204) == 1
                && PicnicRules.remaining(5, 1205) == 0 && PicnicRules.remaining(5, Long.MAX_VALUE) == 0,
                "monotone serving window");
        System.out.println("PICNIC_RULES OK 5 foods / 20 pairings / 6 wishes / 1200 ticks");
    }
}
