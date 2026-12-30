package com.abyssredemption.absmod.client;

/** Physical presses are captured before the next game tick. Repeats cannot create actions. */
final class WeaponKeyPress<K, T> {
    private T pendingBlade;
    private K sharedMenu;

    /** Reserve a menu key until release. The caller still checks the exact chord on the first press. */
    boolean click(K menu, boolean repeat, T blade, boolean fireMode) {
        if (!repeat) {
            if (blade != null) pendingBlade = blade;
            if (menu != null) sharedMenu = blade != null || fireMode ? menu : null;
        }
        return menu != null && menu.equals(sharedMenu);
    }

    void release() {
        sharedMenu = null;
    }

    boolean pending() {
        return pendingBlade != null;
    }

    /** A quick tap survives release, but can be used only once, on the original blade. */
    boolean poll(T current) {
        T queued = pendingBlade;
        pendingBlade = null;
        return queued != null && queued.equals(current);
    }

    void cancel() {
        pendingBlade = null;
    }
}
