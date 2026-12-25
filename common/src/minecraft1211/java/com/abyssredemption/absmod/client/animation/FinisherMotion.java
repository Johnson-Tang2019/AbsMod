package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.network.FinisherPayload;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** A short rising cut, reverse cut and recovery, entirely visual. */
public final class FinisherMotion {
    private record Cut(long start, Item weapon, Vec3 origin, Vec3 across) {}
    private static final Map<UUID, Cut> CUTS = new HashMap<>();
    private static final DustParticleOptions PINK = new DustParticleOptions(new Vector3f(1, .68F, .83F), 1.25F);
    private static final DustParticleOptions PEARL = new DustParticleOptions(new Vector3f(1, .92F, .95F), .85F);

    private FinisherMotion() {}

    public static void begin(FinisherPayload payload) {
        var level = Minecraft.getInstance().level;
        if (level == null || level.dimension() != CherryArena.DIMENSION) return;
        var player = level.getPlayerByUUID(payload.player());
        if (player == null) return;
        var view = player.getLookAngle();
        var across = new Vec3(view.z, 0, -view.x).normalize();
        CUTS.put(payload.player(), new Cut(level.getGameTime(), player.getMainHandItem().getItem(), payload.target(), across));
    }

    static void clear() { CUTS.clear(); }

    static void tick(Minecraft client) {
        var level = client.level;
        CUTS.entrySet().removeIf(entry -> {
            var cut = entry.getValue();
            var player = level.getPlayerByUUID(entry.getKey());
            int age = (int)(level.getGameTime() - cut.start);
            if (age < 0 || age >= 16 || player == null || !player.isAlive() || player.getMainHandItem().getItem() != cut.weapon) return true;
            if (age < 10) {
                for (int point = 0; point < 9; point++) {
                    double t = ((age % 5) + point / 9.0) / 5;
                    double x = (2*t - 1) * (age < 5 ? 1 : -1);
                    Vec3 pos = cut.origin.add(cut.across.scale(1.45*x)).add(0, (t-.5)*2.25, 0);
                    level.addParticle(point % 2 == 0 ? PINK : PEARL, pos.x, pos.y, pos.z, 0, .01, 0);
                }
            } else if (age == 10) {
                for (int i = 0; i < 24; i++) {
                    double angle = i * Math.PI / 12;
                    level.addParticle(ParticleTypes.CHERRY_LEAVES, cut.origin.x, cut.origin.y, cut.origin.z,
                            Math.cos(angle)*.22, .09, Math.sin(angle)*.22);
                }
            }
            return false;
        });
    }

    public static boolean playing(Player player) { return CUTS.containsKey(player.getUUID()); }

    static BladeMotionPreset.Pose pose(Player player, float partial) {
        var cut = CUTS.get(player.getUUID());
        if (cut == null || player.getMainHandItem().getItem() != cut.weapon) return null;
        float age = player.level().getGameTime() - cut.start + partial;
        if (age < 0 || age >= 16) return null;
        float angle = (float)Math.cos(Math.PI * Math.min(10, age) / 5);
        float weight = Math.min(1, (16 - age) / 6);
        return HeavyBladeMotion.crossCut(angle, weight);
    }
}
