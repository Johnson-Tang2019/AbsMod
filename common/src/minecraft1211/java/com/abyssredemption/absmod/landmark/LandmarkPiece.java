package com.abyssredemption.absmod.landmark;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

public final class LandmarkPiece extends TemplateStructurePiece {
    public static final StructurePieceType TYPE = (context, tag) ->
            new LandmarkPiece(context.structureTemplateManager(), tag);
    private static final List<net.minecraft.world.level.block.Block> FOUNDATIONS = List.of(
            Blocks.DIRT, Blocks.STONE_BRICKS, Blocks.STONE, Blocks.POLISHED_DIORITE, Blocks.COBBLESTONE,
            Blocks.SANDSTONE, Blocks.DARK_OAK_LOG);

    private static StructurePlaceSettings settings(StructureTemplateManager manager, ResourceLocation id, Rotation rotation) {
        var size = manager.getOrCreate(id).getSize();
        return new StructurePlaceSettings().setRotation(rotation)
                .setRotationPivot(new BlockPos(size.getX() / 2, 0, size.getZ() / 2))
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING).setIgnoreEntities(true);
    }

    LandmarkPiece(StructureTemplateManager manager, ResourceLocation id, Rotation rotation, BlockPos origin) {
        super(TYPE, 0, manager, id, id.toString(), settings(manager, id, rotation), origin);
    }

    private LandmarkPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(TYPE, tag, manager, id -> settings(manager, id, Rotation.valueOf(tag.getString("Rotation"))));
    }

    /** Resolve the original chest from this rotated template, without touching live block entities or loot. */
    @javax.annotation.Nullable
    BlockPos treasurePosition(Landmark site) {
        var boxes = template.filterBlocks(templatePosition, placeSettings.copy().setBoundingBox(getBoundingBox()),
                Blocks.CHEST);
        if (boxes.size() != 1) return null;
        var chest = boxes.getFirst();
        var table = "absmod:chests/landmarks/" + site.getSerializedName();
        return chest.nbt() != null && table.equals(chest.nbt().getString("LootTable"))
                && getBoundingBox().isInside(chest.pos()) ? chest.pos() : null;
    }

    public BlockPos entrance(Landmark site) {
        var center = getBoundingBox().getCenter().atY(templatePosition.getY() + 2);
        return site.entrance(center, template.getSize().getZ() / 2, getRotation());
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString("Rotation", placeSettings.getRotation().name());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                            RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
        if (!level.getLevel().dimension().equals(Level.OVERWORLD)) return;
        // A fresh clip for each chunk keeps neighbouring placements independent.
        var placement = placeSettings.copy().setBoundingBox(clip);
        if (!template.placeInWorld(level, templatePosition, pivot, placement, random, 2)) return;
        // Only explicit footings are extended. The openings below the pier stay open.
        for (var block : FOUNDATIONS) {
            for (var info : template.filterBlocks(templatePosition, placement, block)) {
                if (info.pos().getY() != templatePosition.getY()) continue;
                for (int depth = 1; depth <= 10; depth++) {
                    var pos = info.pos().below(depth);
                    if (!clip.isInside(pos) || !level.getBlockState(pos).canBeReplaced()) break;
                    level.setBlock(pos, info.state(), 2);
                }
            }
        }
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level, RandomSource random,
                                    BoundingBox box) {
        // The only interactive data is native container NBT.
    }
}
