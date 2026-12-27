package com.abyssredemption.absmod.client;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static com.abyssredemption.absmod.client.TemperingScreen.fit;
import static com.abyssredemption.absmod.client.TemperingScreen.panel;

/** A read-only skin for the existing journal. No client lookup of a site's solution or stored progress. */
final class TreasureJournalPanel extends JournalPanel {
    private static final String PREFIX = "treasure.absmod.";
    private static final int INK = 0xFF492D40;
    private static final int SOFT = 0xFF715B68;
    private static final int PAPER = 0xFFFFFBF9;
    private static final int LINE = 0xFFEAD9DA;
    private static final Tint ROSE = new Tint(0xFF873455, 0xFFD284A5, 0xFFFFE1ED);
    private static final Tint JADE = new Tint(0xFF255854, 0xFF71ADA4, 0xFFE2F5ED);
    private static final Tint IRIS = new Tint(0xFF584478, 0xFFAA96CF, 0xFFF0EAFF);
    private static final Tint HONEY = new Tint(0xFF80491F, 0xFFD8A066, 0xFFFFEED4);
    private static final Tint FADED = new Tint(0xFF705965, 0xFFCDBFC6, 0xFFF3ECF0);
    private record Tint(int ink, int rim, int wash) {}

    private final Component title;
    private final Component summary;
    private final List<Component> rows;
    private final boolean contents;
    private final boolean story;
    private final boolean warning;
    private final Tint tint;
    private final int step;
    private final ItemStack emblem;
    @Nullable private Component overflow;

    @Nullable
    static TreasureJournalPanel create(Component data, List<Component> rows, List<Component> controls) {
        var parts = data.getSiblings();
        if (parts.size() != 4 || key(parts.get(1)).isEmpty() || controls.size() > 3) return null;
        boolean story = key(parts.get(0)).startsWith("story.");
        if (rows.size() != (story ? 3 : 5) || rows.stream().anyMatch(row -> row.getSiblings().size() != 3)) {
            return null;
        }
        return new TreasureJournalPanel(parts.get(0), parts.get(1), rows, story);
    }

    private TreasureJournalPanel(Component title, Component summary, List<Component> rows, boolean story) {
        this.title = title;
        this.summary = summary;
        this.rows = rows;
        this.story = story;
        contents = key(title).equals("title");
        String status = key(summary);
        step = story ? 4 : phase(status);
        warning = switch (status) {
            case "wrong_site", "too_far", "wrong_ore", "missing_ore" -> true;
            default -> false;
        };
        tint = switch (step) {
            case 1 -> JADE;
            case 2 -> IRIS;
            case 4 -> HONEY;
            default -> ROSE;
        };
        emblem = new ItemStack(story ? Items.WRITTEN_BOOK : contents ? Items.BOOK : Items.SPYGLASS);
    }

    private static String key(Component value) {
        if (value.getContents() instanceof TranslatableContents translation && translation.getKey().startsWith(PREFIX)) {
            return translation.getKey().substring(PREFIX.length());
        }
        return "";
    }

    private static int phase(String key) {
        return switch (key) {
            case "stage.riddle", "wrong_site" -> 0;
            case "stage.trace", "too_far" -> 1;
            case "stage.attune", "wrong_ore", "missing_ore" -> 2;
            case "stage.hunt" -> 3;
            case "stage.done" -> 4;
            default -> -1;
        };
    }

    private static Tint volume(String key) {
        return switch (key) {
            case "book.0" -> JADE;
            case "book.1" -> IRIS;
            case "book.2" -> ROSE;
            default -> HONEY;
        };
    }

    @Override Button button(Component label, Button.OnPress click, int x, int y, int w, int h) {
        // All guessing options share one treatment. Only the contents page distinguishes volumes.
        Tint base = contents && w == 116 ? volume(key(label)) : tint;
        return new Choice(x, y, w, h, label, click, base);
    }

    private static final class Choice extends Button {
        private final Tint base;

        Choice(int x, int y, int w, int h, Component label, OnPress click, Tint base) {
            super(x, y, w, h, label, click, DEFAULT_NARRATION);
            this.base = base;
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
            boolean hover = active && isHoveredOrFocused();
            Tint color = active ? base : FADED;
            panel(g, getX(), getY(), width, height, hover ? color.ink : color.rim,
                    hover ? color.ink : color.wash);
            fit(g, Minecraft.getInstance().font, getMessage(), getX() + 4, getY() + 5,
                    width - 8, hover ? 0xFFFFFFFF : color.ink, true);
        }
    }

