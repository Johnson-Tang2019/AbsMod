package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.spirit.ResonanceMenu.Cost;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Server-authoritative inventory inspector. The real equipment stays in its original slot. */
public final class TemperingScreen extends AbstractContainerScreen<TemperingMenu> {
    private static final int INK = 0xFF552039, PLUM = 0xFF873A62, ROSE = 0xFFBB527E;
    private static final int PAPER = 0xFFFFF6F8, RIM = 0xFFE5AEC4, TINT = 0xFFFFE3EB;
    private static final int OK = 0xFF20665B, NEED = 0xFFA32F46;
    private final Choice[] arts = new Choice[3];
    private final Choice[] tabs = new Choice[3];
    private Choice confirm, previous, next, swap, soft;
    private int tab, art = 1, lastVersion = -1;
    private boolean convert;
    private ItemStack hoveredStack = ItemStack.EMPTY;

    public TemperingScreen(TemperingMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 296;
        imageHeight = 220;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("mastery.absmod." + key, args);
    }

    @Override protected void init() {
        super.init();
        previous = add(10, 34, 17, 19, Component.literal("<"), b -> send(TemperingMenu.PREVIOUS));
        next = add(269, 34, 17, 19, Component.literal(">"), b -> send(TemperingMenu.NEXT));
        soft = add(192, 4, 94, 16, Component.empty(), b -> CombatVisuals.toggleSoft());
        for (int i = 0; i < 3; i++) {
            int index = i;
            tabs[i] = add(10 + i * 93, 65, 90, 18, text("tab." + i), b -> {
                tab = index;
                convert = false;
                update();
            });
            arts[i] = add(14 + i * 90, 92, 87, 20, text("art." + (i + 1)), b -> {
                art = index + 1;
                update();
            });
        }
        swap = add(14, 154, 100, 19, text("convert"), b -> {
            convert = !convert;
            update();
        });
        confirm = add(188, 189, 96, 20, Component.empty(), b -> {
            if (menu.done() || tab == 2 || menu.weapon().isEmpty()) onClose();
            else if (menu.check(tab == 1, art) == TemperingMenu.State.READY) send(menu.action(tab == 1, art));
        });
        update();
    }

