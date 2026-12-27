package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.network.PatrolJournalPayload;
import com.abyssredemption.absmod.network.PatrolJournalPayload.Realm;
import com.abyssredemption.absmod.survey.PatrolJournal;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;

/** Vanilla book pages built from a single snapshot. No item, screen-global cache or client acknowledgement. */
public final class PatrolJournalScreen {
    private static final int ROSE = 0x8b3354, INK = 0x50374e, JADE = 0x126449;
    private static final String[] REALMS = {"overworld", "nether", "end"};
    private static final String[] SIDES = {"north", "east", "south", "west"};
    private static final String[] ROLES = {"", "blade", "bow", "staff", "gun"};

    private PatrolJournalScreen() {}

    public static void open(Minecraft mc, PatrolJournalPayload packet) {
        var player = mc.player;
        if (player == null || player.isRemoved() || !player.isAlive() || player.isSleeping()
                || mc.level == null || mc.screen != null || mc.getOverlay() != null
                || player.containerMenu != player.inventoryMenu || player.getInventory().selected != packet.slot()
                || PatrolJournal.current(player) != packet.current()
                || !PatrolJournal.matches(player, InteractionHand.MAIN_HAND)) return;
        mc.setScreen(new BookViewScreen(new BookViewScreen.BookAccess(pages(packet))));
    }

    public static List<Component> pages(PatrolJournalPayload packet) {
        var realms = List.of(packet.overworld(), packet.nether(), packet.end());
        var index = book().append(text("title").withColor(ROSE)).append("\n").append(text("choose"));
        for (int i = 0; i < realms.size(); ++i) {
            var record = realms.get(i);
            var row = Component.literal(i == packet.current() ? "> " : "  ")
                    .append(text(REALMS[i])).append(" ").append(progress(record));
            index.append("\n\n").append(link(row, i + 2, record.count() == 3 ? JADE : ROSE));
        }
        index.append("\n\n").append(text(packet.current() == 3 ? "travel" : "current"))
                .append("\n").append(link(text("how"), 5, ROSE));
        return List.of(index, realm(0, realms.get(0)), realm(1, realms.get(1)), realm(2, realms.get(2)),
                notes("rules", "restart", 6), notes("restart", "rules", 5));
    }

    private static MutableComponent book() {
        return Component.empty().withColor(INK);
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("patrol_log.absmod." + key, args);
    }

    private static MutableComponent link(MutableComponent word, int number, int color) {
        return word.withStyle(style -> style.withColor(color).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, Integer.toString(number))));
    }

    private static Component progress(Realm record) {
        return switch (record.state()) {
            case PatrolJournalPayload.IDLE -> text("idle");
            case PatrolJournalPayload.UNAVAILABLE -> text("unavailable");
            default -> Component.literal(record.count() + "/3");
        };
    }

    private static Component realm(int index, Realm record) {
        var page = book().append(text(REALMS[index]).withColor(ROSE)).append(" ").append(progress(record));
        if (record.state() != PatrolJournalPayload.ACTIVE) {
            page.append("\n\n").append(text(record.state() == PatrolJournalPayload.IDLE ? "start" : "check"));
        } else {
            boolean full = record.count() == 3;
            page.append("\n").append(record.distance() < 0 ? text("away") : text("distance", record.distance()));
            var roles = record.directions();
            for (int i = 0; i < roles.size(); ++i) {
                int role = roles.get(i);
                var status = role == PatrolJournalPayload.EMPTY ? text(full ? "unused" : "open").withColor(ROSE)
                        : Component.translatable("patrol.absmod.role." + ROLES[role]).withColor(JADE);
                page.append("\n").append(Component.translatable("patrol.absmod.direction." + SIDES[i]))
                        .append("  ").append(status);
            }
            page.append("\n\n");
            if (full) {
                long classes = roles.stream().filter(role -> role != PatrolJournalPayload.EMPTY).distinct().count();
                page.append(text(classes == 1 ? "focus" : classes == 3 ? "relay" : "mixed").withColor(JADE))
                        .append("\n").append(text(record.distance() >= 0 && record.distance() <= 3 ? "report" : "return"));
            } else {
                page.append(text("remaining", 3 - record.count())).append("\n").append(text("range"));
            }
        }
        return page.append("\n\n").append(link(text("index"), 1, ROSE)).append("  ").append(link(text("how"), 5, ROSE));
    }

    private static Component notes(String topic, String other, int number) {
        return book().append(text(topic).withColor(ROSE)).append("\n").append(text(topic + ".body"))
                .append("\n\n").append(link(text("index"), 1, ROSE)).append("  ").append(link(text(other), number, ROSE));
    }
}
