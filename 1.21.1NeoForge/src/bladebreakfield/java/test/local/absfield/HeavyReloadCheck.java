package test.local.absfield;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.BladeKeys;
import com.abyssredemption.absmod.client.CombatVisuals;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.combat.BladeTiming;
import com.abyssredemption.absmod.item.Petalweaver;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;

/** Reload while the server's windup is still visible. Keep the same dark blade equipped throughout. */
final class HeavyReloadCheck {
    private boolean requested, invalid;
    private int samples, canceled, delay, overlays, quiet;
    private long generation;
    private CompletableFuture<Void> reload;

    static ItemStack sword() {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id("dark_meow_blade_stage_8"))
                .orElseThrow().getDefaultInstance();
    }

    static boolean unchanged(ServerPlayer player) {
        return player.getInventory().selected == 1 && ItemStack.matches(sword(), player.getMainHandItem())
                && player.getInventory().getItem(0).getDamageValue() == 2;
    }

    void notice(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay() || !(event.getMessage().getContents() instanceof TranslatableContents text)
                || !text.getKey().startsWith("combat.absmod.heavy_")) return;
        var state = BladeCombatClient.motionStatus(Minecraft.getInstance());
        ++canceled;
        delay = state.cooldownSeconds();
        invalid |= !text.getKey().equals("combat.absmod.heavy_cancelled.interrupted") || generation == 0
                || !state.dark() || state.stage() != 8 || state.slot() != 1
                || state.windupTicks() != 0 || delay <= 0 || delay > BladeTiming.COOLDOWN_SECONDS;
        System.out.println("BREAK_HEAVY_NOTICE key=" + text.getKey() + " windup=" + state.windupTicks()
                + " cooldown=" + delay);
    }

    void overlay() { if (reload != null) ++overlays; }

    boolean tick(Minecraft mc) throws ReflectiveOperationException {
        if (invalid || canceled > 1 || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown()
                || mc.gameMode.isDestroying() || mc.hitResult.getType() != HitResult.Type.MISS)
            throw new AssertionError("unexpected heavy result or competing interruption");
        var state = BladeCombatClient.motionStatus(mc);
        if (!requested) {
            if (!state.dark() || state.stage() != 8 || state.slot() != 1) return false;
            if (state.windupTicks() != 0 || state.cooldownSeconds() != 0)
                throw new AssertionError("heavy was not ready");
            requested = true;
            KeyMapping.click(BladeKeys.HEAVY.getKey());
            return false;
        }
        if (!state.dark() || state.stage() != 8 || state.slot() != 1 || !ItemStack.matches(sword(), mc.player.getMainHandItem()))
            throw new AssertionError("lost the dark blade");
        if (reload == null) {
            int remaining = state.windupTicks();
            if (remaining == 0 && samples == 0) return false;
            if (remaining < 3 || remaining > BladeTiming.WINDUP_TICKS || state.cooldownSeconds() <= 0
                    || state.windupOrigin().isEmpty() || !state.windupOrigin().get().matches(mc.player, true)
                    || BladeMotionPlayer.pose(mc.player, .5F) == null)
                throw new AssertionError("no active heavy windup");
            if (++samples < 3 || remaining > 7) return false;
            generation = BladeMotionPlayer.generation();
            System.out.println("BREAK_HEAVY_OPEN generation=" + generation + " remaining=" + remaining
                    + " samples=" + samples);
            reload = mc.reloadResourcePacks();
            return false;
        }
        if (!reload.isDone()) return false;
        reload.join();
        if (canceled == 0) return false;
        if (state.windupTicks() != 0 || state.windupOrigin().isPresent()
                || BladeMotionPlayer.pose(mc.player, .5F) != null || BladeMotionPlayer.active(mc.player.getUUID()))
            throw new AssertionError("heavy pose survived reload");
        if (++quiet < BladeTiming.WINDUP_TICKS + 6) return false;
        boolean shader = CombatVisuals.conservative();
        if (overlays == 0 || BladeMotionPlayer.generation() <= generation || !BladeMotionPlayer.isReady()
                || shader != Boolean.getBoolean("absmod.breakShaders") || shader && !Boolean.FALSE.equals(
                        Class.forName("net.irisshaders.iris.Iris").getMethod("isFallback").invoke(null)))
            throw new AssertionError("heavy reload did not restore the selected rendering pipeline");
        System.out.println("BREAK_HEAVY_STOP generation=" + BladeMotionPlayer.generation() + " overlays=" + overlays
                + " silent=" + quiet + " shader=" + shader);
        return true;
    }
}
