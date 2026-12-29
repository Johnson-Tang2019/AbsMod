package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.combat.BladePractice;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.mixin.MiningStateAccessor;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Server-authorized movement. Only the preference and shared deadline survive a session. */
public final class MineralSteps {
    public static final int COOLDOWN_TICKS = MineralStepRules.COOLDOWN_TICKS;
    public static final int FOLLOW_UP_TICKS = MineralStepRules.FOLLOW_UP_TICKS;
    public static final int EFFECT_TICKS = MineralStepRules.EFFECT_TICKS;
    private static final String KEY = "absmod:mineral_step";
    private static final String READY = "absmod:mineral_step_ready";
    private static final ResourceLocation[] UNLOCKS = {
            goal("field_temper/overworld"), goal("field_temper/nether"), goal("field_temper/end")
    };
    private static final ResourceLocation[] USED = {
            goal("mineral_step/dawn"), goal("mineral_step/ember"), goal("mineral_step/tide")
    };
    private static final Map<ServerPlayer, Long> NOTICES = new WeakHashMap<>();
    private static BiConsumer<ServerPlayer, Snapshot> updates = (player, snapshot) -> {};
    private static Predicate<ServerPlayer> windingUp = player -> true;

    private MineralSteps() {}

    public record Snapshot(int mode, int cooldownTicks, int durationTicks, boolean activated) {}

    public static void bindUpdates(BiConsumer<ServerPlayer, Snapshot> callback) {
        updates = Objects.requireNonNull(callback);
    }

    /** Do not authorize movement until the platform supplies the real heavy-attack state. */
    public static void bindWindup(Predicate<ServerPlayer> callback) {
        windingUp = Objects.requireNonNull(callback);
    }

