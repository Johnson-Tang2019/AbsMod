package test.local.absfield;

import static test.local.absfield.PatrolField.check;

import com.abyssredemption.absmod.survey.FieldTemper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Observe an entire real trial on the disposable integrated server, including the last legal tick. */
final class FieldTemperClock {
    private final FieldTemperEdge edge;
    private ServerPlayer owner;
    private int start = -1;
    private int last = -1;
    private volatile int observed = -1;
    private volatile boolean failed;
    private int expired;
    private long startedAt;
    private final boolean realtime = Boolean.getBoolean("absmod.fieldTemperRealtime");

    FieldTemperClock() { this(null); }

    FieldTemperClock(FieldTemperEdge edge) {
        this.edge = edge;
        NeoForge.EVENT_BUS.addListener(this::rightClick);
        NeoForge.EVENT_BUS.addListener(this::afterTick);
        NeoForge.EVENT_BUS.addListener(this::notice);
    }

    void arm(ServerPlayer player) {
        check(FieldTemper.snapshot(player) == null, "Previous trial still active");
        owner = player;
        if (edge != null) edge.arm(player);
    }

    void checkPace(ServerPlayer player) {
        check(player == owner && start >= 0 && !failed, "Missing trial start");
        if (realtime) {
            check(player.server.tickRateManager().tickrate() == 20.0F, "Unexpected server tick rate");
            return;
        }
        var server = player.server;
        int ticks = edge == null ? 6000 : edge.sprintTicks();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tick sprint " + ticks + "t");
        if (edge != null) check(server.tickRateManager().isSprinting(), "Edge sprint did not start");
    }

    private void rightClick(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() instanceof ServerPlayer player && player == owner && start < 0) {
            start = player.server.getTickCount();
            startedAt = System.nanoTime();
            if (edge != null) edge.start(start);
            System.out.println("CAL_CLOCK input=" + start);
        }
    }

    private void afterTick(ServerTickEvent.Post event) {
        if (owner == null || event.getServer() != owner.server || failed || start < 0) return;
        var view = FieldTemper.snapshot(owner);
        int age = owner.server.getTickCount() - start;
        // A network packet may be handled between the two server ticks.
        boolean next = last == -1 ? age == 0 || age == 1 : age == last + 1;
        if (last == -1 && view != null)
            System.out.println("CAL_CLOCK first=" + age + " remaining=" + view.remainingTicks());
        boolean valid;
        if (edge != null) valid = edge.observe(age, view);
        else valid = age < 6000 ? view != null && view.phase() == FieldTemper.Phase.SEARCH
                && view.remainingTicks() == 6000 - age : view == null;
        if (!next || !valid) {
            System.out.println("CAL_CLOCK unexpected age=" + age + " last=" + last + " view=" + view);
            failed = true;
            return;
        }
        last = age;
        if (age >= 5999) System.out.println("CAL_CLOCK age=" + age + " remaining=" +
                (view == null ? "none" : view.remainingTicks()));
        if (realtime && age == 6000) {
            long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000;
            System.out.println("CAL_REALTIME ticks=6000 elapsedMs=" + elapsedMillis);
        }
        if (age == 6001) owner = null;
        observed = age;
    }

    private void notice(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents message
                && message.getKey().equals("field_temper.absmod.expired")) ++expired;
    }

    boolean completed() {
        check(!failed && expired <= 1, "Timer drift or repeated expiry");
        return observed == 6001 && (edge == null ? expired == 1 : edge.hasNotices());
    }
}
