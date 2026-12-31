package test.local.absfield;

import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.client.ResonanceScreen;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BondAdvice;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Test jar only. The live screen renders the actual menu; no operating system cursor movement. */
public final class ThirdAdvice {
    private static final String PREFIX = "screen.absmod.resonance.advice.";
    private ResonanceScreen screen;
    private int width, height, frames;
    private boolean active, inside, upper;
    private String language;
    private List<String> raw = List.of();
    private Frame last;

    private record Frame(int x, int y, int w, int h, int rows, List<String> text, BondAdvice view) {}

    private ThirdAdvice() {}

    static void preview(Journey journey, String part) {
        var bridge = new JourneyWorkshop(journey, "preview");
        if (!part.equals("blockThird")) {
            bridge.send(mc -> inspect(mc, part));
            return;
        }
        var probe = new ThirdAdvice();
        bridge.send(mc -> {
            inspect(mc, part);
            probe.screen = (ResonanceScreen) mc.screen;
            check(mc.getLanguageManager().getSelected().equals("zh_cn"), "Expected Chinese at entry");
            check(mc.getWindow().getWidth() == 1080 && mc.getWindow().getHeight() == 720
                    && mc.getWindow().getGuiScale() == 2.0, "Unexpected starting framebuffer");
            if (mc.getDebugOverlay().showDebugScreen()) mc.getDebugOverlay().toggleOverlay();
            NeoForge.EVENT_BUS.register(probe);
        });
        for (String locale : List.of("zh_cn", "en_us")) {
            for (int w : new int[] {320, 460}) {
                bridge.send(mc -> probe.resize(mc, locale, w, w == 320 ? 240 : 278));
                bridge.send(mc -> probe.begin(mc, true));
                bridge.send(mc -> {
                    probe.verify(mc);
                    probe.begin(mc, false);
                });
                journey.photo("advice-" + locale + "-" + w);
                bridge.send(probe::verify);
            }
        }
        bridge.send(mc -> {
            NeoForge.EVENT_BUS.unregister(probe);
            probe.resize(mc, "zh_cn", 540, 360);
        });
        bridge.send(mc -> {
            probe.checkLayout(mc);
            inspect(mc, part);
            System.out.println("THIRD_ADVICE_RESTORED zh_cn 1080x720 debug=false");
        });
    }

    private static void inspect(Minecraft mc, String part) {
        var menu = ((ResonanceScreen) mc.screen).getMenu();
        var original = menu.getSlot(0).getItem();
        var preview = menu.getSlot(10);
        var view = menu.advice();
        check(menu.getCarried().isEmpty() && original.has(BladeSoulComponents.REFERENCE)
                && !preview.mayPickup(mc.player) && !preview.mayPlace(original)
                && !preview.getItem().has(BladeSoulComponents.REFERENCE)
                && preview.getItem().getOrDefault(DataComponents.LORE, net.minecraft.world.item.component.ItemLore.EMPTY).lines().isEmpty(), "Preview is not an isolated read-only slot");
        boolean paidGate = part.equals("buyThird");
        check((view.step() == BondAdvice.Step.HIDDEN) == paidGate, "Incorrect bond gate for " + part);
        check(paidGate || view.available(), "No live owner ledger");
        System.out.println("THIRD_ADVICE_MENU " + part + " step=" + view.step() + " bond=" + menu.currentAffection()
                + " walk=" + view.followTicks() + " hits=" + view.combatHits() + " flags=" + view.flags()
                + " left=" + view.secondsLeft());
    }

    private void resize(Minecraft mc, String locale, int w, int h) {
        active = false;
        language = locale;
        width = w;
        height = h;
        var languages = mc.getLanguageManager();
        if (!languages.getSelected().equals(locale)) {
            languages.setSelected(locale);
            languages.onResourceManagerReload(mc.getResourceManager());
        }
        mc.getWindow().setWindowed(w * 2, h * 2);
    }

