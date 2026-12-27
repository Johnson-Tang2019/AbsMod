package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.enchantment.OreCharms;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.Nullable;

/** World generation writes the discovery flag. Ordinary block items never restore it. */
public final class VeinOreBlock extends DropExperienceBlock {
    public static final BooleanProperty NATURAL = BooleanProperty.create("natural");
    private final String discovery;

    public VeinOreBlock(Properties properties, IntProvider experience, String discovery) {
        super(experience, properties);
        this.discovery = "survey/" + discovery;
        registerDefaultState(defaultBlockState().setValue(NATURAL, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NATURAL);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(NATURAL, false);
    }

    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
                              @Nullable BlockEntity entity, ItemStack tool) {
        // The harvest callback receives the pre-wear tool, including the pickaxe's final use.
        OreCharms.harvest(level, player, pos, state, tool,
                () -> super.playerDestroy(level, player, pos, state, entity, tool));
        if (state.getValue(NATURAL) && player instanceof ServerPlayer miner
                && Expedition.eligible(miner) && tool.isCorrectToolForDrops(state)) {
            SurveyTrek.mined(miner, pos, discovery);
            FieldTemper.mined(miner, pos, discovery);
            BladeAdvancements.award(miner, discovery);
            Geology.mined(miner, pos, state, tool);
        }
    }
}
