package com.abyssredemption.absmod.boss;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Visual warnings only. Each guardian resolves damage independently on the server. */
final class MoonveilSigns {
    private static final DustParticleOptions PEARL = new DustParticleOptions(new Vector3f(1, .95F, .99F), 1.2F);
    private static final DustParticleOptions PINK = new DustParticleOptions(new Vector3f(1, .38F, .66F), 1.35F);

    private MoonveilSigns() {}

    static void mark(ServerLevel level, Vec3 point, boolean light) {
        level.sendParticles(light ? PEARL : PINK, point.x, point.y + .18, point.z, 1, 0, 0, 0, 0);
    }

    static void ascend(ServerLevel level, Vec3 center, double progress) {
        double angle = progress * Math.PI * 4;
        double radius = 2 - progress;
        for (int i = -1; i <= 1; i += 2) {
            var point = center.add(i * radius * Math.cos(angle), 3 * progress, i * radius * Math.sin(angle));
            mark(level, point, true);
            level.sendParticles(ParticleTypes.CHERRY_LEAVES, point.x, point.y, point.z, 1, .09, .08, .09, .015);
        }
    }

    static void star(ServerLevel level, Vec3 target, double progress) {
        double y = target.y + 3.7 * (1 - progress);
        level.sendParticles(ParticleTypes.END_ROD, target.x, y, target.z, 2, .12, .11, .12, .02);
        mark(level, target, true);
    }

    static void bloom(ServerLevel level, Vec3 center) {
        level.sendParticles(ParticleTypes.CHERRY_LEAVES, center.x, center.y + .46, center.z, 12, .70, .29, .70, .035);
        level.sendParticles(ParticleTypes.END_ROD, center.x, center.y + .45, center.z, 7, .52, .16, .52, .048);
    }
}
