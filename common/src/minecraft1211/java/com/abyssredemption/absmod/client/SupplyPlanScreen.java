package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.growth.SupplyPlanMenu;
import com.abyssredemption.absmod.growth.SupplyReview;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.spirit.ResonanceMenu.Cost;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** A read-only shopping list. Only its dedicated remove button sends a menu action. */
public final class SupplyPlanScreen extends MaterialGuideScreen<SupplyPlanMenu> {
    private static final int ROWS = 6;
    private static final int INK = 0xFF552039, PLUM = 0xFF873A62, RIM = 0xFFE5AEC4;
    private static final int OK = 0xFF20665B, NEED = 0xFFA32F46;
    private final Map<Item, ItemStack> pictures = new HashMap<>();
    private final Inventory inventory;
    private Button filter, previous, next, clear;
    private SupplyPlan.Snapshot snapshot;
    private SupplyReview review;
    private List<SupplyPlan.Line> rows = List.of();
    private List<Component> hint;
    private int page, pages = 1, clearAction = -1;
    private boolean missingOnly;

    public SupplyPlanScreen(SupplyPlanMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.inventory = inventory;
        imageWidth = 296;
        imageHeight = 220;
    }

    static Component text(String key, Object... args) {
        return Component.translatable("supply.absmod." + key, args);
    }

    private Button add(int x, int y, int width, int height, Component label, Button.OnPress onPress) {
        return addRenderableWidget(TemperingScreen.button(leftPos + x, topPos + y, width, height, label, onPress));
    }

