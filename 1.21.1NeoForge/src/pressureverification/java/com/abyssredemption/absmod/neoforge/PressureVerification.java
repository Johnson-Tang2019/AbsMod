package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.MoonveilRitual;
import com.abyssredemption.absmod.combat.BladeAttackExecutor;
import com.abyssredemption.absmod.combat.BladeComboAttributes;
import com.abyssredemption.absmod.combat.BlossomRelay;
import com.abyssredemption.absmod.combat.BossPressure;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.item.BlossomStaffItem;
import com.abyssredemption.absmod.item.DarkBladeStage;
import com.abyssredemption.absmod.item.MeowBladeStage;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** An isolated, synchronous combat probe. Only the temporary targets and their projectiles are discarded. */
public final class PressureVerification {
    private final ServerPlayer player;
    private final BlockPos altar;
    private final List<Entity> spawned = new ArrayList<>();
    private final List<Item> weaponPool = BuiltInRegistries.ITEM.stream()
            .filter(it -> it instanceof BlossomStaffItem || it instanceof BlossomBowItem).toList();
    private final List<Float> factors = new ArrayList<>();
    private LivingEntity primary;

    private PressureVerification(ServerPlayer player) {
        this.player = player;
        var chunk = player.chunkPosition();
        altar = new BlockPos(chunk.getMiddleBlockX(), player.level().getMaxBuildHeight() - 24, chunk.getMiddleBlockZ());
    }

    public static void run(ServerPlayer player) {
        new PressureVerification(player).verify();
    }

    private void verify() {
        var level = player.serverLevel();
        check(Boolean.getBoolean("absmod.pressureTest"), "explicit isolated combat fixture required");
        check(player.server.isSameThread() && player.isAlive() && level.dimension() == Level.OVERWORLD
                && level.getDifficulty() != Difficulty.PEACEFUL && level.isPositionEntityTicking(altar),
                "need a ticking non-peaceful Overworld");
        check(weaponPool.stream().noneMatch(player.getCooldowns()::isOnCooldown), "wait for bow and staff cooldowns");
        check(weaponPool.stream().filter(i -> i instanceof BlossomStaffItem).count() == 17, "staff registry");
        var original = player.position();
        var mode = player.gameMode.getGameModeForPlayer();
        var hand = player.getMainHandItem();
        var off = player.getOffhandItem();
        var motion = player.getDeltaMovement();
        var hunger = new net.minecraft.nbt.CompoundTag();
        player.getFoodData().addAdditionalSaveData(hunger);
        var lastVictim = player.getLastHurtMob();
        float yaw = player.getYRot(), pitch = player.getXRot(), fall = player.fallDistance;
        float head = player.getYHeadRot(), oldHead = player.yHeadRotO;
        float oldYaw = player.yRotO, oldPitch = player.xRotO;
        boolean sneak = player.isShiftKeyDown(), sprint = player.isSprinting(), ground = player.onGround();
        boolean flying = player.getAbilities().flying;
        var damage = player.getAttribute(Attributes.ATTACK_DAMAGE);
        var oldDamage = damage.getModifier(Item.BASE_ATTACK_DAMAGE_ID);
        var damageId = ResourceLocation.parse("absmod:combo_damage");
        var speedId = ResourceLocation.parse("absmod:combo_speed");
        var speed = player.getAttribute(Attributes.ATTACK_SPEED);
        var oldCombo = damage.getModifier(damageId);
        var oldSpeed = speed.getModifier(speedId);
        var floor = BlockPos.betweenClosedStream(altar.offset(-3, 0, -4), altar.offset(3, 0, 2))
                .map(BlockPos::immutable).toList();
        for (var pos : floor) check(level.getBlockState(pos).is(Blocks.AIR), "occupied sky pad");
        check(level.getEntitiesOfClass(LivingEntity.class, new AABB(altar).inflate(9)).isEmpty(), "occupied range");
        Consumer<LivingIncomingDamageEvent> monitor = event -> {
            if (event.getEntity() == primary && event.getSource().getEntity() == player)
                factors.add(event.getAmount() / event.getOriginalAmount());
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingIncomingDamageEvent.class, monitor);
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(altar.getX() + .5, altar.getY() + 1, altar.getZ() - 2.5);
            player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            face(0, 0);
            player.setSprinting(false);
            player.setOnGround(true);
            player.fallDistance = 0;
            for (var pos : floor) level.setBlock(pos, Blocks.BIRCH_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);
            blade(MeowBladeStage.STAGE_1, 0, true, 1);
            blade(MeowBladeStage.STAGE_9, 0, false, 1);
            blade(MeowBladeStage.STAGE_9, 0, true, .56F);
            blade(MeowBladeStage.STAGE_9, 20, true, .42F);
            blade(DarkBladeStage.STAGE_8, 0, true, .96F);
            BladeComboAttributes.update(player, 0);
            damage.removeModifier(Item.BASE_ATTACK_DAMAGE_ID);
            bow(false, true, true);
            bow(true, false, true);
            bow(true, true, false);
            bow(true, true, true);
            for (boolean dark : new boolean[]{false, true}) {
                staff(dark, "air");
                staff(dark, "ordinary");
                staff(dark, "splash");
                staff(dark, "solo");
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(monitor);
            reset();
            for (var pos : floor) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            player.setItemSlot(EquipmentSlot.MAINHAND, hand);
            player.setItemSlot(EquipmentSlot.OFFHAND, off);
            damage.removeModifier(Item.BASE_ATTACK_DAMAGE_ID);
            damage.removeModifier(damageId);
            speed.removeModifier(speedId);
            if (oldDamage != null) damage.addTransientModifier(oldDamage);
            if (oldCombo != null) damage.addTransientModifier(oldCombo);
            if (oldSpeed != null) speed.addTransientModifier(oldSpeed);
            player.setPos(original);
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.setYHeadRot(head);
            player.yHeadRotO = oldHead;
            player.yRotO = oldYaw;
            player.xRotO = oldPitch;
            player.setShiftKeyDown(sneak);
            player.setSprinting(sprint);
            player.setOnGround(ground);
            player.fallDistance = fall;
            player.setDeltaMovement(motion);
            player.getFoodData().readAdditionalSaveData(hunger);
            player.setLastHurtMob(lastVictim);
            player.setGameMode(mode);
            player.getAbilities().flying = flying;
            player.onUpdateAbilities();
            player.inventoryMenu.broadcastChanges();
        }
        LogUtils.getLogger().info("PRESSURE_PASS blade=5 arrow=4 staff=8 staves=17");
    }

