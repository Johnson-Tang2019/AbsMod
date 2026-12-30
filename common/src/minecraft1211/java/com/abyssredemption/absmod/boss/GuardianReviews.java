package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** One server-owned row per guardian. No coordinates, item data, or other players are stored. */
public final class GuardianReviews {
    static final String ROOT = "absmod:guardian_reviews";
    private static final Summary EMPTY = new Summary(0, 0, 0, 0, 0, 0);

    private GuardianReviews() {}

    /** Immutable, personal values. Times are server ticks. Hits and losses describe the last clear. */
    public record Summary(int wins, int best, int last, int hits, int losses, int clean) {
        private static Summary read(CompoundTag row) {
            if (!GuardianRoleRows.typedSummary(row)) return EMPTY;
            int wins = row.getInt("wins"), best = row.getInt("best"), last = row.getInt("last");
            int hits = row.getInt("hits"), losses = row.getInt("losses"), clean = row.getInt("clean");
            if (wins < 1 || best < 1 || last < best || hits < 1 || losses < 0 || clean < 0 || clean > wins)
                return EMPTY;
            return new Summary(wins, best, last, hits, losses, clean);
        }

        private static int plusOne(int value) {
            return value == Integer.MAX_VALUE ? value : value + 1;
        }

        private Summary append(SoloAttempt.Result fight) {
            int fastest = wins == 0 ? fight.ticks() : Math.min(fight.ticks(), best);
            return new Summary(plusOne(wins), fastest, fight.ticks(), fight.hits(), fight.losses(),
                    fight.losses() == 0 ? plusOne(clean) : clean);
        }

        private void save(CompoundTag row) {
            row.putInt("wins", wins);
            row.putInt("best", best);
            row.putInt("last", last);
            row.putInt("hits", hits);
            row.putInt("losses", losses);
            row.putInt("clean", clean);
        }
    }

    /** Read from the server thread. Viewing an empty journal must never create a record. */
    public static Summary snapshot(ServerPlayer player, GuardianKind guardian) {
        return Summary.read(player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getCompound(ROOT).getCompound(guardian.id()));
    }

    static String seconds(int ticks) {
        return String.format(Locale.ROOT, "%.2f", ticks / 20.0);
    }

    private static boolean writable(CompoundTag parent, String key) {
        return !parent.contains(key) || parent.contains(key, Tag.TAG_COMPOUND);
    }

    record Change(Summary before, Summary after) {}

    /** Append only readable 0.22 counters. Existing partial rows never become a fresh win. */
    @Nullable
    static Change save(CompoundTag root, String id, float health, SoloAttempt.Result fight,
                       GuardianDamage.Track roleDamage) {
        var data = root.getCompound(Player.PERSISTED_NBT_TAG);
        var rows = data.getCompound(ROOT);
        if (!writable(root, Player.PERSISTED_NBT_TAG) || !writable(data, ROOT) || !writable(rows, id)) return null;
        var row = rows.getCompound(id);
        var before = Summary.read(row);
        if (rows.contains(id) && before.wins() == 0) return null;
        var after = before.append(fight);
        after.save(row);
        rows.put(id, row);
        data.put(ROOT, rows);
        root.put(Player.PERSISTED_NBT_TAG, data);
        GuardianRoleRows.save(data, id, health, after, roleDamage == null ? null : roleDamage.finish(fight.hits()));
        return new Change(before, after);
    }

    static void record(ServerPlayer player, GuardianKind guardian, SoloAttempt.Result fight,
                       GuardianDamage.Track roleDamage) {
        if (fight == null || !MoonveilRitual.survival(player)
                || player.server.getPlayerList().getPlayer(player.getUUID()) != player) return;
        var change = save(player.getPersistentData(), guardian.id(), guardian.health(), fight, roleDamage);
        if (change == null) return;
        NetherEchoRoute.won(player, guardian);
        var before = change.before();
        var after = change.after();

        BladeAdvancements.award(player, "review/clear");
        if (after.wins() >= 2) BladeAdvancements.award(player, "review/again");
        if (after.clean() > 0) BladeAdvancements.award(player, "review/clean");
        boolean region = true;
        for (var other : GuardianKind.values()) {
            if (other.dimension() == guardian.dimension() && snapshot(player, other).wins() == 0) {
                region = false;
                break;
            }
        }
        if (region) {
            String realm = guardian.dimension() == Level.OVERWORLD ? "overworld"
                    : guardian.dimension() == Level.NETHER ? "nether" : "end";
            BladeAdvancements.award(player, "review/" + realm);
        }
        String note = before.wins() == 0 ? "first" : after.best() < before.best() ? "faster" : "again";
        player.displayClientMessage(Component.translatable("guide.absmod.review.result",
                Component.translatable("entity.absmod." + guardian.id()), seconds(after.last()), after.hits(),
                after.losses(), Component.translatable("guide.absmod.review." + note)).withStyle(ChatFormatting.LIGHT_PURPLE), false);
    }
}
