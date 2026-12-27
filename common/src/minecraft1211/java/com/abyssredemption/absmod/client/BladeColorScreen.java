package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.growth.BladeColor;
import com.abyssredemption.absmod.growth.BladeColorMenu;
import com.abyssredemption.absmod.item.Petalweaver;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Personal slash palettes. Only a synchronized menu selection can change the active row. */
public final class BladeColorScreen extends AbstractContainerScreen<BladeColorMenu> {
    private static final int INK = 0xFF552039, PLUM = 0xFF873A62, RIM = 0xFFE5AEC4;
    private static final int MUTED = 0xFF705967, ALERT = 0xFF993646;
    private final List<Choice> choices = new ArrayList<>(5);
    private int drawnRevision;

    public BladeColorScreen(BladeColorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 296;
        imageHeight = 224;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("blade_color.absmod." + key, args);
    }

    @Override protected void init() {
        super.init();
        choices.clear();
        add(BladeColor.ORIGINAL, "cherry_crystal", 0xFF52A0, 0xFF70B5, 0xFFD1E8);
        add(BladeColor.DAWN, "dawn_opal", 0xFF8FA6, 0xFFBE92, 0xFFF3CB);
        add(BladeColor.EMBER, "ember_silver_ingot", 0xF3447E, 0xFF806B, 0xFFE3B1);
        add(BladeColor.TIDE, "star_tide_crystal", 0x9867EF, 0x91B7FF, 0xDAFAFF);
        // One middle tone per form, in the same order as the five slash motions.
        add(BladeColor.AURORA, "aurora_geode", 0xFFBE92, 0xFF806B, 0x91B7FF, 0xFF806B, 0xFFBE92);
        addRenderableWidget(TemperingScreen.button(leftPos + 220, topPos + 193, 64, 20,
                Component.translatable("mastery.absmod.close"), b -> onClose()));
        refresh();
    }

    private void add(BladeColor color, String item, int... stops) {
        choices.add(addRenderableWidget(new Choice(color, item, stops)));
    }

    private void select(Choice choice) {
        int action = choice.action;
        if (action >= 0 && menu.canSelect(choice.color) && menu.action(choice.color) == action
                && minecraft.player != null && minecraft.player.containerMenu == menu && minecraft.gameMode != null)
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
    }

    private void refresh() {
        drawnRevision = menu.action(BladeColor.ORIGINAL);
        for (var choice : choices) choice.refresh();
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        if (drawnRevision != menu.action(BladeColor.ORIGINAL)) refresh();
        super.render(g, mouseX, mouseY, partial);
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        TemperingScreen.panel(g, leftPos, topPos, imageWidth, imageHeight, PLUM, 0xFFFFF7F9);
        g.fill(leftPos + 2, topPos + 2, leftPos + 294, topPos + 23, 0xFFFFD9E7);
        g.fill(leftPos + 2, topPos + 23, leftPos + 294, topPos + 24, RIM);
        g.fill(leftPos + 11, topPos + 188, leftPos + 285, topPos + 189, RIM);
    }

    private void draw(GuiGraphics g, Component message, int x, int y, int w, int color) {
        TemperingScreen.fit(g, font, message, x, y, w, color, false);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        int count = (menu.unlocked(BladeColor.DAWN) ? 1 : 0) + (menu.unlocked(BladeColor.EMBER) ? 1 : 0)
                + (menu.unlocked(BladeColor.TIDE) ? 1 : 0);
        draw(g, title, 12, 8, 141, INK);
        var progress = text("progress", count);
        draw(g, progress, 284 - Math.min(124, font.width(progress)), 8, 124, PLUM);
        for (var choice : choices) choice.row(g);

        boolean complete = menu.unlocked(BladeColor.AURORA);
        if (complete) {
            draw(g, text("cycle"), 13, 155, 270, PLUM);
            draw(g, text("order"), 13, 166, 270, INK);
        } else {
            draw(g, text("geode"), 13, 155, 270, PLUM);
            draw(g, text("attune"), 13, 166, 270, INK);
        }
        Component note;
        if (!menu.writable()) note = text("read_only");
        else if (menu.exhausted()) note = text("reopen");
        else if (menu.fallback()) note = text("fallback");
        else if (!menu.available(BladeColor.AURORA)) note = text("missing");
        else if (complete) note = text("free");
        else note = text("goal", Component.translatable("advancement.absmod.survey.aurora.title"));
        draw(g, note, 13, 177, 270, !menu.writable() || menu.exhausted() || menu.fallback()
                || !menu.available(BladeColor.AURORA) ? ALERT : PLUM);
        draw(g, text("scope"), 12, 194, 203, INK);
        draw(g, text("excluded"), 12, 206, 203, MUTED);
    }

    private final class Choice extends Button {
        final BladeColor color;
        final ItemStack icon;
        final int[] stops;
        final Component name;
        private int action = -1;
        private boolean selected;
        private Component detail;

        Choice(BladeColor color, String item, int[] stops) {
            super(leftPos + 219, topPos + 30 + color.id() * 25, 62, 18, Component.empty(),
                    b -> BladeColorScreen.this.select((Choice) b),
                    narration -> text("name." + color.key()).copy().append(" ").append(narration.get()));
            this.color = color;
            this.icon = BuiltInRegistries.ITEM.get(Petalweaver.id(item)).getDefaultInstance();
            this.stops = stops;
            this.name = text("name." + color.key());
        }

        void refresh() {
            boolean available = menu.available(color);
            boolean unlocked = menu.unlocked(color);
            boolean temporary = color == BladeColor.ORIGINAL && menu.fallback();
            selected = menu.selected() == color;
            active = menu.canSelect(color);
            action = active ? menu.action(color) : -1;
            if (temporary && active) setMessage(text("restore"));
            else if (selected) setMessage(text(temporary ? "temporary" : "using"));
            else if (!available) setMessage(text("unavailable"));
            else if (!unlocked) setMessage(text("locked"));
            else setMessage(text(active ? "select" : "disabled"));

            if (!available) detail = text("data");
            else if (temporary) detail = text("temporary_detail");
            else if (unlocked) detail = text("tone." + color.key());
            else if (color == BladeColor.AURORA) detail = text("all");
            else detail = text("material", icon.getHoverName());
        }

        void row(GuiGraphics g) {
            int y = 28 + color.id() * 25;
            boolean hover = active && isHoveredOrFocused();
            if (selected || hover) {
                g.fill(10, y, 215, y + 22, selected ? 0xFFFFE6F0 : 0xFFFFEEF4);
                g.fill(10, y + 1, 12, y + 21, selected ? PLUM : RIM);
            }
            g.renderItem(icon, 16, y + 3);
            draw(g, name, 38, y + 4, 49, INK);
            int step = 45 / stops.length;
            for (int i = 0; i < stops.length; ++i) {
                int x = 38 + i * step;
                g.fill(x, y + 15, x + step - 1, y + 19, 0xFF000000 | stops[i]);
            }
            draw(g, detail, 94, y + 7, 120, menu.available(color) ? MUTED : ALERT);
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partialTick) {
            boolean hover = active && isHoveredOrFocused();
            if (active || selected) {
                TemperingScreen.panel(g, getX(), getY(), width, height, hover || selected ? PLUM : RIM,
                        selected && !active ? PLUM : hover ? 0xFFFFCDDF : 0xFFFFE7F0);
            }
            int ink = selected && !active ? 0xFFFFFFFF : active ? INK : MUTED;
            TemperingScreen.fit(g, font, getMessage(), getX() + 3, getY() + 5, width - 6, ink, true);
        }
    }
}
