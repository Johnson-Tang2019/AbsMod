package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import com.abyssredemption.absmod.network.GuideCompanionPayload;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** A searchable companion to the existing book. Never replace its renderer, links or page controls. */
public final class GuideIndexScreen extends Screen {
    private static final int INK = 0xFF54243D, PLUM = 0xFF82375D, ROSE = 0xFFBF5079;
    private static final int PAPER = 0xFFFFF7FA, RIM = 0xFFE2ABC4, TINT = 0xFFFFDFEB;
    private static final int ROW = 23;
    private final BookViewScreen book;
    private final Session session;
    private int left, top, span, rows, bottom, returnX;
    private Button previous, next, favorites;
    private EditBox search;
    private Result[] results;
    private List<String> pages;
    private GuideSearch.Titles titles;
    private List<GuideSearch.Match> matches = List.of();

    private GuideIndexScreen(BookViewScreen book, Session session) {
        super(text("title"));
        this.book = book;
        this.session = session;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("guide.absmod.index." + key, args);
    }

    private static int current(BookViewScreen book) {
        return ((GuideBookAccessor) book).absmod$getPage() + 1;
    }

    private static boolean matches(ItemStack stack, BookViewScreen.BookAccess access) {
        return stack.getItem() instanceof FieldGuideItem && access.equals(BookViewScreen.BookAccess.fromItem(stack));
    }

    public static Session forHandbook(BookViewScreen book, GuideCompanionPayload payload) {
        var mc = Minecraft.getInstance();
        var access = ((GuideBookAccessor) book).absmod$getBook();
        if (mc.player == null || access == null || access.pages().isEmpty()) return null;
        if (!matches(mc.player.getMainHandItem(), access) && !matches(mc.player.getOffhandItem(), access)) return null;
        for (int i = 0; i < access.pages().size(); ++i) {
            if (!(access.pages().get(i).getContents() instanceof TranslatableContents entry)
                    || !entry.getKey().equals("guide.absmod.page." + (i + 1))) return null;
        }
        return new Session(new GuideNotes(mc.gameDirectory.toPath()),
                matches(mc.player.getMainHandItem(), access) ? payload : GuideCompanionPayload.EMPTY);
    }

    /** An open book keeps its query while visiting pages. It never becomes a global search history. */
    public static final class Session {
        private final GuideNotes notes;
        private final GuideRouteScreen.Position routes = new GuideRouteScreen.Position();
        private final GuideJournalScreen.Position journal = new GuideJournalScreen.Position();
        private String query = "";
        private int offset = -1;
        int controlTab;
        private boolean savedOnly, opening;

        private final GuideCompanionPayload snapshot;

        private Session(GuideNotes notes, GuideCompanionPayload snapshot) {
            this.notes = notes;
            this.snapshot = snapshot;
        }

        void suggestions(BookViewScreen book, Runnable back) {
            show(new GuideCompanionScreen(book, this, snapshot, back));
        }

        public void attach(BookViewScreen book, Consumer<Button> add) {
            // Vanilla book: 192 pixels across, Done at y=196..216. Keep controls outside both.
            int x = book.width / 2 + 97;
            int room = Math.min(72, book.width - x - 4);
            if (room < 28) {
                if (book.height < 238) return; // Ctrl+F and Ctrl+R remain available.
                add.accept(TemperingScreen.button(book.width / 2 - 42, 218, 84, 16, text("open"), b -> open(book)));
                return;
            }
            var index = TemperingScreen.button(x, 22, room, 19, text("open"), b -> open(book));
            index.setTooltip(Tooltip.create(text("shortcut")));
            add.accept(index);
            var paths = TemperingScreen.button(x, 66, room, 19,
                    GuideRouteScreen.text(room < 48 ? "short" : "open"), b -> routes(book));
            paths.setTooltip(Tooltip.create(GuideRouteScreen.text("shortcut")));
            add.accept(paths);
            var controls = TemperingScreen.button(x, 88, room, 19,
                    GuideControlsScreen.text(room < 48 ? "short" : "open"), b -> controls(book));
            controls.setTooltip(Tooltip.create(GuideControlsScreen.text("shortcut")));
            add.accept(controls);
            if (room < 48) return;
            add.accept(new Button(x, 44, room, 19, text("save"), b -> notes.toggle(current(book)), source -> source.get()) {
                @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
                    boolean marked = notes.saved(current(book));
                    setMessage(text(marked ? "saved" : "save"));
                    boolean highlight = marked || isHoveredOrFocused();
                    panel(g, getX(), getY(), getWidth(), getHeight(), PLUM, highlight ? PLUM : TINT);
                    g.drawCenteredString(Minecraft.getInstance().font, getMessage(), getX() + getWidth() / 2,
                            getY() + 5, highlight ? 0xFFFFFFFF : INK);
                }
            });
        }

        public void open(BookViewScreen book) {
            show(new GuideIndexScreen(book, this));
        }

