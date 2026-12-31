package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.client.GuideCompanionCards.Card;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import com.abyssredemption.absmod.network.GuideCompanionPayload;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** A short, read-only companion to the open handbook. Offhand links navigate, never activate items. */
public final class GuideCompanionScreen extends Screen {
    private static final int HAND_ROWS = 5;
    private static final int INK = 0xFF54243D, PLUM = 0xFF82375D, ROSE = 0xFFB73668, JADE = 0xFF20665B;
    private static final int PAPER = 0xFFFFF7FA, RIM = 0xFFE2ABC4, TINT = 0xFFFFDFEB;
    private final BookViewScreen book;
    private final GuideIndexScreen.Session session;
    private final Runnable back;
    private final List<Card> cards;
    private final List<Card> shortcuts;
    private final int current;
    private boolean hands;
    private int selection, handIndex, left, top, span, returnX;
    private Tile[] rows;
    private Button recipe;
    private int recipeIndex;

    GuideCompanionScreen(BookViewScreen book, GuideIndexScreen.Session session, GuideCompanionPayload payload,
                         Runnable back) {
        super(text("open"));
        this.book = book;
        this.session = session;
        this.back = back;
        var access = (GuideBookAccessor) book;
        int size = access.absmod$getBook().pages().size();
        current = access.absmod$getPage() + 1;
        cards = GuideCompanionCards.collect(Minecraft.getInstance(), payload, size);
        shortcuts = GuideCompanionCards.shortcuts(size).stream().map(row -> new Card(row, null)).toList();
    }

    static MutableComponent text(String key, Object... args) {
        return Component.translatable("guide.absmod.next." + key, args);
    }

    private int offset() {
        return hands ? handIndex / HAND_ROWS * HAND_ROWS : 0;
    }

    private List<Card> visible() {
        if (!hands) return cards;
        return shortcuts.subList(offset(), Math.min(shortcuts.size(), offset() + HAND_ROWS));
    }

    public List<Integer> visiblePages() {
        return visible().stream().map(card -> card.row().page()).toList();
    }

    public List<Component> visibleActions() {
        return visible().stream().map(card -> card.row().action()).toList();
    }

    private Button button(int x, int y, int w, Component label, Button.OnPress action) {
        return addRenderableWidget(TemperingScreen.button(left + x, top + y, w, 19, label, action));
    }

    @Override protected void init() {
        span = Math.min(308, width - 12);
        left = (width - span) / 2;
        top = (height - 224) / 2;
        boolean compact = GuideFooter.compact(width, height, left + span - 10, top + 195);
        returnX = compact ? 185 : span - 95;
        var switcher = button(span - 121, 5, 111, text(hands ? "open" : "shortcuts"), b -> toggle());
        switcher.active = hands || !shortcuts.isEmpty();
        var list = visible();
        rows = new Tile[list.size()];
        recipe = null;
        recipeIndex = -1;
        int pitch = hands ? 28 : 36;
        for (int i = 0; i < rows.length; ++i) {
            int y = 45 + i * pitch;
            var card = list.get(i);
            boolean craft = card.recipe() != null;
            rows[i] = addRenderableWidget(new Tile(left + 10, top + y, span - (craft ? 65 : 20),
                    pitch - 2, i, card));
            if (craft) {
                recipeIndex = i;
                recipe = button(span - 52, y + 7, 42, GuideRecipeScreen.text("open"), b -> craft());
                recipe.setTooltip(Tooltip.create(GuideRecipeScreen.text("shortcut", card.row().title())));
            }
        }
        if (hands) {
            button(56, 195, 58, text("previous"), b -> turn(-1)).active = offset() > 0;
            button(120, 195, 60, text("following"), b -> turn(1)).active = offset() + HAND_ROWS < shortcuts.size();
        }
        button(returnX, 195, compact ? 51 : 85, text("back"), b -> onClose());
        if (rows.length > 0) setInitialFocus(rows[hands ? handIndex - offset() : selection]);
    }

    @Override protected void setInitialFocus() {
        if (getFocused() == null) super.setInitialFocus();
    }

    private void toggle() {
        if (minecraft.screen != this || (!hands && shortcuts.isEmpty())) return;
        remember();
        hands = !hands;
        rebuildWidgets();
    }

    private void remember() {
        if (getFocused() instanceof Tile tile) {
            if (hands) handIndex = offset() + tile.index;
            else selection = tile.index;
        } else if (recipe != null && getFocused() == recipe) {
            selection = recipeIndex;
        }
    }

    Runnable resume() {
        remember();
        boolean fromRecipe = recipe != null && getFocused() == recipe;
        return () -> {
            minecraft.setScreen(this);
            if (fromRecipe && recipe != null) setFocused(recipe);
        };
    }

    private void craft() {
        if (minecraft.screen != this || hands || recipe == null) return;
        selection = recipeIndex;
        var step = cards.get(selection).recipe();
        if (step != null) minecraft.setScreen(new GuideRecipeScreen(minecraft, step, () -> minecraft.setScreen(this)));
    }

    private void read(int page) {
        if (minecraft.screen != this) return;
        book.setPage(page - 1);
        minecraft.setScreen(book);
    }

