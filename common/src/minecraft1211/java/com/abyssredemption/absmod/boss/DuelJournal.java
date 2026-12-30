package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.DuelRecords.Summary;
import java.util.List;
import java.util.function.Function;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;

/** Guardian journal pages 43–47. Only the reader's stored results are used. */
final class DuelJournal {
    static final int INDEX = 43;
    private static final List<String> ORDER = List.of("hare_draw", "wing_cast", "fox_reload", "hart_return");
    private static final int ROSE = 0x8b3354;
    private static final int INK = 0x50374e;
    private static final int JADE = 0x126449;

    private DuelJournal() {}

    static void append(ServerPlayer owner, List<Filterable<Component>> pages) {
        addPages(pages, id -> DuelRecords.readable(owner, id) ? DuelRecords.snapshot(owner, id) : null);
    }

    private static MutableComponent text(String name, Object... args) {
        return Component.translatable("guide.absmod.duel." + name, args);
    }

    private static MutableComponent link(MutableComponent label, int page, int color) {
        return label.withStyle(style -> style.withColor(color)
                .withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, Integer.toString(page))));
    }

    /** The lookup returns null for an unreadable entry. A valid zero-tick win remains a real result. */
    static void addPages(List<Filterable<Component>> pages, Function<String, Summary> lookup) {
        var index = text("title").withColor(ROSE);
        pages.add(Filterable.passThrough(index));
        for (int i = 0; i < ORDER.size(); ++i) {
            String id = ORDER.get(i);
            var row = lookup.apply(id);
            boolean done = row != null && row.wins() > 0;
            var name = Component.literal(row == null ? "? " : done ? "+ " : "- ").append(text("title." + id));
            index.append("\n").append(link(name, INDEX + 1 + i, done ? JADE : row == null ? ROSE : INK));

            var page = text("title." + id).withColor(ROSE)
                    .append("\n").append(text("solo").withColor(INK))
                    .append("\n").append(text("tips." + id).withColor(INK));
            if (done) {
                page.append("\n").append(text("wins", row.wins()).withColor(JADE))
                        .append("\n").append(text("best", row.best()).withColor(JADE))
                        .append("\n").append(text("last", row.last()).withColor(INK));
            } else {
                page.append("\n").append(text(row == null ? "unreadable" : "empty").withColor(row == null ? ROSE : INK));
            }
            page.append("\n").append(link(text("open"), INDEX, ROSE))
                    .append("  ").append(link(Component.translatable("preflight.absmod.tactics"), 3 + i, ROSE))
                    .append("  ").append(link(Component.translatable("preflight.absmod.check"), 15 + i, ROSE));
            pages.add(Filterable.passThrough(page));
        }
        index.append("\n").append(text("legend").withColor(INK))
                .append("\n").append(text("rules").withColor(INK))
                .append("\n").append(link(Component.translatable("guide.absmod.guardians.return"), 1, ROSE))
                .append("  ").append(link(Component.translatable("guide.absmod.review.open"), 24, ROSE));
    }
}
