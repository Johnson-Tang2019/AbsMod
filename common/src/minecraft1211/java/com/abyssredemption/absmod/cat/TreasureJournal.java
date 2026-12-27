package com.abyssredemption.absmod.cat;

import com.abyssredemption.absmod.cat.CatJournalMenu.Control;
import com.abyssredemption.absmod.cat.CatJournalMenu.Row;
import com.abyssredemption.absmod.landmark.TreasureHunt;
import com.abyssredemption.absmod.landmark.TreasureHunt.Result;
import com.abyssredemption.absmod.landmark.TreasureLeaf;
import com.abyssredemption.absmod.landmark.TreasureRules;
import com.abyssredemption.absmod.landmark.TreasureRules.Book;
import com.abyssredemption.absmod.landmark.TreasureRules.Phase;
import com.abyssredemption.absmod.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import static com.abyssredemption.absmod.landmark.TreasureHunt.text;

/** Server-created pages reuse the bell journal's bounded buttons. Only a presented action can advance a leaf. */
public final class TreasureJournal {
    private final ServerPlayer owner;

    private TreasureJournal(ServerPlayer owner) {
        this.owner = owner;
    }

    public static boolean matches(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown()
                && player.getMainHandItem().is(ModItems.FIELD_GUIDE.get()) && player.getOffhandItem().is(Items.SPYGLASS);
    }

    public static void open(ServerPlayer player) {
        if (matches(player, InteractionHand.MAIN_HAND)) new TreasureJournal(player).home();
    }

    private Book read() {
        if (owner.isSpectator() || !owner.isAlive() || !owner.getMainHandItem().is(ModItems.FIELD_GUIDE.get())
                || !owner.getOffhandItem().is(Items.SPYGLASS)) return null;
        var book = TreasureHunt.snapshot(owner);
        if (book == null) owner.sendSystemMessage(text("protected"));
        return book;
    }

    private static Row note(String title, Component detail) { return new Row(text(title), detail, null); }
    private static Control button(String label, Runnable action) { return new Control(text(label), action); }
    private static String code(Enum<?> key) { return key.name().toLowerCase(Locale.ROOT); }

    private void home() {
        var book = read();
        if (book == null) return;
        var rows = new ArrayList<Row>();
        for (int i = 0; i < TreasureRules.VOLUMES; i++) {
            int volume = i;
            rows.add(new Row(text("book." + i), text("leaves", book.leaves(i)), () -> volume(volume)));
        }
        rows.add(new Row(text("volumes"), text(book.mainEnding() ? "read" : "three"),
                book.mainEnding() ? () -> story("volumes", this::home) : null));
        rows.add(new Row(text("all"), text(book.epilogue() ? "read" : "six"),
                book.epilogue() ? () -> story("all", this::home) : null));
        var current = book.selected() < 0 ? null : TreasureLeaf.at(book.selected());
        Component next = current == null ? text("choose") : text("leaf." + current.id());
        CatJournalMenu.show(owner, text("title", book.volumes(), book.count()), text("current", next), rows,
                List.of(button("resume", current == null ? null : () -> page(book, current, Result.OK)),
                        button("rules", this::rules), button("refresh", this::home)));
    }

    private void rules() {
        if (read() == null) return;
        var rows = new ArrayList<Row>();
        for (int i = 0; i < 5; i++) rows.add(note("rule." + i, text("rule." + i + ".detail")));
        CatJournalMenu.show(owner, text("rules"), text("rule.tip"), rows, List.of(button("home", this::home)));
    }

    private void volume(int number) {
        var book = read();
        if (book == null) return;
        var rows = new ArrayList<Row>();
        for (int i = number * 2; i < number * 2 + 2; i++) {
            var leaf = TreasureLeaf.at(i);
            var phase = book.phase(i);
            rows.add(new Row(text("leaf." + leaf.id()), text("stage." + code(phase)), () -> select(book, leaf)));
        }
        rows.add(note("switch", text("switch.detail")));
        rows.add(note("goal", text("three")));
        rows.add(note("extra", text("six")));
        CatJournalMenu.show(owner, text("book." + number), text("branch"), rows,
                List.of(button("home", this::home), button("rules", this::rules)));
    }

    private void select(Book book, TreasureLeaf leaf) {
        if (book.phase(leaf.index()) == Phase.DONE) {
            story(leaf.id(), () -> volume(leaf.volume()));
            return;
        }
        result(book, leaf, TreasureHunt.select(owner, book, leaf));
    }

    private void result(Book shown, TreasureLeaf leaf, Result result) {
        if (result == Result.SURVIVAL || result == Result.PROTECTED || result == Result.STALE) {
            owner.sendSystemMessage(text(code(result)));
            home();
            return;
        }
        page(result == Result.OK ? read() : shown, leaf, result);
    }

