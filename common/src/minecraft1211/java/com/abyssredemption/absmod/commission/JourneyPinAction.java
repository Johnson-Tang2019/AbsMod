package com.abyssredemption.absmod.commission;

/** Stable wire actions. Saved pins use advancement IDs, never these button numbers. */
record JourneyPinAction(int index, boolean clear) {
    private static final int SET = 128;
    private static final int CLEAR = 256;
    private static final int EXTENDED = 384;
    private static final int LEGACY_COUNT = CLEAR - SET;

    static int encode(int index, boolean clear) {
        // A container data value carries index + 1 through a signed short. Zero means no pin.
        if (index < 0 || index >= Short.MAX_VALUE) return -1;
        if (index < LEGACY_COUNT) return (clear ? CLEAR : SET) + index;
        return EXTENDED + (index - LEGACY_COUNT) * 2 + (clear ? 1 : 0);
    }

    static JourneyPinAction decode(int button, int count) {
        if (button < SET) return null;
        boolean extended = button >= EXTENDED;
        boolean clear = extended ? (button & 1) != 0 : button >= CLEAR;
        int index = extended ? LEGACY_COUNT + (button - EXTENDED) / 2 : button - (clear ? CLEAR : SET);
        return index < count && index < Short.MAX_VALUE ? new JourneyPinAction(index, clear) : null;
    }
}
