package com.abyssredemption.absmod.block;

import java.util.Locale;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

import static com.abyssredemption.absmod.block.HangingCherriesBlock.AGE;
import static com.abyssredemption.absmod.block.HangingCherriesBlock.POLLINATED;

/** One transient brush load per live overworld player. Only the fruit branch stores a lasting change. */
public final class CherryPollination {
    public enum Action { COLLECT, POLLINATE, HARVEST }

    @FunctionalInterface
    public interface Listener {
        void onAction(ServerPlayer player, Action action, BlockPos source, BlockPos target);
    }

    private static final PollinationRules<ServerPlayer, ItemStack> LOADS = new PollinationRules<>();
    private static Listener listener = (player, action, source, target) -> {};

    private CherryPollination() {}

    public static void bind(Listener observer) {
        listener = Objects.requireNonNull(observer);
    }

    private static boolean survival(ServerPlayer player) {
        return player.level().dimension() == Level.OVERWORLD && player.isAlive() && !player.isRemoved()
                && !player.isChangingDimension() && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && player.mayBuild() && !player.getAbilities().instabuild && player.connection != null
                && player.connection.isAcceptingMessages()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static boolean accessible(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        return level.isInWorldBounds(pos) && level.isLoaded(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.mayInteract(player, pos);
    }

    private static void hint(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("orchard.absmod." + key), true);
    }

    /** Called both on the server tick and immediately after a hand-changing packet. */
    public static void observe(ServerPlayer player) {
        if (!player.server.isSameThread()) return;
        var load = LOADS.get(player);
        if (load == null) return;
        var brush = player.getMainHandItem();
        var level = player.serverLevel();
        var source = load.source();
        if (!survival(player) || !brush.is(Items.BRUSH)
                || !load.active(brush, player.getInventory().selected, level.getGameTime()) || !accessible(player, source)) {
            LOADS.clear(player);
            return;
        }
        var state = level.getBlockState(source);
        if (!(state.getBlock() instanceof HangingCherriesBlock) || state.getValue(POLLINATED)
                || !state.canSurvive(level, source)) LOADS.clear(player);
    }

    /** The platform dispatches only an uncancelled standing main-hand brush click on a fruit branch. */
    public static void use(ServerPlayer player, BlockPos target, Direction face) {
        if (!player.server.isSameThread()) return;
        observe(player);
        var level = player.serverLevel();
        var brush = player.getMainHandItem();
        if (!survival(player) || player.isShiftKeyDown() || !brush.is(Items.BRUSH)
                || player.getCooldowns().isOnCooldown(Items.BRUSH) || !accessible(player, target)
                || !player.canInteractWithBlock(target, 0) || !player.mayUseItemAt(target, face, brush)) return;
        var state = level.getBlockState(target);
        if (!(state.getBlock() instanceof HangingCherriesBlock) || !state.canSurvive(level, target)) return;

        var load = LOADS.get(player);
        var source = load == null ? null : load.source();
        int age = state.getValue(AGE);
        var action = PollinationRules.choose(source, target, age, state.getValue(POLLINATED));
        switch (action) {
            case COLLECT -> {
                LOADS.collect(player, brush, player.getInventory().selected, level.getGameTime(), target);
                effect(level, target, 1.2F);
                listener.onAction(player, Action.COLLECT, target.immutable(), target.immutable());
            }
            case CANCEL -> LOADS.clear(player);
            case POLLINATE -> {
                var next = state.setValue(AGE, age + 1).setValue(POLLINATED, true);
                if (!level.setBlockAndUpdate(target, next)) return;
                LOADS.clear(player);
                brush.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
                effect(level, target, 1.5F);
                level.gameEvent(player, GameEvent.BLOCK_CHANGE, target);
                listener.onAction(player, Action.POLLINATE, source, target.immutable());
            }
            default -> {}
        }
        hint(player, action.name().toLowerCase(Locale.ROOT));
    }

    private static void effect(ServerLevel level, BlockPos pos, float pitch) {
        level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.BLOCKS, .6F, pitch);
    }

    static boolean bonus(ServerPlayer owner, BlockPos pos, BlockState state) {
        return state.getValue(POLLINATED) && owner.getMainHandItem().isEmpty() && survival(owner)
                && accessible(owner, pos) && owner.canInteractWithBlock(pos, 0)
                && owner.serverLevel().getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS);
    }

    static void harvested(ServerPlayer player, BlockPos pos) {
        listener.onAction(player, Action.HARVEST, pos.immutable(), pos.immutable());
        hint(player, "harvest");
    }

    static void removeBranch(ServerLevel level, BlockPos pos) {
        if (level.dimension() == Level.OVERWORLD) LOADS.removeBranch(pos);
    }

    public static void unload(ServerLevel level, int chunkX, int chunkZ) {
        if (level.dimension() == Level.OVERWORLD) LOADS.unload(chunkX, chunkZ);
    }

    public static void forget(ServerPlayer owner) {
        LOADS.clear(owner);
    }

    public static void clear() {
        LOADS.clear();
    }
}
