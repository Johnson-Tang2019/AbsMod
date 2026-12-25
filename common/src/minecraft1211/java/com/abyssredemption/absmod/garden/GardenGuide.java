package com.abyssredemption.absmod.garden;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** The attendant is anchored to the south gate and has no trades or village brain. */
public final class GardenGuide extends PathfinderMob {
    private static final ResourceLocation ID = ResourceLocation.parse("absmod:garden_guide");

    public GardenGuide(EntityType<? extends GardenGuide> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setInvulnerable(true);
    }

    public static EntityType<GardenGuide> create() {
        return EntityType.Builder.of(GardenGuide::new, MobCategory.CREATURE)
                .sized(.65F, 1.83F).eyeHeight(1.53F).clientTrackingRange(8).build(ID.toString());
    }

    @SuppressWarnings("unchecked")
    public static EntityType<GardenGuide> type() {
        return (EntityType<GardenGuide>) BuiltInRegistries.ENTITY_TYPE.get(ID);
    }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 8, 1F));
    }

    @Override public boolean hurt(DamageSource source, float amount) { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canBeLeashed() { return false; }
}
