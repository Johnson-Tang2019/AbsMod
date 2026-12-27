package test.local.absfield;

import static test.local.absfield.RangedField.check;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.combat.RangedPractice;
import com.abyssredemption.absmod.combat.TechniqueRecords;
import com.abyssredemption.absmod.growth.WeaponMastery;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;

/** Observe personal and team progress separately, including after a completely new client connection. */
final class RangedLedger {
    private static final List<String> KEYS = List.of("middle", "close_in", "all_ranges", "left", "right", "reverse");
    private final Set<String> awarded = new HashSet<>();
    private final boolean reopen;
    private ServerPlayer owner;
    private boolean repeat;

    RangedLedger(boolean reopen) {
        this.reopen = reopen;
        NeoForge.EVENT_BUS.addListener(this::progress);
    }

    void attach(ServerPlayer player) {
        owner = player;
        System.out.println("RANGED_OWNER " + player.getUUID() + " team="
                + ServerQuestFile.INSTANCE.getTeamData(player).orElseThrow().getTeamId());
    }

    private void progress(AdvancementProgressEvent event) {
        if (event.getEntity() != owner || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        var id = event.getAdvancement().id();
        var prefix = "progression/ranged/";
        if (!id.getNamespace().equals("absmod") || !id.getPath().startsWith(prefix)) return;
        var key = id.getPath().substring(prefix.length());
        if (!awarded.add(key)) repeat = true;
        System.out.println("RANGED_GRANT " + key);
    }

    void state(ServerPlayer p, String label, int expected) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        check(p == owner && !repeat && awarded.size() == (reopen ? 0 : Integer.bitCount(expected)),
                "Repeated grant or missing progress " + label + " " + awarded);
        for (int i = 0; i < KEYS.size(); ++i) {
            var key = KEYS.get(i);
            boolean done = (expected & 1 << i) != 0;
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/ranged/" + key);
            var goal = p.server.getAdvancements().get(id);
            var quest = file.getQuest(0x56D0715C110000ABL + i);
            check(awarded.contains(key) == (done && !reopen) && goal != null
                    && p.getAdvancements().getOrStartProgress(goal).isDone() == done && quest != null
                    && team.isCompleted(quest) == done && quest.getTasks().size() == 1, "Bad progress " + label + "/" + key);
            var task = quest.getTasks().iterator().next();
            check(task.getId() == 0x56D0715C220000ABL + i && team.isCompleted(task) == done
                    && team.getProgress(task) == (done ? 1 : 0), "Bad FTB task " + key);
        }
        var inv = p.getInventory();
        for (int i = 0; i < 4; i++) {
            var record = WeaponMastery.read(inv.getItem(i));
            check(record.kills() == 0 && record.points() == 0 && record.rank() == 0, "Spoofed mastery");
        }
        var bow = RangedPractice.snapshot(p, RangedPractice.BOW);
        var staff = RangedPractice.snapshot(p, RangedPractice.STAFF);
        var records = TechniqueRecords.snapshot(p);
        check(records.available(), "Invalid trial data");
        var archery = records.score(Role.BOW);
        var wand = records.score(Role.STAFF);
        System.out.println("RANGED_LEGACY " + label + " bow=" + archery.count() + "," + archery.last() + ","
                + archery.best() + " staff=" + wand.count() + "," + wand.last() + "," + wand.best());
        System.out.println("RANGED_STATE " + label + " personal=" + expected + " ftb=" + expected
                + " arrows=" + inv.countItem(Items.ARROW) + " wear=" + inv.getItem(0).getDamageValue() + ","
                + inv.getItem(1).getDamageValue() + "," + inv.getItem(2).getDamageValue() + "," + inv.getItem(3).getDamageValue()
                + " mastery=0 bow=" + values(bow) + " staff=" + values(staff) + " now=" + p.level().getGameTime());
    }

    private static String values(RangedPractice.Snapshot row) {
        return row.role() + "," + row.amount() + "," + row.ticks() + "," + row.mask() + "," + row.extraTicks();
    }
}
