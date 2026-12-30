package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;
import static test.local.absfield.HeavyInputField.check;
import static test.local.absfield.HeavyInputField.trace;

import com.abyssredemption.absmod.client.BladeKeys;
import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Method;
import java.util.Arrays;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.settings.KeyModifier;

/** Dispatch into the game's keyboard and mouse handlers in this process. No OS keys, cursor or focus changes. */
final class InputBindings {
    static final int G = GLFW_KEY_G;
    static final int HEAVY = GLFW_KEY_F13, MENU = GLFW_KEY_F14, GUN = GLFW_KEY_F15;
    static final int SHARED = GLFW_KEY_F16;
    static final int SIDE = -5, LEFT = -1;
    enum Layout { DEFAULT, SPLIT, SHARED_KEY, MOUSE, UNBOUND, CONFLICT, CTRL_HEAVY, CTRL_ALL, CTRL_GUN, NO_FIRE }

    private final KeyMapping curio, fire;
    private final Method mouse;

    InputBindings(Minecraft mc, boolean guns, boolean reopen) throws ReflectiveOperationException {
        curio = find(mc, "key.curios.open.desc");
        fire = find(mc, "key.tacz.fire_select.desc");
        check(curio != null && (fire != null) == guns && find(mc, "key.absmod.heavy") == BladeKeys.HEAVY,
                "Unexpected controls");
        mouse = MouseHandler.class.getDeclaredMethod("onPress", long.class, int.class, int.class, int.class);
        mouse.setAccessible(true);
        int initial = reopen ? SHARED : G;
        check(matches(BladeKeys.HEAVY, initial) && matches(curio, initial) && (fire == null || matches(fire, initial)),
                "Changed initial mapping");
        check(matches(mc.options.keyAttack, LEFT) && matches(mc.options.keyInventory, GLFW_KEY_E), "Other controls changed");
        for (var key : mc.options.keyMappings) {
            if (key == curio || key == fire || key == BladeKeys.HEAVY) continue;
            for (int code : new int[] {G, HEAVY, MENU, GUN, SHARED, SIDE}) {
                check(!matches(key, code), "Unrelated control already uses test key " + code + " " + key.getName());
            }
        }
        report();
    }

    private static KeyMapping find(Minecraft mc, String name) {
        return Arrays.stream(mc.options.keyMappings).filter(k -> k.getName().equals(name)).findFirst().orElse(null);
    }

    private static InputConstants.Key key(int code) {
        if (code == 0) return InputConstants.UNKNOWN;
        return code < 0 ? InputConstants.Type.MOUSE.getOrCreate(-code - 1) : InputConstants.getKey(code, 0);
    }

    private static boolean matches(KeyMapping binding, int code) {
        return binding.getKey().equals(key(code)) && binding.getKeyModifier() == KeyModifier.NONE;
    }

    void report() {
        trace("BIND", "heavy=" + BladeKeys.HEAVY.saveString() + " curio=" + curio.saveString()
                + " fire=" + (fire == null ? "absent" : fire.saveString())
                + " modifiers=" + BladeKeys.HEAVY.getKeyModifier() + "," + curio.getKeyModifier()
                + "," + (fire == null ? "absent" : fire.getKeyModifier())
                + " heavyLabel=" + BladeKeys.HEAVY.getTranslatedKeyMessage().getString().replace(' ', '_')
                + " fireLabel=" + (fire == null ? "absent" : fire.getTranslatedKeyMessage().getString().replace(' ', '_')));
    }

    void change(Minecraft mc, Layout layout) {
        int shared = layout == Layout.MOUSE ? SIDE : SHARED;
        int heavy = switch (layout) {
            case DEFAULT, CTRL_HEAVY, CTRL_ALL, CTRL_GUN, NO_FIRE -> G;
            case SHARED_KEY, MOUSE -> shared;
            case SPLIT -> HEAVY;
            case UNBOUND -> 0;
            case CONFLICT -> GLFW_KEY_E;
        };
        int menu = switch (layout) {
            case DEFAULT, CTRL_HEAVY, CTRL_ALL, CTRL_GUN, NO_FIRE -> G;
            case SHARED_KEY, MOUSE -> shared;
            default -> MENU;
        };
        int gun = switch (layout) {
            case DEFAULT, CTRL_HEAVY, CTRL_ALL, CTRL_GUN -> G;
            case NO_FIRE -> 0;
            case SHARED_KEY, MOUSE -> shared;
            default -> GUN;
        };
        KeyMapping.releaseAll();
        var modifier = layout == Layout.CTRL_ALL ? KeyModifier.CONTROL : KeyModifier.NONE;
        BladeKeys.HEAVY.setKeyModifierAndCode(layout == Layout.CTRL_HEAVY ? KeyModifier.CONTROL : modifier, key(heavy));
        curio.setKeyModifierAndCode(modifier, key(menu));
        if (fire != null) fire.setKeyModifierAndCode(layout == Layout.CTRL_GUN ? KeyModifier.CONTROL : modifier, key(gun));
        KeyMapping.resetMapping();
        mc.options.save();
        report();
    }

    void input(Minecraft mc, int code, int action) throws ReflectiveOperationException {
        int mods = switch (HeavyInputField.heldModifier) {
            case GLFW_KEY_LEFT_CONTROL -> GLFW_MOD_CONTROL;
            case GLFW_KEY_LEFT_SHIFT -> GLFW_MOD_SHIFT;
            default -> 0;
        };
        trace("INPUT", "code=" + code + " action=" + action + " slot=" + mc.player.getInventory().selected
                + " mods=" + mods + " screen=" + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName()));
        if (code < 0) {
            mouse.invoke(mc.mouseHandler, mc.getWindow().getWindow(), -code - 1, action, mods);
        } else {
            mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), code, 0, action, mods);
        }
    }

    void chord(Minecraft mc, int modifier, boolean keepPrimary) throws ReflectiveOperationException {
        check(!Screen.hasControlDown() && !Screen.hasShiftDown(), "Unexpected external modifier");
        HeavyInputField.heldModifier = modifier;
        try {
            input(mc, modifier, GLFW_PRESS);
            check(Screen.hasControlDown() == (modifier == GLFW_KEY_LEFT_CONTROL)
                    && Screen.hasShiftDown() == (modifier == GLFW_KEY_LEFT_SHIFT), "Missing held state");
            input(mc, G, GLFW_PRESS);
            if (!keepPrimary) input(mc, G, GLFW_RELEASE);
        } finally {
            HeavyInputField.heldModifier = 0;
            input(mc, modifier, GLFW_RELEASE);
        }
        check(!Screen.hasControlDown() && !Screen.hasShiftDown(), "Modifier still active");
    }

    void tap(Minecraft mc, int code) throws ReflectiveOperationException {
        input(mc, code, GLFW_PRESS);
        input(mc, code, GLFW_RELEASE);
    }
}
