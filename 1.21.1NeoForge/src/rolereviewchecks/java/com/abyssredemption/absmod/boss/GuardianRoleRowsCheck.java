package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.GuardianReviews.Summary;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/** Standalone check on fresh, in-memory NBT. Uses the NeoForge development classpath. */
public final class GuardianRoleRowsCheck {
    private static final String KEY = "absmod:guardian_roles";
    private static final String HARE = "bell_hare";
    private static final String CRANE = "dew_crane";
    private static final Summary FIRST = new Summary(1, 30, 30, 2, 1, 0);
    private static final Summary SECOND = new Summary(2, 30, 30, 2, 1, 0);
    private static final GuardianDamage MIXED = new GuardianDamage(52, 44, 0, 0, 0);
    private static final GuardianDamage OTHER = new GuardianDamage(0, 0, 0, 0, 96);

    private static void require(boolean result) {
        if (!result) throw new AssertionError();
    }

    private static void protectedData(CompoundTag data) {
        var before = data.copy();
        require(GuardianRoleRows.read(data, HARE, 96, FIRST) == null);
        GuardianRoleRows.save(data, HARE, 96, SECOND, OTHER);
        require(before.equals(data));
    }

    private static final SoloAttempt.Result NEXT = new SoloAttempt.Result(30, 2, 1);

    private static GuardianDamage.Track twoHits() {
        var trace = new GuardianDamage.Track(96);
        trace.begin(96);
        trace.end(44, GuardianDamage.Source.BLADE);
        trace.begin(44);
        trace.end(0, GuardianDamage.Source.BOW);
        return trace;
    }

    private static void refuse(CompoundTag root) {
        var frozen = root.copy();
        require(GuardianReviews.save(root, HARE, 96, NEXT, twoHits()) == null);
        require(frozen.equals(root));
    }

    private static CompoundTag reviews(CompoundTag root) {
        return root.getCompound(Player.PERSISTED_NBT_TAG).getCompound(GuardianReviews.ROOT);
    }

    private static CompoundTag legacyRow(CompoundTag root) {
        return reviews(root).getCompound(HARE);
    }

    private static int checkLegacy() {
        // This 0.22 fixture is deliberately independent of the current serializer.
        var root = new CompoundTag();
        var data = new CompoundTag();
        var rows = new CompoundTag();
        var hare = new CompoundTag();
        hare.putInt("wins", 1);
        hare.putInt("best", 30);
        hare.putInt("last", 30);
        hare.putInt("hits", 2);
        hare.putInt("losses", 1);
        hare.putInt("clean", 0);
        hare.putString("extension", "preserve");
        rows.put(HARE, hare);
        rows.put(CRANE, hare.copy());
        data.put(GuardianReviews.ROOT, rows);
        data.putLong("absmod:mastery_ready", 179);
        data.putString("unrelated", "preserve");
        root.put(Player.PERSISTED_NBT_TAG, data);
        var original = root.copy();
        require(GuardianRoleRows.read(data, HARE, 96, FIRST) == null && root.equals(original));
        var change = GuardianReviews.save(root, HARE, 96, NEXT, twoHits());
        require(change != null && FIRST.equals(change.before()) && SECOND.equals(change.after()));
        require(MIXED.equals(GuardianRoleRows.read(data, HARE, 96, SECOND)));
        var expected = original.copy();
        legacyRow(expected).putInt("wins", 2);
        var withoutRoles = root.copy();
        withoutRoles.getCompound(Player.PERSISTED_NBT_TAG).remove(KEY);
        require(expected.equals(withoutRoles));

        // A fresh encounter without complete evidence may still update the old solo counter.
        var incomplete = root.copy();
        require(GuardianReviews.save(incomplete, HARE, 96, NEXT, null).after().wins() == 3);
        require(!incomplete.getCompound(Player.PERSISTED_NBT_TAG).getCompound(KEY).contains(HARE));
        var fresh = new CompoundTag();
        require(FIRST.equals(GuardianReviews.save(fresh, HARE, 96, NEXT, twoHits()).after()));
        require(MIXED.equals(GuardianRoleRows.read(fresh.getCompound(Player.PERSISTED_NBT_TAG), HARE, 96, FIRST)));

        // A future role table does not block an ordinary, well-typed legacy victory.
        var future = root.copy();
        var unknown = future.getCompound(Player.PERSISTED_NBT_TAG);
        unknown.putString(KEY, "future");
        require(GuardianReviews.save(future, HARE, 96, NEXT, twoHits()).after().wins() == 3);
        require(unknown.getString(KEY).equals("future"));

        int rejected = 0;
        for (String field : new String[] {"wins", "best", "last", "hits", "losses", "clean"}) {
            var missing = root.copy();
            legacyRow(missing).remove(field);
            refuse(missing);
            var text = root.copy();
            legacyRow(text).putString(field, "future");
            refuse(text);
            var numeric = root.copy();
            legacyRow(numeric).putLong(field, hare.getInt(field));
            refuse(numeric);
            var negative = root.copy();
            legacyRow(negative).putInt(field, -1);
            refuse(negative);
            rejected += 4;
        }
        var empty = root.copy();
        reviews(empty).put(HARE, new CompoundTag());
        refuse(empty);
        var badPlayer = root.copy();
        badPlayer.putString(Player.PERSISTED_NBT_TAG, "future");
        refuse(badPlayer);
        var badTable = root.copy();
        badTable.getCompound(Player.PERSISTED_NBT_TAG).putString(GuardianReviews.ROOT, "future");
        refuse(badTable);
        var badRow = root.copy();
        reviews(badRow).putString(HARE, "future");
        refuse(badRow);
        var tooClean = root.copy();
        legacyRow(tooClean).putInt("clean", 3);
        refuse(tooClean);
        var inverted = root.copy();
        legacyRow(inverted).putInt("best", 31);
        refuse(inverted);
        return rejected + 6;
    }

