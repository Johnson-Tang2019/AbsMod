package com.abyssredemption.absmod.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;

/** A reproducible open-air backdrop in the isolated test copy, away from player structures. */
final class ArsenalGarden {
    private ArsenalGarden() {}

    static void build(ServerLevel level) {
        for (int z = -12; z <= 27; ++z) {
            for (int x = -13; x <= 13; ++x) {
                int d = Math.abs(x);
                var floor = new BlockPos(x, 214, z);
                Block surface = d <= 3 ? (d == 3 || (z+42)%7 == 0 ? Blocks.QUARTZ_BRICKS : Blocks.SMOOTH_QUARTZ)
                        : d == 4 || z == 27 || z == -12 ? Blocks.CHERRY_PLANKS : Blocks.GRASS_BLOCK;
                level.setBlock(floor, surface.defaultBlockState(), 2);
                if (surface == Blocks.GRASS_BLOCK && (x*x+3*z)%4 != 0)
                    level.setBlock(floor.above(), Blocks.PINK_PETALS.defaultBlockState(), 2);
                if ((d == 4 && Math.floorMod(z, 7) == 3) || z == 27 && d == 2) {
                    level.setBlock(floor.above(), Blocks.CHERRY_FENCE.defaultBlockState(), 3);
                    level.setBlock(floor.above(2), Blocks.LANTERN.defaultBlockState(), 3);
                }
                if (z == 27 || z == -12) level.setBlock(floor.above(), Blocks.CHERRY_FENCE.defaultBlockState(), 3);
            }
        }
        for (int s : new int[]{-1, 1}) {
            for (int z = -9; z < 27; z += 8) {
                var trunk = new BlockPos(s*(z%3 == 1 ? 8 : 7), 215, z + (s < 0 ? 1 : 0));
                int height = 4 + Math.floorMod(s*z, 3);
                for (int y=0; y < height; ++y) log(level, trunk.above(y));
                var fork = trunk.above(height - 1);
                for (int i = 1; i <= 3; ++i) {
                    log(level, fork.offset(-i*s, i/2, 0));
                    log(level, fork.offset(i*s, i-1, -1));
                }
                crown(level, fork.offset(-2*s, 2, 0), 3.8, s*z);
                crown(level, fork.offset(2*s, 3, -1), 4.4, z);
                crown(level, fork.offset(0, 1, 2), 3.3, s*z-1);
            }
        }
    }

    private static void log(ServerLevel level, BlockPos at) {
        level.setBlock(at, Blocks.CHERRY_LOG.defaultBlockState(), 2);
    }

    private static void crown(ServerLevel world, BlockPos crown, double radius, int seed) {
        var leaves = Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int x = -4; x <= 4; ++x) for (int z = -4; z <= 4; ++z) for (int y = -2; y <= 2; ++y) {
            var p = crown.offset(x,y,z);
            if (x*x+z*z+4*y*y < radius*radius + 2.3*Math.sin(x*153+y*79+z*63+seed) && world.isEmptyBlock(p))
                world.setBlock(p, leaves, 2);
        }
    }
}
