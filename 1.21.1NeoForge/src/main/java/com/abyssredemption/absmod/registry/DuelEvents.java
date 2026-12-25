package com.abyssredemption.absmod.registry;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.garden.*;
import com.abyssredemption.absmod.item.BlossomStaffItem;
import com.abyssredemption.absmod.network.FinisherPayload;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.*;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.tick.*;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class DuelEvents {
    private DuelEvents() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((LevelTickEvent.Post event) -> {
            if (event.getLevel() instanceof ServerLevel level && level.dimension() == CherryArena.DIMENSION
                    && level.getGameTime() % 20 == 0) GardenDuel.ensureGuide(level);
        });
        bus.addListener((EntityJoinLevelEvent event) -> {
            if (!event.getLevel().isClientSide && GardenDuel.legacy(event.getEntity())) event.setCanceled(true);
        });
        bus.addListener((PlayerInteractEvent.EntityInteract event) -> {
            if (!GardenDuel.guide(event.getTarget())) return;
            if (event.getEntity() instanceof ServerPlayer player && !player.isSpectator()) GardenDuel.meet(player);
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
            event.setCanceled(true);
        });
        bus.addListener((net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) -> {
            if (event.getProjectile().level().dimension() == CherryArena.DIMENSION &&
                    (event.getProjectile() instanceof net.minecraft.world.entity.projectile.ThrownPotion
                    || event.getProjectile() instanceof net.minecraft.world.entity.projectile.AbstractHurtingProjectile)) {
                event.setCanceled(true);
                if (!event.getProjectile().level().isClientSide) event.getProjectile().discard();
            }
        });
        bus.addListener(DuelEvents::use);
        bus.addListener(DuelEvents::cushion);
        bus.addListener(DuelEvents::login);
        bus.addListener(EventPriority.HIGHEST, DuelEvents::damage);
        bus.addListener(EventPriority.LOWEST, DuelEvents::finish);
        bus.addListener((LivingDropsEvent event) -> {
            if (GardenDuel.opponent(event.getEntity())) event.getDrops().clear();
        });
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var type = NeoForgeRegistries.ATTACHMENT_TYPES.get(ResourceLocation.fromNamespaceAndPath(GardenPath.DAO, "cultivation"));
        if (type == null) return;
        // Preserve existing practitioners. Passive starting qi alone is not earned progress.
        if (GardenPath.unlocked(player) || player.getData(type) instanceof DaoProgress data &&
                (data.getRealm() > 0 || data.getStage() > 0 || data.getRealmProgress() > 0 || data.getSect() > 0))
            GardenPath.unlock(player);
    }

    private static void use(PlayerInteractEvent.RightClickItem event) {
        var item = event.getItemStack().getItem();
        boolean restricted = event.getLevel().dimension() == CherryArena.DIMENSION
                && (item instanceof ProjectileWeaponItem || item instanceof BlossomStaffItem
                || item instanceof TridentItem || item instanceof ThrowablePotionItem || item instanceof WindChargeItem);
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
        boolean pill = id.getNamespace().equals(GardenPath.DAO) && id.getPath().equals("dan");
        if (!restricted && (!pill || !(event.getEntity() instanceof ServerPlayer user) || GardenPath.unlocked(user))) return;
        if (event.getEntity() instanceof ServerPlayer player) GardenPath.message(player, restricted ? "melee" : "locked");
        event.setCancellationResult(InteractionResult.FAIL);
        event.setCanceled(true);
    }

    private static void cushion(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || GardenPath.unlocked(player)) return;
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(event.getLevel().getBlockState(event.getPos()).getBlock());
        if (!id.getNamespace().equals(GardenPath.DAO) || !id.getPath().equals("putuan")) return;
        GardenPath.message(player, "locked");
        event.setCancellationResult(InteractionResult.FAIL);
        event.setCanceled(true);
    }

    private static void damage(LivingIncomingDamageEvent event) {
        var target = event.getEntity();
        if (target.level().dimension() != CherryArena.DIMENSION) return;
        var source = event.getSource();
        var attacker = source.getEntity();
        if (GardenDuel.opponent(target) && !GardenDuel.belongsTo(target, attacker)
                || attacker != null && GardenDuel.opponent(attacker) && !GardenDuel.belongsTo(attacker, target)) {
            event.setCanceled(true);
            return;
        }
        if (attacker == null && !(source.getDirectEntity() instanceof Projectile)) return;
        if (!GardenDuel.melee(source) || attacker.distanceToSqr(target) > Math.pow(5 + target.getBbWidth() / 2, 2)) {
            event.setCanceled(true);
        }
    }

    private static void finish(LivingDeathEvent event) {
        var victim = event.getEntity();
        if (victim.level().dimension() != CherryArena.DIMENSION || !GardenDuel.melee(event.getSource())
                || !(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        if (GardenDuel.belongsTo(victim, player)) {
            if (((TrialGuard)victim).advanced()) {
                boolean first = !GardenPath.done(player, "petal_mastery");
                BladeAdvancements.award(player, "petal_mastery");
                GardenPath.message(player, first ? "mastered" : "again");
            } else {
                BladeAdvancements.award(player, "garden_duel");
                GardenPath.message(player, "victory");
            }
        } else if (!CherryArena.isBoss(victim) && !(victim instanceof ServerPlayer)) return;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
                new FinisherPayload(player.getUUID(), victim.getBoundingBox().getCenter()));
    }
}
