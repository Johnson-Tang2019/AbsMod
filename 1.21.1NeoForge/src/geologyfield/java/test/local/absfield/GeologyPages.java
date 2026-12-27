package test.local.absfield;

import static test.local.absfield.GeologyField.check;
import static test.local.absfield.GeologyLane.item;

import com.abyssredemption.absmod.client.CatJournalScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** The old guide stays in the original slot. Inspect its empty and complete pages through normal screen clicks. */
final class GeologyPages {
    private final GeologyField run;

    GeologyPages(GeologyField run) { this.run = run; }

    void read(String prefix, boolean filled) {
        run.slot(3);
        run.until("guide held", mc -> mc.player.onGround() && !mc.player.isShiftKeyDown()
                && mc.player.getMainHandItem().is(item("field_guide")) && mc.player.getOffhandItem().is(Items.FLINT));
        run.act("journal", 4, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("journal open", mc -> mc.screen instanceof CatJournalScreen);
        page(prefix + "-home", "title", "summary.index");
        click(0);
        page(prefix + "-stone", "sample", filled ? "summary.ore" : "summary.empty");
        if (filled) {
            for (String ore : new String[]{"deep", "silver", "tide"}) {
                click(7);
                page(prefix + "-" + ore, "sample", "summary.ore");
            }
            click(6);
            page(prefix + "-previous", "sample", "summary.ore");
        }
        click(5);
        click(4);
        page(prefix + "-route", "route", "summary.route");
        close();
    }

    private static CatJournalScreen panel(Minecraft mc) {
        check(mc.screen instanceof CatJournalScreen, "Expected geology journal");
        return (CatJournalScreen) mc.screen;
    }

    private void click(int id) {
        run.act("click " + id, 5, mc -> {
            var screen = panel(mc);
            int x = screen.getGuiLeft() + (id < 5 ? 67 : 55 + (id - 5) * 97);
            int y = screen.getGuiTop() + (id < 5 ? 50 + id * 24 : 173);
            check(screen.mouseClicked(x, y, 0), "Inactive action " + id + " " + screen.getTitle().getString());
            screen.mouseReleased(x, y, 0);
        });
    }

    private void close() {
        run.act("escape", 4, mc -> panel(mc).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        run.until("closed", mc -> mc.screen == null);
    }

    private static void key(Component component, String suffix) {
        check(component.getContents() instanceof TranslatableContents value && value.getKey().equals("geology.absmod." + suffix)
                && !component.getString().isBlank(), "Wrong text " + suffix + " " + component);
    }

    private void page(String name, String title, String status) {
        run.act("read " + name, 1, mc -> {
            var data = panel(mc).getTitle();
            var parts = data.getSiblings();
            if (title != null) key(parts.get(0), title);
            key(parts.get(1), status);
            check(!data.getString().contains(".absmod.") && parts.get(2).getSiblings().size() >= 5,
                    "Missing text " + name);
            System.out.println("GEOLOGY_PAGE " + name + " status=" + status + " label=" + parts.get(0).getString());
        });
        run.photo(name);
    }
}
