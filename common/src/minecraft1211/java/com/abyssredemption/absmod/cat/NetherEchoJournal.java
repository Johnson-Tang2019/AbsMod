package com.abyssredemption.absmod.cat;

import com.abyssredemption.absmod.boss.NetherEchoes;
import com.abyssredemption.absmod.cat.CatJournalMenu.Control;
import com.abyssredemption.absmod.cat.CatJournalMenu.Row;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** The server retains the original hands, round and confirmation. The client sends only a button ID. */
public final class NetherEchoJournal {
    private static final List<String> PAGES = List.of("overview", "lion", "scorpion", "phoenix", "supplies", "preview");
    private static final int READY = 0x27654D;
    private static final int MISSING = 0x803454;

    private NetherEchoJournal() {}

    public static boolean matches(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown()
                && player.getMainHandItem().getItem() instanceof FieldGuideItem
                && BuiltInRegistries.ITEM.getKey(player.getOffhandItem().getItem()).equals(Petalweaver.id("rose_gold_ingot"));
    }

    private static Component label(String key, Object... arguments) {
        return Component.translatable("nether_echo.absmod." + key, arguments);
    }

    public static void open(ServerPlayer owner) {
        if (!matches(owner, InteractionHand.MAIN_HAND) || owner.isSpectator()) return;
        new Visit(owner, owner.getInventory().selected, owner.getMainHandItem(), owner.getOffhandItem()).show(0);
    }

    private record Visit(ServerPlayer owner, int slot, ItemStack book, ItemStack ingot) {
        private boolean valid() {
            if (owner.server.isSameThread() && owner.isAlive() && !owner.isSpectator() && !owner.isRemoved()
                    && owner.server.getPlayerList().getPlayer(owner.getUUID()) == owner
                    && owner.getInventory().selected == slot && owner.getMainHandItem() == book
                    && owner.getOffhandItem() == ingot && matches(owner, InteractionHand.MAIN_HAND)) return true;
            owner.closeContainer();
            return false;
        }

        private void confirm(int rounds) {
            if (!valid()) return;
            var result = NetherEchoes.exchange(owner, rounds);
            if (result != NetherEchoes.Outcome.SUCCESS) {
                owner.displayClientMessage(status(result), false);
                show(5);
                return;
            }
            owner.closeContainer();
            owner.inventoryMenu.broadcastChanges();
            BladeAdvancements.award(owner, "nether_echoes/exchange");
            if (rounds > 0) BladeAdvancements.award(owner, "nether_echoes/repeat");
            owner.displayClientMessage(label("received", rounds + 1), false);
        }

        private void show(int page) {
            if (!valid()) return;
            var record = NetherEchoes.snapshot(owner);
            var state = NetherEchoes.preview(owner, record.rounds());
            boolean allowed = state == NetherEchoes.Outcome.SUCCESS;
            var heading = label("title", label("tab." + PAGES.get(page)));
            var summary = record.valid() ? label("summary", Integer.bitCount(record.mask()), record.rounds())
                    : label("invalid");
            var rows = new ArrayList<Row>();
            for (int i = 0; i < CatJournalMenu.PAGE_SIZE; i++) {
                if (page == 0 && i < 3) {
                    boolean found = (record.mask() & (1 << i)) != 0;
                    String key = record.valid() ? found ? "earned" : "open" : "unknown";
                    rows.add(new Row(label("guardian." + i), label(key).copy().withColor(found ? READY : MISSING), null));
                } else if ((page == 0 || page == 5) && i == 4) {
                    rows.add(new Row(label("condition"), status(state).copy().withColor(allowed ? READY : MISSING), null));
                } else {
                    String key = PAGES.get(page) + "." + i;
                    rows.add(new Row(label(key), label(key + ".detail"), null));
                }
            }
            var controls = new ArrayList<Control>();
            for (int i = 1; i <= 4; i++) {
                int target = i;
                controls.add(new Control(label("tab." + PAGES.get(i)), i == page ? null : () -> show(target)));
            }
            if (page == 5) controls.add(new Control(label("confirm"), allowed ? () -> confirm(record.rounds()) : null));
            else controls.add(new Control(label("tab.preview"), () -> show(5)));
            controls.add(new Control(label(page == 0 ? "refresh" : "tab.overview"), () -> show(0)));
            CatJournalMenu.show(owner, heading, summary, rows, controls);
        }

        private static Component status(NetherEchoes.Outcome result) {
            return label("status." + result.name().toLowerCase(Locale.ROOT));
        }
    }
}
