package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.growth.MineralStep;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.survey.FieldTemperHints;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** Follow unlocked forms before recommending another world. Team checkmarks never grant movements. */
final class StepHints {
    private static final List<MineralStep> FORMS = List.of(MineralStep.DAWN, MineralStep.EMBER, MineralStep.TIDE);

    private StepHints() {}

    private static boolean needed(ServerPlayer player, MineralStep mode, boolean collection) {
        return mode != MineralStep.OFF && (!collection || !JourneyLog.earned(player, "mineral_step/" + mode.key()));
    }

    private static MineralStep goal(ServerPlayer player, String key, MineralStep selected) {
        var fixed = MineralStep.byKey(key.substring("mineral_step.".length()));
        if (fixed != MineralStep.OFF) return fixed;
        boolean collection = key.equals("mineral_step.complete");
        if (needed(player, selected, collection)) return selected;
        for (var form : FORMS) {
            if (needed(player, form, collection) && MineralSteps.unlocked(player, form)) return form;
        }
        var here = player.level().dimension() == Level.NETHER ? MineralStep.EMBER
                : player.level().dimension() == Level.END ? MineralStep.TIDE : MineralStep.DAWN;
        if (needed(player, here, collection)) return here;
        for (var form : FORMS) if (needed(player, form, collection)) return form;
        return MineralStep.OFF;
    }

    private static Component text(String key, Object... args) {
        return JourneyHints.text("mineral_step." + key, args);
    }

    static Component hint(ServerPlayer player, String key) {
        if (player.level().dimension() == CherryArena.DIMENSION) return JourneyHints.text("travel.arena");
        var state = MineralSteps.snapshot(player);
        var selected = MineralStep.byId(state.mode());
        var form = goal(player, key, selected);
        if (form == MineralStep.OFF) return JourneyHints.text("guide");
        if (!MineralSteps.unlocked(player, form)) {
            return FieldTemperHints.hint(player, switch (form) {
                case EMBER -> "field_temper.nether";
                case TIDE -> "field_temper.end";
                default -> "field_temper.overworld";
            });
        }
        if (selected != form) {
            if (!JourneyHints.has(player, JourneyHints.item("ember_honing_file"))) return text("file");
            return text("choose", Component.translatable("journey.absmod.mineral_step." + form.key() + ".name"));
        }
        if (key.equals("mineral_step.follow_up") && state.durationTicks() > 0)
            return text("strike", (state.durationTicks() + 19) / 20);
        if (!MineralSteps.holdsWeapon(player.getMainHandItem())) return text("weapon");
        if (state.cooldownTicks() > 0) return text("wait", (state.cooldownTicks() + 19) / 20);
        if (!player.onGround() || player.isInWater() || player.isPassenger() || player.isShiftKeyDown())
            return text("land");
        if (player.isUsingItem()) return text("release");
        return text(key.equals("mineral_step.follow_up") ? "chase" : "press", Component.keybind("key.absmod.mineral_step"));
    }
}
