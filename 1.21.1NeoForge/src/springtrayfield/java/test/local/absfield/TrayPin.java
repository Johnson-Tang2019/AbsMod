package test.local.absfield;

import static test.local.absfield.SpringTrayField.check;
import static test.local.absfield.SpringTrayField.server;
import static test.local.absfield.TrayShore.*;

import com.abyssredemption.absmod.client.CommissionScreen;
import com.abyssredemption.absmod.client.JourneyPinHud;
import com.abyssredemption.absmod.commission.JourneyPins;
import com.abyssredemption.absmod.garden.SpringCrystalTray;
import com.abyssredemption.absmod.network.JourneyPinPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Open the board, click the real pin and inspect the received HUD packet without issuing progress. */
final class TrayPin {
    private final SpringTrayField run;

    TrayPin(SpringTrayField run) { this.run = run; }

    private void swap(boolean books) {
        run.step("open inventory", 4, mc -> KeyMapping.click(mc.options.keyInventory.getKey()));
        run.until("inventory", 60, mc -> mc.screen instanceof InventoryScreen);
        run.step("swap supplies", 4, mc -> {
            int menu = mc.player.inventoryMenu.containerId;
            mc.gameMode.handleInventoryMouseClick(menu, 12, 1, ClickType.SWAP, mc.player);
            mc.gameMode.handleInventoryMouseClick(menu, 13, 40, ClickType.SWAP, mc.player);
        });
        run.until("check both hands", 60, mc -> server(mc, p -> books
                ? p.getMainHandItem().is(item("field_guide")) && p.getOffhandItem().is(Items.PAPER)
                : p.getMainHandItem().isEmpty() && p.getOffhandItem().is(Items.AMETHYST_SHARD)
                  && p.getInventory().getItem(12).is(item("field_guide")) && p.getInventory().getItem(13).is(Items.PAPER)));
        run.step("exit inventory", 4, mc -> mc.screen.onClose());
    }

    private void click(int x, int y) {
        run.step("board button " + x + "," + y, 4, mc -> {
            var menu = (CommissionScreen)mc.screen;
            int px = menu.getGuiLeft() + x, py = menu.getGuiTop() + y;
            check(menu.mouseClicked(px, py, 0), "Missing menu button");
            menu.mouseReleased(px, py, 0);
        });
    }

    void open() {
        run.select(1);
        swap(true);
        run.step("face sky", 4, mc -> mc.player.setXRot(-55));
        run.until("point at air", 30, mc -> mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS);
        run.step("open commission board", 4, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("board", 80, mc -> mc.screen instanceof CommissionScreen);
        click(244, 12);
        for (int group = 0; group < 3; ++group) click(281, 37);
        click(168, 37);
        run.step("check tint button", 4, mc -> {
            var menu = ((CommissionScreen) mc.screen).getMenu();
            check(menu.pinAction(21, 1) == 255, "Wrong E2 button");
        });
        click(274, 86);
        run.until("real pin selected", 80, mc -> ((CommissionScreen)mc.screen).getMenu().pinned(21, 1)
                && server(mc, p -> JourneyPins.index(p) == 127 && marks(p) == 0));
        run.capture("02-tracking");
        run.step("close commission board", 4, mc -> mc.screen.onClose());
        swap(false);
    }

    private static JourneyPinPayload packet() {
        try {
            var field = JourneyPinHud.class.getDeclaredField("current");
            field.setAccessible(true);
            return (JourneyPinPayload) field.get(null);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    void hint(String suffix, int age) {
        run.until("tint guidance " + suffix, 80, mc -> {
            var received = packet();
            if (!JourneyPinHud.active() || received == null || received.page() != 21 || received.row() != 1
                    || received.hint() == null || !(received.hint().getContents() instanceof TranslatableContents json)
                    || !json.getKey().equals("pin.absmod.hint.spring_tray." + suffix)) return false;
            boolean valid = server(mc, p -> JourneyPins.index(p) == 127 && marks(p) == 1
                    && p.pick(p.blockInteractionRange(), 1, false) instanceof BlockHitResult hit
                    && hit.getBlockPos().equals(A) && stage(p.serverLevel(), A) == age
                    && !p.serverLevel().getBlockState(A).getValue(SpringCrystalTray.TINTED));
            if (!valid) return false;
            String label = received.hint().getString();
            int width = mc.font.width(label);
            check(!label.contains("absmod.") && width > 0 && width <= 167, "Pin overflow " + label);
            System.out.println("TRAY_PIN x=7 age=" + age + " key=" + suffix + " width=" + width + " value=" + label);
            return true;
        });
    }

    void clear() {
        run.until("unpin after tint", 80, mc -> !JourneyPinHud.active() && packet() == null
                && server(mc, p -> JourneyPins.index(p) == -1 && marks(p) == 9));
        run.step("confirm auto-clear", 2, mc -> System.out.println("TRAY_PIN x=7 age=3 key=cleared"));
        run.capture("05-tinted");
    }
}
