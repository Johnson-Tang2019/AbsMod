package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.garden.SpringCrystalTray;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Local reading of a single synchronized tray. The server still evaluates every brush tap. */
public final class SpringTrayHud {
    private SpringTrayHud() {}

    public static boolean active(Minecraft mc) {
        return mc.player != null && mc.level != null && mc.level.dimension() == Level.OVERWORLD
                && mc.player.getMainHandItem().is(Items.BRUSH) && mc.screen == null && mc.getOverlay() == null
                && !mc.options.hideGui && !mc.getDebugOverlay().showDebugScreen()
                && !mc.player.isShiftKeyDown() && mc.player.isAlive() && !mc.player.isSleeping()
                && !mc.player.isCreative() && !mc.player.isSpectator()
                && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && mc.level.isLoaded(hit.getBlockPos())
                && mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof SpringCrystalTray;
    }

    public static void render(Minecraft mc, GuiGraphics g, int bossBottom) {
        if (!active(mc) || !(mc.hitResult instanceof BlockHitResult hit)) return;
        var pos = hit.getBlockPos();
        var state = mc.level.getBlockState(pos);
        if (state.getValue(SpringCrystalTray.AGE) != 3) return;
        int x = g.guiWidth() / 2, y = g.guiHeight() / 2;
        int top = y - 50;
        if (top < bossBottom + 5 || top < 36 || g.guiWidth() < 200) return;

        int notes = state.getValue(SpringCrystalTray.NOTES);
        Direction goal = state.getValue(SpringCrystalTray.FACING);
        var offset = hit.getLocation().subtract(pos.getCenter());
        boolean linedUp = SpringCrystalTray.side(offset.x, offset.z) == goal;
        Component message;
        int color;
        if (notes == 3) {
            color = 0xFFFFE49D;
            message = Component.translatable("hud.absmod.tray.collect", SpringCrystalTray.yieldCount(state));
        } else if (linedUp) {
            color = 0xFFACFFE0;
            message = Component.translatable("hud.absmod.tray.tap", notes);
        } else {
            color = 0xFFFFD2E5;
            message = Component.translatable("hud.absmod.tray.aim", notes,
                    Component.translatable("survey.absmod.lens." + goal.getName()));
            if (mc.options.getCameraType().isFirstPerson()) point(mc, g, pos, goal, x, y);
        }
        int width = Math.clamp(mc.font.width(message) + 14, 88, 144);
        int left = x - width / 2;
        g.fill(left + 1, top, left + width - 1, top + 19, 0xEB361E35);
        g.fill(left, top + 2, left + 1, top + 17, 0xEB361E35);
        g.fill(left + width - 1, top + 2, left + width, top + 17, 0xEB361E35);
        TemperingScreen.fit(g, mc.font, message, left + 4, top + 3, width - 8, color, true);
        for (int i = 0; i < 3; i++) {
            int px = x - 26 + i * 18;
            g.fill(px, top + 14, px + 16, top + 16, i < notes ? 0xFFFFD583 : 0xFF916D89);
        }
    }

    /** Project a point inside the scoring region. A bordered pip guides the hand without moving the cursor. */
    private static void point(Minecraft mc, GuiGraphics g, BlockPos pos, Direction goal, int x, int y) {
        var camera = mc.gameRenderer.getMainCamera();
        var toward = Vec3.atBottomCenterOf(pos).add(.39 * goal.getStepX(), .3125, .39 * goal.getStepZ())
                .subtract(camera.getPosition()).toVector3f();
        float dx = -toward.dot(camera.getLeftVector());
        float dy = -toward.dot(camera.getUpVector());
        double distance = Math.hypot(dx, dy);
        if (!(distance > .001)) return;
        int px = x + (int) Math.round(16 * dx / distance), py = y + (int) Math.round(16 * dy / distance);
        for (int k = -4; k <= 4; k++) {
            int r = 4 - Math.abs(k);
            g.fill(px - r, py + k, px + r + 1, py + k + 1, 0xFF362339);
            if (r > 0) g.fill(px - r + 1, py + k, px + r, py + k + 1, 0xFFFFDB6A);
        }
    }
}
