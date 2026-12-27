package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.time.Duration;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** Read-only index of journal topics. It has no access to a player's stamp or pin state. */
public final class GuideJournalScreen extends Screen {
    private static final int INK = 0xFF54243D, PLUM = 0xFF82375D, ROSE = 0xFFBF5079;
    private static final int PAPER = 0xFFFFF7FA, RIM = 0xFFE2ABC4, TINT = 0xFFFFDFEB;
    private static final int PER_GROUP = 6;
    private static final List<List<JourneyLog.Entry>> TOPICS = JourneyLog.PAGES;
    private final BookViewScreen book;
    private final Position position;
    private final Runnable back;
    private final int pageCount, current;
    private int left, top, span, bottom, capacity, offset;
    private Row[] rows;

    /** Session state only. Never retain the book, its controls, or a stack in the weak session map. */
    static final class Position {
        int chapter = -1, row;

        void locate(int page, int pages) {
            if (chapter >= 0 && chapter < TOPICS.size()) return;
            chapter = row = 0;
            for (int c = 0; c < TOPICS.size(); c++) {
                var entries = TOPICS.get(c);
                for (int r = 0; r < entries.size(); r++) {
                    var entry = entries.get(r);
                    if (entry.page() < 1 || entry.page() > pages) continue;
                    if (entry.page() == page || entry.key().equals("mineral_step.first")) {
                        chapter = c;
                        row = r;
                        if (entry.page() == page) return;
                    }
                }
            }
        }
    }

    GuideJournalScreen(BookViewScreen book, Position position, Runnable back) {
        super(text("open"));
        this.book = book;
        this.position = position;
        this.back = back;
        var access = (GuideBookAccessor) book;
        pageCount = access.absmod$getBook().pages().size();
        current = access.absmod$getPage() + 1;
        position.locate(current, pageCount);
    }

    static MutableComponent text(String key, Object... args) {
        return Component.translatable("guide.absmod.journal." + key, args);
    }

    private static MutableComponent tab(String key) {
        return Component.translatable("journey.absmod." + key);
    }

    private int group() { return position.chapter / PER_GROUP; }