        public void routes(BookViewScreen book) {
            show(new GuideRouteScreen(book, this, routes, Minecraft.getInstance().screen instanceof GuideIndexScreen));
        }

        private void controls(BookViewScreen book) {
            show(new GuideControlsScreen(book, this));
        }

        /** Do not intercept keys assigned to another active screen action. */
        public boolean controlsShortcut(BookViewScreen book, int key, int scan, int modifiers) {
            if (key != GLFW.GLFW_KEY_K || Minecraft.getInstance().screen != book
                    || !availableChord(key, scan, modifiers)) return false;
            controls(book);
            return true;
        }

        /** Local to this ordinary book. Leave other GUI bindings and injected text widgets alone. */
        public boolean journalShortcut(BookViewScreen book, int key, int scan, int modifiers) {
            return key == GLFW.GLFW_KEY_J && availableChord(key, scan, modifiers) && journal(book);
        }

        private static boolean availableChord(int key, int scan, int modifiers) {
            // A quick release can precede the render-thread callback. Keep the press-time modifiers.
            int modifier = Minecraft.ON_OSX ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL;
            if (((modifiers & modifier) == 0 && !hasControlDown())
                    || hasAltDown() || hasShiftDown()
                    || (modifiers & (GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SHIFT)) != 0) return false;
            var mc = Minecraft.getInstance();
            var screen = mc.screen;
            if (screen == null) return false;
            var focus = screen.getFocused();
            if (focus != null && !(focus instanceof Button)
                    && !(screen instanceof GuideIndexScreen index && focus == index.search)) return false;
            for (var mapping : mc.options.keyMappings) {
                if (mapping.matches(key, scan) && mapping.isConflictContextAndModifierActive()) return false;
            }
            return true;
        }

        boolean journal(BookViewScreen book) {
            var mc = Minecraft.getInstance();
            var previous = mc.screen;
            if (previous != book && !(previous instanceof GuideIndexScreen index && index.book == book)
                    && !(previous instanceof GuideRouteScreen) && !(previous instanceof GuideCompanionScreen)) return false;
            Runnable back = previous instanceof GuideRouteScreen route ? route.resumeAfterJournal()
                    : previous instanceof GuideCompanionScreen companion ? companion.resume() : () -> mc.setScreen(previous);
            show(new GuideJournalScreen(book, journal, back));
            return true;
        }

        boolean saved(int page) { return notes.saved(page); }

        private void show(Screen screen) {
            opening = true;
            try {
                Minecraft.getInstance().setScreen(screen);
            } finally {
                opening = false;
            }
        }

