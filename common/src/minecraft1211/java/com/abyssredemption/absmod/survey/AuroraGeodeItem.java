package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.combat.BladeAttackExecutor;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/** Portable exploration aid. Progress belongs to the owner, never the geode or an FTB team. */
public final class AuroraGeodeItem extends Item {
    private static final int DURATION = 180 * 20;
    private static final int WAIT = 5 * 20;
    private static final String READY = "absmod:aurora_geode_ready";
    private static final String PREFIX = "survey.absmod.geode.";

    // Effect listeners may invoke another use synchronously. Keep this guard only for the current transaction.
    private final Set<UUID> applying = new HashSet<>();

    private enum Tone {
        DAWN("dawn", "dawn_opal", MobEffects.NIGHT_VISION, MobEffects.DIG_SPEED),
        EMBER("ember", "ember_silver_ingot", MobEffects.FIRE_RESISTANCE, MobEffects.WATER_BREATHING),
        STAR("star", "star_tide_crystal", MobEffects.SLOW_FALLING, MobEffects.JUMP);

        final String id, material;
        final Holder<MobEffect> first, second;

        Tone(String id, String material, Holder<MobEffect> first, Holder<MobEffect> second) {
            this.id = id;
            this.material = material;
            this.first = first;
            this.second = second;
        }

        static Tone forStack(ItemStack stack) {
            if (!stack.isEmpty()) {
                var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
                for (var tone : values()) if (Petalweaver.id(tone.material).equals(id)) return tone;
            }
            return null;
        }
    }

