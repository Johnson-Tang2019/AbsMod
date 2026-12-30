package com.abyssredemption.absmod.boss;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The fourth trial retains its own charge, hoof wave and party-wide starfall rotation. */
public final class MoonveilHart extends GuardianEncounter {
    public enum Stance { IDLE, GATHER, CHARGE, REAR, STOMP, ASCEND, STARFALL, REST }

    private static final ResourceLocation ID = ResourceLocation.parse("absmod:moonveil_hart");
    // PROPOSED PvE settings. Warning geometry and actual hit tests use the same distances.
    private static final double CHARGE_WIDTH = 1.25, INNER = 1.9, OUTER = 6, STAR_RADIUS = 2.5;
    private static final int CHARGE_TICKS = 10;
    private final Set<UUID> struck = new HashSet<>();
    private final List<Vec3> stars = new ArrayList<>();
    private double chargeLength;

    public MoonveilHart(EntityType<? extends MoonveilHart> type, Level level) {
        super(type, level, GuardianKind.MOONVEIL_HART);
    }

    public static EntityType<MoonveilHart> create() {
        return EntityType.Builder.of(MoonveilHart::new, MobCategory.MISC)
                .sized(1.6F, 2.6F).eyeHeight(2.1F).noSave().fireImmune()
                .clientTrackingRange(9).updateInterval(1).build(ID.toString());
    }

    @SuppressWarnings("unchecked")
    public static EntityType<MoonveilHart> type() {
        return (EntityType<MoonveilHart>) BuiltInRegistries.ENTITY_TYPE.get(ID);
    }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 320).add(Attributes.ARMOR, 4)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.FOLLOW_RANGE, 48)
                .add(Attributes.MOVEMENT_SPEED, .29);
    }

    private void recover() {
        enter(Stance.REST, awakened() ? 20 : 28, "rest");
        sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.35F);
    }

    private void choose(List<ServerPlayer> party) {
        var target = party.get(turn++ % party.size());
        lock(target);
        face();
        int move = sequence++ % (awakened() ? 3 : 2);
        if (awakened() && move == 0) {
            stars.clear();
            for (var player : party) stars.add(player.position());
            enter(Stance.STARFALL, 38, "starfall");
            telegraph(stars.stream().<GuardianZone>map(center ->
                    new GuardianZone.Circle(center, 0, STAR_RADIUS)).toList());
            if (duel != null) duel.stars();
            sound(SoundEvents.AMETHYST_BLOCK_CHIME, .75F);
        } else if (move == (awakened() ? 2 : 1)) {
            enter(Stance.REAR, awakened() ? 24 : 32, "rear");
            telegraph(List.of(new GuardianZone.Circle(position(), INNER, OUTER)));
            sound(SoundEvents.HORSE_GALLOP, .7F);
        } else {
            double gap = target.position().subtract(position()).horizontalDistance();
            chargeLength = Math.min(12, gap + 1);
            // Announce only a lane that the body fits through. Recheck each step in case a wall is added.
            for (int i = 1; i <= CHARGE_TICKS; ++i) {
                if (!clearStep(direction.scale(chargeLength * i / CHARGE_TICKS))) {
                    chargeLength *= (i - 1.0) / CHARGE_TICKS;
                    break;
                }
            }
            struck.clear();
            enter(Stance.GATHER, awakened() ? 20 : 26, "gather");
            if (chargeLength > 0) {
                // The hart checks a swept disk, including both round end caps.
                telegraph(List.of(new GuardianZone.Lane(position(), position(), direction, chargeLength, CHARGE_WIDTH),
                        new GuardianZone.Fan(position(), direction.scale(-1), CHARGE_WIDTH, Math.PI / 2),
                        new GuardianZone.Fan(position().add(direction.scale(chargeLength)), direction, CHARGE_WIDTH, Math.PI / 2)));
            }
            sound(SoundEvents.AMETHYST_BLOCK_CHIME, .9F);
        }
    }

    private void charge(ServerLevel level, List<ServerPlayer> party) {
        var step = direction.scale(chargeLength / CHARGE_TICKS);
        if (chargeLength == 0 || !clearStep(step)) {
            recover();
            return;
        }
        var before = position();
        move(MoverType.SELF, step);
        var segment = position().subtract(before);
        if (stanceTicks() % 2 == 0) {
            level.sendParticles(ParticleTypes.CHERRY_LEAVES,
                    getX(), getY() + .6, getZ(), 7, .45, .2, .45, .035);
        }
        // Test the swept segment, so short steps and fast movement share one hit budget per player.
        for (var player : party) {
            if (struck.contains(player.getUUID())) continue;
            var delta = player.position().subtract(before);
            var horizontal = delta.multiply(1, 0, 1);
            double along = Mth.clamp(horizontal.dot(direction), 0, segment.horizontalDistance());
            if (horizontal.subtract(direction.scale(along)).lengthSqr() <= CHARGE_WIDTH * CHARGE_WIDTH
                    && strike(player, position(), 7)) struck.add(player.getUUID());
        }
        if (stanceTicks() >= stanceDuration() || horizontalCollision) recover();
    }

    private void stomp(ServerLevel level, List<ServerPlayer> party) {
        enter(Stance.STOMP, 8, null);
        sound(SoundEvents.GOAT_RAM_IMPACT, .69F);
        MoonveilSigns.bloom(level, position());
        for (var player : party) {
            double distance = player.position().subtract(position()).horizontalDistanceSqr();
            if (distance >= INNER*INNER && distance <= OUTER*OUTER) strike(player, position(), 9);
        }
    }

    private void starfall(ServerLevel level, List<ServerPlayer> party) {
        for (var center : stars) MoonveilSigns.bloom(level, center);
        for (var player : party) {
            for (var center : stars) {
                var relative = player.position().subtract(center);
                if (relative.horizontalDistanceSqr() <= STAR_RADIUS * STAR_RADIUS && strike(player, center, 10)) break;
            }
        }
        sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.7F);
        if (duel != null) duel.landed();
        stars.clear();
        recover();
    }

    @Override
    protected void tickCombat(ServerLevel level, List<ServerPlayer> party) {
        int age = stanceTicks();
        int remaining = stanceDuration() - age;
        switch (stance()) {
            case IDLE, REST -> {
                if (remaining <= 0) choose(party);
            }
            case GATHER -> {
                if (remaining <= 0) {
                    enter(Stance.CHARGE, CHARGE_TICKS, null);
                    sound(SoundEvents.HORSE_GALLOP, 1.3F);
                }
            }
            case CHARGE -> charge(level, party);
            case REAR -> {
                if (remaining <= 0) stomp(level, party);
            }
            case STOMP -> {
                if (remaining <= 0) recover();
            }
            case ASCEND -> {
                if (age % 2 == 1) MoonveilSigns.ascend(level, position(), progress(0));
                if (remaining <= 0) choose(party);
            }
            case STARFALL -> {
                if (age % 4 == 1) {
                    for (var center : stars) MoonveilSigns.star(level, center, progress(0));
                }
                if (remaining <= 0) starfall(level, party);
            }
        }
    }
}
