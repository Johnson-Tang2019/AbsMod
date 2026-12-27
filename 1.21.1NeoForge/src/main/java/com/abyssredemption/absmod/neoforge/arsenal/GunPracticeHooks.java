package com.abyssredemption.absmod.neoforge.arsenal;

import com.abyssredemption.absmod.combat.GunPractice;
import com.abyssredemption.absmod.item.Petalweaver;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFinishReloadEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.FeedType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Registered exclusively from the optional TaCZ integration. No ammo, entity or reload state is modified. */
final class GunPracticeHooks {
    private GunPracticeHooks() {}

    static void register(IEventBus bus) {
        GunPractice.bindAmmunition(GunPracticeHooks::ammo);
        bus.addListener(EventPriority.LOWEST, GunPracticeHooks::begin);
        bus.addListener(GunPracticeHooks::finish);
        bus.addListener(GunPracticeHooks::tick);
        bus.addListener((ServerStoppedEvent event) -> GunPractice.clear());
    }

    private static int ammo(ServerPlayer player, ItemStack stack) {
        if (stack.getCount() != 1 || player instanceof FakePlayer || player.getMainHandItem() != stack) return -1;
        var gun = IGun.getIGunOrNull(stack);
        if (gun == null) return -1;
        var id = gun.getGunId(stack);
        if (!Petalweaver.owns(id) || gun.useDummyAmmo(stack) || gun.useInventoryAmmo(stack)) return -1;
        var operator = IGunOperator.fromLivingEntity(player);
        if (!operator.needCheckAmmo() || !operator.consumesAmmoOrNot()) return -1;
        var index = TimelessAPI.getCommonGunIndex(id).orElse(null);
        if (index == null) return -1;
        var data = index.getGunData();
        var reload = data.getReloadData();
        if (!Petalweaver.AMMO.equals(data.getAmmoId()) || data.getBolt() != Bolt.OPEN_BOLT
                || reload == null || reload.getType() != FeedType.MAGAZINE || reload.isInfinite()) return -1;
        int rounds = gun.getCurrentAmmoCount(stack);
        return rounds >= 0 && rounds <= data.getAmmoAmount() ? rounds : -1;
    }

    private static void begin(GunReloadEvent event) {
        if (event.getLogicalSide() != LogicalSide.SERVER || event.isCanceled()
                || !(event.getEntity() instanceof ServerPlayer player) || !GunPractice.watching(player)) return;
        GunPractice.beginReload(player, event.getGunItemStack());
    }

    private static void finish(GunFinishReloadEvent event) {
        if (event.getLogicalSide() == LogicalSide.SERVER && event.getEntity() instanceof ServerPlayer player
                && GunPractice.watching(player)) GunPractice.finishReload(player, event.getGunItemStack());
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !GunPractice.watching(player)) return;
        // The start event itself is cancellable. Require one intervening server tick of real tactical loading.
        var state = IGunOperator.fromLivingEntity(player).getDataHolder().reloadStateType;
        GunPractice.tick(player, state != null && state.isReloadingTactical());
    }
}
