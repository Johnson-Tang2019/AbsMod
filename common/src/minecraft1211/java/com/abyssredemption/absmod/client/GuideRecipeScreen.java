package com.abyssredemption.absmod.client;

import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.lwjgl.glfw.GLFW;

/** Read-only route detail. No menu slots, inventory actions or network requests. */
public final class GuideRecipeScreen extends Screen {
    private static final int INK = 0xFF54243D, PLUM = 0xFF82375D, JADE = 0xFF20665B, NEED = 0xFF9C2946;
    private static final int PAPER = 0xFFFFF7FA, RIM = 0xFFE2ABC4, TINT = 0xFFFFDFEB;
    private final ClientPacketListener connection;
    private final LocalPlayer player;
    private final ClientLevel level;
    private final Runnable back;
    private final List<ResourceLocation> ids;
    private int left, top, index, hover = -1, choice, returnX;
    private Button previous, next;
    private RecipeHolder<?> holder;
    private GuideRecipeCards.Card card;
    private GuideRecipeCards.Supply supply;

    GuideRecipeScreen(Minecraft mc, GuideRoutes.Step step, Runnable back) {
        super(text("title", step.name()));
        connection = mc.getConnection();
        player = mc.player;
        level = mc.level;
        this.back = back;
        ids = GuideRecipeCards.ids(step);
    }

    static Component text(String key, Object... args) {
        return Component.translatable("guide.absmod.recipe." + key, args);
    }

    @Override protected void init() {
        left = (width - 308) / 2;
        top = (height - 224) / 2;
        boolean compact = GuideFooter.compact(width, height, left + 298, top + 195);
        returnX = compact ? 165 : 209;
        addRenderableWidget(TemperingScreen.button(left + returnX, top + 195, compact ? 71 : 89,
                19, text("back"), b -> onClose()));
        if (ids.size() > 1) {
            previous = addRenderableWidget(TemperingScreen.button(left + 10, top + 195, 46, 19,
                    text("previous"), b -> select(index - 1)));
            next = addRenderableWidget(TemperingScreen.button(left + 114, top + 195, 46, 19,
                    text("next"), b -> select(index + 1)));
            select(index);
        }
    }

    private boolean currentSession() {
        return connection != null && connection == minecraft.getConnection() && connection.getConnection().isConnected()
                && player != null && player == minecraft.player && level != null && level == minecraft.level;
    }

    @Override public void onClose() {
        if (minecraft.screen != this) return;
        if (currentSession()) back.run();
        else minecraft.setScreen(null);
    }

