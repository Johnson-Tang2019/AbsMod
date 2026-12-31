package com.abyssredemption.absmod.garden;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.ticks.LevelChunkTicks;

/** Deadlines use world ticks and survive both chunk unloads and server restarts. */
public final class GardenTimer extends BlockEntity {
    private long deadline;
    private String scent = "";

    public GardenTimer(BlockPos pos, BlockState state) {
        super(BuiltInRegistries.BLOCK_ENTITY_TYPE.get(ResourceLocation.parse("absmod:garden_timer")), pos, state);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (!(level instanceof ServerLevel server)) return;
        if (getBlockState().getBlock() instanceof GiantCherrySapling) {
            if (deadline == 0) start(server, GiantCherrySapling.GROWTH_TICKS, "");
            server.scheduleTick(worldPosition, getBlockState().getBlock(), Math.max(1, remaining(server)));
        } else if (getBlockState().getBlock() instanceof SpringCrystalTray tray) {
            if (SpringCrystalTray.growing(getBlockState()) && !tryResumeTray(server, tray)) {
                // A visible chunk can still be waiting for its saved ticks to be unpacked.
                // Retry only until its first ticking turn. Do not force the chunk or tick idle crops.
                server.addBlockEntityTicker(new TickingBlockEntity() {
                    private boolean done;

                    @Override public void tick() { done = tryResumeTray(server, tray); }
                    @Override public boolean isRemoved() { return done || GardenTimer.this.isRemoved(); }
                    @Override public BlockPos getPos() { return worldPosition; }
                    @Override public String getType() { return "absmod:spring_crystal_tray"; }
                });
            }
        } else if (!scent.isEmpty()) {
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
        }
    }

    private boolean tryResumeTray(ServerLevel server, SpringCrystalTray tray) {
        if (!server.getChunkSource().isPositionTicking(ChunkPos.asLong(worldPosition))) return false;
        var chunk = server.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(worldPosition.getX()),
                SectionPos.blockToSectionCoord(worldPosition.getZ()));
        if (chunk == null) return false;
        if (chunk.getBlockEntity(worldPosition) != this || !getBlockState().is(tray)
                || !SpringCrystalTray.growing(getBlockState())) return true;
        int delay = Math.max(1, remaining(server));
        // Chunk ticks store relative delays. An older chunk snapshot can restore a later tick
        // than the absolute deadline and vanilla ignores a second request at the same position.
        if (chunk.getBlockTicks() instanceof LevelChunkTicks<Block> ticks && ticks.hasScheduledTick(worldPosition, tray)) {
            long due = server.getGameTime() + delay;
            ticks.removeIf(tick -> tick.type() == tray && tick.pos().equals(worldPosition)
                    && tick.triggerTick() > due);
        }
        server.scheduleTick(worldPosition, tray, delay);
        return true;
    }

    void start(ServerLevel level, int ticks, String scent) {
        deadline = level.getGameTime() + ticks;
        this.scent = scent;
        setChanged();
    }

    public int remaining(ServerLevel level) {
        return (int) Math.clamp(deadline - level.getGameTime(), 0L, Integer.MAX_VALUE);
    }

    String scent() { return scent; }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("Deadline", deadline);
        tag.putString("Scent", scent);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        deadline = tag.getLong("Deadline");
        scent = tag.getString("Scent");
    }
}