    private void checkLayout(Minecraft mc) {
        check(mc.screen == screen && screen.width == width && screen.height == height
                && mc.getWindow().getWidth() == width * 2 && mc.getWindow().getHeight() == height * 2
                && mc.getLanguageManager().getSelected().equals(language)
                && !mc.getDebugOverlay().showDebugScreen(), "Layout, locale or F3 changed");
        String hover = text("hover");
        check(hover.equals(language.equals("zh_cn") ? "好感 · 悬停查看" : "Bond · hover")
                && mc.font.width(hover) <= 85, "Missing or oversized bond hover label " + hover);
    }

    private void begin(Minecraft mc, boolean top) {
        checkLayout(mc);
        upper = top;
        frames = 0;
        last = null;
        active = true;
    }

    @SubscribeEvent
    public void render(ScreenEvent.Render.Pre event) {
        if (!active || event.getScreen() != screen || event.isCanceled()) return;
        // Use exactly the renderWithTooltip call in ClientHooks.drawScreenInternal with test-local pointer coordinates.
        event.setCanceled(true);
        inside = true;
        raw = List.of();
        try {
            int x = screen.getGuiLeft() + (upper ? 127 : 122);
            int y = screen.getGuiTop() + (upper ? 34 : 103);
            screen.renderWithTooltip(event.getGuiGraphics(), x, y, event.getPartialTick());
        } finally {
            inside = false;
        }
    }

    @SubscribeEvent
    public void gather(RenderTooltipEvent.GatherComponents event) {
        if (inside && event.getItemStack().isEmpty()) {
            raw = event.getTooltipElements().stream()
                    .map(row -> row.left().map(t -> t.getString()).orElse("")).toList();
        }
    }

    @SubscribeEvent
    public void color(RenderTooltipEvent.Color event) {
        if (!inside || !event.getItemStack().isEmpty() || raw.isEmpty()) return;
        int w = 0, h = 0;
        for (var row : event.getComponents()) {
            w = Math.max(w, row.getWidth(event.getFont()));
            h += row.getHeight();
        }
        last = new Frame(event.getX(), event.getY(), w, h, event.getComponents().size(), raw,
                screen.getMenu().advice());
        frames++;
    }

    private static String text(String key, Object... args) {
        check(Language.getInstance().has(PREFIX + key), "Missing language key " + key);
        return Component.translatable(PREFIX + key, args).getString();
    }

    private void verify(Minecraft mc) {
        active = false;
        checkLayout(mc);
        var box = last;
        check(frames > 0 && box != null, "No rendered owner advice");
        var view = box.view();
        String heading = text(view.step().name().toLowerCase(Locale.ROOT));
        check(box.text().getFirst().equals(heading) && mc.font.width(heading) <= 80
                && box.text().contains(text("claims", view.talked() ? 1 : 0, view.gifted() ? 1 : 0, view.bathed() ? 1 : 0))
                && box.text().contains(text("counts", view.follow(), 4, view.combat(), 4))
                && box.text().contains(text("clock", view.secondsLeft())) && box.text().contains(text("reset"))
                && box.text().stream().noneMatch(s -> s.isBlank() || s.contains(PREFIX) || s.contains("%s")),
                "Bad localized owner rows " + box.text());
        check(box.text().contains(text("short", view.walkingSeconds())) == view.shortWalk()
                && box.text().contains(text("short_bath")) == view.shortBath(), "Calendar details differ from menu");
        check(box.rows() >= box.text().size() && box.x() >= 4 && box.y() >= 4
                && box.x() + box.w() <= width - 3 && box.y() + box.h() <= height - 3,
                "Tooltip escapes viewport " + box);
        int longest = box.text().stream().mapToInt(mc.font::width).max().orElseThrow();
        if (longest > box.w()) check(box.rows() > box.text().size(), "Long line lost instead of wrapping");
        System.out.println("THIRD_ADVICE_HOVER locale=" + language + " size=" + width + "x" + height
                + " anchor=" + (upper ? "top" : "bottom") + " step=" + view.step()
                + " walk=" + view.followTicks() + " hits=" + view.combatHits() + " flags=" + view.flags()
                + " left=" + view.secondsLeft()
                + " box=" + box.x() + "," + box.y() + "," + box.w() + "," + box.h()
                + " raw=" + box.text().size() + " rows=" + box.rows() + " max=" + longest
                + " frames=" + frames + " text=" + String.join(" | ", box.text()));
    }
}
