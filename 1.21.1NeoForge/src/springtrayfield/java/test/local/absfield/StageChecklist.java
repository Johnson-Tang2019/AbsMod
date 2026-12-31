package test.local.absfield;

import static test.local.absfield.SpringTrayField.check;
import static test.local.absfield.SpringTrayField.server;

import com.abyssredemption.absmod.client.JourneyPinHud;
import com.abyssredemption.absmod.client.SupplyPlanScreen;
import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.network.JourneyPinPayload;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/** Continue from a sealed Stage II blade using the actual planner and the field guide. */
final class StageChecklist {
    private final SecondStage route;
    private final SpringTrayField run;
    private final boolean resume = Boolean.getBoolean("absfield.resumeBill");

    StageChecklist(SecondStage route) {
        this.route = route;
        run = route.run;
    }

    void schedule(String chapter) {
        identity();
        if (chapter.equals("replace")) {
            if (resume) {
                run.until("paid tier hint", 80, this::paidHint);
                run.capture("24-paid-hud");
            }
            route.list("25-old-list", 0, 0);
            planner();
            run.capture("26-replace");
            press("supply.absmod.replace");
            run.until("save acknowledgement", 80, mc -> ((TemperingScreen)mc.screen).getMenu().tracks(false, 3));
            run.step("saved badge", 4, mc -> check(planned(mc, true), "Badge or selection not updated"));
            run.capture("27-saved");
            route.close();
            openList();
            verifyList("28-stage-three", false);
        } else if (chapter.equals("clear")) {
            openList();
            verifyList("29-reopened", false);
            press("supply.absmod.clear");
            verifyList("30-cleared", true);
        } else {
            openList();
            verifyList("31-empty", true);
        }
        route.close();
        identity();
    }

    private void identity() {
        run.inspect("same Stage II blade", 5, p -> {
            route.identity(p, false, 2, 10);
            var blade = p.getInventory().getItem(3);
            check(blade.is(TrayShore.item("meow_blade_stage_2")) && blade.getDamageValue() == 48,
                    "Tier or damage changed");
        });
    }

    private boolean paidHint(Minecraft mc) {
        try {
            var field = JourneyPinHud.class.getDeclaredField("current");
            field.setAccessible(true);
            var packet = (JourneyPinPayload) field.get(null);
            var expected = Component.translatable("supply.absmod.hud.reached", 2).getString();
            return mc.screen == null && packet != null && packet.page() == -2 && packet.row() == -1
                    && !expected.contains("absmod.") && expected.equals(packet.hint().getString());
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private void planner() {
        run.select(2);
        route.air(true);
        run.until("sneak-use Heart", 80, mc -> mc.screen instanceof TemperingScreen);
        run.step("release crouch", 4, mc -> mc.options.keyShift.setDown(false));
        press("mastery.absmod.tab.2");
        if (resume) {
            run.capture("25-resume");
            press("supply.absmod.next", 3);
            run.until("server preview", 80, mc -> mc.screen.children().stream().anyMatch(widget ->
                    widget instanceof Button b && b.visible && b.active && b.getMessage().getString().equals(
                            Component.translatable("supply.absmod.replace").getString())));
        } else press("mastery.absmod.plan.open");
        run.until("check selected blade", 80, mc -> planned(mc, false));
    }

    private boolean planned(Minecraft mc, boolean saved) {
        var m = ((TemperingScreen)mc.screen).getMenu();
        if (m.tracks(false, 3) != saved || m.affectionTenths() != 100) return false;
        String key = saved ? "supply.absmod.kept" : "supply.absmod.replace";
        if (!m.hasSupplyPlan() || !m.writableSupplyPlan() || action(mc, key).active == saved) return false;
        return server(mc, p -> {
            var menu = (TemperingMenu)p.containerMenu;
            if (menu.tracks(false, 3) != saved) return false;
            check(menu.position() == 3 && menu.weapons().equals(List.of(3))
                    && menu.weapon() == p.getInventory().getItem(3)
                    && menu.weapon().get(BladeSoulComponents.REFERENCE).soulId().equals(route.existing(p).soulId())
                    && menu.affectionTenths() == 100 && !menu.done(),
                    "Wrong blade selected");
            var list = SupplyPlan.snapshot(p);
            check(list.selection() != null && list.selection().target() == (saved ? 3 : 2),
                    "The planner silently changed the selection");
            System.out.println("STAGE_PLAN saved=" + saved + " slot=3 bond=10 tier=2 target=" + list.selection().target()
                    + " tick=" + p.level().getGameTime());
            return true;
        });
    }

    private static Button action(Minecraft mc, String key, Object... args) {
        String label = Component.translatable(key, args).getString();
        var buttons = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible && b.getMessage().getString().equals(label)).toList();
        check(!key.equals(label) && buttons.size() == 1, "Missing or duplicate visible button " + label);
        return buttons.getFirst();
    }

    private void press(String key, Object... args) {
        run.step(key, 7, mc -> {
            var button = action(mc, key, args);
            String text = button.getMessage().getString();
            int x = button.getX() + button.getWidth() / 2;
            int y = button.getY() + button.getHeight() / 2;
            check(button.active && mc.screen.mouseClicked(x, y, 0), "Rejected click " + key);
            mc.screen.mouseReleased(x, y, 0);
            System.out.println("STAGE_BUTTON key=" + key + " x=" + x + " y=" + y
                    + " text=" + text);
        });
    }

    private void openList() {
        run.select(5);
        route.air(false);
        run.until("standing guide", 80, mc -> mc.screen instanceof SupplyPlanScreen);
    }

    private void verifyList(String frame, boolean empty) {
        run.until(frame, 80, mc -> {
            var menu = ((SupplyPlanScreen)mc.screen).getMenu();
            var shown = menu.snapshot();
            if (menu.hasSupplyPlan() == empty || action(mc, "supply.absmod.clear").active == empty) return false;
            return server(mc, p -> {
                var live = SupplyPlan.snapshot(p);
                if (!live.equals(shown)) return false;
                if (empty) {
                    check(live.status() == SupplyPlan.Status.NONE && live.selection() == null && live.lines().isEmpty()
                            && live.requiredBond() == 0, "Missing removal");
                } else {
                    var choice = live.selection();
                    check(live.status() == SupplyPlan.Status.ACTIVE && choice != null && !choice.convert()
                            && choice.source().role() == Role.BLADE && choice.source().route() == BladeRoute.NORMAL
                            && choice.source().stage() == 2 && choice.target() == 3 && !live.needsMirror()
                            && live.requiredBond() == 25 && live.missingKinds() == 2 && live.lines().equals(List.of(
                            new SupplyPlan.Line(Items.DIAMOND, 2, 0), new SupplyPlan.Line(Items.LAPIS_LAZULI, 16, 0))),
                            "Unexpected replacement " + live);
                }
                System.out.println("STAGE_CHECKLIST frame=" + frame + " status=" + live.status()
                        + " bond=" + live.requiredBond() + " diamonds=" + (empty ? 0 : live.lines().getFirst().required())
                        + " lapis=" + (empty ? 0 : live.lines().getLast().required()) + " tick=" + p.level().getGameTime());
                return true;
            });
        });
        run.capture(frame);
    }
}
