package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.GuardianReviews.Summary;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** One versioned child per guardian, separate from the original solo records. Never repair unfamiliar data. */
final class GuardianRoleRows {
    private static final String ROOT = "absmod:guardian_roles";

    private GuardianRoleRows() {}

    private static boolean signature(CompoundTag row, Summary review) {
        return review.wins() > 0 && review.wins() < Integer.MAX_VALUE
                && row.getInt("wins") == review.wins() && row.getInt("best") == review.best()
                && row.getInt("last") == review.last() && row.getInt("hits") == review.hits()
                && row.getInt("losses") == review.losses() && row.getInt("clean") == review.clean();
    }

    static boolean typedSummary(CompoundTag row) {
        return row.contains("wins", Tag.TAG_INT) && row.contains("best", Tag.TAG_INT)
                && row.contains("last", Tag.TAG_INT) && row.contains("hits", Tag.TAG_INT)
                && row.contains("losses", Tag.TAG_INT) && row.contains("clean", Tag.TAG_INT);
    }

    @Nullable
    private static GuardianDamage decode(CompoundTag row, float health) {
        if (row.size() != 12 || !row.contains("v", Tag.TAG_INT) || row.getInt("v") != 1
                || !typedSummary(row)
                || !row.contains("blade", Tag.TAG_DOUBLE) || !row.contains("bow", Tag.TAG_DOUBLE)
                || !row.contains("staff", Tag.TAG_DOUBLE) || !row.contains("gun", Tag.TAG_DOUBLE)
                || !row.contains("other", Tag.TAG_DOUBLE)) return null;
        int wins = row.getInt("wins"), best = row.getInt("best"), clean = row.getInt("clean");
        if (wins < 1 || best < 1 || row.getInt("last") < best || row.getInt("hits") < 1
                || row.getInt("losses") < 0 || clean < 0 || clean > wins) return null;
        var loss = new GuardianDamage(row.getDouble("blade"), row.getDouble("bow"),
                row.getDouble("staff"), row.getDouble("gun"), row.getDouble("other"));
        return loss.complete(health) ? loss : null;
    }

    @Nullable
    static GuardianDamage read(CompoundTag data, String id, float health, Summary review) {
        var row = data.getCompound(ROOT).getCompound(id);
        return signature(row, review) ? decode(row, health) : null;
    }

    static void save(CompoundTag data, String id, float health, Summary review, @Nullable GuardianDamage damage) {
        if (data.contains(ROOT) && !data.contains(ROOT, Tag.TAG_COMPOUND)) return;
        var rows = data.getCompound(ROOT);
        if (rows.contains(id) && decode(rows.getCompound(id), health) == null) return;
        if (review.wins() == Integer.MAX_VALUE || damage == null || !damage.complete(health)) {
            // An incomplete newer clear must not display the preceding fight, even if times are identical.
            rows.remove(id);
            return;
        }
        var row = new CompoundTag();
        row.putInt("v", 1);
        row.putInt("wins", review.wins());
        row.putInt("best", review.best());
        row.putInt("last", review.last());
        row.putInt("hits", review.hits());
        row.putInt("losses", review.losses());
        row.putInt("clean", review.clean());
        row.putDouble("blade", damage.blade());
        row.putDouble("bow", damage.bow());
        row.putDouble("staff", damage.staff());
        row.putDouble("gun", damage.gun());
        row.putDouble("other", damage.other());
        rows.put(id, row);
        data.put(ROOT, rows);
    }
}