        public boolean finish(BookViewScreen book) {
            if (opening) return false;
            notes.remember(current(book));
            return true;
        }
    }

    @Override protected void init() {
        pages = ((GuideBookAccessor) book).absmod$getBook().pages().stream().map(Component::getString).toList();
        titles = GuideSearch.titles(JourneyLog.PAGES, JourneyLog.Entry::page, JourneyLog.Entry::key, I18n::get);
        for (var route : GuideRoutes.all()) {
            for (var step : route.steps()) titles.add(step.page(), step.name().getString(), route.name().getString());
        }
        span = Math.min(332, width - 12);
        rows = Math.clamp((height - 98) / ROW, 1, 8);
        left = (width - span) / 2;
        top = (height - 86 - rows * ROW) / 2;
        bottom = top + 58 + rows * ROW;
        if (session.offset < 0) session.offset = (current(book) - 1) / rows * rows;
        int right = left + span;
        int last = session.notes.last();
        if (span >= 290) {
            var routes = button(right - 214, top + 5, 64, GuideRouteScreen.text("open"), b -> session.routes(book));
            routes.setTooltip(Tooltip.create(GuideRouteScreen.text("shortcut")));
        }
        var resume = button(right - 145, top + 5, 69, text("last", last), b -> jump(last));
        resume.visible = last > 0 && last <= pages.size() && span >= 240;
        favorites = button(right - 73, top + 5, 65, Component.empty(), b -> {
            session.savedOnly = !session.savedOnly;
            session.offset = 0;
            filter();
        });
        search = addRenderableWidget(new EditBox(font, left + 14, top + 34, span - 83, 12, text("hint")));
        search.setBordered(false);
        search.setTextShadow(false);
        search.setTextColor(INK);
        search.setMaxLength(80);
        search.setHint(text("hint").copy().withColor(0x985876));
        search.setValue(session.query);
        search.setResponder(value -> {
            if (value.equals(session.query)) return;
            session.query = value;
            session.offset = 0;
            filter();
        });
        button(right - 60, top + 29, 52, text("clear"), b -> {
            session.offset = 0;
            search.setValue("");
            filter();
            setFocused(search);
        });
        results = new Result[rows];
        for (int i = 0; i < rows; ++i) {
            int index = i;
            results[i] = addRenderableWidget(new Result(left + 9, top + 53 + i * ROW, span - 18,
                    b -> jump(results[index].entry.page())));
        }
        previous = button(left + 9, bottom, 24, Component.literal("<"), b -> move(-1));
        next = button(left + 108, bottom, 24, Component.literal(">"), b -> move(1));
        returnX = GuideFooter.compact(width, height, right - 9, bottom) ? left + 170 : right - 78;
        button(returnX, bottom, 69, text("read"), b -> onClose());
        filter();
    }

    @Override protected void setInitialFocus() { setInitialFocus(search); }

    private Button button(int x, int y, int w, Component title, Button.OnPress action) {
        return addRenderableWidget(TemperingScreen.button(x, y, w, 19, title, action));
    }

    private void filter() {
        matches = GuideSearch.select(pages, session.query, page -> !session.savedOnly || session.notes.saved(page), titles);
        showRows();
    }

    private void showRows() {
        session.offset = Math.clamp(session.offset / rows, 0, Math.max(0, matches.size() - 1) / rows) * rows;
        for (int i = 0; i < rows; ++i) {
            var row = results[i];
            row.visible = session.offset + i < matches.size();
            if (!row.visible) continue;
            row.entry = matches.get(session.offset + i);
            row.setMessage(Component.literal(row.entry.page() + " " + row.entry.heading()));
        }
        previous.active = session.offset > 0;
        next.active = session.offset + rows < matches.size();
        favorites.setMessage(text(session.savedOnly ? "all" : "favorites"));
    }

    private void move(int direction) {
        session.offset += direction * rows;
        showRows();
    }

    private void jump(int page) {
        if (page > 0 && page <= pages.size()) book.setPage(page - 1);
        onClose();
    }

    @Override public void onClose() { minecraft.setScreen(book); }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (session.journalShortcut(book, key, scanCode, modifiers)) return true;
        if (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN) {
            move(key == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_R && hasControlDown()) {
            session.routes(book);
            return true;
        }
        if (key == GLFW.GLFW_KEY_F && hasControlDown()) {
            setFocused(search);
            search.moveCursorToEnd(false);
            search.setHighlightPos(0);
            return true;
        }
        if (search.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            if (!matches.isEmpty()) jump(matches.get(session.offset).page());
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical == 0) return false;
        move(vertical > 0 ? -1 : 1);
        return true;
    }

    private static void panel(GuiGraphics g, int x, int y, int w, int h, int rim, int fill) {
        g.fill(x + 1, y, x + w - 1, y + h, rim);
        g.fill(x, y + 1, x + w, y + h - 1, rim);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float tick) {
        renderTransparentBackground(g);
        panel(g, left, top, span, bottom - top + 28, PLUM, PAPER);
        g.fill(left + 1, top + 1, left + span - 1, top + 26, TINT);
        g.drawString(font, title, left + 11, top + 10, INK, false);
        panel(g, left + 9, top + 29, span - 73, 19, search.isFocused() ? ROSE : RIM, 0xFFFFFFFF);
        int end = Math.min(session.offset + rows, matches.size());
        String label = matches.isEmpty() ? "0 / 0" : (session.offset + 1) + "–" + end + " / " + matches.size();
        TemperingScreen.fit(g, font, Component.literal(label), left + 35, bottom + 5, 71, PLUM, true);
        if (matches.isEmpty()) {
            var empty = text(session.savedOnly ? "none_saved" : "empty");
            g.drawString(font, empty, width / 2 - font.width(empty) / 2, top + 49 + rows * ROW / 2, PLUM, false);
        }
        if (session.notes.temporary() && span >= 300)
            TemperingScreen.fit(g, font, text("temporary"), left + 135, bottom + 5, returnX - left - 138, ROSE, true);
    }

    private String shorten(String line, int size) {
        return font.width(line) <= size ? line : font.plainSubstrByWidth(line, size - font.width("…")) + "…";
    }

    private final class Result extends Button {
        private GuideSearch.Match entry;

        Result(int x, int y, int w, OnPress action) {
            super(x, y, w, ROW - 1, Component.empty(), action, DEFAULT_NARRATION);
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
            int x = getX(), y = getY();
            boolean here = entry.page() == current(book);
            boolean focus = isHoveredOrFocused();
            g.fill(x, y, x + width, y + height, focus ? TINT : 0xFFFFFFFF);
            g.fill(x, y, x + (here ? 3 : 1), y + height, here || focus ? ROSE : RIM);
            String number = Integer.toString(entry.page());
            g.drawString(font, number, x + 17 - font.width(number) / 2, y + 7, PLUM, false);
            g.drawString(font, shorten(entry.heading(), width - 49), x + 34, y + 2, INK, false);
            g.drawString(font, shorten(entry.excerpt(), width - 49), x + 34, y + 12, PLUM, false);
            if (session.notes.saved(entry.page())) g.drawString(font, "★", x + width - 13, y + 7, ROSE, false);
        }
    }
}
