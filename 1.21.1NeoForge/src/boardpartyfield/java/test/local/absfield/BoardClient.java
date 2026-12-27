package test.local.absfield;

import com.abyssredemption.absmod.client.CommissionScreen;
import com.abyssredemption.absmod.commission.Commission.Route;
import com.abyssredemption.absmod.commission.CommissionLedger.Result;
import com.abyssredemption.absmod.commission.CommissionMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import static test.local.absfield.BoardTrial.*;

@Mod(value = "absfield", dist = Dist.CLIENT)
public final class BoardClient {
    private String name;
    private boolean alpha, done;
    private int title, position, age;

    public BoardClient() {
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.screen instanceof DisconnectedScreen) {
                check(position == STEPS.size(), "unexpected disconnect");
                done = true;
                System.out.println("BOARD_EXIT " + RUN + " " + name);
                mc.stop();
                return;
            }
            if (mc.screen instanceof TitleScreen && ++title == 25) {
                name = mc.getUser().getName();
                check(ALPHA.equals(name) || BETA.equals(name), "unexpected player");
                validate(name);
                alpha = ALPHA.equals(name);
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                var address = "127.0.0.1:" + Integer.getInteger("absfield.port");
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("Board test", address, ServerData.Type.OTHER), false, null);
            }
            if (mc.player == null || mc.level == null || mc.gameMode == null || position == STEPS.size()) return;
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            Step stage = STEPS.get(position);
            if (!ready("server", stage)) return;
            check(name.equals(mc.player.getScoreboardName()), "wrong login");
            if (play(mc, stage, ++age)) {
                mark(name, stage);
                System.out.println("BOARD_CLIENT " + RUN + " " + name + " " + stage);
                position++;
                age = 0;
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("BOARD_FAIL client=" + name + " step=" + position + " age=" + age
                    + " screen=" + mc.screen + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }

    private static CommissionMenu board(Minecraft mc) {
        return ((CommissionScreen) mc.screen).getMenu();
    }

    private static void click(Minecraft mc, int x, int y) {
        var s = (CommissionScreen) mc.screen;
        check(s.mouseClicked(s.getGuiLeft() + x, s.getGuiTop() + y, 0), "missed button " + x + "/" + y);
    }

    private static boolean confirm(Minecraft mc) {
        var s = (CommissionScreen) mc.screen;
        for (var child : s.children()) {
            if (child instanceof Button button && button.getX() == s.getGuiLeft() + 186
                    && button.getY() == s.getGuiTop() + 189) return button.active && button.visible;
        }
        throw new AssertionError("missing confirmation");
    }

    private static void shot(Minecraft mc, String title) {
        Screenshot.grab(mc.gameDirectory, RUN + "-" + title + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static void request(Minecraft mc, int code) {
        mc.gameMode.handleInventoryButtonClick(board(mc).containerId, code);
    }

    private boolean play(Minecraft mc, Step stage, int t) {
        var me = mc.player;
        if (stage.cast()) {
            if (alpha == (stage != Step.B1)) {
                me.setYRot(0);
                me.setXRot(8);
                if (t == 5) {
                    check(mc.screen == null && me.getOffhandItem().is(item("blossom_staff", 1).getItem()),
                            "staff not ready");
                    check(mc.gameMode.useItem(me, InteractionHand.OFF_HAND).consumesAction(), "spell use rejected");
                }
            }
            return t >= 11;
        }
        switch (stage) {
            case OPEN, RETURN -> {
                if (t == 6) {
                    check(mc.screen == null && ItemStack.matches(me.getOffhandItem(), paper(alpha)), "wrong paper");
                    mc.gameMode.useItem(me, InteractionHand.MAIN_HAND);
                }
                if (t < 15 || !(mc.screen instanceof CommissionScreen)) return false;
                var menu = board(mc);
                if (REOPEN) journal(menu, alpha);
                else if (stage == Step.OPEN) {
                    check(stamps(menu) == 1 && menu.check(Route.KITCHEN) == Result.READY
                            && menu.available(menu.offer(Route.KITCHEN).supplies().getFirst()) == (alpha ? 6 : 4),
                            "wrong inventory");
                } else {
                    check(stamps(menu) == (alpha ? 7 : 3) && menu.progress() == (alpha ? 4 : 1), "hunt leaked");
                    click(mc, 245, 35);
                    click(mc, 68, 165);
                    check(confirm(mc) == alpha, "hunt confirmation state");
                }
            }
            case PREVIEW -> {
                if (t == 1) {
                    click(mc, alpha ? 68 : 220, 160);
                    check(confirm(mc), "preview blocked");
                    click(mc, 241, 12);
                }
                if (t == 7) {
                    check(mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0) && !confirm(mc), "preview persisted after reading");
                    click(mc, alpha ? 68 : 220, 160);
                }
                if (t < 14) return false;
                shot(mc, "choice");
            }
            case KITCHEN -> {
                check(confirm(mc), "selection lost");
                click(mc, 231, 199);
                // Repeat both choices over the real connection before waiting for the first receipt.
                request(mc, 0);
                request(mc, 1);
            }
            case WORKSHOP -> {
                if (t == 1) {
                    check(board(mc).completed(Route.KITCHEN) == 1 && board(mc).receipt() == (alpha ? 0 : 1),
                            "kitchen selection reverted");
                    click(mc, 144, 38);
                    click(mc, 68, 160);
                }
                if (t < 8) return false;
                shot(mc, "workshop");
                check(confirm(mc) == alpha, "pooled charcoal");
                if (alpha) click(mc, 231, 199);
                else request(mc, 16);
            }
            case CLOSE, LEAVE -> {
                if (t == 1) mc.screen.onClose();
                return t >= 4 && mc.screen == null;
            }
            case HUNT -> {
                shot(mc, "hunt");
                if (alpha) click(mc, 230, 199);
                else request(mc, 32);
            }
            case JOURNEY -> {
                if (t == 1) click(mc, 241, 12);
                if (t < 10) return false;
                var menu = board(mc);
                journal(menu, alpha);
                System.out.println("BOARD_STAMPS " + RUN + " " + name + " mask=" + stamps(menu)
                        + " points=" + menu.progress() + " paper=" + me.getOffhandItem().getCount()
                        + " kitchenSeconds=" + menu.seconds(Route.KITCHEN));
                shot(mc, "stamps");
            }
            case DETAIL -> {
                if (t == 1) click(mc, 120, 131);
                if (t < 10) return false;
                shot(mc, "detail");
                click(mc, 236, 201);
            }
            case REPLAY -> {
                check(board(mc).receipt() == -1, "old receipt restored");
                request(mc, alpha ? 0 : 1);
                request(mc, 16);
                request(mc, 32);
            }
            case EARLY -> {
                var menu = board(mc);
                check(menu.check(Route.KITCHEN) == Result.WAIT && menu.seconds(Route.KITCHEN) > 0,
                        "timer reset");
                shot(mc, "remaining");
                request(mc, menu.action(Route.KITCHEN, !alpha));
            }
            case TABLE_READY -> {
                if (t < 15) return false;
                check(alpha ? me.getMainHandItem().is(item("bond_bell", 1).getItem()) : me.getMainHandItem().isEmpty(),
                        "table setup not synced");
                shot(mc, "table");
            }
            case TAKE -> {
                if (!alpha) mc.gameMode.useItemOn(me, InteractionHand.MAIN_HAND, cup(0));
            }
            case SIP -> {
                if (t < 20) return false;
                shot(mc, "sip");
            }
            case FINISH -> { }
            default -> throw new AssertionError(stage);
        }
        return true;
    }
}
