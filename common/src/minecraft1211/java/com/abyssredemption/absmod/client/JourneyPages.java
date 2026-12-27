package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.commission.CommissionMenu;
import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.commission.JourneyLog.Status;
import java.time.Duration;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** In-place handbook extracts. Reading a page never changes the guide stack or opens a new menu. */
final class JourneyPages {
    private static final int INK = 0xFF551E39, PLUM = 0xFF8A3A62, RIM = 0xFFE1ADC2;
    private static final int MINT = 0xFF186153, PALE = 0xFFDDF4ED;
    private final CommissionMenu menu;
    private final Font font;
    private final Button[] chapters = new Button[JourneyLog.PAGES.size()];
    private static final int PER_GROUP = 6, TAB_LEFT = 29, TAB_STEP = 40, TAB_WIDTH = 38;
    private final GroupArrow previous, next;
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
        previous = new GroupArrow(x + 5, y + 28, -1);
        next = new GroupArrow(x + 271, y + 28, 1);
        add.accept(previous);
        for (int i = 0; i < chapters.length; i++) {
            int index = i;
            chapters[i] = new Chapter(x + TAB_LEFT + i % PER_GROUP * TAB_STEP, y + 28, index,
                    text("chapter." + i), button -> openChapter(index));
            add.accept(chapters[i]);
        }
        add.accept(next);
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

    private void openChapter(int index) {
        if (!visible || index < 0 || index >= chapters.length) return;
        page = index;
        detail = -1;
        update();
    }

    /** Move only inside this journal. Never redirect a key from an injected search box or another widget. */
    Button navigate(int key, GuiEventListener focus) {
        if (!visible || (focus != null && focus != toggle && focus != back && focus != previous && focus != next
                && !(focus instanceof Chapter || focus instanceof Line || focus instanceof Pin))) return null;
        int target = switch (key) {
            case GLFW.GLFW_KEY_PAGE_UP -> page - 1;
            case GLFW.GLFW_KEY_PAGE_DOWN -> page + 1;
            case GLFW.GLFW_KEY_HOME -> 0;
            case GLFW.GLFW_KEY_END -> chapters.length - 1;
            default -> page;
        };
        if (target < 0 || target >= chapters.length || target == page) return null;
        openChapter(target);
        // Do not carry keyboard focus from a pin or an entry onto its new meaning on another page.
        return chapters[target];
    }

    void back() {
        if (detail < 0) visible = false;
        detail = -1;
        change.run();
    }

    void update() {
        toggle.setMessage(text(visible ? "board" : "open"));
        int group = page / PER_GROUP;
        previous.refresh(group);
        next.refresh(group);
        for (int i = 0; i < chapters.length; i++) chapters[i].visible = visible && i / PER_GROUP == group;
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
        int start = TAB_LEFT + page % PER_GROUP * TAB_STEP;
        g.fill(start + 4, 46, start + TAB_WIDTH - 4, 48, PLUM);
        int earned = 0, available = 0;
        for (int i = 0; i < chapters.length; i++) {
            for (int j = 0; j < entries.length; j++) {
                Status state = menu.stamp(i, j);
                if (state == Status.EARNED) earned++;
                if (state != Status.UNAVAILABLE) available++;
            }
        }
        draw(g, text("count", earned, available), 9, 9, 89, INK);
        TemperingScreen.panel(g, 100, 5, 44, 15, RIM, 0xFFFFF4F8);
        var group = text("tabs.group", 1 + page / PER_GROUP, (chapters.length + PER_GROUP - 1) / PER_GROUP);
        TemperingScreen.fit(g, font, group, 102, 9, 40, PLUM, true);
        TemperingScreen.fit(g, font, text("tabs.keys"), 146, 9, 52, PLUM, true);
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

    /** A group change always opens the first chapter of the adjacent group, even from a detail page. */
    private final class GroupArrow extends Button {
        private final int delta;
        private int destination = -1;
        private Tooltip help;

        GroupArrow(int x, int y, int delta) {
            super(x, y, 20, 18, text(delta < 0 ? "tabs.previous_group" : "tabs.next_group"),
                    button -> ((GroupArrow) button).turn(), DEFAULT_NARRATION);
            this.delta = delta;
            setTooltipDelay(Duration.ofMillis(350));
        }

        void refresh(int group) {
            visible = JourneyPages.this.visible;
            int target = (group + delta) * PER_GROUP;
            active = visible && target >= 0 && target < chapters.length;
            if (destination != target) {
                destination = target;
                help = target >= 0 && target < chapters.length
                        ? Tooltip.create(getMessage().copy().append(" · ").append(text("tabs.title." + target))
                                .append("\n").append(text("tabs.help"))) : null;
            }
            if (!active) setTooltip(null);
        }

        private void turn() {
            if (active && visible) openChapter(destination);
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            boolean hover = active && isHoveredOrFocused();
            Tooltip tip = active && isHovered() ? help : null;
            if (getTooltip() != tip) setTooltip(tip);
            int x = getX(), y = getY();
            TemperingScreen.panel(g, x, y, width, height, hover ? PLUM : RIM,
                    !active ? 0xFFF9EFF3 : hover ? 0xFFFFD1E2 : 0xFFFFE8EF);
            int color = active ? INK : 0xFFB89CAA;
            g.fill(x + 5, y + 8, x + 15, y + 10, color);
            for (int i = 0; i <= 4; i++) {
                int tipX = x + 9 + delta * (4 - i);
                g.fill(tipX, y + 8 - i, tipX + 2, y + 10 - i, color);
                g.fill(tipX, y + 8 + i, tipX + 2, y + 10 + i, color);
            }
        }
    }

    /** Each visible group reuses the same six positions without changing the underlying chapter index. */
    private final class Chapter extends Button {
        private final int index;
        private final Tooltip help;

        Chapter(int x, int y, int index, Component label, OnPress onPress) {
            super(x, y, TAB_WIDTH, 18, label, onPress, DEFAULT_NARRATION);
            this.index = index;
            help = Tooltip.create(text("tabs.title." + index).copy().append("\n").append(text("tabs.help")));
            setTooltipDelay(Duration.ofMillis(350));
        }

        @Override protected MutableComponent createNarrationMessage() {
            return text("tabs.title." + index).copy().append(" ").append(text("tabs.help"));
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            boolean selected = page == index;
            boolean hover = isHoveredOrFocused();
            // A keyboard turn should leave the newly opened entries unobstructed.
            if (getTooltip() != (isHovered() ? help : null)) setTooltip(isHovered() ? help : null);
            TemperingScreen.panel(g, getX(), getY(), width, height, hover ? INK : selected ? PLUM : RIM,
                    selected ? PLUM : hover ? 0xFFFFD1E2 : 0xFFFFE8EF);
            TemperingScreen.fit(g, font, getMessage(), getX() + 1, getY() + 5, width - 2,
                    selected ? 0xFFFFFFFF : INK, true);
        }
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
            g.renderItem(icon, x + 4, y + 2);
            // Keep the status legible and let a short label give the action more room.
            Component status = status();
            int end = width - 4, label = Math.clamp(font.width(status), 24, 36);
            int actionStart = 104;
            draw(g, name, x + 23, y + 7, 77, INK);
            draw(g, action, x + actionStart, y + 7, end - label - 4 - actionStart, PLUM);
            draw(g, status, x + end - label, y + 7, label, color());
        }
    }
}
