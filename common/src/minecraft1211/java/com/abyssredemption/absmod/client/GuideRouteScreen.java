package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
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

/** A local table of contents. Navigation always returns to the very same vanilla book. */
public final class GuideRouteScreen extends Screen {
    private static final int FIELD_TRIAL_PAGE = 167;
    private static final int INK = 0xFF54243D, PLUM = 0xFF82375D, ROSE = 0xFFBF5079, JADE = 0xFF20665B;
    private static final int PAPER = 0xFFFFF7FA, RIM = 0xFFE2ABC4, TINT = 0xFFFFDFEB;
    private final BookViewScreen book;
    private final GuideIndexScreen.Session session;
    private final Position position;
    private final boolean fromIndex;
    private final List<GuideRoutes.Route> routes;
    private final int pageCount, current;
    private int left, top, span, bottom, columns, capacity, count, offset, returnX;
    private Tile[] tiles;
    private Button[] recipes;
    private boolean hasCards;
    private Button trial;
    private int trialStep;

    // The weakly keyed session may retain integers, never a screen, its book or a widget callback.
    static final class Position {
        int topic, step;
        boolean detail;
    }

    GuideRouteScreen(BookViewScreen book, GuideIndexScreen.Session session, Position position, boolean fromIndex) {
        super(text("open"));
        this.book = book;
        this.session = session;
        this.position = position;
        this.fromIndex = fromIndex;
        routes = GuideRoutes.all();
        var access = (GuideBookAccessor) book;
        pageCount = access.absmod$getBook().pages().size();
        current = access.absmod$getPage() + 1;
    }

    static MutableComponent text(String key, Object... args) {
        return Component.translatable("guide.absmod.routes." + key, args);
    }

    @Override protected void init() {
        span = Math.min(308, width - 12);
        if (position.topic >= routes.size()) {
            position.topic = position.step = 0;
            position.detail = false;
        }
        int pitch = position.detail ? 24 : 36;
        columns = position.detail || span < 266 ? 1 : 2;
        int rows = Math.clamp((height - 88) / pitch, 1, position.detail ? 6 : 4);
        capacity = rows * columns;
        count = position.detail ? routes.get(position.topic).steps().size() : routes.size();
        left = (width - span) / 2;
        top = (height - 80 - rows * pitch) / 2;
        bottom = top + 51 + rows * pitch;
        int index = Math.clamp(position.detail ? position.step : position.topic, 0, Math.max(0, count - 1));
        offset = index / capacity * capacity;

        var search = addRenderableWidget(TemperingScreen.button(left + span - 78, top + 4, 68, 19,
                Component.translatable("guide.absmod.index.open"), b -> session.open(book)));
        search.setTooltip(Tooltip.create(Component.translatable("guide.absmod.index.shortcut")));
        if (span >= 260) {
            var journal = addRenderableWidget(TemperingScreen.button(left + span - 150, top + 4, 68, 19,
                    GuideJournalScreen.text("open"), b -> session.journal(book)));
            journal.setTooltip(Tooltip.create(GuideJournalScreen.text("shortcut")));
        }
        int tileWidth = (span - 20 - 4 * (columns - 1)) / columns;
        tiles = new Tile[Math.min(capacity, count - offset)];
        recipes = new Button[tiles.length];
        hasCards = false;
        trial = null;
        for (int i = 0; i < tiles.length; ++i) {
            int x = left + 10 + i % columns * (tileWidth + 4);
            int y = top + 46 + i / columns * pitch;
            int row = offset + i;
            var step = position.detail ? routes.get(position.topic).steps().get(row) : null;
            boolean card = step != null && !GuideRecipeCards.ids(step).isEmpty();
            boolean link = step != null && !card && pageCount >= FIELD_TRIAL_PAGE
                    && routes.get(position.topic).key().equals("survey") && step.key().equals("opal");
            int rowWidth = tileWidth - (card || link ? 42 : 0);
            tiles[i] = addRenderableWidget(new Tile(x, y, rowWidth, pitch - (position.detail ? 1 : 3), row));
            if (card) {
                hasCards = true;
                recipes[i] = addRenderableWidget(TemperingScreen.button(x + tileWidth - 40, y + 1, 40, 21,
                        GuideRecipeScreen.text("open"), button -> viewRecipe(row)));
                recipes[i].active = tiles[i].active;
                recipes[i].setTooltip(Tooltip.create(GuideRecipeScreen.text("shortcut", tiles[i].getMessage())));
            } else if (link) {
                trialStep = row;
                trial = addRenderableWidget(TemperingScreen.button(x + tileWidth - 40, y + 1, 40, 21,
                        text("trial"), button -> readPage(row, FIELD_TRIAL_PAGE)));
                trial.setTooltip(Tooltip.create(text("trial_tip", FIELD_TRIAL_PAGE)));
            }
        }
        if (position.detail)
            addRenderableWidget(TemperingScreen.button(left + 10, bottom, 78, 19, text("themes"), b -> back()));
        else
            addRenderableWidget(TemperingScreen.button(left + 10, bottom, 78, 19, GuideCompanionScreen.text("open"),
                    b -> session.suggestions(book, this::reopen)));
        boolean compact = GuideFooter.compact(width, height, left + span - 10, bottom);
        returnX = compact ? 169 : span - 100;
        addRenderableWidget(TemperingScreen.button(left + returnX, bottom, compact ? 67 : 90, 19,
                Component.translatable("guide.absmod.index.read"), b -> minecraft.setScreen(book)));
        if (tiles.length > 0 && tiles[index - offset].active) setInitialFocus(tiles[index - offset]);
    }

