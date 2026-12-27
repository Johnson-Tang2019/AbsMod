package test.local.absfield;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Real table and furnace slots, with fixture-assisted ingredient placement from one inventory. */
final class RouteWorkshop {
    static final BlockPos HOME = new BlockPos(8, 132, 8);
    static final BlockPos CAMP = HOME.east(7);
    static final BlockPos TABLE = HOME.west(2);
    static final String PICK = "minecraft:diamond_pickaxe", PEARL = "minecraft:ender_pearl";
    static final String OPAL = "dawn_opal", RAW = "raw_ember_silver", SILVER = "ember_silver_ingot", STAR = "star_tide_crystal";
    static final String LENS = "vein_lens", FINDER = "rose_wayfinder", FILE = "ember_honing_file",
            SHUTTLE = "star_tide_shuttle", GEODE = "aurora_geode";
    private static final String[] FEED = {"dawn_opal_ore", "deepslate_dawn_opal_ore", RAW, "ember_silver_ore", "star_tide_ore"};
    private static final String[] PRODUCT = {OPAL, OPAL, SILVER, SILVER, STAR};
    private static final Map<String, List<String>> PLANS = Map.of(
            LENS, List.of("minecraft:amethyst_shard", "minecraft:glass_pane", "minecraft:copper_ingot", "minecraft:pink_petals"),
            FINDER, List.of("minecraft:compass", OPAL, "minecraft:pink_petals"),
            FILE, List.of(SILVER, SILVER, "minecraft:stick", OPAL),
            SHUTTLE, List.of(STAR, "minecraft:string", "minecraft:string", PEARL, SILVER),
            GEODE, List.of("minecraft:amethyst_block", "cherry_crystal", "rose_gold_ingot", OPAL, SILVER, STAR));
    private long started;
    private int finished;

