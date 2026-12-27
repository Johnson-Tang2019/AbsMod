package test.local.absfield;

import static test.local.absfield.OreCharmField.check;

import com.abyssredemption.absmod.survey.VeinOreBlock;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.Vec3;

/** The route reuses real, previously surveyed opal pairs. Only plain rock next to the samples is cleared. */
enum CharmLode {
    WRONG(136, 20, 118, Direction.EAST, 2, 0, false, 1),
    CANCEL(98, 23, 153, Direction.SOUTH, 2, 0, false, 1),
    CUSTOM(97, 31, 155, Direction.NORTH, 2, 0, false, 1),
    CLAIM(105, 21, 174, Direction.NORTH, 2, 0, false, 1),
    STACK(97, 39, 163, Direction.WEST, 2, 0, false, 1),
    MOVED(112, 15, 147, Direction.WEST, 2, 0, false, 1),
    SEALED(127, 8, 162, Direction.SOUTH, 2, 0, true, 5),
    DISTANT(113, 42, 144, Direction.EAST, 4, 1, false, 7),
    CARPET(153, 25, 172, Direction.NORTH, 2, 1, false, 7),
    DUET(119, 10, 154, Direction.NORTH, 2, 1, true, 23),
    ROSE(107, -7, 162, Direction.WEST, 4, 6, true, 63),
    PLACED(107, -7, 162, Direction.WEST, 4, 0, false, 63),
    LAST(151, 28, 152, Direction.SOUTH, 2, 0, true, 63);

    final BlockPos source;
    final Direction side;
    final int steps, message, mask;
    final boolean moved;

    CharmLode(int x, int y, int z, Direction side, int steps, int message, boolean moved, int mask) {
        source = new BlockPos(x, y, z);
        this.side = side;
        this.steps = steps;
        this.message = message;
        this.moved = moved;
        this.mask = mask;
    }

    static Item item(String path) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", path)).orElseThrow();
    }

    boolean rose() { return this == ROSE || this == PLACED; }
    Item block() { return item(rose() ? "deepslate_dawn_opal_ore" : "dawn_opal_ore"); }
    Item drop() { return rose() ? block() : item("dawn_opal"); }
    BlockPos feet() { return source.relative(side, steps); }
    BlockPos second() {
        return switch (this) {
            case SEALED -> source.offset(1, 0, -1);
            case ROSE, PLACED -> source.offset(5, 0, 2);
            case WRONG -> source.offset(1, 0, 1);
            default -> source.relative(side.getOpposite());
        };
    }

    private static void clear(Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.isAir()) return;
        check((state.is(BlockTags.STONE_ORE_REPLACEABLES) || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES))
                && !(level.getBlockState(pos.above()).getBlock() instanceof FallingBlock), "Unsafe wall " + pos);
        for (var face : Direction.values())
            check(level.getFluidState(pos.relative(face)).isEmpty(), "Fluid " + pos);
        check(level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()), "Blocked access " + pos);
    }

    void checkOre(ServerPlayer p) {
        var original = p.level().getBlockState(source);
        var target = p.level().getBlockState(second());
        check(original.getBlock().asItem() == block() && original.getValue(VeinOreBlock.NATURAL) == (this != PLACED)
                && target.getBlock().asItem() == block() && target.getValue(VeinOreBlock.NATURAL), "Wrong pair " + this);
    }

    void travel(ServerPlayer p) {
        check(p.level().dimension() == Level.OVERWORLD && this != PLACED, "Wrong trial realm");
        checkOre(p);
        var world = p.serverLevel();
        for (int n = 1; n <= 5; ++n) {
            var foot = source.relative(side, n);
            check(world.getBlockState(foot.below()).isFaceSturdy(world, foot.below(), Direction.UP), "Floor " + foot);
            clear(world, foot);
            clear(world, foot.above());
        }
        if (this == ROSE) {
            // Leave the actual vein and its neighbor intact, 29 square blocks apart.
            for (int x = -5; x <= 4; ++x) for (int z = 0; z <= 2; ++z) {
                if (x == 0 && z == 0) continue;
                var cell = source.offset(x, 0, z);
                clear(world, cell);
                clear(world, cell.above());
            }
        }
        if (this == SEALED) for (var face : Direction.values())
            check(!world.isEmptyBlock(second().relative(face)), "Control ore already exposed");
        if (this == CARPET)
            check(world.setBlockAndUpdate(feet(), Blocks.PINK_CARPET.defaultBlockState()), "Cannot place carpet");
        checkOre(p);
        var base = Vec3.atBottomCenterOf(feet());
        p.teleportTo(world, base.x, base.y + .125, base.z, Set.of(), side.getOpposite().toYRot(), 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }
}
