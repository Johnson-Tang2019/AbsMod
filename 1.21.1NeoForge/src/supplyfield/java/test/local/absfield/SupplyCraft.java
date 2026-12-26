package test.local.absfield;

import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** One synchronous operation on the player's already open survival menu. */
final class SupplyCraft {
    private final ServerPlayer player;
    private final AbstractContainerMenu menu;
    private final List<Slot> bag;

    private SupplyCraft(ServerPlayer p) {
        player = p;
        menu = p.containerMenu;
        check(menu.stillValid(p) && menu.getCarried().isEmpty(), "invalid menu or occupied cursor");
        // InventoryMenu also exposes equipment and the offhand through the same container.
        bag = menu.slots.stream().filter(s -> s.container == p.getInventory()
                && s.getContainerSlot() >= 0 && s.getContainerSlot() < p.getInventory().items.size())
                .sorted(Comparator.comparingInt(Slot::getContainerSlot)).toList();
        check(bag.size() == 36, "expected the main inventory and hotbar");
    }

    static void craft(ServerPlayer p, Item output, int expectedOutputCount, Item... grid) {
        var session = new SupplyCraft(p);
        var menu = session.menu;
        check(menu instanceof InventoryMenu && grid.length == 4 || menu instanceof CraftingMenu && grid.length == 9,
                "grid must match the open crafting menu");
        check(output != null && expectedOutputCount > 0, "missing expected recipe output");
        for (int i = 0; i <= grid.length; i++) check(!menu.getSlot(i).hasItem(), "occupied crafting slot " + i);
        try {
            for (int i = 0; i < grid.length; i++) {
                if (grid[i] != null) session.put(menu.getSlot(i + 1), grid[i], 1);
            }
            var result = menu.getSlot(0);
            check(result.getItem().is(output) && result.getItem().getCount() == expectedOutputCount,
                    "expected " + expectedOutputCount + " " + output + ", preview " + result.getItem());
            // One primary pickup runs ResultSlot.onTake exactly once, including recipe remainders.
            session.collect(result, expectedOutputCount);
        } finally {
            // Also return unconsumed inputs if a recipe preview did not match.
            for (int i = 1; i <= grid.length; i++) {
                var cell = menu.getSlot(i);
                if (cell.hasItem()) session.collect(cell, cell.getItem().getCount());
            }
            session.finish();
        }
        check(!menu.getSlot(0).hasItem(), "crafting result after emptying grid");
    }

    static void deposit(ServerPlayer p, Item item, int count, int menuIndex) {
        var session = new SupplyCraft(p);
        check(session.menu instanceof AbstractFurnaceMenu && (menuIndex == 0 || menuIndex == 1),
                "expected a furnace input or fuel slot");
        session.put(session.menu.getSlot(menuIndex), item, count);
        session.finish();
    }

    static void take(ServerPlayer p, int menuIndex, Item expected, int count) {
        var session = new SupplyCraft(p);
        check(session.menu instanceof ChestMenu || session.menu instanceof AbstractFurnaceMenu && menuIndex == 2,
                "expected a chest or furnace output");
        var source = session.menu.getSlot(menuIndex);
        check(source.container != p.getInventory() && source.hasItem() && source.getItem().is(expected),
                "expected " + expected + " in container slot " + menuIndex + ", found " + source.getItem());
        session.collect(source, count);
        session.finish();
    }

    private void put(Slot target, Item item, int count) {
        int before = total(item);
        int existing = target.getItem().getCount();
        check(count > 0 && before >= count, "need " + count + " " + item + ", have " + before);
        var stack = bag.stream().map(Slot::getItem).filter(s -> s.is(item) && room(target, s) >= count)
                .findFirst().orElseThrow(() -> new IllegalStateException("slot " + target.index + " rejects " + item));
        var sources = bag.stream().filter(s -> s.mayPickup(player)
                && ItemStack.isSameItemSameComponents(s.getItem(), stack)).toList();
        check(sources.stream().mapToInt(s -> s.getItem().getCount()).sum() >= count, "incompatible stacks of " + item);
        int left = count;
        for (var source : sources) {
            int available = source.getItem().getCount();
            int amount = Math.min(left, available);
            click(source, 0);
            if (amount == available) click(target, 0);
            else for (int i = 0; i < amount; i++) click(target, 1);
            if (!menu.getCarried().isEmpty()) click(source, 0);
            check(menu.getCarried().isEmpty() && source.getItem().getCount() == available - amount,
                    "failed to transfer " + amount + " " + item);
            left -= amount;
            if (left == 0) break;
        }
        check(target.getItem().is(item) && target.getItem().getCount() == existing + count && total(item) == before - count,
                "wrong deposit delta for " + item);
    }

    private void collect(Slot source, int count) {
        var stack = source.getItem();
        var item = stack.getItem();
        int available = stack.getCount();
        int before = total(item);
        check(count > 0 && count <= available && source.mayPickup(player), "cannot take " + count + " " + item);
        check(bag.stream().mapToInt(s -> room(s, stack)).sum() >= count, "no inventory space for " + item);
        // A furnace result cannot accept a surplus back. A secondary click can take the upper half.
        boolean half = count < available && count == (available + 1) / 2;
        check(count == available || half || source.mayPlace(stack), "cannot split output " + available + " into " + count);
        click(source, half ? 1 : 0);
        if (!half) for (int i = count; i < available; i++) click(source, 1);
        check(menu.getCarried().is(item) && menu.getCarried().getCount() == count, "unexpected pickup for " + item);
        // Merge matching stacks before using a new slot, without changing the carried stack directly.
        for (int pass = 0; pass < 2 && !menu.getCarried().isEmpty(); pass++) {
            for (var slot : bag) {
                if (slot.hasItem() == (pass == 0) && room(slot, menu.getCarried()) > 0) click(slot, 0);
                if (menu.getCarried().isEmpty()) break;
            }
        }
        check(menu.getCarried().isEmpty() && source.getItem().getCount() == available - count && total(item) == before + count,
                "wrong pickup delta for " + item);
    }

    private int total(Item item) {
        return bag.stream().map(Slot::getItem).filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static int room(Slot slot, ItemStack stack) {
        if (!slot.mayPlace(stack) || slot.hasItem() && !ItemStack.isSameItemSameComponents(slot.getItem(), stack)) return 0;
        return slot.getMaxStackSize(stack) - slot.getItem().getCount();
    }

    private void click(Slot slot, int button) {
        check(player.containerMenu == menu, "menu changed during supply operation");
        menu.clicked(slot.index, button, ClickType.PICKUP, player);
    }

    private void finish() {
        check(menu.getCarried().isEmpty(), "cursor still holds " + menu.getCarried());
        menu.broadcastChanges();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