    private void send(int button) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
    }

    private Choice add(int x, int y, int width, int height, Component label, Button.OnPress action) {
        return addRenderableWidget(new Choice(leftPos + x, topPos + y, width, height, label, action));
    }

    static Button button(int x, int y, int width, int height, Component label, Button.OnPress action) {
        return new Choice(x, y, width, height, label, action);
    }

    @Override protected void containerTick() {
        super.containerTick();
        update();
    }

    private void update() {
        var path = WeaponPaths.identify(menu.weapon());
        var progress = WeaponMastery.read(menu.weapon());
        if (lastVersion != menu.version()) {
            lastVersion = menu.version();
            convert = false;
            art = Math.max(1, progress.art());
            if (tab == 1 && progress.rank() == 0) tab = 0;
            if (tab == 0 && progress.rank() == WeaponPaths.MAX_RANK) tab = 1;
        }
        soft.setMessage(text(CombatVisuals.manualSoft() ? "soft" : CombatVisuals.conservative() ? "shader" : "auto"));
        next.active = previous.active = !menu.done() && (menu.weapons().size() > 1
                || menu.check(false, art) == TemperingMenu.State.CHANGED);
        boolean close = tab == 2 || path == null || menu.done();
        confirm.active = close || menu.check(tab == 1, art) == TemperingMenu.State.READY;
        confirm.setMessage(text(close ? "close" : tab == 1 ? "switch" : "confirm"));
        for (int i = 0; i < 3; i++) {
            tabs[i].selected = i == tab;
            tabs[i].active = path != null && !menu.done() && (i != 1 || progress.rank() > 0);
            arts[i].selected = i + 1 == art;
            arts[i].visible = tab != 2 && path != null && !menu.done();
        }
        swap.visible = tab == 2 && path != null && path.canConvert();
        swap.setMessage(text(convert ? "forward" : "convert"));
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.pose().pushPose();
        graphics.pose().translate(leftPos, topPos, 0);
        panel(graphics, 0, 0, imageWidth, imageHeight, PLUM, PAPER);
        graphics.fill(2, 2, imageWidth - 2, 23, 0xFFFFD1E1);
        graphics.fill(2, 23, imageWidth - 2, 24, RIM);
        panel(graphics, 9, 86, imageWidth - 18, 95, RIM, 0xFFFFFCFC);
        graphics.pose().popPose();
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Slot and revision packets may arrive between the container tick and this frame.
        if (lastVersion != menu.version()) update();
        hoveredStack = ItemStack.EMPTY;
        super.render(graphics, mouseX, mouseY, partialTick);
        if (!hoveredStack.isEmpty()) graphics.renderTooltip(font, hoveredStack, mouseX, mouseY);
        else if (soft.isHovered()) graphics.renderTooltip(font, text("soft_hint"), mouseX, mouseY);
        else if (tabs[1].isHovered() && WeaponMastery.read(menu.weapon()).rank() == 0)
            graphics.renderTooltip(font, text("change_locked"), mouseX, mouseY);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        int mx = mouseX - leftPos, my = mouseY - topPos;
        var stack = menu.weapon();
        var path = WeaponPaths.identify(stack);
        g.drawString(font, title, 12, 8, INK, false);
        var weapons = menu.weapons();
        draw(g, text("index", Math.max(0, weapons.indexOf(menu.position()) + 1), weapons.size()), 104, 8, 81, PLUM);
        if (path == null) {
            draw(g, text("empty"), 33, 39, 231, INK);
            g.renderItem(new ItemStack(Items.AMETHYST_SHARD), 140, 101);
            lines(g, text("empty_detail"), 26, 131, 244, 3);
            return;
        }

        var p = WeaponMastery.read(stack);
        panel(g, 32, 29, 28, 28, RIM, 0xFFFFFFFF);
        g.renderItem(stack, 38, 35);
        if (inside(mx, my, 32, 29, 28, 28)) hoveredStack = stack;
        draw(g, stack.getHoverName(), 66, 31, 146, INK);
        draw(g, text(path.route() == BladeRoute.DARK ? "dark" : "ordinary", path.stage()), 217, 31, 48, PLUM);
        draw(g, text("summary", p.kills(), p.points(), p.rank(), text("art." + p.art())), 66, 46, 199, PLUM);

        if (menu.done()) {
            g.renderItem(new ItemStack(Items.AMETHYST_CLUSTER), 140, 98);
            centered(g, text("finished", p.rank(), text("art." + p.art())), 126, INK);
            centered(g, detail(p.art(), p.rank()), 143, OK);
            centered(g, text("cooldown"), 159, PLUM);
            draw(g, text("retained"), 13, 195, 170, PLUM);
        } else if (tab == 2) {
            route(g, path, mx, my);
        } else {
            boolean change = tab == 1;
            int rank = Math.min(WeaponPaths.MAX_RANK, p.rank() + (change ? 0 : 1));
            draw(g, detail(art, rank), 15, 118, 266, INK);
            var state = menu.check(change, art);
            if (state == TemperingMenu.State.MAX) {
                centered(g, text("maximum"), 144, OK);
                centered(g, text("cooldown"), 162, PLUM);
            } else {
                var price = change ? WeaponPaths.changeArt() : WeaponPaths.price(rank);
                if (!change) {
                    g.fill(15, 131, 280, 135, TINT);
                    int full = Math.round(265 * Math.min(1F, p.points() / (float) price.points()));
                    g.fill(15, 131, 15 + full, 135, ROSE);
                }
                costs(g, price.items(), 141, mx, my);
                draw(g, change ? text("switch_hint") : text("needs", rank, p.points(), price.points(),
                        minecraft.player.experienceLevel, price.levels()), 16, 166, 264, PLUM);
            }
            draw(g, text("state." + state.name().toLowerCase(Locale.ROOT)), 13, 195, 170,
                    state == TemperingMenu.State.READY ? OK : NEED);
        }
    }

    private void route(GuiGraphics g, WeaponPaths.Path path, int mx, int my) {
        if (path.terminal()) {
            centered(g, text("cap", path.stage()), 111, OK);
            lines(g, text("cap_detail"), 20, 133, 255, 3);
        } else {
            boolean converting = convert && path.canConvert();
            var goal = converting ? text("convert_title") : text("step", path.stage(), path.stage() + 1);
            draw(g, goal, 16, 95, 262, INK);
            var bill = path.next(converting);
            costs(g, bill, 111, mx, my);
            var role = path.role();
            if (role == Role.BLADE) {
                int bond = menu.affectionTenths() / 10;
                int need = path.requiredBond();
                draw(g, text("bond", bond, need), 16, 137, 123, bond >= need ? OK : NEED);
                if (path.needsMirror()) draw(g, text(menu.cleared() ? "mirror_ok" : "mirror"),
                        144, 137, 131, menu.cleared() ? OK : NEED);
                draw(g, text("source.blade"), 16, 155, 265, INK);
            } else {
                draw(g, text(role == Role.GUN ? "source.gun" : "source.smith"), 16, 137, 264, INK);
                if (path.canConvert()) draw(g, text("irreversible"), 119, 159, 161, NEED);
                else draw(g, text("retained"), 16, 156, 264, OK);
            }
        }
        if (menu.check(false, art) == TemperingMenu.State.OWNER)
            draw(g, text("state.owner"), 13, 195, 170, NEED);
        else draw(g, text("external"), 13, 195, 170, PLUM);
    }

    private void costs(GuiGraphics g, List<Cost> costs, int y, int mx, int my) {
        if (costs.isEmpty()) return;
        int width = 270 / costs.size();
        for (int i = 0; i < costs.size(); i++) {
            int x = 14 + width * i;
            var cost = costs.get(i);
            var stack = new ItemStack(cost.item());
            int have = menu.available(cost.item());
            panel(g, x, y - 2, width - 4, 21, RIM, have >= cost.count() ? 0xFFFFF3F6 : TINT);
            g.renderItem(stack, x + 3, y);
            draw(g, Component.literal(have + " / " + cost.count()), x + 24, y + 4, width - 32,
                    have >= cost.count() ? OK : NEED);
            if (inside(mx, my, x, y - 2, width - 4, 21)) hoveredStack = stack;
        }
    }

    private Component detail(int choice, int rank) {
        int number = switch (choice) {
            case 2 -> rank * 2 + 1;
            case 3 -> rank + 1;
            default -> rank;
        };
        return text("effect." + choice, number);
    }

    private static boolean inside(int mx, int my, int x, int y, int width, int height) {
        return mx >= x && my >= y && mx < x + width && my < y + height;
    }

    private void draw(GuiGraphics g, Component value, int x, int y, int width, int color) {
        fit(g, font, value, x, y, width, color, false);
    }

    private void centered(GuiGraphics g, Component value, int y, int color) {
        fit(g, font, value, 16, y, 264, color, true);
    }

    private void lines(GuiGraphics g, Component value, int x, int y, int width, int maxLines) {
        int line = 0;
        for (var part : font.split(value, width)) {
            if (line == maxLines) break;
            g.drawString(font, part, x, y + line++ * 11, PLUM, false);
        }
    }

    private static void fit(GuiGraphics g, Font font, Component value, int x, int y, int width, int color, boolean center) {
        int length = font.width(value);
        float scale = Math.clamp(width / (float) Math.max(1, length), .78F, 1F);
        if (length * scale > width) {
            value = Component.literal(font.plainSubstrByWidth(value.getString(), (int) (width / scale) - font.width("…")) + "…");
            length = font.width(value);
        }
        g.pose().pushPose();
        g.pose().translate(center ? x + (width - length * scale) * .5F : x, y + (1F - scale) * 4, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, value, 0, 0, color, false);
        g.pose().popPose();
    }

    private static void panel(GuiGraphics g, int x, int y, int w, int h, int rim, int fill) {
        g.fill(x + 1, y, x + w - 1, y + h, rim);
        g.fill(x, y + 1, x + w, y + h - 1, rim);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private static final class Choice extends Button {
        private boolean selected;
        Choice(int x, int y, int w, int h, Component label, OnPress action) {
            super(x, y, w, h, label, action, DEFAULT_NARRATION);
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partialTick) {
            boolean hover = active && isHoveredOrFocused();
            int edge = hover || selected ? PLUM : RIM;
            int surface = selected ? PLUM : !active ? 0xFFF5ECF0 : hover ? 0xFFFFD1E2 : TINT;
            panel(g, getX(), getY(), width, height, edge, surface);
            fit(g, Minecraft.getInstance().font, getMessage(), getX() + 3, getY() + (height - 8) / 2,
                    width - 6, selected ? 0xFFFFFFFF : active ? INK : 0xFF937B85, true);
        }
    }
}
