package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.AttackInputTracker;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.SpectralBladeItem;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.network.AttackIntentPayload;
import com.abyssredemption.absmod.network.HeavyIntentPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import com.abyssredemption.absmod.network.BladeCombatStatusPayload;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.HitResult;

/** Client intent collection; only server confirmations drive actual blade swings. */
public final class BladeCombatClient {
    public static BladeCombatClient instance;
    private boolean pendingClick;
    private final BladeKeys keys = new BladeKeys();
    private boolean hudVisible = true;
    private BladeCombatStatusPayload status = BladeCombatStatusPayload.EMPTY;
    private Object statusLevel;

    public void acceptStatus(Minecraft minecraft, BladeCombatStatusPayload snapshot) {
        // Only a completed server windup clears a sent request. An older ready snapshot
        // can arrive while a new request is still in flight and must not mask cancellation.
        if (status.windupTicks() > 0 && snapshot.windupTicks() == 0) heavyRequested = false;
        status = snapshot;
        statusLevel = minecraft.level;
    }

    public static BladeCombatStatusPayload visibleStatus(Minecraft minecraft) {
        return hudEnabled() ? motionStatus(minecraft) : BladeCombatStatusPayload.EMPTY;
    }

    static boolean hudEnabled() { return instance != null && instance.hudVisible; }

    static KeyMapping heavyProblem() { return instance == null ? null : instance.keys.problem(); }

    /** Server-reported windup remains visible on the weapon with the combat HUD disabled. */
    public static BladeCombatStatusPayload motionStatus(Minecraft minecraft) {
        var player = minecraft.player;
        var client = instance;
        if (client == null || !client.enabled || client.connection != minecraft.getConnection()
                || client.statusLevel != minecraft.level || player == null || !player.isAlive()
                || player.isSpectator() || player.isSleeping()
                || minecraft.screen != null
                || !(player.getMainHandItem().getItem() instanceof MeowBladeItem blade)) {
            return BladeCombatStatusPayload.EMPTY;
        }
        var snapshot = client.status;
        if (snapshot.windupTicks() > 0 && (snapshot.windupOrigin().isEmpty()
                || !snapshot.windupOrigin().get().matches(player, true))) return BladeCombatStatusPayload.EMPTY;
        boolean dark = blade.stage().route() == com.abyssredemption.absmod.item.BladeRoute.DARK;
        return snapshot.slot() == player.getInventory().selected && snapshot.stage() == blade.stage().number()
                && snapshot.dark() == dark ? snapshot : BladeCombatStatusPayload.EMPTY;
    }
    private ItemStack previousWeapon = ItemStack.EMPTY;
    private int previousSlot = -1;

    private static boolean accepts(ItemStack stack) {
        return stack.getItem() instanceof MeowBladeItem
                || stack.getItem() instanceof SpectralBladeItem;
    }

    private final Consumer<CustomPacketPayload> sender;

    private final BladePracticeClient practice;

    public BladeCombatClient(Consumer<CustomPacketPayload> sender, BladePracticeClient practice) {
        this.practice = practice;
        this.sender = sender;
        instance = this;
    }

    // A slot update creates a new client stack after an ordinary hit. The server still verifies
    // object identity, soul and slot on every tick. Never grant a fresh attack epoch for this packet.
    private static boolean synchronizedBlade(ItemStack previous, ItemStack current) {
        if (current == previous || !(current.getItem() instanceof MeowBladeItem)
                || previous.getCount() != 1 || current.getCount() != 1) return false;
        var soul = previous.get(BladeSoulComponents.REFERENCE);
        if (soul != null) {
            return (previous.is(current.getItem()) || previous.getItem() instanceof SpectralBladeItem)
                    && soul.equals(current.get(BladeSoulComponents.REFERENCE));
        }
        // A full menu sync can send an unchanged, unbound sword a second time.
        // Matching components keep the existing epoch only. A real swap ends it on the server.
        if (ItemStack.isSameItemSameComponents(previous, current)) return true;
        if (current.getDamageValue() < previous.getDamageValue()) return synchronizedRepair(previous, current);
        if (WeaponMastery.synchronizedKill(previous, current)) return true;
        if (!previous.is(current.getItem()) || current.getDamageValue() <= previous.getDamageValue()) return false;
        var worn = previous.copy();
        worn.setDamageValue(current.getDamageValue());
        return ItemStack.isSameItemSameComponents(worn, current);
    }

    // An XP orb can repair a tempered, unsummoned sword between two held attacks.
    // Normalize wear only on a copy of the same tracked item. All other differences
    // must still be an ordinary resync or a verified mastery update.
    private static boolean synchronizedRepair(ItemStack previous, ItemStack current) {
        var before = previous.get(WeaponMastery.COMPONENT);
        var after = current.get(WeaponMastery.COMPONENT);
        if (before == null || after == null || !before.id().equals(after.id())
                || !previous.is(current.getItem()) || !previous.isDamaged()
                || previous.getDamageValue() >= previous.getMaxDamage()) return false;
        boolean mending = previous.getTagEnchantments().keySet().stream().anyMatch(holder ->
                holder.is(Enchantments.MENDING) && holder.value().matchingSlot(EquipmentSlot.MAINHAND)
                        && !holder.value().getEffects(EnchantmentEffectComponents.REPAIR_WITH_XP).isEmpty());
        if (!mending) return false;
        var repaired = previous.copy();
        repaired.setDamageValue(current.getDamageValue());
        return ItemStack.isSameItemSameComponents(repaired, current) || WeaponMastery.synchronizedKill(repaired, current);
    }

