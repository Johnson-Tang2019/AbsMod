package test.local.absfield;

import static test.local.absfield.NaturalTrekField.check;

import com.abyssredemption.absmod.survey.FieldTemper;
import com.abyssredemption.absmod.survey.FieldTemper.Phase;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** The trial must never submit the mining report on the participant's behalf. */
final class NaturalTrialProof {
    private static final List<String> STAMPS = List.of("sample", "defeat", "complete", "overworld", "nether", "end");

    private NaturalTrialProof() {}

    static void state(ServerPlayer p, String label) {
        int mask = switch (label) {
            case "start" -> 0;
            case "mined" -> 1;
            case "defeated" -> 3;
            case "finished" -> 15;
            default -> throw new AssertionError(label);
        };
        Phase phase = switch (mask) {
            case 0 -> Phase.SEARCH;
            case 1 -> Phase.DEFEAT;
            case 3 -> Phase.RETURN;
            default -> null;
        };
        var state = FieldTemper.snapshot(p);
        check(phase == null ? state == null : state != null && state.phase() == phase
                && state.remainingTicks() > 0 && state.remainingTicks() <= 6000, "Wrong phase " + label + " " + state);
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        int personal = 0, ftb = 0;
        for (int i = 0; i < STAMPS.size(); i++) {
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/field_temper/" + STAMPS.get(i));
            var goal = p.server.getAdvancements().get(id);
            check(goal != null, "Missing goal " + id);
            if (p.getAdvancements().getOrStartProgress(goal).isDone()) personal |= 1 << i;
            var quest = file.getQuest(0x56D0715C1100008DL + i);
            check(quest != null && quest.getTasks().size() == 1, "Missing FTB " + id);
            var task = quest.getTasks().iterator().next();
            check(task.getCodeString().equals("%016X".formatted(0x56D0715C2200008DL + i))
                    && team.isCompleted(quest) == team.isCompleted(task), "Mismatched task " + id);
            if (team.isCompleted(task)) ftb |= 1 << i;
        }
        check(personal == mask && ftb == mask, label + " stamps " + personal + " quests " + ftb);
        var trek = file.getQuest(0x56D0715C11000078L);
        var report = p.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath("absmod", "progression/trek/opal"));
        check(trek != null && !team.isCompleted(trek) && trek.getTasks().size() == 1
                && !team.isCompleted(trek.getTasks().iterator().next()) && report != null
                && !p.getAdvancements().getOrStartProgress(report).isDone(), "Premature report during trial");
        System.out.println("NATURAL_TRIAL_STATE " + label + " " + phase + " " + personal + " " + ftb);
    }
}