    private void select(int page) {
        if (page < 0 || page >= ids.size() || previous == null) return;
        index = page;
        previous.active = index > 0;
        next.active = index + 1 < ids.size();
        clearCard();
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            onClose();
            return true;
        }
        if (ids.size() > 1 && !hasAltDown() && !hasControlDown()) {
            if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_PAGE_UP) {
                select(index - 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_PAGE_DOWN) {
                select(index + 1);
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public void tick() {
        supply = null;
    }

    private void clearCard() {
        holder = null;
        card = null;
        supply = null;
        hover = -1;
    }

    // Check both gates on every draw, including the tooltip frame after a recipe book removal or a reload.
    private String refresh() {
        if (!currentSession()) {
            clearCard();
            return "expired";
        }
        var synced = connection.getRecipeManager().byKey(ids.get(index)).orElse(null);
        if (synced == null || !player.getRecipeBook().contains(synced)) {
            clearCard();
            return synced == null ? "missing" : "locked";
        }
        // RecipeHolder.equals compares IDs. A reload can replace the actual recipe under that same ID.
        if (synced != holder) {
            clearCard();
            holder = synced;
            card = GuideRecipeCards.read(synced, level);
        }
        if (card == null) return "unsupported";
        if (supply == null) supply = GuideRecipeCards.compare(card, level, player.getInventory().items);
        return null;
    }

    private void label(GuiGraphics g, Component line, int x, int y, int width, int ink, boolean centered) {
        TemperingScreen.fit(g, font, line, left + x, top + y, width, ink, centered);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        renderTransparentBackground(g);
        TemperingScreen.panel(g, left, top, 308, 224, PLUM, PAPER);
        g.fill(left + 1, top + 1, left + 307, top + 26, TINT);
        label(g, title, 11, 10, 286, INK, false);
        if (ids.size() > 1) label(g, Component.literal((index + 1) + " / " + ids.size()), 57, 200, 56, PLUM, true);
        else label(g, text("return_key"), 12, 200, returnX - 16, PLUM, false);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        String issue = refresh();
        if (issue != null) {
            TemperingScreen.panel(g, left + 11, top + 56, 286, 90, RIM, 0xFFFFFBFC);
            label(g, text(issue), 19, 82, 270, INK, true);
            label(g, text(issue + "_hint"), 19, 106, 270, PLUM, true);
            label(g, text("readonly"), 11, 167, 286, PLUM, true);
            return;
        }

        label(g, card.result().getHoverName(), 12, 35, 187, INK, false);
        label(g, text(card.shaped() ? "shaped" : "shapeless"), 202, 35, 96, PLUM, true);
        int missing = supply.missing();
        TemperingScreen.panel(g, left + 177, top + 54, 120, 82, RIM, 0xFFFFFBFC);
        label(g, text("inventory"), 181, 63, 112, PLUM, true);
        label(g, missing == 0 ? text("enough") : text("short", missing), 181, 84, 112, missing == 0 ? JADE : NEED, true);
        label(g, text("filled", card.cells().size() - missing, card.cells().size()), 181, 103, 112, INK, true);
        label(g, text("one"), 181, 119, 112, PLUM, true);

        int over = -1;
        ItemStack tooltip = ItemStack.EMPTY;
        boolean alternatives = false;
        for (int slot = 0; slot < 9; ++slot) {
            int x = left + 35 + 28 * (slot % 3), y = top + 67 + 28 * (slot / 3);
            TemperingScreen.panel(g, x - 13, y - 13, 26, 26, 0xFFEAD8E1, 0xFFF7EFF2);
        }
        for (var cell : card.cells()) {
            int slot = cell.slot();
            int x = left + 35 + 28 * (slot % 3), y = top + 67 + 28 * (slot / 3);
            boolean covered = supply.covered()[slot];
            var options = cell.options();
            alternatives |= options.size() > 1;
            int option = (int) ((Util.getMillis() / 1600L) % options.size());
            if (inside(mx, my, x, y, 13)) {
                over = slot;
                if (hover != slot) choice = option;
                option = choice;
                tooltip = options.get(option);
            }
            int edge = over == slot ? PLUM : covered ? JADE : NEED;
            TemperingScreen.panel(g, x - 13, y - 13, 26, 26, edge, covered ? 0xFFF0FAF5 : 0xFFFFE4EB);
            g.renderItem(options.get(option), x - 8, y - 8);
            if (!covered) g.fill(x - 3, y + 9, x + 3, y + 11, NEED);
        }
        hover = over;
        label(g, Component.literal("→"), 106, 91, 24, PLUM, true);
        int x = left + 151, y = top + 95;
        boolean output = inside(mx, my, x, y, 16);
        TemperingScreen.panel(g, x - 16, y - 16, 32, 32, output ? PLUM : RIM, TINT);
        g.renderItem(card.result(), x - 8, y - 8);
        g.renderItemDecorations(font, card.result(), x - 8, y - 8);
        if (output) tooltip = card.result();

        label(g, text("legend"), 12, 146, 284, PLUM, false);
        label(g, text(alternatives ? "variants" : "hover"), 12, 161, 284, PLUM, false);
        label(g, text(card.transfersBow() ? "bow" : "readonly"), 12, 176, 284, INK, false);
        if (!tooltip.isEmpty()) g.renderTooltip(font, tooltip, mx, my);
    }

    private static boolean inside(int mx, int my, int x, int y, int half) {
        return mx >= x - half && mx < x + half && my >= y - half && my < y + half;
    }
}