    @Override protected void init() {
        super.init();
        if (initMaterialGuide()) return;
        filter = add(195, 28, 91, 17, Component.empty(), b -> {
            missingOnly = !missingOnly;
            page = 0;
            update();
        });
        previous = add(101, 189, 22, 20, Component.literal("<"), b -> move(-1));
        next = add(175, 189, 22, 20, Component.literal(">"), b -> move(1));
        clear = add(10, 189, 82, 20, text("clear"), b -> {
            if (clearAction >= 0 && menu.hasSupplyPlan() && menu.clearSupplyAction() == clearAction
                    && minecraft.player != null && minecraft.player.containerMenu == menu && minecraft.gameMode != null)
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, clearAction);
        });
        clear.setTooltip(Tooltip.create(text("clear_tip")));
        add(210, 189, 76, 20, Component.translatable("mastery.absmod.close"), b -> onClose());
        update();
    }

    private void update() {
        var latest = menu.snapshot();
        if (!latest.equals(snapshot)) clearMaterialCells();
        snapshot = latest;
        review = SupplyReview.inspect(snapshot, inventory);
        boolean listed = snapshot.status() == SupplyPlan.Status.ACTIVE || snapshot.status() == SupplyPlan.Status.READY;
        clear.active = menu.hasSupplyPlan();
        clearAction = clear.active ? menu.clearSupplyAction() : -1;
        if (!listed || snapshot.missingKinds() == 0) missingOnly = false;
        filter.visible = listed;
        filter.active = listed && snapshot.missingKinds() > 0;
        filter.setMessage(text(missingOnly ? "all" : "filter"));
        rows = !listed ? List.of() : missingOnly
                ? snapshot.lines().stream().filter(line -> line.missing() > 0).toList() : snapshot.lines();
        pages = Math.max(1, (rows.size() + ROWS - 1) / ROWS);
        page = Math.clamp(page, 0, pages - 1);
        previous.visible = next.visible = listed;
        previous.active = page > 0;
        next.active = page + 1 < pages;
    }

    @Override protected void containerTick() {
        super.containerTick();
        if (!updateMaterialGuide()) update();
    }

    private void move(int delta) {
        clearMaterialCells();
        page = Math.clamp(page + delta, 0, pages - 1);
        update();
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (!readingMaterial() && pages > 1 && (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN)) {
            move(key == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!readingMaterial() && pages > 1 && vertical != 0 && x >= leftPos && x < leftPos + imageWidth && y >= topPos && y < topPos + imageHeight) {
            move(vertical > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        if (materialBackground(g)) return;
        TemperingScreen.panel(g, leftPos, topPos, imageWidth, imageHeight, PLUM, 0xFFFFF6F8);
        g.fill(leftPos + 2, topPos + 2, leftPos + 294, topPos + 23, 0xFFFFD5E3);
        g.fill(leftPos + 2, topPos + 23, leftPos + 294, topPos + 24, RIM);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        hint = null;
        super.render(g, mouseX, mouseY, partial);
        if (hint != null) g.renderComponentTooltip(font, hint, mouseX, mouseY);
    }

    private void draw(GuiGraphics g, Component label, int x, int y, int width, int color) {
        TemperingScreen.fit(g, font, label, x, y, width, color, false);
    }

    private void center(GuiGraphics g, Component label, int x, int y, int width, int color) {
        TemperingScreen.fit(g, font, label, x, y, width, color, true);
    }

    private static Component tier(BladeRoute route, int stage) {
        return Component.translatable(route == BladeRoute.DARK ? "mastery.absmod.dark" : "mastery.absmod.ordinary", stage);
    }

    private static Component route(SupplyPlan.Selection selected) {
        var path = selected.source();
        return Component.empty().append(Component.translatable("feedback.absmod.role."
                + path.role().name().toLowerCase(Locale.ROOT))).append("  ")
                .append(tier(path.route(), path.stage())).append(" → ")
                .append(tier(selected.convert() ? BladeRoute.DARK : path.route(), selected.target()));
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        if (materialLabels(g)) return;
        draw(g, title, 11, 8, 132, INK);
        boolean ready = snapshot.status() == SupplyPlan.Status.READY;
        String status = snapshot.status().name().toLowerCase(Locale.ROOT);
        boolean old = review.needsReview();
        draw(g, old ? review.hint() : text("state." + status, snapshot.missingKinds()),
                149, 8, 136, old ? INK : ready ? OK : PLUM);
        var selection = snapshot.selection();
        if (!filter.visible || selection == null) {
            TemperingScreen.panel(g, 10, 36, 276, 138, RIM, 0xFFFFFCFD);
            if (selection != null) center(g, route(selection), 17, 47, 262, PLUM);
            int y = 68;
            for (var part : font.split(text("help." + status), 246)) {
                g.drawString(font, part, 25, y, INK, false);
                y += 12;
            }
            return;
        }

        draw(g, route(selection), 11, 33, 179, PLUM);
        draw(g, text(old ? "original" : "material"), 13, 48, 127, INK);
        center(g, text("have"), 141, 48, 47, PLUM);
        center(g, text("need"), 189, 48, 47, PLUM);
        center(g, text(old ? "old_gap" : "short"), 237, 48, 47, old ? PLUM : NEED);
        for (int i = 0; i < ROWS && page * ROWS + i < rows.size(); ++i)
            line(g, rows.get(page * ROWS + i), 58 + i * 18, mouseX - leftPos, mouseY - topPos);
        var role = selection.source().role();
        Component condition = role == Role.BLADE ? text(snapshot.needsMirror() ? "mirror" : "bond", snapshot.requiredBond())
                : selection.convert() ? text("convert") : text(role == Role.GUN ? "gun" : "smith");
        if (old) {
            draw(g, text("paid"), 12, 167, 272, OK);
            draw(g, text(review.kind() == SupplyReview.Kind.FINAL ? "finished" : "resume_help"), 12, 178, 272, PLUM);
        } else {
            draw(g, condition, 12, 167, 272, selection.convert() ? NEED : INK);
            draw(g, text("scope"), 12, 178, 272, PLUM);
        }
        center(g, Component.literal((page + 1) + " / " + pages), 124, 195, 50, PLUM);
    }

    @Override protected int materialVersion() {
        return menu.clearSupplyAction();
    }

    @Override protected List<SupplyPlan.Line> materialBill(List<Cost> displayed) {
        return menu.snapshot().lines();
    }

    @Override protected List<Integer> materialPages(Item item) {
        var selection = menu.snapshot().selection();
        if (selection == null) return List.of();
        return MaterialPages.forItem(item, selection.source(), selection.convert(), selection.target());
    }

    private void line(GuiGraphics g, SupplyPlan.Line row, int y, int mx, int my) {
        materialCell(row.item(), row.required(), 10, y, 276, 17);
        boolean hover = mx >= 10 && mx < 286 && my >= y && my < y + 17;
        int gap = row.missing();
        int color = gap == 0 ? OK : NEED;
        g.fill(10, y, 286, y + 17, hover ? 0xFFFFDFEB : gap > 0 ? 0xFFFFEEF3 : 0xFFE3F7EF);
        g.renderItem(pictures.computeIfAbsent(row.item(), Item::getDefaultInstance), 13, y);
        draw(g, row.item().getDescription(), 32, y + 4, 106, INK);
        center(g, Component.literal(Integer.toString(row.available())), 141, y + 4, 47, INK);
        center(g, Component.literal(Integer.toString(row.required())), 189, y + 4, 47, INK);
        center(g, gap == 0 ? text("enough") : Component.literal(Integer.toString(gap)), 237, y + 4, 47,
                review.needsReview() ? PLUM : color);
        if (hover) hint = TemperingScreen.materialHint(row.item(), row.available(), row.required(),
                List.of(row.item().getDescription()));
    }
}
