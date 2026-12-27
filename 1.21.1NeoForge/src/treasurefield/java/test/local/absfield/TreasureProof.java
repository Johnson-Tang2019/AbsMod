package test.local.absfield;

import static test.local.absfield.TreasureField.check;

import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.landmark.TreasureHunt;
import com.abyssredemption.absmod.landmark.TreasureRules;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;

/** Compare six owner stamps, six FTB tasks, equipment and a separately advanced book after each click. */
final class TreasureProof {
    private static final List<String> GOALS = List.of("riddle", "trace", "attune", "clear", "volumes", "all");
    private final Set<String> granted = new HashSet<>();
    private final boolean reopen;
    private ServerPlayer owner;
    private UUID staff;
    private boolean duplicate;
    private int selected = -1, riddles, traced, attuned, cleared, revision;

    TreasureProof(boolean reopen) {
        this.reopen = reopen;
        NeoForge.EVENT_BUS.addListener(this::observe);
    }

    private void observe(AdvancementProgressEvent event) {
        if (event.getEntity() != owner || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        var id = event.getAdvancement().id();
        String prefix = "progression/treasure/";
        if (!id.getNamespace().equals("absmod") || !id.getPath().startsWith(prefix)) return;
        var key = id.getPath().substring(prefix.length());
        if (!granted.add(key)) duplicate = true;
        System.out.println("TREASURE_GRANT " + key);
    }

    void start(ServerPlayer p, int[] order, boolean quick) {
        owner = p;
        staff = p.getInventory().getItem(1).get(WeaponMastery.COMPONENT).id();
        var team = ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow();
        System.out.println("TREASURE_OWNER " + p.getUUID() + " team=" + team.getTeamId() + " staff=" + staff);
        if (reopen) {
            selected = order[order.length - 1];
            riddles = traced = attuned = 63;
            cleared = quick ? 1 : 63;
            revision = 24 + Integer.bitCount(cleared);
        } else {
            check(!p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).contains("absmod:treasure_hunt"),
                    "Journal written before selection");
        }
        state(p, reopen ? "restore" : "fresh");
    }

    void record(ServerPlayer p, int page, String step) {
        switch (step) {
            case "select" -> selected = page;
            case "riddle" -> riddles |= 1 << page;
            case "trace" -> traced |= 1 << page;
            case "attune" -> attuned |= 1 << page;
            case "clear" -> cleared |= 1 << page;
            default -> throw new IllegalArgumentException(step);
        }
        revision++;
        state(p, step + page);
    }

    void state(ServerPlayer p, String label) {
        var row = TreasureHunt.snapshot(p);
        var expected = new TreasureRules.Book(selected, riddles, traced, attuned, cleared, revision);
        check(expected.equals(row) && row.valid(), "Unexpected progress " + label + " " + row + " expected " + expected);
        int volumes = 0;
        for (int v = 0; v < 3; ++v) if ((cleared & 3 << (v * 2)) != 0) ++volumes;
        int mask = cleared == 63 ? 63 : volumes == 3 ? 31 : cleared > 0 ? 15 : attuned > 0 ? 7 : traced > 0 ? 3 : riddles > 0 ? 1 : 0;
        int victories = Integer.bitCount(cleared);
        var wand = p.getInventory().getItem(1);
        var stats = WeaponMastery.read(wand);
        check(p == owner && row.count() == victories && row.volumes() == volumes && row.mainEnding() == (volumes == 3)
                && row.epilogue() == (cleared == 63) && wand.is(TreasureRitual.staff())
                && wand.get(WeaponMastery.COMPONENT).id().equals(staff) && stats.rank() == 1
                && stats.kills() == victories && stats.points() == 5 * victories, "Changed weapon or book " + label);
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        check(!duplicate && granted.size() == (reopen ? 0 : Integer.bitCount(mask)), "Repeated progress " + granted);
        for (int i = 0; i < GOALS.size(); ++i) {
            var key = GOALS.get(i);
            boolean done = (mask & 1 << i) != 0;
            var goal = p.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath("absmod", "progression/treasure/" + key));
            var quest = file.getQuest(0x56D0715C110000A5L + i);
            check(granted.contains(key) == (!reopen && done) && goal != null
                    && p.getAdvancements().getOrStartProgress(goal).isDone() == done && quest != null
                    && team.isCompleted(quest) == done && quest.getTasks().size() == 1,
                    "Personal or team mismatch " + label + "/" + key);
            var task = quest.getTasks().iterator().next();
            check(task.getId() == 0x56D0715C220000A5L + i && team.isCompleted(task) == done
                    && team.getProgress(task) == (done ? 1 : 0), "Wrong task count " + key);
        }
        System.out.println("TREASURE_STATE " + label + " selected=" + selected + " riddles=" + riddles
                + " traces=" + traced + " attuned=" + attuned + " cleared=" + cleared + " rev=" + revision
                + " personal=" + mask + " ftb=" + mask + " kills=" + victories + " points=" + stats.points());
    }
}
