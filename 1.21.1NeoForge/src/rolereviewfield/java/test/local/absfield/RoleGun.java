package test.local.absfield;

import static test.local.absfield.RoleLedger.check;

import com.abyssredemption.absmod.item.Petalweaver;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.DefaultGunAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/** Optional TaCZ surface. The three-weapon run must not load this class. */
final class RoleGun {
    static final int CAPACITY = 40;
    private static final String GUN = "blossom_gun_stage_9";

    static ItemStack supply(ServerPlayer p) {
        var id = Petalweaver.id(GUN);
        return GunItemBuilder.create().setId(id).setCount(1).setAmmoCount(CAPACITY)
                .setFireMode(FireMode.SEMI).putAllVirtualAttachment(DefaultGunAttachments.defaults(id))
                .build(p.registryAccess());
    }

    static boolean bullet(Entity entity) {
        return entity instanceof EntityKineticBullet shot && Petalweaver.id(GUN).equals(shot.getGunId());
    }

    static int rounds(ItemStack stack) {
        var weapon = IGun.getIGunOrNull(stack);
        check(weapon != null && Petalweaver.id(GUN).equals(weapon.getGunId(stack))
                && weapon.getFireMode(stack) == FireMode.SEMI, "not the supplied rifle");
        return weapon.getCurrentAmmoCount(stack);
    }

    static void fire(Minecraft mc) {
        check(rounds(mc.player.getMainHandItem()) > 0, "out of rounds");
        var result = IClientPlayerGunOperator.fromLocalPlayer(mc.player).shoot();
        check(result == ShootResult.SUCCESS, "TaCZ rejected shot " + result);
    }
}
