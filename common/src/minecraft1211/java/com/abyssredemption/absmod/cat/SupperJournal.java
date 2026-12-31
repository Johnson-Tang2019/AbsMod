package com.abyssredemption.absmod.cat;

import com.abyssredemption.absmod.cat.CatJournalMenu.Control;
import com.abyssredemption.absmod.cat.CatJournalMenu.Row;
import com.abyssredemption.absmod.garden.SpringFishing;
import com.abyssredemption.absmod.garden.SpringSupper;
import com.abyssredemption.absmod.item.FieldGuideItem;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** Read-only view of one diner's fishing timers, serving and permanent menu. */
public final class SupperJournal {
    private static final List<String> TABS = List.of("book", "menu", "steps", "drinks", "guests");
    private static final List<String> MARKS =
            List.of("meal", "tea", "cordial", "lantern", "cat", "menu");

    private SupperJournal() {}

    public static boolean matches(Player p, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND
                && !p.isShiftKeyDown()
                && p.getMainHandItem().getItem() instanceof FieldGuideItem
                && p.getOffhandItem().is(Items.BOWL);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("supper.absmod.ui." + key, args);
    }

    private static Component mark(Component title, boolean done) {
        return Component.translatable(
                        done ? "supper.absmod.ui.done" : "supper.absmod.ui.todo", title)
                .withColor(done ? 0x256151 : 0x823457);
    }

    public static void open(ServerPlayer p) {
        show(p, "book");
    }

    private static void show(ServerPlayer p, String page) {
        if (!p.isAlive() || p.isSpectator() || !matches(p, InteractionHand.MAIN_HAND)) return;
        var meal = SpringSupper.status(p);
        int flags = SpringSupper.combinations(p);
        int count = Integer.bitCount(flags);
        var rows = new ArrayList<Row>();
        switch (page) {
            case "book" -> {
                int cod = SpringFishing.remaining(p, Items.COD);
                int salmon = SpringFishing.remaining(p, Items.SALMON);
                int pair = SpringFishing.pairSeconds(p);
                rows.add(
                        new Row(
                                text("catch", cod, salmon),
                                pair > 0 ? text("second", pair) : text("bank"),
                                null));
                rows.add(new Row(text("pot"), text("stir"), null));
                if (meal == null) {
                    rows.add(new Row(text("start"), text("hunger"), null));
                    rows.add(new Row(text("after"), text("within"), null));
                } else {
                    Component fish = text(meal.cod() ? "cod" : "salmon");
                    rows.add(
                            new Row(
                                    text(meal.drink() ? "eaten" : "eat", fish),
                                    meal.drink()
                                            ? text(
                                                    !meal.cat()
                                                            ? "cat_no"
                                                            : meal.seated()
                                                                    ? "cat_yes"
                                                                    : "cat_left")
                                            : text("hunger"),
                                    null));
                    rows.add(
                            new Row(
                                    text(meal.near() ? "warm" : "away"),
                                    text(meal.drink() && !meal.sameNight() ? "late" : "lamp"),
                                    null));
                }
                rows.add(new Row(text("refresh"), text("reset"), null));
            }
            case "menu" -> {
                for (int i = 0; i < SpringSupper.PAIRS.size(); i++) {
                    boolean taken = (flags & (1 << i)) != 0;
                    String recipe = SpringSupper.PAIRS.get(i);
                    rows.add(
                            new Row(
                                    mark(text(recipe), taken),
                                    text(recipe.endsWith("_tea") ? "fire" : "swim"),
                                    null));
                }
                rows.add(new Row(text("own"), text("repeat"), null));
            }
            case "steps" -> {
                var awards = new ArrayList<Component>();
                for (String step : MARKS)
                    awards.add(
                            mark(
                                    Component.translatable(
                                            "journey.absmod.spring_supper." + step + ".name"),
                                    SpringSupper.completed(p, step)));
                for (int i = 0; i < 3; i++)
                    rows.add(new Row(awards.get(i * 2), awards.get(i * 2 + 1), null));
                rows.add(new Row(text("pages"), text("quests"), null));
                rows.add(new Row(text("leave"), text("keep"), null));
            }
            default -> {
                for (int i = 0; i < CatJournalMenu.PAGE_SIZE; i++) {
                    String key = page + "." + i;
                    rows.add(new Row(text(key), text(key + ".hint"), null));
                }
            }
        }
        var controls = new ArrayList<Control>();
        for (String target : TABS) {
            controls.add(
                    new Control(
                            text("tab." + target),
                            page.equals(target) ? null : () -> show(p, target)));
        }
        controls.add(new Control(text("refresh"), () -> show(p, page)));
        var summary =
                meal == null
                        ? text("idle", count)
                        : text(meal.drink() ? "sips" : "plate", count, meal.seconds());
        CatJournalMenu.show(p, text("title", text("tab." + page)), summary, rows, controls);
    }
}
