package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.growth.BladeColor;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

/** One client connection, no account-wide preference and no additional swing tracker. */
public final class BladeColorSelection {
    private static WeakReference<ClientPacketListener> owner = new WeakReference<>(null);
    private static BladeColor selected = BladeColor.ORIGINAL;

    private BladeColorSelection() {}

    /** Called on the client thread for the current listener's server-selected palette. */
    public static void accept(Minecraft client, int id) {
        var connection = client.getConnection();
        BladeColor color = BladeColor.byId(id);
        if (connection == null || !connection.getConnection().isConnected() || color == BladeColor.ORIGINAL) {
            clear();
            return;
        }
        owner = new WeakReference<>(connection);
        selected = color;
    }

    public static void clear() {
        owner.clear();
        selected = BladeColor.ORIGINAL;
    }

    /** Respawns, resource reloads and portals may retain the same live play connection. */
    public static BladeColor current(Minecraft client) {
        var connection = owner.get();
        if (connection == null || !connection.getConnection().isConnected() || client.getConnection() != connection) {
            clear();
        }
        return selected;
    }

    /** Resolve once on acceptance, following the exact five-clip sequence used by BladeMotionPreset. */
    public static BladeColor forForm(BladeColor selection, long sequence) {
        if (sequence < 1 || selection == null) return BladeColor.ORIGINAL;
        if (selection != BladeColor.AURORA) return selection;
        return switch (Math.floorMod(sequence - 1, 5)) {
            case 0, 4 -> BladeColor.DAWN;
            case 1, 3 -> BladeColor.EMBER;
            default -> BladeColor.TIDE;
        };
    }
}