    private void page(Book book, TreasureLeaf leaf, Result result) {
        if (book == null) return;
        var live = read();
        if (live == null) return;
        if (!book.equals(live) || book.selected() != leaf.index()) {
            home();
            return;
        }
        var phase = book.phase(leaf.index());
        if (phase == Phase.DONE) {
            story(leaf.id(), () -> volume(leaf.volume()));
            return;
        }
        var rows = new ArrayList<Row>();
        var heading = phase == Phase.RIDDLE ? text("leaf." + leaf.id()) : leaf.label();
        var status = result != Result.OK ? text(code(result)) : text("stage." + code(phase));
        switch (phase) {
            case RIDDLE -> {
                for (int i = 0; i < 3; i++) {
                    var option = leaf.options().get(i);
                    rows.add(choice(book, leaf, i, Component.translatable(option.title()),
                            text("land." + option.getSerializedName())));
                }
                rows.add(note("clue", text("riddle." + leaf.id())));
                rows.add(note("hint", text(result == Result.WRONG_SITE ? "location." + leaf.id() : "guess")));
            }
            case TRACE -> {
                rows.add(choice(book, leaf, 0, text("trace"), text("reach")));
                rows.add(note("location", text("location." + leaf.id())));
                rows.add(note("travel", text("travel.detail")));
                rows.add(note("empty", text("empty.detail")));
                rows.add(note("clue", text("riddle." + leaf.id())));
            }
            case ATTUNE -> {
                for (var ore : TreasureLeaf.Mineral.values()) {
                    rows.add(choice(book, leaf, ore.ordinal(), ore.label(),
                            text("mineral." + ore.key(), text(TreasureHunt.hasSample(owner, ore) ? "yes" : "no"))));
                }
                rows.add(note("seal", text(leaf.forward() ? "forward" : "reverse", leaf.origin() + 1)));
                rows.add(note("edge", text("edge.detail")));
            }
            case HUNT -> {
                var boss = leaf.site().guardian();
                rows.add(note("guardian", Component.translatable("entity.absmod." + boss.id())));
                rows.add(note("kit", text("kit." + leaf.id())));
                rows.add(note("altar", text(boss.tier() == 4 ? "altar.night" : "altar.day")));
                rows.add(note("finish", text("finish.detail")));
                rows.add(note("sample", leaf.mineral().label()));
            }
            default -> throw new IllegalStateException("unhandled phase");
        }
        CatJournalMenu.show(owner, heading, status, rows, List.of(button("volume", () -> volume(leaf.volume())),
                button("home", this::home), button("notes", () -> notes(leaf))));
    }

    private Row choice(Book book, TreasureLeaf leaf, int option, Component label, Component detail) {
        return new Row(label, detail, () -> result(book, leaf, TreasureHunt.act(owner, book, leaf, option)));
    }

    private void notes(TreasureLeaf leaf) {
        var book = read();
        if (book == null) return;
        if (book.selected() != leaf.index() && book.phase(leaf.index()) != Phase.DONE) {
            home();
            return;
        }
        var stage = book.phase(leaf.index());
        var locked = text("pending");
        var rows = List.of(
                note("clue", text("riddle." + leaf.id())),
                note("location", stage == Phase.RIDDLE ? locked : text("location." + leaf.id())),
                note("cache", stage.ordinal() < Phase.ATTUNE.ordinal() ? locked : text("cache." + leaf.id())),
                note("sample", stage.ordinal() < Phase.HUNT.ordinal() ? locked : leaf.mineral().label()),
                note("guide", text("guide.detail")));
        Runnable back = stage == Phase.DONE ? () -> story(leaf.id(), () -> volume(leaf.volume()))
                : () -> page(book, leaf, Result.OK);
        CatJournalMenu.show(owner, text("notes"), text("stage." + code(stage)), rows,
                List.of(button("resume", back), button("home", this::home)));
    }

    private void story(String key, Runnable back) {
        var book = read();
        if (book == null) return;
        boolean unlocked = switch (key) {
            case "volumes" -> book.mainEnding();
            case "all" -> book.epilogue();
            default -> java.util.Arrays.stream(TreasureLeaf.values()).anyMatch(leaf ->
                    leaf.id().equals(key) && book.phase(leaf.index()) == Phase.DONE);
        };
        if (!unlocked) {
            home();
            return;
        }
        var stem = "story." + key + ".";
        var rows = List.of(note("opening", text(stem + "a")), note("middle", text(stem + "b")),
                note("ending", text(stem + "c")));
        var controls = new ArrayList<Control>();
        controls.add(button("back", back));
        controls.add(button("home", this::home));
        for (var leaf : TreasureLeaf.values()) {
            if (leaf.id().equals(key)) controls.add(button("notes", () -> notes(leaf)));
        }
        CatJournalMenu.show(owner, text(stem + "title"), text("title", book.volumes(), book.count()), rows, controls);
    }
}
