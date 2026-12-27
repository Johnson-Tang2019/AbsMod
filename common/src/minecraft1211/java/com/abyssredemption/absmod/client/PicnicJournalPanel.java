package com.abyssredemption.absmod.client;

import static com.abyssredemption.absmod.client.TemperingScreen.fit;
import static com.abyssredemption.absmod.client.TemperingScreen.panel;

import com.abyssredemption.absmod.spirit.Picnic;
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

/** A five-row tasting menu. Only display counts and scenes already sent to the current reader. */
final class PicnicJournalPanel extends JournalPanel {
    private static final int INK = 0xff55293f, MUTED = 0xff725162, ACCENT = 0xff973755;
    private static final int RIM = 0xffdc95ae, MILK = 0xfffffaf7, JAM = 0xffffe2e9;
    private final Component heading, summary;
    private final List<Component> rows;
    private final boolean album, recipes, memory;
    private final ItemStack emblem;
    private final ItemStack[] icons = new ItemStack[5];
    @Nullable private Component overflow;

    @Nullable
    static PicnicJournalPanel from(Component data, List<Component> rows, List<Component> controls) {
        var parts = data.getSiblings();
        if (parts.size() != 4 || rows.size() != 5 || controls.size() > 4
                || rows.stream().anyMatch(row -> row.getSiblings().size() != 3)) return null;
        return switch (key(parts.get(1))) {
            case "now", "wish", "rules.tip", "choose", "pairing" ->
                    new PicnicJournalPanel(parts.get(0), parts.get(1), rows);
            default -> null;
        };
    }

    private static final String PREFIX = "picnic.absmod.";

    private static String key(Component text) {
        if (!(text.getContents() instanceof TranslatableContents entry)) return "";
        return entry.getKey().startsWith(PREFIX) ? entry.getKey().substring(PREFIX.length()) : "";
    }

    private static ItemStack icon(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", id))
                .map(item -> item.getDefaultInstance()).orElse(ItemStack.EMPTY);
    }

    private static int count(Component value) {
        if (value.getContents() instanceof TranslatableContents text && text.getArgs().length == 1) {
            String number = String.valueOf(text.getArgs()[0]);
            if (number.length() == 1 && number.charAt(0) >= '0' && number.charAt(0) <= '4')
                return number.charAt(0) - '0';
        }
        return -1;
    }

    private PicnicJournalPanel(Component heading, Component summary, List<Component> rows) {
        this.heading = heading;
        this.summary = summary;
        this.rows = rows;
        String mode = key(summary);
        album = mode.equals("now") || mode.equals("wish");
        recipes = mode.equals("choose");
        memory = mode.equals("pairing");
        emblem = icon(memory ? "cherry_tea_table" : "milkshake_tray");
        for (int i = 0; i < icons.length; i++) {
            icons[i] = ItemStack.EMPTY;
            if (album) icons[i] = icon(Picnic.Food.at(i).id());
            else if (recipes && i > 0) icons[i] = icon(Picnic.CUPS.get(i - 1).itemId());
        }
        if (memory || recipes) {
            for (var food : Picnic.Food.values()) {
                if (key(detail(memory ? 1 : 0)).equals("mix." + food.id()))
                    icons[memory ? 1 : 0] = icon(food.id());
            }
        }
        if (memory && detail(0).getContents() instanceof TranslatableContents cup) {
            for (var variant : Picnic.CUPS)
                if (cup.getKey().endsWith(".mix." + variant.itemId())) icons[0] = icon(variant.itemId());
        }
    }

    private Component detail(int row) { return rows.get(row).getSiblings().get(2); }

    @Override Button button(Component label, Button.OnPress click, int x, int y, int w, int h) {
        int index = -1;
        if (w == 116) {
            for (int i = 0; i < rows.size(); ++i) {
                if (rows.get(i).getSiblings().get(1) == label) index = i;
            }
        }
        return new Choice(label, click, x, y, w, h, index);
    }

    private final class Choice extends Button {
        private final int index;

        Choice(Component label, OnPress click, int x, int y, int w, int h, int index) {
            super(x, y, w, h, label, click, DEFAULT_NARRATION);
            this.index = index;
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            int x = getX(), y = getY();
            boolean hover = active && isHoveredOrFocused();
            boolean wanted = index >= 0 && album && key(detail(index)).equals("choice");
            int ink = !active ? 0xff897982 : hover ? 0xffffffff : wanted ? 0xff27594f : INK;
            int wash = !active ? 0xfff4edf0 : hover ? ACCENT : wanted ? 0xffe1f7eb : index >= 0 ? MILK : JAM;
            panel(g, x, y, width, height, !active ? 0xffddd2d7 : hover ? INK : wanted ? 0xff74b29c : RIM, wash);
            boolean icon = index >= 0 && !icons[index].isEmpty();
            if (icon) g.renderItem(icons[index], x + 3, y + 1);
            int first = icon ? 23 : 3;
            int amount = index >= 0 && album ? count(detail(index)) : -1;
            fit(g, Minecraft.getInstance().font, getMessage(), x + first, y + (amount < 0 ? 6 : 3),
                    width - first - 3, ink, !icon);
            if (amount >= 0) {
                for (int i = 0; i < 4; i++) {
                    int left = x + first + 22 * i;
                    g.fill(left, y + 14, left + 19, y + 16,
                            i < amount ? (hover ? 0xffffe7a6 : ACCENT) : (hover ? 0xffad637e : 0xffe8dce2));
                }
            }
        }
    }

    @Override void background(GuiGraphics g, int x, int y) {
        panel(g, x, y, 308, 214, RIM, MILK);
        g.fill(x + 2, y + 2, x + 306, y + 23, JAM);
        for (int i = 0; i < 5; ++i) {
            int top = y + 39 + i * 24;
            int color = memory && i == 3 ? 0xffffdae6 : (i & 1) == 0 ? 0xffffeff3 : 0xfffff6f6;
            g.fill(x + 7, top, x + 301, top + 23, color);
        }
    }

    @Override void labels(GuiGraphics g, Font font, int mx, int my) {
        overflow = null;
        g.renderItem(emblem, 9, 4);
        fit(g, font, heading, 29, 9, 269, INK, false);
        fit(g, font, summary, 11, 28, 286, ACCENT, false);
        for (int i = 0; i < rows.size(); ++i) {
            var row = rows.get(i).getSiblings();
            int y = 47 + 24 * i;
            if ("-1".equals(row.getFirst().getString())) {
                boolean show = !icons[i].isEmpty();
                if (show) g.renderItem(icons[i], 11, y - 5);
                fit(g, font, row.get(1), show ? 33 : 12, y, show ? 92 : 113, INK, false);
            }
            var detail = row.get(2);
            var lines = font.split(detail, 164);
            int top = lines.size() > 1 ? y - 4 : y;
            for (int j = 0; j < Math.min(2, lines.size()); ++j)
                g.drawString(font, lines.get(j), 134, top + 9 * j, memory && i == 3 ? ACCENT : MUTED, false);
            if (lines.size() > 2 && mx >= 130 && mx < 301 && my >= y - 8 && my < y + 15)
                overflow = detail;
        }
    }

    @Override void tooltip(GuiGraphics g, Font font, int mx, int my) {
        if (overflow != null) g.renderTooltip(font, overflow, mx, my);
    }
}
