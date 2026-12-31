package test.local.absfield;

import static test.local.absfield.SpringTrayField.check;
import static test.local.absfield.SpringTrayField.server;
import static test.local.absfield.TrayShore.*;

import com.abyssredemption.absmod.garden.SpringCrystalTray;
import java.util.function.LongSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

/** Follow an actual server chunk life cycle. Never request the absent chunk while time passes. */
final class TrayUnload {
    private long left, unloaded, returning, loaded, firstMissing, lastMissing, old, blocked, fresh;
    private int samples;
    private String previous = "";

    TrayUnload() {
        if (!"unload".equals(System.getProperty("absmod.trayMode"))) return;
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload e) -> change(e, false));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e) -> change(e, true));
        NeoForge.EVENT_BUS.addListener((ChunkDataEvent.Save e) -> {
            if (!matches(e) || left == 0 || returning != 0) return;
            var data = e.getData();
            for (var pos : new BlockPos[]{A, B}) {
                long deadline = -1, delay = -1;
                int count = 0;
                var entities = data.getList("block_entities", Tag.TAG_COMPOUND);
                for (int i = 0; i < entities.size(); ++i) {
                    var entry = entities.getCompound(i);
                    if (entry.getInt("x") == pos.getX() && entry.getInt("y") == pos.getY()
                            && entry.getInt("z") == pos.getZ() && entry.getString("id").equals("absmod:garden_timer"))
                        deadline = entry.getLong("Deadline");
                }
                var ticks = data.getList("block_ticks", Tag.TAG_COMPOUND);
                for (int i = 0; i < ticks.size(); ++i) {
                    var entry = ticks.getCompound(i);
                    if (entry.getInt("x") == pos.getX() && entry.getInt("y") == pos.getY()
                            && entry.getInt("z") == pos.getZ() && entry.getString("i").equals("absmod:" + TRAY)) {
                        delay = entry.getInt("t");
                        ++count;
                    }
                }
                System.out.println("TRAY_DISK x=" + pos.getX() + " stamp=" + data.getLong("LastUpdate")
                        + " deadline=" + deadline + " delay=" + delay + " count=" + count);
            }
        });
    }

    private boolean matches(ChunkEvent e) {
        return e.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD
                && e.getChunk().getPos().toLong() == 0;
    }

    private void change(ChunkEvent event, boolean load) {
        if (!matches(event) || left == 0 || loaded != 0) return;
        long now = ((ServerLevel) event.getLevel()).getGameTime();
        var chunk = event.getChunk();
        if (load) loaded = now;
        else unloaded = now;
        System.out.println("TRAY_CHUNK event=" + (load ? "load" : "unload") + " tick=" + now
                + " a=" + chunk.getBlockState(A).getValue(SpringCrystalTray.AGE)
                + " b=" + chunk.getBlockState(B).getValue(SpringCrystalTray.AGE)
                + " covered=" + !chunk.getBlockState(B.above()).isAir());
    }

    private static long planned(LevelChunk chunk, BlockPos pos) {
        if (!(chunk.getBlockTicks() instanceof LevelChunkTicks<Block> ticks)) return -1;
        long[] queue = ticks.getAll().filter(t -> t.type() instanceof SpringCrystalTray && t.pos().equals(pos))
                .mapToLong(t -> t.triggerTick()).toArray();
        return queue.length == 1 ? queue[0] : -queue.length;
    }

    boolean readable(ServerLevel level) {
        if (left == 0) return true;
        var source = level.getChunkSource();
        var chunk = source.getChunkNow(0, 0);
        long now = level.getGameTime();
        boolean ticking = source.isPositionTicking(0L);
        if (returning == 0) {
            if (unloaded != 0 && chunk == null && !ticking) {
                if (firstMissing == 0) firstMissing = now;
                lastMissing = now;
                samples++;
                if (now == old || now == blocked || now == fresh || now == fresh + 900)
                    System.out.println("TRAY_ABSENT tick=" + now + " loaded=false ticking=false");
            }
            return false;
        }
        if (loaded == 0 || chunk == null) return false;
        if (!previous.equals("done")) {
            String view = " ticking=" + ticking + " a=" + chunk.getBlockState(A).getValue(SpringCrystalTray.AGE)
                    + " planA=" + planned(chunk, A) + " b=" + chunk.getBlockState(B).getValue(SpringCrystalTray.AGE)
                    + " planB=" + planned(chunk, B);
            if (!view.equals(previous)) System.out.println("TRAY_REJOIN tick=" + now + view);
            previous = view;
        }
        return ticking;
    }

    void schedule(SpringTrayField run, TrayInputs input, LongSupplier original, LongSupplier shield,
                  LongSupplier replacement) {
        run.capture("05-reseed");
        run.inspect("leave shore", 3, p -> {
            var level = p.serverLevel();
            check(level.getGameRules().getInt(GameRules.RULE_SPAWN_CHUNK_RADIUS) == 0, "Spawn ticket active");
            old = original.getAsLong();
            blocked = shield.getAsLong();
            fresh = replacement.getAsLong();
            left = level.getGameTime();
            p.teleportTo(648.5, -59, 8.5);
            p.fallDistance = 0;
            System.out.println("TRAY_TRAVEL event=leave tick=" + left + " x=" + p.getBlockX());
        });
        run.until("server chunk unloaded", 580, mc -> server(mc, p -> firstMissing > 0 && p.onGround()
                && p.getBlockX() == 648 && p.serverLevel().getGameTime() < old));
        run.capture("06-away");
        run.until("two world growth periods", 2300, mc -> server(mc, p -> lastMissing >= fresh + 920));
        run.inspect("return to shore", 3, p -> {
            returning = p.serverLevel().getGameTime();
            check(firstMissing < old && lastMissing >= returning - 1 && samples == lastMissing - firstMissing + 1
                    && p.getBlockX() == 648 && p.onGround(), "Chunk residency gap");
            System.out.println("TRAY_TRAVEL event=return tick=" + returning + " first=" + firstMissing
                    + " last=" + lastMissing + " samples=" + samples + " x=" + p.getBlockX());
            p.teleportTo(8.5, 100, 10.5);
            p.fallDistance = 0;
        });
        run.until("reloaded garden", 1200, mc -> server(mc, p -> loaded > 0
                && p.serverLevel().getChunkSource().isPositionTicking(0L)
                && stage(p.serverLevel(), A) == 2 && remaining(p.serverLevel(), B) > 0));
        run.inspect("first period after return", 8, p -> {
            previous = "done";
            inspect(p, "returned-a", A, 2, false, 0, 1, 2);
            inspect(p, "returned-b", B, 1, false, 0, 1, 2);
            ticket(p, "returned", A);
            ticket(p, "covered", B);
        });
        input.touch(B, 0, "front", "space");
        run.capture("07-return");
        run.inspect("restore air", 3, p -> {
            p.serverLevel().removeBlock(B.above(), false);
            ticket(p, "open", B);
        });
        input.touch(A, 0, "center", "bud");
        run.capture("08-new-bud");
        run.until("second real period", 1150, mc -> server(mc, p -> stage(p.serverLevel(), A) == 3
                && stage(p.serverLevel(), B) == 2));
        run.inspect("mature after return", 5, p -> {
            inspect(p, "ripe-a", A, 3, false, 0, 1, 2);
            inspect(p, "restored-b", B, 2, false, 0, 1, 2);
            ticket(p, "restored", B);
        });
        run.capture("09-mature");
        input.touch(A, 0, "center", "harvest");
        input.touch(A, 0, "center", "empty");
        run.inspect("one harvest", 4, p -> inspect(p, "once-a", A, 0, false, 0, 5, 2));
        run.capture("10-once");
    }
}
