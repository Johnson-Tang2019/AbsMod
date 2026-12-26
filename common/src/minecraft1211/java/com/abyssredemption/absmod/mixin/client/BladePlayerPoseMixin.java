package com.abyssredemption.absmod.mixin.client;

import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset;
import com.abyssredemption.absmod.client.animation.BladePoseState;
import com.abyssredemption.absmod.client.animation.BladeThirdPerson;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class BladePlayerPoseMixin implements BladePoseState {
    @Unique private BladeMotionPreset.Pose absmod$pose;
    @Unique private int absmod$owner;
    @Unique private long absmod$generation;

    @Override
    public BladeMotionPreset.Pose absmod$bladePose(Player player) {
        return absmod$owner == player.getId() && absmod$generation == BladeMotionPlayer.generation()
                ? absmod$pose : null;
    }

    @Inject(method = "setupAnim", at = @At("TAIL"))
    private void applyBladePose(LivingEntity entity, float walk, float speed, float age, float yaw, float pitch,
                                CallbackInfo ci) {
        absmod$pose = null;
        if (!(entity instanceof Player player)) return;
        var pose = BladeMotionPlayer.pose(player, age - player.tickCount);
        if (pose == null) return;
        absmod$owner = player.getId();
        absmod$generation = BladeMotionPlayer.generation();
        absmod$pose = pose;
        var model = (PlayerModel<?>)(Object)this;
        BladeThirdPerson.apply(model, pose, player.getMainArm() == HumanoidArm.LEFT);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.jacket.copyFrom(model.body);
    }
}
