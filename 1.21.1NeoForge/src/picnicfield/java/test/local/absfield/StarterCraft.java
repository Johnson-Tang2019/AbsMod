package test.local.absfield;

import static test.local.absfield.HomecomingRoute.BLADE;
import static test.local.absfield.HomecomingRoute.GUIDE;
import static test.local.absfield.HomecomingTraining.HEART;
import static test.local.absfield.PicnicField.check;
import static test.local.absfield.PicnicTable.item;

import com.abyssredemption.absmod.growth.WeaponMastery;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Adapt the FirstStepsField grid clicks to the Homecoming inventory and a fourth recipe. */
final class StarterCraft {
    private static final BlockPos TABLE = HomecomingRoute.ALTAR.offset(2, 0, 2);

    static void prepare(ServerPlayer p) {
        var bag = p.getInventory();
        check(bag.getItem(BLADE).isEmpty() && bag.getItem(HEART).isEmpty() && bag.getItem(GUIDE).isEmpty()
                && bag.countItem(item("meow_blade").getItem()) == 0, "Unexpected starting weapon or tools");
        bag.setItem(12, new ItemStack(Items.DIAMOND, 2));
        bag.setItem(13, new ItemStack(Items.STICK));
        bag.setItem(14, new ItemStack(Items.PINK_DYE, 2));
        bag.setItem(15, new ItemStack(Items.COD, 2));
        bag.setItem(16, new ItemStack(Items.GOLD_INGOT));
        bag.setItem(17, new ItemStack(Items.BOOK));
        p.serverLevel().setBlockAndUpdate(TABLE, Blocks.CRAFTING_TABLE.defaultBlockState());
    }

    static void schedule(PicnicField run) {
        run.act("aim at workbench", 4, mc -> HomecomingRoute.aim(mc, Vec3.atCenterOf(TABLE).add(0, .49, 0)));
        run.until("workbench in reach", mc -> mc.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(TABLE));
        run.act("open workbench", 6, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("crafting screen", mc -> mc.screen instanceof CraftingScreen);
        // Menu slots 10-36 are backpack slots 9-35. Slot 37 starts the hotbar.
        craft(run, "minecraft:diamond_sword", BLADE, 13, 2, 13, 5, 14, 8);
        craft(run, "absmod:meow_blade", BLADE, 37 + BLADE, 5, 10, 2, 10, 4, 10, 6, 10, 8, 15, 1, 16, 9);
        craft(run, "absmod:resonance_heart", HEART, 10, 2, 10, 4, 10, 6, 10, 8, 17, 5, 15, 1);
        craft(run, "absmod:field_guide", GUIDE, 18, 4, 16, 5);
        run.act("close workbench", 9, mc -> mc.screen.onClose());
    }

    private static void click(Minecraft mc, int slot, int button) {
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, slot, button, ClickType.PICKUP, mc.player);
    }

    private static void craft(PicnicField run, String output, int slot, int... grid) {
        for (int i = 0; i < grid.length; i += 2) {
            int from = grid[i], to = grid[i + 1];
            run.act("place ingredient", 2, mc -> {
                var menu = ((CraftingScreen) mc.screen).getMenu();
                check(menu.getCarried().isEmpty() && menu.getSlot(from).hasItem() && !menu.getSlot(to).hasItem(),
                        "Unexpected crafting slots for " + output);
                click(mc, from, 0);
                click(mc, to, 1);
                if (!menu.getCarried().isEmpty()) click(mc, from, 0);
            });
        }
        run.until("recipe " + output, mc -> {
            var result = ((CraftingScreen) mc.screen).getMenu().getSlot(0).getItem();
            return result.getCount() == 1 && BuiltInRegistries.ITEM.getKey(result.getItem()).toString().equals(output);
        });
        run.photo("00-" + output.split(":")[1]);
        run.act("take " + output, 8, mc -> {
            check(!mc.player.containerMenu.getSlot(37 + slot).hasItem(), "Occupied hotbar");
            click(mc, 0, 0);
            click(mc, 37 + slot, 0);
        });
        run.step("confirm " + output, 0, p -> {
            check(p.containerMenu.getCarried().isEmpty() && BuiltInRegistries.ITEM.getKey(
                    p.getInventory().getItem(slot).getItem()).toString().equals(output), "Missing " + output);
            for (int i = 0; i <= 9; ++i) check(!p.containerMenu.getSlot(i).hasItem(), "Unused ingredient");
            System.out.println("TRIP_CRAFT " + output);
        });
    }

    static ItemStack checkKit(ServerPlayer p) {
        var bag = p.getInventory();
        for (var used : List.of(Items.DIAMOND, Items.STICK, Items.DIAMOND_SWORD, Items.PINK_DYE, Items.COD,
                Items.GOLD_INGOT, Items.BOOK)) check(bag.countItem(used) == 0, "Unused " + used);
        var blade = bag.getItem(BLADE);
        var growth = WeaponMastery.read(blade);
        check(p.containerMenu == p.inventoryMenu && blade.is(item("meow_blade").getItem()) && !blade.isDamaged()
                && growth.kills() == 0 && growth.rank() == 0 && growth.points() == 0
                && bag.getItem(HEART).is(item("resonance_heart").getItem()) && bag.getItem(GUIDE).is(item("field_guide").getItem())
                && bag.countItem(Items.AMETHYST_SHARD) == 4, "Crafted kit mismatch");
        return blade;
    }
}
