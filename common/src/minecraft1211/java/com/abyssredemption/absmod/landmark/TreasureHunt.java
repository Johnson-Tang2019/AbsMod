package com.abyssredemption.absmod.landmark;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.cat.CatJournalMenu;
import com.abyssredemption.absmod.landmark.TreasureRules.Book;
import com.abyssredemption.absmod.landmark.TreasureRules.Phase;
import com.abyssredemption.absmod.registry.ModItems;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.lang.ref.WeakReference;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/** Read the player's route, the original template and the existing combat settlement. Never open a chest. */
public final class TreasureHunt {
    public enum Result { OK, STALE, SURVIVAL, WRONG_SITE, TOO_FAR, WRONG_ORE, MISSING_ORE, PROTECTED }

    private TreasureHunt() {}

    @Nullable
    public static Book snapshot(ServerPlayer player) {
        return TreasureLedger.read(player);
    }

    private static boolean survival(ServerPlayer player) {
        return LandmarkVisit.eligible(player) && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && !player.isRemoved() && !player.isChangingDimension() && player.connection.isAcceptingMessages()
                && player.server.isSameThread();
    }

    public static boolean hasSample(ServerPlayer player, TreasureLeaf.Mineral ore) {
        for (var stack : player.getInventory().items) if (ore.matches(stack)) return true;
        return false;
    }

    public static Component text(String suffix, Object... args) {
        return Component.translatable("treasure.absmod." + suffix, args);
    }

    private static Result verify(ServerPlayer player, Book shown) {
        if (!survival(player)) return Result.SURVIVAL;
        if (!(player.containerMenu instanceof CatJournalMenu)
                || !player.getMainHandItem().is(ModItems.FIELD_GUIDE.get())
                || !player.getOffhandItem().is(Items.SPYGLASS)) return Result.STALE;
        var saved = snapshot(player);
        if (saved == null || saved.revision() == Integer.MAX_VALUE) return Result.PROTECTED;
        return saved.equals(shown) ? Result.OK : Result.STALE;
    }

    public static Result select(ServerPlayer player, Book shown, TreasureLeaf leaf) {
        var status = verify(player, shown);
        if (status != Result.OK) return status;
        var next = shown.select(leaf.index());
        if (next.equals(shown)) return Result.OK;
        return TreasureLedger.replace(player, shown, next) ? Result.OK : Result.STALE;
    }

    /** Use loaded references only. A correct site, original rotated chest location and nearby feet are all required. */
    private static boolean atChest(ServerPlayer player, Landmark site) {
        if (player.level().dimension() != Level.OVERWORLD) return false;
        var level = player.serverLevel();
        var feet = player.blockPosition();
        var chunks = level.getChunkSource();
        var here = chunks.getChunkNow(feet.getX() >> 4, feet.getZ() >> 4);
        var key = LandmarkSearch.key(site);
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(key);
        if (here == null || !(structure instanceof LandmarkStructure actual) || actual.site() != site) return false;
        for (long id : here.getReferencesForStructure(structure)) {
            var startChunk = chunks.getChunkNow(ChunkPos.getX(id), ChunkPos.getZ(id));
            if (startChunk == null) continue;
            var start = startChunk.getStartForStructure(structure);
            if (start == null || !start.isValid() || start.getStructure() != structure) continue;
            for (var piece : start.getPieces()) {
                if (!(piece instanceof LandmarkPiece building) || !building.getBoundingBox().isInside(feet)
                        || !building.getBoundingBox().isInside(building.entrance(site))) continue;
                var box = building.treasurePosition(site);
                if (box != null && feet.distSqr(box) <= 9
                        && chunks.getChunkNow(box.getX() >> 4, box.getZ() >> 4) != null) return true;
            }
        }
        return false;
    }

    /** Resolve the menu's own option against the live stage. The client never submits a position or an item. */
    public static Result act(ServerPlayer player, Book shown, TreasureLeaf leaf, int option) {
        var status = verify(player, shown);
        if (status != Result.OK) return status;
        int index = leaf.index();
        if (index != shown.selected() || option < 0 || option >= 3) return Result.STALE;
        var phase = shown.phase(index);
        String mark;
        switch (phase) {
            case RIDDLE -> {
                if (leaf.options().get(option) != leaf.site()) return Result.WRONG_SITE;
                mark = "riddle";
            }
            case TRACE -> {
                if (option != 0) return Result.STALE;
                if (!atChest(player, leaf.site())) return Result.TOO_FAR;
                mark = "trace";
            }
            case ATTUNE -> {
                if (TreasureLeaf.Mineral.values()[option] != leaf.mineral()) return Result.WRONG_ORE;
                if (!hasSample(player, leaf.mineral())) return Result.MISSING_ORE;
                mark = "attune";
            }
            default -> { return Result.STALE; }
        }
        if (!TreasureLedger.replace(player, shown, shown.advance(index, phase, shown))) return Result.STALE;
        BladeAdvancements.award(player, "treasure/" + mark);
        return Result.OK;
    }

    /** A private, unsaved ticket belongs to the actual altar encounter, never to a player-wide timer. */
    @Nullable
    public static Duel summoned(ServerPlayer player, GuardianEncounter boss) {
        if (player.level().dimension() != Level.OVERWORLD || player.level() != boss.level() || !survival(player)) {
            return null;
        }
        var saved = snapshot(player);
        if (saved == null || saved.selected() < 0 || saved.phase(saved.selected()) != Phase.HUNT
                || TreasureLeaf.at(saved.selected()).site().guardian() != boss.kind()) return null;
        return new Duel(player, saved);
    }

    public static final class Duel {
        private final WeakReference<ServerPlayer> owner;
        private final Book original;
        private boolean won;

        private Duel(ServerPlayer player, Book book) {
            owner = new WeakReference<>(player);
            original = book;
        }

        /** Called only when the encounter closes its existing SoloAttempt with a non-null result. */
        public void won(ServerPlayer winner) {
            won = owner.get() == winner;
        }

        public boolean confirms(ServerPlayer player, Book shown) {
            return TreasureRules.sameDuel(original, shown, won, owner.get() == player);
        }
    }

    /** Only an approved mastery credit for the same boss and a unique tempered original calls this. */
    public static void settle(ServerPlayer player, GuardianEncounter boss) {
        if (!survival(player) || player.level() != boss.level() || player.level().dimension() != Level.OVERWORLD
                || !boss.isDeadOrDying()) return;
        var original = snapshot(player);
        if (original == null || !boss.confirmsTreasure(player, original)) return;
        var next = original.advance(original.selected(), Phase.HUNT, original);
        if (!TreasureLedger.replace(player, original, next)) return;
        BladeAdvancements.award(player, "treasure/clear");
        if (!original.mainEnding() && next.mainEnding()) BladeAdvancements.award(player, "treasure/volumes");
        if (next.epilogue()) BladeAdvancements.award(player, "treasure/all");
        var leaf = TreasureLeaf.at(original.selected());
        player.sendSystemMessage(text("complete", leaf.label(), next.volumes(), next.count())
                .copy().withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
