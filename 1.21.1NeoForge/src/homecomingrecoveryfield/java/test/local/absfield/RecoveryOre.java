package test.local.absfield;

import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.Vec3;

/** Select actual worldgen blocks before changing any terrain. Never manufacture a natural marker. */
record RecoveryOre(BlockPos sample, Direction side, boolean deep) {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    BlockPos feet() { return sample.relative(side, 2); }

    private static boolean accessible(ServerLevel level, BlockPos pos, Direction side) {
        if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return false;
        for (int i = 0; i <= 3; i++) {
            var base = pos.relative(side, i);
            if (!level.getBlockState(base.below()).isFaceSturdy(level, base.below(), Direction.UP)
                    || level.getBlockState(base.below()).is(Blocks.MAGMA_BLOCK)
                    || level.getBlockState(base.above(2)).getBlock() instanceof FallingBlock) return false;
            for (int y = 0; y <= 1; y++) {
                var cell = base.above(y);
                var state = level.getBlockState(cell);
                if (i > 0 && !state.isAir() && !state.is(BlockTags.STONE_ORE_REPLACEABLES)
                        && !state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)) return false;
                if (i == 0 && y == 1 && state.getBlock() instanceof FallingBlock) return false;
                for (var offset : Direction.values())
                    if (!level.getFluidState(cell.relative(offset)).isEmpty()) return false;
            }
        }
        return true;
    }

    static List<RecoveryOre> scan(ServerPlayer player, int stone, int deep) {
        var level = player.serverLevel();
        var ordinary = BuiltInRegistries.BLOCK.getOptional(Petalweaver.id("dawn_opal_ore")).orElseThrow();
        var lower = BuiltInRegistries.BLOCK.getOptional(Petalweaver.id("deepslate_dawn_opal_ore")).orElseThrow();
        var home = player.chunkPosition();
        var cursor = new BlockPos.MutableBlockPos();
        var result = new ArrayList<RecoveryOre>();
        for (int radius = 0; radius <= 4; radius++) {
            for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                var chunk = level.getChunkSource().getChunkNow(home.x + dx, home.z + dz);
                if (chunk == null) continue;
                for (int y = -48; y <= 64; y++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    cursor.set(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z);
                    var block = chunk.getBlockState(cursor);
                    boolean low = block.is(lower);
                    if ((low ? deep <= 0 : stone <= 0 || !block.is(ordinary))
                            || !block.getValue(VeinOreBlock.NATURAL)) continue;
                    if (result.stream().anyMatch(other -> cursor.distSqr(other.sample) <= 36)) continue;
                    for (var side : Direction.Plane.HORIZONTAL) {
                        if (!accessible(level, cursor, side)) continue;
                        result.add(new RecoveryOre(cursor.immutable(), side, low));
                        if (low) deep--;
                        else stone--;
                        if (deep == 0 && stone == 0) return result;
                        break;
                    }
                }
            }
        }
        throw new AssertionError("insufficient generated veins, still need stone=" + stone + " deep=" + deep);
    }

    void travel(ServerPlayer p) {
        var level = p.serverLevel();
        var state = level.getBlockState(sample);
        check(state.getValue(VeinOreBlock.NATURAL) && accessible(level, sample, side), "lost vein " + sample);
        for (int i = 1; i <= 3; i++) {
            for (int y = 0; y <= 1; y++) {
                var wall = sample.relative(side, i).above(y);
                if (!level.isEmptyBlock(wall))
                    check(level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState()), "blocked access");
            }
        }
        check(state.equals(level.getBlockState(sample)), "ore changed during approach");
        var base = Vec3.atBottomCenterOf(feet());
        p.teleportTo(level, base.x, base.y + .125, base.z, Set.of(), side.getOpposite().toYRot(), 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }
}
