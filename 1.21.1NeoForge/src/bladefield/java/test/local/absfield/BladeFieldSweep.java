package test.local.absfield;

import static test.local.absfield.BladeField.*;

import com.abyssredemption.absmod.client.BladeCombatClient;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.AttackSweepParticle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Read-only counters. The native particle provider, packet delivery and overlay remain unchanged. */
final class BladeFieldSweep extends ChannelInboundHandlerAdapter {
    private final AtomicInteger packets = new AtomicInteger();
    private final Set<AttackSweepParticle> particles = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Field active, pending;
    private Scene scene;
    private int overlays;
    private boolean invalidOverlay;

    BladeFieldSweep(Minecraft mc) throws ReflectiveOperationException {
        active = ParticleEngine.class.getDeclaredField("particles");
        pending = ParticleEngine.class.getDeclaredField("particlesToAdd");
        check(active.trySetAccessible() && pending.trySetAccessible(), "cannot inspect particle engine");
        mc.getConnection().getConnection().channel().pipeline().addBefore("packet_handler", "absfield_sweep", this);
        NeoForge.EVENT_BUS.addListener(this::overlay);
    }

    @Override
    public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
        count(message);
        context.fireChannelRead(message);
    }

    private void count(Object message) {
        if (message instanceof BundlePacket<?> bundle) bundle.subPackets().forEach(this::count);
        if (message instanceof ClientboundLevelParticlesPacket packet
                && packet.getParticle().getType() == ParticleTypes.SWEEP_ATTACK) packets.incrementAndGet();
    }

    private void overlay(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay() || !(event.getMessage().getContents() instanceof TranslatableContents text)) return;
        String key = text.getKey();
        if (!key.startsWith("combat.absmod.heavy_")) return;
        var state = BladeCombatClient.visibleStatus(Minecraft.getInstance());
        ++overlays;
        boolean expected = scene == Scene.HEAVY && key.equals("combat.absmod.heavy_hit")
                || scene == Scene.INTERRUPT && key.equals("combat.absmod.heavy_cancelled.interrupted");
        invalidOverlay |= !expected || state.windupTicks() != 0 || state.cooldownSeconds() <= 0;
        System.out.println("BLADE_OVERLAY " + scene + " key=" + key + " pending=" + state.windupTicks()
                + " cooldown=" + state.cooldownSeconds());
    }

    void begin(Scene next) {
        scene = next;
        overlays = 0;
        // Cumulative totals keep particles arriving after the scene cut visible to the next check.
    }

    void sample(Minecraft mc, int action) throws IllegalAccessException {
        int before = particles.size();
        for (Object queue : ((Map<?, ?>) active.get(mc.particleEngine)).values()) sample((Iterable<?>) queue);
        sample((Iterable<?>) pending.get(mc.particleEngine));
        if (before != particles.size()) {
            System.out.println("BLADE_SWEEP_PARTICLE " + scene + " tick=" + action + " count=" + particles.size());
        }
    }

    private void sample(Iterable<?> queue) {
        for (Object particle : queue) if (particle instanceof AttackSweepParticle sweep) particles.add(sweep);
    }

    void verify(boolean viewer) {
        int expected = scene == Scene.VANILLA ? 1 : 0;
        System.out.println("BLADE_PARTICLES " + scene + " packets=" + packets.get() + " spawned=" + particles.size()
                + " overlays=" + overlays);
        check(packets.get() == expected && particles.size() == expected, "unexpected white sweep in " + scene);
        check(!invalidOverlay && overlays == (!viewer && scene.heavy() ? 1 : 0), "out-of-sync result " + scene);
    }
}
