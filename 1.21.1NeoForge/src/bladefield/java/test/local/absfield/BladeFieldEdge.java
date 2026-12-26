package test.local.absfield;

import static test.local.absfield.BladeField.*;

import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;

/** Move only the spectator, after an actual second authorization and before the slot change. */
final class BladeFieldEdge implements CommandSource {
    private static final Pattern STATE = Pattern.compile(", authorized=(\\d+), lastAttackId=([0-9a-f-]{36}),");
    private final ServerPlayer actor, viewer;
    private final long second;
    private long authorized;
    private UUID lastAttack;
    private boolean crossed;

    BladeFieldEdge(ServerPlayer actor) {
        this.actor = actor;
        viewer = actor.server.getPlayerList().getPlayerByName(VIEWER);
        check(viewer != null && viewer.isSpectator(), "missing spectator");
        inspect();
        second = authorized + 2;
    }

    boolean crossed() { return crossed; }

    void observe() {
        check(viewer.level() == actor.level() && viewer.isSpectator()
                && actor.serverLevel().getChunkSource().chunkMap.getPlayersWatching(actor).contains(viewer)
                && viewer.hasLineOfSight(actor), "spectator lost sight or tracking");
        float before = viewer.distanceTo(actor);
        if (!crossed) {
            check(before <= 32 && actor.getInventory().selected == 0, "late observer crossing");
            inspect();
            if (authorized < second) return;
            check(authorized == second, "missed second authorization");
            // Look over the rail and along the platform's clear central axis, 33 blocks horizontally.
            viewer.teleportTo(actor.serverLevel(), actor.getX(), actor.getY() + 8, actor.getZ() + 33, 180, 15);
            crossed = true;
            check(viewer.hasLineOfSight(actor)
                    && actor.serverLevel().getChunkSource().chunkMap.getPlayersWatching(actor).contains(viewer),
                    "spectator lost tracking at crossing");
            System.out.println("BLADE_EDGE FRESH_SWAP id=" + lastAttack + " tick=" + actor.level().getGameTime()
                    + " slot=" + actor.getInventory().selected + " before=" + before + " after=" + viewer.distanceTo(actor)
                    + " tracking=true visible=true");
        }
        check(viewer.distanceTo(actor) >= 33 && viewer.distanceTo(actor) <= 35, "spectator left test range");
    }

    // Route the existing inspection command to this local sink. No client packet or combat input is created.
    private void inspect() {
        lastAttack = null;
        actor.server.getCommands().performPrefixedCommand(actor.server.createCommandSourceStack().withSource(this),
                "absmod combat inspect " + DUELIST);
        check(lastAttack != null, "combat inspection unavailable");
    }

    @Override public void sendSystemMessage(Component message) {
        if (!(message.getContents() instanceof TranslatableContents data)
                || !data.getKey().equals("commands.absmod.combat.inspect")) return;
        var state = STATE.matcher((String) data.getArgs()[1]);
        if (state.find()) {
            authorized = Long.parseLong(state.group(1));
            lastAttack = UUID.fromString(state.group(2));
        }
    }

    @Override public boolean acceptsSuccess() { return true; }
    @Override public boolean acceptsFailure() { return false; }
    @Override public boolean shouldInformAdmins() { return false; }
}
