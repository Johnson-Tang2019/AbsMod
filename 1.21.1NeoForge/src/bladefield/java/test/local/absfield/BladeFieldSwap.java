package test.local.absfield;

import static test.local.absfield.BladeField.*;

import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import java.util.UUID;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Observe two actual attacks. Only the second is followed by a local hotbar switch in flight. */
final class BladeFieldSwap {
    private record Mark(int stage, int rank, UUID history) {}

    // Keep the existing launcher able to compile its regular scenes against pre-mastery builds.
    private static Mark inspect(Scene scene, ItemStack stack) {
        check(stack.getItem() instanceof MeowBladeItem, "not a blade " + stack);
        try {
            var mastery = Class.forName("com.abyssredemption.absmod.growth.WeaponMastery");
            var history = stack.get((DataComponentType<?>) mastery.getField("COMPONENT").get(null));
            int stage = ((MeowBladeItem) stack.getItem()).stage().number();
            if (scene == Scene.FRESH_SWAP) {
                check(stage == 1 && BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().equals(scene.blade)
                        && history == null && !stack.has(BladeSoulComponents.REFERENCE) && stack.getDamageValue() == 0
                        && ItemStack.matches(stack, stack.getItem().getDefaultInstance()), "expected pristine sword");
                return new Mark(stage, 0, null);
            }
            check(history != null, "missing test history");
            var progress = history.getClass().getMethod("progress").invoke(history);
            return new Mark(stage,
                    (int) progress.getClass().getMethod("rank").invoke(progress),
                    (UUID) history.getClass().getMethod("id").invoke(history));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot read blade identity", error);
        }
    }

    static void checkFreshPair(ItemStack weapon, ItemStack other) {
        check(weapon != other && ItemStack.matches(weapon, other), "expected distinct but identical fresh stacks");
        inspect(Scene.FRESH_SWAP, weapon);
    }

