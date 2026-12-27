package com.abyssredemption.absmod.client;

import static com.abyssredemption.absmod.client.MineralStepStyle.text;

import com.abyssredemption.absmod.growth.MineralStep;
import com.abyssredemption.absmod.growth.MineralStepMenu;
import com.abyssredemption.absmod.growth.MineralSteps;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** Slotless style picker. Only an updated server revision changes the equipped style. */
public final class MineralStepScreen extends AbstractContainerScreen<MineralStepMenu> {
    private static final int INK = 0xFF552039, PLUM = 0xFF86375E, MUTED = 0xFF725365, RIM = 0xFFE5AEC4;
    private static final int PAPER = 0xFFFFF8FB, ALERT = 0xFF9B303D;
    private final List<Choice> rows = new ArrayList<>(3);
    private Button disable;
    private int revision;
    private boolean conflict;

    public MineralStepScreen(MineralStepMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 306;
        imageHeight = 226;
    }

    @Override protected void init() {
        super.init();
        rows.clear();
        for (var style : List.of(MineralStepStyle.DAWN, MineralStepStyle.EMBER, MineralStepStyle.TIDE))
            rows.add(addRenderableWidget(new Choice(style)));
        disable = addRenderableWidget(TemperingScreen.button(leftPos + 10, topPos + 195, 82, 21,
                text("disable"), b -> select(MineralStep.OFF)));
        addRenderableWidget(TemperingScreen.button(leftPos + 214, topPos + 195, 82, 21,
                Component.translatable("mastery.absmod.close"), b -> onClose()));
        var stepKey = MineralStepInput.KEY;
        conflict = false;
        for (var mapping : minecraft.options.keyMappings) {
            // Vanilla X only loads creative toolbar presets. A step requires survival or adventure.
            if (mapping == minecraft.options.keyLoadHotbarActivator && mapping.isDefault() && stepKey.isDefault())
                continue;
            if (mapping != stepKey && !mapping.isUnbound() && stepKey.same(mapping)) {
                conflict = true;
                break;
            }
        }
        refresh();
    }

    private void select(MineralStep step) {
        if (revision != menu.action(MineralStep.OFF) || !menu.canSelect(step) || minecraft.player == null
                || minecraft.player.containerMenu != menu || minecraft.gameMode == null) return;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, menu.action(step));
    }

    private void refresh() {
        revision = menu.action(MineralStep.OFF);
        for (var row : rows) row.refresh();
        disable.active = menu.canSelect(MineralStep.OFF);
        disable.setMessage(text(menu.fallback() && disable.active ? "forget" : "disable"));
    }

    @Override public boolean keyPressed(int code, int scan, int modifiers) {
        if (!hasShiftDown() && !hasAltDown() && !hasControlDown()) {
            int index = code >= GLFW.GLFW_KEY_KP_0 && code <= GLFW.GLFW_KEY_KP_3
                    ? code - GLFW.GLFW_KEY_KP_0 : code - GLFW.GLFW_KEY_0;
            if (index >= 0 && index <= 3) {
                select(MineralStep.byId(index));
                return true;
            }
        }
        return super.keyPressed(code, scan, modifiers);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        if (revision != menu.action(MineralStep.OFF)) refresh();
        super.render(g, mx, my, partial);
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        TemperingScreen.panel(g, leftPos, topPos, imageWidth, imageHeight, PLUM, PAPER);
        g.fillGradient(leftPos + 2, topPos + 2, leftPos + 304, topPos + 23, 0xFFFFD6E6, 0xFFFFE7F1);
        g.fill(leftPos + 2, topPos + 23, leftPos + 304, topPos + 24, RIM);
        g.fill(leftPos + 10, topPos + 190, leftPos + 296, topPos + 191, RIM);
    }

    private void label(GuiGraphics g, Component line, int x, int y, int span, int ink) {
        TemperingScreen.fit(g, font, line, x, y, span, ink, false);
    }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {
        // Keep the title clear of the top-left FTB team, quest and settings controls at 320 x 240.
        TemperingScreen.fit(g, font, title, 53, 8, 76, INK, true);
        var style = MineralStepStyle.of(menu.selected());
        var active = style == null ? text("off") : text("equipped", style.name());
        int span = Math.min(165, font.width(active));
        label(g, active, 294 - span, 8, span, style == null ? MUTED : style.ink());

        var key = MineralStepInput.KEY;
        label(g, text("unlock"), 12, 28, 282, PLUM);
        label(g, text("trigger", key.isUnbound() ? text("unbound") : key.getTranslatedKeyMessage()),
                12, 39, 282, INK);
        label(g, text("cooldown", MineralSteps.COOLDOWN_TICKS / 20), 12, 167, 282, INK);

        Component notice = !menu.writable() ? text("read_only") : menu.exhausted() ? text("reopen")
                : menu.fallback() ? text("fallback") : null;
        label(g, notice == null ? text("follow", MineralSteps.FOLLOW_UP_TICKS / 20) : notice,
                12, 178, 282, notice == null ? PLUM : ALERT);
        var keys = text(key.isUnbound() ? "bind" : conflict ? "conflict" : "shortcuts");
        TemperingScreen.fit(g, font, keys, 95, 202, 116, key.isUnbound() || conflict ? ALERT : MUTED, true);
    }

    private final class Choice extends Button {
        private final MineralStepStyle style;
        private final ItemStack gem;
        private boolean selected;

        Choice(MineralStepStyle style) {
            super(leftPos + 9, topPos + 51 + 38 * (style.step().id() - 1), 288, 34, Component.empty(),
                    b -> MineralStepScreen.this.select(style.step()),
                    narration -> style.name().copy().append(" ").append(style.source()).append(" ")
                            .append(style.detail()).append(" ").append(narration.get()));
            this.style = style;
            gem = style.icon();
        }

        void refresh() {
            var step = style.step();
            active = menu.canSelect(step);
            selected = menu.selected() == step;
            setMessage(text(selected ? "using" : !menu.available(step) ? "missing"
                    : !menu.unlocked(step) ? "locked" : active ? "select" : "disabled"));
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            int x = getX(), y = getY();
            boolean hover = active && isHoveredOrFocused();
            int rim = hover || selected ? style.ink() : style.edge();
            TemperingScreen.panel(g, x, y, width, height, rim, selected || hover ? style.paper() : 0xFFFFFFFF);
            g.fill(x + 1, y + 3, x + 3, y + 31, style.edge());
            TemperingScreen.panel(g, x + 7, y + 5, 24, 24, style.edge(), selected ? 0xFFFFFFFF : style.paper());
            g.renderItem(gem, x + 11, y + 9);
            var name = Component.literal(style.step().id() + "  ").append(style.name());
            label(g, name, x + 37, y + 6, 99, style.ink());
            label(g, style.source(), x + 140, y + 6, 81, MUTED);
            label(g, style.detail(), x + 37, y + 20, 185, INK);
            int fill = selected ? style.ink() : hover ? 0xFFFFFFFF : active ? style.paper() : 0xFFF8F2F5;
            TemperingScreen.panel(g, x + 226, y + 7, 55, 20, active || selected ? rim : RIM, fill);
            TemperingScreen.fit(g, font, getMessage(), x + 229, y + 13, 49,
                    selected ? 0xFFFFFFFF : active ? style.ink() : MUTED, true);
        }
    }
}
