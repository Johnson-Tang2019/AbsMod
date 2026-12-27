package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.animation.BladeChoreography.Cue;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Transform;
import com.abyssredemption.absmod.combat.BladeTiming;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.network.BladeReleasePayload;
import com.abyssredemption.absmod.network.BladeWindupPayload;
import com.abyssredemption.absmod.network.BladeSwingPayload;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulReference;
import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/** Per-player latest authorized animation. The attack history is independent of the resource pack. */
public final class BladeMotionPlayer {
    private static final Map<UUID, Playback> ACTIVE = new HashMap<>();
    private static final Map<UUID, Windup> WINDUPS = new HashMap<>();
    private static final LinkedHashSet<UUID> SEEN = new LinkedHashSet<>();
    private static Object level;
    private static BladeMotionPreset preset;
    private static long generation;
    public static boolean hideEffects;

    private record Playback(UUID attackId, long sequence, Cue cue, float interval, BladeSwingStyle style, HeldBlade hand,
                            Pose previous) {}

    private record Windup(HeldBlade hand, long received, int remaining) {
        int ticksLeft(Player player) {
            long elapsed = player.level().getGameTime() - received;
            // Allow a delayed impact or cancellation two ticks to reach the viewer before timing out.
            if (elapsed < 0 || elapsed > remaining + 2 || !hand.matches(player)) return 0;
            return Math.max(1, remaining - (int) elapsed);
        }
    }

    private record HeldBlade(MeowBladeItem blade, int slot, HumanoidArm arm, BladeSoulReference soul, UUID weaponId) {
        static HeldBlade capture(Player player, MeowBladeItem blade, boolean local) {
            var stack = player.getMainHandItem();
            var history = stack.get(WeaponMastery.COMPONENT);
            return new HeldBlade(blade, local ? player.getInventory().selected : -1, player.getMainArm(),
                    stack.get(BladeSoulComponents.REFERENCE), history == null ? null : history.id());
        }

        boolean matches(Player player) {
            var stack = player.getMainHandItem();
            if (player.getMainArm() != arm || stack.getItem() != blade
                    || slot >= 0 && slot != player.getInventory().selected
                    || soul != null && !soul.equals(stack.get(BladeSoulComponents.REFERENCE))) return false;
            var history = stack.get(WeaponMastery.COMPONENT);
            return weaponId == null || history != null && weaponId.equals(history.id());
        }
    }

    private BladeMotionPlayer() {}

    public static boolean isReady() { return preset != null; }
    public static long generation() { return generation; }
    public static boolean active(UUID owner) { return ACTIVE.containsKey(owner); }

    /** The local item renderer may join an existing normal cut. Do not advance or allocate another cue. */
    static Cue lightCue(Player player) {
        var active = ACTIVE.get(player.getUUID());
        return active != null && !active.style.isHeavy() && active.hand.matches(player) ? active.cue : null;
    }

    /** Check the existing animation only. An idle pose can outlive its playback record. */
    public static boolean heavyPose(Player player) {
        var active = ACTIVE.get(player.getUUID());
        return active != null && active.style.isHeavy() && active.hand.matches(player)
                || BladeCombatClient.motionStatus(Minecraft.getInstance()).windupTicks() > 0;
    }

    private static boolean locallyBlocked(Player player) {
        var client = Minecraft.getInstance();
        return player == client.player && (client.screen != null || client.gameMode == null
                || client.gameMode.isDestroying());
    }

    public static void reload(ResourceManager resources) {
        resetPlayback();
        try {
            preset = BladeMotionPreset.load(resources);
        } catch (Exception e) {
            preset = null;
            LogUtils.getLogger().error("Could not load slashblade_baseline, custom motion disabled", e);
        }
    }

    private static void resetPlayback() {
        ACTIVE.clear();
        WINDUPS.clear();
        FinisherMotion.clear();
        generation++;
    }

    private static void syncLevel(Minecraft client) {
        if (level == client.level) return;
        level = client.level;
        resetPlayback();
        SEEN.clear();
    }

    public static void tick(Minecraft client) {
        syncLevel(client);
        if (client.level == null) return;
        FinisherMotion.tick(client);
        WINDUPS.entrySet().removeIf(entry -> {
            var player = client.level.getPlayerByUUID(entry.getKey());
            return player == null || !eligible(player) || entry.getValue().ticksLeft(player) == 0;
        });
        ACTIVE.entrySet().removeIf(entry -> {
            var player = client.level.getPlayerByUUID(entry.getKey());
            if (player == null || !eligible(player) || !entry.getValue().hand.matches(player)) return true;
            float age = entry.getValue().cue.age(client.level.getGameTime(), 0);
            return age < 0 || age > 50;
        });
    }

    private static boolean eligible(Player player) {
        return player.isAlive() && !player.isSpectator() && !player.isUsingItem()
                && !player.isSleeping() && !locallyBlocked(player);
    }

