package com.abyssredemption.absmod.landmark;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.player.Player;

/** Visit and collection marks are independent, so trading does not fabricate a visit. */
public final class LandmarkJournal {
    private static final String KEY = "guide.absmod.landmarks.";

    private LandmarkJournal() {}

    private static MutableComponent link(String key, int page) {
        return Component.translatable(key).withStyle(style -> style.withColor(0x823253)
                .withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, Integer.toString(page))));
    }

    private static Component mark(Player player, String path) {
        if (player instanceof ServerPlayer server) {
            var entry = server.server.getAdvancements().get(
                    ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + path));
            if (entry != null && server.getAdvancements().getOrStartProgress(entry).isDone())
                return Component.literal("+ ").withColor(0x126449);
        }
        return Component.literal("- ").withColor(0x574052);
    }

    public static List<Filterable<Component>> pages(Player player) {
        var result = new ArrayList<Filterable<Component>>();
        var contents = Component.translatable(KEY + "index");
        result.add(Filterable.passThrough(contents));
        for (var site : Landmark.values()) {
            var name = site.getSerializedName();
            contents.append("\n").append(mark(player, "visit_" + name)).append(mark(player, "collect_" + name))
                    .append(link(site.title(), result.size() + 1));
            result.add(page(name));
        }
        contents.append("\n").append(link(KEY + "help", result.size() + 1));
        contents.append("  ").append(command("stop", "stop"));
        result.add(page("rules"));
        return result;
    }

    private static Filterable<Component> page(String key) {
        var body = Component.translatable(KEY + key).append("\n");
        if (!key.equals("rules")) body.append(command("seek", key)).append("  ");
        return Filterable.passThrough(body.append(link("guide.absmod.guardians.return", 1)));
    }

    private static MutableComponent command(String title, String action) {
        return Component.translatable(KEY + title).withStyle(style -> style.withColor(0x126449)
                .withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,
                        "/absmod-trail " + action)));
    }
}
