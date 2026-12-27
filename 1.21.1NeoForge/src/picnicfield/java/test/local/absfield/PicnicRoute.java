package test.local.absfield;

import static test.local.absfield.PicnicField.check;
import static test.local.absfield.PicnicField.server;

import com.abyssredemption.absmod.client.CatJournalScreen;
import com.abyssredemption.absmod.spirit.Picnic;
import com.abyssredemption.absmod.survey.PicnicCamp;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;

/** Drive the player's key bindings, the tea-note UI and the meal item lifecycle. */
final class PicnicRoute {
    private final PicnicField run;
    private final PicnicTable table = new PicnicTable();
    private final PicnicMeals meals = new PicnicMeals(table);

    PicnicRoute(PicnicField run) { this.run = run; }

    void schedule(boolean reopen) {
        run.step("watch", 0, meals::attach);
        if (reopen) {
            run.until("active guest", mc -> server(mc, table::reload));
            run.step("read persisted album", 0, p -> meals.state(p, "reopened", 6, true));
            eat(0, "afterReload");
            run.step("old meal stays invalid", 0, p -> meals.state(p, "noReplay", 6, true));
            album("11-restored", false);
            click(7);
            verifyPage("12-latest", "memory", "pairing");
            close();
            run.slot(0);
            run.step("recall exact original", 4, table::recall);
            return;
        }
        run.step("set a table", 20, table::setup);
        run.until("ground", mc -> mc.player.onGround());
        run.step("empty", 0, p -> meals.state(p, "empty", 0, false));
        serve(0);
        run.step("leave interaction radius", 12, p -> PicnicTable.look(p, true));
        run.step("return to the table", 12, p -> {
            check(Picnic.snapshot(p) == null && table.tea(p) > 0, "Left with a valid picnic or lost independent tea");
            PicnicTable.look(p, false);
        });
        eat(0, "away");
        run.step("no meal after leaving", 0, p -> meals.state(p, "away", 0, false));
        serve(1);
        album("01-current", true);
        click(6);
        verifyPage("02-rules", "rules", "rules.tip");
        click(5);
        click(0);
        verifyPage("03-recipe", null, "choose");
        click(1);
        verifyPage("04-plan", "prepare", "pairing");
        click(6);
        click(8);
        verifyPage("05-refresh", "heading", "now");
        close();
        eat(1, "food1");
        run.step("one meal", 0, p -> meals.state(p, "first", 1, false));
        eat(0, "secondBite");
        run.step("no second bite", 0, p -> meals.state(p, "spent", 1, false));
        camp();
        for (int i = 2; i <= 6; ++i) {
            int round = i;
            serve(i);
            eat(i, "food" + i);
            run.step("new memory " + i, 2, p -> meals.state(p, "meal" + round, round, false));
        }
        album("07-complete", false);
        click(7);
        verifyPage("08-latest", "memory", "pairing");
        click(7);
        verifyPage("09-next", "memory", "pairing");
        click(5);
        click(5);
        click(5);
        run.act("back to tea", 2, mc ->
                check(panel(mc).getTitle().getSiblings().getFirst().getString().contains("4/4"), "Missing four flavors"));
        close();
        serve(7);
        album("10-pending", true);
        close();
        run.step("save pending guest", 1, p -> {
            check(Picnic.snapshot(p) != null && table.tea(p) > 0, "Expected open invitation at logout");
            meals.state(p, "saved", 6, false);
        });
    }

    private void serve(int round) {
        run.slot(1);
        if (round == 2) run.act("look at the table", 3, mc -> {
            mc.player.setYRot(0);
            mc.player.setXRot(15);
        });
        run.step("invite " + round, 12, p -> table.invite(p, round));
        if (round == 2) run.photo("06-table");
        run.until("served " + round, mc -> server(mc, p -> table.served(p, round)));
    }

    private void faceAir() {
        run.act("turn away from interactables", 4, mc -> {
            mc.player.setYRot(180);
            mc.player.setXRot(-12);
        });
        run.until("air", mc -> mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS && mc.player.onGround());
    }

    private static void press(Minecraft mc) {
        mc.options.keyUse.setDown(true);
        KeyMapping.click(mc.options.keyUse.getKey());
    }

    private void eat(int round, String label) {
        faceAir();
        run.step("prepare portion " + label, 3, p -> meals.prepare(p, round));
        run.slot(7);
        if (round == 1) {
            run.act("partial use", 8, PicnicRoute::press);
            run.act("interrupted", 6, PicnicField::release);
            run.step("retained portion", 2, meals::interrupted);
        }
        run.act("eat " + label, 35, PicnicRoute::press);
        run.act("release use", 8, PicnicField::release);
        run.step("accept " + label, 0, p -> meals.eaten(p, round, label));
    }

    private void camp() {
        run.slot(2);
        faceAir();
        run.act("sneak", 5, mc -> mc.options.keyShift.setDown(true));
        run.act("mark camp", 4, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.act("release", 5, PicnicField::release);
        run.step("verify personal camp", 4, p -> {
            check(PicnicCamp.nearby(p, PicnicTable.TABLE), "No personal camp");
            p.serverLevel().setDayTime(16000);
        });
    }

    private static CatJournalScreen panel(Minecraft mc) {
        check(mc.screen instanceof CatJournalScreen, "Expected bell menu");
        return (CatJournalScreen) mc.screen;
    }

    private void click(int button) {
        run.act("bell choice " + button, 5, mc -> {
            var screen = panel(mc);
            int x = screen.getGuiLeft() + (button < 5 ? 45 : 45 + (button - 5) % 3 * 97);
            int y = screen.getGuiTop() + (button < 5 ? 50 + button * 24 : 173 + (button - 5) / 3 * 22);
            check(screen.mouseClicked(x, y, 0), "Inactive bell action " + button);
            screen.mouseReleased(x, y, 0);
        });
    }

    private static void message(Component c, String suffix) {
        check(c.getContents() instanceof TranslatableContents key && key.getKey().equals("picnic.absmod." + suffix)
                && !c.getString().contains(".absmod."), "Untranslated or wrong page " + suffix + " " + c.getString());
    }

    private void verifyPage(String name, String title, String subtitle) {
        run.act("check page " + name, 2, mc -> {
            var panel = panel(mc);
            var parts = panel.getTitle().getSiblings();
            if (title != null) message(parts.get(0), title);
            message(parts.get(1), subtitle);
            check(parts.get(2).getSiblings().size() == 5 && !panel.getTitle().getString().contains(".absmod."),
                    "Incomplete menu " + name);
            check(mc.font.width(parts.get(0)) <= 288 && mc.font.width(parts.get(1)) <= 288, "Long title " + name);
            for (var row : parts.get(2).getSiblings()) {
                var detail = row.getSiblings().get(2);
                check(mc.font.split(detail, 164).size() <= 2, "Clipped row " + name + " " + detail.getString());
            }
            System.out.println("PICNIC_MENU " + name + " title=" + parts.getFirst().getString() + " detail=" + parts.get(1).getString());
        });
        run.photo(name);
    }

    private void album(String name, boolean active) {
        run.slot(1);
        faceAir();
        run.act("bell", 5, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("partner list", mc -> mc.screen instanceof CatJournalScreen);
        click(0);
        click(10);
        run.act("check tea", 1, mc -> check(panel(mc).getTitle().getSiblings().getFirst().getString().contains("April"),
                "Different soul on tea entry"));
        click(8);
        verifyPage(name, "heading", active ? "now" : "wish");
    }

    private void close() {
        run.act("escape", 5, mc -> panel(mc).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        run.until("closed", mc -> mc.screen == null);
    }
}