    public AuroraGeodeItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    private static MutableComponent text(String suffix, Object... args) {
        return Component.translatable(PREFIX + suffix, args);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(text("inspect").withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(text("tune", DURATION / 20, WAIT / 20).withStyle(ChatFormatting.GRAY));
        for (var tone : Tone.values()) lines.add(text(tone.id).withStyle(ChatFormatting.AQUA));
        lines.add(text("protect").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        var held = user.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || !held.is(this) || !user.isAlive() || user.isSpectator())
            return InteractionResultHolder.pass(held);
        if (user instanceof ServerPlayer player && connected(player) && applying.add(player.getUUID())) {
            try {
                interact(player, held);
            } finally {
                applying.remove(player.getUUID());
            }
        }
        return InteractionResultHolder.sidedSuccess(user.getItemInHand(hand), level.isClientSide());
    }

    private static boolean connected(ServerPlayer player) {
        return player.connection != null && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static AdvancementHolder entry(ServerPlayer player, String id) {
        var result = player.server.getAdvancements().get(Petalweaver.id("progression/survey/" + id));
        return result != null && result.value().criteria().keySet().equals(Set.of("complete")) ? result : null;
    }

    private static CompoundTag timing(ServerPlayer player) {
        var data = player.getPersistentData();
        if (data.contains(Player.PERSISTED_NBT_TAG) && !data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND))
            return null;
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        return saved.contains(READY) && !saved.contains(READY, Tag.TAG_LONG) ? null : saved;
    }

    private static boolean done(ServerPlayer player, String id) {
        var advancement = entry(player, id);
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static Component mark(ServerPlayer player, Tone tone) {
        return done(player, tone.id) ? text("yes").withStyle(ChatFormatting.GREEN)
                : text("no").withStyle(ChatFormatting.GRAY);
    }

    private void show(ServerPlayer player, Component message) {
        // A landmark compass refreshes the action bar. In that case report privately in chat instead.
        if (player.getOffhandItem().is(Items.COMPASS)) {
            if (!player.getCooldowns().isOnCooldown(this)) player.sendSystemMessage(message);
            player.getCooldowns().addCooldown(this, 20);
        } else player.displayClientMessage(message, true);
    }

    private void interact(ServerPlayer player, ItemStack held) {
        if (!Expedition.eligible(player)) {
            show(player, text("mode"));
            return;
        }
        if (player.level().dimension() == CherryArena.DIMENSION) {
            show(player, text("arena"));
            return;
        }
        // The client may fall through to air-use after a block or entity declines its own interaction.
        if (player.pick(player.blockInteractionRange(), 1, false).getType() != HitResult.Type.MISS
                || BladeAttackExecutor.pick(player).getType() != HitResult.Type.MISS) {
            show(player, text("air"));
            return;
        }
        var saved = timing(player);
        if (saved == null
                || entry(player, "aurora") == null || entry(player, "dawn") == null
                || entry(player, "ember") == null || entry(player, "star") == null) {
            show(player, text("unavailable"));
            return;
        }
        long now = player.server.overworld().getGameTime();
        long remaining = saved.getLong(READY) - now;
        boolean waiting = remaining > 0 && remaining <= WAIT;
        var status = waiting ? text("wait", (remaining + 19) / 20) : text("ready");
        if (!player.isShiftKeyDown()) {
            show(player, text("status", mark(player, Tone.DAWN), mark(player, Tone.EMBER),
                    mark(player, Tone.STAR), status));
            return;
        }
        if (waiting) {
            show(player, status);
            return;
        }
        var fuel = player.getOffhandItem();
        var tone = Tone.forStack(fuel);
        if (tone == null) {
            show(player, text("fuel"));
            return;
        }
        // Never overwrite, extend or add a hidden fallback behind any existing effect of this pair.
        if (player.hasEffect(tone.first) || player.hasEffect(tone.second)) {
            show(player, text("active"));
            return;
        }
        if (!applyPair(player, held, fuel, tone, saved.getLong(READY))) {
            show(player, text("cancelled"));
            return;
        }
        if (!done(player, tone.id)) BladeAdvancements.award(player, "survey/" + tone.id);
        if (!done(player, "aurora") && done(player, "dawn") && done(player, "ember") && done(player, "star"))
            BladeAdvancements.award(player, "survey/aurora");
        player.awardStat(Stats.ITEM_USED.get(this));
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, player.getSoundSource(), .8F, 1.2F);
        show(player, text("success", text(tone.id), DURATION / 20, WAIT / 20));
    }

    private static boolean active(ServerPlayer player, MobEffectInstance effect) {
        return player.getEffect(effect.getEffect()) == effect && effect.getAmplifier() == 0
                && effect.getDuration() == DURATION;
    }

    private static void undo(ServerPlayer player, MobEffectInstance effect) {
        if (player.getEffect(effect.getEffect()) == effect) player.removeEffect(effect.getEffect());
    }

    private static boolean applyPair(ServerPlayer player, ItemStack held, ItemStack fuel, Tone tone, long previous) {
        var first = new MobEffectInstance(tone.first, DURATION, 0, false, false, true);
        var second = new MobEffectInstance(tone.second, DURATION, 0, false, false, true);
        int count = fuel.getCount();
        int slot = player.getInventory().selected;
        var level = player.level();
        boolean committed = false;
        try {
            if (!player.addEffect(first, player) || !active(player, first) || player.hasEffect(tone.second)
                    || !player.addEffect(second, player) || !active(player, second) || !active(player, first))
                return false;
            // A callback may have changed the player or inventory. Charge only the original offhand stack.
            if (!connected(player) || !Expedition.eligible(player) || player.level() != level
                    || player.getInventory().selected != slot || player.getMainHandItem() != held
                    || held.isEmpty() || player.getOffhandItem() != fuel || fuel.getCount() != count
                    || !player.isShiftKeyDown()) return false;
            // Read again after both callbacks so an unrelated persisted record is never replaced.
            var saved = timing(player);
            if (saved == null || saved.getLong(READY) != previous) return false;
            saved.putLong(READY, player.server.overworld().getGameTime() + WAIT);
            player.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
            fuel.shrink(1);
            committed = true;
            return true;
        } finally {
            if (!committed) {
                undo(player, second);
                undo(player, first);
            }
        }
    }
}
