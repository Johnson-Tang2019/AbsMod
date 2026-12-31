package test.local.absfield;

import static test.local.absfield.TrayParty.*;
import static org.lwjgl.glfw.GLFW.*;

import com.abyssredemption.absmod.client.SpringTrayHud;
import com.abyssredemption.absmod.garden.SpringCrystalTray;
import java.io.IOException;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Use the bound keys and the rendered crosshair. Never send a synthetic use packet. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class TrayPartyClient {
    private String name;
    private boolean alpha, closed, loggedOut, back, aimed, centered, bud;
    private int title, index, age, active, stable, retry, budTicks;
    private Direction side;
    private TrayDelay inbound;

    public TrayPartyClient() {
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void connect(Minecraft mc) {
        var address = "127.0.0.1:" + Integer.getInteger("absfield.port");
        ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                new ServerData("Local bank", address, ServerData.Type.OTHER), false, null);
    }

    private void tick(ClientTickEvent.Post event) {
        if (closed) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.screen instanceof DisconnectedScreen) {
                if (!alpha && loggedOut && !back && Step.values()[index] == Step.REJOIN) {
                    if (++retry == 25) {
                        inbound = null;
                        back = true;
                        System.out.println("NET_RECONNECT player=" + name + " wall=" + System.currentTimeMillis());
                        connect(mc);
                    }
                    return;
                }
                check(index == Step.values().length, "Early disconnect");
                closed = true;
                System.out.println("NET_EXIT player=" + name);
                mc.stop();
                return;
            }
            if (mc.screen instanceof TitleScreen && ++title == 25) {
                name = mc.getUser().getName();
                check(A.equals(name) || B.equals(name), "Unexpected name");
                alpha = A.equals(name);
                validate(name);
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                connect(mc);
            }
            if (mc.player == null || mc.level == null || mc.gameMode == null || mc.getConnection() == null
                    || index == Step.values().length || mc.screen != null) return;
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE
                    && name.equals(mc.getUser().getName()) && mc.getLanguageManager().getSelected().equals("zh_cn"),
                    "Wrong client context");
            if (inbound == null) inbound = TrayDelay.install(mc.getConnection().getConnection(), name);
            var step = Step.values()[index];
            if (!ready(step, "start")) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            check(++age < (step == Step.GROW ? 2800 : 1150), "Client timeout");
            if (step == Step.REJOIN && !alpha && !back) {
                if (!loggedOut) {
                    inbound.report(step);
                    mark(step, name + "-logout");
                    loggedOut = true;
                }
                return;
            }
            if (play(mc, step)) {
                if (step == Step.END) inbound.report(step);
                System.out.println("NET_CLIENT player=" + name + " step=" + step + " ticks=" + age
                        + " crop=" + crop(mc.level.getBlockState(step.pos())) + " bag=" + bag(mc.player)
                        + " slot=" + mc.player.getInventory().selected + " wall=" + System.currentTimeMillis());
                mark(step, name);
                age = active = stable = 0;
                side = null;
                centered = aimed = false;
                index++;
            }
        } catch (Throwable error) {
            closed = true;
            System.out.println("PAIR_FAIL name=" + name + " index=" + index + " age=" + age + " screen=" + mc.screen + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }

    private void photo(Minecraft mc, String id) {
        Screenshot.grab(mc.gameDirectory, id + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void aim(Minecraft mc, Vec3 target) {
        var d = target.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    private boolean play(Minecraft mc, Step step) throws IOException {
        var p = mc.player;
        var state = mc.level.getBlockState(step.pos());
        var action = step.action(alpha);
        boolean brush = action == Action.BRUSH;
        if (!aimed) {
            if (age < 10 || !p.onGround() || Math.abs(p.getX() - step.x - .5) > .1
                    || (step == Step.LISTEN ? !state.is(Blocks.AMETHYST_CLUSTER)
                    : !(state.getBlock() instanceof SpringCrystalTray))) return false;
            if (p.getInventory().selected != action.slot) {
                KeyMapping.click(mc.options.keyHotbarSlots[action.slot].getKey());
                return false;
            }
            mc.options.keyShift.setDown(action == Action.LISTEN);
            if (p.isShiftKeyDown() != (action == Action.LISTEN) || !action.matches(p)) return false;
            if (side == null) side = brush ? state.getValue(SpringCrystalTray.FACING) : Direction.UP;
            var goal = Vec3.atBottomCenterOf(step.pos()).add(0, step == Step.LISTEN ? .4 : .3125, 0);
            if (brush && centered) goal = goal.add(.375 * side.getStepX(), 0, .375 * side.getStepZ());
            aim(mc, goal);
            if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                    || !hit.getBlockPos().equals(step.pos()) || step != Step.LISTEN
                    && (hit.getDirection() != Direction.UP || hit.getLocation().distanceTo(goal) > .02)) return false;
            if (++stable < 7) return false;
            if (step == Step.GROW) {
                int age = state.getValue(SpringCrystalTray.AGE);
                if (age == 2 && !bud && ++budTicks >= 10) {
                    photo(mc, "BUD");
                    bud = true;
                }
                if (!ready(step, "ripe") || age != 3) return false;
                check(bud, "Missed first bud");
            }
            if (brush) {
                check(SpringTrayHud.active(mc), "Missing brush overlay");
                if (!centered) {
                    photo(mc, step + "-center");
                    centered = true;
                    stable = 0;
                    return false;
                }
            }
            photo(mc, step + "-ready");
            var delta = hit.getLocation().subtract(step.pos().getCenter());
            System.out.println("NET_AIM step=" + step + " player=" + name + " x=" + step.x
                    + " hit=" + SpringCrystalTray.side(delta.x, delta.z) + " face=" + hit.getDirection()
                    + " slot=" + action.slot + " crop=" + crop(state) + " wall=" + System.currentTimeMillis());
            mark(step, name + "-aim");
            aimed = true;
        }
        if (!ready(step, "use")) return false;
        int elapsed = ++active - step.waitTicks(alpha);
        if (elapsed == 1 && action != Action.IDLE) {
            check(mc.hitResult instanceof BlockHitResult point && point.getBlockPos().equals(step.pos())
                    && action.matches(p), "Lost aim or item");
            if (step.held()) mc.options.keyUse.setDown(true);
            KeyMapping.click(mc.options.keyUse.getKey());
            System.out.println("NET_PRESS step=" + step + " player=" + name + " key=" + action + " wait="
                    + step.waitTicks(alpha) + " held=" + step.held() + " crop=" + crop(state)
                    + " wall=" + System.currentTimeMillis());
        }
        if (step == Step.LISTEN && elapsed >= 4) mc.options.keyShift.setDown(false);
        if (step.held()) {
            check(p.getMainHandItem().isEmpty(), "Crop in selected slot");
            if (elapsed == 28) mc.options.keyUse.setDown(false);
        }
        if (active < (step.held() ? 39 : 22) + Math.abs(step.offset)) return false;
        photo(mc, step + "-after");
        return true;
    }
}
