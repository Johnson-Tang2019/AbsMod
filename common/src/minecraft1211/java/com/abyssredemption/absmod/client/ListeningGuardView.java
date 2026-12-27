package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.client.animation.ListeningGuardMotion;
import com.abyssredemption.absmod.growth.ListeningGuard;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.network.BladeOrigin;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Owner-only visual state. This class never starts a swing, changes player controls or claims a hit. */
public final class ListeningGuardView {
    private static final int REQUEST_TICKS = 20, RECOIL_TICKS = 10, RETURN_TICKS = 3, SUCCESS_TICKS = 18;
    private static ClientPacketListener listener;
    private static ClientLevel world;
    private static LocalPlayer owner;
    private static Ticket requested, original;
    private static int expires, raised, impact, fade, success, stance, recovery, answer;
    private static long sample;
    private static float impactFrom, fadeFrom;

    private record Ticket(BladeOrigin origin, HumanoidArm arm, long generation) {
        boolean matches(LocalPlayer player) {
            return arm == player.getMainArm() && generation == BladeMotionPlayer.generation()
                    && origin.matches(player, true) && ListeningGuard.holdsBlade(player.getMainHandItem());
        }
    }

    private ListeningGuardView() {}

    public static void clear() {
        listener = null;
        owner = null;
        world = null;
        requested = null;
        original = null;
        expires = stance = recovery = answer = 0;
        sample = 0L;
        success = -1;
        stopMotion();
    }

    private static void stopMotion() {
        raised = impact = fade = -1;
        impactFrom = fadeFrom = 0;
    }

    private static boolean session(Minecraft mc) {
        return listener != null && listener == mc.getConnection() && listener.getConnection().isConnected()
                && owner == mc.player && world == mc.level && owner.isAlive() && !owner.isSpectator();
    }

    private static boolean connect(Minecraft mc) {
        if (session(mc)) return true;
        clear();
        var link = mc.getConnection();
        if (link == null || !link.getConnection().isConnected() || mc.player == null || mc.level == null
                || mc.player.isSpectator() || !mc.player.isAlive()) return false;
        listener = link;
        owner = mc.player;
        world = mc.level;
        return true;
    }

    /** Capture the original main hand immediately before sending a real request. No speculative animation. */
    public static void request(Minecraft mc) {
        if (!connect(mc) || !owner.getOffhandItem().isEmpty()
                || !ListeningGuard.holdsBlade(owner.getMainHandItem())) return;
        requested = new Ticket(BladeOrigin.capture(owner), owner.getMainArm(), BladeMotionPlayer.generation());
        expires = owner.tickCount + REQUEST_TICKS;
    }

    public static void accept(Minecraft mc, int stanceTicks, int cooldown, int answerTicks, int event) {
        if (!connect(mc) || event < 0 || event > 3) return;
        int now = owner.tickCount;
        float before = strength(now);
        // The local player continues ticking while a server freezes simulation time.
        sample = world.getGameTime();
        recovery = Math.clamp(cooldown, 0, ListeningGuard.COOLDOWN_TICKS);
        if (event == 1) {
            original = requested != null && now <= expires && requested.matches(owner) ? requested : null;
            requested = null;
            success = -1;
            stopMotion();
        }
        if (original == null || !original.matches(owner)) {
            loseBlade();
            return;
        }
        stance = Math.clamp(stanceTicks, 0, ListeningGuard.STANCE_TICKS);
        answer = Math.clamp(answerTicks, 0, ListeningGuard.ANSWER_TICKS);
        if (event == 1 && stance > 0) {
            raised = now - (ListeningGuard.STANCE_TICKS - stance);
        } else if (event == 2 && answer > 0) {
            // The server confirmed mitigation. Let the original weapon yield, without waiting for another key.
            impactFrom = before;
            impact = now;
            fade = -1;
        } else if (event == 3) {
            success = now;
            stopMotion();
        } else if (stance == 0 && raised >= 0 && impact < 0 && fade < 0) {
            fadeFrom = before;
            fade = now;
        }
    }

    private static void loseBlade() {
        original = null;
        stance = answer = 0;
        success = -1;
        stopMotion();
    }

    private static int remaining(int ticks) {
        return world == null ? 0 : Math.clamp(ticks - (world.getGameTime() - sample), 0, ticks);
    }

    public static int stance() { return remaining(stance); }
    public static int cooldown() { return remaining(recovery); }
    public static int answer() { return remaining(answer); }

    private static boolean usable(Minecraft mc) {
        return mc.screen == null && mc.getOverlay() == null && mc.gameMode != null && !mc.gameMode.isDestroying()
                && mc.getCameraEntity() == owner && owner.getOffhandItem().isEmpty()
                && !owner.isUsingItem() && !owner.isSleeping() && !owner.isPassenger()
                && !owner.isVisuallySwimming() && !owner.isFallFlying() && !owner.isAutoSpinAttack();
    }

