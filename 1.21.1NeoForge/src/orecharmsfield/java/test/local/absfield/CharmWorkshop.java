package test.local.absfield;

import static test.local.absfield.CharmLode.item;
import static test.local.absfield.OreCharmField.check;

import com.abyssredemption.absmod.enchantment.OreCharms;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Controlled stock, normal native inventory and anvil clicks. Never grant either of the tested enchantments. */
final class CharmWorkshop {
    private static final BlockPos BENCH = new BlockPos(132, 220, 131);
    private final OreCharmField run;
    private int levels, cost;

    CharmWorkshop(OreCharmField field) { run = field; }

    void open() {
        run.step("prepare stock", 12, p -> {
            var world = p.serverLevel();
            world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, p.server);
            for (int x = -2; x <= 2; x++) for (int z = -1; z <= 4; z++) {
                var floor = BENCH.offset(x, -1, z);
                check(world.isEmptyBlock(floor) && world.isEmptyBlock(floor.above()), "Occupied workshop");
                world.setBlockAndUpdate(floor, Blocks.CHERRY_PLANKS.defaultBlockState());
            }
            var base = Vec3.atBottomCenterOf(BENCH.south(2));
            p.teleportTo(base.x, base.y + .125, base.z);
            p.resetFallDistance();
            p.setDeltaMovement(Vec3.ZERO);
            var inv = p.getInventory();
            for (int i = 7; i < 23; ++i) check(inv.getItem(i).isEmpty(), "Old item in slot " + i);
            check(p.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "Old armor");
            inv.setItem(9, new ItemStack(Items.IRON_PICKAXE));
            inv.setItem(10, new ItemStack(Items.IRON_CHESTPLATE));
            inv.setItem(11, new ItemStack(OreCharmField.REALMS ? Items.DIAMOND_PICKAXE : item("rose_pickaxe")));
            inv.setItem(12, new ItemStack(item("rose_chestplate")));
            inv.setItem(13, new ItemStack(Items.STONE_PICKAXE));
            if (OreCharmField.REALMS) {
                inv.setItem(21, new ItemStack(Items.DIAMOND_PICKAXE));
                for (int i = 24; i <= 27; ++i) check(inv.getItem(i).isEmpty(), "Legacy item in sample slot");
            } else {
                inv.setItem(14, new ItemStack(Items.IRON_PICKAXE));
                inv.getItem(14).setDamageValue(inv.getItem(14).getMaxDamage() - 1);
            }
            var registry = p.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
            inv.getItem(9).enchant(registry.getHolderOrThrow(Enchantments.FORTUNE), 3);
            inv.getItem(11).enchant(registry.getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
            p.giveExperienceLevels(30);
            p.inventoryMenu.broadcastFullState();
        });
        run.slot(7);
        run.until("workshop", mc -> mc.player.blockPosition().equals(BENCH.south(2)) && mc.player.onGround());
    }

