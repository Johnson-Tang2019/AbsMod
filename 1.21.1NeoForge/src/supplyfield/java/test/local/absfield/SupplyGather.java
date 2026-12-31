package test.local.absfield;

import java.util.List;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Test-only navigation, vanilla interaction and drop accounting. No item or block injection. */
final class SupplyGather {
    private final ServerPlayer player;
    private final ServerLevel level;
    private final boolean campaign;
    private SupplySpot spot;
    private Block previous;
    private long deadline;
    private int phase, countBefore, breaks;

    SupplyGather(ServerPlayer player) {
        this(player, false);
    }

    SupplyGather(ServerPlayer player, boolean campaign) {
        this.campaign = campaign;
        this.player = player;
        level = player.serverLevel();
    }

    static void check(boolean condition, String error) {
        if (!condition) throw new IllegalStateException(error);
    }

    int count(Item item) { return player.getInventory().countItem(item); }

    void select(Item requested) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            var stack = inv.items.get(i);
            if (requested == Items.AIR ? !stack.isEmpty() : !stack.is(requested)) continue;
            if (i >= 9) inv.pickSlot(i);
            else inv.selected = i;
            player.inventoryMenu.broadcastChanges();
            player.connection.send(new ClientboundSetCarriedItemPacket(inv.selected));
            return;
        }
        throw new IllegalStateException("No slot for " + requested);
    }

    void travel(BlockPos feet, Vec3 aim) {
        check(player.containerMenu == player.inventoryMenu, "Travel with open menu");
        if (campaign) System.out.println("PATH_MOVE tick=" + level.getGameTime() + " feet=" + feet.toShortString());
        player.teleportTo(level, feet.getX() + .5, feet.getY(), feet.getZ() + .5, 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
    }

    void interact(BlockPos target, Item hand, Direction side) {
        select(hand);
        check(player.canInteractWithBlock(target, 0.0), "Interaction out of reach " + target);
        var location = Vec3.atCenterOf(target).relative(side, .5);
        var hit = new BlockHitResult(location, side, target, false);
        var result = player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        check(result.consumesAction(), "Interaction failed " + target + " hand=" + hand + " result=" + result);
    }

    boolean harvest(List<BlockPos> sites, Block target, Item desired, int total, Item tool) {
        long now = level.getGameTime();
        if (now < deadline) return false;
        switch (phase) {
            case 0 -> {
                if (count(desired) >= total) return true;
                spot = SupplySpot.choose(player, target, sites, tool != Items.AIR);
                check(spot != null, "No reachable " + target + " total=" + count(desired));
                var at = spot.hit().getBlockPos();
                previous = level.getBlockState(at).getBlock();
                countBefore = count(desired);
                select(tool);
                travel(spot.feet(), spot.hit().getLocation());
                System.out.println("SUPPLY_AIM goal=" + target + " feet=" + spot.feet().toShortString()
                        + " hit=" + previous + " pos=" + at.toShortString() + " tool=" + tool);
                phase = 1;
                deadline = now + 7;
            }
            case 1 -> {
                var at = spot.hit().getBlockPos();
                var state = level.getBlockState(at);
                check(state.is(previous) && player.canInteractWithBlock(at, 0), "Moved beyond " + at);
                check(tool == Items.AIR ? player.getMainHandItem().isEmpty() : player.getMainHandItem().is(tool),
                        "Wrong tool for " + at);
                var ray = level.clip(new ClipContext(player.getEyePosition(),
                        SupplySpot.focus(level, spot.goal(), target),
                        ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
                check(ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(at), "Obstructed " + at
                        + " by " + ray.getType() + " " + ray.getBlockPos() + " from " + player.getEyePosition());
                if (state.is(target)) check(player.hasCorrectToolForDrops(state, level, at), "Wrong harvest tool");
                float step = state.getDestroyProgress(player, level, at);
                check(step > 0 && ++breaks <= (campaign ? 450 : 112), "Unsafe mining plan");
                player.gameMode.handleBlockBreakAction(at, Action.START_DESTROY_BLOCK, spot.hit().getDirection(),
                        level.getMaxBuildHeight(), 0);
                deadline = now + Math.max(1, (int) Math.ceil(1.0 / step));
                phase = 2;
            }
            case 2 -> {
                var at = spot.hit().getBlockPos();
                if (level.getBlockState(at).is(previous)) {
                    player.gameMode.handleBlockBreakAction(at, Action.STOP_DESTROY_BLOCK,
                            spot.hit().getDirection(), level.getMaxBuildHeight(), 0);
                }
                check(!level.getBlockState(at).is(previous), "Break rejected " + at);
                deadline = now + 14;
                phase = 3;
            }
            case 3 -> {
                var at = spot.hit().getBlockPos();
                // Abbreviate walking to the drops, respecting the normal pickup delay and player inventory.
                for (var drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(2))) {
                    if (!drop.hasPickUpDelay() && drop.isAlive() && player.distanceToSqr(drop) < 36
                            && drop.getItem().is(desired)) drop.playerTouch(player);
                }
                int gained = count(desired) - countBefore;
                System.out.println("SUPPLY_BREAK block=" + BuiltInRegistries.BLOCK.getKey(previous)
                        + " goal=" + BuiltInRegistries.BLOCK.getKey(target)
                        + " x=" + at.getX() + " y=" + at.getY() + " z=" + at.getZ()
                        + " tool=" + tool + " item=" + desired + " gained=" + gained + " total=" + count(desired) + " tick=" + now);
                // A natural blossom is a chance drop. A broken leaf need not yield one.
                if (previous == target && !(campaign && target == net.minecraft.world.level.block.Blocks.CHERRY_LEAVES))
                    check(gained > 0, "No pickup for " + target + " at " + at);
                phase = 0;
                deadline = 0;
            }
            default -> throw new IllegalStateException("Invalid mining phase");
        }
        return false;
    }

    Block aiming() { return phase == 1 ? previous : null; }
}
