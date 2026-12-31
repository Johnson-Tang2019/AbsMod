package com.abyssredemption.absmod.client;

import javax.annotation.Nullable;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/** NeoForge key mapping guard for the ordinary guide, its index and its child screens. */
final class GuideShortcut {
    private GuideShortcut() {}

    static boolean available(Screen owner, @Nullable EditBox search, int key, int scan, int modifiers) {
        var mc = Minecraft.getInstance();
        if (owner == null || mc.screen != owner) return false;
        var focus = owner.getFocused();
        if (!accepts(Minecraft.ON_OSX, modifiers, Screen.hasControlDown(), Screen.hasAltDown() || Screen.hasShiftDown(),
                focus == null || focus instanceof Button || focus == search)) return false;
        for (var mapping : mc.options.keyMappings) {
            if (!mapping.matches(key, scan)) continue;
            if (conflict(mapping, mc.options.keySwapOffhand)) return false;
        }
        return true;
    }

    static boolean accepts(boolean mac, int modifiers, boolean held, boolean extra, boolean focusAllowed) {
        int required = mac ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL;
        int others = GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_ALT | (mac ? GLFW.GLFW_MOD_CONTROL : GLFW.GLFW_MOD_SUPER);
        return focusAllowed && !extra && (modifiers & others) == 0 && (held || (modifiers & required) != 0);
    }

    static boolean conflict(KeyMapping other, KeyMapping swap) {
        // Plain F is vanilla's universal swap binding. A book has no swappable slot.
        if (other == swap && other.getKeyModifier() == KeyModifier.NONE) return false;
        // FTB Quests registers these as GUI-wide, but only QuestScreen reads them.
        // This guard is called only for the ordinary handbook and its child screens.
        if (other.getKeyConflictContext() == KeyConflictContext.GUI && other.getKeyModifier() == KeyModifier.CONTROL
                && (other.getName().equals("key.ftbquests.gui.search") && other.matches(GLFW.GLFW_KEY_F, 0)
                || other.getName().equals("key.ftbquests.gui_editor.toggle_crosshairs") && other.matches(GLFW.GLFW_KEY_R, 0))) {
            return false;
        }
        // On a quick release, the press-time Ctrl binding still wins even after GLFW has cleared it.
        if (other.getKeyModifier() == KeyModifier.CONTROL) return other.getKeyConflictContext().isActive();
        return other.isConflictContextAndModifierActive();
    }
}
