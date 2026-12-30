package test.local.absfield;

import static test.local.absfield.NineArena.*;

import com.abyssredemption.absmod.boss.GuardianDamage.Source;
import com.abyssredemption.absmod.boss.GuardianJournal;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.boss.GuardianRoleReviews;
import com.abyssredemption.absmod.item.Petalweaver;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** Read the personal ledger separately from FTB team flags. */
final class NineLog {
    static final long CHAPTER = 0x1C4E810187B7DDC2L;
    static final int QUEST_COUNT = Integer.getInteger("absfield.questCount", 329);
    static final int[] VICTORIES = {0x1E, 0x1F, 0x20, 0x1C, 0x21, 0x22, 0x23, 0x24, 0x25};
    static final List<String> REVIEW = List.of("clear", "again", "clean", "overworld", "nether", "end");
    record Entry(int ticks, int hits, int losses) {}

    private NineLog() {}

    private static void flag(ServerPlayer p, String path, int suffix, boolean expected) {
        var goal = p.server.getAdvancements().get(Petalweaver.id("progression/" + path));
        check(goal != null && p.getAdvancements().getOrStartProgress(goal).isDone() == expected, "wrong goal " + path);
        var file = ServerQuestFile.INSTANCE;
        var quest = file.getQuest(0x56D0715C11000000L + suffix);
        check(quest != null && quest.getRewards().isEmpty() && quest.getTasks().size() == 1
                && quest.getTasks().iterator().next().getId() == 0x56D0715C22000000L + suffix
                && file.getTeamData(p).orElseThrow().isCompleted(quest) == expected, "wrong task " + path);
    }

    static List<Entry> validate(ServerPlayer p, int count, NineAudit audit, boolean reopen) {
        check(audit.problem == null, audit.problem);
        check(p.isAlive() && !p.getAbilities().invulnerable && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && audit.rank == (reopen ? 0 : count) && audit.rank == audit.wins, "wrong session or rank");
        check(ServerQuestFile.INSTANCE.getChapter(CHAPTER).getQuests().size() == QUEST_COUNT, "wrong quest chapter");
        var bag = p.getInventory();
        check(bag.countItem(item("cherry_crystal")) == 10 - count && bag.countItem(Items.GOLDEN_APPLE) == 9 - count
                && bag.countItem(item("field_guide")) == 1 && bag.countItem(Items.GLASS_BOTTLE) == (count == 9 ? 1 : 0)
                && p.getStats().getValue(Stats.ITEM_USED.get(Items.GOLDEN_APPLE)) == count, "kit not conserved");
        var persisted = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var root = persisted.getCompound("absmod:guardian_reviews");
        var roles = persisted.getCompound("absmod:guardian_roles");
        check(root.size() == count && roles.getAllKeys().equals(root.getAllKeys()), "wrong record count " + root);
        int clean = 0;
        var entries = new ArrayList<Entry>();
        for (var kind : KINDS) {
            boolean won = kind.tier() <= count;
            flag(p, kind.advancement(), VICTORIES[kind.ordinal()], won);
            check(bag.countItem(item(kind.trophy())) == (won ? 1 : 0) && GuardianRewards.pending(p, kind) == 0
                    && bag.countItem(kind.offering()) == (won ? 0 : 1)
                    && bag.countItem(staff(kind)) == 1 && root.contains(kind.id(), Tag.TAG_COMPOUND) == won,
                    "wrong inventory or missing record " + kind);
            var report = GuardianRoleReviews.snapshot(p, kind);
            if (!won) {
                check(report == null, "premature breakdown " + kind);
                continue;
            }
            double measured = reopen ? kind.health() : audit.staffLoss[kind.ordinal()];
            check(measured == kind.health() && report != null && report.total() == measured,
                    "missing or partial staff damage " + kind);
            for (var source : Source.values()) {
                boolean authorized = source == Source.STAFF;
                check(report.amount(source) == (authorized ? measured : 0)
                        && report.shareTenths(source) == (authorized ? 1000 : 0), "role mismatch " + kind + " " + source);
            }
            var data = root.getCompound(kind.id());
            for (String key : List.of("wins", "best", "last", "hits", "losses", "clean"))
                check(data.contains(key, Tag.TAG_INT), "missing field " + kind + "/" + key);
            var entry = new Entry(data.getInt("last"), data.getInt("hits"), data.getInt("losses"));
            int flawless = entry.losses == 0 ? 1 : 0;
            clean += flawless;
            check(data.getInt("wins") == 1 && data.getInt("best") == entry.ticks && data.getInt("clean") == flawless
                    && entry.ticks > 0 && entry.hits > 0 && entry.losses >= 0
                    && (reopen || entry.equals(audit.observed[kind.ordinal()])), "wrong record " + kind + "/" + data);
            int casts = p.getStats().getValue(Stats.ITEM_USED.get(staff(kind)));
            check(casts >= entry.hits, "missing cast statistics " + kind);
            entries.add(entry);
            if (reopen || kind.tier() == count) {
                System.out.println("NINE_ROW rank=" + kind.tier() + " ticks=" + entry.ticks + " hits=" + entry.hits
                        + " losses=" + entry.losses + " clean=" + flawless + " casts=" + casts + " crests=1 pending=0");
                System.out.println("NINE_REPORT rank=" + kind.tier() + " key=" + kind.id()
                        + " blade=" + report.blade() + " bow=" + report.bow() + " staff=" + report.staff()
                        + " gun=" + report.gun() + " other=" + report.other() + " share=" + report.shareTenths(Source.STAFF));
            }
        }
        flag(p, "nine_guardians", 0x26, count == 9);
        check(GuardianJournal.complete(p) == (count == 9), "wrong finale");
        boolean[] expected = {count > 0, false, clean > 0, count >= 4, count >= 7, count == 9};
        int flags = 0;
        for (int i = 0; i < expected.length; ++i) {
            flag(p, "review/" + REVIEW.get(i), 0x7B + i, expected[i]);
            if (expected[i]) flags |= 1 << i;
        }
        System.out.println("NINE_STATE count=" + count + " personal=" + flags + " ftb=" + flags + " clean=" + clean
                + " crystals=" + (10 - count) + " owner=" + p.getUUID() + " reopen=" + reopen);
        return List.copyOf(entries);
    }
}
