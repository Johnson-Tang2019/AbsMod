package com.abyssredemption.absmod.client;

import static com.abyssredemption.absmod.client.TemperingScreen.fit;
import static com.abyssredemption.absmod.client.TemperingScreen.panel;

import com.abyssredemption.absmod.survey.GeologyNotes;
import com.abyssredemption.absmod.survey.GeologyNotes.Ore;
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

/** Presents only the local notebook snapshot supplied by the existing read-only menu. */
final class GeologyJournalPanel extends JournalPanel {
    private static final String PREFIX = "geology.absmod.";
    private static final int INK = 0xFF472D41, MUTED = 0xFF765E72;
    private static final int PAPER = 0xFFFFFBF9, LINE = 0xFFEEDFE5;
    private record Tint(int ink, int edge, int wash) {}
    private static final Tint ROSE = new Tint(0xFF893455, 0xFFD881A0, 0xFFFFE3ED);
    private static final Tint IRIS = new Tint(0xFF5B4184, 0xFFA58ACC, 0xFFF2EAFF);
    private static final Tint EMBER = new Tint(0xFF87421A, 0xFFD69956, 0xFFFFEDD7);
    private static final Tint TIDE = new Tint(0xFF205E62, 0xFF63AAAD, 0xFFDEF4F3);
    private static final Tint SAGE = new Tint(0xFF315F4C, 0xFF76AD91, 0xFFE4F6ED);
    private static final Tint GRAY = new Tint(0xFF675F73, 0xFFBAAEBF, 0xFFF4EEF1);
    private static final List<Tint> TOOLS = List.of(GRAY, IRIS, EMBER);
    private static final List<String> METHODS = List.of("plain", "silk", "fortune");

    private final Component title;
    private final Component summary;
    private final List<Component> rows;
    private final boolean contents;
    private final boolean route;
    private final Tint accent;
    private final ItemStack emblem;
    private final int gap;
    @Nullable private Component overflow;

    @Nullable
    static GeologyJournalPanel create(Component data, List<Component> rows, List<Component> controls) {
        var parts = data.getSiblings();
        if (parts.size() != 4 || rows.size() != 5 || rows.stream().anyMatch(row -> row.getSiblings().size() != 3)) {
            return null;
        }
        var title = key(parts.get(0));
        var summary = key(parts.get(1));
        boolean known = switch (title) {
            case "title" -> controls.isEmpty() && summary.equals("summary.index");
            case "sample" -> controls.size() == 3
                    && (summary.equals("summary.empty") || summary.equals("summary.ore"));
            case "route" -> controls.size() == 1 && summary.equals("summary.route");
            default -> false;
        };
        if (!known) return null;
        for (int i = 0; i < rows.size(); ++i) {
            var fields = rows.get(i).getSiblings();
            if (!fields.getFirst().getString().equals(title.equals("title") ? String.valueOf(i) : "-1")
                    || key(fields.get(1)).isEmpty() || key(fields.get(2)).isEmpty()) return null;
        }
        return new GeologyJournalPanel(parts.get(0), parts.get(1), rows);
    }

    private GeologyJournalPanel(Component title, Component summary, List<Component> rows) {
        this.title = title;
        this.summary = summary;
        this.rows = rows;
        contents = key(title).equals("title");
        route = key(title).equals("route");
        var mineral = ore(key(detail(0)));
        accent = contents ? ROSE : route ? IRIS : tint(mineral);
        emblem = contents ? new ItemStack(Items.BOOK) : route ? new ItemStack(Items.COMPASS) : icon(mineral);
        gap = route ? number(summary, 0, -1) : contents ? opalSpan() : -1;
    }

    private static Component text(String suffix, Object... args) {
        return Component.translatable(PREFIX + "ui." + suffix, args);
    }

    private static String key(Component value) {
        if (value.getContents() instanceof TranslatableContents tr && tr.getKey().startsWith(PREFIX)) {
            return tr.getKey().substring(PREFIX.length());
        }
        return "";
    }

