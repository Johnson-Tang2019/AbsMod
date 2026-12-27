package com.abyssredemption.absmod.survey;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** Only query this player's marker. Never change a camp, patrol, survey or chunk ticket. */
public final class PicnicCamp {
    private PicnicCamp() {}

    public static boolean nearby(ServerPlayer player, BlockPos table) {
        if (player.level().dimension() != Level.OVERWORLD) return false;
        var marked = WaypointLedger.marked(player, Level.OVERWORLD);
        return marked != null && marked.distSqr(table) <= 36;
    }
}
