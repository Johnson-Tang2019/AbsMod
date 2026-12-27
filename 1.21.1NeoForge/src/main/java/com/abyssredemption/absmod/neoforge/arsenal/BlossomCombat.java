package com.abyssredemption.absmod.neoforge.arsenal;

import com.abyssredemption.absmod.boss.GuardianJournal;
import com.abyssredemption.absmod.boss.MoonveilRitual;
import com.abyssredemption.absmod.combat.BlossomRelay;
import com.abyssredemption.absmod.combat.BossPressure;
import com.abyssredemption.absmod.combat.TechniqueTrials;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.item.BlossomStaffItem;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

public final class BlossomCombat {
    private BlossomCombat() {}

    public static void register() {
        BossPressure.bindMultipartParent(hit -> hit instanceof PartEntity<?> part ? part.getParent() : hit);
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(BlossomCombat::tips);
        bus.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) -> {
            float amount = event.getAmount();
            float tuned = BossPressure.incoming(
                    event.getEntity(), event.getSource(), amount);
            if (tuned != amount) event.setAmount(tuned);
        });
        bus.addListener((LivingDamageEvent.Post event) -> {
            if (event.getNewDamage() <= 0 || !(event.getEntity() instanceof Enemy)
                    || !(event.getSource().getEntity() instanceof ServerPlayer player)
                    || !(event.getSource().getDirectEntity() instanceof AbstractArrow arrow)
                    || !arrow.getPersistentData().getBoolean("absmod:full_draw")) return;
            var target = event.getEntity();
            player.serverLevel().sendParticles(ParticleTypes.CHERRY_LEAVES, target.getX(), target.getY(.8),
                    target.getZ(), 8, .34, .26, .34, .02);
            BladeAdvancements.award(player, "blossom_focus");
            BlossomRelay.hit(player, target, BlossomRelay.Role.BOW);
            TechniqueTrials.impact(player, arrow, target, BlossomRelay.Role.BOW);
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) clear(player);
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) clear(player);
        });
        bus.addListener((PlayerEvent.PlayerRespawnEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) TechniqueTrials.clear(player);
        });
    }

    private static void clear(ServerPlayer player) {
        BlossomRelay.clear(player);
        TechniqueTrials.clear(player);
    }

    private static void tips(ItemTooltipEvent event) {
        var item = event.getItemStack().getItem();
        if (item instanceof FieldGuideItem || MoonveilRitual.isCrystal(event.getItemStack())) {
            event.getToolTip().add(Component.translatable("guardian.absmod.journal_tip").withStyle(ChatFormatting.AQUA));
            if (item instanceof FieldGuideItem) event.getToolTip().add(
                    Component.translatable("guide.absmod.field_tip").withStyle(ChatFormatting.AQUA));
            return;
        }
        int tier;
        Component tip;
        if (item instanceof BlossomBowItem bow) {
            tier = bow.stage().dark() ? 0 : bow.stage().number();
            tip = Component.translatable(bow.stage().dark() ? "arsenal.absmod.bow.dark" : "arsenal.absmod.bow");
        } else if (item instanceof BlossomStaffItem staff) {
            var stage = staff.stage();
            tier = stage.dark() ? 0 : stage.number();
            tip = Component.translatable(stage.dark() ? "arsenal.absmod.staff.dark" : "arsenal.absmod.staff",
                    (int) stage.spellDamage(), stage.spellRecovery() / 20F);
        } else if (item instanceof MeowBladeItem blade) {
            tier = blade.stage().route() == BladeRoute.NORMAL ? blade.stage().number() : 0;
            tip = Component.translatable(tier == 0 ? "arsenal.absmod.blade.dark" : "arsenal.absmod.blade");
        } else return;
        event.getToolTip().add(tip.copy().withStyle(ChatFormatting.LIGHT_PURPLE));
        if (item instanceof BlossomStaffItem staff) {
            float seconds = BossPressure.focusedRecovery(staff.stage()) / 20F;
            event.getToolTip().add(Component.translatable("arsenal.absmod.focused", seconds).withStyle(ChatFormatting.GRAY));
        } else if (item instanceof BlossomBowItem bow && bow.stage().dark()) {
            event.getToolTip().add(Component.translatable("arsenal.absmod.dark_draw").withStyle(ChatFormatting.GRAY));
        }
        if (tier != 0) event.getToolTip().add(GuardianJournal.challenge(tier));
    }
}
