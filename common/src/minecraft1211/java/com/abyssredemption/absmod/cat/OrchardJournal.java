package com.abyssredemption.absmod.cat;

import com.abyssredemption.absmod.cat.CatJournalMenu.Control;
import com.abyssredemption.absmod.cat.CatJournalMenu.Row;
import com.abyssredemption.absmod.garden.OrchardSeason;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.item.Petalweaver;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

/** Private orchard notes. Every page turn checks the hands and samples the server clock again. */
public final class OrchardJournal {
    private static final List<String> MARKS = List.of("gather", "pair", "pick", "cordial", "tart", "spring");
    private static final List<String> PAGES = List.of("book", "brush", "harvest", "treats", "spring");

    private OrchardJournal() {}

    public static boolean matches(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown()
                && player.getMainHandItem().getItem() instanceof FieldGuideItem
                && BuiltInRegistries.ITEM.getKey(player.getOffhandItem().getItem()).equals(Petalweaver.id("dew_cherries"));
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("orchard.absmod.ui." + key, args);
    }

    public static void open(ServerPlayer player) {
        show(player, "book");
    }

    private static void show(ServerPlayer player, String page) {
        if (!player.isAlive() || player.isSpectator() || !matches(player, InteractionHand.MAIN_HAND)) return;
        int seconds = OrchardSeason.secondsLeft(player);
        var marks = new ArrayList<Component>();
        int count = 0;
        for (String mark : MARKS) {
            boolean done = OrchardSeason.completed(player, mark);
            if (done) count++;
            marks.add(Component.translatable("orchard.absmod.ui." + (done ? "done" : "todo"), text("mark." + mark))
                    .withColor(done ? 0x256151 : 0x823457));
        }
        var rows = new ArrayList<Row>();
        if (page.equals("book")) {
            for (int i = 0; i < 3; i++) rows.add(new Row(marks.get(i), marks.get(i + 3), null));
            rows.add(new Row(text("book.next"), text(seconds > 0 ? "book.choose" : "book.start"), null));
            rows.add(new Row(text("book.timer"), text("book.refresh"), null));
        } else {
            for (int i = 0; i < CatJournalMenu.PAGE_SIZE; i++) {
                String key = page + "." + i;
                rows.add(new Row(text(key), text(key + ".hint"), null));
            }
        }
        var controls = new ArrayList<Control>();
        for (String target : PAGES) {
            controls.add(new Control(text("tab." + target), page.equals(target) ? null : () -> show(player, target)));
        }
        controls.add(new Control(text("refresh"), () -> show(player, page)));
        var summary = seconds > 0 ? text("time", count, seconds) : text("idle", count);
        CatJournalMenu.show(player, text("title", text("tab." + page)), summary, rows, controls);
    }
}
