package test.local.absfield;

import com.abyssredemption.absmod.combat.BossPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Look for a dry shooting position without moving any entity or requesting terrain generation. */
final class HuntVantage {
    private static final double RANGE = 17.0; // BlossomStaffItem.cast uses 16 + stage.
    private static final int SAMPLES = 64;

    private HuntVantage() {}

    static BlockPos find(ServerPlayer player, Mob target) {
        var level = player.serverLevel();
        if (!target.isAlive() || !target.isPickable() || target.isSpectator() || target.level() != level
                || target.isAlliedTo(player) || player.isAlliedTo(target)) return null;
        var aim = target.getBoundingBox().getCenter();
        var threats = level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(23, 14, 23),
                e -> e != target && e.isAlive() && !e.isSpectator()
                        && (e instanceof Enemy || e instanceof Mob mob && mob.getTarget() == player));
        double start = Math.atan2(player.getZ() - aim.z, player.getX() - aim.x);
        for (int i = 0; i < SAMPLES; i++) {
            // Spread early samples over all four quadrants before filling the angular gaps.
            double angle = start + (i * 17 % SAMPLES) * (2 * Math.PI / SAMPLES);
            double radius = (i & 1) == 0 ? 13.85 : 12.75;
            int x = Mth.floor(aim.x + radius * Math.cos(angle));
            int z = Mth.floor(aim.z + radius * Math.sin(angle));
            double dx = x + .5 - aim.x, dz = z + .5 - aim.z;
            double horizontal = dx * dx + dz * dz;
            if (horizontal < 12 * 12 || horizontal > 14.5 * 14.5) continue;
            var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) continue;
            for (int step = 0; step <= 12; step++) {
                int y = target.getBlockY() + ((step & 1) == 0 ? -step / 2 : (step + 1) / 2);
                if (y <= level.getMinBuildHeight() || y + 1 >= level.getMaxBuildHeight()) continue;
                var feet = new BlockPos(x, y, z);
                if (!level.getWorldBorder().isWithinBounds(feet) || !safe(chunk, feet)) continue;
                var point = Vec3.atBottomCenterOf(feet);
                if (target.distanceToSqr(point) > 15.5 * 15.5) continue;
                if (threats.stream().anyMatch(e -> e.distanceToSqr(point) <= 49)) continue;
                var eye = point.add(0, player.getEyeHeight(), 0);
                if (eye.distanceToSqr(aim) > RANGE * RANGE) continue;
                var limit = eye.add(aim.subtract(eye).normalize().scale(RANGE));
                if (loaded(level, point, limit) && clearShot(player, target, eye, aim, limit)) return feet;
            }
        }
        return null;
    }

    private static boolean safe(LevelChunk chunk, BlockPos feet) {
        if (!clear(chunk.getBlockState(feet)) || !clear(chunk.getBlockState(feet.above()))) return false;
        var floor = feet.below();
        var block = chunk.getBlockState(floor);
        return block.getFluidState().isEmpty() && !block.is(Blocks.MAGMA_BLOCK) && !block.is(Blocks.CACTUS)
                && block.isCollisionShapeFullBlock(chunk, floor);
    }

    private static boolean clear(BlockState state) {
        return state.isAir() || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.FERN) || state.is(Blocks.PINK_PETALS);
    }

    /** Include the threat radius and a one-block border around the staff's full ray. */
    private static boolean loaded(ServerLevel level, Vec3 point, Vec3 limit) {
        int minX = Mth.floor(Math.min(point.x - 7, limit.x - 1)) >> 4;
        int maxX = Mth.floor(Math.max(point.x + 7, limit.x + 1)) >> 4;
        int minZ = Mth.floor(Math.min(point.z - 7, limit.z - 1)) >> 4;
        int maxZ = Mth.floor(Math.max(point.z + 7, limit.z + 1)) >> 4;
        for (int x = minX; x <= maxX; x++)
            for (int z = minZ; z <= maxZ; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    /** The target can move after scouting, so check the actual ray again on the cast tick. */
    static boolean aimedAt(ServerPlayer player, Mob target) {
        Vec3 eye = player.getEyePosition();
        return clearShot(player, target, eye, target.getBoundingBox().getCenter(), eye.add(player.getLookAngle().scale(RANGE)));
    }

    private static boolean clearShot(ServerPlayer player, Mob target, Vec3 eye, Vec3 aim, Vec3 limit) {
        var end = player.serverLevel().clip(new ClipContext(eye, limit,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
        if (eye.distanceToSqr(end) < eye.distanceToSqr(aim)) return false;
        // Also reject nonliving pickable obstructions such as boats, even though the staff ignores them.
        var hit = ProjectileUtil.getEntityHitResult(player, eye, end, new AABB(eye, end).inflate(1),
                e -> e.isAlive() && e.isPickable() && !e.isSpectator(), eye.distanceToSqr(end));
        if (hit == null || BossPressure.ownerOfHit(hit.getEntity()) != target) return false;
        // The hunt's subsequent hasLineOfSight guard checks the eyes rather than the staff's midpoint.
        return player.serverLevel().clip(new ClipContext(eye, target.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }
}
