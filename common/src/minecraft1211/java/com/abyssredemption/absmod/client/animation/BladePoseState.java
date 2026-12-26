package com.abyssredemption.absmod.client.animation;

import net.minecraft.world.entity.player.Player;

/** The held item consumes the pose prepared for this exact player in PlayerModel.setupAnim. */
public interface BladePoseState {
    BladeMotionPreset.Pose absmod$bladePose(Player player);
}
