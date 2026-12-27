package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.time.Duration;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
    private int left, top, span, bottom, capacity, offset, returnX;
    private Row[] rows;
    private Finder finder;

    /** Session state only. Never retain the book, its controls, or a stack in the weak session map. */
    static final class Position {
        int chapter = -1, row;
        boolean searching;
        String query = "";
        int result;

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
        returnX = GuideFooter.compact(width, height, left + span - 10, bottom) ? 181 : span - 65;
        if (position.searching) {
            finder = new Finder();
            return;
        }
        var find = addRenderableWidget(TemperingScreen.button(left + span - 68, top + 4, 58, 18,
                text("find"), b -> search()));
        find.setTooltipDelay(Duration.ofMillis(350));
        find.setTooltip(Tooltip.create(text("find_tip")));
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
        addRenderableWidget(TemperingScreen.button(left + returnX, bottom, 55, 19,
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

    private void search() {
        if (finder != null) {
            finder.focus();
            return;
        }
        if (getFocused() instanceof Row row) position.row = offset + row.index;
        position.searching = true;
        minecraft.setScreen(new GuideJournalScreen(book, position, back));
    }

    private void read(int index) {
        if (minecraft.screen != this || index < 0 || index >= rows.length || !rows[index].active) return;
        int page = rows[index].page;
        if (page < 1 || page > pageCount) return;
        if (finder == null) position.row = offset + index;
        else position.result = offset + index;
        book.setPage(page - 1);
        minecraft.setScreen(book);
    }

    @Override public void onClose() {
        if (finder == null) back.run();
        else finder.leave(false);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical == 0) return false;
        int step = vertical > 0 ? -1 : 1;
        if (finder == null) move(step);
        else finder.moveBy(step);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        int shortcut = net.minecraft.client.Minecraft.ON_OSX ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL;
        if (key == GLFW.GLFW_KEY_F && ((modifiers & shortcut) != 0 || hasControlDown())
                && (modifiers & (GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_ALT)) == 0 && !hasShiftDown() && !hasAltDown()
                && (getFocused() == null || getFocused() instanceof Button
                        || (finder != null && getFocused() == finder.input))) {
            search();
            return true;
        }
        if (finder != null) return finder.key(key, modifiers) || super.keyPressed(key, scan, modifiers);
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
        TemperingScreen.fit(g, font, text("read_only"), left + 11, bottom + 5, returnX - 15, PLUM, false);
        if (finder != null) {
            finder.render(g);
            return;
        }
        TemperingScreen.fit(g, font, title, left + 6, top + 9, 55, INK, false);
        TemperingScreen.fit(g, font, tab("tabs.title." + position.chapter), left + 63, top + 9, span - 173, PLUM, true);
        var count = Component.translatable("journey.absmod.tabs.group", group() + 1,
                (TOPICS.size() + PER_GROUP - 1) / PER_GROUP);
        TemperingScreen.fit(g, font, count, left + span - 108, top + 9, 38, PLUM, true);
    }

    private final class Finder {
        private final List<String> pages;
        private final List<JournalSearch.Note> notes;
        private final EditBox input;
        private final Button previous, next;
        private List<JournalSearch.Hit> matches;

        Finder() {
            pages = ((GuideBookAccessor) book).absmod$getBook().pages().stream().map(Component::getString).toList();
            notes = new JournalLexicon(minecraft.getResourceManager()).index(TOPICS, pages);
            input = addRenderableWidget(new EditBox(font, left + 15, top + 33, span - 80, 12, index("hint")));
            input.setBordered(false);
            input.setTextShadow(false);
            input.setTextColor(INK);
            input.setHint(index("hint").withColor(0x985876));
            input.setMaxLength(80);
            input.setValue(position.query);
            input.setResponder(value -> {
                // EditBox also notifies on cursor motion, including restoring the previous focus.
                if (value.equals(position.query)) return;
                position.query = value;
                position.result = 0;
                filter();
            });
            previous = addRenderableWidget(TemperingScreen.button(left + span - 135, top + 4, 22, 18,
                    Component.literal("<"), b -> moveBy(-capacity)));
            next = addRenderableWidget(TemperingScreen.button(left + span - 32, top + 4, 22, 18,
                    Component.literal(">"), b -> moveBy(capacity)));
            addRenderableWidget(TemperingScreen.button(left + span - 56, top + 28, 46, 18,
                    index("clear"), b -> leave(true)));
            rows = new Row[capacity];
            for (int i = 0; i < capacity; i++) {
                rows[i] = addRenderableWidget(new Row(left + 10, top + 49 + 24 * i, span - 20, i, null));
            }
            addRenderableWidget(TemperingScreen.button(left + returnX, bottom, 55, 19,
                    text("back"), b -> leave(false)));
            filter();
            focus();
        }

        private MutableComponent index(String key) {
            return Component.translatable("guide.absmod.index." + key);
        }

        private void filter() {
            matches = JournalSearch.select(notes, position.query, pageCount);
            position.result = Math.clamp(position.result, 0, Math.max(0, matches.size() - 1));
            show();
        }

        private void show() {
            offset = position.result / capacity * capacity;
            for (int i = 0; i < rows.length; i++) {
                Row row = rows[i];
                row.visible = row.active = offset + i < matches.size();
                if (!row.visible) continue;
                var hit = matches.get(offset + i);
                if (hit.chapter() >= 0) {
                    var entry = TOPICS.get(hit.chapter()).get(hit.row());
                    row.bind(entry, hit.chapter());
                } else {
                    // Direct page jumps never create a false stamp or a fabricated task.
                    row.page = hit.page();
                    row.icon = new ItemStack(Items.BOOK);
                    row.setMessage(text("handbook"));
                    String line = pages.get(hit.page() - 1).strip().lines().findFirst().orElse("");
                    row.describe(Component.literal(line));
                }
            }
            previous.active = offset > 0;
            next.active = offset + capacity < matches.size();
        }

        private void moveBy(int amount) {
            if (matches.isEmpty()) return;
            int selected = getFocused() instanceof Row row ? offset + row.index : position.result;
            position.result = Math.clamp(selected + amount, 0, matches.size() - 1);
            if (position.result < offset || position.result >= offset + capacity) show();
            if (getFocused() != input) setFocused(rows[position.result - offset]);
        }

        private void focus() {
            setFocused(input);
            input.moveCursorToEnd(false);
            input.setHighlightPos(0);
        }

        private void leave(boolean clear) {
            if (clear) {
                position.query = "";
                position.result = 0;
            }
            position.searching = false;
            minecraft.setScreen(new GuideJournalScreen(book, position, back));
        }

        private boolean key(int key, int modifiers) {
            if (hasControlDown() || hasShiftDown() || hasAltDown()
                    || (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT
                    | GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_SUPER)) != 0) return false;
            switch (key) {
                case GLFW.GLFW_KEY_UP -> moveBy(-1);
                case GLFW.GLFW_KEY_DOWN -> moveBy(1);
                case GLFW.GLFW_KEY_PAGE_UP -> moveBy(-capacity);
                case GLFW.GLFW_KEY_PAGE_DOWN -> moveBy(capacity);
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                    if (getFocused() != input) return false;
                    if (!matches.isEmpty()) read(position.result - offset);
                }
                default -> { return false; }
            }
            return true;
        }

        private void render(GuiGraphics g) {
            TemperingScreen.fit(g, font, title.copy().append(" · ").append(text("find")),
                    left + 10, top + 9, span - 149, INK, false);
            int end = Math.min(offset + capacity, matches.size());
            String range = matches.isEmpty() ? "0 / 0" : (offset + 1) + "–" + end + " / " + matches.size();
            TemperingScreen.fit(g, font, Component.literal(range), left + span - 111, top + 9, 77, PLUM, true);
            TemperingScreen.panel(g, left + 10, top + 28, span - 70, 18,
                    input.isFocused() ? ROSE : RIM, 0xFFFFFFFF);
            if (matches.isEmpty()) TemperingScreen.fit(g, font, index("empty"),
                    left + 13, top + 45 + capacity * 12, span - 26, PLUM, true);
        }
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
        private final int index;
        private int page;
        private ItemStack icon = ItemStack.EMPTY;
        private Component hint = Component.empty();

        Row(int x, int y, int w, int index, JourneyLog.Entry entry) {
            super(x, y, w, 23, Component.empty(), b -> read(index), DEFAULT_NARRATION);
            this.index = index;
            if (entry != null) bind(entry, -1);
        }

        private void bind(JourneyLog.Entry entry, int chapter) {
            var name = tab(entry.key() + ".name");
            setMessage(chapter < 0 ? name : tab("chapter." + chapter).append(" · ").append(name));
            icon = entry.picture();
            page = entry.page();
            active = page > 0 && page <= pageCount;
            describe(active ? tab(entry.key() + ".action") : GuideRouteScreen.text("missing"));
        }

        private void describe(Component action) {
            hint = action;
            setTooltip(null);
            if (Math.max(font.width(getMessage()), font.width(hint)) * .78F > getWidth() - 76) {
                setTooltip(Tooltip.create(getMessage().copy().append("\n").append(hint)));
                setTooltipDelay(Duration.ofMillis(350));
            }
        }

        @Override protected MutableComponent createNarrationMessage() {
            return getMessage().copy().append(" ").append(hint).append(" ").append(GuideRouteScreen.text("page", page));
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            int x = getX(), y = getY();
            boolean hover = active && (isHoveredOrFocused()
                    || finder != null && getFocused() == finder.input && position.result == offset + index);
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
