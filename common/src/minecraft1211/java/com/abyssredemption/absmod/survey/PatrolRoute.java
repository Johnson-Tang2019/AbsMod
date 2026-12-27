package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** A run locks the first three distinct cardinal bearings, including the first weapon role at each. */
record PatrolRoute(BlockPos home, Map<Direction, Role> roles) {
    static final List<Direction> COMPASS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    static final int GOAL = 3;

    PatrolRoute {
        home = home.immutable();
        roles = Map.copyOf(roles);
    }

    private static long horizontal(BlockPos origin, BlockPos pos) {
        long x = (long) pos.getX() - origin.getX();
        long z = (long) pos.getZ() - origin.getZ();
        return x * x + z * z;
    }

    boolean atCamp(BlockPos player) {
        return player.distSqr(home) <= 3 * 3;
    }

    boolean tooFar(BlockPos player) {
        return horizontal(home, player) > 80 * 80;
    }

    @Nullable
    Direction bearing(BlockPos target) {
        long distance = horizontal(home, target);
        if (distance < 12 * 12 || distance > 64 * 64 || Math.abs((long) target.getY() - home.getY()) > 24) return null;
        int x = target.getX() - home.getX(), z = target.getZ() - home.getZ();
        if (Math.abs(x) >= Math.abs(z)) return x > 0 ? Direction.EAST : Direction.WEST;
        return z > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    boolean full() {
        return roles.size() >= GOAL;
    }

    PatrolRoute add(Direction direction, Role role) {
        if (full() || roles.containsKey(direction) || !COMPASS.contains(direction)) return this;
        var next = new EnumMap<Direction, Role>(Direction.class);
        next.putAll(roles);
        next.put(direction, role);
        return new PatrolRoute(home, next);
    }

    static int distinct(Map<Direction, Role> roles) {
        return roles.isEmpty() ? 0 : EnumSet.copyOf(roles.values()).size();
    }

    CompoundTag encode() {
        var tag = new CompoundTag();
        tag.putLong("home", home.asLong());
        roles.forEach((direction, role) -> tag.putString(direction.getName(), role.name().toLowerCase(Locale.ROOT)));
        return tag;
    }

    /** Refuse malformed or newer records instead of rewriting unknown fields. */
    @Nullable
    static PatrolRoute read(CompoundTag tag) {
        if (!tag.contains("home", Tag.TAG_LONG) || tag.size() > GOAL + 1) return null;
        var roles = new EnumMap<Direction, Role>(Direction.class);
        for (var direction : COMPASS) {
            var key = direction.getName();
            if (!tag.contains(key)) continue;
            String value = tag.getString(key);
            for (var role : Role.values()) {
                if (role.name().toLowerCase(Locale.ROOT).equals(value)) roles.put(direction, role);
            }
        }
        return roles.size() + 1 == tag.size() ? new PatrolRoute(BlockPos.of(tag.getLong("home")), roles) : null;
    }
}
