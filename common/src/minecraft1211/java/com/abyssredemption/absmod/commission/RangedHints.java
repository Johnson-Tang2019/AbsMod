package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.combat.RangedPractice;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import static com.abyssredemption.absmod.commission.JourneyHints.text;

/** No target search: hints use only the owner's verified distances and signs. */
final class RangedHints {
    private RangedHints() {}

    static Component hint(ServerPlayer player, String key) {
        if (key.equals("ranged.middle")) return text("ranged.middle");
        if (key.equals("ranged.close_in") || key.equals("ranged.all_ranges")) {
            var bow = RangedPractice.snapshot(player, RangedPractice.BOW);
            if (key.equals("ranged.close_in")) {
                return bow.extraTicks() > 0 ? text("ranged.close", seconds(bow.extraTicks())) : text("ranged.far");
            }
            if ((bow.mask() & 4) == 0) return text("ranged.far");
            if ((bow.mask() & 2) == 0) return text("ranged.middle");
            return text("ranged.near");
        }
        var staff = RangedPractice.snapshot(player, RangedPractice.STAFF);
        boolean reverse = key.equals("ranged.reverse");
        if (reverse && staff.extraTicks() <= 0) return text("ranged.first");
        boolean left = reverse ? (staff.mask() & 2) != 0 : key.equals("ranged.left");
        if (staff.ticks() <= 0) return text(left ? "ranged.start_left" : "ranged.start_right");
        int moved = left ? -staff.amount() : staff.amount();
        if (moved >= RangedPractice.FOLD_DISTANCE * 10) return text("ranged.cast", seconds(staff.ticks()));
        return text(left ? "ranged.left" : "ranged.right", Math.max(0, moved / 10));
    }

    private static int seconds(int ticks) { return (ticks + 19) / 20; }
}
