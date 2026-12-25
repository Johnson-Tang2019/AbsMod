package com.abyssredemption.absmod.neoforge;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Open arenas for repeatable shots in a disposable world, never packaged or placed in user saves. */
final class GuardianGrounds {
    static final BlockPos ALTAR = new BlockPos(404, 204, 404);
    static final Vec3 ORIGIN = Vec3.atBottomCenterOf(ALTAR.above());

    private GuardianGrounds() {}

    static void place(ServerPlayer p, ServerLevel level, double dx, double dz) {
        p.teleportTo(level, ORIGIN.x + dx, ORIGIN.y, ORIGIN.z + dz, Set.of(), 180, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
    }

    static void build(ServerLevel level) {
        boolean grove = level.dimension() == Level.OVERWORLD;
        boolean hot = level.dimension() == Level.NETHER;
        var floor = grove ? Blocks.CHERRY_PLANKS : hot ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.PURPUR_BLOCK;
        var edge = grove ? Blocks.CALCITE : hot ? Blocks.CHISELED_POLISHED_BLACKSTONE : Blocks.END_STONE_BRICKS;
        var light = hot ? Blocks.SHROOMLIGHT : Blocks.SEA_LANTERN;
        var pillar = hot ? Blocks.POLISHED_BASALT : Blocks.PURPUR_PILLAR;
        for (int x = -25; x <= 25; ++x) for (int z = -25; z <= 25; ++z) {
            double radius = Math.hypot(x, z);
            if (radius > 25) continue;
            var cell = ALTAR.offset(x, 0, z);
            var block = radius > 18 && grove ? Blocks.GRASS_BLOCK : floor;
            if (Math.abs(radius - 15.5) < .6 || Math.abs(radius - 10) < .5 || Math.abs(radius - 6) < .5)
                block = edge;
            if (Math.floorMod(x, 4) == 2 && Math.floorMod(z, 4) == 2 && radius < 18) block = light;
            level.setBlock(cell, block.defaultBlockState(), 2);
        }
        var random = RandomSource.create(14293L);
        for (int i = 0; i < 24; ++i) {
            double angle = i * Math.PI / 12;
            var post = ALTAR.offset((int) Math.round((20+i%3)*Math.cos(angle)), 1,
                    (int) Math.round((20+i%3)*Math.sin(angle)));
            if (grove) {
                var tree = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getOrThrow(TreeFeatures.CHERRY);
                tree.place(level, level.getChunkSource().getGenerator(), random, post);
            } else {
                int height = 2 + random.nextInt(7);
                for (int h = 0; h < height; ++h)
                    level.setBlock(post.above(h), (h == height - 2 ? light : pillar).defaultBlockState(), 2);
                level.setBlock(post.above(height), (hot ? Blocks.SOUL_LANTERN : Blocks.END_ROD).defaultBlockState(), 2);
            }
        }
    }
}
