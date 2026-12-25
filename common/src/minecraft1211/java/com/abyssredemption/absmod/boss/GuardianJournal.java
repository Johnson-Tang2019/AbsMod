package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Uses individual vanilla advancements, never team progress or possession of a tradable prize. */
public final class GuardianJournal {
    private static final String FINALE = "nine_guardians";
    private static final String GUIDE = "guide.absmod.guardians.";
    private static final int ROSE = 0x8b3354;
    private static final int INK = 0x50374e;
    private static final int JADE = 0x126449;

    private GuardianJournal() {}

    private static boolean has(ServerPlayer player, String path) {
        var key = ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + path);
        var goal = player.server.getAdvancements().get(key);
        return goal != null && player.getAdvancements().getOrStartProgress(goal).isDone();
    }

    public static boolean complete(ServerPlayer player) {
        return has(player, FINALE);
    }

    public static void onVictory(ServerPlayer player, GuardianKind kind) {
        BladeAdvancements.award(player, kind.advancement());
        if (complete(player)) return;
        for (var other : GuardianKind.values()) {
            if (!has(player, other.advancement())) return;
        }
        BladeAdvancements.award(player, FINALE);
    }

    public static Component challenge(int tier) {
        var kind = GuardianKind.values()[tier - 1];
        String dimension = kind.dimension() == Level.OVERWORLD ? "overworld"
                : kind.dimension() == Level.NETHER ? "nether" : "end";
        return Component.translatable("guardian.absmod.challenge", kind.rankLabel(),
                Component.translatable("entity.absmod." + kind.id()), Component.translatable("guardian.absmod." + dimension))
                .withStyle(net.minecraft.ChatFormatting.AQUA);
    }

    private static MutableComponent link(MutableComponent text, int page, int color) {
        return text.withStyle(style -> style.withColor(color)
                .withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, Integer.toString(page))));
    }

    private static Filterable<Component> chapter(String id) {
        return Filterable.passThrough(Component.translatable(GUIDE + id)
                .append("\n").append(link(Component.translatable(GUIDE + "return"), 1, ROSE)));
    }

    public static List<Filterable<Component>> pages(Player player) {
        var pages = new ArrayList<Filterable<Component>>();
        var index = Component.translatable(GUIDE + "index").withStyle(style -> style.withColor(ROSE));
        for (var kind : GuardianKind.values()) {
            boolean done = player instanceof ServerPlayer server && has(server, kind.advancement());
            var line = Component.literal((done ? "+ " : "- ") + kind.rankLabel() + " ")
                    .append(Component.translatable("entity.absmod." + kind.id()));
            index.append("\n").append(link(line, kind.tier() + 2, done ? JADE : INK));
        }
        index.append("\n").append(link(Component.translatable(GUIDE + "summon_link"), 2, ROSE))
                .append("  ").append(link(Component.translatable(GUIDE + "party_link"), 12, ROSE))
                .append("  ").append(link(Component.translatable(GUIDE + "crests_link"), 13, ROSE));
        pages.add(Filterable.passThrough(index));
        pages.add(chapter("ritual"));
        for (var kind : GuardianKind.values()) pages.add(chapter(kind.id()));
        pages.add(chapter("party"));
        pages.add(chapter("crests"));
        return pages;
    }
}
