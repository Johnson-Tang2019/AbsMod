package test.local.absfield;

import com.abyssredemption.absmod.item.Petalweaver;
import com.tacz.guns.api.event.common.GunFireSelectEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.util.DefaultGunAttachments;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;

/** Loaded only in the TaCZ profiles. The fixture supplies the gun once and never sets its mode again. */
final class InputGun {
    private static final ResourceLocation STOCK = ResourceLocation.fromNamespaceAndPath("tacz", "ak47");
    private static final ResourceLocation BLOSSOM = Petalweaver.id("blossom_gun");

    private InputGun() {}

    static void listen() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (GunFireSelectEvent event) -> {
            var stack = event.getGunItemStack();
            var id = IGun.getIGunOrNull(stack).getGunId(stack);
            HeavyInputField.trace("MODE", "side=" + event.getLogicalSide() + " owner=" + event.getShooter().getUUID()
                    + " id=" + id + " mode=" + state(stack, STOCK.equals(id)) + " canceled=" + event.isCanceled());
        });
    }

    static ItemStack build(ServerPlayer owner, boolean stock) {
        var id = stock ? STOCK : BLOSSOM;
        return GunItemBuilder.create().setId(id).setCount(1).setAmmoCount(8).setFireMode(FireMode.SEMI)
                .putAllVirtualAttachment(DefaultGunAttachments.defaults(id)).build(owner.registryAccess());
    }

    static String state(ItemStack stack, boolean stock) {
        var gun = IGun.getIGunOrNull(stack);
        HeavyInputField.check(gun != null && (stock ? STOCK : BLOSSOM).equals(gun.getGunId(stack)),
                "Unexpected gun in the selected test slot");
        return gun.getFireMode(stack).name() + "-" + gun.getCurrentAmmoCount(stack);
    }
}
