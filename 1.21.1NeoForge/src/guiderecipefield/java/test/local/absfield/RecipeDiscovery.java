package test.local.absfield;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.RecipeBook;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import static test.local.absfield.RouteProbe.check;

/** No direct grants. A real slot change and inventory-menu broadcast must unlock each requested entry. */
final class RecipeDiscovery {
    static final String[] RECIPES = {
        "field_guide", "resonance_heart", "cherry_crystal", "cherry_axe", "incense_diffuser", "incense_base",
        "cherry_incense", "rose_incense", "sun_incense", "meadow_incense", "twilight_incense", "tide_incense",
        "cherry_ore_smelting", "cherry_ore_blasting", "raw_rose_gold_smelting", "raw_rose_gold_blasting",
        "rose_gold_ore_smelting", "rose_gold_ore_blasting"
    };
    static final String[] FLOWERS = {
        "absmod:fragrant_cherry_blossom", "minecraft:rose_bush", "minecraft:dandelion", "minecraft:oxeye_daisy",
        "minecraft:cornflower", "minecraft:blue_orchid"
    };
    private final List<ItemStack> before = new ArrayList<>();
    private int xp;

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("absmod", path);
    }

    private static int mask(RecipeBook book) {
        int mask = 0;
        for (int i = 0; i < RECIPES.length; ++i) {
            if (book.contains(id(RECIPES[i]))) mask |= 1 << i;
        }
        return mask;
    }

    void remember(ServerPlayer player) {
        before.clear();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) before.add(inventory.getItem(i).copy());
        xp = player.totalExperience;
    }

    private void equal(Inventory inventory, int experience) {
        check(inventory.getContainerSize() == before.size() && xp == experience, "XP or slot count changed");
        for (int i = 0; i < before.size(); i++)
            check(ItemStack.matches(inventory.getItem(i), before.get(i)), "Changed stack in slot " + i);
    }

    void provide(ServerPlayer p, String... ingredients) {
        check(p.getMainHandItem().is(RouteProbe.item("field_guide").getItem()) && p.getOffhandItem().isEmpty(),
                "Missing guide or occupied offhand");
        var inventory = p.getInventory();
        check(ingredients.length <= 8, "Too many samples");
        for (int i = 0; i < 8; ++i) {
            var stack = i < ingredients.length
                    ? BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(ingredients[i])).orElseThrow().getDefaultInstance()
                    : ItemStack.EMPTY;
            inventory.setItem(10 + i, stack);
        }
        remember(p);
        p.inventoryMenu.broadcastChanges();
    }

    void inspect(ServerPlayer p, String phase, int expected) {
        equal(p.getInventory(), p.totalExperience);
        int known = mask(p.getRecipeBook()), hidden = 0;
        for (int i = 0; i < RECIPES.length; ++i) {
            String key = RECIPES[i];
            var entry = p.server.getAdvancements().get(id("recipes/" + key));
            check(entry != null && p.server.getRecipeManager().byKey(id(key)).isPresent(), "Missing definition " + key);
            var progress = p.getAdvancements().getOrStartProgress(entry);
            if (progress.isDone()) {
                check(progress.getCriterion("found_material") != null && progress.getCriterion("found_material").isDone(),
                        "Did not discover from real inventory " + key);
                hidden |= 1 << i;
            }
        }
        check(known == expected && hidden == expected,
                phase + " expected=" + expected + " known=" + known + " personal=" + hidden);
        System.out.println("READ_FOUND " + phase + " known=" + known + " personal=" + hidden);
    }

    void client(Minecraft mc, int expected) {
        equal(mc.player.getInventory(), mc.player.totalExperience);
        check(mask(mc.player.getRecipeBook()) == expected, "Client recipe book differs from the real server");
    }

    void nest(ServerPlayer p, boolean full) {
        var inventory = p.getInventory();
        inventory.setItem(10, new ItemStack(Items.STRING, 2));
        inventory.setItem(11, new ItemStack(Items.WHITE_WOOL, 3));
        inventory.setItem(12, new ItemStack(Items.OAK_PLANKS));
        inventory.setItem(13, full ? new ItemStack(Items.BIRCH_PLANKS, 2) : ItemStack.EMPTY);
        p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,
                full ? ItemStack.EMPTY : new ItemStack(Items.BIRCH_PLANKS, 2));
        remember(p);
        p.inventoryMenu.broadcastChanges();
    }

    static void revokeControl(ServerPlayer p) {
        // Only remove the older blossom dumplings recipe after both dessert cards have been checked.
        var record = p.server.getRecipeManager().byKey(id("blossom_dumplings")).orElseThrow();
        check(p.resetRecipes(List.of(record)) == 1, "Control recipe was not removed");
    }
}
