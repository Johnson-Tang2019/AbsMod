package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class CherryAxeItem extends AxeItem {
    public CherryAxeItem(Properties properties) {
        super(Tiers.IRON, properties.attributes(AxeItem.createAttributes(Tiers.IRON, 6, -3.1F)));
    }

    public static boolean cherry(BlockState state) {
        return state.is(BlockTags.CHERRY_LOGS) || state.is(Blocks.CHERRY_LEAVES);
    }

    @Override public float getDestroySpeed(ItemStack stack, BlockState state) {
        return cherry(state) ? 1000 : super.getDestroySpeed(stack, state);
    }

    @Override public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity miner) {
        if (!cherry(state)) return super.mineBlock(stack, level, state, pos, miner);
        if (state.is(BlockTags.CHERRY_LOGS) && miner instanceof ServerPlayer player)
            BladeAdvancements.award(player, "cherry_harvest");
        return true;
    }
}
