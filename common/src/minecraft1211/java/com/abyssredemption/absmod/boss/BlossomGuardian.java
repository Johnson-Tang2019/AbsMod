package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.GuardianZone.Circle;
import com.abyssredemption.absmod.boss.GuardianZone.Fan;
import com.abyssredemption.absmod.boss.GuardianZone.Lane;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Eight individually registered guardians. All attack state belongs to one encounter on the server. */
public final class BlossomGuardian extends GuardianEncounter {
    private final List<GuardianZone> zones = new ArrayList<>();
    private final Set<UUID> struck = new HashSet<>();
    private List<GuardianTechnique> combo;
    private int step;
    private GuardianTechnique move;
    private Vec3 chargeStart, previousMark, mark;
    private double chargeLength;

    private BlossomGuardian(EntityType<BlossomGuardian> type, Level level, GuardianKind kind) {
        super(type, level, kind);
    }

    public static EntityType<BlossomGuardian> create(GuardianKind kind) {
        if (kind.isHart()) throw new IllegalArgumentException("Use MoonveilHart.create()");
        return EntityType.Builder.<BlossomGuardian>of((type, world) -> new BlossomGuardian(type, world, kind), MobCategory.MISC)
                .sized(kind.width(), kind.height()).eyeHeight(kind.height() * .78F).noSave().fireImmune()
                .clientTrackingRange(9).updateInterval(1).build(kind.typeId().toString());
    }

    @SuppressWarnings("unchecked")
    public static EntityType<BlossomGuardian> type(GuardianKind kind) {
        if (kind.isHart()) throw new IllegalArgumentException("Use MoonveilHart.type()");
        return (EntityType<BlossomGuardian>) BuiltInRegistries.ENTITY_TYPE.get(kind.typeId());
    }

