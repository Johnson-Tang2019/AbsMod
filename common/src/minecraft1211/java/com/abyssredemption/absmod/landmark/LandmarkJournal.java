package com.abyssredemption.absmod.landmark;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.player.Player;

/** Visit and collection marks are independent, so trading does not fabricate a visit. */
public final class LandmarkJournal {
    private static final String KEY = "guide.absmod.landmarks.";
    private static final String ECHO = LandmarkEchoes.TEXT;

    private LandmarkJournal() {}

    private static MutableComponent link(String key, int page) {
        return Component.translatable(key).withStyle(style -> style.withColor(0x823253)
                .withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, Integer.toString(page))));
    }

    private static MutableComponent sign(Player player, String path) {
        if (LandmarkEchoes.done(player, path)) return Component.literal("+").withColor(0x126449);
        return Component.literal("-").withColor(0x574052);
    }

    private static Component mark(Player player, String path) {
        return sign(player, path).append(" ");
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
        int index = result.size() + 1;
        int count = LandmarkEchoes.count(player);
        contents.append("\n").append(link(ECHO + "title", index)).append(" " + count + "/6");
        var echoes = Component.translatable(ECHO + "index", count);
        result.add(Filterable.passThrough(echoes));
        for (var site : Landmark.values()) {
            echoes.append("\n").append(sign(player, site.guardian().advancement()))
                    .append(mark(player, "echoes/" + site.getSerializedName()))
                    .append(link(site.title(), result.size() + 1));
            result.add(echoPage(player, site, index));
        }
        String status = LandmarkEchoes.claimed(player) ? "claimed" : count == Landmark.values().length ? "pending" : "rules";
        echoes.append("\n").append(Component.translatable(ECHO + status)).append("\n")
                .append(link("guide.absmod.guardians.return", 1));
        return result;
    }

    private static Filterable<Component> echoPage(Player player, Landmark site, int index) {
        var kind = site.guardian();
        var name = site.getSerializedName();
        var path = "echoes/" + name;
        var text = Component.empty().append(Component.translatable(site.title()).withColor(0x823253)).append("\n")
                .append(mark(player, kind.advancement())).append(Component.translatable(ECHO + "win",
                        Component.translatable("entity.absmod." + kind.id()))).append("\n")
                .append(mark(player, path)).append(Component.translatable(ECHO + "use",
                        Component.translatable("item.absmod." + kind.trophy()))).append("\n");
        if (LandmarkEchoes.done(player, path)) {
            text.append(Component.translatable(ECHO + "clue." + name)).append("\n");
            var extra = LandmarkEchoes.hasKeepsake(player, site) ? Component.translatable(ECHO + "tip." + name)
                    : Component.translatable(ECHO + "carry", Component.translatable("item.absmod." + site.keepsake()));
            text.append(extra.withColor(0x564068));
        } else {
            text.append(Component.translatable(ECHO + "how"));
        }
        text.append("\n").append(link(ECHO + "title", index)).append("  ").append(command("seek", name));
        return Filterable.passThrough(text);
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
