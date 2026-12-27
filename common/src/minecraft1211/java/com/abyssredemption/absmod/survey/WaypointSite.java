package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.arena.CherryArena;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Every read of blocks at a remote marker is preceded by a non-loading chunk check. */
final class WaypointSite {
    private WaypointSite() {}

    @Nullable
    static String user(ServerPlayer player) {
        var mode = player.gameMode.getGameModeForPlayer();
        if ((mode != GameType.SURVIVAL && mode != GameType.ADVENTURE) || !player.isAlive()
                || player.connection == null || !player.connection.isAcceptingMessages()
                || player.server.getPlayerList().getPlayer(player.getUUID()) != player) {
            return "mode";
        }
        return player.level().dimension().equals(CherryArena.DIMENSION) ? "arena" : null;
    }

    static boolean aimingAtAir(ServerPlayer player) {
        double reach = player.blockInteractionRange();
        if (!Double.isFinite(reach) || reach < 0 || reach > 64) return false;
        var eye = player.getEyePosition();
        var end = eye.add(player.getViewVector(1).scale(reach));
        if (!loaded(player.serverLevel(), Mth.floor(Math.min(eye.x, end.x)), Mth.floor(Math.max(eye.x, end.x)),
                Mth.floor(Math.min(eye.z, end.z)), Mth.floor(Math.max(eye.z, end.z)))) return false;
        return player.pick(reach, 1, false).getType() == HitResult.Type.MISS;
    }

    private static boolean loaded(ServerLevel level, int left, int right, int front, int back) {
        // Collision shapes can protrude from adjacent cells. Do not scan or generate a missing neighbour.
        for (int cx = (left - 2) >> 4; cx <= (right + 2) >> 4; cx++) {
            for (int cz = (front - 2) >> 4; cz <= (back + 2) >> 4; cz++) {
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
            }
        }
        return true;
    }

    @Nullable
    static String departure(ServerPlayer player) {
        if (WaypointLedger.fighting(player) || !player.serverLevel().getEntitiesOfClass(
                Mob.class, player.getBoundingBox().inflate(16), mob -> mob.isAlive() && mob.getTarget() == player).isEmpty()) {
            return "combat";
        }
        if (!player.onGround() || player.isPassenger() || player.isVehicle() || player.isSleeping()
                || player.getAbilities().flying || player.isFallFlying() || player.isSwimming() || player.isInWaterOrBubble()
                || player.isInLava() || player.isOnFire() || player.isFreezing() || player.isAutoSpinAttack()) return "stand";
        return check(player, player.position());
    }

    @Nullable
    static String check(ServerPlayer player, Vec3 feet) {
        ServerLevel level = player.serverLevel();
        var box = player.getDimensions(Pose.STANDING).makeBoundingBox(feet);
        var border = level.getWorldBorder();
        if (box.minX <= border.getMinX() || box.maxX >= border.getMaxX()
                || box.minZ <= border.getMinZ() || box.maxZ >= border.getMaxZ()
                || feet.y < level.getMinBuildHeight() + 1 || box.maxY >= level.getMaxBuildHeight()) return "border";
        int y = Mth.floor(feet.y);
        if (feet.y != y || box.getXsize() > 8 || box.getYsize() > 16 || box.getZsize() > 8) return "unsafe";
        int left = Mth.floor(box.minX), right = Mth.floor(Math.nextDown(box.maxX));
        int front = Mth.floor(box.minZ), back = Mth.floor(Math.nextDown(box.maxZ));
        if (!loaded(level, left, right, front, back)) return "unloaded";
        for (int x = left; x <= right; x++) {
            for (int z = front; z <= back; z++) {
                var base = new BlockPos(x, y - 1, z);
                var floor = level.getBlockState(base);
                if (player.getType().isBlockDangerous(floor) || floor.is(Blocks.MAGMA_BLOCK)
                        || !floor.getFluidState().isEmpty() || !floor.isCollisionShapeFullBlock(level, base)
                        || floor.getBlock() instanceof FallingBlock) return "unsafe";
                for (int step = y; step < box.maxY; step++) {
                    var state = level.getBlockState(new BlockPos(x, step, z));
                    if (!state.isAir() && !state.is(Blocks.LIGHT)) return "unsafe";
                    if (!state.getFluidState().isEmpty()) return "unsafe";
                }
            }
        }
        if (!level.noCollision(player, box) || !level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && !e.isSpectator()).isEmpty()) return "occupied";
        return null;
    }
}
