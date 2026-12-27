package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class RoseWayfinderItem extends Item {
    private static final String[] HEADINGS = {"east", "south_east", "south", "south_west",
            "west", "north_west", "north", "north_east"};
    private static final DustParticleOptions DUST = new DustParticleOptions(new Vector3f(1, .56f, .75f), .9f);

    public RoseWayfinderItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    static Component text(String key, Object... values) {
        return Component.translatable("waypoint.absmod." + key, values);
    }

    static void feedback(ServerPlayer player, String key, Object... values) {
        boolean shareBar = player.getOffhandItem().is(Items.COMPASS)
                && (key.equals("guide") || key.equals("marked") || key.equals("replaced") || key.equals("success"));
        player.displayClientMessage(text(key, values), !shareBar);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tips, TooltipFlag flags) {
        tips.add(text("mark_tip"));
        tips.add(text("guide_tip"));
        tips.add(Component.translatable("trek.absmod.tip"));
        tips.add(Component.translatable("patrol.absmod.tip"));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player owner, InteractionHand hand) {
        var stack = owner.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
        if (owner instanceof ServerPlayer player) {
            String error = WaypointSite.user(player);
            if (error == null && !WaypointSite.aimingAtAir(player)) error = "air";
            if (error == null && player.isShiftKeyDown()) {
                BlockPos feet = player.blockPosition();
                error = WaypointSite.departure(player);
                if (error == null) error = WaypointSite.check(player, Vec3.atBottomCenterOf(feet));
                if (error == null) {
                    var previous = WaypointLedger.marked(player);
                    WaypointLedger.mark(player, feet);
                    SurveyTrek.marked(player, feet, previous);
                    LanternPatrol.marked(player, feet, previous);
                    BladeAdvancements.award(player, "survey/mark");
                    feedback(player, previous != null ? "replaced" : "marked");
                }
            } else if (error == null) {
                var marker = WaypointLedger.marked(player);
                if (marker == null) error = "missing";
                else {
                    guide(player, marker);
                    if (!LanternPatrol.checkIn(player, marker)) SurveyTrek.checkIn(player, marker);
                }
            }
            if (error != null) feedback(player, error);
            player.getCooldowns().addCooldown(this, 12);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static void guide(ServerPlayer player, BlockPos marker) {
        var delta = Vec3.atBottomCenterOf(marker).subtract(player.position());
        if (delta.lengthSqr() <= 1) {
            feedback(player, "here");
            return;
        }
        int direction = (int) Math.round(Math.atan2(delta.z, delta.x) * 4 / Math.PI) & 7;
        var heading = text(delta.horizontalDistanceSqr() < 1 ? "vertical" : HEADINGS[direction]);
        var elevation = Math.abs(delta.y) < 1 ? text("level")
                : text(delta.y > 0 ? "up" : "down", Math.round(Math.abs(delta.y)));
        feedback(player, "guide", heading, Math.round(delta.length()), elevation);

        // Sending the six motes by recipient never looks up or loads the distant marker.
        var eye = player.getEyePosition().add(0, -.25, 0);
        var step = delta.normalize().scale(Math.min(.48, delta.length() / 6));
        for (int i = 1; i <= 6; i++) {
            var point = eye.add(step.scale(i));
            player.serverLevel().sendParticles(player, DUST, false, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
    }
}