    private static ResourceLocation goal(String suffix) {
        return ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + suffix);
    }

    /** Bits 0..2 mean valid definitions. Bits 4..6 mean the player personally earned each mark. */
    private static int progress(ServerPlayer player, ResourceLocation[] goals, int requested) {
        int flags = 0;
        for (int i = 0; i < goals.length; i++) {
            int bit = 1 << i;
            if ((requested & bit) == 0) continue;
            var holder = player.server.getAdvancements().get(goals[i]);
            if (holder == null || holder.value().criteria().size() != 1
                    || !holder.value().criteria().containsKey("complete")) continue;
            flags |= bit;
            if (player.getAdvancements().getOrStartProgress(holder).isDone()) flags |= bit << 4;
        }
        return flags;
    }

    public static boolean unlocked(ServerPlayer player, MineralStep mode) {
        int mask = MineralStepRules.required(mode);
        return mask == 0 || (progress(player, UNLOCKS, mask) >>> 4) == mask;
    }

    private static boolean valid(ServerPlayer player) {
        var root = player.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG)) return true;
        if (!root.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return false;
        var data = root.getCompound(Player.PERSISTED_NBT_TAG);
        return (!data.contains(KEY) || data.contains(KEY, Tag.TAG_STRING))
                && (!data.contains(READY) || data.contains(READY, Tag.TAG_LONG) && data.getLong(READY) >= 0);
    }

    public static MineralStep selected(ServerPlayer player) {
        if (!valid(player)) return MineralStep.OFF;
        var data = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var mode = MineralStep.byKey(data.getString(KEY));
        return unlocked(player, mode) ? mode : MineralStep.OFF;
    }

    static MineralStepRules.Palette palette(ServerPlayer player) {
        var data = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        String key = data.contains(KEY) ? data.getString(KEY) : MineralStep.OFF.key();
        return MineralStepRules.resolve(progress(player, UNLOCKS, 7), key, valid(player));
    }

    static boolean choose(ServerPlayer player, MineralStepRules.Palette shown, MineralStep choice) {
        if (!shown.canSelect(choice) || !shown.equals(palette(player))) return false;
        var root = player.getPersistentData();
        var data = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (choice == MineralStep.OFF) data.remove(KEY);
        else data.putString(KEY, choice.key());
        root.put(Player.PERSISTED_NBT_TAG, data);
        StepPursuit.forget(player);
        return true;
    }

    static long now(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    static int cooldown(ServerPlayer player) {
        var data = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return MineralStepRules.cooldown(data.getLong(READY), now(player));
    }

    public static Snapshot snapshot(ServerPlayer player) {
        var mode = selected(player);
        return new Snapshot(mode.id(), cooldown(player), StepPursuit.remaining(player, mode), false);
    }

    static void refresh(ServerPlayer player) {
        updates.accept(player, snapshot(player));
    }

    /** Client display hint only. Ownership, inventory uniqueness and environment are checked on the server. */
    public static boolean holdsWeapon(ItemStack stack) {
        var record = stack.get(WeaponMastery.COMPONENT);
        if (record == null || stack.isDamageableItem() && stack.getDamageValue() >= stack.getMaxDamage()) return false;
        var stats = record.progress();
        return stats.rank() >= 1 && stats.rank() <= WeaponPaths.MAX_RANK
                && stats.art() >= 1 && stats.art() <= WeaponPaths.ARTS && WeaponPaths.identify(stack) != null;
    }

    /** Callers supply an inventory stack. A tempered blade must also belong to this player. */
    public static boolean original(ServerPlayer player, ItemStack weapon) {
        if (!holdsWeapon(weapon) || !weapon.isItemEnabled(player.level().enabledFeatures())) return false;
        var id = weapon.get(WeaponMastery.COMPONENT).id();
        int matches = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var record = inventory.getItem(i).get(WeaponMastery.COMPONENT);
            if (record != null && id.equals(record.id()) && ++matches > 1) return false;
        }
        if (matches != 1) return false;
        if (!weapon.has(BladeSoulComponents.REFERENCE)) return true;
        try {
            var store = BladeSoulStore.find(player.server);
            return store.isPresent() && BladeSoulService.requireRecord(store.get(), weapon)
                    .ownerId().filter(player.getUUID()::equals).isPresent();
        } catch (IllegalStateException invalidSoul) {
            return false;
        }
    }

    static boolean busy(ServerPlayer player) {
        var mining = (MiningStateAccessor) player.gameMode;
        return player.containerMenu != player.inventoryMenu || !player.inventoryMenu.getCarried().isEmpty()
                || player.isUsingItem() || mining.absmod$isMining() || mining.absmod$hasDelayedBreak()
                || BladePractice.snapshot(player) != null || windingUp.test(player) || WeaponPaths.busy(player);
    }

    static boolean grounded(ServerPlayer player) {
        return player.onGround() && !player.isShiftKeyDown() && player.fallDistance <= 0
                && player.getDeltaMovement().y <= .08
                && player.getCamera() == player && !player.isSleeping() && !player.isPassenger() && !player.isVehicle()
                && !player.getAbilities().flying && !player.isFallFlying() && !player.isAutoSpinAttack()
                && !player.isSwimming() && !player.isInWaterOrBubble() && !player.isInLava() && !player.onClimbable()
                && !player.hasEffect(MobEffects.LEVITATION);
    }

    /** Check the first swept volume and physical support. Vanilla collision handles all subsequent travel. */
    private static boolean clearPath(ServerPlayer player, MineralStepRules.Motion motion) {
        var level = player.serverLevel();
        var box = player.getBoundingBox();
        var swept = box.expandTowards(motion.x(), motion.lift(), motion.z());
        var min = BlockPos.containing(swept.minX, swept.minY - .06, swept.minZ);
        var max = BlockPos.containing(swept.maxX, swept.maxY, swept.maxZ);
        for (int x = min.getX() >> 4; x <= (max.getX() >> 4); x++) {
            for (int z = min.getZ() >> 4; z <= (max.getZ() >> 4); z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return level.getWorldBorder().isWithinBounds(min)
                && level.getWorldBorder().isWithinBounds(max)
                && level.getBlockCollisions(player, box.move(0, -.06, 0)).iterator().hasNext()
                && level.noCollision(player, swept);
    }

    private static boolean decline(ServerPlayer player, String reason) {
        long now = now(player);
        if (NOTICES.getOrDefault(player, 0L) <= now) {
            NOTICES.put(player, now + 20);
            refresh(player);
            if (!reason.isEmpty()) player.displayClientMessage(Component.translatable("mineral_step.absmod." + reason), true);
        }
        return false;
    }

    /** A request is only two signed axes. The server selects the style, speed, yaw, effects and timing. */
    public static boolean use(ServerPlayer player, int forward, int strafe) {
        if (!player.server.isSameThread() || player.connection == null || !player.connection.isAcceptingMessages()
                || player.server.getPlayerList().getPlayer(player.getUUID()) != player
                || !player.isAlive() || player.isChangingDimension() || player.isRemoved()) return false;
        var mode = selected(player);
        if (mode == MineralStep.OFF) return decline(player, "");
        var motion = MineralStepRules.motion(mode, forward, strafe, player.getYRot());
        if (motion == null) return false;
        if (cooldown(player) > 0) return decline(player, "wait");
        if (!Expedition.eligible(player) || player.level().dimension() == CherryArena.DIMENSION)
            return decline(player, "restricted");
        var weapon = player.getMainHandItem();
        if (!original(player, weapon)) return decline(player, "weapon");
        if (busy(player)) return decline(player, "busy");
        if (!grounded(player)) return decline(player, "ground");
        if (!clearPath(player, motion)) return decline(player, "blocked");

        var root = player.getPersistentData();
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        saved.putLong(READY, now(player) + COOLDOWN_TICKS);
        root.put(Player.PERSISTED_NBT_TAG, saved);
        ListeningGuard.stepped(player, weapon);
        StepPursuit.start(player, weapon, mode);
        player.setDeltaMovement(motion.x(), motion.lift() == 0 ? player.getDeltaMovement().y : motion.lift(), motion.z());
        player.hasImpulse = true;
        player.hurtMarked = true;
        if (mode == MineralStep.EMBER || mode == MineralStep.TIDE) {
            var effect = mode == MineralStep.EMBER ? MobEffects.FIRE_RESISTANCE : MobEffects.SLOW_FALLING;
            var existing = player.getEffect(effect);
            if (existing == null) {
                player.addEffect(new MobEffectInstance(effect, EFFECT_TICKS, 0, false, false, true));
            } else if (existing.getAmplifier() == 0 && !existing.isInfiniteDuration()
                    && existing.getDuration() < EFFECT_TICKS) {
                player.addEffect(new MobEffectInstance(effect, EFFECT_TICKS, 0, existing.isAmbient(),
                        existing.isVisible(), existing.showIcon()));
            }
        }
        BladeAdvancements.award(player, "mineral_step/first");
        BladeAdvancements.award(player, "mineral_step/" + mode.key());
        if (progress(player, USED, 7) == 0x77) BladeAdvancements.award(player, "mineral_step/complete");
        updates.accept(player, new Snapshot(mode.id(), COOLDOWN_TICKS, FOLLOW_UP_TICKS, true));
        return true;
    }

    public static void tick(ServerPlayer player) { StepPursuit.tick(player); }

    public static void forget(ServerPlayer player) {
        StepPursuit.forget(player);
        NOTICES.remove(player);
    }

    public static void clear() {
        StepPursuit.clear();
        NOTICES.clear();
    }
}
