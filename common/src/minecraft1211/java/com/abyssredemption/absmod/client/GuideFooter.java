package com.abyssredemption.absmod.client;

/** Reserve the lower right corner for the vanilla autosave line, including its fade-out. */
final class GuideFooter {
    private GuideFooter() {}

    static boolean compact(int width, int height, int right, int top) {
        int baseline = height - 35;
        return top + 19 > baseline - 2 && top < baseline + 12 && right > width - 82;
    }
}
