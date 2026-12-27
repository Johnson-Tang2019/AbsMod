package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.GuardianDamage.Source;
import com.abyssredemption.absmod.combat.BladeAttackScope;
import com.abyssredemption.absmod.combat.BossPressure;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.item.MeowBladeItem;
import java.util.Objects;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;

/** Server-only observation. A report never decides eligibility, damage, weapon mastery or drops. */
public final class GuardianRoleReviews {
    private static Predicate<Projectile> petalBullet = projectile -> false;

    private GuardianRoleReviews() {}

    /** The optional integration supplies the bullet type and gun ID, without a TaCZ linkage in common. */
    public static void bindGuns(Predicate<Projectile> check) {
        petalBullet = Objects.requireNonNull(check);
    }

    /** A missing, legacy, damaged or unmatched report has no implied zeroes. */
    @Nullable
    public static GuardianDamage snapshot(ServerPlayer player, GuardianKind kind) {
        var data = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var summary = data.getCompound(GuardianReviews.ROOT).getCompound(kind.id());
        if (!GuardianRoleRows.typedSummary(summary)) return null;
        return GuardianRoleRows.read(data, kind.id(), kind.health(), GuardianReviews.snapshot(player, kind));
    }

    static Source source(GuardianEncounter guardian, DamageSource source) {
        if (!(source.getEntity() instanceof ServerPlayer owner) || owner.level() != guardian.level())
            return Source.OTHER;
        var direct = source.getDirectEntity();
        if (direct == owner) {
            if (source.is(DamageTypes.PLAYER_ATTACK) && BladeAttackScope.primaryHit(owner, guardian, source)
                    && BladeAttackScope.authorizedWeapon(owner, source) instanceof ItemStack original
                    && original.getItem() instanceof MeowBladeItem) return Source.BLADE;
            // Only the staff's scoped boss impact is marked. Unrelated magic and splash lack this proof.
            if (source.is(DamageTypes.INDIRECT_MAGIC) && owner.getUUID().equals(BossPressure.rangedOwner(guardian, source)))
                return Source.STAFF;
        }
        if (direct instanceof Projectile shot && shot.getOwner() == owner && shot.level() == guardian.level()) {
            if (shot instanceof AbstractArrow arrow) {
                // The actual launch weapon survives a hand swap. Short draws do not carry mastery permits.
                var bow = arrow.getWeaponItem();
                if (bow != null && bow.getItem() instanceof BlossomBowItem) return Source.BOW;
                if (bow == null && arrow.getPersistentData().getBoolean("absmod:full_draw")
                        && MasteryCombat.boundProjectile(owner, shot)) return Source.BOW;
            } else if (petalBullet.test(shot) && MasteryCombat.boundProjectile(owner, shot)) return Source.GUN;
        }
        return Source.OTHER;
    }
}
