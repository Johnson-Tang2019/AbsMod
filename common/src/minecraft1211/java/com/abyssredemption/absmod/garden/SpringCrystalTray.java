package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.block.BlossomSpringBlock;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.survey.CrystalSounding;
import com.mojang.serialization.MapCodec;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A warm bank grows one crop. The state stores the paid inputs, never a second copy of the output. */
public final class SpringCrystalTray extends Block implements EntityBlock {
    private static final MapCodec<SpringCrystalTray> CODEC = simpleCodec(SpringCrystalTray::new);
    private static final VoxelShape TRAY = box(.5, 0, .5, 15.5, 5, 15.5);
    private static final ResourceLocation PETAL = ResourceLocation.parse("absmod:fragrant_cherry_blossom");
    private static final ResourceLocation CRYSTAL = ResourceLocation.parse("absmod:cherry_crystal");
    public static final IntegerProperty AGE = BlockStateProperties.AGE_3;
    public static final IntegerProperty NOTES = IntegerProperty.create("notes", 0, 3);
    public static final BooleanProperty TINTED = BooleanProperty.create("tinted");
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final int PERIOD = 45 * 20;

    public SpringCrystalTray(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AGE, 0).setValue(TINTED, false)
                .setValue(NOTES, 0).setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<SpringCrystalTray> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AGE, TINTED, NOTES, FACING);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return state.getValue(AGE) * 4 + (state.getValue(AGE) == 3 ? state.getValue(NOTES) : 0);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TRAY;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new GardenTimer(pos, state); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return context.getLevel().getFluidState(context.getClickedPos()).isEmpty() ? defaultBlockState() : null;
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level,
                                               BlockPos pos, BlockPos other) {
        return side == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }

    private static boolean warm(Level level, BlockPos pos) {
        if (level.dimension() != Level.OVERWORLD) return false;
        for (var direction : Direction.Plane.HORIZONTAL) {
            var water = pos.below().relative(direction);
            if (level.hasChunkAt(water) && level.getBlockState(water).is(Blocks.WATER)
                    && level.getFluidState(water).isSource()
                    && BlossomSpringBlock.springFor(level, water, water) != null) return true;
        }
        return false;
    }

    static boolean growing(BlockState state) {
        int age = state.getValue(AGE);
        return age == 1 || age == 2;
    }

    private void waitForHeat(ServerLevel level, BlockPos pos, GardenTimer timer) {
        timer.start(level, PERIOD, "");
        level.scheduleTick(pos, this, PERIOD);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!growing(state) || !(level.getBlockEntity(pos) instanceof GardenTimer timer)) return;
        // A pending tick from a previous tray cannot advance a new seed early.
        int remaining = timer.remaining(level);
        if (remaining > 0) {
            level.scheduleTick(pos, this, remaining);
            return;
        }
        if (!level.isEmptyBlock(pos.above()) || !warm(level, pos)) {
            waitForHeat(level, pos, timer);
            return;
        }
        BlockState next = state.cycle(AGE);
        if (!growing(next)) next = next.setValue(FACING, Direction.Plane.HORIZONTAL.getRandomDirection(random));
        if (!change(level, pos, state, next)) return;
        if (growing(next)) waitForHeat(level, pos, timer);
        sound(level, pos, growing(next) ? .8F : 1.2F);
    }

    private static boolean change(ServerLevel level, BlockPos pos, BlockState state, BlockState next) {
        return level.getBlockState(pos) == state && level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)
                && level.getBlockState(pos) == next;
    }

    private static void sound(ServerLevel level, BlockPos pos, float pitch) {
        // Only notify readers after payment or delivery. A comparator must see the committed crop.
        level.updateNeighbourForOutputSignal(pos, level.getBlockState(pos).getBlock());
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .8F, pitch);
        level.sendParticles(ParticleTypes.END_ROD, pos.getX() + .5, pos.getY() + .87, pos.getZ() + .5,
                2, .09, .03, .09, .01);
    }

    private static void tell(Player player, String id, Object... args) {
        player.displayClientMessage(Component.translatable("message.absmod.spring_tray." + id, args), true);
    }

    private static boolean eligible(ServerPlayer player, BlockPos pos) {
        if (player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL || !player.isAlive()
                || player.level().dimension() != Level.OVERWORLD || !player.mayBuild()
                || !player.level().mayInteract(player, pos)) {
            tell(player, "survival");
            return false;
        }
        return !player.isShiftKeyDown();
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player user, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || stack.isEmpty() || user.isShiftKeyDown())
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        boolean petal = PETAL.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        if (!stack.is(Items.AMETHYST_SHARD) && !stack.is(Items.BRUSH) && !petal)
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level instanceof ServerLevel server && user instanceof ServerPlayer player && eligible(player, pos)
                && player.getMainHandItem() == stack && level.getBlockEntity(pos) instanceof GardenTimer timer) {
            if (stack.is(Items.BRUSH) && state.getValue(AGE) == 3) {
                brush(server, pos, state, player, hit, stack);
            } else if (!(stack.is(Items.AMETHYST_SHARD) && state.getValue(AGE) == 0)
                    && !(petal && state.getValue(AGE) == 3 && !state.getValue(TINTED))) {
                describe(server, pos, state, player, timer);
            } else if (!stack.getComponentsPatch().isEmpty() || stack.getCount() > stack.getMaxStackSize()) {
                tell(player, "plain");
            } else if (!petal && !level.isEmptyBlock(pos.above())) {
                tell(player, "space");
            } else if (!petal && !warm(level, pos)) {
                tell(player, "heat");
            } else if (change(server, pos, state, petal ? state.setValue(TINTED, true) : defaultBlockState().setValue(AGE, 1))) {
                stack.shrink(1);
                if (!petal) waitForHeat(server, pos, timer);
                String step = petal ? "tint" : "seed";
                BladeAdvancements.award(player, "spring_tray/" + step);
                if (!petal) CrystalSounding.onSeed(player);
                tell(player, petal && state.getValue(NOTES) == 3 ? "tint_full" : step);
                sound(server, pos, petal ? 1.4F : .65F);
                server.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void describe(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player, GardenTimer timer) {
        if (state.getValue(AGE) == 0) tell(player, "empty");
        else if (state.getValue(AGE) == 3) tell(player, "ready", state.getValue(NOTES));
        else if (!level.isEmptyBlock(pos.above())) tell(player, "space");
        else if (!warm(level, pos)) tell(player, "heat");
        else tell(player, "bud", state.getValue(AGE), (timer.remaining(level) + 19) / 20);
    }

    @Nullable public static Direction side(double x, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(z) || Math.max(Math.abs(x), Math.abs(z)) > .5
                || Math.max(Math.abs(x), Math.abs(z)) < .125 || Math.abs(x) == Math.abs(z)) return null;
        if (Math.abs(x) > Math.abs(z)) return x < 0 ? Direction.WEST : Direction.EAST;
        return z < 0 ? Direction.NORTH : Direction.SOUTH;
    }

    private static void brush(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player,
                              BlockHitResult hit, ItemStack brush) {
        int notes = state.getValue(NOTES);
        if (notes == 3) {
            tell(player, "chime");
            return;
        }
        var target = state.getValue(FACING);
        var point = hit.getLocation().subtract(pos.getCenter());
        if (side(point.x, point.z) != target) {
            tell(player, "wrong");
            return;
        }
        // Every successful tap moves the light. Holding use on one edge cannot complete the sequence.
        Direction next = switch (level.random.nextInt(3)) {
            case 0 -> target.getOpposite();
            case 1 -> target.getClockWise();
            default -> target.getCounterClockWise();
        };
        if (!change(level, pos, state, state.setValue(NOTES, notes + 1).setValue(FACING, next))) return;
        brush.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
        if (notes == 2) {
            BladeAdvancements.award(player, "spring_tray/chime");
            tell(player, "chime");
        } else tell(player, "note", notes + 1);
        sound(level, pos, .9F + notes * .3F);
        level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player user, BlockHitResult hit) {
        if (!user.getMainHandItem().isEmpty() || user.isShiftKeyDown()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && user instanceof ServerPlayer player && eligible(player, pos)
                && level.getBlockEntity(pos) instanceof GardenTimer timer) {
            if (state.getValue(AGE) != 3) describe(server, pos, state, player, timer);
            else harvest(server, pos, state, player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Use the same preview and payment schedule on both sides. */
    public static int yieldCount(BlockState state) {
        if (state.getValue(AGE) != 3) return 0;
        boolean complete = state.getValue(NOTES) == 3;
        return state.getValue(TINTED) ? (complete ? 2 : 1) : (complete ? 6 : 4);
    }

    private void harvest(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
        boolean pink = state.getValue(TINTED);
        boolean complete = state.getValue(NOTES) == 3;
        ItemStack crop = new ItemStack(pink ? BuiltInRegistries.ITEM.get(CRYSTAL) : Items.AMETHYST_SHARD,
                yieldCount(state));
        Inventory inventory = player.getInventory();
        if (crop.isEmpty() || !fits(inventory, crop)) {
            tell(player, "full");
            return;
        }
        if (!change(level, pos, state, defaultBlockState())) return;
        insert(inventory, crop.copy());
        BladeAdvancements.award(player, pink ? "spring_tray/blossom" : "spring_tray/harvest");
        if (pink && complete) BladeAdvancements.award(player, "spring_tray/harmony");
        tell(player, "harvest", crop.getHoverName(), crop.getCount());
        sound(level, pos, 1.75F);
        level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
    }

    // Keep the selected slot empty so held use cannot immediately replant the harvest.
    private static boolean fits(Inventory inventory, ItemStack crop) {
        int left = crop.getCount();
        for (int i = 0; i < inventory.items.size(); ++i) {
            if (i == inventory.selected) continue;
            var stack = inventory.items.get(i);
            if (stack.isEmpty() || ItemStack.isSameItemSameComponents(stack, crop))
                left -= Math.max(0, inventory.getMaxStackSize(crop) - stack.getCount());
            if (left <= 0) return true;
        }
        return false;
    }

    private static void insert(Inventory inventory, ItemStack crop) {
        int empty = -1;
        for (int i = 0; i < inventory.items.size() && !crop.isEmpty(); ++i) {
            if (i == inventory.selected) continue;
            var stack = inventory.items.get(i);
            if (stack.isEmpty()) {
                if (empty < 0) empty = i;
            } else if (ItemStack.isSameItemSameComponents(stack, crop)) {
                int take = Math.min(crop.getCount(), inventory.getMaxStackSize(crop) - stack.getCount());
                if (take > 0) {
                    stack.grow(take);
                    crop.shrink(take);
                }
            }
        }
        if (!crop.isEmpty()) inventory.items.set(empty, crop);
        inventory.setChanged();
    }
}
