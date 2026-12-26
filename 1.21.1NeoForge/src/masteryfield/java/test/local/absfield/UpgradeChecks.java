package test.local.absfield;

import com.abyssredemption.absmod.growth.BlossomBowRecipe;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.neoforge.arsenal.PetalGuns;
import com.abyssredemption.absmod.spirit.BladeComponentTransfer;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.block.entity.GunSmithTableBlockEntity;
import com.tacz.guns.inventory.GunSmithTableMenu;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class UpgradeChecks {
    private UpgradeChecks() {}

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static ItemStack item(String id) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(id)).orElseThrow().getDefaultInstance();
    }

    static void expect(ItemStack weapon, int kills, int points, int rank, int art) {
        var actual = WeaponMastery.read(weapon);
        check(actual.equals(new WeaponMastery.Progress(kills, points, rank, art)),
                "unexpected weapon history " + weapon + " " + actual + " expected " + kills + "/" + points + "/" + rank + "/" + art);
    }

    static void temper(ServerPlayer p, ItemStack blade, int rank) {
        var bag = p.getInventory();
        if (rank == 0) {
            bag.clearContent();
            bag.setItem(0, blade);
            p.setItemInHand(InteractionHand.OFF_HAND, item("resonance_heart"));
            p.giveExperienceLevels(10);
            for (int i = 1; i <= 3; i++)
                for (var cost : WeaponPaths.price(i).items())
                    check(bag.add(new ItemStack(cost.item(), cost.count())), "test materials");
            p.inventoryMenu.broadcastFullState();
        }
        TemperingMenu.open(p);
        var menu = (TemperingMenu)p.containerMenu;
        int action = menu.action(false, 1);
        int levels = p.experienceLevel;
        check(menu.weapon() == blade && menu.check(false, 1) == TemperingMenu.State.READY, "tempering not ready");
        if (rank == 0) {
            var replacement = item("meow_blade");
            bag.setItem(0, replacement);
            check(!menu.clickMenuButton(p, action) && levels == p.experienceLevel
                    && !WeaponMastery.hasHistory(replacement), "stale preview modified a different weapon");
            expect(blade, 30, 30, 0, 0);
            bag.setItem(0, blade);
        } else {
            check(menu.clickMenuButton(p, action) && !menu.clickMenuButton(p, action), "rank request or replay");
            check(p.experienceLevel == levels - WeaponPaths.price(rank).levels() && bag.getItem(0) == blade,
                    "payment or item replacement");
            expect(blade, 30, 30, rank, 1);
            if (rank == 3)
                for (int i = 1; i <= 3; i++)
                    for (var cost : WeaponPaths.price(i).items())
                        check(menu.available(cost.item()) == 0, "materials not paid in full");
        }
        p.closeContainer();
        System.out.println("FIELD_RESULT temper=" + rank + " kills=30 points=30 levelsSpent=" + (levels - p.experienceLevel));
    }

    static ItemStack startingBow(ServerPlayer p) {
        var level = p.serverLevel();
        var bow = new ItemStack(Items.BOW);
        bow.set(DataComponents.CUSTOM_NAME, Component.literal("A promise kept"));
        var unbreaking = p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING);
        bow.enchant(unbreaking, 2);
        bow.setDamageValue(83);
        var original = bow.copy();
        var input = CraftingInput.of(2, 2, List.of(new ItemStack(Items.PINK_PETALS),
                new ItemStack(Items.AMETHYST_SHARD), bow, new ItemStack(Items.CHERRY_PLANKS)));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow().value();
        check(recipe instanceof BlossomBowRecipe, "wrong bow serializer " + recipe.getSerializer());
        var output = recipe.assemble(input, p.registryAccess());
        check(output.is(item("blossom_bow").getItem()) && ItemStack.matches(original, bow)
                && output.getHoverName().equals(bow.getHoverName())
                && output.getEnchantments().equals(bow.getEnchantments())
                && output.getMaxDamage() == 768 && output.getDamageValue() == 166, "bow component inheritance");
        check(!WeaponMastery.imprint(bow, 1, 2) && !WeaponMastery.hasHistory(output), "unearned vanilla or new bow history");
        expect(output, 0, 0, 0, 0);
        System.out.println("FIELD_RESULT bow=shapeless source=unchanged wear=83/384->166/768 unbreaking=2 name=retained");
        return output;
    }

    private static void smith(ServerPlayer p, ItemStack initial, String family) {
        var level = p.serverLevel();
        var day = List.of(Items.COPPER_INGOT, Items.AMETHYST_BLOCK, Items.GOLD_INGOT, Items.DIAMOND,
                Items.BLAZE_ROD, Items.ECHO_SHARD, Items.NETHERITE_INGOT, Items.NETHER_STAR);
        var night = List.of(Items.OBSIDIAN, Items.MAGMA_CREAM, Items.WITHER_SKELETON_SKULL,
                Items.SCULK_CATALYST, Items.ANCIENT_DEBRIS, Items.NETHERITE_INGOT, Items.NETHER_STAR);
        var history = initial.get(WeaponMastery.COMPONENT);
        check(history != null && history.progress().kills() > 0, "no kill to inherit");
        for (boolean dark : List.of(false, true)) {
            var current = initial.copy();
            for (int stage = dark ? 1 : 2; stage <= (dark ? 8 : 9); ++stage) {
                var catalyst = stage == 1 ? Items.ECHO_SHARD : Items.PINK_PETALS;
                var material = stage == 1 ? Items.CRYING_OBSIDIAN : (dark ? night : day).get(stage - 2);
                var input = new SmithingRecipeInput(new ItemStack(catalyst), current, new ItemStack(material));
                current = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, input, level)
                        .orElseThrow().value().assemble(input, p.registryAccess());
                String expected = (dark ? "dark_" : "") + "blossom_" + family + (stage == 1 ? "" : "_stage_" + stage);
                check(current.is(item(expected).getItem()) && history.equals(current.get(WeaponMastery.COMPONENT))
                        && current.getDamageValue() == initial.getDamageValue()
                        && current.getEnchantments().equals(initial.getEnchantments())
                        && (!initial.has(DataComponents.CUSTOM_NAME) || current.getHoverName().equals(initial.getHoverName())),
                        "lost components at " + expected);
            }
        }
    }

    static void upgrades(ServerPlayer p, ItemStack blade, ItemStack bow, ItemStack staff) {
        smith(p, bow, "bow");
        smith(p, staff, "staff");
        var upgraded = BladeComponentTransfer.transfer(blade, item("meow_blade_stage_2").getItem());
        check(blade.get(WeaponMastery.COMPONENT).equals(upgraded.get(WeaponMastery.COMPONENT)), "blade transfer");
        var before = bow.copy();
        check(!WeaponMastery.imprint(bow, 1, 1) && !WeaponMastery.imprint(bow, 4, 3)
                && !WeaponMastery.imprint(bow, 3, 4) && ItemStack.matches(before, bow), "illegal imprint changed weapon");
        var left = bow.copy();
        left.setDamageValue(511);
        var right = bow.copy();
        right.setDamageValue(405);
        var grid = CraftingInput.of(2, 1, List.of(left, right));
        check(p.server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, p.serverLevel()).isEmpty(),
                "grid repair discarded weapon history");
        for (var menu : List.of(new AnvilMenu(73, p.getInventory()), new GrindstoneMenu(74, p.getInventory()))) {
            menu.getSlot(0).set(left.copy());
            menu.getSlot(1).set(right.copy());
            check(menu.getSlot(2).getItem().isEmpty(), "tracked right weapon sacrificed " + menu);
            menu.getSlot(1).set(menu instanceof AnvilMenu ? new ItemStack(Items.CHERRY_PLANKS) : ItemStack.EMPTY);
            var kept = menu.getSlot(2).getItem();
            check(!kept.isEmpty() && left.get(WeaponMastery.COMPONENT).equals(kept.get(WeaponMastery.COMPONENT)),
                    "safe repair or disenchant lost history " + menu);
            check(menu instanceof AnvilMenu ? kept.getDamageValue() < left.getDamageValue() : !kept.isEnchanted(),
                    "safe operation produced no change " + menu);
        }
        System.out.println("FIELD_RESULT inheritance=32_smithing_transitions+blade_transfer illegalImprint=blocked"
                + " grid=blocked rightSacrifice=blocked anvilMaterial=retained grindstoneSingle=retained");
    }

    static void openBench(ServerPlayer player, ItemStack gun) {
        var bag = player.getInventory();
        bag.clearContent();
        bag.setItem(3, gun);
        bag.setItem(6, new ItemStack(Items.ECHO_SHARD, 2));
        bag.setItem(7, new ItemStack(Items.CRYING_OBSIDIAN, 2));
        bag.setItem(8, new ItemStack(Items.PINK_PETALS));
        bag.setItem(9, new ItemStack(Items.OBSIDIAN));
        openBench(player);
    }

    static void openBench(ServerPlayer player) {
        var level = player.serverLevel();
        var position = new BlockPos(0, 90, 3);
        var stack = BuiltInRegistries.ITEM.getOptional(Petalweaver.BENCH).orElseThrow().getDefaultInstance();
        var block = ((BlockItem)stack.getItem()).getBlock();
        var state = block.defaultBlockState();
        level.setBlockAndUpdate(position, state);
        block.setPlacedBy(level, position, state, player, stack);
        ((GunSmithTableBlockEntity)level.getBlockEntity(position)).setId(Petalweaver.BENCH);
        player.inventoryMenu.broadcastFullState();
        player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(position), Direction.NORTH, position, false));
        check(player.containerMenu instanceof GunSmithTableMenu, "real gun workbench did not open");
    }

    static ItemStack verifyBench(ServerPlayer p, ItemStack before) {
        var bag = p.getInventory();
        var after = bag.getItem(3);
        check(Petalweaver.id("dark_blossom_gun_stage_2").equals(PetalGuns.source(after))
                && before.get(WeaponMastery.COMPONENT).equals(after.get(WeaponMastery.COMPONENT))
                && IGun.getIGunOrNull(before).getCurrentAmmoCount(before) == IGun.getIGunOrNull(after).getCurrentAmmoCount(after),
                "gun conversion or upgrade lost weapon history or ammunition");
        check(bag.getItem(6).getCount() == 1 && bag.getItem(7).getCount() == 1
                && bag.getItem(8).isEmpty() && bag.getItem(9).isEmpty(), "gun replay spent materials");
        p.closeContainer();
        System.out.println("FIELD_RESULT bench=server_menu gun=normal_I->dark_I->dark_II staleRequest=blocked ammo=retained");
        return after;
    }
}
