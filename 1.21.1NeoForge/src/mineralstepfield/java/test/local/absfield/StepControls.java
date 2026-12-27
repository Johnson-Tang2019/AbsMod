package test.local.absfield;

import static test.local.absfield.MineralStepField.check;

import com.abyssredemption.absmod.client.MineralStepHud;
import com.abyssredemption.absmod.client.MineralStepInput;
import com.abyssredemption.absmod.client.MineralStepScreen;
import com.abyssredemption.absmod.growth.MineralStep;
import com.abyssredemption.absmod.growth.MineralStepMenu;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.TreeSet;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;

/** Exercise real menu buttons, shortcut keys and the game's keyboard handler. */
final class StepControls {
    private final MineralStepField run;
    private int stale;

    StepControls(MineralStepField run) { this.run = run; }

    /** Observe only the step binding, its collisions and unassigned letters in this test instance. */
    static void bindings(Minecraft mc) {
        var step = MineralStepInput.KEY;
        var actual = step.getKey();
        var same = new TreeSet<String>();
        StringBuilder free = new StringBuilder("ABCDEFGHIJKLMNOPQRSTUVWXYZ");
        boolean registered = false;
        for (var key : mc.options.keyMappings) {
            if (key == step) registered = true;
            else if (key.getKey().equals(actual)) same.add(key.getName());
            var code = key.getKey();
            if (code.getType() == InputConstants.Type.KEYSYM && code.getValue() >= GLFW.GLFW_KEY_A
                    && code.getValue() <= GLFW.GLFW_KEY_Z) {
                int i = free.indexOf(Character.toString((char) code.getValue()));
                if (i >= 0) free.deleteCharAt(i);
            }
        }
        check(registered && !step.isUnbound() && actual.getType() == InputConstants.Type.KEYSYM, "No keyboard step binding");
        boolean vanilla = mc.options.keyLoadHotbarActivator.getKey().equals(actual);
        check(vanilla == same.contains(mc.options.keyLoadHotbarActivator.getName()), "Unexpected load-hotbar mapping");
        System.out.println("STEP_KEYS default=" + step.getDefaultKey().getName() + " current=" + actual.getName()
                + " loadHotbar=" + vanilla + " conflicts=" + String.join(",", same) + " free=" + free);
    }

    static void key(Minecraft mc, boolean down) {
        check(mc.screen == null && mc.isWindowActive() && !mc.isPaused(), "Expected live keyboard input");
        mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), MineralStepInput.KEY.getKey().getValue(), 0,
                down ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE, 0);
        check(MineralStepInput.KEY.isDown() == down, "Missing step press or release");
    }

    private static MineralStepScreen menu(Minecraft mc) {
        var s = (MineralStepScreen) mc.screen;
        check(s.getXSize() == 306 && s.getYSize() == 226 && s.getGuiLeft() >= 0 && s.getGuiTop() >= 0
                && s.getGuiLeft() + 306 <= s.width && s.getGuiTop() + 226 <= s.height, "Clipped step menu");
        return s;
    }

    private static int x(int mode) { return mode == 0 ? 51 : 260; }
    private static int y(int mode) { return mode == 0 ? 206 : 30 + mode * 38; }

    private static void rows(Minecraft mc, String label, int selected, int mask) {
        var screen = menu(mc);
        var menu = screen.getMenu();
        check(menu.selected().id() == selected && !menu.fallback() && menu.writable() && !menu.exhausted()
                && MineralStepHud.mode() == selected, "Selection or HUD mismatch " + label);
        for (var mode : MineralStep.values()) {
            int n = mode.id();
            boolean unlocked = n == 0 || (mask & (1 << (n - 1))) != 0;
            boolean enabled = unlocked && n != selected;
            int mx = screen.getGuiLeft() + x(n), my = screen.getGuiTop() + y(n);
            var button = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b -> b.visible && b.getX() <= mx && mx < b.getX() + b.getWidth()
                            && b.getY() <= my && my < b.getY() + b.getHeight()).findFirst().orElseThrow();
            var key = n == 0 ? "disable" : enabled ? "select" : unlocked ? "using" : "locked";
            check(menu.available(mode) && menu.unlocked(mode) == unlocked && menu.canSelect(mode) == enabled
                    && button.active == enabled && !button.getMessage().getString().contains(".absmod.")
                    && button.getMessage().getString().equals(Component.translatable("mineral_step.absmod." + key).getString()),
                    "Wrong row " + label + "/" + mode);
        }
        System.out.println("STEP_MENU " + label + " selected=" + selected + " mask=" + mask);
    }

    void open(String name, int selected, int mask) {
        run.slot(7);
        run.act("open " + name, 4, mc -> {
            check(mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS && !mc.player.isShiftKeyDown()
                    && mc.player.getOffhandItem().is(StepLedger.item(StepLedger.FILE)), "Expected air and offhand file");
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.until("step menu " + name, mc -> mc.screen instanceof MineralStepScreen screen
                && screen.getMenu().available(MineralStep.TIDE) && screen.getMenu().selected().id() == selected);
        run.act("read " + name, 2, mc -> rows(mc, name, selected, mask));
        run.photo(name);
    }

    void locked() {
        run.act("locked click and button request", 7, mc -> {
            var screen = menu(mc);
            screen.mouseClicked(screen.getGuiLeft() + x(1), screen.getGuiTop() + y(1), 0);
            screen.mouseReleased(screen.getGuiLeft() + x(1), screen.getGuiTop() + y(1), 0);
            var menu = screen.getMenu();
            mc.gameMode.handleInventoryButtonClick(menu.containerId, menu.action(MineralStep.DAWN));
        });
        run.act("verify locked", 1, mc -> rows(mc, "rejected", 0, 0));
        run.step("locked server state", 1, p -> check(MineralSteps.selected(p) == MineralStep.OFF, "Locked style equipped"));
    }

    void choose(String name, int style, boolean mouse) {
        run.act("select " + name, 4, mc -> {
            var screen = menu(mc);
            var mode = MineralStep.byId(style);
            check(screen.getMenu().canSelect(mode), "Not selectable " + mode);
            stale = screen.getMenu().action(MineralStep.OFF);
            if (mouse) {
                int mx = screen.getGuiLeft() + x(style), my = screen.getGuiTop() + y(style);
                check(screen.mouseClicked(mx, my, 0), "Inactive style button");
                screen.mouseReleased(mx, my, 0);
            } else check(screen.keyPressed(GLFW.GLFW_KEY_0 + style, 0, 0), "Missing shortcut " + style);
        });
        run.until("palette " + name, mc -> menu(mc).getMenu().selected().id() == style && MineralStepHud.mode() == style);
        if (name.equals("05-dawn")) {
            run.act("late menu action", 5, mc -> {
                var menu = menu(mc).getMenu();
                check(stale != menu.action(MineralStep.OFF), "Revision not advanced");
                mc.gameMode.handleInventoryButtonClick(menu.containerId, stale);
            });
        }
        run.act("verify menu " + name, 1, mc -> rows(mc, name, style, 7));
        run.step("verify selected " + name, 1, p -> check(p.containerMenu instanceof MineralStepMenu
                && MineralSteps.selected(p).id() == style && MineralSteps.snapshot(p).durationTicks() == 0, "Choice not applied"));
        run.photo(name);
    }

    void close() {
        run.act("escape step menu", 4, mc -> menu(mc).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        run.until("close", mc -> mc.screen == null);
    }
}
