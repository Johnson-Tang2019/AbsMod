package test.local.absfield;

import static test.local.absfield.SupplyGather.check;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.Vec3;

/** Survival sourcing for the staff route through rank III. Navigation and UI input are scripted. */
final class SupplyJourney {
    private static final Item PLANK = Items.CHERRY_PLANKS, ROCK = Items.COBBLESTONE, STICK = Items.STICK;
    private static final Item FLOWER = Items.PINK_PETALS, SHARD = Items.AMETHYST_SHARD;
    private static final Item CRYSTAL = local("cherry_crystal"), ROSE = local("rose_gold_ingot");
    private static final Item RAW = local("raw_rose_gold"), HEART = local("resonance_heart"), STAFF = local("blossom_staff");
    private static final Item PICK = Items.IRON_PICKAXE;
    private final Queue<BooleanSupplier> steps = new ArrayDeque<>();
    private final Set<String> shots = new HashSet<>();
    private final Map<Block, List<BlockPos>> sites;
    private final ServerPlayer p;
    private final ServerLevel level;
    private final SupplyGather hands;
    private BlockPos home, table, furnace;
    private long now, until, start;
    private String shot;
    private int index;

    SupplyJourney(ServerPlayer player, BlockPos grove, Map<Block, List<BlockPos>> sites, List<BlockPos> vaults) {
        p = player;
        this.sites = sites;
        level = p.serverLevel();
        hands = new SupplyGather(p);
        start = level.getGameTime();
        check(!vaults.isEmpty() && p.getInventory().isEmpty(), "Invalid world or starter inventory");
        camp(grove);
        harvest(Blocks.CHERRY_LOG, Items.CHERRY_LOG, 6, Items.AIR, "01-cherry");
        harvest(Blocks.PINK_PETALS, FLOWER, 4, Items.AIR, "02-petals");
        visit(table);
        action(() -> {
            for (int i = 0; i < 6; ++i) craft(PLANK, 4, Items.CHERRY_LOG, null, null, null);
            craft(Items.CRAFTING_TABLE, 1, PLANK, PLANK, PLANK, PLANK);
            craft(STICK, 4, PLANK, null, PLANK, null);
            craft(STICK, 4, PLANK, null, PLANK, null);
            craft(Items.PINK_DYE, 1, FLOWER, null, null, null);
            place(Items.CRAFTING_TABLE, table);
        });
        bench(() -> pick(Items.WOODEN_PICKAXE, PLANK));
        harvest(Blocks.STONE, ROCK, 11, Items.WOODEN_PICKAXE, "03-stone");
        bench(() -> {
            pick(Items.STONE_PICKAXE, ROCK);
            craft(Items.FURNACE, 1, ROCK, ROCK, ROCK, ROCK, null, ROCK, ROCK, ROCK, ROCK);
        });
        visit(furnace);
        action(() -> place(Items.FURNACE, furnace));
        harvest(Blocks.IRON_ORE, Items.RAW_IRON, 3, Items.STONE_PICKAXE, "04-iron");
        smelt(Items.RAW_IRON, Items.IRON_INGOT, 3, "05-iron-ingots");
        bench(() -> pick(PICK, Items.IRON_INGOT));
        harvest(Blocks.DEEPSLATE_GOLD_ORE, Items.RAW_GOLD, 1, PICK, "06-gold");
        harvest(Blocks.AMETHYST_CLUSTER, SHARD, 9, PICK, "07-geode");
        harvest(SupplyRun.local("cherry_ore"), CRYSTAL, 6, PICK, "08-cherry-ore");
        harvest(SupplyRun.local("rose_gold_ore"), RAW, 3, PICK, "09-rose-ore");
        smelt(Items.RAW_GOLD, Items.GOLD_INGOT, 1, "10-gold-ingot");
        smelt(RAW, ROSE, 3, "11-rose-ingots");
        bench(() -> {
            craft(STAFF, 1, STICK, PLANK, FLOWER, SHARD, null, null, null, null, null);
            craft(HEART, 1, SHARD, SHARD, SHARD, SHARD, Items.GOLD_INGOT, Items.PINK_DYE, null, null, null);
        });
        steps.add(new VaultSearch(vaults));
        visit(table);
        action(() -> hands.select(STAFF));
        photo("14-ready");
        action(this::finish);
    }

    String tick() {
        if (level.getGameTime() <= now) return null;
        now = level.getGameTime();
        if (now < until) return null;
        if (steps.isEmpty()) return "end";
        if (now - start > 14000) throw new IllegalStateException("Supply timeout step " + index);
        shot = null;
        if (steps.element().getAsBoolean()) {
            steps.remove();
            ++index;
        }
        return shot;
    }

