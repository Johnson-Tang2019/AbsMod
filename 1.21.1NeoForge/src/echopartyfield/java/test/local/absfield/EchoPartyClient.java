package test.local.absfield;

import static test.local.absfield.EchoPartyTrial.*;
import static org.lwjgl.glfw.GLFW.*;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.client.CatJournalScreen;
import java.io.IOException;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Drive a hidden real client. Render both players' confirmation pages and exercise vanilla button handling. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class EchoPartyClient {
    private String name;
    private boolean alpha, closed, aimed, seen, used, photo;
    private int title, index, age, time, menu, cast;

    public EchoPartyClient() {
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        if (closed) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.screen instanceof DisconnectedScreen) {
                check(index == STEPS.size(), "Early disconnect");
                closed = true;
                System.out.println("PAIR_EXIT player=" + name);
                mc.stop();
                return;
            }
            if (mc.screen instanceof TitleScreen && ++title == 25) {
                name = mc.getUser().getName();
                check(ALPHA.equals(name) || BETA.equals(name), "Unexpected login");
                alpha = ALPHA.equals(name);
                validate(name);
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                var address = "127.0.0.1:" + Integer.getInteger("absfield.port");
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("Private test", address, ServerData.Type.OTHER), false, null);
            }
            if (mc.player == null || mc.level == null || mc.gameMode == null || index == STEPS.size()) return;
            var w = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(w, GLFW_VISIBLE) == GLFW_FALSE && glfwGetWindowAttrib(w, GLFW_FOCUSED) == GLFW_FALSE
                    && mc.getUser().getName().equals(name) && mc.getLanguageManager().getSelected().equals("zh_cn"),
                    "Wrong client configuration");
            var step = STEPS.get(index);
            if (!ready(step, "start")) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (mc.screen != null && !(mc.screen instanceof CatJournalScreen)) return;
            check(++age < (step == Step.RIPE ? 3000 : 2300), "Client timeout");
            if (age == 1 && MODE.equals("relay")) mc.gui.getChat().clearMessages(false);
            if (step.fight() ? fight(mc, step) : step.garden() ? garden(mc, step)
                    : step.harvest() ? harvest(mc, step) : trade(mc, step)) {
                mark(step, name);
                System.out.println("PAIR_CLIENT player=" + name + " step=" + step + " ticks=" + age);
                age = time = cast = 0;
                aimed = seen = used = photo = false;
                index++;
            }
        } catch (Throwable error) {
            closed = true;
            System.out.println("PAIR_FAIL name=" + name + " index=" + index + " age=" + age + " screen=" + mc.screen + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }

    private void capture(Minecraft mc, String id) {
        Screenshot.grab(mc.gameDirectory, id + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void aim(Minecraft mc, Vec3 target) {
        var d = target.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    private boolean select(Minecraft mc, int slot) {
        if (mc.player.getInventory().selected == slot) return true;
        KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
        return false;
    }

    private boolean fight(Minecraft mc, Step step) {
        var player = mc.player;
        var keys = mc.options;
        if (!alpha && (step != Step.ASSIST || ready(step, "withdrawn"))) return mc.level.dimension() == Level.OVERWORLD;
        if (mc.level.dimension() != Level.NETHER || age < 10) return false;
        if (alpha && !used) {
            if (!select(mc, 0) || !player.onGround() || !player.getOffhandItem().is(step.kind().offering())) return false;
            keys.keyShift.setDown(true);
            aim(mc, CENTER.add(0, -.01, 0));
            if (++time >= 12 && player.isShiftKeyDown() && mc.hitResult instanceof BlockHitResult hit
                    && hit.getBlockPos().equals(ALTAR) && hit.getDirection() == Direction.UP) {
                KeyMapping.click(keys.keyUse.getKey());
                used = true;
                time = 0;
            }
            return false;
        }
        var candidates = mc.level.getEntitiesOfClass(GuardianEncounter.class, new AABB(ALTAR).inflate(40),
                boss -> boss.kind() == step.kind() && boss.isAlive());
        if (candidates.isEmpty()) {
            if (!seen) return false;
            keys.keyUp.setDown(false);
            keys.keyDown.setDown(false);
            keys.keyLeft.setDown(false);
            keys.keyRight.setDown(false);
            if (++time == 9) capture(mc, step + "-win");
            return time >= 16;
        }
        keys.keyShift.setDown(false);
        if (!select(mc, 1)) return false;
        seen = true;
        var boss = candidates.getFirst();
        aim(mc, boss.getBoundingBox().getCenter());
        if (!photo && (!alpha || boss.stance() == Stance.ASCEND && boss.stanceTicks() >= 5)) {
            capture(mc, step + "-fight");
            photo = true;
        }
        if (alpha) {
            walk(mc, boss);
            if (step == Step.ASSIST && !ready(step, "withdrawn")) return false;
        }
        var held = player.getMainHandItem();
        if (held.is(item("blossom_staff_stage_9")) && age - cast >= 6 && boss.stance() != Stance.ASCEND
                && boss.stance() != Stance.CHARGE && player.hasLineOfSight(boss) && player.distanceTo(boss) < 18
                && !player.getCooldowns().isOnCooldown(held.getItem())) {
            mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            cast = age;
        }
        return false;
    }

    private static void walk(Minecraft mc, GuardianEncounter boss) {
        var feet = mc.player.position();
        var forward = boss.position().subtract(feet).multiply(1, 0, 1).normalize();
        var left = new Vec3(forward.z, 0, -forward.x);
        double best = Double.NEGATIVE_INFINITY;
        int move = 0, strafe = 0;
        for (int a = -1; a <= 1; ++a) for (int b = -1; b <= 1; ++b) {
            var step = forward.scale(a).add(left.scale(b)).normalize();
            var next = feet.add(step.scale(boss.warnings().isEmpty() ? .8 : 3.5));
            double score = -Math.abs(next.subtract(boss.position()).horizontalDistance() - 6.75)
                    - Math.max(0, next.subtract(CENTER).horizontalDistance() - 12) * 4;
            for (var warning : boss.warnings()) {
                if (warning.contains(next)) score -= 30;
                if (warning.contains(next.add(step.scale(-.5)))) score -= 5;
                if (warning.contains(feet.add(step.scale(1.6)))) score -= 1.5;
            }
            if (score > best) {
                best = score;
                move = a;
                strafe = b;
            }
        }
        mc.options.keyUp.setDown(move > 0);
        mc.options.keyDown.setDown(move < 0);
        mc.options.keyLeft.setDown(strafe > 0);
        mc.options.keyRight.setDown(strafe < 0);
    }

    private boolean harvest(Minecraft mc, Step step) throws IOException {
        if (age < 10 || !mc.player.onGround()) return false;
        aim(mc, Vec3.atBottomCenterOf(TRAY).add(0, .28, 0));
        if (!aimed) {
            var state = mc.level.getBlockState(TRAY);
            if (!state.is(block("spring_crystal_tray")) || state.getValue(BlockStateProperties.AGE_3) != 3
                    || !(mc.hitResult instanceof BlockHitResult hit) || !hit.getBlockPos().equals(TRAY)) return false;
            capture(mc, step + "-ready");
            mark(step, name + "-aim");
            aimed = true;
        }
        if (!ready(step, "use")) return false;
        check(mc.player.getMainHandItem().isEmpty(), "Crop went to the selected slot");
        if (++time == 1) {
            mc.options.keyUse.setDown(true);
            KeyMapping.click(mc.options.keyUse.getKey());
        }
        if (time == 28) mc.options.keyUse.setDown(false);
        if (time < 35) return false;
        check(mc.level.getBlockState(TRAY).getValue(BlockStateProperties.AGE_3) == 0, "Replanted tray");
        capture(mc, step + "-empty");
        return true;
    }

    private boolean garden(Minecraft mc, Step step) {
        var player = mc.player;
        var state = mc.level.getBlockState(TRAY);
        if (!state.is(block("spring_crystal_tray")) || age < 6 || !player.onGround()) return false;
        int stage = state.getValue(BlockStateProperties.AGE_3);
        if (step.tender().equals(name) && !used) {
            if (!select(mc, step.brush() ? 5 : 6) || player.getMainHandItem().isEmpty()) return false;
            var side = step.brush() ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.UP;
            var goal = Vec3.atBottomCenterOf(TRAY).add(.375 * side.getStepX(), .3125, .375 * side.getStepZ());
            aim(mc, goal);
            if (++time >= 7 && mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(TRAY)
                    && hit.getDirection() == Direction.UP && hit.getLocation().distanceTo(goal) < .022) {
                KeyMapping.click(mc.options.keyUse.getKey());
                System.out.println("PAIR_PRESS step=" + step + " side=" + side + " slot=" + player.getInventory().selected);
                used = true;
                time = 0;
            }
            return false;
        }
        if (!select(mc, 7)) return false;
        aim(mc, Vec3.atBottomCenterOf(TRAY).add(0, .3125, 0));
        if (step == Step.RIPE && stage == 2 && !photo && ++time >= 15) {
            capture(mc, "BUD");
            photo = true;
            time = 0;
        }
        int notes = step.brush() ? step.ordinal() - Step.FIRST.ordinal() + 1 : 0;
        if (stage != (step == Step.SOW ? 1 : 3) || EchoPartyGarden.tinted(state) != (step == Step.TINT || step.brush())
                || EchoPartyGarden.notes(state) != notes) return false;
        check(step != Step.RIPE || photo, "Missed crystal bud");
        if (++time < 9) return false;
        capture(mc, step.name());
        return true;
    }

    private static Button control(CatJournalScreen screen) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList().get(4);
    }

    private static void click(CatJournalScreen screen) {
        var button = control(screen);
        int x = button.getX() + 30, y = button.getY() + 8;
        check(button.active && screen.mouseClicked(x, y, 0), "Rejected active button");
        screen.mouseReleased(x, y, 0);
    }

    private boolean trade(Minecraft mc, Step step) {
        if (step == Step.END) return mc.screen == null;
        var player = mc.player;
        if (step == Step.PREVIEW) {
            if (!used) {
                if (age < 16 || !select(mc, 8) || !player.getMainHandItem().is(item("field_guide"))
                        || !player.getOffhandItem().is(item("rose_gold_ingot"))) return false;
                player.setXRot(-72);
                if (++time < 5) return false;
                check(mc.gameMode.useItem(player, InteractionHand.MAIN_HAND).consumesAction(), "Guide not opened");
                used = true;
                time = 0;
                return false;
            }
            if (!(mc.screen instanceof CatJournalScreen page) || ++time < 8) return false;
            if (!seen) {
                menu = page.getMenu().containerId;
                String summary = page.getTitle().getSiblings().get(1).getString();
                check(summary.equals(Component.translatable("nether_echo.absmod.summary", alpha ? 3 : 0, 0).getString()),
                        "Wrong personal summary " + summary);
                capture(mc, "overview");
                click(page);
                seen = true;
                time = 0;
                return false;
            }
            if (page.getMenu().containerId == menu) return false;
            menu = page.getMenu().containerId;
            var button = control(page);
            check(button.active == alpha && button.getMessage().getString().equals(
                    Component.translatable("nether_echo.absmod.confirm").getString()), "Wrong confirmation");
            capture(mc, "preview");
            System.out.println("PAIR_PREVIEW player=" + name + " enabled=" + button.active);
            return true;
        }
        if (step == Step.CONFIRM) {
            var page = (CatJournalScreen) mc.screen;
            check(menu == page.getMenu().containerId && control(page).active == alpha, "Changed menu");
            if (alpha) click(page);
            else mc.gameMode.handleInventoryButtonClick(menu, 9);
            mc.gameMode.handleInventoryButtonClick(menu, 9);
            System.out.println("PAIR_SUBMIT player=" + name + " menu=" + menu + " requests=2");
            return true;
        }
        if (age < 12) return false;
        if (age == 12) {
            check(alpha ? mc.screen == null : mc.screen instanceof CatJournalScreen, "Wrong receipt");
            capture(mc, "receipt");
            if (!alpha) mc.screen.onClose();
        }
        return age >= 18 && mc.screen == null;
    }
}
