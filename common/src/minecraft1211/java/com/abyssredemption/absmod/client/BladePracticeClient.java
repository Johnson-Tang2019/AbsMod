package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.BladePractice;
import com.abyssredemption.absmod.network.AttackIntentPayload;
import com.abyssredemption.absmod.network.PracticeInputPayload;
import com.abyssredemption.absmod.network.PracticeSessionPayload;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** An explicit right-click handshake keeps practice input on its own channel even during a late close. */
public final class BladePracticeClient {
    private final Consumer<PracticeInputPayload> send;
    private PracticeSessionPayload current;
    private BlockPos pending;
    private BlockPos useLatch;
    private BlockPos heldTarget;
    private ClientLevel heldLevel;
    private boolean warned;
    private int pendingTicks;
    private boolean reset;
    private ItemStack sword = ItemStack.EMPTY;

    public BladePracticeClient(Consumer<PracticeInputPayload> send) { this.send = send; }

    public void click(BlockPos pos) {
        pending = pos.immutable();
        useLatch = pending;
        pendingTicks = 40;
        reset = true;
    }

    public void accept(Minecraft client, PracticeSessionPayload mode) {
        if (mode.open()) {
            if (current != null && current.session().equals(mode.session())) return;
            if (!mode.anchor().equals(pending) || client.player == null || client.level == null
                    || !BladePractice.station(client.level, mode.anchor())
                    || mode.slot() != client.player.getInventory().selected
                    || !BladePractice.normalSword(client.player.getMainHandItem())) {
                abort(mode);
                return;
            }
            current = mode;
            sword = client.player.getMainHandItem();
            pending = null;
            reset = true;
        } else if (mode.session().equals(PracticeSessionPayload.REJECTED) && mode.anchor().equals(pending)) {
            clearPending();
        } else if (current != null && current.session().equals(mode.session())) {
            clear();
        }
    }

    /** Ignore repeated use from one held button and prevent mining precisely the selected station during a drill. */
    public boolean suppress(Minecraft mc, boolean use, boolean attack) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || mc.player == null) return false;
        boolean normal = BladePractice.normalSword(mc.player.getMainHandItem());
        // Vanilla continues digging every tick, independently of the combat tracker. Keep only this
        // target protected from the old press after an exit or a hand swap, even with an empty hand.
        if (attack && (current == null || !normal) && heldLevel != null && heldLevel == mc.level
                && hit.getBlockPos().equals(heldTarget) && mc.options.keyAttack.isDown()
                && heldLevel.getBlockState(heldTarget).is(Blocks.TARGET)) return true;
        if (!normal) return false;
        if (use && !mc.player.isShiftKeyDown() && hit.getBlockPos().equals(useLatch)) return true;
        if (!attack || !(hit.getBlockPos().equals(pending)
                || current != null && hit.getBlockPos().equals(current.anchor()))) return false;
        if (!warned) {
            mc.player.displayClientMessage(Component.translatable("practice.absmod.aim"), true);
            warned = true;
        }
        return true;
    }

    void disconnect() {
        clear();
        useLatch = null;
        clearAttackHold();
    }

    /** An actual release can precede a new press within a single game tick. */
    public void clearAttackHold() {
        heldTarget = null;
        heldLevel = null;
    }

    private void clear() {
        current = null;
        pending = null;
        sword = ItemStack.EMPTY;
        reset = true;
    }

    private void abort(PracticeSessionPayload mode) {
        send.accept(new PracticeInputPayload(mode.session(), Optional.empty(), true));
    }

    /** A cleared key mapping under a screen never counts as releasing a completed cut. */
    boolean suspendInput(Minecraft mc, boolean canReadInput) {
        if (!mc.options.keyUse.isDown()) useLatch = null;
        boolean down = mc.options.keyAttack.isDown();
        if (!down) warned = false;
        if (heldTarget != null && (heldLevel != mc.level || canReadInput && !down)) clearAttackHold();
        if (current != null && canReadInput && down) {
            heldTarget = current.anchor();
            heldLevel = mc.level;
        }
        if (pending != null && (!canReadInput || --pendingTicks <= 0)) clearPending();
        if (current != null && (!canReadInput || mc.player == null || mc.player.isUsingItem()
                || current.slot() != mc.player.getInventory().selected
                || !ItemStack.isSameItemSameComponents(sword, mc.player.getMainHandItem())
                || !BladePractice.station(mc.level, current.anchor()))) {
            abort(current);
            clear();
        }
        boolean suspend = reset || pending != null;
        reset = false;
        return suspend;
    }

    private void clearPending() {
        pending = null;
        reset = true;
    }

    boolean route(AttackIntentPayload input, boolean interrupted) {
        if (current == null) return false;
        send.accept(new PracticeInputPayload(current.session(), Optional.of(input), interrupted));
        return true;
    }
}
