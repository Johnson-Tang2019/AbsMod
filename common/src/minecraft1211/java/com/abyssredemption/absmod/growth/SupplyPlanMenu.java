package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.item.FieldGuideItem;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A private read-only view. Opening it never edits the handbook or takes custody of materials. */
public final class SupplyPlanMenu extends AbstractContainerMenu {
    public static final MenuType<SupplyPlanMenu> TYPE = new MenuType<>(SupplyPlanMenu::new, FeatureFlags.DEFAULT_FLAGS);
    private static final int CLEAR = 1 << 12;
    private final Inventory inventory;
    private final DataSlot selection = addDataSlot(DataSlot.standalone());
    private SupplyPlan.Snapshot cached;
    private int cachedTick, cachedCode, cachedInventory;

    private static boolean held(Player player) {
        return player.getMainHandItem().getItem() instanceof FieldGuideItem
                && player.getOffhandItem().is(Items.AMETHYST_SHARD);
    }

    public static boolean matches(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown() && held(player);
    }

    public static void open(ServerPlayer player) {
        if (!matches(player, InteractionHand.MAIN_HAND) || player.isSpectator() || !player.isAlive()
                || player.containerMenu != player.inventoryMenu) return;
        player.openMenu(new SimpleMenuProvider((id, inventory, viewer) -> new SupplyPlanMenu(id, inventory),
                Component.translatable("container.absmod.supply_plan")));
    }

    public SupplyPlanMenu(int id, Inventory inventory) {
        super(TYPE, id);
        this.inventory = inventory;
        for (int i = 0; i < inventory.items.size(); ++i) {
            addSlot(new Slot(inventory, i, -1000, -1000) {
                @Override public boolean isActive() { return false; }
                @Override public boolean mayPickup(Player player) { return false; }
                @Override public boolean mayPlace(ItemStack stack) { return false; }
            });
        }
        if (inventory.player instanceof ServerPlayer owner) selection.set(SupplyPlan.current(owner));
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {}
    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player viewer) {
        return viewer == inventory.player && viewer.isAlive() && !viewer.isSpectator() && held(viewer);
    }

    public SupplyPlan.Snapshot snapshot() {
        if (inventory.player instanceof ServerPlayer owner) return SupplyPlan.snapshot(owner);
        int code = selection.get(), tick = inventory.player.tickCount, changed = inventory.getTimesChanged();
        if (cached == null || cachedTick != tick || cachedCode != code || cachedInventory != changed) {
            cached = SupplyPlan.inspect(code, inventory);
            cachedTick = tick;
            cachedCode = code;
            cachedInventory = changed;
        }
        return cached;
    }

    public boolean hasSupplyPlan() { return selection.get() > 0; }
    public int clearSupplyAction() { return hasSupplyPlan() ? CLEAR | selection.get() : -1; }

    @Override public boolean clickMenuButton(Player viewer, int button) {
        if (!(viewer instanceof ServerPlayer player) || player.containerMenu != this || !stillValid(player)
                || !getCarried().isEmpty() || !hasSupplyPlan() || button != clearSupplyAction()) return false;
        boolean cleared = SupplyPlan.update(player, selection.get(), null);
        selection.set(SupplyPlan.current(player));
        broadcastChanges();
        return cleared;
    }
}
