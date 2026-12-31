package test.local.absfield;

import static test.local.absfield.WildField.*;
import static test.local.absfield.GeodeSurvey.*;
import static net.minecraft.world.item.Items.*;
import com.abyssredemption.absmod.garden.SpringCrystalTray;
import com.abyssredemption.absmod.garden.GardenTimer;
import java.nio.file.Path;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

/** After equipping, all block and inventory changes come from client mouse and keyboard mappings. */
final class WildRoute {
    private final WildField run;
    private final BlockPos table, tray;
    private long deadline;
    private int collect;

    WildRoute(WildField run, Path root) {
        this.run = run;
        server(Minecraft.getInstance(), p -> { survey(p,root); return true; });
        table = pool.offset(2,0,1);
        tray = pool.north().above();
    }

    void aim(BlockPos at, Vec3 point, boolean top) {
        run.step("aim " + at, 5, mc -> {
            var delta = point.subtract(mc.player.getEyePosition());
            mc.player.setYRot((float)Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            mc.player.setXRot((float)-Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
        });
        run.until("sight " + at, 80, mc -> mc.hitResult instanceof BlockHitResult h
                && h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(at)
                && (!top || h.getDirection() == Direction.UP));
    }

    private void use(BlockPos at, int slot, double height) {
        run.select(slot);
        aim(at, Vec3.atBottomCenterOf(at).add(0,height,0), true);
        run.step("click " + at, 4, mc -> {
            check(((BlockHitResult) mc.hitResult).getBlockPos().equals(at), "Lost click");
            KeyMapping.click(mc.options.keyUse.getKey());
        });
    }

    private void place(BlockPos at, int slot, Block expected) {
        use(at.below(),slot,1);
        run.until("placed " + expected, 90, mc -> mc.level.getBlockState(at).is(expected)
                && server(mc, p -> p.serverLevel().getBlockState(at).is(expected)));
        run.inspect("confirm placement", 3, p -> System.out.println("WILD_PLACE tick=" + p.serverLevel().getGameTime()
                + " block=" + BuiltInRegistries.BLOCK.getKey(expected) + " at=" + pos(at)));
    }

    private void mine(BlockPos at, boolean geode) {
        run.select(geode ? 8 : 5);
        aim(at,geode ? target : Vec3.atBottomCenterOf(at.above()),!geode);
        if (geode) run.capture("01-natural");
        run.step("start mining", 3, mc -> {
            check(mc.hitResult instanceof BlockHitResult h && h.getBlockPos().equals(at), "Lost target");
            server(mc,p -> {
                System.out.println("WILD_ATTACK tick=" + p.serverLevel().getGameTime() + " at=" + pos(at)
                        + " tool=" + BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem())
                        + " gems=" + p.getInventory().countItem(AMETHYST_SHARD));
                return true;
            });
            mc.options.keyAttack.setDown(true);
            KeyMapping.click(mc.options.keyAttack.getKey());
        });
        run.until("mined " + at, 130, mc -> mc.level.isEmptyBlock(at));
        run.step("release attack", 1, mc -> mc.options.keyAttack.setDown(false));
    }

    private static void click(Minecraft mc, int slot, int button) {
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId,slot,button,ClickType.PICKUP,mc.player);
    }

    private void craft(String label, Item result, int index, Item... parts) {
        boolean small = result == CRAFTING_TABLE;
        int min = small ? 9 : 10;
        for (int i=0; i<parts.length; i++) {
            int dest = i+1;
            Item part = parts[i];
            if (part == null) continue;
            run.step("ingredient " + label + " " + dest, 4, mc -> {
                var menu = mc.player.containerMenu;
                int from = min;
                while (from < min+36 && !menu.getSlot(from).getItem().is(part)) from++;
                check(from < min+36 && !menu.getSlot(dest).hasItem() && menu.getCarried().isEmpty(), "Need " + part);
                click(mc,from,0);
                click(mc,dest,1);
                if (!menu.getCarried().isEmpty()) click(mc,from,0);
            });
        }
        run.until("result " + result, 60, mc -> mc.player.containerMenu.getSlot(0).getItem().is(result));
        run.capture(label);
        run.step("take " + result, 4, mc -> {
            int dest = min+27+index;
            check(!mc.player.containerMenu.getSlot(dest).hasItem(), "Free output required");
            click(mc,0,0);
            click(mc,dest,0);
        });
        run.inspect("check " + result, 6, p -> {
            for (int j=0; j<(small ? 5 : 10); j++) check(!p.containerMenu.getSlot(j).hasItem(), "Leftovers");
            check(p.containerMenu.getCarried().isEmpty() && p.getInventory().getItem(index).is(result)
                    && p.getInventory().countItem(AMETHYST_SHARD) == 4, "Wrong product");
            System.out.println("WILD_CRAFT tick=" + p.serverLevel().getGameTime()
                    + " product=" + BuiltInRegistries.ITEM.getKey(result) + " slot=" + index);
        });
    }

    private void close() {
        run.step("close", 4, mc -> mc.screen.onClose());
        run.until("back", 60, mc -> mc.screen == null && server(mc,p -> p.inventoryMenu == p.containerMenu));
    }

    void move(BlockPos feet) {
        run.inspect("move", 4, p -> travel(p,feet));
        run.until("standing " + feet, 180, mc -> mc.player.blockPosition().equals(feet) && mc.player.onGround());
        run.step("settled", 12, mc -> check(mc.player.onGround(), "Still moving"));
    }