    private static Item local(String path) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", path)).orElseThrow();
    }

    private void action(Runnable work) { steps.add(() -> { work.run(); return true; }); }

    private void photo(String name) {
        action(() -> until = now + 14);
        action(() -> { shot = name; until = now + 5; });
    }

    private void camp(BlockPos grove) {
        for (var center : BlockPos.betweenClosed(grove.offset(-7, -3, -7), grove.offset(7, 4, 7))) {
            if (!SupplySpot.dry(level, center)) continue;
            BlockPos a = center.north(2), b = a.east();
            if (!level.isEmptyBlock(a) || !level.isEmptyBlock(b)
                    || !SupplySpot.dry(level, a) || !SupplySpot.dry(level, b)) continue;
            home = center.immutable();
            table = a.immutable();
            furnace = b.immutable();
            System.out.println("SUPPLY_CAMP home=" + home.toShortString());
            return;
        }
        throw new IllegalStateException("No clear ground for workbench and furnace");
    }

    private void visit(BlockPos block) {
        action(() -> {
            hands.travel(home, Vec3.atCenterOf(block));
            until = now + 12;
        });
    }

    private void place(Item item, BlockPos pos) {
        check(level.isEmptyBlock(pos), "Occupied " + pos);
        int before = hands.count(item);
        hands.interact(pos.below(), item, Direction.UP);
        check(level.getBlockState(pos).getBlock().asItem() == item && hands.count(item) == before - 1,
                "Survival placement of " + item);
        System.out.println("SUPPLY_PLACED item=" + item + " pos=" + pos.toShortString());
        until = now + 5;
    }

    private void harvest(Block block, Item product, int count, Item tool, String name) {
        steps.add(() -> {
            if (hands.aiming() == block && shots.add(name + "-seen")) {
                shot = name;
                return false;
            }
            boolean done = hands.harvest(sites.get(block), block, product, count, tool);
            if (hands.aiming() == block && shots.add(name)) {
                until = now + 18;
            }
            return done;
        });
    }

    private void craft(Item item, int quantity, Item... grid) {
        SupplyCraft.craft(p, item, quantity, grid);
        System.out.println("SUPPLY_CRAFT item=" + item + " count=" + quantity + " total=" + hands.count(item));
    }

    private void pick(Item tool, Item material) {
        craft(tool, 1, material, material, material, null, STICK, null, null, STICK, null);
    }

    private void bench(Runnable work) {
        visit(table);
        action(() -> {
            hands.interact(table, Items.AIR, Direction.SOUTH);
            check(p.containerMenu instanceof CraftingMenu, "Workbench did not open");
            until = now + 7;
        });
        action(work);
        action(p::closeContainer);
    }

    private void smelt(Item input, Item output, int quantity, String name) {
        visit(furnace);
        action(() -> {
            hands.interact(furnace, Items.AIR, Direction.SOUTH);
            check(p.containerMenu instanceof AbstractFurnaceMenu, "Furnace did not open");
            SupplyCraft.deposit(p, input, quantity, 0);
            SupplyCraft.deposit(p, PLANK, quantity == 3 ? 2 : 1, 1);
            System.out.println("SUPPLY_FUEL item=" + input + " count=" + quantity + " start=" + now);
        });
        steps.add(() -> p.containerMenu instanceof AbstractFurnaceMenu menu && menu.getSlot(2).getItem().getCount() == quantity);
        photo(name);
        action(() -> {
            SupplyCraft.take(p, 2, output, quantity);
            System.out.println("SUPPLY_SMELT item=" + output + " count=" + quantity + " end=" + now);
            p.closeContainer();
        });
    }

    private final class VaultSearch implements BooleanSupplier {
        private final Queue<BlockPos> chests;
        private SupplySpot spot;
        private int step, opened;

        VaultSearch(List<BlockPos> positions) { chests = new ArrayDeque<>(positions); }

        @Override
        public boolean getAsBoolean() {
            switch (step) {
                case 0 -> {
                    BlockPos next = chests.poll();
                    check(next != null, "No accessible echo shards");
                    level.getChunkAt(next);
                    if (!(level.getBlockEntity(next) instanceof ChestBlockEntity chest)
                            || !BuiltInLootTables.ANCIENT_CITY.equals(chest.getLootTable())) return false;
                    spot = SupplySpot.choose(p, Blocks.CHEST, List.of(next), false);
                    if (spot == null) return false;
                    hands.travel(spot.feet(), Vec3.atCenterOf(next));
                    until = now + 25;
                    step = 1;
                }
                case 1 -> {
                    shot = "12-city-" + (opened + 1);
                    step = 2;
                }
                case 2 -> {
                    hands.interact(spot.goal(), Items.AIR, spot.hit().getDirection());
                    if (!(p.containerMenu instanceof ChestMenu)) {
                        step = 0;
                        return false;
                    }
                    ++opened;
                    until = now + 10;
                    step = 3;
                }
                case 3 -> {
                    var menu = (ChestMenu) p.containerMenu;
                    System.out.println("SUPPLY_OPEN table=minecraft:chests/ancient_city index=" + opened
                            + " pos=" + spot.goal().toShortString());
                    for (int i = 0; i < menu.getContainer().getContainerSize(); i++) {
                        if (menu.getSlot(i).getItem().is(Items.ECHO_SHARD)) {
                            System.out.println("SUPPLY_ECHO index=" + opened + " slot=" + i
                                    + " found=" + menu.getSlot(i).getItem().getCount());
                            shot = "13-echo";
                            until = now + 7;
                            step = i + 4;
                            return false;
                        }
                    }
                    p.closeContainer();
                    step = 0;
                }
                default -> {
                    SupplyCraft.take(p, step - 4, Items.ECHO_SHARD, 1);
                    p.closeContainer();
                    return true;
                }
            }
            return false;
        }
    }

    private void finish() {
        check(p.isAlive() && p.gameMode.isSurvival() && p.containerMenu == p.inventoryMenu
                && p.inventoryMenu.getCarried().isEmpty(), "Invalid final player state");
        for (var cost : Map.of(STAFF, 1, HEART, 1, SHARD, 4, FLOWER, 2, CRYSTAL, 6, ROSE, 3, Items.ECHO_SHARD, 1).entrySet()) {
            int count = hands.count(cost.getKey());
            check(count >= cost.getValue(), "Shortage of " + cost.getKey());
            System.out.println("SUPPLY_READY item=" + cost.getKey() + " count=" + count + " needed=" + cost.getValue());
        }
        System.out.println("SUPPLY_FINISH ticks=" + (now - start) + " level=" + p.experienceLevel + " health=" + p.getHealth());
    }
}