    private static void click(Minecraft mc, int slot) {
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, slot, 0, ClickType.PICKUP, mc.player);
    }

    private static void bag(Minecraft mc, int index) {
        click(mc, mc.player.containerMenu.slots.stream().filter(s -> s.container == mc.player.getInventory()
                && s.getContainerSlot() == index).findFirst().orElseThrow().index);
    }

    private void close() {
        run.act("close", 3, mc -> mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        run.until("closed", mc -> mc.screen == null);
    }

    private void resultPhoto(String label, int index) {
        run.until("hover " + label, mc -> {
            var screen = (AbstractContainerScreen<?>) mc.screen;
            var slot = mc.player.containerMenu.getSlot(index);
            if (screen.getSlotUnderMouse() == slot) return true;
            var window = mc.getWindow();
            double x = (screen.getGuiLeft() + slot.x + 8.0) * window.getScreenWidth() / screen.width;
            double y = (screen.getGuiTop() + slot.y + 8.0) * window.getScreenHeight() / screen.height;
            // Deliver a native movement callback to the disposable client, never move the desktop cursor.
            try {
                var move = MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class);
                move.setAccessible(true);
                move.invoke(mc.mouseHandler, window.getWindow(), x, y);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("Cannot hover over " + label, e);
            }
            return false;
        });
        run.photo(label);
    }

    void craft(int slot, CharmProof proof) {
        boolean pick = slot % 2 != 0;
        var charm = pick ? OreCharms.VEIN_ECHO : OreCharms.GLIMMER_GATHERING;
        run.step("four ingredients", 4, p -> {
            var bag = p.getInventory();
            var ingredients = new Item[]{Items.BOOK, item("dawn_opal"),
                    pick ? Items.COPPER_INGOT : Items.IRON_INGOT, pick ? Items.AMETHYST_SHARD : Items.STRING};
            for (int i = 0; i < ingredients.length; ++i) {
                check(bag.getItem(15 + i).isEmpty(), "Existing ingredient");
                bag.setItem(15 + i, new ItemStack(ingredients[i]));
            }
            check(bag.getItem(19).isEmpty(), "Leftover book");
            p.inventoryMenu.broadcastFullState();
        });
        run.act("open inventory", 2, mc -> KeyMapping.click(mc.options.keyInventory.getKey()));
        run.until("crafting grid", mc -> mc.screen instanceof InventoryScreen);
        run.act("arrange ingredients", 3, mc -> {
            for (int i = 0; i < 4; ++i) {
                bag(mc, 15 + i);
                click(mc, i + 1);
            }
        });
        run.until("book preview", mc -> mc.player.inventoryMenu.getSlot(0).getItem().is(Items.ENCHANTED_BOOK));
        run.step("preview", 2, p -> {
            var result = p.inventoryMenu.getSlot(0).getItem();
            var stored = result.get(DataComponents.STORED_ENCHANTMENTS);
            var expected = p.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(charm);
            check(stored != null && stored.size() == 1 && stored.getLevel(expected) == 1, "Wrong craft output " + result);
            if (slot == 9) proof.state(p, "preview", 0);
        });
        if (slot < 11) resultPhoto("book-" + slot, 0);
        run.act("collect book", 8, mc -> { click(mc, 0); bag(mc, 19); });
        close();
        run.step("crafted", 4, p -> {
            var inv = p.getInventory();
            check(inv.getItem(19).is(Items.ENCHANTED_BOOK) && inv.countItem(Items.ENCHANTED_BOOK) == 1
                    && p.inventoryMenu.getCarried().isEmpty() && !p.inventoryMenu.getSlot(0).hasItem(), "Missing book");
            for (int i = 0; i < 4; ++i)
                check(inv.getItem(15 + i).isEmpty() && !p.inventoryMenu.getSlot(i + 1).hasItem(), "Ingredient leak");
            var world = p.serverLevel();
            if (world.isEmptyBlock(BENCH)) world.setBlockAndUpdate(BENCH, Blocks.ANVIL.defaultBlockState());
            check(world.getBlockState(BENCH).is(BlockTags.ANVIL), "No working anvil");
            proof.state(p, "book" + slot, 1);
        });
        run.act("face anvil", 3, mc -> OreCharmRoute.aim(mc, Vec3.atCenterOf(BENCH)));
        run.until("anvil sight", mc -> mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(BENCH));
        run.act("open anvil", 3, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("anvil", mc -> mc.screen instanceof AnvilScreen && mc.player.containerMenu instanceof AnvilMenu);
        run.act("gear and book", 3, mc -> {
            bag(mc, slot);
            click(mc, 0);
            bag(mc, 19);
            click(mc, 1);
        });
        run.until("gear preview", mc -> mc.player.containerMenu.getSlot(2).hasItem());
        run.act("effective tooltip", 1, mc -> {
            var output = mc.player.containerMenu.getSlot(2).getItem();
            var holder = mc.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(charm);
            int level = slot == 12 || slot == 11 && !OreCharmField.REALMS ? 2 : 1;
            var actual = output.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.Default.NORMAL);
            String tooltip = Enchantment.getFullname(holder, level).getString();
            check(output.getEnchantmentLevel(holder) == level && !tooltip.contains("enchantment.absmod.")
                    && actual.stream().filter(line -> line.getString().equals(tooltip)).count() == 1,
                    "Missing effective charm tooltip " + tooltip + " on " + actual);
            System.out.println("ORE_CHARMS_TOOLTIP slot=" + slot + " effective=" + level + " text=" + tooltip);
        });

        run.step("anvil price", 1, p -> {
            var menu = (AnvilMenu) p.containerMenu;
            check(menu.stillValid(p) && menu.getSlot(2).mayPickup(p) && menu.getCost() > 0, "Invalid combination");
            levels = p.experienceLevel;
            cost = menu.getCost();
        });
        if (slot < 13 || slot == 21) resultPhoto("anvil-" + slot, 2);
        run.act("pay anvil", 5, mc -> { click(mc, 2); bag(mc, slot); });
        close();
        run.step("confirm enchantment", 2, p -> {
            var inv = p.getInventory();
            var gear = inv.getItem(slot);
            var registry = p.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
            var stored = gear.get(DataComponents.ENCHANTMENTS);
            check(stored != null && stored.getLevel(registry.getHolderOrThrow(charm)) == 1
                    && inv.countItem(Items.ENCHANTED_BOOK) == 0 && inv.getItem(19).isEmpty()
                    && p.experienceLevel == levels - cost && p.inventoryMenu.getCarried().isEmpty(),
                    "Incorrect anvil output or payment");
            if (slot == 9) check(stored.getLevel(registry.getHolderOrThrow(Enchantments.FORTUNE)) == 3, "Fortune lost");
            if (slot == 11) check(stored.getLevel(registry.getHolderOrThrow(Enchantments.SILK_TOUCH)) == 1, "Silk lost");
            System.out.println("ORE_CHARMS_FORGE slot=" + slot + " name=" + charm.location()
                    + " stored=1 cost=" + cost + " left=" + p.experienceLevel);
        });
    }
}
