package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.growth.ReserveArts.Slot;
import com.abyssredemption.absmod.growth.ReserveArts.State;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import static com.abyssredemption.absmod.growth.ReserveArts.*;

/** Real Minecraft NBT and production transitions. No mock player, world, damage source or registry bootstrap. */
public final class ReserveArtCheck {
    private static final UUID OWNER = UUID.nameUUIDFromBytes(new byte[]{7, 8, 9});
    private static final UUID OTHER = UUID.nameUUIDFromBytes(new byte[]{1, 2, 3});
    private static final Slot EMPTY = new Slot(true, 0, 0);
    private static int bad, transitions, projected, inherited;

    private static void check(boolean ok, Object message) {
        if (!ok) throw new AssertionError(message);
    }

    private static CompoundTag roundTrip(CompoundTag root) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) {
            NbtIo.write(root, output);
        }
        try (var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return NbtIo.read(input);
        }
    }

    private static void malformed(CompoundTag source, Consumer<CompoundTag> change) {
        var root = source.copy();
        change.accept(root);
        var before = root.copy();
        var result = decode(root, OWNER);
        check(!result.valid(), root);
        check(choice(result, 3, 1, 2) == State.INVALID, root);
        check(fallback(result, 3, 1) == 0, root);
        check(!replace(root, OWNER, result, EMPTY) && !replace(root, OWNER, EMPTY, new Slot(true, 2, 6)), root);
        check(before.equals(root), "overwrote unsupported data");
        bad++;
    }

    private static void transitions() {
        for (int stored = 0; stored <= 3; stored++) {
            for (int uses = stored == 0 ? 0 : 1; uses <= (stored == 0 ? 0 : 12); uses++) {
                var slot = new Slot(true, stored, uses);
                for (int rank = 0; rank <= 4; rank++) for (int primary = 0; primary <= 4; primary++) {
                    boolean usable = rank >= 2 && rank <= 3 && primary >= 1 && primary <= 3;
                    int expected = usable && stored != primary ? stored : 0;
                    check(fallback(slot, rank, primary) == expected, "primary or rank");
                    for (int art = 0; art <= 4; art++) {
                        boolean ok = usable && art >= 1 && art <= 3 && primary != art
                                && (stored == 0 || stored == art) && uses <= 6;
                        check((choice(slot, rank, primary, art) == State.READY) == ok, "approval");
                        transitions++;
                    }
                }
                for (int after = 0; after <= 3; after++) {
                    for (int left = after == 0 ? 0 : 1; left <= (after == 0 ? 0 : 12); left++) {
                        var next = new Slot(true, after, left);
                        for (int kills = 0; kills <= 13; kills++) {
                            int primary = stored == 1 ? 2 : 1;
                            boolean ok = stored != 0 && (after == stored || after == 0)
                                    && uses > left && uses - left <= kills;
                            check(legalSpend(slot, next, 2, primary, kills) == ok, "charge normalization");
                            check(!legalSpend(slot, next, 1, primary, kills), "premature spend");
                            check(!legalSpend(slot, next, 2, stored, kills), "dormant spend");
                            projected++;
                        }
                    }
                }
            }
        }
    }

    public static void main(String[] args) throws Exception {
        transitions();
        var original = new CompoundTag();
        original.putString("thirdparty:owner", "untouched");
        var extra = new CompoundTag();
        extra.putInt("ammo", 17);
        original.put("thirdparty:history", extra);
        check(decode(original, null).equals(EMPTY), "old data");
        var fitted = original.copy();
        var saved = new Slot(true, 2, 6);
        check(replace(fitted, OWNER, EMPTY, saved), "install");
        check(!replace(fitted, OWNER, EMPTY, saved), "replayed install");
        check(!decode(fitted, OTHER).valid() && !decode(fitted, null).valid(), "foreign or lost mastery");
        check(!replace(fitted, OTHER, saved, EMPTY), "cross-weapon spend");
        malformed(fitted, r -> r.putString(KEY, "future"));
        malformed(fitted, r -> r.put(KEY, new CompoundTag()));
        malformed(fitted, r -> r.getCompound(KEY).putBoolean("extra", true));
        for (String key : new String[]{"v", "id", "art", "uses"}) {
            malformed(fitted, r -> r.getCompound(KEY).remove(key));
            malformed(fitted, r -> r.getCompound(KEY).putLong(key, 1));
            malformed(fitted, r -> r.getCompound(KEY).putString(key, "1"));
        }
        malformed(fitted, r -> r.getCompound(KEY).putIntArray("id", new int[]{1, 2, 3}));
        malformed(fitted, r -> r.getCompound(KEY).putUUID("id", OTHER));
        for (int wrong : new int[]{-1, 0, 13, Integer.MAX_VALUE}) {
            for (String key : new String[]{"v", "art", "uses"})
                malformed(fitted, r -> r.getCompound(KEY).putInt(key, wrong));
        }
        malformed(fitted, r -> r.getCompound(KEY).putInt("v", 2));
        malformed(fitted, r -> r.getCompound(KEY).putInt("art", 4));
        check(replace(fitted, OWNER, saved, new Slot(true, 2, 12)), "refill");
        for (int art = 1; art <= 3; art++) {
            var data = original.copy();
            check(replace(data, OWNER, EMPTY, new Slot(true, art, 12)), "charge");
            for (int count = 12; count > 0; --count) {
                data = roundTrip(data);
                var old = decode(data, OWNER);
                check(old.equals(new Slot(true, art, count)), "identity-preserving NBT copy");
                check(!decode(data, OTHER).valid(), "do not adopt copied data");
                var next = spend(old);
                var before = data.copy();
                check(replace(data, OWNER, old, next), "reserve");
                check(replace(data, OWNER, next, old) && before.equals(data), "cancel and refund");
                check(replace(data, OWNER, old, next) && !replace(data, OWNER, old, next), "consume once");
                inherited++;
            }
            check(original.equals(roundTrip(data)), "last charge must leave unrelated NBT alone");
        }
        System.out.printf("RESERVE_CHECK choices=%d normalized=%d malformed=%d nbtCopies=%d%n",
                transitions, projected, bad, inherited);
    }
}
