package com.abyssredemption.absmod.client;

import static com.abyssredemption.absmod.client.MineralStepStyle.text;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.MineralStep;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.growth.WeaponPaths;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/** Private, presentation-only timers. Equipping a different item hides the panel without resetting either clock. */
public final class MineralStepHud {
    private static final DustParticleOptions PEARL = new DustParticleOptions(new Vector3f(1F, .90F, .96F), .54F);
    private static final int TRAIL_TICKS = 8;
    private static ClientPacketListener listener;
    private static ClientLevel world;
    private static LocalPlayer player;
    private static MineralStepStyle style;
    private static ItemStack gem = ItemStack.EMPTY;
    private static int recovery, window;
    private static long sampledAt;
    private static int start = -1, drawn = -1;

    private MineralStepHud() {}

    public static void clear() {
        listener = null;
        world = null;
        player = null;
        style = null;
        gem = ItemStack.EMPTY;
        recovery = window = 0;
        sampledAt = 0L;
        start = drawn = -1;
    }

    private static boolean sameSession(Minecraft mc) {
        return listener != null && listener == mc.getConnection() && listener.getConnection().isConnected()
                && world == mc.level && player == mc.player && player.isAlive() && !player.isSpectator();
    }

    public static int mode() { return style == null ? 0 : style.step().id(); }

    private static int remaining(int ticks) {
        return world == null ? 0 : Math.clamp(ticks - (world.getGameTime() - sampledAt), 0, ticks);
    }

    public static int cooldown() { return remaining(recovery); }
    public static int duration() { return remaining(window); }

    /** Duration means the same-weapon follow-up window, not the duration of a potion. */
    public static void accept(Minecraft mc, int mode, int cooldown, int duration, boolean activated) {
        if (!sameSession(mc)) clear();
        var owner = mc.getConnection();
        if (owner == null || !owner.getConnection().isConnected() || mc.level == null || mc.player == null
                || !mc.player.isAlive() || mc.player.isSpectator()) return;
        var next = MineralStepStyle.of(MineralStep.byId(mode));
        if (next == null) {
            clear();
            return;
        }
        listener = owner;
        world = mc.level;
        player = mc.player;
        if (style != next) {
            style = next;
            gem = next.icon();
            start = drawn = -1;
        }
        // Deadlines follow the world clock. Trail frames still follow the local animation.
        sampledAt = world.getGameTime();
        recovery = Math.clamp(cooldown, 0, MineralSteps.COOLDOWN_TICKS);
        window = Math.clamp(duration, 0, MineralSteps.FOLLOW_UP_TICKS);
        if (activated && (start < 0 || player.tickCount - start >= TRAIL_TICKS)) {
            start = player.tickCount;
            drawn = -1;
        }
    }

    public static void tick(Minecraft mc) {
        if (style == null) return;
        if (!sameSession(mc)) {
            clear();
            return;
        }
        if (start < 0 || drawn == player.tickCount) return;
        int age = player.tickCount - start;
        if (age < 0 || age >= TRAIL_TICKS) {
            start = -1;
            return;
        }
        drawn = player.tickCount;
        if (mc.isPaused() || mc.screen != null || mc.getOverlay() != null || mc.getCameraEntity() != player
                || player.isSleeping() || CombatVisuals.reduced()) return;
        boolean soft = CombatVisuals.conservative() || mc.options.particles().get() == ParticleStatus.DECREASED;
        if (soft && (age & 1) != 0) return;
        trail(age, soft);
    }

    /** Two short ankle trails follow actual motion. No custom shaders, shared buffers or world broadcasts. */
    private static void trail(int age, boolean soft) {
        double t = age / (double) (TRAIL_TICKS - 1);
        var travel = player.getDeltaMovement();
        double heading = travel.horizontalDistanceSqr() > .001
                ? Math.atan2(-travel.x, travel.z) : Math.toRadians(player.getYRot());
        for (int side = -1; side <= 1; side += 2) {
            double radius, lift, behind;
            switch (style.step()) {
                case DAWN -> {
                    radius = .19 + .27 * Math.sin(Math.PI * t);
                    lift = .08 + .09 * t;
                    behind = .32 + .27 * t;
                }
                case EMBER -> {
                    radius = .42 * Math.cos(Math.PI * t);
                    lift = .10 + .19 * Math.sin(Math.PI * t);
                    behind = .20 + .32 * Math.sin(Math.PI * t);
                }
                case TIDE -> {
                    radius = .39 - .18 * t;
                    lift = .08 + .32 * t;
                    behind = .10;
                }
                default -> { return; }
            }
            double angle = style == MineralStepStyle.TIDE ? heading + Math.PI * t : heading;
            double dx = Math.sin(angle) * behind + Math.cos(angle) * side * radius;
            double dz = -Math.cos(angle) * behind + Math.sin(angle) * side * radius;
            var color = side < 0 && (soft || (age & 1) == 0) ? PEARL : style.dust();
            world.addParticle(color, player.getX() + dx, player.getY() + lift, player.getZ() + dz, 0, .008, 0);
        }
    }

    public static void render(Minecraft mc, GuiGraphics g) {
        if (style == null || !sameSession(mc) || !BladeCombatClient.hudEnabled()
                || mc.screen != null || mc.getOverlay() != null || mc.getCameraEntity() != player
                || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen() || player.isSleeping()
                || player.isPassenger() || !MineralSteps.holdsWeapon(player.getMainHandItem())
                || ListeningGuardView.replacesStep(mc)) return;
        var weapon = WeaponPaths.identify(player.getMainHandItem());
        if (weapon == null) return;

        // Keep the entire hotbar, offhand and attack indicator clear. TaCZ reserves the right corner.
        int middle = g.guiWidth() / 2;
        int width = Math.min(94, middle - 125);
        if (width < 35) return;
        int x = weapon.role() == Role.GUN ? middle - 121 - width : middle + 121;
        int y = g.guiHeight() - 29;
        int cooldown = cooldown(), follow = duration();
        boolean wide = width >= 84;
        int textX = x + (wide ? 23 : 2), span = x + width - 2 - textX;

        TemperingScreen.panel(g, x, y, width, 26, style.edge(), 0xE542253E);
        if (wide) g.renderItem(gem, x + 4, y + 4);
        Component heading = follow > 0 ? text(wide ? "hud.follow" : "hud.kill", (follow + 19) / 20)
                : wide ? style.name() : text("hud." + style.step().key());
        TemperingScreen.fit(g, mc.font, heading, textX, y + 3, span,
                follow > 0 ? 0xFFBAF7E9 : style.paper(), !wide);
        var key = MineralStepInput.KEY;
        Component status = cooldown > 0 ? text(wide ? "hud.recovery" : "hud.seconds", (cooldown + 19) / 20)
                : key.isUnbound() ? text("hud.bind") : key.getTranslatedKeyMessage();
        TemperingScreen.fit(g, mc.font, status, textX, y + 13, span, 0xFFFFFBFD, !wide);
        int length = width - 4;
        int fill = length * (MineralSteps.COOLDOWN_TICKS - cooldown) / MineralSteps.COOLDOWN_TICKS;
        g.fill(x + 2, y + 23, x + 2 + length, y + 24, 0xFF805F77);
        if (fill > 0) g.fill(x + 2, y + 23, x + 2 + fill, y + 24, style.edge());
    }
}