    private Component detail(int index) { return rows.get(index).getSiblings().get(2); }

    private static int number(Component component, int index, int fallback) {
        if (component.getContents() instanceof TranslatableContents tr && index < tr.getArgs().length) {
            var arg = tr.getArgs()[index];
            try {
                return Integer.parseInt(arg instanceof Component c ? c.getString() : String.valueOf(arg));
            } catch (NumberFormatException ignored) {
                // Unfamiliar fields remain readable as their original server-translated text.
            }
        }
        return fallback;
    }

    /** Combine only the two opal samples. The other realms do not contribute to this measurement. */
    private int opalSpan() {
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int i = 0; i < 2; i++) {
            var row = detail(i);
            if (!key(row).equals("seen")) continue;
            int min = number(row, 1, Integer.MAX_VALUE), max = number(row, 2, Integer.MIN_VALUE);
            if (min > max) return -1;
            low = Math.min(low, min);
            high = Math.max(high, max);
        }
        return low > high ? -1 : high - low;
    }

    @Nullable
    private static Ore ore(String key) {
        for (var ore : Ore.values()) {
            if (key.equals("ore." + ore.key()) || key.equals("rock." + ore.key())) return ore;
        }
        return null;
    }

    private static Tint tint(@Nullable Ore ore) {
        if (ore == null) return ROSE;
        return switch (ore) {
            case STONE -> ROSE;
            case DEEP -> IRIS;
            case SILVER -> EMBER;
            case TIDE -> TIDE;
        };
    }

    private static ItemStack icon(@Nullable Ore ore) {
        if (ore == null) return ItemStack.EMPTY;
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", ore.block()))
                .map(item -> item.getDefaultInstance()).orElse(ItemStack.EMPTY);
    }

    @Override Button button(Component label, Button.OnPress click, int x, int y, int w, int h) {
        var ore = ore(key(label));
        boolean plan = key(label).equals("plan");
        var color = plan ? SAGE : ore != null ? tint(ore) : accent;
        var item = plan ? new ItemStack(Items.COMPASS) : icon(ore);
        return new Button(x, y, w, h, label, click, value -> value.get()) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                boolean hover = active && isHoveredOrFocused();
                Tint shade = active ? color : GRAY;
                panel(g, getX(), getY(), width, height, hover ? shade.ink : shade.edge,
                        hover ? shade.ink : shade.wash);
                int inset = item.isEmpty() ? 4 : 22;
                if (!item.isEmpty()) g.renderItem(item, getX() + 4, getY() + 1);
                fit(g, Minecraft.getInstance().font, getMessage(), getX() + inset, getY() + 5,
                        width - inset - 4, hover ? 0xFFFFFFFF : shade.ink, true);
            }
        };
    }

    @Override void background(GuiGraphics g, int x, int y) {
        panel(g, x, y, 308, 214, accent.ink, PAPER);
        g.fillGradient(x + 2, y + 2, x + 306, y + 22, accent.wash, PAPER);
        g.fill(x + 7, y + 22, x + 301, y + 23, accent.edge);
        for (int i = 0; i < rows.size(); i++) {
            int top = y + 39 + i * 24;
            boolean tip = i == (route ? 0 : 4);
            var stripe = tip ? SAGE : accent;
            g.fill(x + 7, top, x + 301, top + 23, tip ? stripe.wash : i % 2 == 0 ? 0xFFF9F3F5 : PAPER);
            if (!contents) g.fill(x + 8, top + 3, x + 10, top + 20, stripe.edge);
        }
        g.fill(x + 8, y + 186, x + 300, y + 187, LINE);
    }

    @Override void labels(GuiGraphics g, Font font, int mx, int my) {
        int start = Math.max(10, (288 - font.width(title)) / 2);
        g.renderItem(emblem, start, 4);
        fit(g, font, title, start + 20, 8, 278 - start, accent.ink, false);
        fit(g, font, summary, 9, 27, 290, INK, true);
        overflow = null;
        for (int i = 0; i < rows.size(); i++) {
            int top = 39 + 24 * i;
            var label = rows.get(i).getSiblings().get(1);
            var detail = detail(i);
            boolean tools = key(label).equals("tools");
            boolean tip = key(label).equals("tip");
            boolean muted = key(detail).equals("unseen");
            int x = contents ? 132 : 98;
            if (!contents) {
                fit(g, font, tools ? text("tools") : label, 15, top + 7, x - 20,
                        tip ? SAGE.ink : accent.ink, false);
            }
            if (tools && methods(g, font, detail, top)) continue;
            int room = 298 - x;
            var lines = font.split(detail, room);
            int first = lines.size() > 1 ? top + 2 : top + 7;
            for (int j = 0; j < Math.min(2, lines.size()); j++) {
                g.drawString(font, lines.get(j), x, first + j * 9, muted ? MUTED : INK, false);
            }
            if (lines.size() > 2 && mx >= 7 && mx < 301 && my >= top && my < top + 23) overflow = detail;
        }
        if (contents) fit(g, font, text("natural"), 10, 170, 288, MUTED, true);
        if (route) fit(g, font, text("layers"), 105, 169, 194, MUTED, true);
        if (contents || route) progress(g, font);
        else scale(g, font);
    }

    private static boolean methods(GuiGraphics g, Font font, Component tally, int top) {
        if (!key(tally).equals("tally")) return false;
        for (int i = 0; i < 3; i++) if (number(tally, i, -1) < 0) return false;
        for (int i = 0; i < 3; i++) {
            int x = 98 + i * 67;
            int count = number(tally, i, 0);
            var color = TOOLS.get(i);
            g.fill(x, top + 1, x + 65, top + 22, color.wash);
            fit(g, font, text(METHODS.get(i)), x + 1, top + 2, 63, color.ink, true);
            fit(g, font, Component.literal(Integer.toString(count)), x + 1, top + 12, 63, INK, true);
        }
        return true;
    }

    private void progress(GuiGraphics g, Font font) {
        var tint = gap >= GeologyNotes.SPAN ? SAGE : IRIS;
        fit(g, font, text("gap"), 10, 195, 75, tint.ink, false);
        var caption = gap < 0 ? text("pending") : text("blocks", gap, GeologyNotes.SPAN);
        fit(g, font, caption, 229, 195, 70, tint.ink, true);
        int span = Math.clamp(gap, 0, GeologyNotes.SPAN);
        g.fill(87, 196, 223, 201, LINE);
        if (span > 0) g.fill(87, 196, 87 + 136 * span / GeologyNotes.SPAN, 201, tint.edge);
        for (int n = 1; n < 4; n++) g.fill(87 + n * 34, 196, 88 + n * 34, 201, PAPER);
    }

    private void scale(GuiGraphics g, Font font) {
        int low = number(detail(1), 0, Integer.MAX_VALUE);
        int high = number(detail(1), 1, Integer.MIN_VALUE);
        int last = number(detail(2), 0, Integer.MIN_VALUE);
        if (low > high || last < low || last > high) {
            fit(g, font, text("natural"), 10, 195, 288, MUTED, true);
            return;
        }
        fit(g, font, text("low", low), 10, 195, 63, MUTED, false);
        fit(g, font, text("high", high), 233, 195, 65, MUTED, true);
        fit(g, font, text("last", last), 76, 188, 154, accent.ink, true);
        g.fill(77, 202, 231, 205, accent.edge);
        int mark = low == high ? 154 : 79 + (int) (150L * (last - low) / (high - low));
        g.fill(mark - 2, 199, mark + 3, 208, accent.ink);
    }

    @Override void tooltip(GuiGraphics g, Font font, int mx, int my) {
        if (overflow != null) g.renderTooltip(font, overflow, mx, my);
    }
}
