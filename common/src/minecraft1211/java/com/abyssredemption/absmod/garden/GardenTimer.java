package com.abyssredemption.absmod.garden;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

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
        } else if (!scent.isEmpty()) {
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
        }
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
