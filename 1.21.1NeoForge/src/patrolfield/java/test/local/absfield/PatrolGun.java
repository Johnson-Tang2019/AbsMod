package test.local.absfield;

import com.abyssredemption.absmod.item.Petalweaver;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.DefaultGunAttachments;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/** This class must never be loaded during the three-role patrol. */
final class PatrolGun {
    static ItemStack create(ServerPlayer player) {
        var id = Petalweaver.id("blossom_gun");
        return GunItemBuilder.create().setId(id).setCount(1).setAmmoCount(16)
                .setFireMode(FireMode.SEMI).putAllVirtualAttachment(DefaultGunAttachments.defaults(id))
                .build(player.registryAccess());
    }

    static int rounds(ItemStack gun) {
        return com.tacz.guns.api.item.IGun.getIGunOrNull(gun).getCurrentAmmoCount(gun);
    }

    static boolean bullet(Entity entity) { return entity instanceof EntityKineticBullet; }

    static boolean fire(LocalPlayer player) {
        return IClientPlayerGunOperator.fromLocalPlayer(player).shoot().name().equals("SUCCESS");
    }
}
