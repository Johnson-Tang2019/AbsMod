package test.local.absfield;

import static test.local.absfield.NaturalTrekField.check;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Find one sampled opal with a safe approach and an unambiguous nearest signal. */
record SurveyTunnel(BlockPos target, Direction outward, String block, List<Sample> preserved) {
    static final int LENGTH = 32;
    private static final Set<String> OPAL = Set.of("dawn_opal_ore", "deepslate_dawn_opal_ore");

    record Sample(BlockPos pos, String id, String natural) {
        boolean matches(ServerLevel level) {
            var state = level.getBlockState(pos);
            var flag = state.getBlock().getStateDefinition().getProperty("natural");
            return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("absmod:" + id)
                    && (natural.equals("-") ? flag == null : natural.equals("true") && flag != null
                    && Boolean.TRUE.equals(state.getValues().get(flag)));
        }
    }

    BlockPos home() { return target.relative(outward, LENGTH); }

    double distance(Vec3 feet) {
        return feet.subtract(Vec3.atBottomCenterOf(target)).dot(Vec3.atLowerCornerOf(outward.getNormal()));
    }

    private static boolean host(BlockState state) {
        return state.isAir() || state.is(Blocks.STONE) || state.is(Blocks.DEEPSLATE)
                || state.is(Blocks.GRANITE) || state.is(Blocks.ANDESITE) || state.is(Blocks.DIORITE) || state.is(Blocks.TUFF);
    }

    private static boolean safe(ServerLevel level, BlockPos base) {
        var floor = level.getBlockState(base.below());
        if (!floor.isCollisionShapeFullBlock(level, base.below()) || !floor.getFluidState().isEmpty()
                || floor.getBlock() instanceof FallingBlock || floor.is(Blocks.MAGMA_BLOCK)) return false;
        for (int y = 0; y <= 1; ++y) {
            var cell = base.above(y);
            for (var d : Direction.values()) {
                var neighbor = level.getBlockState(cell.relative(d));
                if (!neighbor.getFluidState().isEmpty() || neighbor.is(Blocks.FIRE)
                        || d == Direction.UP && neighbor.getBlock() instanceof FallingBlock) return false;
            }
        }
        return true;
    }

    private static boolean surveyed(Set<ChunkPos> chunks, BlockPos lo, BlockPos hi, int margin) {
        for (int x = (Math.min(lo.getX(), hi.getX()) - margin) >> 4;
                x <= (Math.max(lo.getX(), hi.getX()) + margin) >> 4; ++x) {
            for (int z = (Math.min(lo.getZ(), hi.getZ()) - margin) >> 4;
                    z <= (Math.max(lo.getZ(), hi.getZ()) + margin) >> 4; ++z) {
                if (!chunks.contains(new ChunkPos(x, z))) return false;
            }
        }
        return true;
    }

    boolean near(BlockPos pos) {
        var end = home();
        return pos.getX() >= Math.min(target.getX(), end.getX()) - 16
                && pos.getX() <= Math.max(target.getX(), end.getX()) + 16
                && pos.getZ() >= Math.min(target.getZ(), end.getZ()) - 16
                && pos.getZ() <= Math.max(target.getZ(), end.getZ()) + 16
                && Math.abs(pos.getY() - target.getY()) <= 16;
    }

    private boolean clearPath(ServerLevel level) {
        if (!safe(level, target)) return false;
        for (int i = 1; i <= LENGTH; ++i) {
            var cell = target.relative(outward, i);
            if (!host(level.getBlockState(cell)) || !host(level.getBlockState(cell.above())) || !safe(level, cell)) return false;
        }
        return true;
    }

    private boolean unique() {
        for (int distance = 6; distance <= 8; ++distance) {
            var scanner = target.relative(outward, distance);
            for (var sample : preserved) {
                if (!sample.pos.equals(target) && sample.pos.distSqr(scanner) <= distance * distance) return false;
            }
        }
        return true;
    }

    static SurveyTunnel prepare(ServerLevel level) throws IOException {
        var samples = new ArrayList<Sample>();
        var chunks = new HashSet<ChunkPos>();
        for (var line : Files.readAllLines(Path.of("ore-plan.tsv"))) {
            String[] row = line.split("\t");
            if (row[0].equals("overworld")) chunks.add(new ChunkPos(Integer.parseInt(row[1]), Integer.parseInt(row[2])));
        }
        for (var line : Files.readAllLines(Path.of("samples.tsv"))) {
            String[] row = line.split("\t");
            if (!row[0].equals("overworld")) continue;
            var pos = new BlockPos(Integer.parseInt(row[1]), Integer.parseInt(row[2]), Integer.parseInt(row[3]));
            check(chunks.contains(new ChunkPos(pos)), "Unsurveyed ore " + pos);
            samples.add(new Sample(pos, row[4], row[6]));
        }
        for (String ore : List.of("dawn_opal_ore", "deepslate_dawn_opal_ore")) for (var sample : samples) {
            if (!ore.equals(sample.id) || !sample.natural.equals("true")) continue;
            for (var side : Direction.Plane.HORIZONTAL) {
                var path = new SurveyTunnel(sample.pos, side, sample.id, new ArrayList<>());
                if (!surveyed(chunks, path.target, path.home(), 1)
                        || !surveyed(chunks, path.target.relative(side, 6), path.target.relative(side, 8), 16)) continue;
                for (var neighbor : samples) if (path.near(neighbor.pos)) path.preserved.add(neighbor);
                if (!path.unique() || path.preserved.stream().noneMatch(n -> OPAL.contains(n.id)
                        && n.pos.distSqr(sample.pos) > 0 && n.pos.distSqr(sample.pos) <= 25)) continue;
                if (!path.clearPath(level)) continue;
                path.inspect(level, false);
                int cleared = 0;
                for (int i = 1; i <= LENGTH; ++i) for (int y = 0; y < 2; ++y) {
                    var cell = sample.pos.relative(side, i).above(y);
                    var state = level.getBlockState(cell);
                    check(host(state), "Refusing to clear " + state);
                    if (!state.isAir()) {
                        check(level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState()), "Blocked route " + cell);
                        ++cleared;
                    }
                }
                path.inspect(level, false);
                check(path.clearPath(level), "Route became unsafe");
                System.out.println("TREK_NATURAL_SITE " + ore + " at=" + sample.pos.toShortString()
                        + " outward=" + side.getName() + " length=" + LENGTH + " cleared=" + cleared
                        + " tracked=" + path.preserved.size());
                return path;
            }
        }
        throw new AssertionError("No safe path to a sampled opal. Use another complete radius-two or larger survey.");
    }

    void inspect(ServerLevel level, boolean mined) throws IOException {
        var rows = new StringBuilder("x\ty\tz\tblock\tnatural\tafter\n");
        for (var sample : preserved) {
            var pos = sample.pos;
            boolean removed = mined && pos.equals(target);
            check(removed ? level.getBlockState(pos).isAir() : sample.matches(level), "Changed sample " + sample);
            if (mined) rows.append(pos.getX()).append('\t').append(pos.getY()).append('\t').append(pos.getZ())
                    .append('\t').append(sample.id).append('\t').append(sample.natural).append('\t')
                    .append(removed ? "mined" : "intact").append('\n');
        }
        if (mined) Files.writeString(Path.of("ore-retention.tsv"), rows);
    }
}
