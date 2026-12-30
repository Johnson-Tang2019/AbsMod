package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Uses individual vanilla advancements, never team progress or possession of a tradable prize. */
public final class GuardianJournal {
    private static final String FINALE = "nine_guardians";
    private static final String GUIDE = "guide.absmod.guardians.";
    private static final int ROSE = 0x8b3354;
    private static final int INK = 0x50374e;
    private static final int JADE = 0x126449;
    private static final int CHECKLIST = 14;
    private static final int REVIEW = 24;
    private static final int ROLES = 33;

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

    private static MutableComponent label(String key, Object... args) {
        return Component.translatable("preflight.absmod." + key, args);
    }

    private static Filterable<Component> chapter(String id, int checkPage) {
        var text = Component.translatable(GUIDE + id)
                .append("\n").append(link(Component.translatable(GUIDE + "return"), 1, ROSE));
        if (checkPage > 0) text.append("  ").append(link(label("check"), checkPage, ROSE));
        return Filterable.passThrough(text);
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
        if (player instanceof ServerPlayer) index.append("\n").append(link(label("open"), CHECKLIST, ROSE))
                .append("  ").append(link(review("open"), REVIEW, ROSE))
                .append("\n").append(link(Component.translatable("guide.absmod.duel.open"), DuelJournal.INDEX, ROSE));
        pages.add(Filterable.passThrough(index));
        pages.add(chapter("ritual", 0));
        for (var kind : GuardianKind.values()) {
            pages.add(chapter(kind.id(), player instanceof ServerPlayer ? CHECKLIST + kind.tier() : 0));
        }
        pages.add(chapter("party", 0));
        pages.add(chapter("crests", 0));
        if (player instanceof ServerPlayer server) {
            addChecklist(server, pages);
            addReviews(server, pages);
            addRoles(server, pages);
            DuelJournal.append(server, pages);
        }
        return pages;
    }

    private static boolean carries(ServerPlayer player, Predicate<ItemStack> matches) {
        return matches.test(player.getOffhandItem()) || player.getInventory().items.stream().anyMatch(matches);
    }

    private static MutableComponent supply(boolean present, Component item) {
        return label(present ? "have" : "need", item).withColor(present ? JADE : ROSE);
    }