    static ItemStack replacement(Scene scene, ItemStack weapon) throws ReflectiveOperationException {
        // Both swords are unbound. HISTORY_SWAP varies only the mastery UUID, not the artwork or rank.
        boolean cross = scene == Scene.STAGE_SWAP;
        var other = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath(
                "absmod", cross ? "meow_blade_stage_9" : scene.blade)).orElseThrow().getDefaultInstance();
        if (scene == Scene.FRESH_SWAP) {
            // Even imprint(0, 0) assigns a UUID. These two stacks must have no history at all.
            checkFreshPair(weapon, other);
        } else {
            var mastery = Class.forName("com.abyssredemption.absmod.growth.WeaponMastery");
            check(Boolean.TRUE.equals(mastery.getMethod("imprint", ItemStack.class, int.class, int.class)
                    .invoke(null, other, cross ? 3 : scene.rank, scene.art)), "replacement imprint");
        }
        var first = inspect(scene, weapon);
        var second = inspect(scene, other);
        if (scene != Scene.FRESH_SWAP) check(first.stage == 1 && first.rank == 1 && second.stage == (cross ? 9 : 1)
                && second.rank == (cross ? 3 : 1) && !first.history.equals(second.history), "bad replacement");
        System.out.println("BLADE_REPLACEMENT " + scene + " fromStage=" + first.stage + " toStage=" + second.stage
                + " fromRank=" + first.rank + " toRank=" + second.rank
                + " fromId=" + first.history + " toId=" + second.history);
        return other;
    }

    private final Scene scene;
    private final boolean viewer;
    private final Mark first;
    private Mark second;
    private int switchTick, received, late, wrongAck, afterFrames, wrongFrames, controlFrames;
    private UUID secondAttack;
    private int freshFrames, releaseTick;

    BladeFieldSwap(Scene scene, boolean viewer, Player owner) {
        this.scene = scene;
        this.viewer = viewer;
        first = inspect(scene, owner.getMainHandItem());
        if (!viewer) {
            check(owner.getInventory().selected == 0, "wrong starting slot");
            second = inspect(scene, owner.getInventory().getItem(1));
            if (scene == Scene.FRESH_SWAP) checkFreshPair(owner.getMainHandItem(), owner.getInventory().getItem(1));
            else check(!first.history.equals(second.history), "duplicate test history");
        }
    }

    void switchSlot(Player player, int tick) {
        check(received == 1 && controlFrames > 0 && first.equals(inspect(scene, player.getMainHandItem())),
                "control missing or second attack already delivered; use a receive delay");
        player.getInventory().selected = 1;
        check(second.equals(inspect(scene, player.getMainHandItem())), "wrong local replacement");
        switchTick = tick;
        System.out.println("BLADE_SWAP_INPUT " + scene + " tick=" + tick + " slot=1 history=" + second.history);
    }

    private boolean swapped(Player owner, Mark mark, int tick) {
        // Identical stacks have no observable equipment delta on the viewer. Do not infer a switch
        // from its local clock or the second attack. Only the production release marks the boundary.
        if (scene == Scene.FRESH_SWAP) {
            check(viewer || owner.getInventory().selected == (switchTick > 0 ? 1 : 0), "fresh hotbar changed");
            return switchTick > 0;
        }
        if (mark.equals(first)) {
            check(switchTick == 0, "unexpected return to original sword");
            return false;
        }
        if (viewer && second == null) {
            second = mark;
            switchTick = tick;
        }
        check(mark.equals(second) && switchTick > 0, "unexpected third sword");
        return true;
    }

    void ack(Player owner, UUID id, int tick, boolean sampled) {
        var mark = inspect(scene, owner.getMainHandItem());
        boolean swapped = swapped(owner, mark, tick);
        ++received;
        if (received == 2) secondAttack = id;
        if (swapped) {
            ++late;
            if (sampled) ++wrongAck;
        }
        System.out.println("BLADE_SWAP_ACK " + scene + " viewer=" + viewer + " index=" + received
                + " id=" + id + " tick=" + tick + " slot=" + (viewer ? -1 : owner.getInventory().selected)
                + " stage=" + mark.stage + " rank=" + mark.rank + " history=" + mark.history
                + " swapped=" + swapped + " sampled=" + sampled);
        if (received == 1) check(!swapped && sampled, "no positive control");
    }

    void release(UUID id, int tick, boolean pose) {
        System.out.println("BLADE_FRESH_RELEASE viewer=" + viewer + " id=" + id + " tick=" + tick
                + " frames=" + freshFrames + " pose=" + pose);
        check(id.equals(secondAttack) && releaseTick == 0, "unexpected or repeated release " + id);
        releaseTick = tick;
        if (viewer) switchTick = tick;
    }

    void frame(Player owner, int tick, boolean pose) {
        if (scene == Scene.FRESH_SWAP && received == 2) {
            System.out.println("BLADE_FRESH_FRAME viewer=" + viewer + " id=" + secondAttack + " index=" + ++freshFrames
                    + " tick=" + tick + " released=" + (releaseTick > 0) + " pose=" + pose);
        }
        if (swapped(owner, inspect(scene, owner.getMainHandItem()), tick)) {
            ++afterFrames;
            if (pose) ++wrongFrames;
        } else if (pose && received == 1 && tick < 46) ++controlFrames;
    }

    void verify(boolean releaseSupported) {
        // A stale pose is an observation on the baseline, not a harness failure.
        System.out.println("BLADE_SWAP_PROBE " + scene + " viewer=" + viewer + " switchTick=" + switchTick
                + " received=" + received + " late=" + late + " wrongAck=" + wrongAck
                + " afterFrames=" + afterFrames + " wrongFrames=" + wrongFrames);
        boolean unobservable = scene == Scene.FRESH_SWAP && viewer && !releaseSupported;
        if (scene == Scene.FRESH_SWAP) check(freshFrames > 0, "no frames after second confirmation");
        check(received == 2 && controlFrames > 0 && (unobservable || afterFrames > 0) && (viewer || late == 1),
                "missing hotbar switch or delayed confirmation");
    }
}
