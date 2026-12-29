package com.abyssredemption.absmod.client;

import static com.abyssredemption.absmod.client.TemperingScreen.fit;
import static com.abyssredemption.absmod.client.TemperingScreen.panel;

import com.abyssredemption.absmod.item.Petalweaver;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A three-stop itinerary. Only a server refresh changes the displayed times or stage. */
final class HomecomingJournalPanel extends JournalPanel {
    private static final String PREFIX = "homecoming.absmod.ui.";
    private static final int INK = 0xFF49283E, ROSE = 0xFF922E55, GREEN = 0xFF256151;
    private static final int EDGE = 0xFFCD849F, PAPER = 0xFFFFFCFA, MUTED = 0xFF70566A;
    private final Component title, summary;
    private final List<Component> rows;
    private final int stage;
    private final List<ItemStack> icons = List.of(icon("dawn_opal"), icon("bell_hare_crest"),
            icon("cherry_tea_table"), new ItemStack(Items.COMPASS), new ItemStack(Items.CLOCK));
    @Nullable private Component overflow;

    private static ItemStack icon(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(Petalweaver.id(id)));
    }

    private static boolean key(Component value, String suffix) {
        return value.getContents() instanceof TranslatableContents tr && tr.getKey().equals(PREFIX + suffix);
    }

    @Nullable static HomecomingJournalPanel create(Component data, List<Component> rows, List<Component> controls) {
        var parts = data.getSiblings();
        if (parts.size() != 4 || !key(parts.getFirst(), "title") || rows.size() != 5 || controls.size() != 1
                || rows.stream().anyMatch(row -> row.getSiblings().size() != 3)) return null;
        for (int i = 0; i < 3; ++i) {
            if (key(parts.get(1), "stage." + i)) return new HomecomingJournalPanel(parts, rows, i);
        }
        return null;
    }

    private HomecomingJournalPanel(List<Component> parts, List<Component> rows, int stage) {
        title = parts.getFirst();
        summary = parts.get(1);
        this.rows = rows;
        this.stage = stage;
    }

    @Override Button button(Component label, Button.OnPress click, int x, int y, int w, int h) {
        return new Button(x, y, w, h, label, click, narration -> narration.get()) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                boolean active = isHoveredOrFocused();
                panel(g, getX(), getY(), width, height, active ? INK : EDGE, active ? ROSE : 0xFFFFE8F0);
                fit(g, Minecraft.getInstance().font, label, getX() + 3, getY() + 5, width - 6,
                        active ? 0xFFFFFFFF : ROSE, true);
            }
        };
    }

    @Override void background(GuiGraphics g, int x, int y) {
        panel(g, x, y, 308, 214, ROSE, PAPER);
        g.fillGradient(x + 2, y + 2, x + 306, y + 37, 0xFFFFDBE9, PAPER);
        for (int i = 0; i < 5; ++i) {
            int top = y + 39 + i * 24;
            int tone = i < stage ? 0xFFE6F6EF : i == stage ? 0xFFFFE3EF : i < 3 ? 0xFFF5EFF7 : 0xFFF9F5F1;
            g.fill(x + 8, top, x + 300, top + 22, tone);
            g.fill(x + 8, top, x + 11, top + 22, i < stage ? GREEN : i == stage ? ROSE : 0xFFD9C6CF);
        }
        g.fill(x + 9, y + 190, x + 299, y + 191, 0xFFEACED9);
    }

    @Override void labels(GuiGraphics g, Font font, int mx, int my) {
        overflow = null;
        fit(g, font, title, 12, 8, 196, INK, false);
        fit(g, font, Component.translatable(PREFIX + "step", stage + 1), 208, 8, 89, ROSE, true);
        fit(g, font, summary, 12, 24, 284, MUTED, false);
        for (int i = 0; i < rows.size(); ++i) {
            var row = rows.get(i).getSiblings();
            int y = 39 + i * 24;
            int ink = i < stage ? GREEN : i == stage ? ROSE : INK;
            g.renderItem(icons.get(i), 15, y + 3);
            fit(g, font, row.get(1), 36, y + 7, 74, ink, false);
            fit(g, font, row.get(2), 114, y + 7, 181, INK, false);
            if (mx >= 8 && mx < 300 && my >= y && my < y + 22 && font.width(row.get(2)) > 181)
                overflow = row.get(2);
        }
        fit(g, font, Component.translatable(PREFIX + "time"), 108, 169, 188, MUTED, false);
        fit(g, font, Component.translatable(PREFIX + "guide"), 12, 196, 284, ROSE, false);
    }

    @Override void tooltip(GuiGraphics g, Font font, int mx, int my) {
        if (overflow != null) g.renderTooltip(font, overflow, mx, my);
    }
}
