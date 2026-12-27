package com.abyssredemption.absmod.mixin;

import javax.annotation.Nullable;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read only the position-acknowledgement state. Teleports and corrections invalidate old practice windows. */
@Mixin(ServerGamePacketListenerImpl.class)
public interface RangedTeleportAccessor {
    @Accessor("awaitingTeleport")
    int absmod$rangedTeleport();

    @Accessor("awaitingPositionFromClient")
    @Nullable Vec3 absmod$rangedPending();
}
