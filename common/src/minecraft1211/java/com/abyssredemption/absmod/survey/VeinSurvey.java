package com.abyssredemption.absmod.survey;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** An on-demand palette search. Only the approximate signal leaves this class. */
final class VeinSurvey {
    static final int RADIUS = 16;
    private static final int LIMIT = RADIUS * RADIUS;
    private static final String[] BEARINGS =
            {"south", "southeast", "east", "northeast", "north", "northwest", "west", "southwest"};

    private VeinSurvey() {}

    enum Target {
        AUTO(false),
        CHERRY(false, "cherry_ore"),
        ROSE(false, "rose_gold_ore"),
        OPAL(true, "dawn_opal_ore", "deepslate_dawn_opal_ore"),
        EMBER(true, "ember_silver_ore"),
        TIDE(true, "star_tide_ore");

        private final boolean naturalOnly;
        private final List<String> blocks;

        Target(boolean naturalOnly, String... blocks) {
            this.naturalOnly = naturalOnly;
            this.blocks = List.of(blocks);
        }

        String id() { return this == AUTO ? "auto" : blocks.getFirst(); }

        Component label() {
            return this == AUTO ? text("auto") : Component.translatable("block.absmod." + id());
        }

        void collect(Map<BlockState, Target> candidates) {
            for (var name : blocks) {
                var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", name));
                if (block.isEmpty()) continue;
                var definition = block.get().getStateDefinition();
                var natural = definition.getProperty("natural");
                // Legacy ores predate origin flags. New ores must explicitly prove natural generation.
                for (var state : definition.getPossibleStates()) {
                    if (!naturalOnly || natural instanceof BooleanProperty flag && state.getValue(flag))
                        candidates.put(state, this);
                }
            }
        }
    }

    private static final List<Target> SURFACE = List.of(Target.AUTO, Target.CHERRY, Target.ROSE, Target.OPAL);
    private static final List<Target> NETHER = List.of(Target.AUTO, Target.EMBER);
    private static final List<Target> END = List.of(Target.AUTO, Target.TIDE);

    static List<Target> modes(Level level) {
        if (level.dimension() == Level.OVERWORLD) return SURFACE;
        if (level.dimension() == Level.NETHER) return NETHER;
        if (level.dimension() == Level.END) return END;
        return List.of();
    }

    static MutableComponent text(String name, Object... args) {
        return Component.translatable("survey.absmod.lens." + name, args);
    }

    record Signal(Target ore, BlockPos position, String bearing, String elevation, String distance) {
        Component describe() {
            return text("signal", ore.label(), text(bearing), text(elevation), text(distance));
        }
    }

    private static Signal describe(BlockPos origin, Target ore, int dx, int dy, int dz) {
        int horizontal = dx * dx + dz * dz;
        int octant = Math.floorMod((int) Math.round(Math.atan2(dx, dz) * 4 / Math.PI), 8);
        int squared = horizontal + dy * dy;
        int tolerance = horizontal == 0 ? 0 : 2;
        return new Signal(ore, origin.offset(dx, dy, dz).immutable(), horizontal == 0 ? "here" : BEARINGS[octant],
                dy > tolerance ? "above" : dy < -tolerance ? "below" : "level",
                squared <= 25 ? "near" : squared <= 100 ? "middle" : "far");
    }

    static Signal nearest(ServerLevel level, BlockPos origin, Target target) {
        var states = new IdentityHashMap<BlockState, Target>();
        for (var ore : modes(level)) if (target == Target.AUTO || ore == target) ore.collect(states);
        if (states.isEmpty()) return null;
        Predicate<BlockState> possible = states::containsKey;
        int x0 = origin.getX(), y0 = origin.getY(), z0 = origin.getZ();
        int bottom = Math.max(level.getMinBuildHeight(), y0 - RADIUS);
        int top = Math.min(level.getMaxBuildHeight() - 1, y0 + RADIUS);
        var border = level.getWorldBorder();
        var probe = new BlockPos.MutableBlockPos();
        int nearest = LIMIT + 1, dx = 0, dy = 0, dz = 0;
        Target ore = null;
        // At most 3 x 3 chunk lookups. Never call Level.getBlockState on a missing or unloading chunk.
        for (int cx = SectionPos.blockToSectionCoord(x0 - RADIUS); cx <= SectionPos.blockToSectionCoord(x0 + RADIUS); ++cx) {
            int minX = Math.max(cx * 16, x0 - RADIUS), maxX = Math.min(cx * 16 + 15, x0 + RADIUS);
            for (int cz = SectionPos.blockToSectionCoord(z0 - RADIUS); cz <= SectionPos.blockToSectionCoord(z0 + RADIUS); ++cz) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null || !chunk.getFullStatus().isOrAfter(FullChunkStatus.FULL)) continue;
                int minZ = Math.max(cz * 16, z0 - RADIUS), maxZ = Math.min(cz * 16 + 15, z0 + RADIUS);
                for (int sy = SectionPos.blockToSectionCoord(bottom); sy <= SectionPos.blockToSectionCoord(top); ++sy) {
                    var section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                    if (section.hasOnlyAir() || !section.maybeHas(possible)) continue;
                    for (int y = Math.max(bottom, sy * 16); y <= Math.min(top, sy * 16 + 15); ++y) {
                        int vertical = (y - y0) * (y - y0);
                        if (vertical >= nearest) continue;
                        for (int z = minZ; z <= maxZ; ++z) {
                            int line = vertical + (z - z0) * (z - z0);
                            if (line >= nearest) continue;
                            for (int x = minX; x <= maxX; ++x) {
                                int distance = line + (x - x0) * (x - x0);
                                if (distance >= nearest) continue;
                                var candidate = states.get(section.getBlockState(x & 15, y & 15, z & 15));
                                if (candidate == null || !border.isWithinBounds(probe.set(x, y, z))) continue;
                                nearest = distance;
                                ore = candidate;
                                dx = x - x0;
                                dy = y - y0;
                                dz = z - z0;
                            }
                        }
                    }
                }
            }
        }
        return ore == null ? null : describe(origin, ore, dx, dy, dz);
    }
}
