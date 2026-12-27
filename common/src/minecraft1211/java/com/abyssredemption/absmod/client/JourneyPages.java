package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.commission.CommissionMenu;
import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.commission.JourneyLog.Status;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

/** In-place handbook extracts. Reading a page never changes the guide stack or opens a new menu. */
final class JourneyPages {
    private static final int INK = 0xFF551E39, PLUM = 0xFF8A3A62, RIM = 0xFFE1ADC2;
    private static final int MINT = 0xFF186153, PALE = 0xFFDDF4ED;
    private final CommissionMenu menu;
    private final Font font;
    private final Button[] chapters = new Button[JourneyLog.PAGES.size()];
    private final int tabStep = 280 / chapters.length;
    private final Line[] entries = new Line[6];
    private final Pin[] pins = new Pin[entries.length];
    private final Button toggle, back;
    private final Runnable change;
    private boolean visible;
    private int page, detail = -1;

    JourneyPages(CommissionMenu menu, Font font, int x, int y, Consumer<Button> add, Runnable change) {
        this.menu = menu;
        this.font = font;
        this.change = change;
        toggle = TemperingScreen.button(x + 201, y + 4, 85, 17, text("open"), button -> {
            visible = !visible;
            detail = -1;
            change.run();
        });
        add.accept(toggle);
        for (int i = 0; i < chapters.length; i++) {
            int index = i;
            chapters[i] = TemperingScreen.button(x + 10 + i * tabStep, y + 28, tabStep - 4, 18,
                    text("chapter." + i), button -> {
                        page = index;
                        detail = -1;
                        update();
                    });
            add.accept(chapters[i]);
        }
        for (int i = 0; i < entries.length; i++) {
            entries[i] = new Line(i, x + 10, y + 53 + i * 23);
            pins[i] = new Pin(i, x + 263, y + 53 + i * 23);
            add.accept(entries[i]);
            add.accept(pins[i]);
        }
        back = TemperingScreen.button(x + 196, y + 194, 90, 18, text("back"), button -> back());
        add.accept(back);
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("journey.absmod." + key, values);
    }

    boolean visible() { return visible; }

    void back() {
        if (detail < 0) visible = false;
        detail = -1;
        change.run();
    }

    void update() {
        toggle.setMessage(text(visible ? "board" : "open"));
        for (var chapter : chapters) chapter.visible = visible;
        back.visible = visible && detail >= 0;
        for (var row : entries) {
            row.visible = visible && detail < 0;
            if (row.visible || visible && detail == row.index) row.refresh();
            var pin = pins[row.index];
            pin.visible = row.visible;
            if (pin.visible) pin.refresh(row);
        }
    }

    private void draw(GuiGraphics g, Component label, int x, int y, int room, int color) {
        TemperingScreen.fit(g, font, label, x, y, room, color, false);
    }

    void labels(GuiGraphics g) {
        int start = 10 + page * tabStep;
        g.fill(start + 4, 46, start + tabStep - 8, 48, PLUM);
        int earned = 0, available = 0;
        for (int i = 0; i < chapters.length; i++) {
            for (int j = 0; j < entries.length; j++) {
                Status state = menu.stamp(i, j);
                if (state == Status.EARNED) earned++;
                if (state != Status.UNAVAILABLE) available++;
            }
        }
        draw(g, text("count", earned, available), 11, 9, 184, INK);
        if (detail < 0) {
            draw(g, text(page == 2 ? "gun" : "personal"), 13, 192, 270, PLUM);
            draw(g, text("pin.instructions"), 13, 205, 270, INK);
            return;
        }
        Line line = entries[detail];
        TemperingScreen.panel(g, 10, 54, 276, 132, RIM, 0xFFFFFDFD);
        g.fill(12, 56, 284, 79, line.state == Status.EARNED ? PALE : 0xFFFFE3EB);
        g.renderItem(line.icon, 16, 59);
        draw(g, line.name, 38, 64, 155, INK);
        draw(g, line.status(), 201, 64, 77, line.color());
        int number = line.entry.page();
        int y = 87;
        for (var part : font.split(Component.translatable("guide.absmod.page." + number), 254)) {
            g.drawString(font, part, 20, y, INK, false);
            y += 11;
        }
        draw(g, text("page", number), 12, 199, 179, PLUM);
    }

