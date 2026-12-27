package test.local.absfield;

import static test.local.absfield.GuardField.check;
import static test.local.absfield.GuardLedger.HOME;

import com.abyssredemption.absmod.client.MineralStepHud;
import com.abyssredemption.absmod.client.MineralStepInput;
import com.abyssredemption.absmod.client.MineralStepScreen;
import com.abyssredemption.absmod.growth.MineralStep;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.survey.FieldTemper;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;

/** Earn the Overworld mark through a real break and kill in a controlled natural-flag ore fixture. */
final class GuardCalibration {
    private static final BlockPos NODE = HOME.south(2);
    private final GuardField run;
    private int started, duration;

    GuardCalibration(GuardField run) { this.run = run; }

    void calibrate(GuardRoute route) {
        run.slot(7);
        run.act("begin dawn trial", 6, mc -> {
            check(mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS
                    && mc.player.getOffhandItem().is(GuardLedger.item("vein_lens").getItem()), "Expected trial lens");
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.act("release trial", 7, GuardField::release);
        phase(FieldTemper.Phase.SEARCH);
        mine("dawn_opal_ore");
        phase(FieldTemper.Phase.DEFEAT);
        run.slot(0);
        route.kill("trial", false);
        phase(FieldTemper.Phase.RETURN);
        run.act("settle", 27, mc -> mc.options.keyShift.setDown(true));
        run.act("release trial", 12, GuardField::release);
        run.step("verify trial and leave empty swap slot", 3, p -> {
            var goal = p.server.getAdvancements().get(GuardLedger.id("progression/field_temper/overworld"));
            check(FieldTemper.snapshot(p) == null && goal != null && p.getAdvancements().getOrStartProgress(goal).isDone(),
                    "Actual Overworld field calibration required");
            var inv = p.getInventory();
            if (!inv.getItem(4).isEmpty()) {
                check(inv.getItem(17).isEmpty(), "No room for the sample");
                inv.setItem(17, inv.removeItemNoUpdate(4));
                p.inventoryMenu.broadcastFullState();
            }
        });
    }

    void swap(int slot) {
        run.slot(slot);
        run.act("swap " + slot, 6, mc -> KeyMapping.click(mc.options.keySwapOffhand.getKey()));
    }

    void dawn() {
        swap(5);
        run.slot(7);
        run.act("open step picker", 4, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("picker available", mc -> mc.screen instanceof MineralStepScreen s
                && s.getMenu().canSelect(MineralStep.DAWN));
        run.act("choose dawn", 3, mc ->
                check(mc.screen.keyPressed(GLFW.GLFW_KEY_1, 0, 0), "No dawn binding"));
        run.until("palette ready", mc -> MineralStepHud.mode() == 1
                && ((MineralStepScreen)mc.screen).getMenu().selected() == MineralStep.DAWN);
        run.act("escape picker", 4, mc -> mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        run.until("closed picker", mc -> mc.screen == null);
        swap(5);
        run.slot(0);
        run.step("night and sky", 18, p -> {
            check(p.onGround() && p.getOffhandItem().isEmpty() && p.serverLevel().canSeeSky(p.blockPosition().above())
                    && MineralSteps.selected(p) == MineralStep.DAWN, "Missing step or sky");
            p.serverLevel().setDayTime(16000);
        });
        run.act("step key down", 0, mc -> mc.keyboardHandler.keyPress(mc.getWindow().getWindow(),
                MineralStepInput.KEY.getKey().getValue(), 0, GLFW.GLFW_PRESS, 0));
        run.act("step key up", 0, mc -> mc.keyboardHandler.keyPress(mc.getWindow().getWindow(),
                MineralStepInput.KEY.getKey().getValue(), 0, GLFW.GLFW_RELEASE, 0));
        run.until("step drift ends", mc -> MineralStepHud.cooldown() > 85 && MineralStepHud.cooldown() < 108
                && mc.player.onGround() && mc.player.getDeltaMovement().horizontalDistance() < .02);
        run.step("confirmed dawn", 0, p -> {
            var move = MineralSteps.snapshot(p);
            check(move.mode() == 1 && move.durationTicks() > 25 && p.getZ() - HOME.getZ() > 1.1, "Missed dawn");
            System.out.println("GUARD_STEP tick=" + (GuardLedger.time(p) + move.cooldownTicks() - 120));
        });
    }

    private void phase(FieldTemper.Phase step) {
        run.step("check " + step, 1, p -> {
            var state = FieldTemper.snapshot(p);
            check(state != null && state.phase() == step && state.holdingLens(), "Wrong trial stage " + state);
            System.out.println("GUARD_TRIAL " + state.ore() + " " + step);
        });
    }

    private void mine(String path) {
        run.slot(6);
        run.step("break " + path, 0, p -> {
            var level = p.serverLevel();
            var ore = BuiltInRegistries.BLOCK.get(GuardLedger.id(path));
            var state = ore.defaultBlockState().setValue(VeinOreBlock.NATURAL, true);
            check(p.onGround() && p.canInteractWithBlock(NODE, 0) && level.isEmptyBlock(NODE)
                    && p.getMainHandItem().is(Items.DIAMOND_PICKAXE)
                    && level.setBlockAndUpdate(NODE, state) && p.hasCorrectToolForDrops(state, level, NODE), "Sample " + path);
            started = p.server.getTickCount();
            duration = (int) Math.ceil(1.0 / state.getDestroyProgress(p, level, NODE)) + 1;
            check(duration > 0 && duration < 150, "Sample duration");
            p.gameMode.handleBlockBreakAction(NODE, Action.START_DESTROY_BLOCK, Direction.NORTH, level.getMaxBuildHeight(), 0);
        });
        run.until("stop mining", mc -> {
            var game = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            return game.submit(() -> {
                if (game.getTickCount() - started < duration) return false;
                var p = game.getPlayerList().getPlayer(id);
                var level = p.serverLevel();
                if (!level.isEmptyBlock(NODE)) p.gameMode.handleBlockBreakAction(NODE, Action.STOP_DESTROY_BLOCK,
                        Direction.NORTH, level.getMaxBuildHeight(), 0);
                check(level.isEmptyBlock(NODE), "Break did not finish");
                System.out.println("GUARD_MINE " + path + " natural=true ticks=" + (game.getTickCount() - started));
                return true;
            }).join();
        });
        run.act("confirm harvest", 24, mc -> check(mc.screen == null, "Unexpected screen"));
    }
}
