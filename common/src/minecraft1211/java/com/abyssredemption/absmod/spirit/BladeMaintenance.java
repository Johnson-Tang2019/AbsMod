package com.abyssredemption.absmod.spirit;

import com.abyssredemption.absmod.command.SoulCommands;
import com.abyssredemption.absmod.item.MeowBladeItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Read-only permission for maintenance of the actual sword in the owner's off hand. */
public final class BladeMaintenance {
    private BladeMaintenance() {}

    public static boolean allows(ServerPlayer player, ItemStack target) {
        if (target != player.getOffhandItem() || !(target.getItem() instanceof MeowBladeItem)) return false;
        var escrow = ResonanceEscrow.of(player);
        if (escrow.locked()) return false;
        // Preview slots can outlive the screen and never contain a deliverable item.
        for (int i = 0; i < ResonanceEscrow.INPUT_SLOTS; i++) if (!escrow.getItem(i).isEmpty()) return false;
        if (!target.has(BladeSoulComponents.REFERENCE)) return true;
        try {
            var record = BladeSoulStore.find(player.server).map(store -> BladeSoulService.requireRecord(store, target));
            if (record.isEmpty() || record.get().ownerId().filter(player.getUUID()::equals).isEmpty()) return false;
            // The target itself must be the sole loaded original. A spectral link is never an original.
            return SoulCommands.findLoadedCopies(player.server, record.get().soulId()).size() == 1;
        } catch (IllegalStateException invalidRecord) {
            return false;
        }
    }
}
