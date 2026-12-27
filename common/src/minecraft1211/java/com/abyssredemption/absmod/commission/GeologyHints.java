package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.survey.Geology;
import com.abyssredemption.absmod.survey.GeologyNotes;
import com.abyssredemption.absmod.survey.GeologyNotes.Family;
import com.abyssredemption.absmod.survey.GeologyNotes.Ore;
import com.abyssredemption.absmod.survey.SurveyHints;
import com.abyssredemption.absmod.survey.VeinLensItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import static com.abyssredemption.absmod.commission.JourneyHints.text;

/** Pick a next action from personal strata and existing survey guidance, without probing the world. */
final class GeologyHints {
    private GeologyHints() {}

    static Component hint(ServerPlayer player, String key) {
        var snapshot = Geology.snapshot(player);
        var notes = snapshot.notes();
        if (notes == null) return text("geology.protected");
        var here = Geology.family(player.level());
        if (here == null) return text("travel.overworld");
        if (key.equals("geology.worlds") && notes.found(here)) {
            for (var family : Family.values()) if (!notes.found(family)) return survey(player, family);
        }
        if (key.equals("geology.layers") || key.equals("geology.span")) {
            if (here != Family.OPAL) return text("travel.overworld");
        }
        var ore = switch (here) {
            case OPAL -> Ore.STONE;
            case SILVER -> Ore.SILVER;
            case TIDE -> Ore.TIDE;
        };
        var state = BuiltInRegistries.BLOCK.get(Petalweaver.id(ore.block())).defaultBlockState();
        if (!player.getOffhandItem().isCorrectToolForDrops(state)
                && player.getInventory().items.stream().noneMatch(stack -> stack.isCorrectToolForDrops(state))) {
            return text(here == Family.TIDE ? "geology.diamond" : "geology.iron");
        }
        if (key.equals("geology.echo")) {
            if (snapshot.echoTicks() > 0) return text("geology.echo", (snapshot.echoTicks() + 19) / 20);
            if (player.getMainHandItem().getItem() instanceof VeinLensItem) return survey(player, here);
            return SurveyHints.hint(player, "survey.signal");
        }
        if (key.equals("geology.layers")) {
            return text(notes.entry(Ore.STONE) == null ? "geology.stone" : "geology.deep");
        }
        if (key.equals("geology.span") && notes.depthGoal() != null) {
            var goal = notes.depthGoal();
            return text(goal.higher() ? "geology.higher" : "geology.lower", goal.y());
        }
        if (key.equals("geology.methods")) {
            if (notes.hasSilk(here)) return text("geology.fortune");
            if (notes.hasFortune(here)) return text("geology.silk");
            return text("geology.enchant");
        }
        return survey(player, here);
    }

    private static Component survey(ServerPlayer player, Family family) {
        return SurveyHints.hint(player, switch (family) {
            case OPAL -> "survey.opal";
            case SILVER -> "survey.silver";
            case TIDE -> "survey.tide";
        });
    }
}
