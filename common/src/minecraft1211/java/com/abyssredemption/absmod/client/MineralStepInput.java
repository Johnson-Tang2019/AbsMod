package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.growth.MineralSteps;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.function.BiConsumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;

/** One directional intent per press. Motion, effects, credit and cooldown belong to the server. */
public final class MineralStepInput {
    public static final KeyMapping KEY = new KeyMapping("key.absmod.mineral_step",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X, "key.categories.gameplay");

    private static ClientLevel world;
    private static LocalPlayer player;
    private static boolean held;

    private MineralStepInput() {}

    public static void clear() {
        world = null;
        player = null;
        held = false;
        drain();
    }

    private static boolean drain() {
        boolean pressed = false;
        while (KEY.consumeClick()) pressed = true;
        return pressed;
    }

    public static void tick(Minecraft mc, BiConsumer<Integer, Integer> sender) {
        boolean pressed = drain();
        var listener = mc.getConnection();
        if (listener == null || !listener.getConnection().isConnected() || mc.level == null
                || mc.player == null || mc.gameMode == null) {
            clear();
            return;
        }
        if (world != mc.level || player != mc.player) {
            world = mc.level;
            player = mc.player;
            held = KEY.isDown();
            return;
        }
        // Losing focus or switching screens deactivates the mapping. This is not a physical release.
        if (!mc.isWindowActive() || mc.isPaused() || mc.screen != null || mc.getOverlay() != null) {
            held |= pressed || KEY.isDown();
            return;
        }
        boolean start = pressed && !held;
        held = KEY.isDown();
        if (!start || KEY.isUnbound() || mc.getCameraEntity() != player || !player.isAlive()
                || player.isSpectator() || player.isSleeping() || player.isPassenger()
                || player.getAbilities().flying || player.isFallFlying()
                || player.isUsingItem() || player.isHandsBusy() || mc.options.keyUse.isDown()
                || mc.gameMode.isDestroying() || mining(mc) || BladeKeys.HEAVY.isDown()
                || BladeCombatClient.motionStatus(mc).windupTicks() > 0
                || !MineralSteps.holdsWeapon(player.getMainHandItem())) return;
        int forward = Boolean.compare(mc.options.keyUp.isDown(), mc.options.keyDown.isDown());
        int left = Boolean.compare(mc.options.keyLeft.isDown(), mc.options.keyRight.isDown());
        sender.accept(forward, left);
    }

    private static boolean mining(Minecraft mc) {
        return mc.options.keyAttack.isDown() && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK;
    }
}
