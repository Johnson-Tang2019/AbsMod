package test.local.absfield;

import static test.local.absfield.PrivacyStep.*;

import com.abyssredemption.absmod.client.ResonanceScreen;
import com.abyssredemption.absmod.spirit.BondAdvice;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Observe the real client renderer. The test-local pointer never moves the operating system cursor. */
public final class PrivacyHover {
    private static final String PREFIX = "screen.absmod.resonance.advice.";
    private ResonanceScreen screen;
    private PrivacyStep step;
    private String who;
    private int frames, gathers, colors;
    private boolean inside, itemTooltip;
    private int x, y, width, height, rows;
    private List<String> raw = List.of();
    private BondAdvice rendered;

    static boolean needsPhoto(PrivacyStep phase) {
        return switch (phase) {
            case OWNER, REWIND, TOMORROW, SECOND, BORROW, RECOVER -> true;
            default -> false;
        };
    }

    void begin(Minecraft mc, PrivacyStep phase, String user) {
        check(screen == null && needsPhoto(phase), "Overlapping hover requests");
        screen = (ResonanceScreen) mc.screen;
        step = phase;
        who = user;
        layout(mc);
        frames = gathers = colors = 0;
        x = y = width = height = rows = 0;
        raw = List.of();
        itemTooltip = false;
        rendered = null;
        Screenshot.grab(mc.gameDirectory, "privacy-" + phase + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void layout(Minecraft mc) {
        check(mc.screen == screen && screen.getMenu() == mc.player.containerMenu
                && screen.width == 460 && screen.height == 278 && mc.getWindow().getGuiScale() == 2.0
                && mc.getWindow().getWidth() == 920 && mc.getWindow().getHeight() == 556
                && mc.getLanguageManager().getSelected().equals("zh_cn") && !mc.getDebugOverlay().showDebugScreen(),
                "Unexpected privacy screen, viewport or language");
    }

    @SubscribeEvent
    public void render(ScreenEvent.Render.Pre event) {
        if (screen == null || event.getScreen() != screen || event.isCanceled()) return;
        // Match ClientHooks.drawScreenInternal, changing only the GUI mouse coordinates.
        event.setCanceled(true);
        inside = true;
        try {
            rendered = screen.getMenu().advice();
            screen.renderWithTooltip(event.getGuiGraphics(), screen.getGuiLeft() + 123,
                    screen.getGuiTop() + 84, event.getPartialTick());
            frames++;
        } finally {
            inside = false;
        }
    }

    @SubscribeEvent
    public void gather(RenderTooltipEvent.GatherComponents event) {
        if (!inside) return;
        gathers++;
        itemTooltip |= !event.getItemStack().isEmpty();
        raw = event.getTooltipElements().stream()
                .map(row -> row.left().map(t -> t.getString()).orElse("")).toList();
    }

    @SubscribeEvent
    public void color(RenderTooltipEvent.Color event) {
        if (!inside) return;
        colors++;
        itemTooltip |= !event.getItemStack().isEmpty();
        x = event.getX();
        y = event.getY();
        width = height = 0;
        for (var component : event.getComponents()) {
            width = Math.max(width, component.getWidth(event.getFont()));
            height += component.getHeight();
        }
        rows = event.getComponents().size();
    }

    private static String text(String key, Object... args) {
        check(Language.getInstance().has(PREFIX + key), "Missing advice translation " + key);
        return Component.translatable(PREFIX + key, args).getString();
    }

    private List<String> expected() {
        String key = rendered.step().name().toLowerCase(Locale.ROOT);
        List<String> lines = new ArrayList<>();
        lines.add(text(key));
        switch (rendered.step()) {
            case BATH -> lines.addAll(List.of(text("bath.how"), text("manifest.how"), text("pool")));
            case TALK, GIFT -> lines.addAll(List.of(text("manifest.how"), text(key + ".how")));
            case WALK -> lines.addAll(List.of(text("manifest.how"), text("walk.how", 1)));
            case HUNT -> lines.add(text("hunt.how", 1));
            default -> throw new IllegalStateException("Unexpected owner hint " + key);
        }
        lines.add(text("claims", rendered.talked() ? 1 : 0, rendered.gifted() ? 1 : 0, rendered.bathed() ? 1 : 0));
        lines.add(text("counts", rendered.follow(), 4, rendered.combat(), 4));
        if (step == TOMORROW) lines.add(text("clock", rendered.secondsLeft()));
        else lines.add(text("locked"));
        if (step == REWIND) lines.add(text("rewound"));
        lines.add(text("reset"));
        return lines;
    }

    boolean finish(Minecraft mc) {
        layout(mc);
        if (frames < 2) return false;
        var menu = screen.getMenu();
        var current = menu.advice();
        check(!itemTooltip && current.flags() == rendered.flags() && current.followTicks() == rendered.followTicks()
                && current.combatHits() == rendered.combatHits() && menu.getCarried().isEmpty(),
                "Different item tooltip, cursor or advice after sync");
        int longest = raw.stream().mapToInt(mc.font::width).max().orElse(0);
        if (step == BORROW) {
            check(rendered.step() == BondAdvice.Step.HIDDEN && raw.isEmpty() && gathers == 0 && colors == 0,
                    "Owner tooltip leaked while borrowing");
        } else {
            check(text("hover").equals("好感 · 悬停查看") && mc.font.width(text("hover")) <= 85
                    && gathers == frames && colors == frames && raw.equals(expected())
                    && mc.font.width(raw.getFirst()) <= 80 && raw.stream().noneMatch(
                            t -> t.isBlank() || t.contains(PREFIX) || t.contains("%s")),
                    "Incorrect owner tooltip at " + step + " " + raw);
            check(rows >= raw.size() && (longest <= width || rows > raw.size()) && width > 0 && height > 0
                    && x >= 4 && y >= 4 && x + width <= screen.width - 3 && y + height <= screen.height - 3,
                    "Missing or clipped advice at " + step + " " + x + "," + y + "," + width + "," + height);
        }
        Screenshot.grab(mc.gameDirectory, "privacy-hover-" + step + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("BOND_HOVER step=" + step + " who=" + who + " menu=" + menu.containerId
                + " hint=" + rendered.step() + " flags=" + rendered.flags() + " walk=" + rendered.followTicks()
                + " hits=" + rendered.combatHits() + " left=" + rendered.secondsLeft() + " frames=" + frames
                + " gathers=" + gathers + " colors=" + colors + " size=" + screen.width + "x" + screen.height
                + " mouse=" + (screen.getGuiLeft() + 123) + "," + (screen.getGuiTop() + 84)
                + " box=" + x + "," + y + "," + width + "," + height
                + " raw=" + raw.size() + " rows=" + rows + " longest=" + longest
                + " text=" + (raw.isEmpty() ? "-" : String.join(" | ", raw)));
        screen = null;
        return true;
    }
}
