package com.abyssredemption.absmod.combat;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.network.RelayCue;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;

/** A short, personal opportunity to switch roles. This never schedules another hit or an item grant. */
public final class BlossomRelay {
    public enum Role { BLADE, BOW, STAFF, GUN }

    private record Mark(UUID target, ResourceLocation dimension, Role role, long tick, long ready) {}

    private static final Map<ServerPlayer, Mark> MARKS = new WeakHashMap<>();
    public static final int WINDOW = 80;
    public static final int RECOVERY = 100;
    private static BiConsumer<ServerPlayer, RelayCue> feedback = (player, cue) -> {};

    private BlossomRelay() {}

    public static void bindFeedback(BiConsumer<ServerPlayer, RelayCue> sender) {
        feedback = java.util.Objects.requireNonNull(sender);
    }

    private static int recordRole(ServerPlayer player, Role role) {
        if (!Expedition.eligible(player)) return 0;
        var tracker = player.getAdvancements();
        var advancement = player.server.getAdvancements().get(
                ResourceLocation.fromNamespaceAndPath("absmod", "progression/feedback/relay"));
        if (advancement == null || tracker.getOrStartProgress(advancement).isDone()) return 0;
        tracker.award(advancement, role.name().toLowerCase(Locale.ROOT));
        int count = 0;
        // The six pair requirements mean any three of the four criteria satisfy the advancement.
        for (var ignored : tracker.getOrStartProgress(advancement).getCompletedCriteria()) count++;
        return count;
    }

    public static void clear(ServerPlayer player) {
        MARKS.remove(player);
    }

    public static void hit(ServerPlayer owner, Entity target, Role role) {
        if (!(target instanceof LivingEntity enemy) || !(enemy instanceof Enemy)
                || owner.isSpectator() || !owner.isAlive() || owner.level() != target.level()
                || owner.level().dimension() == CherryArena.DIMENSION || owner.isAlliedTo(target)
                || target.isAlliedTo(owner)) return;
        var level = owner.serverLevel();
        long now = level.getGameTime();
        var dimension = level.dimension().location();
        var mark = MARKS.get(owner);
        if (mark != null && now < mark.ready) return;
        if (mark == null || mark.role == role || !mark.dimension.equals(dimension)
                || now - mark.tick > WINDOW || !mark.target.equals(enemy.getUUID())) {
            MARKS.put(owner, new Mark(enemy.getUUID(), dimension, role, now, now));
            feedback.accept(owner, new RelayCue(owner.getId(), dimension, now, enemy.getId(), enemy.getUUID(), role, false));
            return;
        }
        MARKS.put(owner, new Mark(enemy.getUUID(), dimension, role, now, now + RECOVERY));
        String effect = switch (role) {
            case BLADE -> {
                owner.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 40, 0, false, false));
                yield "guard";
            }
            case BOW -> {
                enemy.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, false, false), owner);
                enemy.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, false, false), owner);
                yield "pin";
            }
            case STAFF -> {
                owner.heal(2F);
                yield "mend";
            }
            case GUN -> {
                owner.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 50, 0, false, false));
                yield "stride";
            }
        };
        level.sendParticles(ParticleTypes.CHERRY_LEAVES, enemy.getX(), enemy.getY(.7), enemy.getZ(),
                12, .5, .25, .5, .035);
        level.playSound(null, enemy.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .72F, 1.55F);
        BladeAdvancements.award(owner, "blossom_relay");
        int count = recordRole(owner, role);
        var text = Component.translatable("arsenal.absmod.relay." + effect);
        owner.displayClientMessage(count == 0 ? text : Component.translatable("feedback.absmod.progress", text, count), true);
        feedback.accept(owner, new RelayCue(owner.getId(), dimension, now, enemy.getId(), enemy.getUUID(), role, true));
    }
}
