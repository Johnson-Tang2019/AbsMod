package test.local.absfield;

import static test.local.absfield.GunPracticeField.check;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.combat.GunPractice;
import com.abyssredemption.absmod.combat.TechniqueRecords;
import com.abyssredemption.absmod.commission.JourneyHints;
import com.abyssredemption.absmod.commission.JourneyLog;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;

/** Observe personal and team progress separately, including after a completely new client connection. */
final class GunLedger {
    private static final List<String> KEYS = List.of("tempo", "switch", "loop", "reload", "follow", "reserve");
    private final Set<String> awarded = new HashSet<>();
    private final boolean reopen;
    private ServerPlayer owner;
    private boolean repeat;

    GunLedger(boolean reopen) {
        this.reopen = reopen;
        NeoForge.EVENT_BUS.addListener(this::progress);
    }

    void attach(ServerPlayer player) {
        owner = player;
        System.out.println("GUN_PRACTICE_OWNER " + player.getUUID() + " team="
                + ServerQuestFile.INSTANCE.getTeamData(player).orElseThrow().getTeamId());
    }

    private void progress(AdvancementProgressEvent event) {
        if (event.getEntity() != owner || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        var id = event.getAdvancement().id();
        var prefix = "progression/gun_practice/";
        if (!id.getNamespace().equals("absmod") || !id.getPath().startsWith(prefix)) return;
        var key = id.getPath().substring(prefix.length());
        if (!awarded.add(key)) repeat = true;
        System.out.println("GUN_PRACTICE_GRANT " + key);
    }

    void state(ServerPlayer p, String label, int expected, int ammo, boolean available) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        check(p == owner && !repeat && awarded.size() == (reopen ? 0 : Integer.bitCount(expected)),
                "Repeated grant or missing progress " + label + " " + awarded);
        for (int i = 0; i < KEYS.size(); ++i) {
            var key = KEYS.get(i);
            boolean done = (expected & 1 << i) != 0;
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/gun_practice/" + key);
            var goal = p.server.getAdvancements().get(id);
            var quest = file.getQuest(0x56D0715C110000B1L + i);
            check(awarded.contains(key) == (done && !reopen) && goal != null
                    && p.getAdvancements().getOrStartProgress(goal).isDone() == done && quest != null
                    && team.isCompleted(quest) == done && quest.getTasks().size() == 1, "Bad progress " + label + "/" + key
                    + " event=" + awarded.contains(key) + " personal=" + (goal != null
                    && p.getAdvancements().getOrStartProgress(goal).isDone()) + " ftb=" + (quest != null && team.isCompleted(quest))
                    + " tick=" + p.level().getGameTime());
            var task = quest.getTasks().iterator().next();
            check(task.getId() == 0x56D0715C220000B1L + i && team.isCompleted(task) == done
                    && team.getProgress(task) == (done ? 1 : 0), "Bad FTB task " + key);
        }
        var records = TechniqueRecords.snapshot(p);
        if (!available) {
            var options = JourneyLog.PAGES.stream().flatMap(List::stream)
                    .filter(entry -> entry.key().startsWith("gun_practice.")).toList();
            check(options.size() == KEYS.size(), "Missing optional gun entries");
            for (int i = 0; i < options.size(); ++i) {
                var entry = options.get(i);
                var hint = JourneyHints.hint(p, entry);
                check(entry.key().equals("gun_practice." + KEYS.get(i)) && entry.page() == 203 + i
                        && entry.icon().getNamespace().equals("minecraft")
                        && hint.getContents() instanceof TranslatableContents text
                        && text.getKey().equals("pin.absmod.hint.trial.optional"), "Non-optional gun hint " + entry.key());
            }
            System.out.println("GUN_PRACTICE_OPTIONAL goals=6 pages=203-208 hint=trial.optional");
        }
        check(records.available() && records.score(Role.GUN).count() == 0 && !records.passed().contains(Role.GUN),
                "Slow or split hits counted as the old four-shot exercise");
        var row = GunPractice.snapshot(p);
        check(row.available() == available && row.ammo() == ammo, "Invalid gun state " + label + " " + row);
        if (ammo < 0 || label.equals("cold") || label.equals("start")) {
            check(row.switchTicks() == 0 && row.loopTicks() == 0 && row.startTicks() == 0
                    && !row.pending() && row.followTicks() == 0, "Session survived " + label);
        }
        System.out.println("GUN_PRACTICE_STATE " + label + " personal=" + expected + " ftb=" + expected
                + " available=" + available + " ammo=" + row.ammo() + " switch=" + row.switchTicks()
                + " loop=" + row.loopTicks() + " start=" + row.startTicks() + " pending=" + row.pending()
                + " follow=" + row.followTicks() + " now=" + p.level().getGameTime());
    }
}
