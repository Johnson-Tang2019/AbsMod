package com.abyssredemption.absmod.landmark;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/** Server evidence for visitors standing inside the same generated building. */
public final class LandmarkVisit {
    private LandmarkVisit() {}

    public static boolean eligible(ServerPlayer player) {
        var mode = player.gameMode.getGameModeForPlayer();
        return (mode == GameType.SURVIVAL || mode == GameType.ADVENTURE) && player.isAlive()
                && player.connection != null && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    public static Optional<Landmark> together(ServerPlayer player, BlockPos companion) {
        if (player.level().dimension() != Level.OVERWORLD || !eligible(player)) return Optional.empty();
        var level = player.serverLevel();
        var pos = player.blockPosition();
        var start = level.structureManager().getStructureWithPieceAt(pos, holder ->
                holder.value() instanceof LandmarkStructure structure && holder.is(LandmarkSearch.key(structure.site())));
        if (!start.isValid() || !(start.getStructure() instanceof LandmarkStructure structure)) return Optional.empty();
        var site = structure.site();
        return start.getPieces().stream().anyMatch(piece -> piece instanceof LandmarkPiece landmark
                && landmark.getBoundingBox().isInside(pos) && landmark.getBoundingBox().isInside(companion)
                && landmark.getBoundingBox().isInside(landmark.entrance(site))) ? Optional.of(site) : Optional.empty();
    }
}
