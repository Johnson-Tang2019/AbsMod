package com.abyssredemption.absmod.cat;

import com.abyssredemption.absmod.cat.CatJournalMenu.Control;
import com.abyssredemption.absmod.cat.CatJournalMenu.Row;
import com.abyssredemption.absmod.landmark.Landmark;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import static com.abyssredemption.absmod.cat.CatOutings.text;

/** Two short pages of destinations. A completed stop opens its own three-part travel note. */
final class CatOutingJournal {
    private static final int DESTINATIONS = CatJournalMenu.PAGE_SIZE - 2;

    private CatOutingJournal() {}

    static void open(ServerPlayer player, UUID cat, Runnable back) {
        index(player, cat, back, 0);
    }

    private static void index(ServerPlayer player, UUID cat, Runnable back, int page) {
        var observed = CatLife.store(player).observation(player.getUUID(), cat);
        if (observed == null || !observed.owned()) {
            CatJournalMenu.openPartners(player);
            return;
        }
        var book = CatOutings.reconcile(player, cat);
        var sites = Landmark.values();
        int last = (sites.length - 1) / DESTINATIONS;
        var rows = new ArrayList<Row>();
        for (int i = page * DESTINATIONS; i < Math.min(sites.length, (page + 1) * DESTINATIONS); i++) {
            var site = sites[i];
            var title = Component.translatable(site.title());
            if (book.saved(site)) {
                rows.add(new Row(title, text("clue." + site.getSerializedName()),
                        () -> read(player, cat, site, () -> index(player, cat, back, page))));
            } else {
                rows.add(new Row(title, text(book.waiting(site) ? "away" : "place." + site.getSerializedName()), null));
            }
        }
        rows.add(new Row(text("visit"), text("brush"), null));
        rows.add(new Row(text("home"), text("rest"), null));
        var title = text("title", book.size(), sites.length, CatLife.name(observed));
        CatJournalMenu.show(player, title, text("index", page + 1, last + 1), rows, List.of(
                new Control(text("back"), back),
                new Control(text("prev"), page > 0 ? () -> index(player, cat, back, page - 1) : null),
                new Control(text("next"), page < last ? () -> index(player, cat, back, page + 1) : null)));
    }

    private static void read(ServerPlayer player, UUID cat, Landmark site, Runnable back) {
        var observed = CatLife.store(player).observation(player.getUUID(), cat);
        if (observed == null || !observed.owned() || !CatOutings.reconcile(player, cat).saved(site)) {
            back.run();
            return;
        }
        var story = "note." + site.getSerializedName() + ".";
        var rows = List.of(new Row(text("scene"), text(story + "scene"), null),
                new Row(text("paws"), text(story + "paws"), null),
                new Row(text("dream"), text(story + "dream"), null));
        CatJournalMenu.show(player, Component.translatable(site.title()),
                text("signature", CatLife.name(observed)), rows, List.of(new Control(text("album"), back)));
    }
}