    @Override void background(GuiGraphics g, int x, int y) {
        panel(g, x, y, 308, 214, tint.ink, PAPER);
        g.fillGradient(x + 2, y + 2, x + 306, y + 22, tint.wash, PAPER);
        g.fill(x + 7, y + 22, x + 301, y + 23, tint.rim);
        if (warning) g.fill(x + 7, y + 24, x + 301, y + 38, HONEY.wash);
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i).getSiblings();
            int top = y + rowTop(i);
            int height = story ? 37 : 23;
            boolean hidden = key(row.get(2)).equals("pending");
            boolean callout = switch (key(row.get(1))) {
                case "clue", "seal", "finish" -> !hidden;
                default -> false;
            };
            int surface = callout ? tint.wash : i % 2 == 0 ? 0xFFF9F2F2 : PAPER;
            g.fill(x + 7, top, x + 301, top + height, surface);
            if (note(row)) {
                g.fill(x + 8, top + 3, x + 10, top + height - 3, hidden ? LINE : tint.rim);
            }
        }
        g.fill(x + 8, y + 186, x + 300, y + 187, LINE);
    }

    private int rowTop(int row) { return story ? 41 + row * 40 : 39 + row * 24; }
    private static boolean note(List<Component> row) { return row.getFirst().getString().equals("-1"); }

    @Override void labels(GuiGraphics g, Font font, int mx, int my) {
        int start = Math.max(42, (308 - 20 - font.width(title)) / 2);
        g.renderItem(emblem, start, 4);
        fit(g, font, title, start + 20, 8, 298 - start - 20, tint.ink, false);
        fit(g, font, summary, 10, 27, 288, warning ? HONEY.ink : INK, true);
        if (contents) collection(g, font);
        else sequence(g, font);

        overflow = null;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i).getSiblings();
            Component label = row.get(1);
            Component detail = row.get(2);
            int top = rowTop(i);
            int center = top + (story ? 18 : 11);
            int textX = note(row) ? (story ? 87 : 104) : 134;
            int room = 298 - textX;
            boolean hidden = key(detail).equals("pending");
            if (note(row)) {
                fit(g, font, label, 15, center - 4, textX - 21, hidden ? SOFT : tint.ink, false);
            }
            var lines = font.split(detail, room);
            int shown = Math.min(lines.size(), story ? 3 : 2);
            int first = center - (shown * 9 / 2);
            for (int line = 0; line < shown; line++) {
                g.drawString(font, lines.get(line), textX, first + line * 9, hidden ? SOFT : INK, false);
            }
            if (shown < lines.size() && mx >= 7 && mx < 301 && my >= top && my < top + (story ? 37 : 23)) {
                overflow = detail;
            }
        }
    }

    @Override void tooltip(GuiGraphics g, Font font, int mx, int my) {
        if (overflow != null) g.renderTooltip(font, overflow, mx, my);
    }

    /** The server provides a count per book, not the identities of the finished pages. */
    private void collection(GuiGraphics g, Font font) {
        for (int i = 0; i < 3; i++) {
            var row = rows.get(i).getSiblings();
            var label = row.get(1);
            Tint color = volume(key(label));
            int x = 9 + i * 97;
            fit(g, font, label, x, 190, 93, color.ink, true);
            var detail = row.get(2);
            if (!key(detail).equals("leaves") || !(detail.getContents() instanceof TranslatableContents t)
                    || t.getArgs().length != 1) continue;
            int count = switch (String.valueOf(t.getArgs()[0])) {
                case "0" -> 0;
                case "1" -> 1;
                case "2" -> 2;
                default -> -1;
            };
            if (count < 0) continue;
            for (int j = 0; j < 2; j++) {
                int start = x + 3 + j * 45;
                g.fill(start, 202, start + 42, 207, j < count ? color.ink : LINE);
            }
        }
    }

    private void sequence(GuiGraphics g, Font font) {
        for (int i = 0; i < 5; i++) {
            int x = 9 + i * 58;
            boolean current = step == i;
            if (current) panel(g, x, 190, 56, 18, tint.rim, tint.wash);
            else g.fill(x + 2, 205, x + 54, 207, i < step ? tint.rim : LINE);
            fit(g, font, Component.translatable(PREFIX + "rule." + i), x + 2, 194, 52,
                    current ? tint.ink : SOFT, true);
        }
    }
}