    private void stage(int expected, int gems) {
        run.inspect("verify age " + expected, 5, p -> {
            var level = p.serverLevel();
            var state = level.getBlockState(tray);
            var timer = (GardenTimer) level.getBlockEntity(tray);
            long now = level.getGameTime();
            if (expected == 1) deadline = now + timer.remaining(level);
            check(state.getValue(SpringCrystalTray.AGE) == expected && p.getInventory().countItem(AMETHYST_SHARD) == gems
                    && p.getInventory().getItem(8).getDamageValue() == 1 && p.getInventory().countItem(BUCKET) == 1
                    && level.getBlockState(pool).is(Blocks.WATER) && level.getFluidState(pool).isSource()
                    && level.getBlockState(pool.below()).is(Block.byItem(HEATER)), "Unexpected crop or materials");
            if (expected == 2) check(now + timer.remaining(level) == deadline+900, "Wrong second deadline");
            System.out.println("WILD_CROP tick=" + now + " age=" + expected + " first=" + deadline
                    + " remaining=" + timer.remaining(level) + " gems=" + gems + " elapsed=" + (now-start));
        });
    }

    void schedule() {
        run.until("arrive at cave", 280, mc -> mc.player.onGround() && mc.player.blockPosition().equals(standing)
                && mc.level.getBlockState(cluster).is(Blocks.AMETHYST_CLUSTER));
        run.step("wait for terrain", 55, mc -> check(mc.screen == null, "Unexpected screen"));
        var sounding = SOUNDING ? new SoundingTrial(run, this) : null;
        if (sounding != null) sounding.cave();
        mine(cluster,true);
        run.until("collect four", 160, mc -> server(mc,p -> {
            if (++collect == 30 && p.getInventory().countItem(AMETHYST_SHARD) == 0) {
                for (var entity : p.serverLevel().getEntitiesOfClass(ItemEntity.class, new AABB(cluster).inflate(3))) {
                    if (entity.getItem().is(AMETHYST_SHARD)) {
                        var spot = entity.blockPosition();
                        if (p.serverLevel().isEmptyBlock(spot) && p.serverLevel().isEmptyBlock(spot.above())) travel(p,spot);
                    }
                }
            }
            return drops == 4 && p.getInventory().countItem(AMETHYST_SHARD) == 4;
        }));
        run.inspect("verify harvest", 4, p -> {
            check(p.serverLevel().isEmptyBlock(cluster) && p.serverLevel().getBlockState(support).is(Blocks.BUDDING_AMETHYST)
                    && p.getInventory().getItem(8).getDamageValue() == 1 && p.getInventory().getItem(0).is(AMETHYST_SHARD),
                    "Mining or pickup mismatch");
            System.out.println("WILD_PICKUP tick=" + p.serverLevel().getGameTime() + " gems=4 wear=1 support=true");
        });
        run.select(0);
        run.capture("02-shards");
        move(pool.south());
        run.select(5);
        run.step("open inventory", 4, mc -> KeyMapping.click(mc.options.keyInventory.getKey()));
        run.until("inventory", 70, mc -> mc.screen instanceof InventoryScreen);
        craft("03-table",CRAFTING_TABLE,1,CHERRY_PLANKS,CHERRY_PLANKS,CHERRY_PLANKS,CHERRY_PLANKS);
        close();
        place(table,1,Blocks.CRAFTING_TABLE);
        use(table,5,1);
        run.until("workbench", 80, mc -> mc.screen instanceof CraftingScreen);
        craft("04-fire",CAMPFIRE,2,null,STICK,null,STICK,COAL,STICK,CHERRY_LOG,CHERRY_LOG,CHERRY_LOG);
        craft("05-heater",HEATER,3,null,FLOWER,null,CALCITE,CAMPFIRE,CALCITE,null,CALCITE,null);
        craft("06-tray",TRAY,4,COPPER_INGOT,CALCITE,COPPER_INGOT,CHERRY_PLANKS,CHERRY_PLANKS,CHERRY_PLANKS);
        close();
        mine(pool.below(),false);
        place(pool.below(),3,Block.byItem(HEATER));
        for (Direction d : new Direction[]{Direction.NORTH,Direction.WEST,Direction.EAST})
            place(pool.relative(d),6,Blocks.CHERRY_PLANKS);
        move(pool.south(2));
        place(pool.south(),6,Blocks.CHERRY_PLANKS);
        move(pool.south().above());
        place(pool,7,Blocks.WATER);
        place(tray,4,Block.byItem(TRAY));
        run.capture("07-pool");
        use(tray,0,.3125);
        run.verifyCue("seed");
        stage(1,3);
        run.capture("08-seed");
        run.until("bud", 1200, mc -> server(mc,p -> p.serverLevel().getGameTime() >= deadline));
        stage(2,3);
        run.capture("09-bud");
        run.until("ripe", 1200, mc -> server(mc,p -> p.serverLevel().getGameTime() >= deadline+900));
        stage(3,3);
        run.capture("10-ripe");
        if (sounding != null) sounding.chimes(tray);
        use(tray,5,.3125);
        run.verifyCue("harvest");
        stage(0,sounding == null ? 7 : 9);
        run.capture("11-harvest");
    }
}
