package test.local.absfield;

import static test.local.absfield.PondParty.*;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;

import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;

import java.net.InetSocketAddress;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;

/** Delay decoded, ordered reads only inside a disposable loopback play connection. */
final class PondDelay extends ChannelInboundHandlerAdapter {
    private static final long DELAY = TimeUnit.MILLISECONDS.toNanos(100);
    private final ArrayDeque<Read> pending = new ArrayDeque<>();
    private final String player;
    private long received, delivered, min = Long.MAX_VALUE, max, total;

    private record Read(long index, long start, long due, long wall, Object msg) {}

    private PondDelay(String player) {
        this.player = player;
    }

    static PondDelay install(Connection link, String player) {
        check(
                link.getRemoteAddress() instanceof InetSocketAddress address
                        && address.getAddress().isLoopbackAddress()
                        && link.channel().pipeline().get(PondDelay.class) == null,
                "Wrong test connection");
        var delay = new PondDelay(player);
        link.channel().pipeline().addBefore("packet_handler", "pond_delay", delay);
        System.out.println(
                "NET_INSTALL player=" + player + " delayMs=100 wall=" + System.currentTimeMillis());
        return delay;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) {
        long now = System.nanoTime();
        pending.add(new Read(++received, now, now + DELAY, System.currentTimeMillis(), message));
        if (pending.size() == 1) schedule(ctx);
    }

    private void schedule(ChannelHandlerContext ctx) {
        ctx.executor()
                .schedule(
                        () -> drain(ctx),
                        Math.max(0, pending.getFirst().due - System.nanoTime()),
                        TimeUnit.NANOSECONDS);
    }

    private void drain(ChannelHandlerContext ctx) {
        while (!pending.isEmpty()) {
            var first = pending.getFirst();
            long now = System.nanoTime();
            if (first.due > now) {
                schedule(ctx);
                return;
            }
            pending.removeFirst();
            if (!ctx.channel().isActive()) {
                ReferenceCountUtil.release(first.msg);
                continue;
            }
            long duration = TimeUnit.NANOSECONDS.toMicros(now - first.start);
            record(first.index, duration);
            String packet = null;
            if (first.msg instanceof ServerboundUseItemOnPacket use) {
                packet =
                        "kind=use x="
                                + use.getHitResult().getBlockPos().getX()
                                + " hand="
                                + use.getHand()
                                + " seq="
                                + use.getSequence();
            }
            if (packet != null)
                System.out.println(
                        "NET_READ player="
                                + player
                                + " index="
                                + first.index
                                + " in="
                                + first.wall
                                + " out="
                                + System.currentTimeMillis()
                                + " us="
                                + duration
                                + " "
                                + packet);
            ctx.fireChannelRead(first.msg);
        }
    }

    private synchronized void record(long index, long us) {
        check(++delivered == index && us >= 100_000, "Reordered or prematurely released read");
        min = Math.min(min, us);
        max = Math.max(max, us);
        total += us;
    }

    synchronized void report(Step step) {
        check(delivered > 0 && min >= 100_000, "No positive delay");
        System.out.println(
                "NET_STATS player="
                        + player
                        + " step="
                        + step
                        + " delivered="
                        + delivered
                        + " minUs="
                        + min
                        + " meanUs="
                        + total / delivered
                        + " maxUs="
                        + max);
    }
}