    public static AttributeSupplier.Builder attributes(GuardianKind kind) {
        return createMobAttributes().add(Attributes.MAX_HEALTH, kind.health()).add(Attributes.ARMOR, kind.tier())
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.FOLLOW_RANGE, 48)
                .add(Attributes.MOVEMENT_SPEED, .29);
    }

    // PROPOSED PvE settings. Later ranks shorten rests, but all follow-ups get a fresh warning.
    private int warningTicks() {
        int ticks = switch (move.stance) {
            case GATHER -> 31;
            case REAR -> 36;
            case STARFALL -> 42;
            default -> throw new IllegalStateException("Unexpected guardian windup");
        };
        return ticks - kind().tier() - (awakened() ? 4 : 0);
    }

    private float damage() {
        return 2.5F + kind().tier() + (move.stance == Stance.GATHER ? 0 : 1.5F) + (awakened() ? 1 : 0);
    }

    private void beginCombo(List<ServerPlayer> party) {
        var rotation = GuardianTechnique.rotation(kind(), awakened());
        combo = rotation.get(sequence++ % rotation.size());
        step = 0;
        beginMove(party);
    }

    private void completeMove(List<ServerPlayer> party) {
        if (++step < combo.size()) {
            beginMove(party);
        } else {
            enter(Stance.REST, 36 - kind().tier() * 2 - (awakened() ? 4 : 0), "rest");
            sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.35F);
        }
    }

    private void beginMove(List<ServerPlayer> party) {
        move = combo.get(step);
        zones.clear();
        struck.clear();
        // These follow-ups reuse the original geometry even when the target has moved.
        switch (move) {
            case WHEEL -> {
                direction = side();
                updateFacing();
            }
            case ROTATE -> {
                direction = direction.yRot((float) (Math.PI / 4));
                updateFacing();
            }
            case WAKE, RIPPLE, RING -> {}
            default -> {
                var target = party.get(turn++ % party.size());
                lock(target);
                previousMark = mark;
                mark = target.position();
            }
        }
        face();
        var origin = position();
        switch (move) {
            case LEAP, DASH -> prepareRush();
            case PULSE -> zones.add(new Circle(origin, 0, kind() == GuardianKind.BELL_HARE ? 3.25 : 4.5));
            case WINGS, WHEEL -> pairedLanes(1.2, 7, -2, 5);
            case FORK -> {
                for (int i = -1; i <= 1; ++i)
                    zones.add(new Lane(origin, origin, direction.yRot((float) (i * Math.PI / 6)), 12, .85));
            }
            case ECHO -> {
                zones.add(new Circle(mark, 0, 2.4));
                zones.add(new Circle(previousMark != null ? previousMark : origin, 0, 2.4));
            }
            case BREATH -> {
                boolean dragon = kind() == GuardianKind.ECLIPSE_DRAKE;
                zones.add(new Fan(origin, direction, dragon ? 10 : 7, Math.toRadians(dragon ? 65 : 55)));
            }
            case PINCER -> pairedLanes(1, 4.5, 0, 9);
            case STING -> zones.add(new Circle(mark, 0, 2.8));
            case RIPPLE -> zones.add(new Circle(mark, 2.8, 7.5));
            case WAKE -> zones.add(new Lane(chargeStart, chargeStart, direction, chargeLength, rushWidth() + .8));
            case RING -> zones.add(new Circle(origin, 2.8, 7.5));
            case RAILS -> {
                for (int i = -1; i <= 1; ++i)
                    zones.add(new Lane(origin, origin.add(side().scale(i * 4)).subtract(direction.scale(2)), direction, 16, 1));
            }
            case CROSS, ROTATE -> cross(mark, 7);
            case MIRROR -> {
                cross(mark, 6);
                cross(mark.add(side().scale(5)), 6);
            }
        }
        enter(move.stance, warningTicks(), move.message);
        telegraph(zones);
        if (duel != null) duel.warning(move);
        sound(SoundEvents.AMETHYST_BLOCK_CHIME, move.stance == Stance.STARFALL ? .7F : 1);
    }

    private Vec3 side() {
        return new Vec3(-direction.z, 0, direction.x);
    }

    private void pairedLanes(double gap, double edge, double start, double length) {
        var center = position().add(direction.scale(start));
        var offset = side().scale((edge + gap) * .5);
        double width = (edge - gap) * .5;
        zones.add(new Lane(position(), center.add(offset), direction, length, width));
        zones.add(new Lane(position(), center.subtract(offset), direction, length, width));
    }

    private void cross(Vec3 center, double reach) {
        zones.add(new Lane(center, center.subtract(direction.scale(reach)), direction, 2 * reach, .95));
        zones.add(new Lane(center, center.subtract(side().scale(reach)), side(), 2 * reach, .95));
    }

    private double rushWidth() {
        return kind().width() / 2 + .35;
    }

    private void prepareRush() {
        chargeStart = position();
        double gap = mark.subtract(chargeStart).horizontalDistance();
        boolean leap = move == GuardianTechnique.LEAP;
        double intended = leap ? Math.min(8, gap) : Math.min(14, gap + 1.25);
        int samples = Math.max(1, (int) Math.ceil(intended / .45));
        chargeLength = 0;
        for (int i = 1; i <= samples; ++i) {
            double distance = intended * i / samples;
            if (!clearStep(direction.scale(distance))) break;
            chargeLength = distance;
        }
        if (leap) zones.add(new Circle(chargeStart.add(direction.scale(chargeLength)), 0, 2.15));
        else zones.add(new Lane(chargeStart, chargeStart, direction, chargeLength, rushWidth()));
    }

    private void advanceRush(ServerLevel level, List<ServerPlayer> party) {
        // Re-check the entire stride for walls and gaps placed after the warning.
        double length = chargeLength / stanceDuration();
        for (int i = 1; i <= 3; ++i) {
            if (!clearStep(direction.scale(length * i / 3))) {
                finishRush(party);
                return;
            }
        }
        var before = position();
        move(MoverType.SELF, direction.scale(length));
        double moved = position().subtract(before).horizontalDistance();
        boolean leap = move == GuardianTechnique.LEAP;
        double lift = leap ? Math.sin(progress(0) * Math.PI) : .4;
        level.sendParticles(ParticleTypes.CHERRY_LEAVES, getX(), getY() + lift, getZ(), 4, .35, .15, .35, .03);
        if (!leap && moved > 0) {
            var segment = new Lane(before, before, direction, moved, rushWidth());
            for (var player : party) {
                if (!struck.contains(player.getUUID()) && segment.contains(player.position())
                        && strike(player, before, damage())) struck.add(player.getUUID());
            }
        }
        if (horizontalCollision || moved + .01 < length) {
            finishRush(party);
        } else if (stanceTicks() >= stanceDuration()) {
            if (leap && position().distanceToSqr(chargeStart.add(direction.scale(chargeLength))) < .25)
                impact(level, party);
            else finishRush(party);
        }
    }

    private void finishRush(List<ServerPlayer> party) {
        // The phoenix burns only the part of its trail that it actually traversed.
        chargeLength = position().subtract(chargeStart).horizontalDistance();
        if (chargeLength < .05 && step + 1 < combo.size() && combo.get(step + 1) == GuardianTechnique.WAKE)
            ++step;
        completeMove(party);
    }

    private void impact(ServerLevel level, List<ServerPlayer> party) {
        if (duel != null) duel.impact(move);
        enter(Stance.STOMP, 7, null);
        sound(SoundEvents.GOAT_RAM_IMPACT, .75F);
        MoonveilSigns.bloom(level, position());
        if (move.stance == Stance.STARFALL) MoonveilSigns.bloom(level, mark);
        for (var player : party) {
            for (var zone : zones) {
                // Crossings and overlapping marks resolve once per player, not once per shape.
                if (zone.contains(player.position()) && strike(player, zone.origin(), damage())) break;
            }
        }
    }

    @Override
    protected void tickCombat(ServerLevel level, List<ServerPlayer> party) {
        boolean ready = stanceTicks() >= stanceDuration();
        switch (stance()) {
            case IDLE, REST -> {
                if (ready) beginCombo(party);
            }
            case ASCEND -> {
                if (stanceTicks() % 2 == 1) MoonveilSigns.ascend(level, position(), progress(0));
                if (ready) beginCombo(party);
            }
            case GATHER, REAR, STARFALL -> {
                if (stance() == Stance.STARFALL && stanceTicks() % 5 == 1)
                    MoonveilSigns.star(level, mark, progress(0));
                if (ready) {
                    if (stance() == Stance.GATHER) {
                        enter(Stance.CHARGE, 10, null);
                        sound(SoundEvents.HORSE_GALLOP, 1.25F);
                    } else impact(level, party);
                }
            }
            case CHARGE -> advanceRush(level, party);
            case STOMP -> {
                if (ready) completeMove(party);
            }
        }
    }
}
