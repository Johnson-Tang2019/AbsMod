package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import static com.abyssredemption.absmod.survey.VeinSurvey.Target;
import static com.abyssredemption.absmod.survey.VeinSurvey.text;

/** The player owns the filter and deadline. Lending a lens never transfers either one. */
public final class VeinLensItem extends Item {
    private static final String MODE = "absmod:vein_lens_mode";
    private static final String READY = "absmod:vein_lens_ready";
    private static final int WAIT_TICKS = 100;

    public VeinLensItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(text("use", VeinSurvey.RADIUS, WAIT_TICKS / 20).withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(text("switch").withStyle(ChatFormatting.GRAY));
    }

    private static Target selected(CompoundTag saved, List<Target> modes) {
        String id = saved.getString(MODE);
        for (var mode : modes) if (mode.id().equals(id)) return mode;
        return Target.AUTO;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity carrier, int slot, boolean active) {
        // No block search on a tick. Discard only a filter that cannot apply in the new dimension.
        if (!(carrier instanceof ServerPlayer player) || !active) return;
        var data = player.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return;
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (saved.contains(MODE, Tag.TAG_STRING) && selected(saved, VeinSurvey.modes(level)) == Target.AUTO)
            saved.remove(MODE);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        var stack = user.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || !stack.is(this) || user.isSpectator() || !user.isAlive())
            return InteractionResultHolder.pass(stack);
        // No useOn override. Containers and other block interactions retain normal priority.
        if (user instanceof ServerPlayer player && player.connection != null
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player) inspect(player);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    private static void show(ServerPlayer player, Component hint) {
        // An active landmark compass refreshes the action bar every ten ticks.
        if (player.getOffhandItem().is(Items.COMPASS)) player.sendSystemMessage(hint);
        else player.displayClientMessage(hint, true);
    }

    private void inspect(ServerPlayer player) {
        var modes = VeinSurvey.modes(player.level());
        var data = player.getPersistentData();
        if (data.contains(Player.PERSISTED_NBT_TAG) && !data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) {
            show(player, text("unavailable"));
            return;
        }
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (saved.contains(MODE) && !saved.contains(MODE, Tag.TAG_STRING)
                || saved.contains(READY) && !saved.contains(READY, Tag.TAG_LONG)) {
            show(player, text("unavailable"));
            return;
        }
        var target = selected(saved, modes);
        if (target == Target.AUTO) saved.remove(MODE);
        if (modes.isEmpty()) {
            player.displayClientMessage(text("unsupported"), true);
            return;
        }
        if (player.isShiftKeyDown()) {
            var next = modes.get((modes.indexOf(target) + 1) % modes.size());
            if (next == Target.AUTO) saved.remove(MODE);
            else saved.putString(MODE, next.id());
            data.put(Player.PERSISTED_NBT_TAG, saved);
            player.getCooldowns().addCooldown(this, 6);
            show(player, text("mode", next.label()));
            return;
        }
        long now = player.server.overworld().getGameTime();
        long remaining = saved.getLong(READY) - now;
        if (remaining > 0 && remaining <= WAIT_TICKS) {
            player.displayClientMessage(text("wait", target.label(), (remaining + 19) / 20), true);
            return;
        }
        saved.putLong(READY, now + WAIT_TICKS);
        data.put(Player.PERSISTED_NBT_TAG, saved);
        var echo = VeinSurvey.nearest(player.serverLevel(), player.blockPosition(), target);
        if (echo == null) {
            show(player, text("quiet", target.label()));
            return;
        }
        show(player, echo.describe());
        SurveyTrek.heard(player, echo);
        Geology.heard(player, echo);
        if (Expedition.eligible(player)) BladeAdvancements.award(player, "survey/signal");
    }
}
