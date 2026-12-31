package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;
import static test.local.absfield.PrivacyStep.*;

import com.abyssredemption.absmod.client.ResonanceScreen;
import com.abyssredemption.absmod.spirit.ResonanceMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** The client only moves existing stacks via ordinary container clicks. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class PrivacyClient {
    private final PrivacyHover hover = new PrivacyHover();
    private int title, index, age, settle, firstId = -1;
    private String who;
    private boolean done, issued;
    private int priorFlags, awaiting;
    private long issuedAt;

    public PrivacyClient() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.register(hover);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.screen instanceof DisconnectedScreen) {
                check(index == values().length, "Early disconnect");
                done = true;
                System.out.println("BOND_EXIT " + who);
                mc.stop();
                return;
            }
            if (mc.screen instanceof TitleScreen && ++title == 25) {
                who = mc.getUser().getName();
                check(A.equals(who) || B.equals(who), "Unexpected user");
                location(who);
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                var addr = "127.0.0.1:" + Integer.getInteger("absfield.port");
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(addr),
                        new ServerData("Private bond test", addr, ServerData.Type.OTHER), false, null);
            }
            if (mc.player == null || mc.gameMode == null || who == null || index == values().length) return;
            var step = values()[index];
            if (!step.ready("start")) return;
            check(++age < 500, "Client timeout " + step);
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE
                    && mc.getLanguageManager().getSelected().equals("zh_cn"), "Not a hidden Chinese client");
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            if (mc.getDebugOverlay().showDebugScreen()) mc.getDebugOverlay().toggleOverlay();
            if (!issued) {
                if (step == JOIN || step == RETURN) {
                    if (mc.screen != null) return;
                } else if (!(mc.screen instanceof ResonanceScreen)) {
                    return;
                }
                issuedAt = System.nanoTime();
                perform(mc, step);
                issued = true;
                step.mark("input-" + who);
                return;
            }
            if (settle == 0) {
                ++awaiting;
                boolean calendarOrSwap = switch (step) {
                    case OWNER, REWIND, THAW, TOMORROW, ORIGINAL, SECOND, RECOVER -> true;
                    default -> false;
                };
                if (!step.ready("server") || !step.received(mc.player)
                        || calendarOrSwap && ((ResonanceMenu) mc.player.containerMenu).advice().flags() == priorFlags) {
                    if (awaiting == 14 || awaiting % 60 == 0) {
                        System.out.println("BOND_WAIT step=" + step + " who=" + who + " wait=" + awaiting
                                + " server=" + step.ready("server") + " " + state(mc.player));
                    }
                    check(awaiting < 240, "No synchronized menu at " + step + " " + state(mc.player));
                    return;
                }
            }
            if (++settle < 14) return;
            if (settle == 14) {
                System.out.println("BOND_SYNC step=" + step + " who=" + who + " wait=" + awaiting
                        + " settle=" + settle + " millis=" + (System.nanoTime() - issuedAt) / 1_000_000L);
                step.inspect(mc.player);
                priorFlags = step.menu() ? ((ResonanceMenu) mc.player.containerMenu).advice().flags() : 0;
                if (PrivacyHover.needsPhoto(step)) hover.begin(mc, step, who);
            }
            if (PrivacyHover.needsPhoto(step) && !hover.finish(mc)) return;
            step.mark(who);
            index++;
            issued = false;
            awaiting = settle = age = 0;
        } catch (Throwable failure) {
            done = true;
            System.out.println("PAIR_FAIL side=" + who + " index=" + index + " " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }

    private void perform(Minecraft mc, PrivacyStep step) {
        if (step == JOIN || step == RETURN) return;
        var menu = ((ResonanceScreen) mc.screen).getMenu();
        check(menu.getCarried().isEmpty(), "Dirty cursor");
        if (step == OPEN) firstId = menu.containerId;
        if (step == REOPEN) check(menu.containerId != firstId, "Reused container identity");
        if (step == CLOSE || step == LAST_CLOSE) {
            check(menu.getSlot(0).hasItem(), "Expected original to be returned by escrow");
            mc.player.closeContainer();
        } else if (step == CLEAR) {
            click(mc, menu, 0);
            click(mc, menu, slot(menu, Items.AIR));
        } else if (step == REJECT) {
            int source = slot(menu, Items.STICK);
            check(!menu.getSlot(0).mayPlace(menu.getSlot(source).getItem()), "Accepted non-blade");
            click(mc, menu, source);
            click(mc, menu, 0);
            check(!menu.getSlot(0).hasItem() && menu.getCarried().is(Items.STICK), "Invalid input entered");
            click(mc, menu, source);
        } else if (step == OWNER || step == SECOND || step == DANGLING || step == BLANK
                || step == RESTORE || step == BORROW || step == RECOVER) {
            int source = slot(menu, step.inserted());
            click(mc, menu, source);
            click(mc, menu, 0);
            if (!menu.getCarried().isEmpty()) click(mc, menu, source);
        }
    }

    private static int slot(ResonanceMenu menu, Item item) {
        for (int i = 27; i < menu.slots.size(); i++) {
            var slot = menu.getSlot(i);
            if (item == Items.AIR ? !slot.hasItem() : slot.getItem().is(item)) return i;
        }
        throw new IllegalStateException("No source slot for " + item);
    }

    private static void click(Minecraft mc, ResonanceMenu menu, int slot) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.PICKUP, mc.player);
    }
}
