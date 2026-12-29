package test.local.absfield;

import static test.local.absfield.PicnicField.check;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A small open-air photo set made from existing vanilla blocks in a disposable flat world. */
final class PortraitCourt {
    static final BlockPos ALTAR = new BlockPos(0, 86, 0);
    static final BlockPos EXIT = ALTAR.offset(-38, 0, 0);
    private final ServerLevel level;

    PortraitCourt(ServerLevel level) { this.level = level; }

    private void put(int x, int y, int z, Block block) {
        put(x, y, z, block.defaultBlockState());
    }

    private void put(int x, int y, int z, BlockState state) {
        level.setBlock(ALTAR.offset(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    void build() {
        // The stage ends well below the cloud layer. The raised deck keeps terrain behind the scenery.
        for (var pos : BlockPos.betweenClosed(ALTAR.offset(-11, -1, -18), ALTAR.offset(26, 10, 13))) {
            check(level.isEmptyBlock(pos), "World is not an empty portrait set");
        }
        for (int x = -11; x <= 26; x++) for (int z = -18; z <= 13; z++) {
            int d = x*x + z*z;
            boolean pond = x >= 8 && x <= 14 && z >= -14 && z <= 9;
            Block surface = Blocks.GRASS_BLOCK;
            if (pond) {
                put(x, -1, z, Blocks.PRISMARINE);
                surface = Blocks.WATER;
            } else if (d <= 49) {
                surface = d < 7 || d >= 17 && d < 26 ? Blocks.SMOOTH_QUARTZ : Blocks.CHERRY_PLANKS;
                if (d == 2 || d == 16) surface = Blocks.PEARLESCENT_FROGLIGHT;
                if (d == 1) surface = Blocks.STRIPPED_CHERRY_WOOD;
                if (d == 0) surface = Blocks.CHERRY_PLANKS;
            }
            put(x, 0, z, surface);
        }
        // Blossom clusters flank the subject and leave a clear gap for the rising moon.
        tree(14, -13, 5, -1);
        tree(17, 8, 6, 1);
        tree(23, -17, 4, -1);
        tree(24, 12, 5, 1);
        for (int side : new int[]{-1, 1}) {
            int z = side < 0 ? -6 : 3;
            int x = side < 0 ? 7 : 8;
            put(x, 0, z, Blocks.SMOOTH_QUARTZ);
            put(x, 1, z, Blocks.CHERRY_FENCE);
            put(x, 2, z, Blocks.LANTERN);
            for (int i = 0; i < 8; ++i) {
                int along = 5 + i / 3;
                int across = z + side * (i % 3 + 1);
                put(along, 0, across, Blocks.MOSS_BLOCK);
                put(along, 1, across, i % 3 == 0 ? Blocks.PINK_TULIP : Blocks.PINK_PETALS);
            }
        }
        for (int z = -14; z <= 8; ++z) {
            if (Math.floorMod(7*z, 11) < 4) put(15, 1, z, Blocks.PINK_TULIP);
            if (Math.floorMod(z, 6) == 0) {
                put(16, 1, z, Blocks.CHERRY_FENCE);
                put(16, 2, z, Blocks.LANTERN);
            }
        }
        for (var pos : BlockPos.betweenClosed(EXIT.offset(-1, 0, -1), EXIT.offset(1, 0, 1))) {
            level.setBlockAndUpdate(pos.immutable(), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        }
    }

    private void tree(int x, int z, int height, int lean) {
        put(x, 0, z, Blocks.GRASS_BLOCK);
        for (int i = 1; i <= height; ++i) {
            put(x, i, z + (i > 3 ? lean : 0), Blocks.CHERRY_LOG);
        }
        put(x, 3, z + lean, Blocks.CHERRY_WOOD);
        for (int i = 1; i <= 3; ++i) {
            put(x, height - 1, z + lean * i, Blocks.CHERRY_WOOD);
            put(x + i, height, z, Blocks.CHERRY_WOOD);
        }
        crown(x + 1, height + 1, z, 4);
        crown(x - 1, height, z + 3 * lean, 3);
        crown(x + 3, height + 1, z - lean, 3);
    }

    private void crown(int x, int y, int z, int radius) {
        var leaves = Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int dx = -radius; dx <= radius; ++dx) for (int dz = -radius; dz <= radius; ++dz) {
            int r = dx*dx + dz*dz;
            int edge = Math.floorMod(11*x + 17*dx + 5*dz + z, 7);
            if (r > radius*radius - edge/2) continue;
            int low = (edge == 0 && r > 3) ? -2 : -1;
            for (int dy = low; dy <= (r < 7 ? 1 : 0); ++dy) {
                if (level.isEmptyBlock(ALTAR.offset(x+dx, y+dy, z+dz))) put(x+dx, y+dy, z+dz, leaves);
            }
        }
    }
}
