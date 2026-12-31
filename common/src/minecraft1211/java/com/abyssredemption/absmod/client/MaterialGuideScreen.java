package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.growth.SupplyPlan.Line;
import com.abyssredemption.absmod.growth.SupplyPlanMenu;
import com.abyssredemption.absmod.spirit.ResonanceMenu.Cost;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** In-place reference pages for a live container. The original menu and its selection stay open throughout. */
abstract class MaterialGuideScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    private static final int PLUM = 0xFF82375D, INK = 0xFF54243D, RIM = 0xFFE5AEC4;
    private static final int ROWS = 14;
    private final List<Cell> cells = new ArrayList<>();
    private final List<Button> tabs = new ArrayList<>();
    private List<Cost> receipt;
    private List<Line> bill = List.of();
    private List<Integer> links = List.of();
    private int version, selected, page, scroll, overflow, headerInset;
    private Button back, earlier, later;
    private boolean swallowRelease, compact;

    private record Cell(Cost cost, int x, int y, int width, int height) {
        boolean hit(double mx, double my) {
            return mx >= x && my >= y && mx < x + width && my < y + height;
        }
    }

    MaterialGuideScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    protected abstract int materialVersion();
    protected abstract List<Line> materialBill(List<Cost> displayed);
    protected abstract List<Integer> materialPages(Item item);

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("guide.absmod.material." + key, args);
    }

    protected final boolean readingMaterial() { return receipt != null; }

    protected final void clearMaterialCells() { cells.clear(); }

    /** Register exactly the rectangles drawn in this frame. Keep gaps and unrelated widgets out. */
    protected final void materialCell(Item item, int need, int x, int y, int width, int height) {
        if (cells.isEmpty()) version = materialVersion();
        cells.add(new Cell(new Cost(item, need), x, y, width, height));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        cells.clear();
        if (readingMaterial() && !bill.isEmpty() && version != materialVersion()) updateMaterialGuide();
        super.render(g, mx, my, partial);
        if (readingMaterial()) return;
        for (var cell : cells) {
            if (!cell.hit(mx - leftPos, my - topPos)) continue;
            int x = leftPos + cell.x(), y = topPos + cell.y() + cell.height() - 2;
            g.fill(x + 2, y, x + cell.width() - 2, y + 1, PLUM);
            // Replace only the unclickable item counter or title while a material is under the cursor.
            boolean saved = menu instanceof SupplyPlanMenu;
            int left = leftPos + (saved ? 10 : 103), span = saved ? 134 : 83;
            g.fill(left, topPos + 4, left + span, topPos + 20, saved ? 0xFFFFD5E3 : 0xFFFFD1E1);
            TemperingScreen.fit(g, font, text("open"), left, topPos + 8, span, PLUM, true);
            break;
        }
    }

    private void open(Item item) {
        if (version < 0 || version != materialVersion() || !menu.getCarried().isEmpty()
                || minecraft.player == null || minecraft.player.containerMenu != menu || minecraft.screen != this) return;
        var drawn = cells.stream().map(Cell::cost).toList();
        var current = materialBill(drawn);
        for (int i = 0; i < current.size(); ++i) {
            if (current.get(i).item() != item) continue;
            receipt = drawn;
            bill = current;
            select(i);
            return;
        }
    }

    private void select(int index) {
        selected = index;
        page = scroll = overflow = 0;
        links = materialPages(bill.get(index).item()).stream()
                .filter(id -> I18n.exists("guide.absmod.page." + id)).toList();
        rebuildWidgets();
    }

    private void turn(int index) {
        if (index < 0 || index > links.size() || (bill.isEmpty() && index != 0)) return;
        page = index;
        scroll = overflow = 0;
        back.setMessage(text(index == 0 ? "back" : "sources"));
    }

    private void leave() {
        if (page != 0) {
            turn(0);
            return;
        }
        receipt = null;
        bill = List.of();
        links = List.of();
        rebuildWidgets();
        clearFocus();
    }

    private void move(int direction) {
        int index = neighbor(bill, selected, direction);
        if (index >= 0) select(index);
    }

    /** Search the complete bill, even when the saved plan has multiple visible pages or a filter. */
    static int neighbor(List<Line> bill, int selected, int direction) {
        for (int step = 1; step < bill.size(); ++step) {
            int index = Math.floorMod(selected + step * direction, bill.size());
            if (bill.get(index).missing() > 0) return index;
        }
        return -1;
    }

    private Button button(int x, int y, int width, int height, Component label, Runnable action) {
        return addRenderableWidget(TemperingScreen.button(leftPos + x, topPos + y, width, height, label,
                b -> action.run()));
    }

    protected final boolean initMaterialGuide() {
        cells.clear();
        tabs.clear();
        if (!readingMaterial()) return false;
        // Leave the top-left FTB controls clear, with the return target over the original title only.
        headerInset = Math.clamp(52 - leftPos - 9, 0, 42);
        back = button(9 + headerInset, 4, 68, 16, text(page == 0 ? "back" : "sources"), this::leave);
        int buttonWidth = 278 / (links.size() + 1);
        for (int i = 0; i <= links.size(); ++i) {
            int index = i;
            var label = i == 0 ? text("source") : text("page." + links.get(i - 1));
            tabs.add(button(9 + i * buttonWidth, 27, buttonWidth - 2, 18, label, () -> turn(index)));
        }
        compact = GuideFooter.compact(this.width, height, leftPos + 287, topPos + 189);
        earlier = button(9, 189, 65, 20, text("previous"), () -> move(-1));
        later = button(compact ? 160 : 222, 189, 65, 20, text("next"), () -> move(1));
        updateMaterialGuide();
        return true;
    }

    protected final boolean updateMaterialGuide() {
        if (!readingMaterial()) return false;
        if (!bill.isEmpty()) {
            var fresh = version == materialVersion() ? materialBill(receipt) : List.<Line>of();
            // An invalidated menu stays on this read-only page until an explicit return.
            bill = selected < fresh.size() && fresh.get(selected).item() == bill.get(selected).item()
                    && fresh.get(selected).required() == bill.get(selected).required() ? fresh : List.of();
        }
        for (Button tab : tabs) tab.active = !bill.isEmpty();
        earlier.active = later.active = neighbor(bill, selected, 1) >= 0;
        return true;
    }

    protected final boolean materialBackground(GuiGraphics g) {
        if (!readingMaterial()) return false;
        TemperingScreen.panel(g, leftPos, topPos, 296, 220, PLUM, 0xFFFFF6F8);
        g.fill(leftPos + 2, topPos + 2, leftPos + 294, topPos + 23, 0xFFFFD5E3);
        TemperingScreen.panel(g, leftPos + 9, topPos + 49, 278, 135, RIM, 0xFFFFFCFC);
        return true;
    }

    protected final boolean materialLabels(GuiGraphics g) {
        if (!readingMaterial()) return false;
        if (bill.isEmpty()) {
            TemperingScreen.fit(g, font, text("stale"), 15, 105, 266, PLUM, true);
            return true;
        }
        var row = bill.get(selected);
        g.renderItem(row.item().getDefaultInstance(), 84 + headerInset, 4);
        TemperingScreen.fit(g, font, row.item().getDescription(), 106 + headerInset, 8, 177 - headerInset, INK, false);
        int tab = 278 / (links.size() + 1);
        g.fill(10 + page * tab, 45, 6 + (page + 1) * tab, 47, PLUM);
        var totals = Component.translatable(compact ? "guide.absmod.material.compact" : "mastery.absmod.plan.counts",
                row.available(), row.required(), row.missing());
        TemperingScreen.fit(g, font, totals, 77, 195, compact ? 80 : 142, row.missing() > 0 ? 0xFFA32F46 : 0xFF20665B, true);
        var content = page == 0 ? source(row.item()) : Component.translatable("guide.absmod.page." + links.get(page - 1));
        var lines = font.split(content, 252);
        overflow = Math.max(0, lines.size() - ROWS);
        scroll = Math.min(scroll, overflow);
        for (int i = 0; i < ROWS && scroll + i < lines.size(); i++) {
            g.drawString(font, lines.get(scroll + i), 17, 54 + 9 * i, INK, false);
        }
        if (overflow > 0) {
            int y = 54 + scroll * 108 / overflow;
            g.fill(279, 54, 281, 180, RIM);
            g.fill(279, y, 281, y + 18, PLUM);
        }
        return true;
    }

    private static Component source(Item item) {
        var path = BuiltInRegistries.ITEM.getKey(item).getPath();
        var content = Component.translatable("mastery.absmod.plan.source." + path);
        if (item == Items.ECHO_SHARD) {
            for (String key : List.of("seals", "guide", "confirm")) {
                content.append("\n").append(Component.translatable("mastery.absmod.plan.echo." + key));
            }
            content.append("\n").append(text("price"));
        } else if (item == Items.AMETHYST_SHARD || item == Items.AMETHYST_BLOCK) {
            if (I18n.exists("guide.absmod.page.233")) content.append("\n").append(text("tray"));
        } else if (path.equals("cherry_crystal") && I18n.exists("guide.absmod.page.234")) {
            content.append("\n").append(text("tint"));
        }
        return content.append("\n\n").append(text("help").withStyle(style -> style.withColor(PLUM)));
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        swallowRelease = false;
        boolean plainClick = button == 0 && !hasControlDown() && !hasAltDown() && !hasShiftDown();
        if (readingMaterial()) {
            swallowRelease = true;
            // Consume empty areas locally too. A click must never fall through to a slot or menu action.
            if (plainClick) {
                updateMaterialGuide();
                var child = getChildAt(mx, my).orElse(null);
                if (child instanceof Button b && b.active && (b == back || b == earlier || b == later || tabs.contains(b)))
                    b.mouseClicked(mx, my, button);
            }
            return true;
        }
        if (plainClick) {
            for (var cell : cells) {
                if (!cell.hit(mx - leftPos, my - topPos)) continue;
                swallowRelease = true;
                open(cell.cost().item());
                return true;
            }
        }
        cells.clear();
        return super.mouseClicked(mx, my, button);
    }

    @Override public boolean mouseReleased(double mx, double my, int button) {
        if (swallowRelease || readingMaterial()) {
            swallowRelease = false;
            setDragging(false);
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!readingMaterial()) return super.mouseScrolled(x, y, horizontal, vertical);
        if (vertical != 0) scroll = Math.clamp(scroll + (vertical > 0 ? -1 : 1), 0, overflow);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        cells.clear();
        if (readingMaterial()) {
            // A modified chord is never a reader shortcut, even during a GLFW modifier transition.
            if ((modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER)) != 0
                    || hasControlDown() || hasAltDown()) return false;
            updateMaterialGuide();
            switch (key) {
                case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_BACKSPACE -> leave();
                case GLFW.GLFW_KEY_LEFT -> turn(page - 1);
                case GLFW.GLFW_KEY_RIGHT -> turn(page + 1);
                case GLFW.GLFW_KEY_UP -> move(-1);
                case GLFW.GLFW_KEY_DOWN -> move(1);
                case GLFW.GLFW_KEY_PAGE_UP -> scroll = Math.max(0, scroll - ROWS);
                case GLFW.GLFW_KEY_PAGE_DOWN -> scroll = Math.min(overflow, scroll + ROWS);
                default -> { return super.keyPressed(key, scan, modifiers); }
            }
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
