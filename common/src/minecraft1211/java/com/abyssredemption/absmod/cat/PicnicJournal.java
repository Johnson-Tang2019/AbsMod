package com.abyssredemption.absmod.cat;

import com.abyssredemption.absmod.cat.CatJournalMenu.Control;
import com.abyssredemption.absmod.cat.CatJournalMenu.Row;
import com.abyssredemption.absmod.item.MilkshakeVariant;
import com.abyssredemption.absmod.spirit.Picnic;
import com.abyssredemption.absmod.spirit.Picnic.Food;
import com.abyssredemption.absmod.spirit.Picnic.History;
import com.abyssredemption.absmod.spirit.TeaKeepsakes;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import static com.abyssredemption.absmod.spirit.Picnic.text;

/** Five rows fit the existing bell screen. Every action rechecks the owner and the displayed soul. */
final class PicnicJournal {
    private final ServerPlayer owner;
    private final UUID soul;
    private final Runnable tea;

    private PicnicJournal(ServerPlayer owner, UUID soul, Runnable tea) {
        this.owner = owner;
        this.soul = soul;
        this.tea = tea;
    }

    static void open(ServerPlayer player, UUID soul, Runnable back) {
        new PicnicJournal(player, soul, back).home();
    }

    private History history() {
        var spirit = CatLife.spirit(owner, soul).orElse(null);
        if (owner.isSpectator() || spirit == null || !spirit.form().equals("spirit")) {
            tea.run();
            return null;
        }
        var history = Picnic.read(owner, soul);
        if (history == null) {
            owner.sendSystemMessage(text("protected"));
            tea.run();
        }
        return history;
    }

    private void home() {
        var history = history();
        if (history == null) return;
        var scene = Picnic.snapshot(owner);
        boolean seated = scene != null && soul.equals(scene.soul());
        var wish = seated ? scene.wish() : Picnic.wish(owner, soul);
        var heading = text("heading", history.foodCount(), Integer.bitCount(history.combinations()));
        var summary = seated ? text("now", (scene.remainingTicks() + 19) / 20,
                wish.treat().shortName(), wish.drink().shortName())
                : text("wish", wish.treat().shortName(), wish.drink().shortName());
        var rows = new ArrayList<Row>();
        for (int i = 0; i < 5; i++) {
            var food = Food.at(i);
            rows.add(new Row(food.shortName(), text(wish.accepts(food) ? "choice" : "count", history.count(food)),
                    () -> recipes(food)));
        }
        CatJournalMenu.show(owner, heading, summary, rows, List.of(
                new Control(text("back"), tea), new Control(text("rules"), this::rules),
                new Control(text("latest"), history.latest() < 0 ? null : () -> card(history.latest())),
                new Control(text("refresh"), this::home)));
    }

    private void rules() {
        if (history() == null) return;
        var rows = new ArrayList<Row>();
        for (String key : List.of("invite", "wait", "share", "diagonal", "camp")) {
            rows.add(new Row(text("rules." + key), text("rules." + key + ".detail"), null));
        }
        CatJournalMenu.show(owner, text("rules"), text("rules.tip"), rows,
                List.of(new Control(text("home"), this::home)));
    }

    private static Component cupLabel(MilkshakeVariant cup) {
        return cup == MilkshakeVariant.CHORUS ? text("cup_chorus") : TeaKeepsakes.name(cup);
    }

    private void recipes(Food food) {
        var history = history();
        if (history == null) return;
        var rows = new ArrayList<Row>();
        rows.add(new Row(text("recipe"), text("mix." + food.id()), null));
        for (var cup : Picnic.CUPS) {
            int index = food.index(cup);
            rows.add(new Row(cupLabel(cup), history.known(index) ? flags(history, index) : text("untried"),
                    () -> card(index)));
        }
        CatJournalMenu.show(owner, food.nameText(), text("choose"), rows,
                List.of(new Control(text("home"), this::home), new Control(text("rules"), this::rules)));
    }

    private static Component flags(History history, int index) {
        int bit = 1 << index;
        var parts = Component.empty();
        if ((history.wished() & bit) != 0) parts.append(text("tag.wish"));
        if ((history.paired() & bit) != 0) parts.append(text("tag.pair"));
        if ((history.camp() & bit) != 0) parts.append(text("tag.camp"));
        if ((history.moon() & bit) != 0) parts.append(text("tag.moon"));
        return parts.getSiblings().isEmpty() ? text("saved") : parts;
    }

    private void card(int index) {
        var history = history();
        if (history == null) return;
        Food food = Food.at(index / 4);
        MilkshakeVariant cup = Picnic.CUPS.get(index % 4);
        boolean known = history.known(index);
        var rows = List.of(
                new Row(cupLabel(cup), TeaKeepsakes.text("mix." + cup.itemId()), null),
                new Row(food.shortName(), text("mix." + food.id()), null),
                new Row(text("scene"), known ? Picnic.story(cup, food, "opening") : text("plan"), null),
                new Row(text("voice"), known ? Picnic.story(cup, food, "reply") : text("wait"), null),
                new Row(text("moments"), known ? flags(history, index) : text("pending"), null));
        CatJournalMenu.show(owner, text(known ? "memory" : "prepare"),
                text("pairing", TeaKeepsakes.name(cup), food.shortName()), rows, List.of(
                        new Control(text("cups"), () -> recipes(food)), new Control(text("home"), this::home),
                        new Control(text("next"), next(history, index))));
    }

    private Runnable next(History history, int current) {
        for (int i = 1; i < 20; i++) {
            int next = (current + i) % 20;
            if (history.known(next)) return () -> card(next);
        }
        return null;
    }
}
