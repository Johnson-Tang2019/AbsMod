package test.local.absfield;

import static test.local.absfield.PlannerField.check;

import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Observe the actual NeoForge tooltip before wrapping and after final positioning. */
final class EchoHints {
    private Item item;
    private boolean plan, drawing;
    private int have, gathers, paints;
    private RenderTooltipEvent.GatherComponents raw;
    private RenderTooltipEvent.Color box;

    EchoHints() {
        NeoForge.EVENT_BUS.addListener(this::render);
        NeoForge.EVENT_BUS.addListener(this::gather);
        NeoForge.EVENT_BUS.addListener(this::color);
    }

    void hover(boolean plan, Item item, int have) {
        this.plan = plan;
        this.item = item;
        this.have = have;
        raw = null;
        box = null;
    }

    private void render(ScreenEvent.Render.Pre e) {
        if (item == null || !(e.getScreen() instanceof TemperingScreen screen)) return;
        // Stress wrapping at the right edge of the first cell. Never touch the desktop cursor.
        int x = screen.getGuiLeft() + (item == Items.ECHO_SHARD ? 143 : 163);
        int y = screen.getGuiTop() + (plan ? 140 : 119);
        e.setCanceled(true);
        gathers = paints = 0;
        drawing = true;
        try {
            screen.renderWithTooltip(e.getGuiGraphics(), x, y, e.getPartialTick());
        } finally {
            drawing = false;
        }
    }

    private void gather(RenderTooltipEvent.GatherComponents e) {
        if (!drawing) return;
        raw = e;
        ++gathers;
    }

    private void color(RenderTooltipEvent.Color e) {
        if (!drawing) return;
        box = e;
        ++paints;
    }

    private static String text(String suffix, Object... args) {
        String key = "mastery.absmod.plan." + suffix;
        String value = Component.translatable(key, args).getString();
        check(!value.isBlank() && !key.equals(value), "missing " + key);
        return value;
    }

    void verify(Minecraft mc, String name) {
        var screen = (TemperingScreen) mc.screen;
        check(screen.getMenu().available(item) == have, "incorrect inventory");
        check(raw != null && box != null && gathers == 1 && paints == 1,
                name + " tooltip passes " + gathers + "/" + paints);
        check(plan ? raw.getItemStack().isEmpty() : raw.getItemStack().is(item), "item context");
        var actual = raw.getTooltipElements().stream()
                .map(line -> line.left().orElseThrow().getString()).toList();
        var expected = new ArrayList<String>();
        if (plan) expected.add(item.getDescription().getString());
        else Screen.getTooltipFromItem(mc, item.getDefaultInstance()).forEach(c -> expected.add(c.getString()));
        boolean missing = item == Items.ECHO_SHARD && have == 0;
        if (plan || missing) {
            expected.add(text("counts", have, 1, 1 - have));
            expected.add(text("source." + BuiltInRegistries.ITEM.getKey(item).getPath()));
        }
        if (missing) {
            expected.add(text("echo.seals"));
            expected.add(text("echo.guide"));
            expected.add(text("echo.confirm"));
            boolean zh = mc.getLanguageManager().getSelected().equals("zh_cn");
            for (String token : zh ? List.of("远古城市", "六境回响", "下界淬响", "151", "玫瑰金锭", "预演兑换", "确认兑换")
                    : List.of("Ancient City", "Six Echoes", "Nether Echoes", "151", "Rose Gold Ingot", "Preview", "Exchange"))
                check(actual.stream().anyMatch(s -> s.contains(token)), "missing " + token + " in " + actual);
        }
        check(actual.equals(expected), name + " actual=" + actual + " expected=" + expected);
        var lines = box.getComponents();
        int x = box.getX(), y = box.getY();
        int width = lines.stream().mapToInt(line -> line.getWidth(box.getFont())).max().orElseThrow();
        // Match GuiGraphics.renderTooltipInternal and the three-pixel bottom inset in DefaultTooltipPositioner.
        int height = lines.stream().mapToInt(line -> line.getHeight()).sum() - (lines.size() == 1 ? 2 : 0);
        check(lines.size() >= actual.size() && x >= 4 && y >= 4 && x + width + 4 <= screen.width
                        && y + height + 3 <= screen.height,
                name + " cropped box " + x + "," + y + " size " + width + "x" + height);
        name = screen.width + "-" + name;
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("FIELD_RESULT echo_hint=" + name + " lang=" + mc.getLanguageManager().getSelected()
                + " viewport=" + screen.width + "x" + screen.height + " tooltip=" + x + "," + y
                + "," + width + "," + height + " lines=" + lines.size() + " raw=" + actual);
        item = null;
    }

    // Skip unchanged chapters using the book API. Page Down must take the live book from 108 to 109.
    void openPage(Minecraft mc) {
        var book = (BookViewScreen) mc.screen;
        check(book.setPage(107) && book.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN, 0, 0), "page-down key");
    }

    void verifyPage(Minecraft mc) {
        var book = (GuideBookAccessor) mc.screen;
        check(book.absmod$getPage() == 108, "wrong handbook page");
        var page = book.absmod$getBook().getPage(108);
        String raw = page.getString();
        var lines = mc.font.split(page, 114);
        int widest = lines.stream().mapToInt(mc.font::width).max().orElseThrow();
        boolean zh = mc.getLanguageManager().getSelected().equals("zh_cn");
        check(!raw.contains(".absmod.") && raw.contains(zh ? "下界淬响" : "Nether Echoes")
                && raw.contains(zh ? "回响碎片" : "echo shard"), "guide echo text " + raw);
        check(lines.size() <= 14 && widest <= 114, "guide overflow " + lines.size() + "/" + widest);
        String name = mc.screen.width + "-06-handbook";
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("FIELD_RESULT echo_hint=" + name + " lang=" + mc.getLanguageManager().getSelected()
                + " viewport=" + mc.screen.width + "x" + mc.screen.height + " page=109 lines="
                + lines.size() + " width=" + widest + " raw=" + raw.replace('\n', ' '));
    }
}
