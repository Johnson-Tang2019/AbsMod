package test.local.absfield;

import static test.local.absfield.PatrolField.check;
import static test.local.absfield.PatrolField.server;

import com.abyssredemption.absmod.client.FieldTemperHud;
import com.abyssredemption.absmod.survey.FieldTemper;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** Exercise the real client key handler in a disposable 320 x 240 GUI. Never set or read the private folded flag. */
final class FieldTemperHudProbe {
    private static final int FOLD_KEY = GLFW.GLFW_KEY_F24;
    private final PatrolField run;
    private int deadline;
    private int previous = FieldTemper.LIMIT_TICKS + 1;

    FieldTemperHudProbe(PatrolField run) {
        this.run = run;
    }

    void schedule() {
        run.act("bind field HUD", 2, mc -> {
            check(FieldTemperHud.FOLD.isUnbound(), "Expected an unbound fold key in the clean profile");
            var key = InputConstants.getKey(FOLD_KEY, 0);
            boolean registered = false;
            for (var mapping : mc.options.keyMappings) {
                if (mapping == FieldTemperHud.FOLD) registered = true;
                check(!mapping.getKey().equals(key), "F24 already assigned to " + mapping.getName());
            }
            check(registered, "Field fold action missing from Controls");
            FieldTemperHud.FOLD.setKey(key);
            KeyMapping.resetMapping();
            state(mc, false, false);
            server(mc, player -> {
                var trial = FieldTemper.snapshot(player);
                check(trial != null && trial.phase() == FieldTemper.Phase.SEARCH, "Trial missing before fold");
                deadline = player.server.getTickCount() + trial.remainingTicks();
            });
            System.out.println("CAL_HUD_BIND F24 320x240");
        });
        press("fold", FOLD_KEY, false, false);
        capture("hud-01-folded", false, false);
        press("debug-on", GLFW.GLFW_KEY_F3, false, false);
        press("debug-fold", FOLD_KEY, true, false);
        capture("hud-02-debug", true, false);
        press("debug-off", GLFW.GLFW_KEY_F3, true, false);
        capture("hud-03-after-debug", false, false);
        press("hide-on", GLFW.GLFW_KEY_F1, false, false);
        press("hidden-fold", FOLD_KEY, false, true);
        capture("hud-04-hidden", false, true);
        press("hide-off", GLFW.GLFW_KEY_F1, false, true);
        capture("hud-05-after-hide", false, false);
        press("expand", FOLD_KEY, false, false);
        capture("hud-06-expanded", false, false);
        run.act("restore field HUD", 1, mc -> {
            state(mc, false, false);
            check(!FieldTemperHud.FOLD.isDown(), "Fold key left pressed");
            FieldTemperHud.FOLD.setKey(InputConstants.UNKNOWN);
            KeyMapping.resetMapping();
            check(FieldTemperHud.FOLD.isUnbound(), "Failed to restore default binding");
            System.out.println("CAL_HUD_RESTORED unbound");
        });
    }

    private static void state(Minecraft mc, boolean debug, boolean hidden) {
        check(mc.getWindow().getGuiScaledWidth() == 320 && mc.getWindow().getGuiScaledHeight() == 240,
                "Expected 960x720, GUI scale 3");
        check(mc.isWindowActive() && mc.screen == null && mc.getOverlay() == null && FieldTemperHud.active(),
                "No live field card or input focus");
        check(mc.getDebugOverlay().showDebugScreen() == debug && mc.options.hideGui == hidden,
                "Wrong F3/F1 state " + debug + "/" + hidden);
    }

    private void press(String label, int key, boolean debug, boolean hidden) {
        run.act("field key " + label, 3, mc -> {
            state(mc, debug, hidden);
            long window = mc.getWindow().getWindow();
            mc.keyboardHandler.keyPress(window, key, 0, GLFW.GLFW_PRESS, 0);
            boolean received = key != FOLD_KEY || FieldTemperHud.FOLD.isDown();
            mc.keyboardHandler.keyPress(window, key, 0, GLFW.GLFW_RELEASE, 0);
            check(received && !FieldTemperHud.FOLD.isDown(), "Fold press/release missed " + label);
            state(mc, debug ^ (key == GLFW.GLFW_KEY_F3), hidden ^ (key == GLFW.GLFW_KEY_F1));
            System.out.println("CAL_HUD_KEY " + label + " key=" + key);
        });
    }

    private void capture(String label, boolean debug, boolean hidden) {
        run.act("check field HUD " + label, 0, mc -> {
            state(mc, debug, hidden);
            server(mc, player -> {
                var trial = FieldTemper.snapshot(player);
                int tick = player.server.getTickCount();
                check(trial != null && trial.phase() == FieldTemper.Phase.SEARCH
                        && trial.remainingTicks() > 0 && trial.remainingTicks() < previous
                        && tick + trial.remainingTicks() == deadline, "Fold paused or restarted the trial");
                previous = trial.remainingTicks();
                System.out.println("CAL_HUD_STATE " + label + " debug=" + debug + " hidden=" + hidden
                        + " tick=" + tick + " remaining=" + previous);
            });
        });
        run.photo(label);
    }
}
