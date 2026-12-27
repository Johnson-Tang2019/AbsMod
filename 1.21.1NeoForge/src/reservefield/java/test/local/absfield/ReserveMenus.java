package test.local.absfield;

import static test.local.absfield.ReserveField.check;

import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.growth.ReserveArts.State;
import com.abyssredemption.absmod.growth.TemperingMenu;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** Ordinary controls for purchases. Rejection probes also send the original vanilla button packet explicitly. */
final class ReserveMenus {
    private final ReserveField run;
    private int delayed;

    ReserveMenus(ReserveField run) { this.run = run; }

    private static TemperingScreen screen(Minecraft mc) {
        check(mc.screen instanceof TemperingScreen, "Expected tempering workshop");
        return (TemperingScreen) mc.screen;
    }

    private void click(int x, int y) {
        run.act("click " + x + " " + y, 4, mc -> {
            var panel = screen(mc);
            int left = panel.getGuiLeft() + x, top = panel.getGuiTop() + y;
            check(left >= 0 && top >= 0 && left < panel.width && top < panel.height
                    && panel.mouseClicked(left, top, 0), "Workshop control " + x + "," + y);
            panel.mouseReleased(left, top, 0);
        });
    }

    private void next(int expected) {
        click(276, 43);
        run.until("select weapon " + expected, mc -> screen(mc).getMenu().position() == expected);
    }

    private void open(int slot, boolean reserve) {
        run.slot(0);
        run.act("prepare workshop", 5, mc -> {
            mc.player.setYRot(180);
            mc.player.setXRot(-45);
            mc.options.keyShift.setDown(true);
        });
        run.until("crouch", mc -> mc.player.isShiftKeyDown());
        run.act("use heart", 3, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("workshop", mc -> mc.screen instanceof TemperingScreen && screen(mc).getMenu().position() == 1);
        run.act("release shift", 2, ReserveField::release);
        for (int i = 2; i <= slot; i++) next(i);
        if (reserve) click(45, 199);
    }

    private void select(int art) { click(56 + (art-1) * 90, 102); }

    private void choice(int art, State state) {
        run.act("expect " + state, 1, mc -> {
            var menu = screen(mc).getMenu();
            check(menu.reserveCheck(art) == state, "Client choice " + art + " expected " + state + " got " + menu.reserveCheck(art));
        });
        run.step("server " + state, 1, p -> {
            var menu = (TemperingMenu) p.containerMenu;
            check(menu.reserveCheck(art) == state, "Server choice " + art + " " + menu.reserveCheck(art));
        });
    }

    void close() {
        run.act("close", 4, mc -> screen(mc).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        run.until("closed", mc -> mc.screen == null && !mc.player.isShiftKeyDown());
    }

    private void reject(int art, String reason, State expected) {
        choice(art, expected);
        run.act("invalid " + reason, 4, mc -> {
            var menu = screen(mc).getMenu();
            mc.gameMode.handleInventoryButtonClick(menu.containerId,
                    reason.equals("delayed") ? delayed : menu.reserveAction(art));
        });
        choice(art, expected);
        run.step("denied " + reason, 0, p -> {
            var menu = (TemperingMenu) p.containerMenu;
            check(menu.done() == (expected == State.FINISHED), "Early or repeated purchase " + reason);
            System.out.println("RESERVE_REJECT " + reason + " slot=" + menu.position() + " state=" + expected);
        });
    }

    void invalid() {
        open(1, true);
        select(3);
        reject(3, "named", State.MATERIAL);
        run.photo("01-named");
        reject(1, "same", State.PRIMARY);
        run.step("standard minerals", 6, p -> {
            p.getInventory().setItem(12, ReserveChecks.item("ember_silver_ingot", 2));
            p.containerMenu.broadcastChanges();
        });
        choice(3, State.READY);
        run.act("cache first button", 1, mc -> delayed = screen(mc).getMenu().reserveAction(3));
        next(2);
        reject(3, "delayed", State.READY);
        next(3);
        next(4);
        reject(2, "rank", State.RANK);
        next(1);
        run.step("duplicate identity", 5, p -> {
            var bag = p.getInventory();
            check(bag.getItem(21).isEmpty(), "Occupied duplicate slot");
            bag.setItem(21, bag.getItem(1).copy());
            p.containerMenu.broadcastChanges();
        });
        reject(3, "duplicate", State.OWNER);
        run.step("same data new stack", 6, p -> {
            var bag = p.getInventory();
            check(ItemStack.matches(bag.getItem(1), bag.getItem(21)), "Unexpected copied equipment");
            bag.setItem(1, bag.removeItemNoUpdate(21));
            p.containerMenu.broadcastChanges();
        });
        reject(3, "replaced", State.CHANGED);
        close();
    }

    void install(int slot, int art, String prefix) {
        open(slot, true);
        select(art);
        choice(art, State.READY);
        run.photo(prefix + "-offer");
        click(215, 199);
        run.until("paid " + prefix, mc -> screen(mc).getMenu().done());
        reject(art, prefix + "-replay", State.FINISHED);
        run.photo(prefix + "-paid");
        close();
    }

    void full() {
        open(1, true);
        select(3);
        reject(3, "full", State.FULL);
        run.photo("04-full");
        select(2);
        reject(2, "occupied", State.OCCUPIED);
        close();
    }

    void change() {
        open(2, false);
        click(150, 74);
        select(2);
        run.act("primary change", 1, mc -> check(screen(mc).getMenu().check(true, 2) == TemperingMenu.State.READY,
                "Cannot change primary art"));
        click(220, 197);
        run.until("primary paid", mc -> screen(mc).getMenu().done());
        close();
        open(2, true);
        select(2);
        choice(2, State.PRIMARY);
        run.photo("09-dormant");
        close();
    }

    void restored() {
        open(1, true);
        choice(3, State.FULL);
        run.photo("12-reloaded");
        next(2);
        choice(2, State.PRIMARY);
        run.photo("13-preserved");
        close();
    }
}