    public static void main(String[] args) {
        int legacy = checkLegacy();
        var data = new CompoundTag();
        data.putString("unrelated", "preserve");
        var untouched = data.copy();
        require(GuardianRoleRows.read(data, HARE, 96, FIRST) == null && data.equals(untouched));
        GuardianRoleRows.save(data, HARE, 96, FIRST, MIXED);
        GuardianRoleRows.save(data, CRANE, 156, FIRST, new GuardianDamage(0, 0, 156, 0, 0));
        var old = data.copy();
        require(MIXED.equals(GuardianRoleRows.read(old, HARE, 96, FIRST)));
        require(GuardianRoleRows.read(old, HARE, 96, SECOND) == null);
        GuardianRoleRows.save(data, HARE, 96, SECOND, OTHER);
        require(OTHER.equals(GuardianRoleRows.read(data, HARE, 96, SECOND)));
        require(GuardianRoleRows.read(data, HARE, 96, FIRST) == null);
        require(GuardianRoleRows.read(data, CRANE, 156, FIRST).staff() == 156);
        require(data.getCompound(KEY).size() == 2 && data.getString("unrelated").equals("preserve"));

        var missing = old.copy();
        GuardianRoleRows.save(missing, HARE, 96, SECOND, null);
        require(GuardianRoleRows.read(missing, HARE, 96, FIRST) == null);
        require(!missing.getCompound(KEY).contains(HARE) && missing.getCompound(KEY).contains(CRANE));
        var mismatch = old.copy();
        GuardianRoleRows.save(mismatch, HARE, 96, SECOND, new GuardianDamage(0, 0, 0, 0, 95));
        require(!mismatch.getCompound(KEY).contains(HARE));
        var saturated = old.copy();
        GuardianRoleRows.save(saturated, HARE, 96, new Summary(Integer.MAX_VALUE, 30, 30, 2, 1, 0), OTHER);
        require(!saturated.getCompound(KEY).contains(HARE));

        var wrongRoot = old.copy();
        wrongRoot.putString(KEY, "future");
        protectedData(wrongRoot);
        var wrongType = old.copy();
        wrongType.getCompound(KEY).putString(HARE, "future");
        protectedData(wrongType);
        int damaged = 0;
        for (var key : old.getCompound(KEY).getCompound(HARE).getAllKeys()) {
            var removed = old.copy();
            removed.getCompound(KEY).getCompound(HARE).remove(key);
            protectedData(removed);
            var text = old.copy();
            text.getCompound(KEY).getCompound(HARE).putString(key, "incompatible");
            protectedData(text);
            damaged += 2;
        }
        for (double value : new double[] {-1, 0, 52.01, 100, Double.NaN, Double.POSITIVE_INFINITY}) {
            var broken = old.copy();
            broken.getCompound(KEY).getCompound(HARE).putDouble("blade", value);
            protectedData(broken);
            damaged++;
        }
        var future = old.copy();
        future.getCompound(KEY).getCompound(HARE).putInt("v", 2);
        protectedData(future);
        var extra = old.copy();
        extra.getCompound(KEY).getCompound(HARE).putString("future", "do not replace");
        protectedData(extra);
        require(MIXED.equals(GuardianRoleRows.read(old, HARE, 96, FIRST)));
        System.out.println("GUARDIAN_LEGACY_OK protected=" + legacy + " old=0.22");
        System.out.println("GUARDIAN_ROLE_ROWS_OK malformed=" + (damaged + 4) + " remaining=" + data.getCompound(KEY).size());
    }
}