    private void requestPin(int index) {
        var mc = Minecraft.getInstance();
        if (!visible || detail >= 0 || mc.player == null || mc.gameMode == null
                || mc.player.containerMenu != menu || menu.stamp(page, index) != Status.OPEN) return;
        // The menu encodes an explicit select or cancel. Do not toggle local state on a click.
        mc.gameMode.handleInventoryButtonClick(menu.containerId, menu.pinAction(page, index));
    }

    /** A separate button leaves handbook clicks, narration and keyboard focus independent. */
    private final class Pin extends Button {
        private JourneyLog.Entry entry;
        private boolean selected;
        private Component hint;

        Pin(int index, int x, int y) {
            super(x, y, 23, 21, Component.empty(), button -> requestPin(index), DEFAULT_NARRATION);
        }

        void refresh(Line line) {
            boolean available = line.state == Status.OPEN;
            boolean pinned = available && menu.pinned(page, line.index);
            if (entry == line.entry && active == available && selected == pinned) return;
            entry = line.entry;
            active = available;
            selected = pinned;
            setMessage(available ? text(pinned ? "pin.stop" : "pin.start") : Component.literal("–"));
            hint = text(!available ? "pin.closed" : pinned ? "pin.remove" : "pin.select", line.name);
            setTooltip(Tooltip.create(hint));
        }

        @Override protected MutableComponent createNarrationMessage() {
            return hint == null ? super.createNarrationMessage() : hint.copy();
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            boolean hover = active && isHoveredOrFocused();
            int rim = hover ? INK : selected ? PLUM : RIM;
            int bg = !active ? 0xFFFFF7FA : selected ? PLUM : hover ? 0xFFFFD5E3 : 0xFFFFE8EF;
            TemperingScreen.panel(g, getX(), getY(), width, height, rim, bg);
            TemperingScreen.fit(g, font, getMessage(), getX() + 2, getY() + 7, width - 4,
                    !active ? PLUM : selected ? 0xFFFFFFFF : INK, true);
        }
    }

    private final class Line extends Button {
        private final int index;
        private JourneyLog.Entry entry;
        private Status state;
        private ItemStack icon;
        private Component name, action;

        Line(int index, int x, int y) {
            super(x, y, 251, 21, Component.empty(), button -> {
                detail = index;
                update();
            }, DEFAULT_NARRATION);
            this.index = index;
        }

        void refresh() {
            var current = JourneyLog.PAGES.get(page).get(index);
            var next = menu.stamp(page, index);
            if (entry == current && state == next) return;
            entry = current;
            state = next;
            icon = entry.picture();
            name = text(entry.key() + ".name");
            action = text(entry.key() + ".action");
            setMessage(Component.empty().append(name).append(" ").append(action).append(" ").append(status()));
        }

        private Component status() {
            return text(switch (state) {
                case EARNED -> "done";
                case OPEN -> "pending";
                case UNAVAILABLE -> "missing";
            });
        }

        private int color() { return state == Status.EARNED ? MINT : PLUM; }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            int x = getX(), y = getY();
            boolean hover = isHoveredOrFocused();
            TemperingScreen.panel(g, x, y, width, height, hover ? PLUM : RIM,
                    hover ? 0xFFFFE3EB : state == Status.EARNED ? PALE : 0xFFFFFCFD);
            g.renderItem(icon, x + 5, y + 2);
            draw(g, name, x + 25, y + 7, 77, INK);
            draw(g, action, x + 106, y + 7, 101, PLUM);
            draw(g, status(), x + 211, y + 7, 36, color());
        }
    }
}
