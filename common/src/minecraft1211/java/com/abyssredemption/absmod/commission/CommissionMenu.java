package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.commission.Commission.Route;
import com.abyssredemption.absmod.commission.CommissionLedger.Result;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.FieldGuideItem;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The client can choose an offer and one of its rewards. All counts and transfers are server-owned. */
public final class CommissionMenu extends AbstractContainerMenu {
    public static final MenuType<CommissionMenu> TYPE = new MenuType<>(CommissionMenu::new, FeatureFlags.DEFAULT_FLAGS);
    private static final Route[] ROUTES = Route.values();
    private static final int PROGRESS = ROUTES.length * 3;
    private static final int ELIGIBLE = PROGRESS + 1;
    private static final int RECEIPT = ELIGIBLE + 1;
    private static final int STATUS = RECEIPT + 1;
    private static final int JOURNAL = STATUS + 1;
    private static final int PIN = JOURNAL + JourneyLog.PAGES.size();
    private final SimpleContainerData data = new SimpleContainerData(PIN + 1);
    private int snapshotTick;
    private final Inventory inventory;

    public static void open(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider((id, inventory, ignored) -> new CommissionMenu(id, inventory),
                Component.translatable("commission.absmod.title")));
        if (player.containerMenu instanceof CommissionMenu menu && menu.stillValid(player)) {
            CommissionLedger.open(player);
            menu.readJournal(player);
            menu.broadcastChanges();
        }
    }

    public CommissionMenu(int id, Inventory inventory) {
        super(TYPE, id);
        this.inventory = inventory;
        addDataSlots(data);
        for (int i = 0; i < inventory.items.size(); ++i) {
            addSlot(new Slot(inventory, i, -1000, -1000) {
                @Override public boolean isActive() { return false; }
                @Override public boolean mayPickup(Player player) { return false; }
                @Override public boolean mayPlace(ItemStack stack) { return false; }
            });
        }
        refresh();
    }

    @Override public boolean stillValid(Player player) {
        return inventory.player == player && player.isAlive() && !player.isSpectator()
                && player.getMainHandItem().getItem() instanceof FieldGuideItem && player.getOffhandItem().is(Items.PAPER);
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {}
    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    public int index(Route route) { return data.get(route.ordinal() * 3); }
    public int completed(Route route) { return data.get(route.ordinal() * 3 + 1); }
    public int seconds(Route route) { return data.get(route.ordinal() * 3 + 2); }
    public JourneyLog.Status stamp(int page, int row) {
        return JourneyLog.status(data.get(JOURNAL + page), row);
    }

    public boolean pinned(int page, int row) {
        return page >= 0 && page < JourneyLog.PAGES.size() && row >= 0 && row < JourneyLog.PAGES.get(page).size()
                && data.get(PIN) == page * 6 + row + 1;
    }

    public int pinAction(int page, int row) {
        return JourneyPins.action(page, row, pinned(page, row));
    }

    private void readJournal(ServerPlayer player) {
        for (int page = 0; page < JourneyLog.PAGES.size(); page++)
            data.set(JOURNAL + page, JourneyLog.snapshot(player, page));
        snapshotTick = player.tickCount;
    }

    public int progress() { return data.get(PROGRESS); }
    public int available(Commission.Bundle bundle) { return CommissionLedger.available(inventory, bundle); }
    public Commission offer(Route route) { return Commission.at(route, index(route)); }
    public Result result() { return Result.values()[data.get(STATUS)]; }
    public int receipt() { return data.get(RECEIPT) - 1; }
    public int action(Route route, boolean second) {
        return route.ordinal() * 16 + index(route) * 2 + (second ? 1 : 0);
    }

    public Result check(Route route) {
        if (data.get(ELIGIBLE) == 0) return Result.SURVIVAL;
        if (seconds(route) > 0) return Result.WAIT;
        var order = offer(route);
        if (route == Route.HUNT && progress() < order.target()) return Result.MISSING;
        for (var cost : order.supplies()) if (available(cost) < cost.amount()) return Result.MISSING;
        return Result.READY;
    }

    private void refresh() {
        if (!(inventory.player instanceof ServerPlayer player)) return;
        for (var route : ROUTES) {
            int offset = route.ordinal() * 3;
            int count = CommissionLedger.completed(player, route);
            data.set(offset, Commission.index(route, count));
            data.set(offset + 1, Math.min(9999, count));
            data.set(offset + 2, (CommissionLedger.remaining(player, route) + 19) / 20);
        }
        data.set(PROGRESS, Math.min(9999, CommissionLedger.progress(player)));
        data.set(ELIGIBLE, Expedition.eligible(player) ? 1 : 0);
        data.set(PIN, JourneyPins.index(player) + 1);
        if (player.tickCount - snapshotTick >= 20) readJournal(player);
    }

    @Override public void broadcastChanges() {
        refresh();
        super.broadcastChanges();
    }

    @Override public boolean clickMenuButton(Player user, int button) {
        if (!(user instanceof ServerPlayer player) || player.containerMenu != this
                || !stillValid(player) || !getCarried().isEmpty() || button < 0) return false;
        if (button >= ROUTES.length * 16) {
            if (!JourneyPins.change(player, button)) return false;
            readJournal(player);
            broadcastChanges();
            return true;
        }
        var route = ROUTES[button / 16];
        if (button / 2 % 8 != index(route)) return false;
        var result = CommissionLedger.exchange(player, route, index(route), (button & 1) != 0);
        data.set(RECEIPT, button + 1);
        data.set(STATUS, result.ordinal());
        if (result == Result.SUCCESS) readJournal(player);
        broadcastChanges();
        if (result != Result.SUCCESS) return false;
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, .62F, 1.25F);
        return true;
    }
}
