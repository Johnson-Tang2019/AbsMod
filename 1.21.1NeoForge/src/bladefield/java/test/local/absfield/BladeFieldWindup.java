package test.local.absfield;

import static test.local.absfield.BladeField.*;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** The two test barriers acknowledge real status deliveries. Only the spectator moves. */
final class BladeFieldWindup {
    private final ServerPlayer actor, viewer;
    private int initial, remaining;

    BladeFieldWindup(ServerPlayer actor, ServerPlayer viewer) {
        this.actor = actor;
        this.viewer = viewer;
        outside();
    }

    private void outside() {
        // Side view clears the rail and keeps the golem from obscuring the duelist.
        viewer.teleportTo(actor.serverLevel(), actor.getX() + 33, actor.getY() + 8, actor.getZ(), 90, 15);
    }

    boolean exited() { return remaining > 0; }

    void observe() {
        float distance = actor.distanceTo(viewer);
        check(viewer.level() == actor.level() && viewer.isSpectator()
                && actor.serverLevel().getChunkSource().chunkMap.getPlayersWatching(actor).contains(viewer)
                && viewer.hasLineOfSight(actor), "windup observer lost tracking or visibility");
        check(initial > 0 && !exited() ? distance < 32 : distance >= 33 && distance <= 35,
                "windup observer in wrong range");
    }

    void received(Player from, int code) {
        observe();
        float before = actor.distanceTo(viewer);
        if (initial == 0) {
            int ticks = ENTER_WINDUP - code;
            check(from == actor && ticks > 0 && ticks <= 12, "invalid initial windup");
            initial = ticks;
            viewer.teleportTo(actor.serverLevel(), actor.getX() + 4, actor.getY() + 1.25, actor.getZ(), 90, 24);
        } else {
            int ticks = EXIT_WINDUP - code;
            check(from == viewer && !exited() && ticks > 0 && ticks < initial, "invalid remaining windup");
            remaining = ticks;
            outside();
        }
        observe();
        System.out.println("BLADE_WINDUP_EDGE INTERRUPT event=" + (exited() ? "EXIT" : "ENTER")
                + " tick=" + actor.level().getGameTime() + " remaining=" + (exited() ? remaining : initial)
                + " before=" + before + " after=" + actor.distanceTo(viewer) + " tracking=true visible=true");
    }
}
