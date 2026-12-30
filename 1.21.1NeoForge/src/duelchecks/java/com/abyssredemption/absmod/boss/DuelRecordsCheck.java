package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.DuelRecords.Summary;
import com.mojang.authlib.GameProfile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/** Java 21, NeoForge development libraries, no world or ServerPlayer required. Optional inputs are read-only. */
public final class DuelRecordsCheck {
    private static final String DATA = "PlayerPersisted", ROOT = "absmod:duel_techniques";
    private static final String HART = "hart_return", FOX = "fox_reload", HARE = "hare_draw", WING = "wing_cast";
    private static final List<String> IDS = List.of(HART, FOX, HARE, WING);
    private static final Summary EMPTY = new Summary(0, 0, 0);
    private static int rejected;

    private static void check(boolean condition, String item) {
        if (!condition) throw new AssertionError(item);
    }

    private static byte[] encode(CompoundTag root) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            NbtIo.write(root, out);
        }
        return bytes.toByteArray();
    }

    private static CompoundTag reopen(CompoundTag root) throws IOException {
        try (var in = new DataInputStream(new ByteArrayInputStream(encode(root)))) {
            var copy = NbtIo.read(in);
            check(copy.equals(root), "NBT round trip");
            return copy;
        }
    }

    private static CompoundTag table(CompoundTag root) {
        return root.getCompound(DATA).getCompound(ROOT);
    }

    private static CompoundTag row(int wins, int best, int last) {
        var row = new CompoundTag();
        row.putInt("wins", wins);
        row.putInt("best", best);
        row.putInt("last", last);
        return row;
    }

    // Construct fixtures independently of the production serializer.
    private static CompoundTag fixture() {
        var root = new CompoundTag();
        var player = new CompoundTag();
        var rows = new CompoundTag();
        root.put(DATA, player);
        player.put(ROOT, rows);
        rows.putInt("schema", 1);
        rows.put(HART, row(2, 4, 8));
        rows.put(FOX, row(1, 0, 0));
        rows.putString("future_technique", "preserve");
        rows.getCompound(HART).putLongArray("extension", new long[] {431, 432});
        player.putString("absmod:guardian_reviews", "independent");
        root.putByte("external", (byte) 7);
        return root;
    }

    private static void refuse(CompoundTag root, String id) throws IOException {
        byte[] frozen = encode(root);
        for (int attempt = 0; attempt < 2; attempt++) {
            check(DuelRecords.read(root, id) == null, "unreadable " + id);
            check(DuelRecords.save(root, id, attempt) == null, "rejected " + id);
            check(Arrays.equals(encode(root), frozen), "modified bad entry " + id);
        }
        rejected++;
    }

    private static void malformed() throws IOException {
        List<Tag> tags = List.of(ByteTag.valueOf((byte) 1), ShortTag.valueOf((short) 1), IntTag.valueOf(1),
                LongTag.valueOf(1), FloatTag.valueOf(1), DoubleTag.valueOf(1), new ByteArrayTag(new byte[] {1}),
                StringTag.valueOf("1"), new ListTag(), new CompoundTag(), new IntArrayTag(new int[] {1}),
                new LongArrayTag(new long[] {1}));
        for (Tag tag : tags) {
            if (!(tag instanceof CompoundTag)) {
                for (int depth = 0; depth < 3; depth++) {
                    var root = fixture();
                    switch (depth) {
                        case 0 -> root.put(DATA, tag.copy());
                        case 1 -> root.getCompound(DATA).put(ROOT, tag.copy());
                        case 2 -> table(root).put(HART, tag.copy());
                    }
                    refuse(root, HART);
                }
            }
            if (!(tag instanceof IntTag)) {
                for (String key : List.of("schema", "wins", "best", "last")) {
                    var root = fixture();
                    var parent = key.equals("schema") ? table(root) : table(root).getCompound(HART);
                    parent.put(key, tag.copy());
                    refuse(root, HART);
                }
            }
        }

        for (String key : List.of("schema", "wins", "best", "last")) {
            var root = fixture();
            var parent = key.equals("schema") ? table(root) : table(root).getCompound(HART);
            parent.remove(key);
            refuse(root, HART);
            parent.putLong(key, 0x100000001L);
            refuse(root, HART);
            parent.putDouble(key, Double.NaN);
            refuse(root, HART);
        }
        for (int schema : new int[] {Integer.MIN_VALUE, -1, 0, 2, Integer.MAX_VALUE}) {
            var root = fixture();
            table(root).putInt("schema", schema);
            refuse(root, HART);
            refuse(root, HARE);
        }
        var empty = fixture();
        empty.getCompound(DATA).put(ROOT, new CompoundTag());
        refuse(empty, HART);
        for (var bad : List.of(new CompoundTag(), row(0, 0, 0), row(-1, 1, 1), row(1, 0, 1),
                row(2, -1, 0), row(2, 0, -1), row(2, 7, 6), row(2, 0, 6001),
                row(Integer.MIN_VALUE, 0, 0), row(1, Integer.MAX_VALUE, Integer.MAX_VALUE))) {
            var root = fixture();
            table(root).put(HART, bad);
            refuse(root, HART);
            check(new Summary(2, 0, 5).equals(DuelRecords.save(root, FOX, 5)), "unrelated fox");
            check(bad.equals(table(root).get(HART)), "bad sibling was changed");
        }
        for (String key : new String[] {null, "", "HART_RETURN", "hart_return ", "schema", "future_technique",
                "absmod:hart_return", "../fox_reload", "wing_cast.extra", "blade", "guardian_reviews"}) {
            refuse(fixture(), key);
            refuse(new CompoundTag(), key);
        }
    }

    private static int durationSweep() throws IOException {
        var root = new CompoundTag();
        int count = 0;
        for (int index = 0; index < IDS.size(); index++) {
            var id = IDS.get(index);
            int best = 6000;
            for (int i = 0; i <= 6000; i++) {
                int ticks = index % 2 == 0 ? i : 6000 - i;
                best = Math.min(best, ticks);
                var expected = new Summary(i + 1, best, ticks);
                check(expected.equals(DuelRecords.save(root, id, ticks)), "allowed duration");
                check(expected.equals(DuelRecords.read(root, id)), "saved duration");
                count++;
            }
            root = reopen(root);
        }
        for (int index = 0; index < IDS.size(); index++) {
            var expected = new Summary(6001, 0, index % 2 == 0 ? 6000 : 0);
            check(expected.equals(DuelRecords.read(root, IDS.get(index))), "independent totals");
        }
        return count;
    }

    private static void timingAndIdentity() throws IOException {
        var root = fixture();
        var before = root.copy();
        var original = DuelRecords.read(root, HART);
        check(new Summary(2, 4, 8).equals(original) && before.equals(root), "known snapshot");
        check(new Summary(3, 4, 6000).equals(DuelRecords.save(root, HART, 6000)), "full duration");
        var expected = before.copy();
        table(expected).getCompound(HART).putInt("wins", 3);
        table(expected).getCompound(HART).putInt("last", 6000);
        check(expected.equals(root), "preserve extensions and unrelated records");
        check(new Summary(4, 0, 0).equals(DuelRecords.save(root, HART, 0)), "fastest");
        check(new Summary(5, 0, 0).equals(DuelRecords.save(root, HART, 0)), "tie");
        check(new Summary(2, 4, 8).equals(original), "detached view");

        table(root).put(HART, row(Integer.MAX_VALUE - 1, 8, 11));
        check(new Summary(Integer.MAX_VALUE, 8, 15).equals(DuelRecords.save(root, HART, 15)), "last count");
        check(new Summary(Integer.MAX_VALUE, 5, 5).equals(DuelRecords.save(root, HART, 5)), "saturated fastest");
        check(new Summary(Integer.MAX_VALUE, 5, 6).equals(DuelRecords.save(root, HART, 6)), "saturated slower");
        for (int ticks : new int[] {Integer.MIN_VALUE, -1, 6001, Integer.MAX_VALUE}) {
            for (var target : List.of(root, new CompoundTag())) {
                var frozen = target.copy();
                check(DuelRecords.save(target, HART, ticks) == null && frozen.equals(target), "invalid duration");
            }
        }

        var left = new GameProfile(new UUID(0, 1), "SameName");
        var right = new GameProfile(new UUID(0, 2), left.getName());
        var first = new CompoundTag();
        var second = new CompoundTag();
        first.putUUID("id", left.getId());
        second.putUUID("id", right.getId());
        var unchanged = second.copy();
        int ticks = 0;
        for (String id : IDS) {
            var blank = first.copy();
            check(EMPTY.equals(DuelRecords.read(first, id)) && blank.equals(first), "empty " + id);
            check(new Summary(1, ticks, ticks).equals(DuelRecords.save(first, id, ticks)), "first " + id);
            check(EMPTY.equals(DuelRecords.read(second, id)) && unchanged.equals(second), "separate " + id);
            ticks += 2000;
        }
        var copy = reopen(first);
        check(table(copy).size() == 5 && table(copy).get("schema").equals(IntTag.valueOf(1)), "format");
        for (int i = 0; i < IDS.size(); i++) {
            var id = IDS.get(i);
            check(row(1, i * 2000, i * 2000).equals(table(copy).get(id)), "independent " + id);
        }
        check(new Summary(1, 3, 3).equals(DuelRecords.save(second, HART, 3)), "second profile");
        check(new Summary(1, 0, 0).equals(DuelRecords.read(first, HART)), "same name, different roots");
    }

    private static void upgrade(CompoundTag root) throws IOException {
        var old = root.copy();
        for (String id : IDS) check(EMPTY.equals(DuelRecords.read(root, id)), "legacy " + id);
        check(old.equals(root), "legacy view changed player");
        check(new Summary(1, 0, 0).equals(DuelRecords.save(root, WING, 0)), "legacy first win");
        var copy = reopen(root);
        check(new Summary(1, 0, 0).equals(DuelRecords.read(copy, WING)), "legacy reopened");
        check(table(copy).size() == 2 && table(copy).getInt("schema") == 1, "no retroactive wins");
        var player = copy.getCompound(DATA);
        player.remove(ROOT);
        if (!old.contains(DATA)) copy.remove(DATA);
        check(copy.equals(old), "unrelated data changed during upgrade");
    }

    public static void main(String[] archives) throws IOException {
        malformed();
        timingAndIdentity();
        int durations = durationSweep();
        upgrade(new CompoundTag());
        var legacy = new CompoundTag();
        legacy.put(DATA, new CompoundTag());
        legacy.getCompound(DATA).put("absmod:guardian_reviews", row(7, 45, 124));
        upgrade(legacy);
        for (String archive : archives) {
            var source = Path.of(archive);
            check(Files.size(source) <= 16L << 20, "large archive");
            var bytes = Files.readAllBytes(source);
            var player = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(16L << 20));
            check(player.hasUUID("UUID") && player.get("NeoForgeData") instanceof CompoundTag, "player input");
            var data = player.getCompound("NeoForgeData");
            upgrade(data.copy());
            check(Arrays.equals(bytes, Files.readAllBytes(source)), "archive changed");
            System.out.println("DUEL_ARCHIVE_OK " + source.getParent().getParent().getFileName()
                    + " guardians=" + data.getCompound(DATA).contains("absmod:guardian_reviews"));
        }
        System.out.println("DUEL_RECORDS_OK protected=" + rejected + " techniques=" + IDS.size()
                + " durations=" + durations + " archives=" + archives.length);
    }
}