    /** Anticipation is separate from the attack history, including when a heavy strike is interrupted. */
    public static void observeWindup(Minecraft client, BladeWindupPayload packet) {
        syncLevel(client);
        if (client.level == null || !client.level.dimension().location().equals(packet.origin().dimension())) return;
        var id = packet.playerId();
        if (packet.remaining() == 0) {
            WINDUPS.remove(id);
            return;
        }
        var player = client.level.getPlayerByUUID(id);
        long now = client.level.getGameTime();
        if (player == null || player == client.player || !eligible(player)
                || packet.remaining() < 1 || packet.remaining() > BladeTiming.WINDUP_TICKS || WINDUPS.containsKey(id)
                || packet.tick() < now - 18 || packet.tick() > now + 18
                || !(player.getMainHandItem().getItem() instanceof MeowBladeItem blade)
                || blade.stage().route() != BladeRoute.DARK || !packet.origin().matches(player, false)) return;
        int remaining = packet.remaining() - Math.clamp(now - packet.tick(), 0, 2);
        WINDUPS.put(id, new Windup(HeldBlade.capture(player, blade, false), now, Math.max(1, remaining)));
    }

    /** A late release may end the old blade, never the next authorized attack. */
    public static boolean release(BladeReleasePayload packet) {
        var active = ACTIVE.get(packet.playerId());
        return active != null && active.attackId.equals(packet.attackId()) && ACTIVE.remove(packet.playerId(), active);
    }

    public static boolean confirm(Minecraft client, BladeSwingPayload packet) {
        return accept(client, packet) != null;
    }

    /** Return the very same timing snapshot to the world-space trail. Never resample a legacy swing here. */
    public static Cue accept(Minecraft client, BladeSwingPayload packet) {
        syncLevel(client);
        if (client.level == null || !Float.isFinite(packet.intervalTicks()) || packet.intervalTicks() <= 0
                || packet.sequence() < 1 || !SEEN.add(packet.attackId())) return null;
        if (SEEN.size() > 512) SEEN.removeFirst();
        var player = client.level.getPlayerByUUID(packet.playerId());
        if (player == null || !eligible(player)) return null;
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof MeowBladeItem blade)
                || !packet.style().matches(blade.stage().route())
                || !packet.origin().matches(player, player == client.player)) return null;
        var old = ACTIVE.get(packet.playerId());
        if (old != null && packet.sequence() <= old.sequence) return null;
        long now = client.level.getGameTime();
        if (packet.startedTick() < now - 18 || packet.startedTick() > now + 18) return null;
        float roll = packet.style().isHeavy() ? HeavyBladeMotion.EFFECT_ROLL
                : preset != null ? preset.roll(packet.sequence()) : -10;
        var cue = BladeChoreography.cue(now, packet.startedTick(), packet.intervalTicks(), roll,
                packet.origin().rank(), packet.style());
        var previous = pose(player, 0);
        WINDUPS.remove(packet.playerId());
        ACTIVE.put(packet.playerId(), new Playback(packet.attackId(), packet.sequence(), cue, packet.intervalTicks(), packet.style(),
                HeldBlade.capture(player, blade, player == client.player), previous));
        return cue;
    }

    public static Pose pose(Player player, float partial) {
        if (preset == null || player.level() != level || !eligible(player)) return null;
        partial = Math.clamp(partial, 0, 1);
        var finisher = FinisherMotion.pose(player, partial);
        if (finisher != null) return finisher;
        var active = ACTIVE.get(player.getUUID());
        if (active != null && !active.hand.matches(player)) active = null;
        var client = Minecraft.getInstance();
        var windup = WINDUPS.get(player.getUUID());
        int remaining = player == client.player ? BladeCombatClient.motionStatus(client).windupTicks()
                : windup == null ? 0 : windup.ticksLeft(player);
        if (remaining > 0 && (active == null || !active.style.isHeavy())) {
            return BladeChoreography.windup(remaining, partial, WeaponMastery.read(player.getMainHandItem()).rank());
        }
        if (active == null) return null;
        float elapsed = active.cue.age(player.level().getGameTime(), partial);
        if (elapsed < 0 || elapsed > 50) return null;
        var sample = active.style.isHeavy() ? HeavyBladeMotion.sample(elapsed)
                : preset.sample(active.sequence, elapsed, active.interval);
        if (sample.weight() <= 0) return null;
        var pose = BladeChoreography.retarget(sample, active.cue, elapsed);
        float transition = Math.min(.85F, .31F * active.cue.strike());
        if (elapsed >= transition) return pose;
        float blend = elapsed / transition;
        var previous = active.previous;
        if (previous == null) return new Pose(pose.bones(), .27F + .73F * blend, pose.effectRoll());
        Map<String, Transform> bones = new HashMap<>();
        for (var entry : pose.bones().entrySet()) {
            var from = previous.bone(entry.getKey());
            bones.put(entry.getKey(), from == null ? entry.getValue() : from.blend(entry.getValue(), blend));
        }
        return new Pose(Map.copyOf(bones), previous.weight() + (1 - previous.weight()) * blend, pose.effectRoll());
    }
}
