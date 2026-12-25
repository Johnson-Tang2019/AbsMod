package com.abyssredemption.absmod.item;

/** The three ranged professions follow the ordinary nine stages and the dark eight stages. */
public record BlossomWeaponStage(BladeRoute route, int number) {
    public BlossomWeaponStage {
        if (!route.accepts(number)) throw new IllegalArgumentException("Invalid blossom weapon stage: " + number);
    }

    public boolean dark() {
        return route == BladeRoute.DARK;
    }

    public String itemId(String weapon) {
        return (dark() ? "dark_" : "") + "blossom_" + weapon + (number == 1 ? "" : "_stage_" + number);
    }

    // PROPOSED: before vanilla arrow velocity, critical hits and enchantments.
    private static final double[] DRAW = {1.0, 1.65, 2.4, 3.25, 4.25, 5.6, 7.2, 9.25, 11.6};
    private static final double[] DUSK_DRAW = {3.0, 4.3, 5.9, 7.8, 10.0, 12.6, 15.9, 19.8};
    private static final float[] SPELL = {8, 10, 12, 14, 17, 20, 24, 29, 35};
    private static final float[] DUSK_SPELL = {12, 16, 20, 25, 31, 38, 46, 56};

    public double arrowBonus(boolean fullDraw) {
        if (fullDraw) return (dark() ? DUSK_DRAW : DRAW)[number - 1];
        return dark() ? 0.75 + 0.30 * (number - 1) : 0.22 * (number - 1);
    }

    public float spellDamage() {
        return (dark() ? DUSK_SPELL : SPELL)[number - 1];
    }

    public int spellRecovery() {
        return dark() ? 36 : 20;
    }
}