    // All values are captured when the book is opened. A checklist never summons, grants or claims anything.
    private static void addChecklist(ServerPlayer owner, List<Filterable<Component>> pages) {
        var index = label("guardians").withColor(INK);
        var rows = Component.empty();
        pages.add(Filterable.passThrough(index));
        boolean inRealm = false;
        GuardianKind next = null;
        boolean crystal = carries(owner, MoonveilRitual::isCrystal);
        boolean free = owner.getInventory().getFreeSlot() >= 0;
        for (var kind : GuardianKind.values()) {
            var key = ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + kind.advancement());
            var goal = owner.server.getAdvancements().get(key);
            boolean won = goal != null && owner.getAdvancements().getOrStartProgress(goal).isDone();
            boolean here = owner.level().dimension() == kind.dimension();
            if (here) {
                inRealm = true;
                if (next == null && !won && goal != null) next = kind;
            }
            int pending = GuardianRewards.pending(owner, kind);
            var name = Component.translatable("entity.absmod." + kind.id());
            var row = Component.literal(goal == null ? "? " : won ? "+ " : "- ").append(name);
            if (pending > 0) row.append(" *");
            rows.append("\n").append(link(row, CHECKLIST + kind.tier(), won ? JADE : INK));
            var dimension = Component.translatable("guardian.absmod." + (kind.dimension() == Level.OVERWORLD
                    ? "overworld" : kind.dimension() == Level.NETHER ? "nether" : "end"));
            var page = Component.literal(kind.rankLabel() + " ").append(name).withColor(INK)
                    .append("\n").append(label(goal == null ? "no_record" : won ? "won" : "open_win"))
                    .append("\n").append(label(here ? "here" : "travel", dimension))
                    .append("\n").append(label(!MoonveilRitual.survival(owner) ? "survival"
                            : owner.level().getDifficulty() == Difficulty.PEACEFUL ? "peaceful" : "mode_ok"));
            if (kind.isHart()) {
                boolean night = MoonveilRitual.hartNight(owner.server.overworld().getDayTime());
                page.append("\n").append(label(night ? "night" : "wait"));
            }
            var offering = kind.offering();
            page.append("\n").append(label("altar", kind.altar().getName()))
                    .append("\n").append(supply(crystal, Component.translatable("item.absmod.cherry_crystal")))
                    .append("\n").append(supply(carries(owner, stack -> stack.is(offering)), offering.getDescription()))
                    .append("\n").append(label(free ? "space" : "full"));
            if (pending > 0) page.append("\n").append(label("waiting", pending > 99 ? "99+" : Integer.toString(pending)));
            page.append("\n").append(link(label("ritual"), 2, ROSE))
                    .append("  ").append(link(label("tactics"), kind.tier() + 2, ROSE))
                    .append("  ").append(link(label("list"), CHECKLIST, ROSE));
            pages.add(Filterable.passThrough(page));
        }
        index.append("\n").append(next == null ? label(inRealm ? "none_here" : "away")
                : link(label("local", next.rankLabel()), CHECKLIST + next.tier(), ROSE));
        index.append(rows).append("\n").append(label("star"))
                .append("\n").append(link(Component.translatable(GUIDE + "return"), 1, ROSE))
                .append("  ").append(link(review("open"), REVIEW, ROSE));
    }

    private static MutableComponent review(String key, Object... args) {
        return Component.translatable("guide.absmod.review." + key, args);
    }

    private static MutableComponent roles(String key, Object... args) {
        return Component.translatable("guide.absmod.roles." + key, args);
    }

    private static void addRoles(ServerPlayer owner, List<Filterable<Component>> pages) {
        for (var kind : GuardianKind.values()) {
            var page = Component.literal(kind.rankLabel() + " ")
                    .append(Component.translatable("entity.absmod." + kind.id())).withColor(INK)
                    .append("\n").append(roles("title").withColor(ROSE));
            var damage = GuardianRoleReviews.snapshot(owner, kind);
            if (damage == null) {
                boolean won = GuardianReviews.snapshot(owner, kind).wins() > 0;
                page.append("\n").append(roles(won ? "old" : "empty"))
                        .append("\n").append(roles("start"));
            } else {
                page.append("\n").append(roles("total", String.format(java.util.Locale.ROOT, "%.1f", damage.total())));
                for (var source : GuardianDamage.Source.values()) {
                    var key = source.name().toLowerCase(java.util.Locale.ROOT);
                    page.append("\n").append(roles(key, damage.points(source), damage.share(source))
                            .withColor(damage.amount(source) > 0 ? JADE : INK));
                }
                page.append("\n").append(roles("note"));
            }
            page.append("\n").append(link(roles("back"), REVIEW + kind.tier(), ROSE))
                    .append("  ").append(link(review("back"), REVIEW, ROSE));
            pages.add(Filterable.passThrough(page));
        }
    }

    private static void addReviews(ServerPlayer owner, List<Filterable<Component>> pages) {
        var index = review("title").withColor(ROSE);
        pages.add(Filterable.passThrough(index));
        int completed = 0;
        for (var kind : GuardianKind.values()) {
            var record = GuardianReviews.snapshot(owner, kind);
            boolean won = record.wins() > 0;
            if (won) completed++;
            var name = Component.translatable("entity.absmod." + kind.id());
            var entry = Component.literal(record.clean() > 0 ? "* " : won ? "+ " : "- ").append(name);
            index.append("\n").append(link(entry, REVIEW + kind.tier(), won ? JADE : INK));
            var page = Component.literal(kind.rankLabel() + " ").append(name).withColor(INK);
            if (!won) {
                page.append("\n").append(review("empty")).append("\n").append(review("rules"));
            } else {
                page.append("\n").append(review("wins", record.wins(), record.clean()).withColor(JADE))
                        .append("\n").append(review("best", GuardianReviews.seconds(record.best())))
                        .append("\n").append(review("last", GuardianReviews.seconds(record.last())))
                        .append("\n").append(review("hits", record.hits(), record.losses()))
                        .append("\n").append(review(record.losses() == 0 ? "steady" : "evade").withColor(JADE));
            }
            page.append("\n").append(review("tip." + kind.id()))
                    .append("\n").append(link(roles("open"), ROLES + kind.tier(), ROSE))
                    .append("\n").append(link(review("back"), REVIEW, ROSE))
                    .append("  ").append(link(label("tactics"), kind.tier() + 2, ROSE))
                    .append("  ").append(link(label("check"), CHECKLIST + kind.tier(), ROSE));
            pages.add(Filterable.passThrough(page));
        }
        index.append("\n").append(review("count", completed).withColor(JADE))
                .append("\n").append(review("star").withColor(INK))
                .append("\n").append(link(Component.translatable(GUIDE + "return"), 1, ROSE))
                .append("  ").append(link(label("open"), CHECKLIST, ROSE));
    }
}
