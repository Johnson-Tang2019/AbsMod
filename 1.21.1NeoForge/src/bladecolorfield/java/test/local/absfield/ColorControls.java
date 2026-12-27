package test.local.absfield;

import static test.local.absfield.BladeColorField.check;

import com.abyssredemption.absmod.client.BladeColorScreen;
import com.abyssredemption.absmod.client.BladeColorSelection;
import com.abyssredemption.absmod.growth.BladeColor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

final class ColorControls {
    private ColorControls() {}

    private static AbstractContainerScreen<?> menu(Minecraft mc) {
        var screen = (AbstractContainerScreen<?>)mc.screen;
        check(screen.getGuiLeft() >= 0 && screen.getGuiTop() >= 0
                && screen.getGuiLeft() + screen.getXSize() <= screen.width
                && screen.getGuiTop() + screen.getYSize() <= screen.height, "Clipped menu");
        return screen;
    }

    private static Button button(Minecraft mc, int x, int y) {
        var s = menu(mc);
        int mx = s.getGuiLeft() + x, my = s.getGuiTop() + y;
        return s.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible && b.getX() <= mx && mx < b.getX() + b.getWidth()
                        && b.getY() <= my && my < b.getY() + b.getHeight())
                .findFirst().orElseThrow(() -> new AssertionError("Missing control " + x + "/" + y));
    }

    static void click(Minecraft mc, int x, int y) {
        var screen = menu(mc);
        var button = button(mc, x, y);
        int mx = screen.getGuiLeft() + x, my = screen.getGuiTop() + y;
        check(button.active && !button.getMessage().getString().contains(".absmod.")
                && screen.mouseClicked(mx, my, 0), "Inactive control " + x + "/" + y);
        screen.mouseReleased(mx, my, 0);
        System.out.println("COLOR_CLICK " + x + " " + y);
    }

    static void checkRows(Minecraft mc, String label, BladeColor selected, int mask) {
        var screen = (BladeColorScreen)menu(mc);
        var menu = screen.getMenu();
        check(menu.selected() == selected && !menu.fallback() && menu.writable() && !menu.exhausted()
                && BladeColorSelection.current(mc) == selected && screen.getXSize() == 296 && screen.getYSize() == 224,
                "Menu and live selection disagree " + selected);
        for (var color : BladeColor.values()) {
            boolean unlocked = color == BladeColor.ORIGINAL || (mask & 1 << color.id() - 1) != 0;
            boolean enabled = unlocked && color != selected;
            var widget = button(mc, 250, 39 + 25 * color.id());
            var key = "blade_color.absmod." + (enabled ? "select" : unlocked ? "using" : "locked");
            check(menu.available(color) && menu.unlocked(color) == unlocked && menu.canSelect(color) == enabled
                    && widget.active == enabled && widget.getMessage().getString().equals(Component.translatable(key).getString())
                    && !widget.getMessage().getString().contains(".absmod."), "Wrong button " + color + " " + label);
        }
        System.out.println("COLOR_MENU " + label + " color=" + selected.key() + " mask=" + mask + " buttons=5");
    }
}
