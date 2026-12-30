package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** In-book control reference. Read the installed bindings, never create, reset or press them. */
final class GuideControlsScreen extends Screen {
    private static final int INK = 0xFF51223B, PLUM = 0xFF7D3559, PAPER = 0xFFFFF8FA;
    private static final int ROSE = 0xFFAF3867, RIM = 0xFFE8B5CA, BLUSH = 0xFFFFE2EC;
    private static final int MINT = 0xFFD8F3E9, LEAF = 0xFF216350, MUTED = 0xFF78606E;
    private static final int WHITE = 0xFFFFFFFF, STEP = 24;
    private record Action(String name, int page, String mapping, String together) {
        Action(String name, int page, String mapping) {
            this(name, page, mapping, null);
        }
    }

    private record Section(String name, List<Action> actions) {}

    private static final List<Section> SECTIONS = List.of(
            new Section("common", List.of(
                    new Action("heavy", 9, "key.absmod.heavy"),
                    new Action("mode", 91, BladeKeys.FIRE_MODE),
                    new Action("curios", 112, BladeKeys.CURIOS),
                    new Action("framing", 160, "key.absmod.blade_view"),
                    new Action("step", 173, "key.absmod.mineral_step"),
                    new Action("hud", 112, "key.absmod.combat_hud"))),
            new Section("weapons", List.of(
                    new Action("attack", 9, "key.attack"),
                    new Action("guard", 179, "key.use"),
                    new Action("spirit", 10, "key.sneak", "key.use"),
                    new Action("bow", 63, "key.use"),
                    new Action("staff", 64, "key.use"),
                    new Action("fold", 172, "key.absmod.field_temper_fold"))),
            new Section("gun", List.of(
                    new Action("shoot", 91, "key.tacz.shoot.desc"),
                    new Action("aim", 91, "key.tacz.aim.desc"),
                    new Action("reload", 90, "key.tacz.reload.desc"),
                    new Action("mode", 91, BladeKeys.FIRE_MODE),
                    new Action("zoom", 91, "key.tacz.zoom.desc"),
                    new Action("inspect", 91, "key.tacz.inspect.desc"))));

    private final BookViewScreen book;
    private final Button[] tabs = new Button[SECTIONS.size()];
    private final Row[] rows = new Row[6];
    private final Map<String, KeyMapping> bindings = new HashMap<>();
    private int left, top, span;
    private final GuideIndexScreen.Session session;

    GuideControlsScreen(BookViewScreen book, GuideIndexScreen.Session session) {
        super(text("title"));
        this.book = book;
        this.session = session;
    }

    static Component text(String key, Object... args) {
        return Component.translatable("guide.absmod.controls." + key, args);
    }

    @Override protected void init() {
        // Returning from the vanilla settings screen also re-reads keyboard, mouse and modifier changes.
        bindings.clear();
        for (var mapping : minecraft.options.keyMappings) bindings.put(mapping.getName(), mapping);
        span = Math.min(width - 12, 358);
        left = (width - span) / 2;
        top = (height - 224) / 2;
        int tabWidth = (span - 24) / tabs.length;
        for (int i = 0; i < tabs.length; ++i) {
            int index = i;
            tabs[i] = addRenderableWidget(TemperingScreen.button(left + 8 + i * (tabWidth + 4), top + 24,
                    tabWidth, 18, text(SECTIONS.get(i).name()), b -> select(index)));
        }
        for (int i = 0; i < rows.length; ++i) {
            int index = i;
            rows[i] = addRenderableWidget(new Row(top + 46 + STEP * i, button -> jump(index)));
        }
        int available = GuideFooter.compact(width, height, left + span - 8, top + 198)
                ? Math.min(span - 16, width - left - 98) : span - 16;
        addRenderableWidget(TemperingScreen.button(left + 8, top + 198, available / 2 - 2, 18,
                text("settings"), b -> minecraft.setScreen(new KeyBindsScreen(this, minecraft.options))));
        addRenderableWidget(TemperingScreen.button(left + 10 + available / 2, top + 198,
                available - available / 2 - 2, 18, text("back"), b -> onClose()));
        select(session.controlTab);
    }

    private void select(int index) {
        session.controlTab = Math.floorMod(index, tabs.length);
        for (int i = 0; i < tabs.length; ++i) {
            tabs[i].active = i != session.controlTab;
            tabs[i].setMessage(text(SECTIONS.get(i).name()));
        }
        var actions = SECTIONS.get(session.controlTab).actions();
        for (int i = 0; i < rows.length; ++i) rows[i].show(actions.get(i));
    }

    private void jump(int index) {
        var row = rows[index];
        if (row.active) {
            book.setPage(row.action.page() - 1);
            onClose();
        }
    }

