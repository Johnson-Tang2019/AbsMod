package test.local.absfield;

import static test.local.absfield.SpringTrayField.check;
import static test.local.absfield.TrayShore.*;

import com.abyssredemption.absmod.garden.SpringCrystalTray;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Use a live crosshair and the vanilla input mappings, including long press and failed taps. */
final class TrayInputs {
    private final SpringTrayField run;
    private Vec3 expected;
    private Direction edge;
    private int pressedAt;

    TrayInputs(SpringTrayField run) { this.run = run; }

    private static void point(Minecraft mc, Vec3 target) {
        var direction = target.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float)Math.toDegrees(Math.atan2(-direction.x, direction.z)));
        mc.player.setXRot((float)-Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance())));
    }

    private void aim(BlockPos pos, double top, String side) {
        run.step("aim " + side, 3, mc -> {
            edge = switch (side) {
                case "correct", "wrong" -> {
                    var value = mc.level.getBlockState(pos).getValue(SpringCrystalTray.FACING);
                    yield side.equals("wrong") ? value.getOpposite() : value;
                }
                case "front" -> Direction.SOUTH;
                default -> Direction.UP;
            };
            expected = new Vec3(pos.getX() + .5 + edge.getStepX() * .375, pos.getY() + top,
                    pos.getZ() + .5 + edge.getStepZ() * .375);
            point(mc, expected);
        });
        run.until("crosshair " + side + " " + pos, 60, mc -> mc.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos) && hit.getDirection() == Direction.UP
                && hit.getLocation().distanceTo(expected) < .025);
    }

    static void click(Minecraft mc, int index, int mouse) {
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, index, mouse, ClickType.PICKUP, mc.player);
    }

    void openTable() {
        aim(TABLE, 1, "table");
        run.step("open table", 4, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("crafting screen", 90, mc -> mc.screen instanceof CraftingScreen);
    }

    void craft() {
        run.select(0);
        openTable();
        int[] source = {10, 11, 10, 12, 12, 12};
        for (int batch = 1; batch <= 2; batch++) {
            for (int index = 0; index < source.length; index++) {
                int from = source[index], to = index + 1;
                run.step("place ingredient " + to, 3, mc -> {
                    var menu = mc.player.containerMenu;
                    check(menu.getCarried().isEmpty() && menu.getSlot(from).hasItem() && !menu.getSlot(to).hasItem(),
                            "Unexpected recipe contents");
                    click(mc, from, 0);
                    click(mc, to, 1);
                    if (!menu.getCarried().isEmpty()) click(mc, from, 0);
                });
            }
            run.until("recipe result", 60, mc -> {
                var tray = mc.player.containerMenu.getSlot(0).getItem();
                return tray.is(item(TRAY)) && tray.getCount() == 1;
            });
            if (batch == 1) run.capture("01-recipe");
            run.step("take tray", 4, mc -> {
                click(mc, 0, 0);
                click(mc, 38, 0);
            });
            int count = batch;
            run.inspect("consumed ingredients", 8, p -> {
                var bag = p.getInventory();
                int left = 2 - count;
                for (int i = 0; i <= 9; ++i) check(!p.containerMenu.getSlot(i).hasItem(), "Unused material " + i);
                check(p.containerMenu.getCarried().isEmpty() && bag.getItem(1).is(item(TRAY))
                        && bag.getItem(1).getCount() == count && bag.countItem(Items.COPPER_INGOT) == 2 * left
                        && bag.countItem(Items.CALCITE) == left && bag.countItem(Items.CHERRY_PLANKS) == 3 * left,
                        "Unexpected recipe balance");
                System.out.println("TRAY_CRAFT count=" + count + " copper=" + left * 2 + " calcite=" + left
                        + " planks=" + left * 3);
            });
        }
        run.step("close workbench", 5, mc -> mc.screen.onClose());
        run.select(1);
        for (var pos : List.of(A, B)) {
            aim(pos.below(), 1, "floor");
            run.step("place tray", 6, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
            run.until("placed tray", 60, mc -> mc.level.getBlockState(pos).getBlock() instanceof SpringCrystalTray);
            run.inspect("check placement", 5, p -> {
                var state = p.serverLevel().getBlockState(pos);
                check(stage(p.serverLevel(), pos) == 0 && state.getValue(SpringCrystalTray.NOTES) == 0
                        && !state.getValue(SpringCrystalTray.TINTED) && plain(p, item(TRAY)) == (pos.equals(A) ? 1 : 0),
                        "Unexpected placement");
                signal(p.serverLevel(), pos, "place");
                System.out.println("TRAY_PLACE x=" + pos.getX());
            });
        }
        run.capture("02-shore");
    }

    void touch(BlockPos pos, int slot, String point, String hint) {
        run.select(slot);
        aim(pos, .3125, point);
        run.step("use " + point, 5, mc -> {
            var hit = (BlockHitResult) mc.hitResult;
            var location = hit.getLocation().subtract(pos.getCenter());
            check(hit.getBlockPos().equals(pos) && hit.getLocation().distanceTo(expected) < .025, "Moved crosshair");
            System.out.println("TRAY_USE x=" + pos.getX() + " slot=" + slot + " edge=" + edge
                    + " dx=" + location.x + " dz=" + location.z + " target=" + point);
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.verifyCue(hint);
    }

    void hold(BlockPos pos) {
        run.select(0);
        aim(pos, .3125, "hold");
        run.step("hold use", 4, mc -> {
            pressedAt = mc.player.tickCount;
            mc.options.keyUse.setDown(true);
            System.out.println("TRAY_PRESS x=" + pos.getX() + " tick=" + pressedAt);
        });
        run.step("release use", 19, mc -> {
            check(mc.options.keyUse.isDown(), "Interrupted hold");
            mc.options.keyUse.setDown(false);
            System.out.println("TRAY_RELEASE x=" + pos.getX() + " tick=" + mc.player.tickCount
                    + " elapsed=" + (mc.player.tickCount - pressedAt));
        });
        run.verifyCue("empty");
    }

    void mine(BlockPos pos) {
        mine(pos, false);
    }

    void mine(BlockPos pos, boolean cluster) {
        run.select(8);
        aim(pos, cluster ? .4375 : .3125, "break");
        if (cluster) run.capture("00-cluster");
        run.step("mine", 5, mc -> {
            mc.options.keyAttack.setDown(true);
            KeyMapping.click(mc.options.keyAttack.getKey());
        });
        run.until("removed block", 140, mc -> mc.level.isEmptyBlock(pos));
        run.step("release attack", 1, mc -> mc.options.keyAttack.setDown(false));
    }

    void replace(BlockPos pos) {
        run.select(0);
        aim(pos.below(), 1, "floor");
        run.step("place recovered tray", 5, mc -> {
            check(mc.player.getMainHandItem().is(item(TRAY)), "Missing recovered tray");
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.until("replaced tray", 60, mc -> mc.level.getBlockState(pos).getBlock() instanceof SpringCrystalTray);
    }
}
