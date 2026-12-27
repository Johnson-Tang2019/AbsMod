package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.ListeningGuardView;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Transform;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Upper-body adaptation for both local and observed players. Rest is a presentation pose, never an attack. */
public final class BladeThirdPerson {
    private BladeThirdPerson() {}

    public static Pose resolve(Player player, float age) {
        if (!BladeMotionPlayer.isReady()) return null;
        if (FinisherMotion.playing(player)) return BladeMotionPlayer.pose(player, age - player.tickCount);
        if (!(player.getMainHandItem().getItem() instanceof MeowBladeItem)
                || !player.isAlive() || player.isSpectator() || player.isUsingItem() || player.isSleeping()
                || player.isVisuallySwimming() || player.isFallFlying() || player.isPassenger()
                || player.isAutoSpinAttack()) return null;
        var client = Minecraft.getInstance();
        if (player.level() != client.level || player == client.player && (client.screen != null
                || client.gameMode == null || client.gameMode.isDestroying())) return null;
        var pose = BladeMotionPlayer.pose(player, age - player.tickCount);
        if (pose != null) return pose;
        if (!BladeCombatClient.isAvailable() || player.swinging && player.swingingArm == InteractionHand.MAIN_HAND)
            return null;
        var guard = ListeningGuardView.pose(player, player.getMainHandItem(), age - player.tickCount);
        return guard != null ? guard : BladeStance.REST;
    }

    public static boolean anchored(Pose pose) {
        return pose != null && pose.bone(BladeStance.EDGE) != null;
    }

    public static void apply(PlayerModel<?> model, Pose pose, boolean left, boolean freeOffhand) {
        if (!anchored(pose)) {
            applyFinisher(model, pose, left);
            return;
        }

        var torso = BladeStance.rotation(pose, BladeStance.CHEST, left).getEulerAnglesYXZ(new Vector3f());
        float turn = torso.y - model.body.yRot;
        model.body.yRot = torso.y;
        // Preserve vanilla crouch. Body roll is not reset by HumanoidModel between players.
        model.body.xRot += torso.x;
        var main = left ? model.leftArm : model.rightArm;
        var guard = left ? model.rightArm : model.leftArm;
        var leading = BladeStance.rotation(pose, BladeStance.HAND, left);
        var support = BladeStance.rotation(pose, BladeStance.GUARD, left);
        // Retain a little gait, especially in the unoccupied arm, without repeating vanilla attackTime.
        if (model.attackTime <= 0) {
            leading.rotateX(.11F * main.xRot);
            support.rotateX(.38F * guard.xRot);
        }
        arm(main, leading, turn);
        if (freeOffhand) arm(guard, support, turn);
    }

    private static void arm(ModelPart part, Quaternionf rotation, float turn) {
        var pivot = new Vector3f(part.x, 0, part.z).rotateY(turn);
        part.x = pivot.x;
        part.z = pivot.z;
        var euler = rotation.getEulerAnglesZYX(new Vector3f());
        part.xRot = euler.x;
        part.yRot = euler.y;
        part.zRot = euler.z;
    }

    /** Keep the arena's independent cross-cut and its original equipped item rendering. */
    private static void applyFinisher(PlayerModel<?> model, Pose pose, boolean left) {
        float mirror = left ? -1 : 1;
        float weight = pose.weight();
        var forward = new Quaternionf(pose.bone("body").rotation()).mul(pose.bone("torso").rotation())
                .transformPositiveZ(new Vector3f());
        float turn = -Math.clamp(forward.x, -.6F, .6F) * mirror;
        model.body.yRot += (turn - model.body.yRot) * weight;
        model.body.xRot -= Math.clamp(forward.y, -.15F, .15F) * weight;
        finisherArm(model.rightArm, pose.bone(left ? "left arm" : "right arm"), weight, mirror, turn);
        finisherArm(model.leftArm, pose.bone(left ? "right arm" : "left arm"), weight, mirror, turn);
    }

    private static void finisherArm(ModelPart part, Transform transform, float weight, float mirror, float turn) {
        var q = transform.rotation();
        var target = new Quaternionf(-q.x, q.y * mirror, -q.z * mirror, q.w);
        arm(part, new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot).slerp(target, weight), turn * weight);
    }

    /** Begin at the posed shoulder, move to the palm, then cancel only arm rotation. */
    public static void wrist(PoseStack matrices, ModelPart part, Pose pose, boolean left, boolean crouching,
                             BladeStage stage) {
        float mirror = left ? -1 : 1;
        var arm = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
        var edge = BladeStance.rotation(pose, BladeStance.EDGE, left);
        if (crouching) clearGround(part, arm, edge, mirror);
        matrices.translate(-mirror / 16, 8F / 16, -.25F / 16);
        matrices.mulPose(arm.conjugate());
        matrices.mulPose(edge);
        // Extend the diagonal, not the width. Reverse depth with X to retain front-face winding.
        matrices.scale(1.16F * mirror, .94F, .36F * mirror);
        matrices.mulPose(Axis.ZP.rotationDegrees(-45));
        float offset = gripOffset(stage);
        matrices.translate(.28F - offset, .28F + offset, 0);
    }

    /** Crouching lowers the shoulder by 3.2 pixels and the whole renderer by another two. Keep the grip fixed. */
    private static void clearGround(ModelPart part, Quaternionf arm, Quaternionf edge, float mirror) {
        float handY = part.y + new Vector3f(-mirror, 8, -.25F).rotate(arm).y;
        float limit = Math.clamp((20.9F - handY) / 20.3F, .08F, 1F);
        var axis = edge.transformPositiveX(new Vector3f()).mul(mirror);
        if (axis.y <= limit) return;
        var lifted = new Vector3f(axis.x, 0, axis.z);
        if (lifted.lengthSquared() < .0001F) lifted.set(0, 0, -1);
        lifted.normalize((float) Math.sqrt(1 - limit * limit));
        lifted.y = limit;
        edge.premul(new Quaternionf().rotationTo(axis, lifted));
    }

    /** Median transverse handle position at 22% of each original sprite diagonal. */
    static float gripOffset(BladeStage stage) {
        if (stage.route() == BladeRoute.DARK) return .036F;
        return stage.number() <= 6 ? .026F : .002F;
    }
}
