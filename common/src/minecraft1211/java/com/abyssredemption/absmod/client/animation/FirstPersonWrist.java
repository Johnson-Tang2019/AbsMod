package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.network.BladeOrigin;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Local to the hand renderer. Keep a weak wearer plus value identifiers, never a live item stack or world. */
public final class FirstPersonWrist {
    private final WristTrack history = new WristTrack();
    private WeakReference<Player> wearer;
    private WeakReference<ItemStack> unbound;
    private BladeOrigin origin;
    private HumanoidArm side;
    private Item item;
    private long generation;

    public void clear() {
        history.clear();
        wearer = null;
        unbound = null;
        origin = null;
        item = null;
    }

    private void match(Player player) {
        var stack = player.getMainHandItem();
        if (wearer != null && wearer.get() == player && generation == BladeMotionPlayer.generation()
                && item == stack.getItem() && side == player.getMainArm() && origin.matches(player, true)
                && (unbound == null || unbound.get() == stack)) return;
        history.clear();
        wearer = new WeakReference<>(player);
        generation = BladeMotionPlayer.generation();
        item = stack.getItem();
        side = player.getMainArm();
        origin = BladeOrigin.capture(player);
        // Two new blades may otherwise be identical, even when one replaced the other in the same slot.
        unbound = origin.soul().isEmpty() && origin.weapon().isEmpty() ? new WeakReference<>(stack) : null;
    }

    /** Apply the existing one-pass projection. The current clip, swing clock and world-space trail are read-only. */
    public void position(Minecraft client, Player player, PoseStack stack, Pose pose, boolean attacking,
                         float partial, float equip, BladeStage stage, float aspect, BladeFraming framing) {
        if (client.player == player && client.getCameraEntity() == player && client.options.getCameraType().isFirstPerson()
                && client.screen == null && client.getOverlay() == null && !client.options.hideGui
                && player.isAlive() && !player.isSpectator() && !player.isSleeping()
                && stage != null && !FinisherMotion.playing(player) && (!attacking || !BladeMotionPlayer.heavyPose(player))
                && (pose == null || pose.bone("grip") != null && pose.bone("view angles") != null)) {
            match(player);
            var cue = attacking ? BladeMotionPlayer.lightCue(player) : null;
            double now = (double) player.level().getGameTime() + Math.clamp(partial, 0F, 1F);
            var aim = BladeView.aim(pose, equip);
            var wrist = history.sample(now, cue, aim);
            if (wrist != aim) {
                BladeGrip.project(stack, wrist, side, stage, aspect, framing);
                return;
            }
        } else {
            clear();
        }
        // Keep vanilla lowering for real swaps and retain the exact original path outside the short join.
        float lowering = pose == null ? equip : equip * (1 - pose.weight());
        stack.translate(0, -.6F * lowering, 0);
        BladeGrip.firstPerson(stack, pose, player.getMainArm(), stage, aspect, framing);
    }
}