    private void reset() {
        for (Entity entity : spawned) {
            if (entity instanceof GuardianEncounter guardian) guardian.endEncounter();
            entity.discard();
        }
        spawned.clear();
        primary = null;
        factors.clear();
        BlossomRelay.clear(player);
        for (Item item : weaponPool) {
            if (player.getCooldowns().isOnCooldown(item)) player.getCooldowns().removeCooldown(item);
        }
    }

    private LivingEntity ordinary(int offset) {
        var mob = EntityType.RAVAGER.create(player.serverLevel());
        mob.moveTo(altar.getX() + .5 + offset, altar.getY() + 1, altar.getZ() + .5, 180, 0);
        check(!BossPressure.applies(mob) && player.serverLevel().addFreshEntity(mob), "ordinary target");
        spawned.add(mob);
        return mob;
    }

    private void target(boolean boss) {
        reset();
        player.setShiftKeyDown(false);
        if (boss) {
            player.setShiftKeyDown(true);
            player.setItemSlot(EquipmentSlot.MAINHAND, item("cherry_crystal"));
            player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.FEATHER));
            MoonveilRitual.invoke(player, altar);
            player.setShiftKeyDown(false);
            var results = player.serverLevel().getEntitiesOfClass(GuardianEncounter.class, new AABB(altar).inflate(3));
            check(results.size() == 1 && results.getFirst().kind() == GuardianKind.DEW_CRANE, "crane ritual");
            primary = results.getFirst();
            spawned.add(primary);
        } else primary = ordinary(0);
        player.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        var delta = primary.getBoundingBox().getCenter().subtract(player.getEyePosition());
        face((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)),
                (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
    }

    // LivingEntity.getViewYRot(1) uses head yaw. No intervening tick aligns it with body yaw here.
    private void face(float yaw, float pitch) {
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.setYHeadRot(yaw);
        player.yHeadRotO = yaw;
        player.yRotO = yaw;
        player.xRotO = pitch;
    }

    private void blade(BladeStage stage, int stacks, boolean boss, float expected) {
        target(boss);
        var sword = item(stage.itemId());
        player.setItemSlot(EquipmentSlot.MAINHAND, sword);
        // The whole fixture runs in one tick. Apply the real weapon modifier before its normal equipment update.
        var damage = player.getAttribute(Attributes.ATTACK_DAMAGE);
        damage.removeModifier(Item.BASE_ATTACK_DAMAGE_ID);
        sword.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.equals(Attributes.ATTACK_DAMAGE)) damage.addTransientModifier(modifier);
        });
        BladeComboAttributes.update(player, stacks);
        var hit = BladeAttackExecutor.pick(player);
        check(hit instanceof EntityHitResult result && result.getEntity() == primary, "melee aim " + stage
                + " eye=" + player.getEyePosition() + " view=" + player.getViewVector(1)
                + " target=" + primary.getBoundingBox() + " hit=" + hit);
        float health = primary.getHealth();
        check(BladeAttackExecutor.attack(player, hit), "rejected " + stage);
        measured("blade " + stage.itemId() + " stacks=" + stacks + " boss=" + boss, health, expected);
    }

    private void bow(boolean dark, boolean full, boolean boss) {
        target(boss);
        // Keep the ordinary control below lethal even on a maximum critical roll.
        var bow = item(dark ? (boss ? "dark_blossom_bow_stage_8" : "dark_blossom_bow_stage_7")
                : "blossom_bow_stage_9");
        player.setItemSlot(EquipmentSlot.MAINHAND, bow);
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.ARROW, 2));
        int charge = full ? 24 : 12;
        bow.releaseUsing(player.level(), player, bow.getUseDuration(player) - charge);
        var arrows = player.serverLevel().getEntitiesOfClass(AbstractArrow.class, new AABB(altar).inflate(7),
                a -> a.getOwner() == player);
        spawned.addAll(arrows);
        check(arrows.size() == 1, "bow projectile");
        var arrow = arrows.getFirst();
        check(arrow.getPersistentData().getBoolean("absmod:full_draw") == full
                && arrow.getPersistentData().getBoolean("absmod:dark_full_draw") == (dark && full), "draw markers");
        float health = primary.getHealth();
        for (int i = 0; i < 4 && factors.isEmpty() && !arrow.isRemoved(); ++i) arrow.tick();
        measured("arrow dark=" + dark + " full=" + full + " boss=" + boss, health, dark && full && boss ? 1.12F : 1);
    }

    private void measured(String label, float health, float expected) {
        float loss = health - primary.getHealth();
        check(loss > 0 && factors.size() == 1 && Math.abs(factors.getFirst() - expected) < .0001F,
                label + " expected=" + expected + " ratios=" + factors + " loss=" + loss);
        LogUtils.getLogger().info("PRESSURE_HIT {} ratio={} healthLoss={}", label, factors.getFirst(), loss);
    }

    private void staff(boolean dark, String mode) {
        if ("air".equals(mode)) {
            reset();
            face(0, 0);
        }
        else target(!"ordinary".equals(mode));
        LivingEntity extra = "splash".equals(mode) ? ordinary(2) : null;
        var staff = item(dark ? "dark_blossom_staff_stage_8" : "blossom_staff_stage_9");
        player.setItemSlot(EquipmentSlot.MAINHAND, staff);
        float before = primary == null ? 0 : primary.getHealth();
        check(player.gameMode.useItem(player, player.level(), staff, InteractionHand.MAIN_HAND).consumesAction(), "cast");
        if (primary != null) check(primary.getHealth() < before, "staff missed " + mode);
        if (extra != null) check(dark ? extra.getHealth() < extra.getMaxHealth()
                : extra.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN), "missing splash");
        int expected = "solo".equals(mode) ? (dark ? 22 : 17) : (dark ? 36 : 20);
        cooldown(expected);
        if ("solo".equals(mode)) {
            // Recast against an invulnerability window. The second spell must not qualify for focused recovery.
            float health = primary.getHealth();
            for (var item : weaponPool) player.getCooldowns().removeCooldown(item);
            check(player.gameMode.useItem(player, player.level(), staff, InteractionHand.MAIN_HAND).consumesAction()
                    && primary.getHealth() == health, "zero-loss cast");
            cooldown(dark ? 36 : 20);
        }
        LogUtils.getLogger().info("PRESSURE_STAFF dark={} target={} cooldown={}", dark, mode, expected);
    }

    private void cooldown(int expected) {
        for (var item : weaponPool) {
            if (!(item instanceof BlossomStaffItem)) continue;
            float next = player.getCooldowns().getCooldownPercent(item, 1);
            check(Math.abs(next - (1F - 1F / expected)) < .0001F, item + " expected=" + expected + " next=" + next);
        }
    }

    private static ItemStack item(String key) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:" + key)).orElseThrow());
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Pressure: " + message);
    }
}
