package com.abyssredemption.absmod.mixin;

import java.util.Stack;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The protected stack is supplied by the 1.21.1 damage pipeline. Read identity only. */
@Mixin(LivingEntity.class)
public interface GuardDamageAccessor {
    @Accessor(value = "damageContainers", remap = false)
    Stack<?> absmod$damageFrames();
}
