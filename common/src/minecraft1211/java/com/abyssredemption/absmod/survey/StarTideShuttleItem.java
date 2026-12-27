package com.abyssredemption.absmod.survey;

import static com.abyssredemption.absmod.survey.RoseWayfinderItem.feedback;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;

public final class StarTideShuttleItem extends Item {
    private static final int DURATION = 60, RANGE = 80, COOLDOWN = 1200;
    private static final Map<ServerPlayer, Journey> ACTIVE = new WeakHashMap<>();

    private record Journey(ResourceKey<Level> dimension, Vec3 origin, BlockPos mark, ItemStack stack, long started) {}

    public StarTideShuttleItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return DURATION;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tips, TooltipFlag flags) {
        tips.add(RoseWayfinderItem.text("hold_tip", DURATION / 20, RANGE));
        tips.add(RoseWayfinderItem.text("cost_tip", COOLDOWN / 20));
    }

    public static void combat(ServerPlayer player) {
        WaypointLedger.combat(player);
        if (ACTIVE.remove(player) != null) {
            feedback(player, "combat");
            if (player.getUseItem().getItem() instanceof StarTideShuttleItem) player.stopUsingItem();
        }
    }

    public static void forget(ServerPlayer player) {
        ACTIVE.remove(player);
    }

    private static ItemStack pearl(ServerPlayer player) {
        var inventory = player.getInventory();
        var plain = Items.ENDER_PEARL.getDefaultInstance();
        for (var stack : inventory.items) {
            if (ItemStack.isSameItemSameComponents(stack, plain)) return stack;
        }
        var other = player.getOffhandItem();
        return ItemStack.isSameItemSameComponents(other, plain) ? other : ItemStack.EMPTY;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player owner, InteractionHand hand) {
        var stack = owner.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
        // Client hands start on server acknowledgement. Rejecting a request cannot leave a phantom channel.
        if (!(owner instanceof ServerPlayer player)) return InteractionResultHolder.consume(stack);
        if (player.isUsingItem()) return InteractionResultHolder.fail(stack);
        String error = WaypointSite.user(player);
        if (error == null && !WaypointSite.aimingAtAir(player)) error = "air";
        var mark = WaypointLedger.marked(player);
        if (error == null && mark == null) error = "missing";
        var trip = new Journey(level.dimension(), player.position(), mark, stack, WaypointLedger.now(player));
        if (error == null) error = check(player, trip);
        if (error != null) {
            feedback(player, error, (WaypointLedger.remaining(player) + 19) / 20);
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        if (!player.isUsingItem() || player.getUseItem() != stack) return InteractionResultHolder.fail(stack);
        ACTIVE.put(player, trip);
        feedback(player, "hold", DURATION / 20);
        return InteractionResultHolder.consume(stack);
    }

    @Nullable
    private static String check(ServerPlayer player, Journey trip) {
        String error = WaypointSite.user(player);
        if (error != null) return error;
        if (player.getMainHandItem() != trip.stack || !trip.dimension.equals(player.level().dimension())
                || !trip.mark.equals(WaypointLedger.marked(player))
                || player.position().distanceToSqr(trip.origin) > 1.0E-6) return "interrupted";
        if (WaypointLedger.remaining(player) > 0) return "cooldown";
        var target = Vec3.atBottomCenterOf(trip.mark);
        double distance = player.distanceToSqr(target);
        if (distance <= 1) return "here";
        if (distance > RANGE * RANGE) return "far";
        if (pearl(player).isEmpty()) return "pearl";
        error = WaypointSite.departure(player);
        return error == null ? WaypointSite.check(player, target) : error;
    }

    @Override
    public void onUseTick(Level level, LivingEntity owner, ItemStack stack, int remaining) {
        if (!(owner instanceof ServerPlayer player)) return;
        var trip = ACTIVE.get(player);
        String error = trip == null || trip.stack != stack ? "interrupted" : check(player, trip);
        if (error != null) {
            ACTIVE.remove(player);
            player.stopUsingItem();
            feedback(player, error);
        } else if (remaining < DURATION && remaining % 20 == 0) {
            feedback(player, "hold", remaining / 20);
        }
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity owner, int remaining) {
        if (owner instanceof ServerPlayer player && ACTIVE.remove(player) != null) feedback(player, "interrupted");
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity owner) {
        if (!(owner instanceof ServerPlayer player)) return stack;
        var trip = ACTIVE.remove(player);
        if (trip == null || stack != trip.stack || WaypointLedger.now(player) - trip.started < DURATION - 1L) {
            feedback(player, "interrupted");
            return stack;
        }
        String error = check(player, trip);
        if (error == null) {
            var target = Vec3.atBottomCenterOf(trip.mark);
            var event = NeoForge.EVENT_BUS.post(new EntityTeleportEvent(player, target.x, target.y, target.z));
            // A redirected teleport is not a return to the chosen marker. Never charge or follow that redirect.
            if (event.isCanceled() || event.getTargetX() != target.x || event.getTargetY() != target.y
                    || event.getTargetZ() != target.z) error = "denied";
            else if (!player.isUsingItem() || player.getUseItem() != stack) error = "interrupted";
            else error = check(player, trip);
            if (error == null) {
                var payment = pearl(player);
                // Same dimension only. The cross-level overload adds a POST_TELEPORT chunk ticket.
                player.connection.teleport(target.x, target.y, target.z, player.getYRot(), player.getXRot());
                if (player.position().distanceToSqr(target) > 1.0E-6 || !trip.dimension.equals(player.level().dimension())) {
                    feedback(player, "denied");
                    return stack;
                }
                player.setDeltaMovement(Vec3.ZERO);
                player.resetFallDistance();
                payment.shrink(1);
                player.getInventory().setChanged();
                WaypointLedger.lock(player, COOLDOWN);
                player.getCooldowns().addCooldown(this, COOLDOWN);
                BladeAdvancements.award(player, "survey/return");
                feedback(player, "success", COOLDOWN / 20);
                return stack;
            }
        }
        feedback(player, error);
        return stack;
    }
}