    public static boolean interceptPress(Minecraft minecraft) {
        if (instance == null || !instance.enabled || minecraft.player == null
                || !accepts(minecraft.player.getMainHandItem())
                || minecraft.player.isSpectator() || minecraft.hitResult == null
                || minecraft.hitResult.getType() == HitResult.Type.BLOCK) { return false; }
        instance.pendingClick = true;
        return true;
    }

    public static boolean isAvailable() { return instance != null && instance.enabled; }

    private AttackInputTracker tracker = new AttackInputTracker();
    private Object connection;
    private Object level;
    private net.minecraft.resources.ResourceLocation dimension;
    private boolean enabled;
    private long tick;

    public void setEnabled(Minecraft minecraft, boolean value) {
        keys.cancel();
        if (connection != minecraft.getConnection()) {
            practice.disconnect();
            tracker = new AttackInputTracker();
            heavySequence = 0;
            heavyRequested = false;
            status = BladeCombatStatusPayload.EMPTY;
            statusLevel = null;
        }
        connection = minecraft.getConnection();
        enabled = value;
        tracker.requireRelease();
    }

    private long heavySequence;
    private boolean heavyRequested;
    /** Stop before opening resource packs. Reload can block the render thread past a full attack interval. */
    public static void beforeReload(Minecraft minecraft) {
        var combat = instance;
        if (combat == null || !minecraft.isSameThread() || combat.connection == null
                || combat.connection != minecraft.getConnection()) return;
        combat.pendingClick = false;
        combat.keys.cancel();
        combat.practice.suspendInput(minecraft, false);
        var intent = combat.tracker.suspend();
        if (intent != null && combat.dimension != null) {
            combat.sender.accept(new AttackIntentPayload(intent.epoch(), intent.sequence(), false,
                    intent.slot(), combat.dimension));
        }
        if (combat.heavyRequested && minecraft.player != null && combat.dimension != null) {
            combat.cancelHeavy(minecraft.player.getInventory().selected);
        }
    }

    private void cancelHeavy(int slot) {
        sender.accept(new HeavyIntentPayload(++heavySequence, false, slot, dimension));
        heavyRequested = false;
    }

    private boolean canRead(Minecraft minecraft) {
        var player = minecraft.player;
        return enabled && connection != null && connection == minecraft.getConnection()
                && level == minecraft.level && minecraft.level != null && minecraft.gameMode != null
                && !minecraft.isPaused() && minecraft.screen == null && minecraft.getOverlay() == null
                && minecraft.isWindowActive() && player != null && player.isAlive()
                && !player.isSpectator() && !player.isSleeping();
    }

    private static boolean canAttack(Minecraft minecraft) {
        var player = minecraft.player;
        return !player.isHandsBusy() && !player.isUsingItem() && !minecraft.options.keyUse.isDown()
                && !minecraft.gameMode.isDestroying() && accepts(player.getMainHandItem())
                && (minecraft.hitResult == null || minecraft.hitResult.getType() != HitResult.Type.BLOCK);
    }

    public void weaponKey(Minecraft minecraft, InputConstants.Key key, int action) {
        keys.onInput(minecraft, key, action, key.equals(BladeKeys.HEAVY.getKey())
                && canRead(minecraft) && canAttack(minecraft));
    }

    public void tick(Minecraft minecraft) {
        if (connection != minecraft.getConnection()) {
            practice.disconnect();
            keys.cancel();
            connection = minecraft.getConnection();
            enabled = false;
            status = BladeCombatStatusPayload.EMPTY;
            statusLevel = null;
            tracker = new AttackInputTracker();
            heavySequence=0;heavyRequested=false;
        }
        tick++;
        while (BladeKeys.COMBAT_HUD.consumeClick()) { hudVisible = !hudVisible; }
        if (connection == null) { return; }
        boolean canReadInput = canRead(minecraft);
        level = minecraft.level;
        var player = minecraft.player;
        if (minecraft.level != null) { dimension = minecraft.level.dimension().location(); }
        boolean suspendPractice = practice.suspendInput(minecraft, canReadInput);
        boolean eligible = canReadInput && canAttack(minecraft);
        boolean heavyClick = keys.poll(minecraft, eligible);
        if(player!=null && dimension!=null) {
            if(!eligible && heavyRequested) {
                cancelHeavy(player.getInventory().selected);
            }
            if (heavyClick) {
                sender.accept(new HeavyIntentPayload(++heavySequence,true,player.getInventory().selected,dimension));
                heavyRequested=true;
            }
        }
        if (player != null) {
            var current = player.getMainHandItem();
            if (previousSlot == player.getInventory().selected && synchronizedBlade(previousWeapon, current)) {
                tracker.replaceWeapon(previousWeapon, current);
            }
            previousWeapon = current;
            previousSlot = player.getInventory().selected;
        }
        // A cleared binding during a world swap is not a release. Wait for a live key-up sample.
        var intent = canReadInput && !suspendPractice
                ? tracker.tick(tick, minecraft.options.keyAttack.isDown() || pendingClick, eligible,
                        player.getMainHandItem(), player.getInventory().selected)
                : tracker.suspend();
        pendingClick = false;
        if (intent != null && dimension != null) {
            var packet = new AttackIntentPayload(intent.epoch(), intent.sequence(), intent.held(), intent.slot(), dimension);
            if (!practice.route(packet, suspendPractice || !eligible)) sender.accept(packet);
        }
    }
}
