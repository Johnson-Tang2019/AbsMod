package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.client.animation.BladeFraming;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.client.animation.FinisherMotion;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** The field preview uses the real first-person pass. No inventory, server or attack requests. */
public final class BladeCalibration {
    public static final KeyMapping KEY = new KeyMapping("key.absmod.blade_view",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET, "key.categories.gameplay");
    private static BladeFramingStore preferences;
    private static boolean held;

    private BladeCalibration() {}

    static Component text(String key, Object... args) {
        return Component.translatable("blade_view.absmod." + key, args);
    }

    public static void clear() {
        held = false;
        drain();
    }

    private static boolean drain() {
        boolean clicked = false;
        while (KEY.consumeClick()) clicked = true;
        return clicked;
    }

    static boolean available(Minecraft mc) {
        var player = mc.player;
        return player != null && mc.level != null && mc.gameMode != null && !mc.gameMode.isDestroying()
                && mc.getConnection() != null && mc.getConnection().getConnection().isConnected()
                && mc.getCameraEntity() == player && mc.options.getCameraType().isFirstPerson()
                && !mc.options.hideGui && player.isAlive() && !player.isSpectator() && !player.isSleeping()
                && !player.isUsingItem() && !player.isPassenger() && !player.isFallFlying()
                && !player.isVisuallySwimming() && !player.isAutoSpinAttack()
                && player.getMainHandItem().getItem() instanceof MeowBladeItem
                && BladeCombatClient.isAvailable() && BladeMotionPlayer.isReady() && !FinisherMotion.playing(player);
    }

    public static void tick(Minecraft mc) {
        boolean pressed = drain();
        var player = mc.player;
        if (player == null || mc.level == null) {
            held = KEY.isDown();
            return;
        }
        if (preferences == null) preferences = new BladeFramingStore(mc.gameDirectory.toPath());
        if (mc.screen != null || mc.getOverlay() != null || mc.isPaused() || !mc.isWindowActive()) {
            held |= pressed || KEY.isDown();
            return;
        }
        boolean first = pressed && !held;
        held = KEY.isDown();
        if (!first || KEY.isUnbound() || !(player.getMainHandItem().getItem() instanceof MeowBladeItem)) return;
        for (var other : mc.options.keyMappings) {
            if (other != KEY && !other.isUnbound() && other.getKeyConflictContext().isActive() && KEY.same(other)) {
                player.displayClientMessage(text("conflict"), true);
                return;
            }
        }
        if (!mc.options.getCameraType().isFirstPerson()) {
            player.displayClientMessage(text("first_person"), true);
            return;
        }
        if (!available(mc) || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown() || BladeKeys.HEAVY.isDown()
                || BladeMotionPlayer.pose(player, 0) != null || ListeningGuardView.stance() > 0) {
            player.displayClientMessage(text("wait"), true);
            return;
        }
        mc.setScreen(new BladeCalibrationScreen(mc, preferences));
    }

    public static boolean preview(Minecraft mc, Player player, ItemStack rendered) {
        return mc.screen instanceof BladeCalibrationScreen screen && player == mc.player && screen.valid(mc)
                && ItemStack.isSameItemSameComponents(player.getMainHandItem(), rendered);
    }

    /** Only the owner's first-person carry changes. Unsupported poses retain their original projection. */
    public static BladeFraming framing(Minecraft mc, Player player, ItemStack item, Pose pose) {
        if (player != mc.player || mc.getCameraEntity() != player || !mc.options.getCameraType().isFirstPerson()
                || preferences == null || !(item.getItem() instanceof MeowBladeItem blade)
                || FinisherMotion.playing(player) || player.isSpectator() || !player.isAlive()
                || pose != null && blade.stage().route() == BladeRoute.DARK && BladeMotionPlayer.heavyPose(player))
            return BladeFraming.DEFAULT;
        return mc.screen instanceof BladeCalibrationScreen screen ? screen.preview() : preferences.saved();
    }
}
