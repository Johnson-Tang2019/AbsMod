package test.local.absfield;

import static test.local.absfield.SupplyPlanField.check;

import com.abyssredemption.absmod.client.JourneyPinHud;
import com.abyssredemption.absmod.client.SupplyPlanScreen;
import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.network.JourneyPinPayload;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.lwjgl.glfw.GLFW;

/** Observe actual widgets, filter state and live inventory rather than assigning private GUI fields. */
final class SupplyControls {
    private SupplyControls() {}

    private static AbstractContainerScreen<?> menu(Minecraft mc) {
        var screen = (AbstractContainerScreen<?>)mc.screen;
        check(screen.getGuiLeft() >= 0 && screen.getGuiTop() >= 0
                && screen.getGuiLeft() + screen.getXSize() <= screen.width
                && screen.getGuiTop() + screen.getYSize() <= screen.height, "Clipped menu");
        return screen;
    }

    private static Button button(Minecraft mc, int x, int y) {
        var s = menu(mc);
        int mx = s.getGuiLeft() + x, my = s.getGuiTop() + y;
        return s.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible && b.getX() <= mx && mx < b.getX() + b.getWidth()
                        && b.getY() <= my && my < b.getY() + b.getHeight())
                .findFirst().orElseThrow(() -> new AssertionError("Missing control " + x + "/" + y));
    }

    static void click(Minecraft mc, int x, int y) {
        var screen = menu(mc);
        var button = button(mc, x, y);
        int mx = screen.getGuiLeft() + x, my = screen.getGuiTop() + y;
        check(button.active && !button.getMessage().getString().contains(".absmod.")
                && screen.mouseClicked(mx, my, 0), "Inactive control " + x + "/" + y);
        screen.mouseReleased(mx, my, 0);
        System.out.println("SUP_LIST_CLICK " + x + " " + y);
    }

    static void openSurvey(Minecraft mc) {
        var screen = menu(mc);
        String title = Component.translatable("journey.absmod.chapter.4").getString();
        var chip = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible && b.active && b.getMessage().getString().equals(title))
                .findFirst().orElseThrow(() -> new AssertionError("Missing survey chapter"));
        click(mc, chip.getX() + chip.getWidth() / 2 - screen.getGuiLeft(),
                chip.getY() + chip.getHeight() / 2 - screen.getGuiTop());
    }

    static void toggleSignal(Minecraft mc, boolean track) {
        String name = Component.translatable("journey.absmod.survey.signal.name").getString();
        String action = Component.translatable("journey.absmod.pin." + (track ? "start" : "stop")).getString();
        check(button(mc, 110, 63).getMessage().getString().contains(name)
                && button(mc, 274, 63).getMessage().getString().equals(action), "Unexpected survey row or action");
        click(mc, 274, 63);
    }

    static void kept(Minecraft mc, SupplyChecks.Bill bill) {
        var menu = ((TemperingScreen)mc.screen).getMenu();
        check(!button(mc, 126, 199).active && button(mc, 171, 199).active
                && menu.tracks(bill.convert, bill.target), "Missing synchronized saved state " + bill);
        System.out.println("SUP_LIST_KEPT " + bill);
    }

    static Object read(Object source, String key) {
        try {
            var type = source instanceof Class<?> c ? c : source.getClass();
            var field = type.getDeclaredField(key);
            field.setAccessible(true);
            return field.get(source instanceof Class<?> ? null : source);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }

    static void view(Minecraft mc, String label, SupplyChecks.Bill bill, boolean ready, boolean missing, int page) {
        var screen = (SupplyPlanScreen)menu(mc);
        var snapshot = screen.getMenu().snapshot();
        SupplyChecks.inspect(snapshot, bill, ready);
        var expected = snapshot.lines().stream().filter(line -> !missing || line.missing() > 0).toList();
        var shown = (List<?>)read(screen, "rows");
        int pages = Math.max(1, (expected.size() + 5) / 6);
        check(expected.equals(shown) && read(screen, "page").equals(page - 1) && read(screen, "pages").equals(pages)
                && read(screen, "missingOnly").equals(missing)
                && button(mc, 51, 199).active == (bill != SupplyChecks.Bill.NONE), "Wrong overview " + label);
        if (bill != SupplyChecks.Bill.NONE) {
            check(button(mc, 240, 36).active == (snapshot.missingKinds() > 0)
                    && button(mc, 112, 199).active == (page > 1)
                    && button(mc, 186, 199).active == (page < pages), "Incorrect navigation " + label);
        }
        System.out.println("SUP_LIST_VIEW " + label + " status=" + snapshot.status() + " rows=" + shown.size()
                + " filter=" + missing + " page=" + page + "/" + pages);
    }

    static void hud(Minecraft mc, String label, SupplyChecks.Bill bill, boolean ready) {
        boolean pin = label.equals("09-pin");
        check(mc.screen == null && mc.getOverlay() == null && !mc.options.hideGui
                && JourneyPinHud.active() == (bill != SupplyChecks.Bill.NONE), "Wrong current journey HUD");
        var value = (JourneyPinPayload)read(JourneyPinHud.class, "current");
        String prompt = "-";
        if (pin) {
            check(value != null && value.page() == 4 && value.row() == 0, "Journey must take priority");
            prompt = "survey/signal";
        } else if (bill == SupplyChecks.Bill.NONE) {
            check(value == null, "Ghost reminder");
        } else {
            String key = "supply.absmod.hud.";
            var icon = (ItemStack)read(JourneyPinHud.class, "icon");
            var title = (Component)read(JourneyPinHud.class, "title");
            var tag = (Component)read(JourneyPinHud.class, "reference");
            check(value != null && value.page() == -2 && value.row() == -1 && icon.is(Items.AMETHYST_SHARD)
                    && title.getString().equals(Component.translatable(key + "title").getString())
                    && tag.getString().equals(Component.translatable(key + "tag").getString()), "Wrong list card");
            var hint = (TranslatableContents)value.hint().getContents();
            check(hint.getKey().equals(key + (ready ? "ready" : "missing"))
                    && !value.hint().getString().contains(".absmod."), "Wrong HUD state " + value);
            if (ready) prompt = "ready";
            else {
                var item = bill == SupplyChecks.Bill.BOW ? Items.ECHO_SHARD : Items.AMETHYST_SHARD;
                check(hint.getArgs().length == 2 && hint.getArgs()[0] instanceof Component name
                        && name.getString().equals(item.getDescription().getString())
                        && hint.getArgs()[1].toString().equals("1"), "Wrong first shortage " + value.hint());
                prompt = bill == SupplyChecks.Bill.BOW ? "echo_shard=1" : "amethyst_shard=1";
            }
        }
        System.out.println("SUP_LIST_HUD " + label + " prompt=" + prompt);
    }

    static void page(Minecraft mc, boolean down) {
        check(menu(mc).keyPressed(down ? GLFW.GLFW_KEY_PAGE_DOWN : GLFW.GLFW_KEY_PAGE_UP, 0, 0), "Page key ignored");
    }

    static void wheel(Minecraft mc, int delta) {
        var screen = menu(mc);
        check(screen.mouseScrolled(screen.getGuiLeft() + 50, screen.getGuiTop() + 80, 0, delta), "Scroll ignored");
    }
}
