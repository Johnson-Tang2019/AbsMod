package test.local.absfield;

import static test.local.absfield.AlloyUnlockField.*;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

/** Supply one ore block, an iron pickaxe, fuel and a furnace. The drop, recipe and output are real. */
final class MineAndSmelt {
    private int start, taken;

    private static void move(ServerPlayer p, int from, int to) {
        var menu = p.containerMenu;
        menu.clicked(from, 0, ClickType.PICKUP, p);
        check(!menu.getCarried().isEmpty(), "No carried stack");
        menu.clicked(to, 0, ClickType.PICKUP, p);
        check(menu.getCarried().isEmpty() && menu.getSlot(to).hasItem(), "Bad transfer");
        menu.broadcastChanges();
    }

    private static int slot(ServerPlayer p, Item item) {
        return p.containerMenu.slots.stream().filter(s -> s.container == p.getInventory()
                && (item == Items.AIR ? !s.hasItem() : s.getItem().is(item))).findFirst().orElseThrow().index;
    }

    boolean tick(ServerPlayer p, int tick, boolean personal, boolean done, boolean vein) {
        var inv = p.getInventory();
        var level = p.serverLevel();
        var raw = item("raw_rose_gold");
        var ingot = item("rose_gold_ingot");
        check(tick < 650, "Fresh survival timed out");
        if (taken > 0) return tick - taken >= 125;
        check(!personal && !done && inv.countItem(ingot) == 0, "Alloy before output pickup");
        if (tick < 45) return false;
        if (tick == 45) {
            check(!vein && !earned(p, "rose_vein") && inv.countItem(raw) == 0, "Ore already acquired");
            var pos = p.blockPosition().east();
            var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("absmod:rose_gold_ore")).orElseThrow();
            check(level.isEmptyBlock(pos) && level.setBlockAndUpdate(pos, block.defaultBlockState()), "Ore fixture failed");
            inv.setItem(inv.selected, new ItemStack(Items.IRON_PICKAXE));
            check(p.gameMode.destroyBlock(pos) && level.isEmptyBlock(pos), "Survival mining failed");
            p.teleportTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
            System.out.println("ALLOY_MINED tick=" + tick + " block=" + block);
            return false;
        }
        if (start == 0) {
            if (!vein || inv.countItem(raw) == 0) return false;
            check(earned(p, "rose_vein") && inv.countItem(raw) == 1, "Unexpected ore drop");
            var pos = p.blockPosition().west();
            check(level.setBlockAndUpdate(pos, Blocks.FURNACE.defaultBlockState()), "Furnace fixture failed");
            check(inv.add(new ItemStack(Items.COAL)), "No room for fuel");
            p.openMenu((FurnaceBlockEntity) level.getBlockEntity(pos));
            check(p.containerMenu instanceof AbstractFurnaceMenu, "Furnace did not open");
            move(p, slot(p, raw), 0);
            move(p, slot(p, Items.COAL), 1);
            start = tick;
            System.out.println("ALLOY_FURNACE tick=" + tick + " raw=1 coal=1");
            return false;
        }
        var result = p.containerMenu.getSlot(2).getItem();
        if (result.isEmpty()) return false;
        check(result.is(ingot) && result.getCount() == 1 && tick - start >= 199, "Invalid smelting");
        move(p, 2, slot(p, Items.AIR));
        p.closeContainer();
        taken = tick;
        System.out.println("ALLOY_TAKEN tick=" + tick + " cooking=" + (taken - start));
        return false;
    }
}
