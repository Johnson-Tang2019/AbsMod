package com.abyssredemption.absmod.expedition;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** The server snapshots external progress and supplies. The snapshot is advisory even on a default modpack. */
final class ExpeditionChecklist {
    static final int INDEX = 12;
    private static final String GUIDE = "guide.absmod.expeditions.";
    private static final ResourceKey<Level> TWILIGHT = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.parse("twilightforest:twilight_forest"));
    private static final int ROSE = 0x8b3354;
    private static final int INK = 0x50374e;
    private static final int JADE = 0x126449;

    private ExpeditionChecklist() {}

    static int page(Expedition entry) {
        return INDEX + entry.ordinal() + 1;
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("preflight.absmod." + key, args);
    }

    private static MutableComponent link(MutableComponent text, int page) {
        return text.withStyle(style -> style.withColor(ROSE)
                .withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, Integer.toString(page))));
    }

    private enum Mark {
        DONE, OPEN, UNKNOWN;

        static Mark read(ServerPlayer owner, ResourceLocation key) {
            var criterion = owner.server.getAdvancements().get(key);
            if (criterion == null) return UNKNOWN;
            return owner.getAdvancements().getOrStartProgress(criterion).isDone() ? DONE : OPEN;
        }
    }

    static void append(ServerPlayer owner, List<Filterable<Component>> pages) {
        var index = text("expeditions").withColor(INK);
        var rows = Component.empty();
        pages.add(Filterable.passThrough(index));
        Expedition next = null;
        for (var entry : Expedition.values()) {
            var personal = Mark.read(owner, entry.advancement());
            var name = Component.translatable(GUIDE + entry.target().getPath() + ".name");
            boolean present = entry.available();
            if (next == null && present && personal == Mark.OPEN) next = entry;
            String prefix = !present ? "× " : personal == Mark.DONE ? "+ " : personal == Mark.OPEN ? "- " : "? ";
            var line = link(Component.literal(prefix).append(name), page(entry));
            rows.append("\n").append(line.withColor(!present ? INK : personal == Mark.DONE ? JADE : ROSE));
            var detail = Component.empty().append(name).withColor(INK).append("\n").append(text(switch (personal) {
                case DONE -> "kill";
                case OPEN -> "open_kill";
                case UNKNOWN -> "no_record";
            }));
            if (present) {
                if (!Expedition.eligible(owner)) detail.append("\n").append(text("expedition_mode"));
                appendRoute(owner, entry, detail);
            } else {
                detail.append("\n").append(Component.translatable(GUIDE + "absent"));
            }
            detail.append("\n").append(link(text("tactics"), entry.ordinal() + 2))
                    .append("  ").append(link(text("list"), INDEX));
            pages.add(Filterable.passThrough(detail));
        }
        index.append("\n").append(next == null ? text("none_available")
                : link(text("next", next.ordinal() + 1), page(next)));
        index.append(rows).append("\n").append(link(Component.translatable("guide.absmod.guardians.return"), 1));
    }

    private static void appendRoute(ServerPlayer player, Expedition entry, MutableComponent page) {
        switch (entry) {
            case NAGA, LICH, MINOSHROOM, HYDRA -> twilight(player, entry, page);
            case NETHERITE_MONSTROSITY, IGNIS, THE_LEVIATHAN, ENDER_GUARDIAN -> cataclysm(player, entry, page);
            case WILDEN_BOSS -> {
                for (String id : List.of("ritual_brazier", "ritual_wilden_summon", "wilden_spike", "wilden_horn", "wilden_wing")) {
                    supply(player, page, "ars_nouveau:" + id, 1);
                }
                page.append("\n").append(text("ritual_wilden"));
            }
            case POSSESSED_WARDEN -> {
                supply(player, page, "occultism:book_of_binding_bound_afrit", 1);
                supply(player, page, "minecraft:sculk", 6);
                page.append("\n").append(text("ritual_warden"));
            }
        }
    }

    private static void destination(ServerPlayer player, MutableComponent page, ResourceKey<Level> dimension, String name) {
        page.append("\n").append(text(player.level().dimension() == dimension ? "here" : "travel",
                Component.translatable(name)));
    }

    private static Mark nativeMark(ServerPlayer player, MutableComponent page, String id, String label) {
        var mark = Mark.read(player, ResourceLocation.parse(id));
        page.append("\n").append(text(switch (mark) {
            case DONE -> "native_done";
            case OPEN -> "native_open";
            case UNKNOWN -> "native_unknown";
        }, text("native." + label)).withColor(mark == Mark.DONE ? JADE : INK));
        return mark;
    }

    private static void twilight(ServerPlayer player, Expedition entry, MutableComponent page) {
        destination(player, page, TWILIGHT, GUIDE + "twilightforest");
        String prior = switch (entry) {
            case LICH -> "naga";
            case MINOSHROOM -> "lich";
            case HYDRA -> "labyrinth";
            default -> null;
        };
        String outcome = entry == Expedition.MINOSHROOM ? "labyrinth" : entry.target().getPath();
        var gate = prior == null ? Mark.DONE : nativeMark(player, page, "twilightforest:progress_" + prior, prior);
        var result = nativeMark(player, page, "twilightforest:progress_" + outcome, outcome);
        supply(player, page, "twilightforest:filled_magic_map", 1);
        if ((entry == Expedition.HYDRA && gate == Mark.OPEN)
                || (entry == Expedition.MINOSHROOM && result == Mark.OPEN)) {
            supply(player, page, "twilightforest:meef_stroganoff", 1);
        }
        // A Twilight unlock may come from a trophy or food. Neither proves a personal lethal hit.
        String tip = gate == Mark.UNKNOWN || result == Mark.UNKNOWN ? "native_missing"
                : gate == Mark.OPEN ? "resolve." + prior
                : result == Mark.OPEN ? "resolve." + outcome : "personal_rule";
        page.append("\n").append(text(tip));
    }

    private static void cataclysm(ServerPlayer player, Expedition entry, MutableComponent page) {
        String boss;
        String eye;
        switch (entry) {
            case NETHERITE_MONSTROSITY -> { boss = "monstrosity"; eye = "monstrous_eye"; }
            case IGNIS -> { boss = "ignis"; eye = "flame_eye"; }
            case THE_LEVIATHAN -> { boss = "leviathan"; eye = "abyss_eye"; }
            case ENDER_GUARDIAN -> { boss = "ender_guardian"; eye = "void_eye"; }
            default -> throw new IllegalArgumentException(entry.name());
        }
        if (entry == Expedition.THE_LEVIATHAN) destination(player, page, Level.OVERWORLD, "guardian.absmod.overworld");
        else if (entry == Expedition.ENDER_GUARDIAN) destination(player, page, Level.END, "guardian.absmod.end");
        else destination(player, page, Level.NETHER, "guardian.absmod.nether");
        nativeMark(player, page, "cataclysm:kill_" + boss, "cataclysm");
        supply(player, page, "cataclysm:" + eye, 1);
        if (entry == Expedition.IGNIS) supply(player, page, "cataclysm:burning_ashes", 1);
        if (entry == Expedition.THE_LEVIATHAN) supply(player, page, "cataclysm:abyssal_sacrifice", 1);
        page.append("\n").append(text("tip." + boss));
    }

    private static int count(ServerPlayer player, Item item) {
        var hand = player.getOffhandItem();
        int total = hand.is(item) ? hand.getCount() : 0;
        for (var stack : player.getInventory().items) {
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private static void supply(ServerPlayer player, MutableComponent page, String key, int required) {
        var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(key)).orElse(null);
        if (item == null) {
            page.append("\n").append(text("unknown_item"));
            return;
        }
        var itemName = item.getDescription();
        Component description = required == 1 ? itemName : text("quantity", itemName, required);
        boolean packed = count(player, item) >= required;
        page.append("\n").append(text(packed ? "have" : "need", description).withColor(packed ? JADE : ROSE));
    }
}