    @Override public void onClose() { minecraft.setScreen(book); }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (modifiers == 0) {
            if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) {
                select(session.controlTab + (key == GLFW.GLFW_KEY_RIGHT ? 1 : -1));
                return true;
            }
            if (key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + rows.length) {
                jump(key - GLFW.GLFW_KEY_1);
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float tick) {
        renderTransparentBackground(g);
        TemperingScreen.panel(g, left, top, span, 224, PLUM, PAPER);
        g.fill(left + 1, top + 1, left + span - 1, top + 21, BLUSH);
        TemperingScreen.fit(g, font, title, left + 10, top + 7, span / 2 - 10, INK, false);
        TemperingScreen.fit(g, font, text("instruction"), left + span / 2, top + 7, span / 2 - 8, PLUM, true);
        g.fill(left + 8, top + 192, left + span - 8, top + 193, RIM);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float tick) {
        super.render(g, mx, my, tick);
        var selected = tabs[session.controlTab];
        int x = selected.getX(), y = selected.getY(), w = selected.getWidth();
        TemperingScreen.panel(g, x, y, w, selected.getHeight(), PLUM, PLUM);
        TemperingScreen.fit(g, font, selected.getMessage(), x + 3, y + 5, w - 6, WHITE, true);
    }

    private final class Row extends Button {
        private Action action;
        private Component name, hint, shortcut, upperKey, lowerKey;
        private boolean assigned;

        Row(int y, OnPress onPress) {
            super(GuideControlsScreen.this.left + 8, y, GuideControlsScreen.this.span - 16,
                    STEP - 1, Component.empty(), onPress, DEFAULT_NARRATION);
        }

        void show(Action action) {
            this.action = action;
            var primary = bindings.get(action.mapping());
            var together = action.together() == null ? null : bindings.get(action.together());
            boolean missing = primary == null || (action.together() != null && together == null);
            assigned = !missing && !primary.isUnbound() && (together == null || !together.isUnbound());
            shortcut = missing ? text("missing") : !assigned ? text("unbound")
                    : together == null ? primary.getTranslatedKeyMessage()
                    : text("chord", primary.getTranslatedKeyMessage(), together.getTranslatedKeyMessage());
            upperKey = lowerKey = null;
            int keyWidth = badgeWidth() - 6;
            if (assigned && together != null && font.width(shortcut) > keyWidth) {
                upperKey = text("chord", primary.getTranslatedKeyMessage(), Component.empty());
                lowerKey = together.getTranslatedKeyMessage();
            }
            name = text(action.name() + ".name");
            hint = missing ? text(action.mapping().equals(BladeKeys.CURIOS) ? "optional_curios" : "optional_gun")
                    : text(action.name() + ".hint");
            active = action.page() <= ((GuideBookAccessor) book).absmod$getBook().pages().size();
            var message = name.copy().append(" · ").append(shortcut).append("\n").append(hint);
            if (active) message.append("\n").append(text("page", action.page()));
            setMessage(message);
            int space = width - badgeWidth() - 27;
            boolean trimmed = !fits(name, space) || !fits(hint, space)
                    || (upperKey == null ? !fits(shortcut, keyWidth)
                            : !fits(upperKey, keyWidth) || !fits(lowerKey, keyWidth));
            setTooltip(Tooltip.create(trimmed || !active ? message : text("page", action.page())));
            setTooltipDelay(java.time.Duration.ofMillis(600));
        }

        private boolean fits(Component line, int space) {
            int length = font.width(line);
            return TemperingScreen.labelScale(length, space) * length <= space;
        }

        private int badgeWidth() {
            return Math.clamp(width / 3, 78, 106);
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
            int x = getX(), y = getY();
            boolean hover = active && isHoveredOrFocused();
            g.fill(x, y, x + width, y + height, hover ? BLUSH : WHITE);
            g.fill(x, y, x + 2, y + height, hover ? ROSE : RIM);
            int badge = badgeWidth();
            int right = x + width - badge - 4;
            int index = (y - top - 46) / STEP;
            g.drawString(font, Integer.toString(index + 1), x + 7, y + 7, PLUM, false);
            TemperingScreen.fit(g, font, name, x + 18, y + 2, right - x - 23, INK, false);
            TemperingScreen.fit(g, font, hint, x + 18, y + 12, right - x - 23, PLUM, false);
            boolean split = upperKey != null;
            TemperingScreen.panel(g, right, y + (split ? 1 : 3), badge, split ? 21 : 17,
                    assigned ? 0xFFACDACF : RIM, assigned ? MINT : PAPER);
            if (split) {
                TemperingScreen.fit(g, font, upperKey, right + 3, y + 3, badge - 6, LEAF, true);
                TemperingScreen.fit(g, font, lowerKey, right + 3, y + 12, badge - 6, LEAF, true);
            } else {
                TemperingScreen.fit(g, font, shortcut, right + 3, y + 7, badge - 6, assigned ? LEAF : MUTED, true);
            }
        }
    }
}
