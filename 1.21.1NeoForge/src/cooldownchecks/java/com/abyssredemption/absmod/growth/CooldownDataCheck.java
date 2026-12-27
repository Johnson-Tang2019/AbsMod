package com.abyssredemption.absmod.growth;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.List;
import net.minecraft.nbt.*;
import net.minecraft.world.entity.player.Player;

/** Real player-tag shape and NBT round trips, without a registry bootstrap, server, world or client. */
public final class CooldownDataCheck {
    private static final String DATA = Player.PERSISTED_NBT_TAG;
    private static final String READY = "absmod:mastery_ready";
    private static final long NOW = 72001;
    private static int valid, blocked, checks;

    private static void expect(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        ++checks;
    }

    private static CompoundTag reload(CompoundTag root) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            NbtIo.write(root, out);
        }
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return NbtIo.read(in);
        }
    }

    private static CompoundTag saved(Tag deadline) {
        var root = new CompoundTag();
        root.putString("other:owner", "unchanged");
        var payload = new CompoundTag();
        payload.putString("absmod:mineral_step", "ember");
        payload.putLong("absmod:listening_guard_ready", NOW + 8);
        var extra = new CompoundTag();
        extra.putString("future", "preserve");
        payload.put("absmod:guardian_roles", extra);
        if (deadline != null) payload.put(READY, deadline);
        root.put(DATA, payload);
        return root;
    }

    private static void writable(CompoundTag supplied) throws Exception {
        var root = reload(supplied);
        var expected = supplied.copy();
        var stored = expected.getCompound(DATA);
        stored.putLong(READY, NOW + 200);
        expected.put(DATA, stored);
        expect(MasteryCombat.artReady(root, NOW), "expired or missing deadline");
        expect(root.equals(supplied), "read mutated player");
        MasteryCombat.startCooldown(root, NOW);
        expect(root.equals(expected), "write affected an unrelated field");
        root = reload(root);
        for (int elapsed = 0; elapsed < 200; ++elapsed) {
            expect(!MasteryCombat.artReady(root, NOW + elapsed), "reopened early " + elapsed);
            MasteryCombat.startCooldown(root, NOW + elapsed);
            expect(root.equals(expected), "repeated callback changed deadline");
        }
        expect(MasteryCombat.artReady(root, NOW + 200), "deadline not inclusive");
        MasteryCombat.startCooldown(root, NOW + 200);
        expect(root.getCompound(DATA).getLong(READY) == NOW + 400, "cannot restart");
        ++valid;
    }

    private static void protectedRow(CompoundTag supplied) throws Exception {
        var root = reload(supplied);
        expect(!MasteryCombat.artReady(root, NOW), "unsafe deadline accepted " + supplied);
        expect(root.equals(supplied), "protected read changed NBT");
        // The same check must hold if an effect listener replaces the data before publication.
        MasteryCombat.startCooldown(root, NOW);
        expect(reload(root).equals(supplied), "protected write changed NBT " + supplied);
        ++blocked;
    }

    public static void main(String[] args) throws Exception {
        writable(new CompoundTag());
        writable(saved(null));
        writable(saved(LongTag.valueOf(0)));
        writable(saved(LongTag.valueOf(NOW - 1)));
        writable(saved(LongTag.valueOf(NOW)));
        for (Tag value : List.<Tag>of(
                ByteTag.valueOf((byte) 3), ShortTag.valueOf((short) 7), IntTag.valueOf(1),
                FloatTag.valueOf(1), DoubleTag.valueOf(1), StringTag.valueOf("unknown"),
                new ByteArrayTag(new byte[]{1}), new IntArrayTag(new int[]{1}),
                new LongArrayTag(new long[]{1}), new ListTag(), new CompoundTag())) {
            protectedRow(saved(value));
            if (!(value instanceof CompoundTag)) {
                var malformedRoot = new CompoundTag();
                malformedRoot.put(DATA, value.copy());
                protectedRow(malformedRoot);
            }
        }
        for (long due : new long[]{Long.MIN_VALUE, -1, NOW + 1, NOW + 200, Long.MAX_VALUE}) {
            protectedRow(saved(LongTag.valueOf(due)));
        }
        System.out.println("COOLDOWN_NBT accepted=" + valid + " protected=" + blocked + " checks=" + checks);
    }
}
