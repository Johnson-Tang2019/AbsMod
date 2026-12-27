package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.commission.Commission;
import com.abyssredemption.absmod.commission.Commission.Route;
import com.abyssredemption.absmod.commission.CommissionLedger;
import com.abyssredemption.absmod.commission.CommissionLedger.Result;
import com.abyssredemption.absmod.commission.CommissionMenu;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The two reward buttons preview a choice. Only the separate confirmation requests an exchange. */
public final class CommissionScreen extends AbstractContainerScreen<CommissionMenu> {
    private static final int INK = 0xFF551E39, PLUM = 0xFF8A3A62, RIM = 0xFFE1ADC2;
    private static final int MINT = 0xFF23655C, NEED = 0xFFA52D48, PINK = 0xFFFFE2EC;
    private final Button[] tabs = new Button[3];
    private final Reward[] rewards = new Reward[2];
    private Button confirm;
    private JourneyPages journey;
    private Route route = Route.KITCHEN;
    private int offer = -1, selection = -1;
    private ItemStack hovered = ItemStack.EMPTY;
    private List<Component> source;

    public CommissionScreen(CommissionMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 296;
        imageHeight = 220;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("commission.absmod." + key, args);
    }

    @Override protected void init() {
        super.init();
        for (Route tab : Route.values()) {
            tabs[tab.ordinal()] = addRenderableWidget(TemperingScreen.button(
                    leftPos + 10 + tab.ordinal() * 93, topPos + 28, 90, 18, Component.empty(), b -> {
                if (tab != route) {
                    route = tab;
                    selection = -1;
                    update();
                }
            }));
        }
        for (int i = 0; i < 2; ++i) rewards[i] = addRenderableWidget(new Reward(i));
        confirm = addRenderableWidget(TemperingScreen.button(
                leftPos + 186, topPos + 189, 100, 21, text("confirm"), b -> {
                    if (selection < 0 || offer != menu.index(route) || minecraft.gameMode == null
                            || menu.check(route) != Result.READY) return;
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, menu.action(route, selection == 1));
                    selection = -1;
                    update();
                }));
        journey = new JourneyPages(menu, font, leftPos, topPos, button -> addRenderableWidget(button), this::resetChoice);
        update();
    }

    private void resetChoice() {
        selection = -1;
        setFocused(null);
        update();
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && journey.visible()) {
            journey.back();
            return true;
        }
        if (super.keyPressed(key, scanCode, modifiers)) return true;
        if (!journey.visible() || modifiers != 0) return false;
        var chapter = journey.navigate(key, getFocused());
        if (chapter == null) return false;
        setFocused(chapter);
        return true;
    }

    @Override protected void containerTick() {
        super.containerTick();
        update();
    }

    private void update() {
        if (offer != menu.index(route)) {
            offer = menu.index(route);
            selection = -1;
        }
        journey.update();
        for (var tab : tabs) tab.visible = !journey.visible();
        for (var reward : rewards) reward.visible = !journey.visible();
        confirm.visible = !journey.visible();
        if (journey.visible()) return;
        for (var branch : Route.values())
            tabs[branch.ordinal()].setMessage(text(branch.key(), menu.completed(branch)));
        for (var reward : rewards) reward.refresh();
        confirm.active = selection >= 0 && menu.check(route) == Result.READY;
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        TemperingScreen.panel(g, 0, 0, imageWidth, imageHeight, PLUM, 0xFFFFF6F9);
        g.fill(2, 2, 294, 23, 0xFFFFD5E3);
        g.fill(2, 23, 294, 24, RIM);
        if (journey.visible()) {
            g.pose().popPose();
            return;
        }
        int start = 10 + 93 * route.ordinal();
        g.fill(start + 4, 46, start + 86, 48, PLUM);
        TemperingScreen.panel(g, 10, 53, 276, 72, RIM, 0xFFFFFDFC);
        g.fill(12, 55, 284, 73, PINK);
        g.fill(10, 183, 286, 184, RIM);
        g.pose().popPose();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        if (offer != menu.index(route)) update();
        hovered = ItemStack.EMPTY;
        source = null;
        super.render(g, mx, my, partial);
        if (journey.visible()) return;
        if (source != null) g.renderComponentTooltip(font, source, mx, my);
        else if (!hovered.isEmpty()) g.renderTooltip(font, hovered, mx, my);
        else for (var tab : tabs) {
            if (tab.isHovered()) g.renderTooltip(font, text("cycle"), mx, my);
        }
    }

    private void draw(GuiGraphics g, Component value, int x, int y, int width, int color) {
        TemperingScreen.fit(g, font, value, x, y, width, color, false);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        if (journey.visible()) {
            journey.labels(g);
            return;
        }
        int total = 0;
        for (var branch : Route.values()) total += menu.completed(branch);
        g.renderItem(Items.PAPER.getDefaultInstance(), 9, 5);
        draw(g, title, 30, 9, 101, INK);
        draw(g, text("total", total, CommissionLedger.VETERAN), 135, 9, 63, PLUM);
        Commission order = menu.offer(route);
        draw(g, text("order." + order.name()), 17, 60, 151, INK);
        int remaining = menu.seconds(route);
        String time = String.format(Locale.ROOT, "%d:%02d", remaining / 60, remaining % 60);
        draw(g, remaining > 0 ? text("wait", time) : text(route == Route.HUNT ? "score" : "stock"),
                173, 60, 106, remaining > 0 ? NEED : PLUM);
        if (route == Route.HUNT) {
            int amount = menu.progress();
            draw(g, text("points", amount, order.target()), 18, 80, 114, INK);
            g.fill(135, 81, 277, 87, PINK);
            g.fill(135, 81, 135 + 142 * Math.min(amount, order.target()) / order.target(), 87, MINT);
            draw(g, text("hunt_rule"), 18, 95, 260, PLUM);
            draw(g, text("hunt_bonus"), 18, 109, 260, PLUM);
        } else {
            int y = 79;
            for (var cost : order.supplies()) {
                var stack = cost.stack();
                int amount = menu.available(cost);
                g.renderItem(stack, 18, y);
                draw(g, stack.getHoverName(), 41, y + 4, 145, INK);
                draw(g, Component.literal(amount + " / " + cost.amount()), 194, y + 4, 79,
                        amount >= cost.amount() ? MINT : NEED);
                int nameEnd = 41 + Math.min(145, font.width(stack.getHoverName()));
                if (mouseX - leftPos >= 15 && mouseX - leftPos < nameEnd
                        && mouseY - topPos >= y && mouseY - topPos < y + 17) {
                    source = List.of(stack.getHoverName(), Component.translatable("mastery.absmod.plan.counts",
                            amount, cost.amount(), Math.max(0, cost.amount() - amount)),
                            text("source." + cost.key().getPath()).copy().withStyle(net.minecraft.ChatFormatting.AQUA));
                }
                y += 23;
            }
        }
        draw(g, text("choose"), 12, 131, 272, PLUM);
        int receipt = menu.receipt();
        Result state = menu.check(route);
        if (receipt >= 0 && receipt / 16 == route.ordinal()) {
            if (menu.result() == Result.SUCCESS && state == Result.WAIT) {
                var prize = Commission.at(route, receipt / 2 % 8).reward((receipt & 1) == 1).stack();
                draw(g, text("delivered", prize.getHoverName(), prize.getCount()), 11, 196, 170, MINT);
                return;
            }
            if (state == Result.READY && selection < 0 && menu.result() == Result.SPACE) state = Result.SPACE;
        }
        String hint = switch (state) {
            case MISSING -> route == Route.HUNT ? "more" : "ordinary";
            case WAIT -> "paused";
            case SURVIVAL -> "survival";
            case SPACE -> "space";
            default -> selection < 0 ? "pick" : route == Route.HUNT ? "claim" : "pay";
        };
        draw(g, text(hint), 11, 196, 170, state == Result.READY ? MINT : NEED);
    }

    private final class Reward extends Button {
        private final int index;
        private ItemStack stack = ItemStack.EMPTY;

        Reward(int index) {
            super(leftPos + 10 + 140 * index, topPos + 145, 136, 32, Component.empty(), button -> {
                selection = index;
                update();
            }, DEFAULT_NARRATION);
            this.index = index;
        }

        void refresh() {
            stack = menu.offer(route).reward(index == 1).stack();
            setMessage(text("option", stack.getHoverName(), stack.getCount()));
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            boolean selected = selection == index;
            int x = getX(), y = getY();
            TemperingScreen.panel(g, x, y, width, height, selected ? MINT : isHoveredOrFocused() ? PLUM : RIM,
                    selected ? 0xFFD9F4EC : isHoveredOrFocused() ? PINK : 0xFFFFFCFD);
            g.renderItem(stack, x + 6, y + 8);
            draw(g, stack.getHoverName(), x + 27, y + 6, 103, INK);
            draw(g, text(selected ? "selected" : "count", stack.getCount()), x + 27, y + 18, 103, selected ? MINT : PLUM);
            if (isHovered() && mx < x + 25) hovered = stack;
        }
    }
}
