package com.abyssredemption.absmod.mixin;

import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Inspect normal and delayed server mining without altering either block operation. */
@Mixin(ServerPlayerGameMode.class)
public interface MiningStateAccessor {
    @Accessor("isDestroyingBlock")
    boolean absmod$isMining();

    @Accessor("hasDelayedDestroy")
    boolean absmod$hasDelayedBreak();
}
