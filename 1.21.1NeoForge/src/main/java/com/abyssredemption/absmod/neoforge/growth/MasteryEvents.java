package com.abyssredemption.absmod.neoforge.growth;

import com.abyssredemption.absmod.combat.BladeAttackScope;
import com.abyssredemption.absmod.growth.BlossomBowRecipe;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class MasteryEvents {
    private MasteryEvents() {}

    public static void register(IEventBus modBus, WeaponMastery.OnDefeat feedback) {
        DeferredRegister<DataComponentType<?>> components = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, "absmod");
        components.register("weapon_mastery", () -> WeaponMastery.COMPONENT);
        components.register(modBus);
        DeferredRegister<RecipeSerializer<?>> recipes = DeferredRegister.create(Registries.RECIPE_SERIALIZER, "absmod");
        recipes.register("blossom_bow_crafting", () -> BlossomBowRecipe.SERIALIZER);
        recipes.register(modBus);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingDeathEvent event) -> {
            var source = event.getSource();
            if (event.isCanceled() || !(source.getEntity() instanceof ServerPlayer player)
                    || player instanceof FakePlayer || !player.server.isSameThread()) return;
            var target = event.getEntity();
            boolean blade = source.is(DamageTypes.PLAYER_ATTACK)
                    && (BladeAttackScope.primaryHit(player, target, source)
                    || BladeAttackScope.authorizedContact(player, source) instanceof EnderDragonPart part
                    && part.getParent() == target);
            var claim = MasteryCombat.capture(player, target, source, blade);
            if (claim == null) return;
            // The scoped attack ends immediately after damage. Only commit once all death listeners have run.
            var server = player.server;
            server.tell(new TickTask(server.getTickCount(), () -> {
                if (!event.isCanceled()) claim.commit(feedback);
            }));
        });
    }
}
