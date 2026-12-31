package test.local.absfield;

import static test.local.absfield.GeodeSurvey.*;
import static test.local.absfield.WildField.*;
import com.abyssredemption.absmod.garden.SpringCrystalTray;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Reproducible sight lines in a natural geode. All taps, mining and hotbar swaps are normal client inputs. */
final class SoundingTrial {
    private final WildField run;
    private final WildRoute route;

    SoundingTrial(WildField run, WildRoute route) {
        this.run = run;
        this.route = route;
    }

    private static int marks(ServerPlayer player) {
        int result = 0;
        for (var id : List.of("signal", "closer", "chord", "cradle", "cluster", "sow")) {
            var entry = player.server.getAdvancements().get(ResourceLocation.parse("absmod:progression/sounding/" + id));
            check(entry != null, "Missing " + id);
            result = result * 2 + (player.getAdvancements().getOrStartProgress(entry).isDone() ? 1 : 0);
        }
        return result;
    }

    private void progress(String step, int expected) {
        run.inspect(step, 3, player -> {
            int actual = marks(player);
            System.out.println("SOUND_MARK step=" + step + " bits=" + actual
                    + " tick=" + player.serverLevel().getGameTime());
            check(actual == expected, "Expected " + expected + " personal marks, got " + actual);
        });
    }

    private void tap(BlockPos at, Vec3 spot, String cue, String photo, int expected) {
        route.aim(at, spot, false);
        run.step("sound " + at, 8, mc -> {
            check(mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(at), "Target changed");
            run.cue = "-";
            System.out.println("SOUND_TAP name=" + photo + " block=" + pos(at)
                    + " at=" + pos(mc.player.blockPosition()) + " state=" + mc.level.getBlockState(at));
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.verifyCue(cue);
        progress(photo, expected);
        run.capture(photo);
    }

    private void floor(BlockPos feet, String cue, String name, int expected) {
        route.move(feet);
        tap(feet.below(), Vec3.atBottomCenterOf(feet), cue, name, expected);
    }

    private void swap(int index, int slot) {
        run.step("swap " + slot, 4, mc -> mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId,
                index, slot, ClickType.SWAP, mc.player));
    }

    void cave() {
        check(cluster.equals(new BlockPos(-338, 19, 1496)), "Seed changed");
        run.select(5);
        progress("start", 0);
        run.step("crouch", 4, mc -> mc.options.keyShift.setDown(true));
        run.until("shift seen", 80, mc -> server(mc, p -> p.isShiftKeyDown()
                && p.getMainHandItem().is(Items.COPPER_INGOT) && p.getOffhandItem().is(Items.STICK)));
        var first = new BlockPos(-362, 13, 1482);
        floor(first, "signal", "a01-signal", 32);
        run.step("same rock during cooldown", 1, mc -> {
            run.cue = "-";
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.verifyCue("-");
        run.step("wait to sample", 31, mc -> {});
        floor(new BlockPos(-356, 15, 1492), "closer", "a02-closer", 48);
        var basalt = new BlockPos(-334, 17, 1493);
        floor(basalt, "part", "a03-basalt", 48);
        tap(basalt.below(), Vec3.atBottomCenterOf(basalt), "part", "a04-repeat", 48);
        floor(new BlockPos(-334, 17, 1494), "part", "a05-calcite", 48);
        var inside = new BlockPos(-337, 18, 1496);
        run.inspect("no vision before", 3, p -> check(!p.hasEffect(MobEffects.NIGHT_VISION), "Unexpected effect"));
        floor(inside, "night", "a06-trio", 56);
        run.inspect("vision", 3, p -> {
            var effect = p.getEffect(MobEffects.NIGHT_VISION);
            check(effect != null && effect.getAmplifier() == 0 && effect.getDuration() >= 1760
                    && effect.getDuration() <= 1800, "Wrong night vision");
            System.out.println("SOUND_VISION remaining=" + effect.getDuration() + " tick=" + p.serverLevel().getGameTime());
        });
        tap(support, Vec3.atCenterOf(support), "bed", "a07-bed", 60);
        tap(cluster, target, "ripe", "a08-ripe", 62);
        run.inspect("materials", 2, p -> check(p.getInventory().countItem(Items.COPPER_INGOT) == 3
                && p.getInventory().countItem(Items.STICK) == 4 && p.getInventory().countItem(Items.AMETHYST_SHARD) == 0
                && p.serverLevel().getBlockState(cluster).is(Blocks.AMETHYST_CLUSTER), "Materials changed"));
        run.step("stand", 2, mc -> mc.options.keyShift.setDown(false));
        swap(16, 5);
        swap(17, 40);
        run.until("tools away", 90, mc -> server(mc, p -> !p.isShiftKeyDown() && p.getOffhandItem().isEmpty()
                && p.getInventory().getItem(5).isEmpty()));
        route.move(standing);
    }

    void chimes(BlockPos tray) {
        progress("sown", 63);
        swap(15, 4);
        run.select(4);
        run.until("ready with brush", 80, mc -> mc.player.getMainHandItem().is(Items.BRUSH));
        route.aim(tray, Vec3.atBottomCenterOf(tray).add(0, .3125, 0), true);
        run.capture("b00-center");
        click(tray, "wrong", 0);
        for (int i = 0; i < 3; i++) {
            final int notes = i;
            run.step("center", 4, mc -> {
                var state = mc.level.getBlockState(tray);
                check(state.getValue(SpringCrystalTray.NOTES) == notes, "Unexpected count");
                look(mc, Vec3.atBottomCenterOf(tray).add(0, .3125, 0));
            });
            run.capture("b1" + notes + "-pip");
            run.step("aim at edge", 3, mc -> {
                Direction rim = mc.level.getBlockState(tray).getValue(SpringCrystalTray.FACING);
                look(mc, Vec3.atBottomCenterOf(tray).add(.38 * rim.getStepX(), .3125, .38 * rim.getStepZ()));
                System.out.println("SOUND_RIM notes=" + notes + " facing=" + rim);
            });
            run.capture("b2" + notes + "-tap");
            click(tray, i < 2 ? "note" : "chime", i + 1);
        }
        run.capture("b30-full");
        run.step("hide", 2, mc -> mc.options.hideGui = true);
        run.capture("b31-hidden");
        run.step("show", 2, mc -> mc.options.hideGui = false);
        run.select(5);
        run.capture("b32-bare");
    }

    private static void look(Minecraft mc, Vec3 target) {
        var delta = target.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
    }

    private void click(BlockPos tray, String feedback, int total) {
        run.step("brush " + total, 2, mc -> {
            check(mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(tray)
                    && hit.getDirection() == Direction.UP, "Missed the rim");
            run.cue = "-";
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.verifyCue(feedback);
        run.inspect("wear " + total, 3, p -> {
            var brush = p.getMainHandItem();
            int notes = p.serverLevel().getBlockState(tray).getValue(SpringCrystalTray.NOTES);
            check(brush.is(Items.BRUSH) && notes == total && brush.getDamageValue() == total, "Brush changed");
            System.out.println("SOUND_BRUSH notes=" + notes + " wear=" + brush.getDamageValue());
        });
    }
}
