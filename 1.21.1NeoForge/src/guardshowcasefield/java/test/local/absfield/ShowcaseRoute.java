package test.local.absfield;

import static test.local.absfield.GuardShowcaseField.check;
import static test.local.absfield.GuardShowcaseField.server;

import com.abyssredemption.absmod.client.BladeCalibration;
import com.abyssredemption.absmod.client.BladeCalibrationScreen;
import com.abyssredemption.absmod.client.ListeningGuardView;
import com.abyssredemption.absmod.client.MineralStepHud;
import com.abyssredemption.absmod.client.MineralStepInput;
import com.abyssredemption.absmod.client.MineralStepScreen;
import com.abyssredemption.absmod.client.animation.BladeFraming;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.growth.MineralStep;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.survey.FieldTemper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;

/** Real client inputs for the field trial, calibration screen, step, blade guard, and response. */
final class ShowcaseRoute {
    private static final BladeFraming LOOK = new BladeFraming(-6, 10, 18, 12, true);
    private final GuardShowcaseField run;
    private final ShowcaseCombat combat;

    ShowcaseRoute(GuardShowcaseField run, ShowcaseCombat combat) {
        this.run = run;
        this.combat = combat;
    }

    void schedule() {
        run.step("setup", 28, combat::setup);
        run.until("land", mc -> mc.player.onGround() && mc.player.blockPosition().equals(ShowcaseCombat.HOME));
        trial();
        picker();
        framing();
        run.film(true);
        press("step", MineralStepInput.KEY);
        run.until("land step", mc -> MineralStepHud.cooldown() > 85 && MineralStepHud.cooldown() < 108
                && mc.player.onGround() && mc.player.getDeltaMovement().horizontalDistance() < .02);
        run.step("post-step foe", 4, p -> {
            check(MineralSteps.snapshot(p).durationTicks() > 22 && p.getZ() - ShowcaseCombat.HOME.getZ() > 1.1
                    && p.getOffhandItem().isEmpty(), "No usable dawn step");
            combat.opponent(p);
        });
        aim();
        run.act("listen", 0, mc -> {
            mc.options.keyUse.setDown(true);
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.act("release", 0, mc -> mc.options.keyUse.setDown(false));
        run.until("yield", mc -> ListeningGuardView.answer() > 0 && ListeningGuardView.answer() <= 52);
        kill(2);
        run.until("settled", mc -> BladeMotionPlayer.pose(mc.player, 0) == null
                && ListeningGuardView.answer() == 0 && ListeningGuardView.cooldown() == 0);
        run.act("carry", 8, mc -> check(BladeCalibration.framing(mc, mc.player, mc.player.getMainHandItem(), null)
                .equals(LOOK), "Calibration lost"));
        run.film(false);
    }

    private void aim() {
        run.until("aim at husk", mc -> mc.hitResult instanceof EntityHitResult target
                && target.getEntity().getId() == combat.id());
    }

    private void kill(int count) {
        aim();
        run.act("attack " + count, 2, mc -> mc.options.keyAttack.setDown(true));
        run.act("release " + count, 9, mc -> mc.options.keyAttack.setDown(false));
        run.step("credits " + count, 0, p -> combat.verifyKill(p, count));
    }

    private void press(String name, KeyMapping key) {
        run.act(name + " down", 0, mc -> mc.keyboardHandler.keyPress(mc.getWindow().getWindow(),
                key.getKey().getValue(), 0, GLFW.GLFW_PRESS, 0));
        run.act(name + " up", 0, mc -> mc.keyboardHandler.keyPress(mc.getWindow().getWindow(),
                key.getKey().getValue(), 0, GLFW.GLFW_RELEASE, 0));
    }

    private void phase(FieldTemper.Phase expected) {
        run.step("field " + expected, 2, p -> {
            var state = FieldTemper.snapshot(p);
            check(state != null && state.phase() == expected && state.holdingLens(), "Trial phase " + state);
        });
    }

    private void trial() {
        run.slot(7);
        run.act("start trial", 10, mc -> {
            check(mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS, "Aim above deck");
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        phase(FieldTemper.Phase.SEARCH);
        run.slot(6);
        run.step("begin sample", 0, combat::beginSample);
        run.until("harvest", mc -> server(mc, combat::endSample));
        run.act("settle sample", 24, mc -> {});
        phase(FieldTemper.Phase.DEFEAT);
        run.slot(0);
        run.step("trial foe", 4, combat::opponent);
        kill(1);
        phase(FieldTemper.Phase.RETURN);
        run.act("crouch", 27, mc -> mc.options.keyShift.setDown(true));
        run.act("stand up", 12, mc -> mc.options.keyShift.setDown(false));
        run.step("trial mark", 3, p -> {
            var goal = p.server.getAdvancements().get(ShowcaseCombat.id("progression/field_temper/overworld"));
            check(FieldTemper.snapshot(p) == null && goal != null && p.getAdvancements().getOrStartProgress(goal).isDone(),
                    "No genuine Overworld mark");
            if (!p.getInventory().getItem(4).isEmpty()) {
                check(p.getInventory().getItem(17).isEmpty(), "No room for sample");
                p.getInventory().setItem(17, p.getInventory().removeItemNoUpdate(4));
                p.inventoryMenu.broadcastFullState();
            }
        });
    }

    private void swap(int index) {
        run.slot(index);
        run.act("swap " + index, 7, mc -> KeyMapping.click(mc.options.keySwapOffhand.getKey()));
    }

    private void picker() {
        swap(5);
        run.slot(7);
        run.act("open step", 5, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("step ready", mc -> mc.screen instanceof MineralStepScreen s && s.getMenu().canSelect(MineralStep.DAWN));
        run.act("choose dawn", 4, mc -> check(mc.screen.keyPressed(GLFW.GLFW_KEY_1, 0, 0), "Dawn key"));
        run.until("dawn active", mc -> MineralStepHud.mode() == 1 && mc.screen instanceof MineralStepScreen s
                && s.getMenu().selected() == MineralStep.DAWN);
        run.act("leave picker", 4, mc -> mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        run.until("free", mc -> mc.screen == null);
        swap(4);
        run.slot(0);
        run.act("settle light", 68, mc -> {
            check(mc.player.getOffhandItem().isEmpty() && mc.player.getMainArm() == run.arm, "Initial hand");
            mc.options.broadcastOptions();
        });
    }

    private void framing() {
        run.photo("01-default");
        press("open calibration", BladeCalibration.KEY);
        run.until("calibration ready", mc -> mc.screen instanceof BladeCalibrationScreen);
        run.act("set sliders", 8, mc -> {
            var screen = (BladeCalibrationScreen) mc.screen;
            check(screen.preview().equals(BladeFraming.DEFAULT), "Not a fresh calibration");
            int n = 0;
            for (int change : new int[]{-6, 10, 18, 12}) {
                check(screen.keyPressed(GLFW.GLFW_KEY_1 + n++, 0, 0), "Slider focus");
                for (int i = 0; i < Math.abs(change); ++i)
                    check(screen.keyPressed(change < 0 ? GLFW.GLFW_KEY_LEFT : GLFW.GLFW_KEY_RIGHT, 0, 0), "Slider step");
            }
            check(screen.preview().equals(LOOK), "Actual slider preview " + screen.preview());
        });
        run.photo("02-framing");
        run.act("save", 6, mc -> {
            var screen = (BladeCalibrationScreen) mc.screen;
            int x = run.arm == HumanoidArm.RIGHT ? 8 : screen.width - 154;
            check(screen.mouseClicked(x + 107, (screen.height - 208) / 2 + 189, 0), "No save click");
        });
        run.act("hold after saving", 68, mc -> check(mc.screen == null
                && BladeCalibration.framing(mc, mc.player, mc.player.getMainHandItem(), null).equals(LOOK),
                "Preview was not committed"));
        run.photo("03-calibrated");
    }
}
