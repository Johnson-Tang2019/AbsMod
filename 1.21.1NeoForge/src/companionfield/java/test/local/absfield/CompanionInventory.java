package test.local.absfield;

import com.abyssredemption.absmod.commission.CommissionMenu;
import com.abyssredemption.absmod.commission.JourneyPins;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.growth.TemperingMenu;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static test.local.absfield.RouteProbe.check;
import static test.local.absfield.RouteProbe.item;

/** Controlled inputs in a newly created flat world. Never write a suggestion or grant an advancement. */
final class CompanionInventory {
    static final ResourceLocation HEART = ResourceLocation.fromNamespaceAndPath("absmod", "resonance_heart");
    private List<ItemStack> original;
    private int experience;
    Component planCost;

    private static void hands(ServerPlayer player) {
        check(player.containerMenu == player.inventoryMenu && player.getInventory().selected == 0
                && player.getMainHandItem().is(item("field_guide").getItem())
                && player.getOffhandItem().isEmpty() && player.inventoryMenu.getCarried().isEmpty(),
                "The guide, offhand or container changed");
    }

    void compare(ServerPlayer player) {
        hands(player);
        var bag = player.getInventory().items;
        if (original == null) {
            check(bag.stream().skip(1).allMatch(ItemStack::isEmpty), "Unexpected starting items");
            return;
        }
        // The ordinary book in slot zero receives written book content from the server.
        for (int i = 1; i < bag.size(); i++)
            check(ItemStack.matches(original.get(i), bag.get(i)), "Reading modified stack " + i);
        check(experience == player.totalExperience, "Reading changed XP");
    }

    void prepare(ServerPlayer player, String sample) {
        compare(player);
        var bag = player.getInventory();
        switch (sample) {
            case "shards" -> {
                bag.setItem(1, new ItemStack(Items.DIAMOND_SWORD));
                bag.setItem(2, new ItemStack(Items.AMETHYST_SHARD, 3));
            }
            case "mixed" -> {
                bag.setItem(2, new ItemStack(Items.AMETHYST_SHARD, 4));
                bag.setItem(3, new ItemStack(Items.COD));
                bag.setItem(4, new ItemStack(Items.PINK_DYE));
            }
            case "stocked" -> bag.setItem(5, new ItemStack(Items.GOLD_INGOT));
            case "revoked" -> {
                var known = player.server.getRecipeManager().byKey(HEART).orElseThrow();
                check(player.resetRecipes(List.of(known)) == 1, "Heart recipe was never learned");
            }
            case "blade" -> craft(player);
            case "plan" -> supply(player);
            case "pin" -> pin(player);
            default -> throw new AssertionError("Unexpected fixture " + sample);
        }
        hands(player);
        player.inventoryMenu.broadcastChanges();
        original = bag.items.stream().map(ItemStack::copy).toList();
        experience = player.totalExperience;
    }

    private void craft(ServerPlayer player) {
        var pos = player.blockPosition().west(2);
        var level = player.serverLevel();
        check(level.isEmptyBlock(pos), "Fixture requires clear space for the crafting table");
        level.setBlockAndUpdate(pos, Blocks.CRAFTING_TABLE.defaultBlockState());
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0.49, 0, 0), Direction.EAST, pos, false);
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        var menu = player.containerMenu;
        check(menu instanceof CraftingMenu && menu.stillValid(player), "No real workbench");
        var inventory = player.getInventory();
        int slot = 1;
        for (int index : new int[]{1, 2, 2, 2, 2, 3, 4}) {
            var ingredient = inventory.removeItem(index, 1);
            check(!ingredient.isEmpty(), "Missing workbench input " + index);
            menu.getSlot(slot++).set(ingredient);
        }
        menu.broadcastChanges();
        check(menu.getSlot(0).getItem().is(item("meow_blade").getItem()), "Missing first blade preview");
        menu.clicked(0, 0, ClickType.PICKUP, player);
        var result = menu.getCarried();
        check(result.is(item("meow_blade").getItem()) && result.getCount() == 1, "Wrong workbench output");
        menu.setCarried(ItemStack.EMPTY);
        for (int i = 0; i <= 9; i++) check(!menu.getSlot(i).hasItem(), "Remaining ingredient " + i);
        for (int i = 1; i <= 4; i++) check(inventory.getItem(i).isEmpty(), "Extra input in slot " + i);
        inventory.setItem(1, result);
        player.closeContainer();
        System.out.println("READ_NEXT_BLADE workbench=1 inputs=7 output=1");
    }

    private void supply(ServerPlayer player) {
        player.setItemInHand(InteractionHand.OFF_HAND, item("resonance_heart"));
        TemperingMenu.open(player);
        var menu = (TemperingMenu) player.containerMenu;
        check(menu.clickMenuButton(player, menu.planAction(false, 0))
                && menu.clickMenuButton(player, menu.planAction(false, 3))
                && menu.clickMenuButton(player, menu.supplyAction(false, 3)), "Cannot track stages II-III");
        player.closeContainer();
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        var plan = SupplyPlan.snapshot(player);
        check(plan.status() == SupplyPlan.Status.ACTIVE && plan.selection().target() == 3, "No active bill");
        var cost = plan.lines().stream().filter(line -> line.missing() > 0).findFirst().orElseThrow();
        planCost = Component.translatable("guide.absmod.companion.need", cost.item().getDescription(), cost.missing());
    }

    private void pin(ServerPlayer player) {
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.PAPER));
        CommissionMenu.open(player);
        var menu = (CommissionMenu) player.containerMenu;
        check(menu.clickMenuButton(player, menu.pinAction(4, 0)), "Cannot pin the first survey stamp");
        player.closeContainer();
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        check(JourneyPins.index(player) == 24, "Unexpected pinned stamp");
    }

    void finish(ServerPlayer player) {
        compare(player);
        check(JourneyPins.index(player) == 24 && SupplyPlan.snapshot(player).status() == SupplyPlan.Status.ACTIVE,
                "Reading consumed the pin or the bring-along bill");
        System.out.println("READ_NEXT_READONLY supplies=3 pin=24 inventory=true xp=true");
    }
}
