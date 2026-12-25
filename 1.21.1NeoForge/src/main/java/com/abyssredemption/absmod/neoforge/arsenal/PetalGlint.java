package com.abyssredemption.absmod.neoforge.arsenal;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

/** Brief pearly reflections beside a confirmed discharge, independent of first-person FOV. */
public final class PetalGlint extends TextureSheetParticle {
    private final float radius;

    private PetalGlint(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites) {
        super(level, x, y, z);
        pickSprite(sprites);
        setParticleSpeed(dx, dy, dz);
        hasPhysics = false;
        radius = .061F + random.nextFloat() * .039F;
        roll = oRoll = random.nextFloat() * 6.28F;
        lifetime = 3 + random.nextInt(3);
        alpha = .81F;
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterParticleProvidersEvent event) -> event.registerSpriteSet(PetalGuns.GLINT.get(),
                sprites -> (type, level, x, y, z, dx, dy, dz) -> new PetalGlint(level, x, y, z, dx, dy, dz, sprites)));
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public int getLightColor(float partialTick) {
        return LightTexture.FULL_BRIGHT;
    }

    @Override
    public float getQuadSize(float partialTick) {
        return radius * (1 + .25F * (age + partialTick) / lifetime);
    }

    @Override
    public void tick() {
        super.tick();
        oRoll = roll;
        roll += .06F;
        alpha = .81F * (1 - (float) age / lifetime);
    }
}