    public static void tick(Minecraft mc) {
        if (listener == null) return;
        if (!session(mc)) {
            clear();
            return;
        }
        int now = owner.tickCount;
        if (requested != null && (now > expires || !requested.matches(owner) || !usable(mc))) requested = null;
        if (original == null) return;
        if (!original.matches(owner)) {
            loseBlade();
            return;
        }
        if (!usable(mc) || mc.options.keyAttack.isDown() || impact >= 0 && now - impact >= RECOIL_TICKS
                || fade >= 0 && now - fade >= RETURN_TICKS
                || raised >= 0 && impact < 0 && now - raised >= ListeningGuard.STANCE_TICKS + RETURN_TICKS)
            stopMotion();
    }

    private static float ease(float t) {
        t = Math.clamp(t, 0F, 1F);
        return t * t * (3 - 2 * t);
    }

    private static float strength(float now) {
        if (impact >= 0) {
            float t = now - impact;
            return (impactFrom + (1 - impactFrom) * ease(t / 1.35F)) * (1 - ease((t - 6) / 4));
        }
        if (fade >= 0) return fadeFrom * (1 - ease((now - fade) / RETURN_TICKS));
        if (raised < 0) return 0;
        float t = now - raised;
        return (.08F + .92F * ease(t / 2.1F)) * (1 - ease((t - ListeningGuard.STANCE_TICKS) / RETURN_TICKS));
    }

    /** Both callers have already given a real swing, a heavy attack and an arena finisher precedence. */
    public static Pose pose(Player player, ItemStack rendered, float partial) {
        if (player != owner || original == null || raised < 0 && impact < 0 && fade < 0) return null;
        var mc = Minecraft.getInstance();
        if (!session(mc) || !usable(mc) || !original.matches(owner) || !BladeMotionPlayer.isReady()
                || !BladeCombatClient.isAvailable() || mc.options.keyAttack.isDown()) return null;
        // Vanilla's equip transition may still draw a second, identically named blade in the hand.
        var held = owner.getMainHandItem();
        var history = rendered.get(WeaponMastery.COMPONENT);
        if (!rendered.is(held.getItem()) || history == null || !history.id().equals(original.origin.weapon().orElse(null))
                || !Objects.equals(held.get(BladeSoulComponents.REFERENCE), rendered.get(BladeSoulComponents.REFERENCE)))
            return null;
        float now = owner.tickCount + Math.clamp(partial, 0F, 1F);
        float recoil = impact < 0 ? 0 : ease((now - impact) / 1.45F) * (1 - .4F * ease((now - impact - 3) / 6));
        return ListeningGuardMotion.sample(strength(now), recoil);
    }

    private static boolean visible(Minecraft mc) {
        return session(mc) && usable(mc) && BladeCombatClient.hudEnabled() && !mc.options.hideGui
                && !mc.getDebugOverlay().showDebugScreen() && ListeningGuard.holdsBlade(owner.getMainHandItem())
                && (original == null || original.matches(owner));
    }

    private static boolean answered() {
        return success >= 0 && owner.tickCount - success < SUCCESS_TICKS;
    }

    /** A live step timer keeps its side. The two panels then occupy opposite ends of the hotbar. */
    static boolean replacesStep(Minecraft mc) {
        return visible(mc) && MineralStepHud.cooldown() == 0 && MineralStepHud.duration() == 0
                && (stance() > 0 || answer() > 0 || answered() || cooldown() > 0);
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("listening_guard.absmod.hud." + key, args);
    }

    public static void render(Minecraft mc, GuiGraphics g) {
        if (!visible(mc)) return;
        int pose = stance(), window = answer(), wait = cooldown();
        boolean done = answered();
        if (!done && pose == 0 && window == 0 && wait == 0) return;
        int mid = g.guiWidth() / 2;
        int width = Math.min(94, mid - 125);
        if (width < 35) return;
        boolean occupied = MineralStepHud.mode() != 0 && (MineralStepHud.cooldown() > 0 || MineralStepHud.duration() > 0);
        int x = occupied ? mid - 121 - width : mid + 121;
        int y = g.guiHeight() - 29;
        int edge = done || window > 0 ? 0xFF91E2D8 : 0xFFFFAFD1;
        String state = done ? "answered" : pose > 0 ? "listening" : window > 0 ? "deflected" : "recovery";
        Component first = label(state);
        Component second = done ? label("done") : pose > 0 ? label("ticks", pose)
                : window > 0 ? label(width >= 84 ? "answer" : "seconds", (window + 19) / 20)
                : label("seconds", (wait + 19) / 20);
        TemperingScreen.panel(g, x, y, width, 26, edge, 0xEB432642);
        TemperingScreen.fit(g, mc.font, first, x + 2, y + 3, width - 4, edge, true);
        TemperingScreen.fit(g, mc.font, second, x + 2, y + 13, width - 4, 0xFFFFFBFD, true);
        float ratio = done ? 1 : pose > 0 ? pose / (float) ListeningGuard.STANCE_TICKS
                : window > 0 ? window / (float) ListeningGuard.ANSWER_TICKS
                : 1 - wait / (float) ListeningGuard.COOLDOWN_TICKS;
        int fill = Math.round((width - 4) * ratio);
        g.fill(x + 2, y + 23, x + width - 2, y + 24, 0xFF805F77);
        if (fill > 0) g.fill(x + 2, y + 23, x + 2 + fill, y + 24, edge);
    }
}
