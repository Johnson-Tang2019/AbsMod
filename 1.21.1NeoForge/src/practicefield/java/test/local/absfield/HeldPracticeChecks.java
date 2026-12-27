package test.local.absfield;

import static test.local.absfield.PracticeChecks.*;

import com.abyssredemption.absmod.item.MeowBladeItem;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.InputEvent;

/** Observe real key callbacks after the close packet. Never call the mining or server APIs to make a pass. */
final class HeldPracticeChecks {
    private enum Phase { OPEN, ENTER, COVER, LEAVE, OTHER, RESET, RESTORE, RELEASE, FRESH, DONE }
    private static final BlockPos OTHER = TARGET.offset(0, -1, 2);
    private Phase phase = Phase.OPEN;
    private boolean swap, open;
    private int ticks, blocked, escaped, adjacent, fresh;

    void mode(boolean enabled) { open = enabled; }

    void observe(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || !(Minecraft.getInstance().hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) return;
        if (phase == Phase.LEAVE && !open && hit.getBlockPos().equals(TARGET)) {
            if (event.isCanceled() && !event.shouldSwingHand()) ++blocked;
            else ++escaped;
        }
        if (phase == Phase.OTHER && hit.getBlockPos().equals(OTHER) && !event.isCanceled()) ++adjacent;
        if (phase == Phase.FRESH && hit.getBlockPos().equals(TARGET) && !event.isCanceled()) ++fresh;
    }

    private void next(Phase next) {
        ticks = 0;
        phase = next;
        System.out.println("PRACTICE_HOLD_PHASE " + phase + " swap=" + swap);
    }

    private static void aim(Minecraft mc, BlockPos pos) {
        var eye = mc.player.getEyePosition();
        double dx = pos.getX() + .5 - eye.x, dz = pos.getZ() + .5 - eye.z;
        double height = pos.getY() + (pos.equals(TARGET) ? .5 : .99);
        mc.player.setYRot((float)Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float)Math.toDegrees(Math.atan2(eye.y - height, Math.hypot(dx, dz))));
    }

    private static void press(KeyMapping key) {
        key.setDown(true);
        KeyMapping.click(key.getKey());
    }

    private static void photo(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    boolean tick(Minecraft mc, State state) {
        check(mc.mouseHandler.isMouseGrabbed(), "held exit needs in-game mouse capture for vanilla mining");
        check(++ticks < 45, "held exit timeout " + phase);
        var keys = mc.options;
        keys.keyUse.setDown(false);
        boolean target = mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(TARGET);
        boolean mining = mc.gameMode.isDestroying();
        switch (phase) {
            case OPEN -> {
                check(state.idle() && !open && !mining && !keys.keyAttack.isDown() && target, "replay start");
                press(keys.keyUse);
                next(Phase.ENTER);
            }
            case ENTER -> {
                if (ticks < 8 || !open || state.idle()) return false;
                check(state.lesson().equals("draw") && state.cuts() == 0 && target, "replay refused");
                press(keys.keyAttack);
                next(Phase.COVER);
            }
            case COVER -> {
                check(open && target && keys.keyAttack.isDown() && !mining && state.cuts() == 0, "mining in practice");
                if (ticks < 6) return false;
                blocked = escaped = 0;
                if (swap) KeyMapping.click(keys.keySwapOffhand.getKey());
                else press(keys.keyUse);
                next(Phase.LEAVE);
            }
            case LEAVE -> {
                check(target && keys.keyAttack.isDown() && !mining && escaped == 0, "held attack dug the target");
                if (open || !state.idle() || blocked < 8) return false;
                check(mc.player.getMainHandItem().isEmpty() == swap
                        && (mc.player.getOffhandItem().getItem() instanceof MeowBladeItem) == swap, "swap not applied");
                String name = swap ? "offhand" : "right";
                System.out.println("PRACTICE_PROTECTED " + name + " canceled=" + blocked + " escaped=" + escaped);
                photo(mc, "protected-" + name);
                if (swap) {
                    KeyMapping.click(keys.keySwapOffhand.getKey());
                    next(Phase.RESTORE);
                } else {
                    aim(mc, OTHER);
                    next(Phase.OTHER);
                }
            }
            case OTHER -> {
                check(state.idle() && !open && keys.keyAttack.isDown(), "released before neighbouring block");
                if (!mining || adjacent == 0) return false;
                keys.keyAttack.setDown(false);
                photo(mc, "mine-neighbour");
                next(Phase.RESET);
            }
            case RESET -> {
                if (ticks == 2) aim(mc, TARGET);
                if (ticks < 9) return false;
                check(!mining && target, "plank mining did not stop");
                swap = true;
                next(Phase.OPEN);
            }
            case RESTORE -> {
                check(state.idle() && !open && target && keys.keyAttack.isDown() && !mining, "return dug the target");
                if (ticks < 7 || !mc.player.getOffhandItem().isEmpty()) return false;
                check(mc.player.getMainHandItem().getItem() instanceof MeowBladeItem, "missing returned blade");
                keys.keyAttack.setDown(false);
                next(Phase.RELEASE);
            }
            case RELEASE -> {
                if (ticks < 5) return false;
                check(target && !mining && !keys.keyAttack.isDown(), "old press remained held");
                press(keys.keyAttack);
                next(Phase.FRESH);
            }
            case FRESH -> {
                check(state.idle() && !open && target && keys.keyAttack.isDown(), "new press on target");
                if (!mining || fresh == 0) return false;
                keys.keyAttack.setDown(false);
                photo(mc, "mine-fresh");
                next(Phase.DONE);
            }
            case DONE -> {
                if (ticks < 10) return false;
                check(!mining && !keys.keyAttack.isDown() && state.idle() && !open, "fresh mining did not stop");
                System.out.println("PRACTICE_UNBLOCKED adjacent=" + adjacent + " fresh=" + fresh);
                return true;
            }
        }
        return false;
    }
}
