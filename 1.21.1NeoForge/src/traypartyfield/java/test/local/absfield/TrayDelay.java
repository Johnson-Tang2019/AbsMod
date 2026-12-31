package test.local.absfield;

import static test.local.absfield.TrayParty.*;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;
import java.net.InetSocketAddress;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;

/** Delay decoded, ordered reads only inside a disposable loopback play connection. */
final class TrayDelay extends ChannelInboundHandlerAdapter {
    private static final long DELAY = TimeUnit.MILLISECONDS.toNanos(100);
    private final ArrayDeque<Read> pending = new ArrayDeque<>();
    private final String player;
    private volatile long floor;
    private long received, delivered, min = Long.MAX_VALUE, max, total;
    private record Read(long index, long start, long due, long wall, Object msg) {}

    private TrayDelay(String player) { this.player = player; }

    static TrayDelay install(Connection link, String player) {
        check(link.getRemoteAddress() instanceof InetSocketAddress address && address.getAddress().isLoopbackAddress()
                && link.channel().pipeline().get(TrayDelay.class) == null, "Wrong test connection");
        var delay = new TrayDelay(player);
        link.channel().pipeline().addBefore("packet_handler", "tray_delay", delay);
        System.out.println("NET_INSTALL player=" + player + " delayMs=100 wall=" + System.currentTimeMillis());
        return delay;
    }

    // Raise the minimum delivery time for one burst, retaining every packet and its original order.
    void releaseAfter(long deadline) { floor = deadline; }

    @Override public void channelRead(ChannelHandlerContext ctx, Object message) {
        long now = System.nanoTime();
        pending.add(new Read(++received, now, Math.max(now + DELAY, floor), System.currentTimeMillis(), message));
        if (pending.size() == 1) schedule(ctx);
    }

    private void schedule(ChannelHandlerContext ctx) {
        ctx.executor().schedule(() -> drain(ctx), Math.max(0, pending.getFirst().due - System.nanoTime()), TimeUnit.NANOSECONDS);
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
                packet = "kind=use x=" + use.getHitResult().getBlockPos().getX()
                        + " hand=" + use.getHand() + " seq=" + use.getSequence();
            } else if (first.msg instanceof ClientboundBlockUpdatePacket update
                    && update.getPos().getY() == 100 && update.getPos().getZ() == 8
                    && update.getBlockState().is(block("spring_crystal_tray"))) {
                packet = "kind=state x=" + update.getPos().getX() + " crop=" + crop(update.getBlockState());
            }
            if (packet != null) System.out.println("NET_READ player=" + player + " index=" + first.index
                    + " in=" + first.wall + " out=" + System.currentTimeMillis() + " us=" + duration + " " + packet);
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
        System.out.println("NET_STATS player=" + player + " step=" + step + " delivered=" + delivered
                + " minUs=" + min + " meanUs=" + total / delivered + " maxUs=" + max);
    }
}
