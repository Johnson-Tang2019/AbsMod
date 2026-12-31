package com.abyssredemption.absmod.client;

import static com.abyssredemption.absmod.client.TemperingScreen.fit;
import static com.abyssredemption.absmod.client.TemperingScreen.panel;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Keeps both fishing timers readable on the same line in the compact journal. */
final class SupperPanel extends JournalPanel {
    private static final String PREFIX = "supper.absmod.ui.";
    private static final int INK = 0xFF50273F, MUTED = 0xFF714E61, ROSE = 0xFF913356;
    private static final int RIM = 0xFFD88CA8, PAPER = 0xFFFFFBF8, BLOOM = 0xFFFFE4ED;
    private final Component title, summary;
    private final List<Component> rows;
    private final List<ItemStack> icons;
    @Nullable private Component overflow;

    private static String key(Component text) {
        if (text.getContents() instanceof TranslatableContents tr && tr.getKey().startsWith(PREFIX))
            return tr.getKey().substring(PREFIX.length());
        return "";
    }

    @Nullable
    static SupperPanel create(Component data, List<Component> rows, List<Component> controls) {
        var parts = data.getSiblings();
        if (parts.size() != 4 || !key(parts.getFirst()).equals("title")
                || rows.size() != 5 || controls.size() != 6) return null;
        for (Component row : rows) {
            var fields = row.getSiblings();
            if (fields.size() != 3 || !fields.getFirst().getString().equals("-1")) return null;
        }
        for (Component control : controls) {
            var fields = control.getSiblings();
            if (fields.size() != 2) return null;
            if (fields.getFirst().getString().equals("-1")) {
                var icons = icons(key(fields.get(1)), rows);
                return icons.isEmpty() ? null : new SupperPanel(parts, rows, icons);
            }
        }
        return null;
    }

    private SupperPanel(List<Component> parts, List<Component> rows, List<ItemStack> icons) {
        title = parts.getFirst();
        summary = parts.get(1);
        this.rows = rows;
        this.icons = icons;
    }

    private static ItemStack icon(String path) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", path))
                .map(item -> item.getDefaultInstance()).orElse(ItemStack.EMPTY);
    }

    private static ItemStack serving(Component heading) {
        if (heading.getContents() instanceof TranslatableContents tr && tr.getArgs().length == 1
                && tr.getArgs()[0] instanceof Component fish && key(fish).equals("salmon")) {
            return new ItemStack(Items.COOKED_SALMON);
        }
        return new ItemStack(Items.COOKED_COD);
    }

    private static List<ItemStack> icons(String tab, List<Component> rows) {
        return switch (tab) {
            case "tab.book" -> List.of(new ItemStack(Items.FISHING_ROD), new ItemStack(Items.BOWL),
                    serving(rows.get(2).getSiblings().get(1)),
                    key(rows.get(3).getSiblings().get(1)).equals("after")
                            ? icon("blossom_tea") : icon("cherry_blossom_lantern"),
                    new ItemStack(Items.CLOCK));
            case "tab.menu" -> List.of(new ItemStack(Items.COOKED_COD), new ItemStack(Items.COOKED_COD),
                    new ItemStack(Items.COOKED_SALMON), new ItemStack(Items.COOKED_SALMON), icon("field_guide"));
            case "tab.steps" -> List.of(icon("blossom_tea"), icon("dew_cherry_cordial"), icon("bond_bell"),
                    icon("field_guide"), new ItemStack(Items.CLOCK));
            case "tab.drinks" -> List.of(icon("blossom_tea"), icon("dew_cherry_cordial"), icon("dew_cherries"),
                    new ItemStack(Items.GLASS_BOTTLE), new ItemStack(Items.BOWL));
            case "tab.guests" -> List.of(icon("cherry_blossom_lantern"), icon("blossom_spring_stone"),
                    icon("cat_nest"), icon("bond_bell"), new ItemStack(Items.BOWL));
            default -> List.of();
        };
    }

    @Override Button button(Component label, Button.OnPress click, int x, int y, int w, int h) {
        return new Button(x, y, w, h, label, click, narration -> narration.get()) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                boolean hover = active && isHoveredOrFocused();
                panel(g, getX(), getY(), width, height, active && !hover ? RIM : ROSE,
                        !active ? ROSE : hover ? 0xFFFFCADC : BLOOM);
                fit(g, Minecraft.getInstance().font, getMessage(), getX() + 4, getY() + 5,
                        width - 8, active ? INK : 0xFFFFFFFF, true);
            }
        };
    }

    @Override void background(GuiGraphics g, int x, int y) {
        panel(g, x, y, 308, 214, ROSE, PAPER);
        g.fillGradient(x + 2, y + 2, x + 306, y + 37, BLOOM, PAPER);
        g.fill(x + 9, y + 6, x + 12, y + 33, RIM);
        for (int i = 0; i < rows.size(); i++) {
            int top = y + 39 + i * 24;
            var fields = rows.get(i).getSiblings();
            boolean done = key(fields.get(1)).equals("done") && !key(fields.get(2)).equals("todo");
            g.fill(x + 8, top, x + 300, top + 23, done ? 0xFFE9F7F0 : i % 2 == 0 ? 0xFFFFEFF4 : PAPER);
            g.fill(x + 8, top + 2, x + 10, top + 21, done ? 0xFF65AA90 : RIM);
        }
    }

    @Override void labels(GuiGraphics g, Font font, int mx, int my) {
        overflow = null;
        line(g, font, title, 17, 7, 274, ROSE, mx, my);
        line(g, font, summary, 17, 23, 274, INK, mx, my);
        for (int i = 0; i < rows.size(); i++) {
            var fields = rows.get(i).getSiblings();
            int top = 39 + i * 24;
            g.renderItem(icons.get(i), 14, top + 3);
            line(g, font, fields.get(1), 37, top + 2, 258, INK, mx, my);
            line(g, font, fields.get(2), 37, top + 13, 258, MUTED, mx, my);
        }
    }

    private void line(GuiGraphics g, Font font, Component text, int x, int y, int width, int ink, int mx, int my) {
        fit(g, font, text, x, y, width, ink, false);
        if (mx >= x && mx < x + width && my >= y && my < y + 10 && font.width(text) > width) overflow = text;
    }

    @Override void tooltip(GuiGraphics g, Font font, int mx, int my) {
        if (overflow != null) g.renderComponentTooltip(font, List.of(overflow), mx, my);
    }
}
