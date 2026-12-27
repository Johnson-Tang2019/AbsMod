package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.TechniqueJournal;
import com.abyssredemption.absmod.network.TechniqueJournalPayload;
import com.abyssredemption.absmod.network.TechniqueJournalPayload.Entry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;

/** Vanilla book navigation over one immutable snapshot, rendered in the reader's own language. */
public final class TechniqueJournalScreen {
    private static final int ROSE = 0x8B3354, INK = 0x50374E, JADE = 0x126449;
    private static final int RELAY = 6, MARKS = 7, RULES = 8;
    private static final String[] ROLES = {"blade", "bow", "staff", "gun"};
    private static final String[] GOALS = {"start", "repeat", "blade", "bow", "staff", "relay"};
    private static final int[] GOAL_LINKS = {RULES, RULES, 2, 3, 4, RELAY};

    private TechniqueJournalScreen() {}

    public static void open(Minecraft mc, TechniqueJournalPayload packet) {
        var player = mc.player;
        if (player == null || player.isRemoved() || !player.isAlive() || player.isSleeping() || player.isSpectator()
                || mc.level == null || !mc.level.dimension().location().equals(packet.dimension())
                || mc.screen != null || mc.getOverlay() != null || player.containerMenu != player.inventoryMenu
                || player.getInventory().selected != packet.slot()
                || !TechniqueJournal.matches(player, InteractionHand.MAIN_HAND)) return;
        mc.setScreen(new BookViewScreen(new BookViewScreen.BookAccess(pages(packet))));
    }

    public static List<Component> pages(TechniqueJournalPayload packet) {
        var entries = packet.entries();
        List<Component> pages = new ArrayList<>(8);
        pages.add(index(packet, entries));
        for (int i = 0; i < entries.size(); i++) pages.add(result(packet, i, entries.get(i)));
        pages.add(relay(packet));
        pages.add(marks(packet));
        pages.add(page(text("rules")).append("\n").append(text("help")).append("\n\n").append(footer(RULES)));
        return List.copyOf(pages);
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("technique_book.absmod." + key, args);
    }

    private static MutableComponent page(MutableComponent title) {
        return Component.empty().withColor(INK).append(title.withColor(ROSE));
    }

    private static MutableComponent link(MutableComponent label, int page, int color) {
        return label.withStyle(s -> s.withColor(color).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, Integer.toString(page))));
    }

    private static Component footer(int here) {
        var line = link(text("index"), 1, ROSE);
        // Keep click styles on siblings so the spaces do not change pages.
        var links = Component.empty().append(line);
        if (here != RELAY) links.append("  ").append(link(text("relay"), RELAY, ROSE));
        if (here != MARKS) links.append("  ").append(link(text("marks"), MARKS, ROSE));
        else links.append("  ").append(link(text("rules"), RULES, ROSE));
        return links;
    }

    private static MutableComponent name(int role) {
        return Component.translatable("feedback.absmod.role." + ROLES[role]);
    }

    private static boolean counted(int mask, int index) {
        return (mask & (1 << index)) != 0;
    }

    private static MutableComponent measure(int role, int value) {
        return text(role == 0 || role == 3 ? "ticks" : "blocks", value);
    }

    private static Component index(TechniqueJournalPayload packet, List<Entry> entries) {
        var p = page(text("title")).append("\n").append(text(packet.available() ? "pick" : "protected")).append("\n");
        for (int i = 0; i < entries.size(); ++i) {
            var score = entries.get(i);
            var row = name(i).append("  ");
            if (!packet.available()) row.append(text("unknown"));
            else if (score.count() > 0) {
                row.append(text("count", score.count()));
                // Never clip a count or misrepresent a long distance. Details always show both in full.
                if (score.count() <= 999 && score.best() <= 9999) row.append(" / ").append(measure(i, score.best()));
            } else if (i == 3 && !packet.gunAvailable()) row.append(text("optional"));
            else row.append(text(counted(packet.passedMask(), i) ? "passed" : "try"));
            p.append("\n").append(link(row, i + 2, score.count() > 0 ? JADE : ROSE));
        }
        var state = text("relay").append("  ");
        if (packet.available()) state.append(Integer.bitCount(packet.activeMask()) + "/3  ").append(time(packet));
        else state.append(text("unknown"));
        return p.append("\n\n").append(link(state, RELAY, ROSE))
                .append("\n").append(link(text("personal"), MARKS, ROSE))
                .append("\n").append(link(text("rules_link"), RULES, ROSE));
    }

    private static Component time(TechniqueJournalPayload packet) {
        if (packet.activeMask() == 0) return text("idle");
        if (packet.remainingTicks() == 0) return text("last_tick");
        int seconds = (packet.remainingTicks() + 19) / 20;
        return Component.literal(seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60);
    }

    private static Component result(TechniqueJournalPayload packet, int role, Entry score) {
        var p = page(Component.translatable("patrol.absmod.role." + ROLES[role]));
        if (!packet.available()) p.append("\n").append(text("protected"));
        else if (score.count() == 0)
            p.append("\n").append(text(counted(packet.passedMask(), role) ? "retake" : "empty"));
        else {
            p.append("\n").append(text("runs", score.count()));
            p.append("\n").append(text("last", measure(role, score.last())));
            p.append("\n").append(text("best", measure(role, score.best())).withColor(JADE));
            p.append("\n").append(text("previous." + score.lastTrend()));
            if (score.bestTrend() == TechniqueJournalPayload.BETTER)
                p.append("\n").append(text("record").withColor(JADE));
            else if (score.bestTrend() == TechniqueJournalPayload.SAME)
                p.append("\n").append(text("equal").withColor(JADE));
        }
        p.append("\n\n").append(text("how." + ROLES[role]));
        if (role == 3) p.append("\n").append(text(packet.gunAvailable() ? "extra" : "needs_gun").withColor(ROSE));
        else p.append("\n").append(link(text("goal." + ROLES[role]), MARKS,
                counted(packet.earnedMask(), role + 2) ? JADE : ROSE));
        return p.append("\n").append(footer(0));
    }

    private static Component relay(TechniqueJournalPayload packet) {
        var p = page(text("relay"));
        if (!packet.available()) p.append("\n").append(text("protected"));
        else {
            p.append("  " + Integer.bitCount(packet.activeMask()) + "/3");
            p.append("\n").append(text("opened", time(packet)));
            for (int i = 0; i < ROLES.length; ++i) {
                boolean done = counted(packet.activeMask(), i);
                var row = name(i).append("  ").append(text(done ? "lit" : i == 3 && !packet.gunAvailable()
                        ? "optional" : "next"));
                p.append("\n").append(link(row, i + 2, done ? JADE : ROSE));
            }
        }
        return p.append("\n\n").append(text("relay_help")).append("\n").append(footer(RELAY));
    }

    private static Component marks(TechniqueJournalPayload packet) {
        var p = page(text("personal")).append("\n").append(text("legend")).append("\n");
        for (int i = 0; i < GOALS.length; ++i) {
            boolean earned = counted(packet.earnedMask(), i);
            String prefix = earned ? "+ " : counted(packet.knownMask(), i) ? "- " : "? ";
            p.append("\n").append(link(Component.literal(prefix).append(text("goal." + GOALS[i])),
                    GOAL_LINKS[i], earned ? JADE : ROSE));
        }
        return p.append("\n\n").append(footer(MARKS));
    }
}
