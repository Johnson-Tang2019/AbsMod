package test.local.absfield;

import static test.local.absfield.BladeField.check;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;
import java.net.InetSocketAddress;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.Connection;

/** Add a fixed receive delay at both ends of a disposable loopback test after joining the world. */
final class BladeDelay extends ChannelInboundHandlerAdapter {
    private static final int MILLIS = Integer.getInteger("absfield.delay", 0);
    private final String peer;
    private long reads, delivered, shortest = Long.MAX_VALUE, longest, total;

    private BladeDelay(String peer) { this.peer = peer; }

    static void install(Connection link, String peer) {
        if (MILLIS == 0) return;
        check(MILLIS > 0 && MILLIS <= 100 && link.getRemoteAddress() instanceof InetSocketAddress address
                && address.getAddress().isLoopbackAddress(), "local delay range and address");
        link.channel().pipeline().addBefore("packet_handler", "blade_delay", new BladeDelay(peer));
    }

    static void report(Connection link, BladeField.Scene scene) {
        if (MILLIS == 0) return;
        link.channel().pipeline().get(BladeDelay.class).snapshot(scene);
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) {
        // A single event loop and a fixed delay preserve TCP order. Never sleep on the render thread.
        long index = ++reads;
        long start = System.nanoTime();
        ctx.executor().schedule(() -> {
            if (!ctx.channel().isActive()) {
                ReferenceCountUtil.release(message);
                return;
            }
            record(index, TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - start));
            ctx.fireChannelRead(message);
        }, MILLIS, TimeUnit.MILLISECONDS);
    }

    private synchronized void record(long index, long elapsed) {
        check(++delivered == index, "reordered test delivery");
        shortest = Math.min(shortest, elapsed);
        longest = Math.max(longest, elapsed);
        total += elapsed;
    }

    private synchronized void snapshot(BladeField.Scene scene) {
        check(delivered > 0, "no delayed traffic");
        System.out.println("BLADE_DELAY " + scene + " peer=" + peer + " ms=" + MILLIS + " delivered=" + delivered
                + " minUs=" + shortest + " meanUs=" + total / delivered + " maxUs=" + longest);
    }
}
