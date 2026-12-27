package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.client.animation.BladeChoreography.Cue;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.growth.BladeColor;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.network.BladeReleasePayload;
import com.abyssredemption.absmod.network.BladeSwingPayload;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** The observer fallback only covers hands without an authoritative blade action channel. */
public final class MeowSlashEffects {
    public static final int MAX_EFFECTS = 32;
    public static final double MAX_DISTANCE = 32.0;
    private final Map<UUID, SlashSwingTracker> swings = new HashMap<>();
    private final List<ActiveSlash> active = new ArrayList<>();
    private ClientLevel level;
    private long generation;

    private void sync(Minecraft client) {
        if (level != client.level || generation != BladeMotionPlayer.generation()) {
            level = client.level;
            generation = BladeMotionPlayer.generation();
            active.clear();
            swings.clear();
        }
    }

    public void tick(Minecraft client) {
        BladeMotionPlayer.tick(client);
        sync(client);
        if (level == null || client.isPaused()) return;
        long now = level.getGameTime();
        active.removeIf(effect -> effect.cue().age(now, 0) >= MeowSlashGeometry.lifetime(effect.style())
                || effect.cue().age(now, 0) < 0 || effect.owner() != null && !BladeMotionPlayer.active(effect.owner()));
        var present = new HashSet<UUID>();
        for (var player : level.players()) {
            var id = player.getUUID();
            present.add(id);
            if (player.swingingArm != InteractionHand.OFF_HAND
                    && (BladeCombatClient.isAvailable() || BladeMotionPlayer.active(id))
                    && player.getMainHandItem().getItem() instanceof MeowBladeItem) continue;
            var tracker = swings.computeIfAbsent(id, key -> new SlashSwingTracker());
            if (!tracker.update(player.swinging, player.swingTime) || player.isSpectator() || !player.isAlive()) continue;
            var hand = player.swingingArm == null ? InteractionHand.MAIN_HAND : player.swingingArm;
            if (!(player.getItemInHand(hand).getItem() instanceof MeowBladeItem blade)) continue;
            // Legacy visuals may advance even when culled. Confirmed actions never enter this sequence.
            var motion = tracker.takeMotion();
            var cue = new Cue(now, 0, 3.5F, (float) Math.toDegrees(motion.rollRadians(1)), 0);
            emit(client, player, blade, hand, cue, motion.direction(1), BladeSwingStyle.regular(blade.stage().route()),
                    null, BladeColor.ORIGINAL);
        }
        swings.keySet().retainAll(present);
    }

    public void release(BladeReleasePayload packet) {
        if (BladeMotionPlayer.release(packet)) active.removeIf(effect -> packet.playerId().equals(effect.owner()));
    }

    public void confirm(Minecraft client, BladeSwingPayload payload) {
        var cue = BladeMotionPlayer.accept(client, payload);
        if (cue == null) return;
        sync(client);
        var player = level.getPlayerByUUID(payload.playerId());
        if (player == null || !(player.getMainHandItem().getItem() instanceof MeowBladeItem blade)) return;
        // The pose driver already validated the main hand, route, sequence and attack ID.
        // Snapshot a resolved tone once. An overlapping slash keeps its own hue until it fades.
        BladeColor color = player == client.player && payload.style() == BladeSwingStyle.NORMAL
                ? BladeColorSelection.forForm(BladeColorSelection.current(client), payload.sequence())
                : BladeColor.ORIGINAL;
        emit(client, player, blade, InteractionHand.MAIN_HAND, cue, 1, payload.style(), payload.playerId(), color);
    }

    private void emit(Minecraft client, Player player, MeowBladeItem blade, InteractionHand hand,
                      Cue cue, int sweep, BladeSwingStyle style, UUID owner, BladeColor color) {
        if (client.getCameraEntity() == null
                || player.distanceToSqr(client.getCameraEntity()) > MAX_DISTANCE * MAX_DISTANCE) return;
        int direction = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        if (hand == InteractionHand.OFF_HAND) direction = -direction;
        Vec3 forward = player.getViewVector(1).normalize();
        double yaw = Math.toRadians(player.getYRot());
        Vec3 right = new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
        Vec3 up = forward.cross(right).normalize();
        double roll = Math.toRadians(cue.roll() * direction);
        Vec3 tiltedRight = right.scale(Math.cos(roll)).add(up.scale(Math.sin(roll)));
        Vec3 tiltedUp = up.scale(Math.cos(roll)).subtract(right.scale(Math.sin(roll)));
        Vec3 origin = player.getEyePosition().add(0, -.4, 0).add(forward.scale(.12));
        if (active.size() >= MAX_EFFECTS) active.removeFirst();
        active.add(new ActiveSlash(origin, tiltedRight, forward, tiltedUp, 1.20F + blade.stage().number() * .025F,
                direction * sweep, cue, style, owner, color));
    }

    public List<MeowSlashGeometry.Slash> extract(Vec3 camera, float partialTick) {
        if (BladeMotionPlayer.hideEffects || level == null || generation != BladeMotionPlayer.generation()) return List.of();
        List<MeowSlashGeometry.Slash> frame = new ArrayList<>();
        long now = level.getGameTime();
        for (var effect : active) {
            float age = effect.cue().age(now, partialTick);
            if (age >= 0 && age < MeowSlashGeometry.lifetime(effect.style())
                    && effect.origin().distanceToSqr(camera) <= MAX_DISTANCE * MAX_DISTANCE) {
                frame.add(new MeowSlashGeometry.Slash(effect.origin().subtract(camera), effect.right(),
                        effect.forward(), effect.up(), age, effect.scale(), effect.direction(), effect.style(),
                        effect.cue().strike(), effect.cue().rank(), effect.color()));
            }
        }
        return List.copyOf(frame);
    }

    private record ActiveSlash(Vec3 origin, Vec3 right, Vec3 forward, Vec3 up, float scale, int direction,
                               Cue cue, BladeSwingStyle style, UUID owner, BladeColor color) {}
}