    @Override protected void init() {
        var entries = TOPICS.get(position.chapter);
        span = Math.min(308, width - 12);
        capacity = Math.clamp((height - 88) / 24, 1, 6);
        left = (width - span) / 2;
        top = (height - 80 - capacity * 24) / 2;
        bottom = top + 51 + capacity * 24;
        int pitch = (span - 68) / PER_GROUP;
        int start = group() * PER_GROUP;
        arrow(left + 11, -1);
        for (int i = 0; i < PER_GROUP && start + i < TOPICS.size(); i++) {
            int index = start + i;
            addRenderableWidget(new Chapter(left + 35 + i * pitch, top + 28, pitch - 2, index));
        }
        arrow(left + span - 31, 1);
        position.row = Math.clamp(position.row, 0, entries.size() - 1);
        offset = position.row / capacity * capacity;
        rows = new Row[Math.min(capacity, entries.size() - offset)];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = addRenderableWidget(new Row(left + 10, top + 49 + 24 * i, span - 20,
                    i, entries.get(offset + i)));
        }
        addRenderableWidget(TemperingScreen.button(left + span - 92, bottom, 82, 19,
                text("back"), b -> onClose()));
        if (rows[position.row - offset].active) setInitialFocus(rows[position.row - offset]);
    }

    @Override protected void setInitialFocus() {
        if (getFocused() == null) super.setInitialFocus();
    }

    private void arrow(int x, int delta) {
        int target = (group() + delta) * PER_GROUP;
        var button = addRenderableWidget(TemperingScreen.button(x, top + 28, 20, 18,
                Component.literal(delta < 0 ? "<" : ">"), b -> change(target)));
        button.active = target >= 0 && target < TOPICS.size();
        if (button.active) {
            button.setTooltipDelay(Duration.ofMillis(350));
            button.setTooltip(Tooltip.create(tab(delta < 0 ? "tabs.previous_group" : "tabs.next_group")
                    .append(" · ").append(tab("tabs.title." + target))));
        }
    }

    private void change(int target) {
        if (target < 0 || target >= TOPICS.size() || target == position.chapter) return;
        position.chapter = target;
        position.row = 0;
        // A mouse click would otherwise focus the just-removed tab after its callback returns.
        minecraft.setScreen(new GuideJournalScreen(book, position, back));
    }

    private void move(int delta) {
        int row = getFocused() instanceof Row focused ? offset + focused.index : position.row;
        position.row = Math.clamp(row + delta, 0, TOPICS.get(position.chapter).size() - 1);
        int index = position.row - offset;
        if (index < 0 || index >= rows.length) rebuildWidgets();
        else if (rows[index].active) setFocused(rows[index]);
    }

    private void read(int index) {
        if (minecraft.screen != this || index < 0 || index >= rows.length || !rows[index].active) return;
        int page = rows[index].page;
        if (page < 1 || page > pageCount) return;
        position.row = offset + index;
        book.setPage(page - 1);
        minecraft.setScreen(book);
    }

    @Override public void onClose() { back.run(); }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical == 0) return false;
        move(vertical > 0 ? -1 : 1);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (!hasControlDown() && !hasAltDown() && !hasShiftDown()) {
            int index = key >= GLFW.GLFW_KEY_KP_1 ? key - GLFW.GLFW_KEY_KP_1 : key - GLFW.GLFW_KEY_1;
            if (index >= 0 && index < rows.length) {
                read(index);
                return true;
            }
            switch (key) {
                case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_PAGE_UP -> change(position.chapter - 1);
                case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_PAGE_DOWN -> change(position.chapter + 1);
                case GLFW.GLFW_KEY_UP -> move(-1);
                case GLFW.GLFW_KEY_DOWN -> move(1);
                case GLFW.GLFW_KEY_HOME -> change(0);
                case GLFW.GLFW_KEY_END -> change(TOPICS.size() - 1);
                case GLFW.GLFW_KEY_BACKSPACE -> onClose();
                default -> { return super.keyPressed(key, scan, modifiers); }
            }
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        renderTransparentBackground(g);
        TemperingScreen.panel(g, left, top, span, bottom - top + 29, PLUM, PAPER);
        g.fill(left + 1, top + 1, left + span - 1, top + 25, TINT);
        TemperingScreen.fit(g, font, title, left + 10, top + 9, 69, INK, false);
        TemperingScreen.fit(g, font, tab("tabs.title." + position.chapter), left + 81, top + 9, span - 143, PLUM, true);
        var count = Component.translatable("journey.absmod.tabs.group", group() + 1,
                (TOPICS.size() + PER_GROUP - 1) / PER_GROUP);
        TemperingScreen.fit(g, font, count, left + span - 57, top + 9, 47, PLUM, true);
        TemperingScreen.fit(g, font, text("read_only"), left + 11, bottom + 5, span - 109, PLUM, false);
    }

    private final class Chapter extends Button {
        private final int index;
        private final Tooltip hint;

        Chapter(int x, int y, int w, int index) {
            super(x, y, w, 18, tab("chapter." + index), b -> change(index), DEFAULT_NARRATION);
            this.index = index;
            hint = Tooltip.create(tab("tabs.title." + index).append("\n").append(text("keys")));
            setTooltipDelay(Duration.ofMillis(350));
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            boolean selected = position.chapter == index;
            var tip = isHovered() ? hint : null;
            if (getTooltip() != tip) setTooltip(tip);
            TemperingScreen.panel(g, getX(), getY(), width, height, isHoveredOrFocused() ? PLUM : RIM,
                    selected ? PLUM : isHoveredOrFocused() ? TINT : 0xFFFFFEFE);
            TemperingScreen.fit(g, font, getMessage(), getX() + 1, getY() + 5, width - 2,
                    selected ? 0xFFFFFFFF : INK, true);
        }
    }

    private final class Row extends Button {
        private final int index, page;
        private final ItemStack icon;
        private final Component hint;

        Row(int x, int y, int w, int index, JourneyLog.Entry entry) {
            super(x, y, w, 23, tab(entry.key() + ".name"), b -> read(index), DEFAULT_NARRATION);
            this.index = index;
            icon = entry.picture();
            page = entry.page();
            active = page > 0 && page <= pageCount;
            hint = active ? tab(entry.key() + ".action") : GuideRouteScreen.text("missing");
            if (Math.max(font.width(getMessage()), font.width(hint)) * .78F > w - 76) {
                setTooltip(Tooltip.create(getMessage().copy().append("\n").append(hint)));
                setTooltipDelay(Duration.ofMillis(350));
            }
        }

        @Override protected MutableComponent createNarrationMessage() {
            return getMessage().copy().append(" ").append(hint).append(" ").append(GuideRouteScreen.text("page", page));
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            int x = getX(), y = getY();
            boolean hover = active && isHoveredOrFocused();
            TemperingScreen.panel(g, x, y, width, height, hover ? PLUM : RIM, hover ? TINT : 0xFFFFFEFE);
            if (page == current) g.fill(x + 1, y + 2, x + 3, y + height - 2, ROSE);
            g.renderItem(icon, x + 5, y + 3);
            g.drawString(font, Integer.toString(index + 1), x + 24, y + 8, PLUM, false);
            TemperingScreen.fit(g, font, getMessage(), x + 35, y + 3, width - 76, INK, false);
            TemperingScreen.fit(g, font, hint, x + 35, y + 13, width - 76, PLUM, false);
            var label = active ? GuideRouteScreen.text("page", page) : Component.literal("–");
            TemperingScreen.fit(g, font, label, x + width - 39, y + 8, 35, PLUM, true);
        }
    }
}
