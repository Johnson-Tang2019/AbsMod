package com.abyssredemption.absmod.cat;

import com.abyssredemption.absmod.cat.CatJournalMenu.Control;
import com.abyssredemption.absmod.cat.CatJournalMenu.Row;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.survey.Geology;
import com.abyssredemption.absmod.survey.GeologyNotes;
import com.abyssredemption.absmod.survey.GeologyNotes.Family;
import com.abyssredemption.absmod.survey.GeologyNotes.Ore;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

/** Personal, read-only geology pages. All clicks rebuild the view from the owner's current local records. */
public final class GeologyJournal {
    private GeologyJournal() {}

    public static boolean matches(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown()
                && player.getMainHandItem().getItem() instanceof FieldGuideItem && player.getOffhandItem().is(Items.FLINT);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("geology.absmod." + key, args);
    }

    public static void open(ServerPlayer player) { show(player, -1); }

    private static void show(ServerPlayer player, int page) {
        if (player.isSpectator() || !player.isAlive() || !matches(player, InteractionHand.MAIN_HAND)) return;
        var notes = Geology.snapshot(player).notes();
        if (notes == null) {
            CatJournalMenu.show(player, text("unavailable"), text("protected"), List.of(), List.of());
        } else if (page < 0) {
            index(player, notes);
        } else if (page < Ore.values().length) {
            sample(player, notes, Ore.values()[page]);
        } else {
            route(player, notes);
        }
    }

    private static Component name(Ore ore) { return text("ore." + ore.key()); }
    private static Component seek(Ore ore) { return text("seek." + ore.key()); }

    private static void index(ServerPlayer player, GeologyNotes notes) {
        var rows = new ArrayList<Row>();
        for (var ore : Ore.values()) {
            var entry = notes.entry(ore);
            var data = entry == null ? seek(ore) : text("seen", entry.count(), entry.lowest(), entry.highest());
            rows.add(new Row(name(ore), data, () -> show(player, ore.ordinal())));
        }
        rows.add(new Row(text("plan"), next(notes), () -> show(player, Ore.values().length)));
        CatJournalMenu.show(player, text("title"), text("summary.index", notes.found(), notes.worlds()), rows, List.of());
    }

    private static void sample(ServerPlayer player, GeologyNotes notes, Ore ore) {
        var entry = notes.entry(ore);
        var rows = new ArrayList<Row>();
        rows.add(new Row(text("rock"), text("rock." + ore.key()), null));
        if (entry == null) {
            for (String key : List.of("range", "last", "tools")) rows.add(new Row(text(key), text("unseen"), null));
        } else {
            var biome = ResourceLocation.parse(entry.biome());
            var display = Component.translatableWithFallback(biome.toLanguageKey("biome"), entry.biome());
            rows.add(new Row(text("range"), text("heights", entry.lowest(), entry.highest()), null));
            rows.add(new Row(text("last"), text("at", entry.last(), display), null));
            rows.add(new Row(text("tools"), text("tally", entry.plain(), entry.silk(), entry.fortune()), null));
        }
        rows.add(new Row(text("tip"), tip(notes, ore), null));
        var controls = List.of(back(player),
                new Control(text("previous"), () -> show(player, Math.floorMod(ore.ordinal() - 1, Ore.values().length))),
                new Control(text("next"), () -> show(player, (ore.ordinal() + 1) % Ore.values().length)));
        var summary = entry == null ? text("summary.empty") : text("summary.ore", entry.count(), entry.echoes());
        CatJournalMenu.show(player, text("sample", name(ore)), summary, rows, controls);
    }

    private static Control back(ServerPlayer player) { return new Control(text("back"), () -> open(player)); }

    private static Component next(GeologyNotes notes) {
        if (notes.entry(Ore.STONE) == null) return seek(Ore.STONE);
        if (notes.entry(Ore.DEEP) == null) return seek(Ore.DEEP);
        if (notes.depthGoal() != null) return depth(notes.depthGoal());
        if (notes.entry(Ore.SILVER) == null) return seek(Ore.SILVER);
        if (notes.entry(Ore.TIDE) == null) return seek(Ore.TIDE);
        if ((notes.marks() & GeologyNotes.ECHO) == 0) return text("listen");
        if ((notes.marks() & GeologyNotes.METHODS) == 0) return methods(notes, Family.OPAL);
        return text("explore");
    }

    private static Component depth(GeologyNotes.DepthGoal goal) {
        return text(goal.higher() ? "higher" : "lower", goal.y());
    }

    private static Component methods(GeologyNotes notes, Family family) {
        if (notes.hasSilk(family)) return text("fortune");
        return text(notes.hasFortune(family) ? "silk" : "enchant");
    }

    private static Component tip(GeologyNotes notes, Ore ore) {
        var entry = notes.entry(ore);
        if (entry == null) return seek(ore);
        if (ore.family() == Family.OPAL) {
            if (notes.entry(Ore.STONE) == null) return seek(Ore.STONE);
            if (notes.entry(Ore.DEEP) == null) return seek(Ore.DEEP);
            if (notes.depthGoal() != null) return depth(notes.depthGoal());
        }
        if (entry.echoes() == 0) return text("listen");
        if (!notes.hasSilk(ore.family()) || !notes.hasFortune(ore.family())) return methods(notes, ore.family());
        return text("use." + ore.key());
    }

    private static void route(ServerPlayer player, GeologyNotes notes) {
        var rows = List.of(
                new Row(text("tip"), next(notes), null),
                new Row(text("picks"), text("make.picks"), null),
                new Row(text("lens"), text("make.lens"), null),
                new Row(text("methods"), text("make.enchants"), null),
                new Row(text("legacy"), text("legacy.where"), null));
        CatJournalMenu.show(player, text("route"), text("summary.route", notes.span()), rows, List.of(back(player)));
    }
}