    @Override protected void setInitialFocus() {
        // Preserve the restored row even when Minecraft applies its default keyboard focus after init.
        if (getFocused() == null) super.setInitialFocus();
    }

    private void viewRecipe(int index) {
        if (minecraft.screen != this || !position.detail || index < offset || index >= offset + tiles.length) return;
        var button = recipes[index - offset];
        if (button == null || !button.active) return;
        position.step = index;
        minecraft.setScreen(new GuideRecipeScreen(minecraft, routes.get(position.topic).steps().get(index), this::reopen));
    }

    private void choose(int index) {
        if (minecraft.screen != this || index < 0 || index >= count) return;
        if (!position.detail) {
            if (index != position.topic) position.step = 0;
            position.topic = index;
            position.detail = true;
            reopen();
        } else {
            readPage(index, routes.get(position.topic).steps().get(index).page());
        }
    }

    private void readPage(int index, int page) {
        if (minecraft.screen != this || page < 1 || page > pageCount) return;
        position.step = index;
        book.setPage(page - 1);
        minecraft.setScreen(book);
    }

    /** Preserve both the step and its focused control when returning from the reading journal. */
    Runnable resumeAfterJournal() {
        var focus = getFocused();
        int row = focusIndex();
        boolean link = trial != null && focus == trial;
        boolean card = focus != null && row >= offset && row - offset < recipes.length && focus == recipes[row - offset];
        if (focus instanceof Tile || link || card) {
            if (position.detail) position.step = row;
            else if (position.topic != row) {
                position.topic = row;
                position.step = 0;
            }
        }
        return () -> {
            minecraft.setScreen(this);
            if (link && trial != null) setFocused(trial);
            if (card && row >= offset && row - offset < recipes.length && recipes[row - offset] != null)
                setFocused(recipes[row - offset]);
        };
    }

    private void reopen() {
        minecraft.setScreen(new GuideRouteScreen(book, session, position, fromIndex));
    }

    private void back() {
        if (position.detail) {
            position.detail = false;
            reopen();
        } else if (fromIndex) session.open(book);
        else minecraft.setScreen(book);
    }

    @Override public void onClose() { back(); }

    private int focusIndex() {
        if (getFocused() instanceof Tile tile) return tile.index;
        if (trial != null && getFocused() == trial) return trialStep;
        for (int i = 0; i < recipes.length; i++)
            if (recipes[i] != null && getFocused() == recipes[i]) return offset + i;
        return offset;
    }

