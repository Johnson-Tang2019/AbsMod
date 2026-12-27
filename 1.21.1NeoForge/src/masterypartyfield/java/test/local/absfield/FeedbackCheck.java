package test.local.absfield;

import com.abyssredemption.absmod.client.CombatVisuals;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.neoforge.growth.TemperingEvents;
import com.abyssredemption.absmod.network.CombatFeedback;
import com.abyssredemption.absmod.network.MasteryCue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Observe actual clientbound messages before the HUD filters them. The fixture never fabricates a packet. */
final class FeedbackCheck {
    private int local, remote, defeats, updates, age, restored;
    private long ready;
    private boolean observer;
    private String capture;

    FeedbackCheck() {
        var original = TemperingEvents.receive;
        TemperingEvents.receive = message -> {
            original.accept(message);
            inspect(message);
        };
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }

    private static void check(boolean valid, String reason) {
        if (!valid) {
            System.out.println("PARTY_FAIL feedback " + reason);
            throw new AssertionError(reason);
        }
    }

    private void inspect(CombatFeedback message) {
        var mc = Minecraft.getInstance();
        check(mc.level != null && mc.player != null && mc.level.dimension().location().equals(message.dimension()),
                "wrong dimension or player");
        boolean mine = mc.player.getId() == message.owner();
        if (message instanceof CombatFeedback.Burst burst) {
            check(!burst.dark() && burst.twin(), "wrong burst");
            if (mine) local++;
            else remote++;
            check(burst.aura() == ((mine ? local : remote) == 1
                    ? CombatFeedback.Burst.Aura.RISE : CombatFeedback.Burst.Aura.NONE), "wrong aura");
            if (remote == 1 && local == 0) observer = true;
        } else {
            check(mine, "foreign private " + message.type().id());
            if (message instanceof MasteryCue cue) {
                check(cue.role() == Role.STAFF && cue.art() == 1 && cue.gain() == 1
                        && cue.points() == ++defeats && cue.triggered() == (defeats == 1), "wrong personal kill");
                if (defeats == 1) {
                    check(cue.cooldown() == 200, "wrong initial cooldown");
                    ready = cue.serverTick() + cue.cooldown();
                    capture = "first";
                }
                check(cue.serverTick() + cue.cooldown() == ready, "cooldown reset after second defeat");
            } else if (message instanceof CombatFeedback.Recovery update) {
                if (ready == 0) check(update.ticks() == 0, "stale recovery at login");
                else {
                    ++updates;
                    check(update.ticks() == Math.max(0L, ready - update.serverTick()), "drifting deadline");
                    if (update.ticks() == 0) {
                        check(restored == 0 && update.serverTick() == ready, "duplicate or late restoration");
                        restored = 1;
                        System.out.println("FEEDBACK_READY local=" + local + " remote=" + remote
                                + " defeats=" + defeats + " updates=" + updates + " tick=" + ready);
                    }
                }
            }
        }
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null) return;
        if (observer) {
            capture = "observer";
            observer = false;
        }
        if (local + remote != 4) return;
        var bag = mc.player.getInventory();
        switch (++age) {
            case 50 -> capture = "cooling";
            case 54 -> bag.selected = 1;
            case 59 -> capture = "bow";
            case 63 -> mc.options.hideGui = true;
            case 66 -> capture = "hidden";
            case 70 -> {
                mc.options.hideGui = false;
                bag.selected = 2;
            }
            case 74 -> capture = "empty";
            case 78 -> bag.selected = 0;
        }
        if (restored > 0) {
            if (++restored == 5) capture = "ready";
            if (restored == 36) capture = "expired";
        }
    }

    private void frame(RenderFrameEvent.Post event) {
        if (capture == null) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.getOverlay() != null || mc.player == null) return;
        var name = capture;
        capture = null;
        String pack = System.getProperty("absfield.pack");
        boolean enabled = !pack.equals("none") && !pack.equals("(off)");
        try {
            if (!pack.equals("none")) {
                var iris = Class.forName("net.irisshaders.iris.Iris");
                check(Boolean.FALSE.equals(iris.getMethod("isFallback").invoke(null))
                        && pack.equals(iris.getMethod("getCurrentPackName").invoke(null)), "wrong shader " + pack);
            } else check(!net.neoforged.fml.ModList.get().isLoaded("iris")
                    && !net.neoforged.fml.ModList.get().isLoaded("sodium"), "unclean control");
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
        check(CombatVisuals.conservative() == enabled, "wrong shader mode");
        int held = WeaponMastery.read(mc.player.getMainHandItem()).art();
        check(held == (name.equals("bow") || name.equals("hidden") ? 2 : name.equals("empty") ? 0 : 1)
                && mc.options.hideGui == name.equals("hidden"), "incorrect hand or F1 " + name);
        System.out.println("FEEDBACK_FRAME name=" + name + " pack=" + pack + " art=" + held
                + " tick=" + mc.level.getGameTime() + " ready=" + ready);
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }
}
