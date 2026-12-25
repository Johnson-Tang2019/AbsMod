package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

public final class DiffuserBlock extends Block implements EntityBlock {
    private static final MapCodec<DiffuserBlock> CODEC = simpleCodec(DiffuserBlock::new);
    private static final VoxelShape SHAPE = box(2,0,2,14,12,14);
    public DiffuserBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
    }

    @Override protected MapCodec<DiffuserBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.LIT);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new GardenTimer(pos, state); }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof IncenseItem incense)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer user
                && level.getBlockEntity(pos) instanceof GardenTimer timer) {
            if (timer.remaining(server) > 0) {
                showTime(user, timer.remaining(server));
            } else {
                timer.start(server, 3600, BuiltInRegistries.ITEM.getKey(incense).toString());
                level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.LIT, true));
                user.setItemInHand(hand, IncenseItem.consume(stack, user));
                level.scheduleTick(pos, this, 1);
                showTime(user, 3600);
                BladeAdvancements.award(user, "diffuse_incense");
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof GardenTimer timer)
            showTime(player, timer.remaining(server));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void showTime(Player player, int ticks) {
        player.displayClientMessage(Component.translatable(ticks == 0 ? "garden.absmod.empty" : "garden.absmod.diffusing",
                (ticks + 19) / 20), true);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof GardenTimer timer)) return;
        var key = ResourceLocation.tryParse(timer.scent());
        if (timer.remaining(level) <= 0 || key == null || !(BuiltInRegistries.ITEM.get(key) instanceof IncenseItem incense)) {
            timer.start(level, 0, "");
            level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.LIT, false));
            return;
        }
        incense.spread(level, pos.getCenter(), 10, 320);
        level.scheduleTick(pos, this, Math.min(100, timer.remaining(level)));
    }
}
