package com.abyssredemption.absmod.neoforge.arsenal;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.boss.GuardianRoleReviews;
import com.abyssredemption.absmod.combat.BlossomRelay;
import com.abyssredemption.absmod.combat.BossPressure;
import com.abyssredemption.absmod.combat.TechniqueTrials;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.event.common.*;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.DefaultGunAttachments;
import com.tacz.guns.block.AbstractGunSmithTableBlock;
import com.tacz.guns.block.entity.GunSmithTableBlockEntity;
import com.tacz.guns.inventory.GunSmithTableMenu;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.joml.Vector3f;

/** Loaded only with TaCZ. TaCZ owns all projectiles, hit resolution, reloads and ammunition. */
public final class PetalGuns {
    private static final net.neoforged.neoforge.registries.DeferredRegister<net.minecraft.core.particles.ParticleType<?>> PARTICLES =
            net.neoforged.neoforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.PARTICLE_TYPE, "absmod");
    public static final java.util.function.Supplier<net.minecraft.core.particles.SimpleParticleType> GLINT =
            PARTICLES.register("petal_glint", () -> new net.minecraft.core.particles.SimpleParticleType(false));

    private record Visit(ResourceLocation dimension, BlockPos pos, long tick, int container) {}

    private static final Map<ServerPlayer, Visit> VISITS = new WeakHashMap<>();
    private static final DustParticleOptions PINK = new DustParticleOptions(new Vector3f(1F, .52F, .76F), .79F);
    private static final DustParticleOptions WHITE = new DustParticleOptions(new Vector3f(1F, .94F, .98F), .65F);

    private PetalGuns() {}

    public static void register(IEventBus modBus) {
        PARTICLES.register(modBus);
        GuardianRoleReviews.bindGuns(shot -> shot instanceof EntityKineticBullet bullet
                && Petalweaver.owns(bullet.getGunId()));
        modBus.addListener((RegisterPayloadHandlersEvent event) ->
                event.registrar("1").playToServer(PetalUpgradePayload.TYPE, PetalUpgradePayload.CODEC,
                        (payload, context) -> upgrade((ServerPlayer) context.player(), payload)));
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) -> {
            if (!event.getTabKey().location().equals(com.abyssredemption.absmod.item.ModCreativeTab.ID)) return;
            for (var key : Petalweaver.all()) {
                if (TimelessAPI.getCommonGunIndex(key).isEmpty()) continue;
                var stack = GunItemBuilder.create().setId(key).setCount(1).setFireMode(FireMode.AUTO)
                        .putAllVirtualAttachment(DefaultGunAttachments.defaults(key)).build(event.getParameters().holders());
                if (!stack.isEmpty()) event.accept(stack);
            }
            if (TimelessAPI.getCommonAmmoIndex(Petalweaver.AMMO).isPresent())
                event.accept(AmmoItemBuilder.create().setId(Petalweaver.AMMO).setCount(1).build());
        });
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGHEST, (EntityJoinLevelEvent event) -> {
            if (event.getLevel().isClientSide() || event.loadedFromDisk()
                    || !(event.getEntity() instanceof EntityKineticBullet bullet)
                    || !(bullet.getOwner() instanceof ServerPlayer player) || !Petalweaver.owns(bullet.getGunId())) return;
            var weapon = player.getMainHandItem();
            if (bullet.getGunId().equals(source(weapon))) MasteryCombat.fired(player, weapon, bullet);
        });
        bus.addListener((net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) ->
                Petalweaver.stage(source(event.getItemStack())).filter(stage -> !stage.dark()).ifPresent(stage ->
                        event.getToolTip().add(com.abyssredemption.absmod.boss.GuardianJournal.challenge(stage.number()))));
        bus.addListener(PetalGuns::visit);
        bus.addListener(PetalGuns::opened);
        bus.addListener((PlayerContainerEvent.Close event) -> {
            if (event.getEntity() instanceof ServerPlayer player && event.getContainer() instanceof GunSmithTableMenu)
                VISITS.remove(player);
        });
        bus.addListener(EventPriority.HIGHEST, (GunShootEvent event) -> {
            if (inArena(event.getShooter())) event.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGHEST, (GunFireEvent event) -> {
            if (inArena(event.getShooter())) event.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGHEST, PetalGuns::beforeHit);
        bus.addListener(PetalGuns::impact);
        bus.addListener((GunFirePostEvent event) -> {
            if (!(event.getShooter() instanceof ServerPlayer player)
                    || !Petalweaver.owns(source(event.getGunItemStack())) || inArena(player)) return;
            // A short off-axis glint only after TaCZ has accepted the shot. No extra hit or projectile.
            var direction = player.getLookAngle();
            var side = new net.minecraft.world.phys.Vec3(-direction.z, 0, direction.x).normalize();
            var tip = player.getEyePosition().add(direction.scale(1.77)).add(0, -.17, 0);
            for (int sign : new int[]{-1, 1}) {
                var point = tip.add(side.scale(sign * .21));
                player.serverLevel().sendParticles(GLINT.get(), point.x, point.y, point.z, 1, .034, .03, .04, .012);
            }
        });
        bus.addListener((net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) -> {
            if (event.getNewDamage() > 0 && event.getEntity() instanceof Enemy
                    && event.getSource().getDirectEntity() instanceof com.tacz.guns.entity.EntityKineticBullet bullet
                    && Petalweaver.owns(bullet.getGunId()) && event.getSource().getEntity() instanceof ServerPlayer player) {
                // TaCZ can split one hit into normal and armor-bypassing damage for the same bullet.
                var data = bullet.getPersistentData();
                int victim = event.getEntity().getId();
                if (data.contains("absmod:petal_victim") && data.getInt("absmod:petal_victim") == victim) return;
                data.putInt("absmod:petal_victim", victim);
                BladeAdvancements.award(player, "petal_hit");
                BlossomRelay.hit(player, event.getEntity(), BlossomRelay.Role.GUN);
                TechniqueTrials.impact(player, bullet, event.getEntity(), BlossomRelay.Role.GUN);
            }
        });
        bus.addListener(PetalGuns::reload);
        GunPracticeHooks.register(bus);
    }

    private static boolean inArena(LivingEntity entity) {
        return entity != null && entity.level().dimension() == CherryArena.DIMENSION;
    }

    public static ResourceLocation source(ItemStack stack) {
        var gun = IGun.getIGunOrNull(stack);
        return gun == null ? null : gun.getGunId(stack);
    }

    private static void beforeHit(EntityHurtByGunEvent.Pre event) {
        if (inArena(event.getAttacker()) || event.getHurtEntity().level().dimension() == CherryArena.DIMENSION) {
            event.setCanceled(true);
            return;
        }
        if (!Petalweaver.owns(event.getGunId()) || !(event.getAttacker() instanceof ServerPlayer owner)) return;
        var target = BossPressure.ownerOfHit(event.getHurtEntity());
        if (target == owner || target.isAlliedTo(owner) || owner.isAlliedTo(target)
                || target instanceof Player other && (!owner.server.isPvpAllowed() || !owner.canHarmPlayer(other))
                || target instanceof TamableAnimal pet && pet.isOwnedBy(owner)) event.setCanceled(true);
    }

    private static void impact(EntityHurtByGunEvent.Post event) {
        if (!Petalweaver.owns(event.getGunId()) || !(event.getAttacker() instanceof ServerPlayer player)) return;
        var target = event.getHurtEntity();
        var level = player.serverLevel();
        var at = target.getBoundingBox().getCenter();
        level.sendParticles(PINK, at.x, at.y, at.z, 4, .26, .28, .26, .04);
        level.sendParticles(WHITE, at.x, at.y, at.z, 3, .32, .28, .32, .025);
        if (event.isHeadShot()) level.sendParticles(ParticleTypes.CHERRY_LEAVES,
                at.x, target.getEyeY(), at.z, 3, .24, .08, .24, .01);
    }

    private static void reload(GunFinishReloadEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !Petalweaver.owns(source(event.getGunItemStack()))) return;
        var stack = event.getGunItemStack();
        if (IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack) > 0)
            BladeAdvancements.award(player, "petal_reload");
    }

    // TaCZ caches the station ID in its menu. Recheck the live root even when the player clicked the other half.
    private static boolean isGunBench(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof AbstractGunSmithTableBlock block)) return false;
        var root = block.getRootPos(pos, state);
        return level.getBlockEntity(root) instanceof GunSmithTableBlockEntity station
                && Petalweaver.BENCH.equals(station.getId());
    }

    private static void visit(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && isGunBench(player, event.getPos())) {
            VISITS.put(player, new Visit(player.level().dimension().location(), event.getPos().immutable(),
                    player.level().getGameTime(), -1));
        }
    }

    private static void opened(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Visit visit = VISITS.remove(player);
        if (visit != null && event.getContainer() instanceof GunSmithTableMenu table
                && Petalweaver.BENCH.equals(table.getBlockId()) && visit.tick == player.level().getGameTime()) {
            VISITS.put(player, new Visit(visit.dimension, visit.pos, visit.tick, table.containerId));
            BladeAdvancements.award(player, "petal_bench");
        }
    }

    public static int find(Inventory inventory, Item material) {
        for (int i = 0; i < inventory.items.size(); ++i) if (inventory.items.get(i).is(material)) return i;
        return -1;
    }

    /** All conditions and both disjoint source slots are checked before replacing the stack. */
    static boolean upgrade(ServerPlayer player, PetalUpgradePayload request) {
        Visit visit = VISITS.get(player);
        var bag = player.getInventory();
        if (visit == null || !(player.containerMenu instanceof GunSmithTableMenu table)
                || !player.isAlive() || player.isSpectator() || player.isUsingItem()
                || !Petalweaver.BENCH.equals(table.getBlockId()) || request.menu() != table.containerId
                || request.menu() != visit.container || !player.level().dimension().location().equals(visit.dimension)
                || !player.canInteractWithBlock(visit.pos, 0) || !isGunBench(player, visit.pos)
                || request.slot() < 0 || request.slot() >= bag.items.size()) return false;
        ItemStack original = bag.items.get(request.slot());
        if (original.getCount() != 1 || !request.source().equals(source(original))) return false;
        var step = Petalweaver.upgrade(request.source(), request.convert()).orElse(null);
        if (step == null || TimelessAPI.getCommonGunIndex(step.result()).isEmpty()) return false;
        var operator = IGunOperator.fromLivingEntity(player);
        if (operator.getSynReloadState().getStateType() != ReloadState.StateType.NOT_RELOADING) {
            player.displayClientMessage(Component.translatable("arsenal.absmod.busy"), true);
            return false;
        }
        int first = find(bag, step.catalyst());
        int second = find(bag, step.material());
        if (!player.isCreative() && (first < 0 || second < 0 || first == second)) {
            player.displayClientMessage(Component.translatable("arsenal.absmod.missing"), true);
            return false;
        }
        var target = original.copy();
        var gun = IGun.getIGunOrNull(target);
        if (gun.getCurrentAmmoCount(target) > TimelessAPI.getCommonGunIndex(step.result()).orElseThrow()
                .getGunData().getAmmoAmount()) return false;
        gun.setGunId(target, step.result());
        if (!player.isCreative()) {
            bag.items.get(first).shrink(1);
            bag.items.get(second).shrink(1);
        }
        bag.setItem(request.slot(), target);
        bag.setChanged();
        player.inventoryMenu.broadcastFullState();
        table.broadcastChanges();
        player.serverLevel().playSound(null, visit.pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .9F, 1.27F);
        player.serverLevel().sendParticles(ParticleTypes.CHERRY_LEAVES, visit.pos.getX()+.5, visit.pos.getY()+1.15,
                visit.pos.getZ()+.5, 10, .38, .11, .38, .02);
        BladeAdvancements.award(player, request.source().getPath());
        BladeAdvancements.award(player, step.result().getPath());
        return true;
    }
}
