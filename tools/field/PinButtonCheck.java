package com.abyssredemption.absmod.commission;

import java.util.BitSet;

/** Test both sides of the old ordinal boundary without adding fake pages to the shipped guide. */
public final class PinButtonCheck {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    public static void main(String[] args) {
        var used = new BitSet();
        for (int i = 0; i < Short.MAX_VALUE; i++) {
            for (boolean clear : new boolean[]{false, true}) {
                int button = JourneyPinAction.encode(i, clear);
                check(!used.get(button) && button >= 128);
                used.set(button);
                if (i < 128) check(button == i + (clear ? 256 : 128));
                var action = JourneyPinAction.decode(button, i + 1);
                check(action != null && action.index() == i && action.clear() == clear);
                check(JourneyPinAction.decode(button, i) == null);
                check(JourneyPinAction.decode(button, 0) == null);
            }
        }
        for (int i = -1; i < 128; ++i) check(JourneyPinAction.decode(i, Integer.MAX_VALUE) == null);
        for (int i : new int[]{Integer.MIN_VALUE, -1, Short.MAX_VALUE, Integer.MAX_VALUE}) {
            check(JourneyPinAction.encode(i, true) == -1 && JourneyPinAction.encode(i, false) == -1);
        }
        check(JourneyPinAction.decode(Integer.MAX_VALUE, Integer.MAX_VALUE) == null);
        check(JourneyPinAction.decode(256, 129).equals(new JourneyPinAction(0, true)));
        check(JourneyPinAction.decode(384, 129).equals(new JourneyPinAction(128, false)));
        System.out.println("PIN_BUTTON_PASS " + used.cardinality() + " distinct actions, 256 unchanged");
    }
}