    @Override public void onClose() {
        if (hands) toggle();
        else back.run();
    }

    private void turn(int direction) {
        if (!hands) return;
        int first = offset() + direction * HAND_ROWS;
        if (first >= 0 && first < shortcuts.size()) move(first);
    }

    private void move(int index) {
        if (rows.length == 0) return;
        int previous = offset();
        if (hands) handIndex = Math.clamp(index, 0, shortcuts.size() - 1);
        else selection = Math.clamp(index, 0, cards.size() - 1);
        if (offset() != previous) rebuildWidgets();
        else setFocused(rows[hands ? handIndex - offset() : selection]);
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        boolean handled = super.mouseClicked(mx, my, button);
        // Vanilla focuses the clicked button after its callback. A page rebuild has already removed that button.
        if (handled && minecraft.screen == this && getFocused() != null && !children().contains(getFocused())) {
            setDragging(false);
            setFocused(rows.length == 0 ? null : rows[hands ? handIndex - offset() : selection]);
        }
        return handled;
    }

    @Override public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (vertical == 0) return false;
        remember();
        move((hands ? handIndex : selection) + (vertical > 0 ? -1 : 1));
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (session.journalShortcut(book, key, scan, mods)) return true;
        if (key == GLFW.GLFW_KEY_F && GuideShortcut.available(this, null, key, scan, mods)) {
            session.open(book);
            return true;
        }
        if (key == GLFW.GLFW_KEY_R && GuideShortcut.available(this, null, key, scan, mods)) {
            back.run();
            return true;
        }
        if (!hasControlDown() && !hasAltDown()) {
            remember();
            int index = hands ? handIndex : selection;
            switch (key) {
                case GLFW.GLFW_KEY_BACKSPACE -> onClose();
                case GLFW.GLFW_KEY_HOME -> move(0);
                case GLFW.GLFW_KEY_END -> move(Integer.MAX_VALUE);
                case GLFW.GLFW_KEY_UP -> move(index - 1);
                case GLFW.GLFW_KEY_DOWN -> move(index + 1);
                case GLFW.GLFW_KEY_PAGE_UP -> turn(-1);
                case GLFW.GLFW_KEY_PAGE_DOWN -> turn(1);
                case GLFW.GLFW_KEY_C -> {
                    if (recipe != null && (getFocused() == recipe || getFocused() == rows[recipeIndex])) craft();
                    else return super.keyPressed(key, scan, mods);
                }
                default -> { return super.keyPressed(key, scan, mods); }
            }
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float tick) {
        renderTransparentBackground(g);
        TemperingScreen.panel(g, left, top, span, 224, PLUM, PAPER);
        g.fill(left + 1, top + 1, left + span - 1, top + 28, TINT);
        TemperingScreen.fit(g, font, text(hands ? "shortcuts" : "open"), left + 12, top + 10, span - 140, INK, false);
        TemperingScreen.fit(g, font, text(hands ? "read" : "snapshot"), left + 12, top + 32, span - 24, PLUM, false);
        if (rows.length == 0)
            TemperingScreen.fit(g, font, text("empty"), left + 12, top + 100, span - 24, PLUM, true);
        var caption = hands ? Component.literal((offset() / HAND_ROWS + 1) + " / "
                + (shortcuts.size() + HAND_ROWS - 1) / HAND_ROWS) : text(recipe != null ? "recipe" : "hint");
        TemperingScreen.fit(g, font, caption, left + 12, top + 200, hands ? 40 : returnX - 16, PLUM, false);
    }

    private final class Tile extends Button {
        private final int index;
        private final int page;
        private final ItemStack picture;
        private final Component action;

        Tile(int x, int y, int w, int h, int index, Card card) {
            super(x, y, w, h, card.row().title(), button -> read(card.row().page()), DEFAULT_NARRATION);
            this.index = index;
            page = card.row().page();
            picture = card.row().picture();
            action = card.row().action();
            if (font.width(action) * .78F > w - 34 || font.width(getMessage()) * .78F > w - 78)
                setTooltip(Tooltip.create(getMessage().copy().append("\n").append(action)));
        }

        @Override protected MutableComponent createNarrationMessage() {
            return getMessage().copy().append(" ").append(action).append(" ").append(GuideRouteScreen.text("page", page));
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
            int x = getX(), y = getY();
            int edge = isFocused() ? PLUM : isHovered() ? ROSE : RIM;
            TemperingScreen.panel(g, x, y, width, height, edge, isFocused() ? TINT : isHovered() ? 0xFFFFEFF5 : 0xFFFFFDFD);
            if (isFocused() || page == current)
                g.fill(x + 1, y + 2, x + 3, y + height - 2, page == current ? JADE : ROSE);
            g.renderItem(picture, x + 6, y + (height - 16) / 2);
            int first = y + (hands ? 3 : 5);
            TemperingScreen.fit(g, font, getMessage(), x + 28, first, width - 78, INK, false);
            TemperingScreen.fit(g, font, GuideRouteScreen.text("page", page), x + width - 45, first, 40, JADE, true);
            TemperingScreen.fit(g, font, action, x + 28, y + (hands ? 14 : 19), width - 34, PLUM, false);
        }
    }
}
