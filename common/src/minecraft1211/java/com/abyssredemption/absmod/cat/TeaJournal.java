package com.abyssredemption.absmod.cat;

import com.abyssredemption.absmod.cat.CatJournalMenu.Control;
import com.abyssredemption.absmod.cat.CatJournalMenu.Row;
import com.abyssredemption.absmod.item.MilkshakeVariant;
import com.abyssredemption.absmod.spirit.TeaKeepsakes;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

import static com.abyssredemption.absmod.spirit.TeaKeepsakes.name;
import static com.abyssredemption.absmod.spirit.TeaKeepsakes.text;

/** Reuse the read-only bell menu, with one row per recipe and one for the latest tea game. */
final class TeaJournal {
    private TeaJournal() {}

    static void open(ServerPlayer player, UUID soul, Runnable back, Runnable games) {
        var spirit = CatLife.spirit(player, soul).orElse(null);
        if (spirit == null || !spirit.form().equals("spirit") || player.isSpectator()) {
            back.run();
            return;
        }
        var history = TeaKeepsakes.read(player, soul);
        if (history == null) {
            player.sendSystemMessage(text("unavailable"));
            back.run();
            return;
        }
        var nearby = CatLife.nearbySpirit(player, spirit);
        int seconds = nearby == null ? 0 : nearby.tea.secondsLeft(player);
        var summary = seconds > 0 ? text("remaining", seconds) : text("invite");
        var rows = new ArrayList<Row>();
        Runnable refresh = () -> open(player, soul, back, games);
        for (var flavor : TeaKeepsakes.FLAVORS) {
            boolean tasted = history.tasted().contains(flavor);
            rows.add(new Row(name(flavor), text(tasted ? "known" : "unknown", text("hint." + flavor.itemId())),
                    () -> recipe(player, soul, flavor, refresh)));
        }
        rows.add(new Row(text("pair"), history.game() == null ? text("no_game")
                : text("together", name(history.cup()), history.game().title()), null));
        var sword = spirit.carrier().orElseThrow().sword().getHoverName();
        CatJournalMenu.show(player, text("title", history.tasted().size(), TeaKeepsakes.FLAVORS.size(), sword),
                summary, rows, List.of(new Control(text("back"), back), new Control(text("refresh"), refresh),
                        new Control(text("play"), nearby == null ? null : games),
                        new Control(com.abyssredemption.absmod.spirit.Picnic.text("title"),
                                () -> PicnicJournal.open(player, soul, refresh))));
    }

    private static void recipe(ServerPlayer player, UUID soul, MilkshakeVariant flavor, Runnable refresh) {
        var spirit = CatLife.spirit(player, soul).orElse(null);
        var history = TeaKeepsakes.read(player, soul);
        if (spirit == null || !spirit.form().equals("spirit") || player.isSpectator() || history == null) {
            refresh.run();
            return;
        }
        var notes = history.tasted().contains(flavor) ? text("memory." + flavor.itemId()) : text("untried");
        var rows = List.of(new Row(text("recipe"), text("mix." + flavor.itemId()), null),
                new Row(text("table"), text("prepare"), null),
                new Row(text("ring"), text("serve"), null),
                new Row(text("play"), text("rules"), null),
                new Row(text("memory"), notes, null));
        CatJournalMenu.show(player, name(flavor), text("recipe_hint"), rows,
                List.of(new Control(text("return"), refresh)));
    }
}
