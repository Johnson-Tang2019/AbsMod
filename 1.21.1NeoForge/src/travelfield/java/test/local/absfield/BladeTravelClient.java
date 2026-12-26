package test.local.absfield;

import static test.local.absfield.BladeField.*;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.CombatVisuals;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.network.BladeOrigin;
import com.abyssredemption.absmod.network.BladeSwingPayload;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** Keep the real attack key pressed through both transfers. The observer never changes worlds. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class BladeTravelClient {
    private final boolean viewer = Boolean.getBoolean("absfield.viewer");
    private final Set<UUID> attacks = new HashSet<>();
    private final Set<String> captures = new HashSet<>();
    private int title, joined, phase = -1, elapsed, settled, stillFrames, raisedFrames, heldTicks;
    private boolean failed, sent, acknowledged, holding;
    private UUID actor;
    private BladeOrigin original;
    private String previousInput;

    public BladeTravelClient() {
        receive = (ignored, code) -> begin(code);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ClientTickEvent.Pre.class, event -> {
            if (holding) Minecraft.getInstance().options.keyAttack.setDown(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ClientTickEvent.Post.class, event -> traceInput());
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ClientTickEvent.Post.class, this::tick);
        NeoForge.EVENT_BUS.addListener(this::capture);
    }

    // A screen change can clear the key mapping in the middle of a tick, even when the input stays down.
    private void traceInput() {
        if (viewer || phase < 0) return;
        var mc = Minecraft.getInstance();
        String state = "stage=" + phase + " world=" + (mc.level == null ? "none" : mc.level.dimension().location())
                + " held=" + holding + " key=" + mc.options.keyAttack.isDown() + " focus=" + mc.isWindowActive()
                + " screen=" + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName())
                + " overlay=" + (mc.getOverlay() != null) + " control=" + BladeCombatClient.isAvailable();
        if (!state.equals(previousInput)) System.out.println("TRAVEL_INPUT " + state);
        previousInput = state;
    }

    private void begin(int code) {
        check(code == phase + 1 && code <= 5, "unexpected stage " + code);
        if (phase == 1 || phase == 3) {
            boolean saw = !viewer || phase == 1;
            check(acknowledged == saw && (raisedFrames > 0) == saw, "missing swing before transfer " + phase);
            System.out.println("TRAVEL_SWING stage=" + phase + " frames=" + raisedFrames);
        }
        if (code % 2 == 1 && !viewer) {
            holding = false;
            Minecraft.getInstance().options.keyAttack.setDown(false);
        }
        phase = code;
        elapsed = settled = stillFrames = raisedFrames = heldTicks = 0;
        sent = acknowledged = false;
        System.out.println("TRAVEL_BEGIN stage=" + phase + " holding=" + holding);
    }

    private void listen(Minecraft mc) {
        var swing = ClientPayloadBridge.swing;
        ClientPayloadBridge.swing = packet -> {
            swing.accept(packet);
            try {
                observe(mc, packet);
            } catch (Throwable error) {
                fail(mc, error);
            }
        };
        var status = ClientPayloadBridge.status;
        ClientPayloadBridge.status = packet -> {
            status.accept(packet);
            check(!viewer || packet.slot() < 0, "private combo sent to spectator");
        };
        BladeDelay.install(mc.getConnection().getConnection(), viewer ? VIEWER : DUELIST);
        PacketDistributor.sendToServer(new Cue(JOIN));
    }

    private void observe(Minecraft mc, BladeSwingPayload packet) {
        check(phase > 0 && phase % 2 == 1 && !acknowledged && (!viewer || phase != 3)
                && actor.equals(packet.playerId()) && attacks.add(packet.attackId()), "unexpected swing " + phase);
        Player owner = mc.level.getPlayerByUUID(actor);
        check(owner != null && packet.origin().matches(owner, !viewer) && BladeMotionPlayer.active(actor),
                "wrong weapon or stale swing");
        acknowledged = true;
        System.out.println("TRAVEL_ACK stage=" + phase + " id=" + packet.attackId() + " world="
                + packet.origin().dimension() + " slot=" + packet.origin().slot()
                + " history=" + packet.origin().weapon().orElseThrow() + " soul=" + packet.origin().soul().orElseThrow());
    }

    private void tick(ClientTickEvent.Post ignored) {
        Minecraft mc = Minecraft.getInstance();
        if (failed) return;
        try {
            if (mc.screen instanceof DisconnectedScreen) {
                mc.stop();
                return;
            }
            if (mc.screen instanceof TitleScreen && ++title == 22) {
                mc.options.pauseOnLostFocus = false;
                String address = "127.0.0.1:" + PORT;
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("Blade travel", address, ServerData.Type.OTHER), false, null);
            }
            if (mc.player == null || mc.level == null || mc.gameMode == null || mc.screen != null
                    || mc.getOverlay() != null) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            if (phase < 0) {
                if (++joined == 36) {
                    check(BladeCombatClient.isAvailable(), "attack channel unavailable");
                    listen(mc);
                }
                return;
            }
            if (sent) return;
            check(++elapsed < 600, "travel phase timeout " + phase);
            if (phase % 2 == 0) {
                settle(mc);
                return;
            }
            if (!viewer && elapsed == 10) {
                holding = true;
                mc.options.keyAttack.setDown(true);
            }
            if (phase == 5 && elapsed == 12 && !viewer) {
                holding = false;
                mc.options.keyAttack.setDown(false);
            }
            if (phase == 5 && elapsed >= 45) {
                check(acknowledged && raisedFrames > 0 && attacks.size() == (viewer ? 2 : 3), "final swing");
                System.out.println("TRAVEL_SWING stage=5 frames=" + raisedFrames);
                BladeDelay.report(mc.getConnection().getConnection(), Scene.START);
                System.out.println("TRAVEL_CLIENT_PASS attacks=" + attacks.size() + " shots=" + captures.size());
                send();
            }
        } catch (Throwable error) {
            fail(mc, error);
        }
    }

    private void settle(Minecraft mc) throws ReflectiveOperationException {
        boolean away = phase == 2;
        if (mc.level.dimension() != (!viewer && away ? Level.NETHER : Level.OVERWORLD)) return;
        Player owner = mc.level.players().stream().filter(p -> DUELIST.equals(p.getScoreboardName())).findFirst().orElse(null);
        if (viewer && away) {
            if (owner != null) return;
        } else {
            if (owner == null || !(owner.getMainHandItem().getItem() instanceof MeowBladeItem)) return;
            BladeOrigin current = BladeOrigin.capture(owner);
            if (current.rank() != 3 || current.stage() != 9 || current.weapon().isEmpty() || current.soul().isEmpty()) return;
            if (phase == 0) {
                actor = owner.getUUID();
                original = current;
            }
            if (phase == 4 && current.weapon().equals(original.weapon())) return;
            check(actor.equals(owner.getUUID()) && (viewer || current.slot() == 0), "actor or selected slot");
            check(current.weapon().equals(original.weapon()) == (phase != 4)
                    && current.soul().equals(original.soul()) == (phase != 4), "unexpected weapon identity");
            check(WeaponMastery.read(owner.getMainHandItem()).art() == 2, "lost art");
            if (!viewer && phase > 0) {
                check(!original.matches(owner, true), "old origin accepted after world or blade change");
                check(mc.options.keyAttack.isDown() && holding, "attack key released before test input");
                ++heldTicks;
            }
        }
        check(!BladeMotionPlayer.active(actor) && (owner == null || BladeMotionPlayer.pose(owner, 0) == null),
                "stale player posture");
        var status = BladeCombatClient.visibleStatus(mc);
        check(status.comboStacks() == 0 && status.windupTicks() == 0 && status.cooldownSeconds() == 0,
                "stale combat state");
        if (++settled < 34 || stillFrames < 12) return;
        String pack = System.getProperty("absfield.pack");
        boolean enabled = !pack.equals("none") && !pack.equals("(off)");
        if (!pack.equals("none")) {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var iris = Class.forName("net.irisshaders.iris.Iris");
            check(Boolean.valueOf(enabled).equals(api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null)))
                    && Boolean.FALSE.equals(iris.getMethod("isFallback").invoke(null))
                    && pack.equals(iris.getMethod("getCurrentPackName").invoke(null)), "Iris fallback");
        }
        check(BladeMotionPlayer.isReady() && CombatVisuals.conservative() == enabled, "visual profile changed");
        System.out.println("TRAVEL_READY stage=" + phase + " level=" + mc.level.dimension().location() + " frames="
                + stillFrames + " held=" + heldTicks + " pack=" + pack);
        send();
    }

    private void send() {
        sent = true;
        PacketDistributor.sendToServer(new Cue(phase));
    }

    private void capture(RenderFrameEvent.Post event) {
        if (phase < 0 || sent || failed || actor == null) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.screen != null || mc.getOverlay() != null) return;
        Player owner = mc.level.getPlayerByUUID(actor);
        try {
            boolean posed = owner != null && BladeMotionPlayer.pose(owner,
                    event.getPartialTick().getGameTimeDeltaPartialTick(false)) != null;
            if (phase % 2 == 0 && settled > 0) {
                check(!posed && !BladeMotionPlayer.active(actor), "stale render after transfer");
                ++stillFrames;
                if (settled >= 26) shot(mc, "rest");
            } else if (phase % 2 == 1 && acknowledged && posed) {
                ++raisedFrames;
                shot(mc, "swing");
            }
        } catch (Throwable failure) {
            fail(mc, failure);
        }
    }

    private void shot(Minecraft mc, String kind) {
        String filename = "travel-" + phase + "-" + kind + ".png";
        if (!captures.add(filename)) return;
        System.out.println("TRAVEL_SHOT " + filename);
        Screenshot.grab(mc.gameDirectory, filename, mc.getMainRenderTarget(), ignored -> {});
    }

    private void fail(Minecraft mc, Throwable error) {
        failed = true;
        System.out.println("BLADE_FAIL travel " + phase + " " + error);
        error.printStackTrace();
        mc.stop();
    }
}
