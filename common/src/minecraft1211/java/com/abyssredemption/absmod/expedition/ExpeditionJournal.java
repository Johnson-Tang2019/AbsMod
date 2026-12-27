package com.abyssredemption.absmod.expedition;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.player.Player;

/** Map and book provide a per-player checklist without loading any optional mod classes. */
public final class ExpeditionJournal {
    private static final String KEY = "guide.absmod.expeditions.";

    private ExpeditionJournal() {}

    private static MutableComponent link(String key, int page) {
        return Component.translatable(key).withStyle(style -> style.withColor(0x803158)
                .withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, Integer.toString(page))));
    }

    public static List<Filterable<Component>> pages(Player player) {
        var pages = new ArrayList<Filterable<Component>>();
        var index = Component.translatable(KEY + "index");
        pages.add(Filterable.passThrough(index));
        for (var entry : Expedition.values()) {
            boolean recorded = player instanceof ServerPlayer server && entry.completed(server);
            boolean enabled = entry.available();
            String state = recorded ? "+ " : enabled ? "- " : "× ";
            String name = KEY + entry.target().getPath();
            index.append("\n").append(Component.literal(state).withColor(recorded ? 0x126449 : 0x675160))
                    .append(link(name + ".name", pages.size() + 1));
            var details = Component.translatable(name + ".name").append(" · " + entry.suggestedTier())
                    .append("\n").append(Component.translatable(KEY + entry.target().getNamespace()))
                    .append("\n").append(Component.translatable(name + ".route"))
                    .append("\n").append(Component.translatable(KEY + (enabled ? "finish" : "absent")))
                    .append("\n").append(link("guide.absmod.guardians.return", 1));
            if (player instanceof ServerPlayer) {
                details.append("  ").append(link("preflight.absmod.check", ExpeditionChecklist.page(entry)));
            }
            pages.add(Filterable.passThrough(details));
        }
        if (player instanceof ServerPlayer server) {
            index.append("\n").append(link("preflight.absmod.open", ExpeditionChecklist.INDEX));
            ExpeditionChecklist.append(server, pages);
        }
        return pages;
    }
}
