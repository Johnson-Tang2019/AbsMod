package com.abyssredemption.absmod.combat;

import static com.abyssredemption.absmod.combat.RangedRules.*;

/** Standalone reference checks against the production timing and signed projection rules. */
public final class RangedCheck {
    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }

    private static void archery() {
        check(band(0) == NEAR_BIT && band(Math.nextDown(12.0)) == NEAR_BIT && band(12) == MIDDLE_BIT,
                "near/middle");
        check(band(Math.nextDown(24.0)) == MIDDLE_BIT && band(24) == FAR_BIT && band(500) == FAR_BIT,
                "middle/far");
        check(band(-1) == 0 && band(Double.NaN) == 0 && band(Double.POSITIVE_INFINITY) == 0
                && band(MAX_DISTANCE + 1) == 0, "invalid distance");
        var start = Bow.EMPTY.add(80, 24.1);
        check(start.range() == 24 && start.closeTicks(80) == 240 && start.rangeTicks(80) == 600,
                "initial shot");
        check(start.add(80, 5) == start && start.add(79, 5) == start, "same/old tick");
        var close = start.add(320, 11.99);
        check(close.closedIn() && !close.add(321, 11).closedIn(), "one valid approach");
        check(!start.add(321, 0).closedIn() && !start.add(321, 12).closedIn(), "late or middle");
        check(!Bow.EMPTY.add(0, 6).add(2, 24).closedIn(), "reverse order");
        check(start.add(100, 14).add(320, 6).closedIn(), "middle does not revoke approach");
        check(start.add(300, 40).add(540, 8).closedIn(), "new far shot starts its own approach");
        var second = start.add(350, 18);
        check(second.rangeTicks(350) == 330 && second.rangeTicks(680) == 0, "fixed deadline");
        check(second.visibleMask(680) == 6 && second.visibleMask(681) == 0, "expiry");
        var triple = second.add(680, 8);
        check(triple.mask() == COMPLETE && triple.visibleMask(720) == 7 && triple.visibleMask(721) == 0,
                "show success briefly");
        check(triple.add(681, 8).mask() == 1 && second.add(681, 8).mask() == 1, "next round reset");
        for (int first : new int[]{2, 15, 45}) for (int mid : new int[]{3, 20, 34}) {
            for (int last : new int[]{0, 12, 24}) {
                var result = Bow.EMPTY.add(0, first).add(130, mid).add(600, last);
                check(result.mask() == (band(first) | band(mid) | band(last)), "all range orders");
            }
        }
    }

    private static void staff() {
        check(side(3, 0, 0, 1) == -3 && side(-3, 0, 0, 1) == 3, "facing south");
        check(side(-3, 0, 0, -1) == -3 && side(3, 0, 0, -1) == 3, "facing north");
        check(side(0, -3, 1, 0) == -3 && side(0, 3, 1, 0) == 3, "facing east");
        check(side(0, 3, -1, 0) == -3 && side(0, -3, -1, 0) == 3, "facing west");
        for (int degrees = 0; degrees < 360; degrees++) {
            double x = Math.cos(Math.toRadians(degrees)), z = Math.sin(Math.toRadians(degrees));
            for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) {
                double signed = side(dx, dz, x, z);
                check(Math.abs(signed) == Math.abs(dx * z - dz * x), "old distance unchanged");
                check(Math.abs(tenths(signed)) >= 30 == (Math.abs(signed) >= 3), "truthful displayed threshold");
            }
        }
        check(tenths(-2.999) == -29 && tenths(2.999) == 29, "no early ready indication");
        check(within(70, 150, FOLD_WINDOW) && !within(70, 151, FOLD_WINDOW), "four seconds");
        check(Fold.EMPTY.add(1, 2.999) == Fold.EMPTY && Fold.EMPTY.add(1, Double.NaN) == Fold.EMPTY,
                "too short or invalid");
        var first = Fold.EMPTY.add(50, -3);
        check(!first.reversed() && first.side() == LEFT_BIT && first.distance() == -30, "left");
        check(first.add(50, 3) == first && first.add(49, 3) == first, "duplicate");
        check(first.add(250, 3).reversed() && !first.add(251, 3).reversed(), "ten seconds");
        check(!first.add(80, -4).reversed() && first.add(80, -4).add(280, 4).reversed(), "same then opposite");
        check(Fold.EMPTY.add(2, 4).add(202, -5).reversed(), "right then left");
        check(first.direction(250) == LEFT_BIT && first.direction(251) == 0, "direction expiry");
        check(first.justFolded(90) && !first.justFolded(91), "fold display");
    }

    public static void main(String[] args) {
        archery();
        staff();
        System.out.println("RANGED_RULES OK 27 range sequences / 104040 projections / timers / thresholds");
    }
}