    private void moveTo(int target) {
        if (count == 0) return;
        target = Math.clamp(target, 0, count - 1);
        if (target >= offset && target < offset + tiles.length) {
            if (tiles[target - offset].active) setFocused(tiles[target - offset]);
        } else {
            if (position.detail) position.step = target;
            else {
                position.topic = target;
                position.step = 0;
            }
            reopen();
        }
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical == 0) return false;
        moveTo(focusIndex() + (vertical > 0 ? -1 : 1));
        return true;
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (session.journalShortcut(book, key, scanCode, modifiers)) return true;
        if (key == GLFW.GLFW_KEY_F && GuideShortcut.available(this, null, key, scanCode, modifiers)) {
            session.open(book);
            return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_R && GuideShortcut.available(this, null, key, scanCode, modifiers)) {
            back();
            return true;
        }
        if (!hasControlDown() && !hasAltDown()) {
            int hotkey = key >= GLFW.GLFW_KEY_KP_1 ? key - GLFW.GLFW_KEY_KP_1 : key - GLFW.GLFW_KEY_1;
            if (hotkey >= 0 && hotkey < tiles.length) {
                if (tiles[hotkey].active) choose(offset + hotkey);
                return true;
            }
            int here = focusIndex();
            if (key == GLFW.GLFW_KEY_T && !hasShiftDown() && trial != null && here == trialStep
                    && (getFocused() instanceof Tile || getFocused() == trial)) {
                readPage(here, FIELD_TRIAL_PAGE);
                return true;
            }
            if (key == GLFW.GLFW_KEY_C && position.detail && here - offset < recipes.length
                    && recipes[here - offset] != null
                    && (getFocused() instanceof Tile || getFocused() == recipes[here - offset])) {
                viewRecipe(here);
                return true;
            }
            switch (key) {
                case GLFW.GLFW_KEY_LEFT -> moveTo(here - 1);
                case GLFW.GLFW_KEY_RIGHT -> moveTo(here + 1);
                case GLFW.GLFW_KEY_UP -> moveTo(here - columns);
                case GLFW.GLFW_KEY_DOWN -> moveTo(here + columns);
                case GLFW.GLFW_KEY_PAGE_UP -> moveTo(here - capacity);
                case GLFW.GLFW_KEY_PAGE_DOWN -> moveTo(here + capacity);
                case GLFW.GLFW_KEY_HOME -> moveTo(0);
                case GLFW.GLFW_KEY_END -> moveTo(count - 1);
                default -> { return super.keyPressed(key, scanCode, modifiers); }
            }
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private void draw(GuiGraphics graphics, Component label, int x, int y, int room, int color) {
        TemperingScreen.fit(graphics, font, label, x, y, room, color, false);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        renderTransparentBackground(g);
        TemperingScreen.panel(g, left, top, span, bottom - top + 29, PLUM, PAPER);
        g.fill(left + 1, top + 1, left + span - 1, top + 26, TINT);
        draw(g, position.detail ? routes.get(position.topic).name() : title, left + 11, top + 10, span - (span >= 260 ? 166 : 94), INK);
        var prompt = trial != null ? text("trial_prompt")
                : hasCards ? GuideRecipeScreen.text("prompt") : text(position.detail ? "choose_step" : "choose_topic");
        draw(g, prompt, left + 11, top + 32, span - 22, PLUM);
        int start = 94;
        var caption = count > capacity ? text("range", offset + 1, offset + tiles.length, count)
                : text(position.detail ? "keys_step" : "keys_topic", tiles.length);
        draw(g, caption, left + start, bottom + 5, returnX - start - 4, PLUM);
    }

    private final class Tile extends Button {
        private final int index, page;
        private final ItemStack icon;
        private final Component summary, corner;
        private final String key;

        Tile(int x, int y, int w, int h, int index) {
            super(x, y, w, h, Component.empty(), button -> choose(index), DEFAULT_NARRATION);
            this.index = index;
            key = Integer.toString(index - offset + 1);
            if (position.detail) {
                var step = routes.get(position.topic).steps().get(index);
                page = step.page();
                active = page >= 1 && page <= pageCount;
                setMessage(step.name());
                summary = active ? step.hint() : text("missing");
                corner = active ? text("page", page) : Component.literal("–");
                icon = step.icon();
            } else {
                var route = routes.get(index);
                page = 0;
                active = !route.steps().isEmpty();
                setMessage(route.name());
                summary = active ? text("summary", route.steps().size(), route.steps().getFirst().page()) : text("missing");
                corner = Component.empty();
                icon = route.icon();
            }
            int room = position.detail ? w - 70 : w - 35;
            if (font.width(getMessage()) * .78F > room || font.width(summary) * .78F > room)
                setTooltip(Tooltip.create(getMessage().copy().append("\n").append(summary)));
        }

        @Override protected MutableComponent createNarrationMessage() {
            return getMessage().copy().append(" ").append(summary).append(" ").append(corner);
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            int x = getX(), y = getY();
            boolean focus = isFocused(), here = page == current;
            int edge = focus ? PLUM : isHovered() ? ROSE : RIM;
            TemperingScreen.panel(g, x, y, width, height, edge, focus ? TINT : isHovered() ? 0xFFFFEEF4 : 0xFFFFFDFD);
            if (here || focus) g.fill(x + 1, y + 2, x + 3, y + height - 2, here ? JADE : ROSE);
            g.renderItem(icon, x + 5, y + (height - 16) / 2);
            g.drawString(font, key, x + 24, y + (height - 8) / 2, PLUM, false);
            int room = position.detail ? width - 70 : width - 35;
            draw(g, getMessage(), x + 32, y + (position.detail ? 2 : 5), room, INK);
            draw(g, summary, x + 32, y + (position.detail ? 12 : 19), room, PLUM);
            if (!position.detail) return;
            int labelX = x + width - 36;
            TemperingScreen.fit(g, font, corner, labelX, y + 2, 33, here ? JADE : PLUM, true);
            boolean saved = active && session.saved(page);
            var status = here ? text(saved ? "here_saved" : "here") : Component.literal(saved ? "★" : ">");
            TemperingScreen.fit(g, font, status, labelX, y + 12, 33, here ? JADE : ROSE, true);
        }
    }
}
