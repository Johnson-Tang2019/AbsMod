package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;

import static test.local.absfield.PondParty.*;
import static test.local.absfield.ServingStep.*;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;

/** Use the bound keys and the rendered crosshair. Never send a synthetic use packet. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class SupperPartyClient {
    private String name;
    private boolean alpha, closed, loggedOut, back, aimed;
    private int title, index, age, active, stable, retry, casts, reels, after;
    private PondDelay inbound;

    public SupperPartyClient() {
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void connect(Minecraft mc) {
        var address = "127.0.0.1:" + Integer.getInteger("absfield.port");
        ConnectScreen.startConnecting(
                new TitleScreen(),
                mc,
                ServerAddress.parseString(address),
                new ServerData("Local bank", address, ServerData.Type.OTHER),
                false,
                null);
    }

    private void tick(ClientTickEvent.Post event) {
        if (closed) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.screen instanceof DisconnectedScreen) {
                if (alpha
                        && loggedOut
                        && !back
                        && ServingStep.values()[index] == ServingStep.REJOIN) {
                    if (++retry == 25) {
                        inbound = null;
                        back = true;
                        System.out.println(
                                "NET_RECONNECT player="
                                        + name
                                        + " wall="
                                        + System.currentTimeMillis());
                        connect(mc);
                    }
                    return;
                }
                check(index == ServingStep.values().length, "Early disconnect");
                closed = true;
                System.out.println("NET_EXIT player=" + name);
                mc.stop();
                return;
            }
            if (mc.screen instanceof TitleScreen && ++title == 25) {
                name = mc.getUser().getName();
                check(A.equals(name) || B.equals(name), "Unexpected name");
                alpha = A.equals(name);
                validateSupper(name);
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                connect(mc);
            }
            if (mc.player == null
                    || mc.level == null
                    || mc.gameMode == null
                    || mc.getConnection() == null
                    || index == ServingStep.values().length
                    || mc.screen != null) return;
            long window = mc.getWindow().getWindow();
            check(
                    glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                            && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE
                            && name.equals(mc.getUser().getName())
                            && mc.getLanguageManager().getSelected().equals("zh_cn"),
                    "Wrong client context");
            if (inbound == null)
                inbound = PondDelay.install(mc.getConnection().getConnection(), name);
            var step = ServingStep.values()[index];
            if (!step.ready("start")) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            check(++age < (step.fish() ? 4400 : 1200), "Client timeout");
            if (step == ServingStep.REJOIN && alpha && !back) {
                if (!loggedOut) {
                    inbound.report(Step.REJOIN);
                    step.mark(name + "-logout");
                    loggedOut = true;
                }
                return;
            }
            if (play(mc, step)) {
                if (step == ServingStep.END) inbound.report(Step.END);
                System.out.println(
                        "NET_CLIENT player="
                                + name
                                + " step="
                                + step
                                + " ticks="
                                + age
                                + " bag="
                                + bag(mc.player)
                                + " slot="
                                + mc.player.getInventory().selected
                                + " wall="
                                + System.currentTimeMillis());
                step.mark(name);
                age = active = stable = 0;
                casts = reels = after = 0;
                aimed = false;
                index++;
            }
        } catch (Throwable error) {
            closed = true;
            System.out.println(
                    "PAIR_FAIL name="
                            + name
                            + " index="
                            + index
                            + " age="
                            + age
                            + " screen="
                            + mc.screen
                            + " "
                            + error);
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

    /** Include liquids and a margin beyond normal reach when checking the dining direction. */
    private boolean clearView(Minecraft mc) {
        var p = mc.player;
        if (mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.MISS) return false;
        double reach = Math.max(5, Math.max(p.blockInteractionRange(), p.entityInteractionRange()));
        if (p.pick(reach, 1, true).getType() != HitResult.Type.MISS) return false;
        var eye = p.getEyePosition();
        var end = eye.add(p.getLookAngle().scale(reach));
        return mc.level
                .getEntities(
                        p,
                        new AABB(eye, end).inflate(1),
                        e ->
                                (e instanceof Player || e instanceof Cat)
                                        && e.getBoundingBox()
                                                .inflate(.25)
                                                .clip(eye, end)
                                                .isPresent())
                .isEmpty();
    }

    private boolean play(Minecraft mc, ServingStep step) throws IOException {
        var p = mc.player;
        if (!step.act(alpha)) {
            if (age < 12 || !p.onGround()) return false;
            aim(mc, Vec3.atCenterOf(HEATER).add(0, .75, 0));
            if (age < 18 || !step.ready("finish")) return false;
            photo(mc, step + "-watch");
            return true;
        }
        if (!aimed) {
            if (age < 12 || !p.onGround()) return false;
            int slot = step.slot();
            if (p.getInventory().selected != slot) {
                KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
                return false;
            }
            mc.options.keyShift.setDown(step.bowl());
            if (p.isShiftKeyDown() != step.bowl()) return false;
            if (step.fish()) {
                if (!p.getMainHandItem().is(Items.FISHING_ROD) || !p.getOffhandItem().is(lamp()))
                    return false;
                p.setYRot(alpha ? 0 : 180);
                p.setXRot(44);
            } else if (step.dine()) {
                var hand = p.getMainHandItem();
                if (!p.getOffhandItem().is(lamp())
                        || hand.getCount() != 1
                        || !(step.drink()
                                ? hand.is(tea())
                                : hand.is(Items.COOKED_COD) || hand.is(Items.COOKED_SALMON)))
                    return false;
                // Let the camera see the opposite diner without pointing at that diner.
                p.setYRot(alpha ? 25 : 205);
                p.setXRot(10);
                if (!clearView(mc) || p.isShiftKeyDown()) return false;
            } else {
                if (!p.getMainHandItem().is(Items.BOWL)
                        || !edible(p.getOffhandItem().getItem())
                        || p.getOffhandItem().getCount() != 1) return false;
                aim(mc, Vec3.atBottomCenterOf(HEATER).add(0, 1, 0));
                if (!(mc.hitResult instanceof BlockHitResult hit)
                        || hit.getType() != HitResult.Type.BLOCK
                        || !hit.getBlockPos().equals(HEATER)
                        || hit.getDirection() != Direction.UP) return false;
            }
            if (++stable < 6) return false;
            photo(mc, step + "-ready");
            step.mark(name + "-aim");
            aimed = true;
        }
        if (!step.ready("use")) return false;
        if (step.fish()) {
            if (step.ready("cast-" + (casts + 1)) && casts == reels) {
                check(p.fishing == null, "Previous hook remains");
                ++casts;
                KeyMapping.click(mc.options.keyUse.getKey());
                System.out.println(
                        "SUPPER_CAST step=" + step + " player=" + name + " number=" + casts);
            } else if (casts > reels && step.ready("bite-" + casts)) {
                check(p.fishing != null, "Bite without bobber");
                ++reels;
                KeyMapping.click(mc.options.keyUse.getKey());
                System.out.println(
                        "SUPPER_REEL step=" + step + " player=" + name + " number=" + reels);
            }
        } else if (step.dine()) {
            check(clearView(mc), "Unexpected dining target");
            if (++active == 1) {
                System.out.println(
                        "SUPPER_HOLD step="
                                + step
                                + " player="
                                + name
                                + " item="
                                + p.getMainHandItem().getItem());
                mc.options.keyUse.setDown(true);
            }
            if (active == 17) {
                check(p.isUsingItem(), "Missing use animation");
                photo(mc, step + "-using");
            }
            if ((step.drink()
                            ? p.getMainHandItem().is(Items.GLASS_BOTTLE)
                            : p.getMainHandItem().isEmpty())
                    || step.ready("finish")) mc.options.keyUse.setDown(false);
        } else if (++active == 1) {
            check(
                    mc.hitResult instanceof BlockHitResult hit
                            && hit.getBlockPos().equals(HEATER)
                            && hit.getDirection() == Direction.UP
                            && p.isShiftKeyDown(),
                    "Lost aim");
            KeyMapping.click(mc.options.keyUse.getKey());
            System.out.println(
                    "SUPPER_PRESS step="
                            + step
                            + " player="
                            + name
                            + " wall="
                            + System.currentTimeMillis());
        }
        if (!step.ready("finish")) return false;
        if (++after < 8) return false;
        mc.options.keyShift.setDown(false);
        photo(mc, step + "-after");
        return true;
    }
}
