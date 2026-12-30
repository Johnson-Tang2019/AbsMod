package com.abyssredemption.absmod.client;

/** Java 21 checks for the exact press buffer used by the NeoForge client. No game or loader needed. */
public final class WeaponKeyPressCheck {
    private record Selection(int world, int player, int slot, int blade, String chord) {}
    private static final Selection DARK = new Selection(1, 1, 0, 1, "G");

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static void holdAcrossCooldown() {
        var input = new WeaponKeyPress<String, Selection>();
        check(input.click("G", false, DARK, false), "a heavy press owns the matching menu click");
        int submitted = 0;
        for (int tick = 0; tick <= 185; tick++) {
            if (tick > 0 && tick % 5 == 0) {
                check(input.click("G", true, DARK, false), "repeat cannot reopen the accessory menu");
            }
            if (input.poll(DARK)) submitted++;
        }
        check(submitted == 1, "holding past the 160 tick cooldown must still request exactly one strike");
        input.release();
        check(!input.click("G", true, DARK, false), "stray repeat after release is not a new press");
        check(!input.poll(DARK), "stray repeat did not request a strike");
        check(input.click("G", false, DARK, false), "a fresh press can strike again");
        input.release();
        check(input.poll(DARK), "a tap released before the next game tick is preserved");
        check(!input.poll(DARK), "the tap is consumed once");
    }

    private static void selectionChanges() {
        for (Selection changed : new Selection[] {
                null, // blocked, inventory, focus loss, spectator, death, or a non-dark main hand
                new Selection(2, 1, 0, 1, "G"),
                new Selection(1, 2, 0, 1, "G"),
                new Selection(1, 1, 1, 1, "G"),
                new Selection(1, 1, 0, 2, "G"),
                new Selection(1, 1, 0, 1, "Ctrl+G")}) {
            var input = new WeaponKeyPress<String, Selection>();
            input.click("G", false, DARK, false);
            check(!input.poll(changed), "a different selection cannot inherit the action");
            check(!input.poll(DARK), "no delayed action on returning to the blade");
            check(input.click("G", true, null, false), "held weapon key must not open a menu on swap");
            input.release();
            check(!input.click("G", false, null, false), "an ordinary press still opens the menu");
        }
    }

    private static void modeAndMenu() {
        var input = new WeaponKeyPress<String, Selection>();
        for (String chord : new String[] {"G", "Ctrl+G", "H", "Mouse4"}) {
            check(!input.click(chord, false, null, false), "menu-only input passes through");
            check(!input.click(chord, true, DARK, false), "switching to a blade while held is not a new press");
            check(!input.poll(DARK), "a menu hold cannot charge a blade");
            input.release();
            check(input.click(chord, false, null, true), "a shared gun key owns its menu click");
            check(input.click(chord, true, null, false), "fire mode repeat cannot open the menu");
            check(!input.click("Shift+G", true, null, false), "a distinct chord must pass through");
            check(input.click(chord, true, DARK, false), "a gun hold remains reserved after changing items");
            check(!input.poll(DARK), "gun mode or its repeat cannot strike");
            input.release();
        }
    }

    private static void isolatedAndInterrupted() {
        var input = new WeaponKeyPress<String, Selection>();
        var second = new WeaponKeyPress<String, Selection>();
        check(!input.click(null, false, DARK, false), "separate keys or absent Curios leave the menu alone");
        check(!second.poll(DARK), "independent clients must not share a gesture");
        check(input.poll(DARK), "a blade works without optional bindings");
        input.click("G", false, DARK, false);
        check(input.pending(), "the action waits until tick");
        input.cancel();
        check(!input.pending() && !input.poll(DARK), "reload cancels a queued action");
        check(input.click("G", true, DARK, false), "a held key does not leak to Curios on reload");
        check(!input.poll(DARK), "a repeat cannot restore a cancelled action");
        input.release();
        input.click(null, false, DARK, false);
        input.release();
        input.click(null, false, DARK, false);
        check(input.poll(DARK) && !input.poll(DARK), "at most one action can be queued per tick");
    }

    private static void modifierReleasedFirst() {
        var input = new WeaponKeyPress<String, Selection>();
        var modified = new Selection(1, 1, 0, 1, "Ctrl+G");
        input.click("G", false, modified, false);
        check(input.click("G", true, null, false), "a repeat after releasing Ctrl cannot claim a new menu press");
        check(input.poll(modified), "releasing the modifier cannot discard a captured tap");
        input.release();
        check(!input.click("G", false, null, false), "a separate unmodified press still opens Curios");
    }

    public static void main(String[] args) {
        holdAcrossCooldown();
        selectionChanges();
        modeAndMenu();
        isolatedAndInterrupted();
        modifierReleasedFirst();
        System.out.println("WEAPON_KEY_PRESS_PASS holdTicks=185 repeats=37 submissions=1");
    }
}