    static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }

    static ResourceLocation key(String name) {
        return name.indexOf(':') < 0 ? ResourceLocation.fromNamespaceAndPath("absmod", name) : ResourceLocation.parse(name);
    }

    static ItemStack item(String name) {
        return BuiltInRegistries.ITEM.getOptional(key(name)).orElseThrow(() -> new AssertionError("missing " + name)).getDefaultInstance();
    }

    static int count(ServerPlayer p, String name) {
        return p.getInventory().countItem(item(name).getItem());
    }

    static Map<String, Integer> balance(ServerPlayer p) {
        var bag = new TreeMap<String, Integer>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            var stack = p.getInventory().getItem(i);
            if (!stack.isEmpty()) bag.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
        }
        return bag;
    }

    static void adjust(Map<String, Integer> bag, String name, int delta) {
        String id = key(name).toString();
        int updated = bag.getOrDefault(id, 0) + delta;
        check(updated >= 0, "missing " + name + " in " + bag);
        if (updated == 0) bag.remove(id);
        else bag.put(id, updated);
    }

    static void verify(ServerPlayer p, Map<String, Integer> expected) {
        var actual = balance(p);
        check(expected.equals(actual), "expected " + expected + " got " + actual);
    }

    static int slot(ServerPlayer p, String name, int amount) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            var stack = inv.getItem(i);
            if (stack.is(item(name).getItem()) && stack.getCount() >= amount) return i;
        }
        throw new AssertionError("no " + name + " x " + amount + " in " + balance(p));
    }

    static void hold(ServerPlayer p, String name) {
        var inv = p.getInventory();
        int index = slot(p, name, 1);
        if (index != inv.selected) {
            var prior = p.getMainHandItem();
            p.setItemInHand(InteractionHand.MAIN_HAND, inv.getItem(index));
            inv.setItem(index, prior);
        }
        p.inventoryMenu.broadcastChanges();
    }

    static ItemStack take(ServerPlayer p, String name, int amount) {
        return p.getInventory().removeItem(slot(p, name, amount), amount);
    }

    static void give(ServerPlayer p, ItemStack stack) {
        check(p.getInventory().add(stack) && stack.isEmpty(), "material did not fit " + stack);
    }

    static void seed(ServerPlayer p) {
        var inv = p.getInventory();
        inv.clearContent();
        inv.selected = 0;
        give(p, item(PICK));
        give(p, item("field_guide"));
        give(p, item("minecraft:paper"));
        give(p, item("minecraft:coal").copyWithCount(10));
        // Each furnace takes one ore. Two more raw silver come from the Nether specimens.
        for (var input : FEED) give(p, item(input).copyWithCount(2));
        for (var recipe : PLANS.values()) for (var ingredient : recipe)
            if (!Set.of(OPAL, SILVER, STAR).contains(ingredient)) give(p, item(ingredient));
        give(p, item(PEARL));
        check(count(p, OPAL) == 0 && count(p, SILVER) == 0 && count(p, STAR) == 0, "finished material supplied");
        for (var device : PLANS.keySet()) check(count(p, device) == 0, "device supplied " + device);
        p.inventoryMenu.broadcastFullState();
        System.out.println("ROUTE_SUPPLY " + balance(p));
    }

    static void tags() {
        int tested = 0;
        for (String ore : List.of("dawn_opal_ore", "deepslate_dawn_opal_ore", "ember_silver_ore", "star_tide_ore")) {
            var block = BuiltInRegistries.BLOCK.getOptional(key(ore)).orElseThrow();
            var family = ore.replace("deepslate_", "").replace("_ore", "");
            for (var tag : List.of("c:ores", "c:ores/" + family)) {
                check(block.defaultBlockState().is(TagKey.create(Registries.BLOCK, key(tag))), "block " + ore + " tag " + tag);
                check(item(ore).is(TagKey.create(Registries.ITEM, key(tag))), "item " + ore + " tag " + tag);
                tested += 2;
            }
        }
        var targets = Map.of(OPAL, "c:gems/dawn_opal", SILVER, "c:ingots/ember_silver",
                RAW, "c:raw_materials/ember_silver", STAR, "c:gems/star_tide");
        for (var entry : targets.entrySet()) {
            check(item(entry.getKey()).is(TagKey.create(Registries.ITEM, key(entry.getValue()))), "missing " + entry);
            tested++;
        }
        System.out.println("ROUTE_TAGS matches=" + tested);
    }

    static void open(ServerPlayer p, BlockPos pos) {
        check(p.containerMenu == p.inventoryMenu, "another menu is open");
        hold(p, PICK);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0, .49), Direction.SOUTH, pos, false);
        p.gameMode.useItemOn(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        check(p.containerMenu != p.inventoryMenu && p.containerMenu.stillValid(p), "failed to open " + pos);
    }

    static void collect(ServerPlayer p, int result, String name, int count) {
        var menu = p.containerMenu;
        var expected = item(name).copyWithCount(count);
        check(menu.getCarried().isEmpty() && ItemStack.matches(menu.getSlot(result).getItem(), expected),
                "result slot " + menu.getSlot(result).getItem() + " expected " + expected);
        menu.clicked(result, 0, ClickType.PICKUP, p);
        check(ItemStack.matches(menu.getCarried(), expected), "empty cursor or incorrect output " + name);
        give(p, menu.getCarried());
        menu.setCarried(ItemStack.EMPTY);
    }

    static void prepare(ServerPlayer p, String name) {
        open(p, TABLE);
        check(p.containerMenu instanceof CraftingMenu, "expected workbench");
        var grid = new ArrayList<ItemStack>();
        var ingredients = PLANS.get(name);
        for (int i = 0; i < 9; i++) {
            var next = i < ingredients.size() ? take(p, ingredients.get(i), 1) : ItemStack.EMPTY;
            grid.add(next);
            p.containerMenu.getSlot(i + 1).set(next);
        }
        var input = CraftingInput.of(3, 3, grid);
        var match = p.server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, p.level()).orElseThrow();
        check(match.id().equals(key(name)) && match.value() instanceof ShapelessRecipe, "unexpected match " + match.id());
        check(ItemStack.matches(p.containerMenu.getSlot(0).getItem(), item(name)), "incorrect preview " + name);
        p.containerMenu.broadcastChanges();
    }

    static void finish(ServerPlayer p, String name) {
        check(p.containerMenu instanceof CraftingMenu, "crafting closed");
        var before = balance(p);
        collect(p, 0, name, 1);
        for (int i = 0; i <= 9; i++) check(!p.containerMenu.getSlot(i).hasItem(), "unspent ingredient " + name);
        p.closeContainer();
        adjust(before, name, 1);
        verify(p, before);
        System.out.println("ROUTE_CRAFT device=" + name + " inputs=" + PLANS.get(name));
    }

    static void craft(ServerPlayer p, String name) {
        prepare(p, name);
        finish(p, name);
    }

    private static BlockPos kiln(int i) {
        return HOME.offset(i % 5 - 2, i / 5, -3);
    }

    private static AbstractFurnaceBlockEntity furnace(ServerPlayer p, int i) {
        return (AbstractFurnaceBlockEntity) p.level().getBlockEntity(kiln(i));
    }

    private static int quantity(int i) {
        return FEED[i % 5].equals(RAW) ? 2 : 1;
    }

    void light(ServerPlayer p) {
        check(count(p, RAW) == 4, "expected two supplied and two mined raw silver");
        started = p.server.overworld().getGameTime();
        var expected = balance(p);
        for (int i = 0; i < 10; i++) {
            boolean blast = i >= 5;
            var block = blast ? Blocks.BLAST_FURNACE : Blocks.FURNACE;
            p.level().setBlockAndUpdate(kiln(i), block.defaultBlockState());
            var be = furnace(p, i);
            String id = FEED[i % 5];
            var stack = take(p, id, quantity(i));
            var input = new SingleRecipeInput(stack);
            var recipe = blast
                    ? p.server.getRecipeManager().getRecipeFor(RecipeType.BLASTING, input, p.level()).orElseThrow()
                    : p.server.getRecipeManager().getRecipeFor(RecipeType.SMELTING, input, p.level()).orElseThrow();
            check(recipe.id().equals(key(id + (blast ? "_blasting" : "_smelting")))
                    && recipe.value().getCookingTime() == (blast ? 100 : 200), "recipe or duration " + recipe.id());
            be.setItem(0, stack);
            be.setItem(1, take(p, "minecraft:coal", 1));
            adjust(expected, id, -quantity(i));
            adjust(expected, "minecraft:coal", -1);
        }
        verify(p, expected);
        System.out.println("ROUTE_FUEL stations=10 coal=10 raw=4 ore=8 at=" + started);
    }

    boolean cooked(ServerPlayer p) {
        long elapsed = p.server.overworld().getGameTime() - started;
        int ready = 0;
        for (int i = 0; i < 10; i++) {
            var output = furnace(p, i).getItem(2);
            if (ItemStack.matches(output, item(PRODUCT[i % 5]).copyWithCount(quantity(i)))) ready++;
        }
        if (finished != ready) {
            finished = ready;
            System.out.println("ROUTE_OVENS elapsed=" + elapsed + " finished=" + ready);
        }
        check(elapsed < 520, "smelting deadline passed " + ready);
        return ready == 10;
    }

    static void unload(ServerPlayer p, int i) {
        var expected = balance(p);
        if (p.containerMenu == p.inventoryMenu) open(p, kiln(i));
        check(p.containerMenu instanceof AbstractFurnaceMenu f && f.getSlot(2).container == furnace(p, i),
                "wrong furnace " + i);
        var output = PRODUCT[i % 5];
        collect(p, 2, output, quantity(i));
        check(furnace(p, i).isEmpty(), "furnace remainder " + i);
        p.closeContainer();
        adjust(expected, output, quantity(i));
        verify(p, expected);
        System.out.println("ROUTE_SMELT station=" + i + " input=" + FEED[i % 5] + " output=" + output + " count=" + quantity(i));
    }

    static void showFurnace(ServerPlayer p, int i) {
        open(p, kiln(i));
    }
}
