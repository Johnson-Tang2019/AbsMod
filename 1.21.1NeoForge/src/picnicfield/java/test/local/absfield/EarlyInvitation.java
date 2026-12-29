package test.local.absfield;

import static test.local.absfield.PicnicField.check;
import static test.local.absfield.PicnicTable.TABLE;

import com.abyssredemption.absmod.client.GuideCompanionScreen;
import com.abyssredemption.absmod.client.GuideRouteScreen;
import com.abyssredemption.absmod.spirit.Picnic;
import com.abyssredemption.absmod.survey.Homecoming;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Keep the original daytime picnic alive through the first fight. Only the invitation's timing changes. */
final class EarlyInvitation {
    // Leave the north seat outside the ritual's 3 x 3 clearance, even if the guest stops short of the seat.
    static final BlockPos ALTAR = TABLE.offset(3, -1, -3);
    private long started, expires;
    private UUID guest;

    // Fight across a row of the existing cherry deck. Leaving the four-block radius would invalidate this test.
    static void position(ServerPlayer p, double targetX) {
        double center = TABLE.getX() + .5;
        double x = Math.clamp(targetX + (targetX > center ? -2.25 : 2.25), center - 1.85, center + 1.85);
        p.teleportTo(p.serverLevel(), x, TABLE.getY() + .125, TABLE.getZ() - 2, Set.of(), 0, 0);
        p.resetFallDistance();
        p.setDeltaMovement(Vec3.ZERO);
    }

    void seated(ServerPlayer p, PicnicTable table) {
        var scene = Picnic.snapshot(p);
        var trip = Homecoming.snapshot(p);
        long now = p.serverLevel().getGameTime();
        check(scene != null && trip.stage() == 1 && Homecoming.invited(p) == null && table.history(p).latest() == -1,
                "The first cup must precede combat");
        ordinaryAwards(p, false);
        started = now - trip.elapsedTicks();
        expires = now + scene.remainingTicks();
        guest = scene.soul();
        position(p, ALTAR.getX() + .5);
        System.out.println("TRIP_EARLY served tick=" + now + " start=" + started + " expires=" + expires + " soul=" + guest);
    }

    void won(ServerPlayer p) {
        var scene = Picnic.snapshot(p);
        long now = p.serverLevel().getGameTime();
        check(scene != null && scene.soul().equals(guest) && now + scene.remainingTicks() == expires
                && Picnic.needsNewInvitation(p) && Homecoming.invited(p) != null, "Old invitation expired or replaced");
        ordinaryAwards(p, false);
        PicnicTable.look(p, false);
        System.out.println("TRIP_EARLY won tick=" + now + " remaining=" + scene.remainingTicks());
    }

    void ate(ServerPlayer p, PicnicTable table) {
        long now = p.serverLevel().getGameTime();
        var trip = Homecoming.snapshot(p);
        int bite = table.treat().index(PicnicTable.cup(0));
        check(now < expires && now - trip.elapsedTicks() == started && !Picnic.needsNewInvitation(p)
                && !Picnic.awaiting(p) && Picnic.snapshot(p) == null && p.getMainHandItem().isEmpty()
                && table.history(p).equals(new Picnic.History(1 << bite, 1 << bite, 0, 0, 0, bite)),
                "The old meal must count exactly once, only in the picnic album");
        table.preserved(p);
        ordinaryAwards(p, true);
        System.out.println("TRIP_EARLY ate tick=" + now + " entry=" + bite + " elapsed=" + trip.elapsedTicks());
    }

    private static void ordinaryAwards(ServerPlayer p, boolean done) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        for (int i = 0; i < 2; ++i) {
            var name = i == 0 ? "share" : "wish";
            var goal = p.server.getAdvancements().get(PicnicTable.id("progression/picnic/" + name));
            var quest = file.getQuest(0x56D0715C1100009FL + i);
            check(goal != null && p.getAdvancements().getOrStartProgress(goal).isDone() == done
                    && quest != null && quest.getTasks().size() == 1 && team.isCompleted(quest) == done,
                    "Ordinary picnic award " + name);
            var task = quest.getTasks().iterator().next();
            check(task.getId() == 0x56D0715C2200009FL + i && team.getProgress(task) == (done ? 1 : 0)
                    && team.isCompleted(task) == done, "Ordinary picnic task " + name);
        }
    }

    private static void press(Minecraft mc, String key) {
        var label = Component.translatable(key).getString();
        mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.active && b.getMessage().getString().equals(label)).findFirst().orElseThrow().onPress();
    }

    void hint(PicnicField run, boolean old) {
        String key = "pin.absmod.hint." + (old ? "homecoming.reinvite" : "picnic.eat");
        run.slot(HomecomingRoute.GUIDE);
        run.step("verify invitation before opening handbook", 3, p -> {
            var scene = Picnic.snapshot(p);
            check(p.getOffhandItem().isEmpty() && scene != null && scene.soul().equals(guest)
                    && Picnic.needsNewInvitation(p) == old && Homecoming.snapshot(p).stage() == 2, "Dinner state");
        });
        run.act("open ordinary handbook", 6, mc -> {
            mc.player.setXRot(-60);
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.until("book", mc -> mc.screen instanceof BookViewScreen);
        run.act("routes", 2, mc -> press(mc, "guide.absmod.routes.open"));
        run.act("suggestions", 5, mc -> press(mc, "guide.absmod.next.open"));
        run.act("read live invitation hint", 2, mc -> {
            var screen = (GuideCompanionScreen) mc.screen;
            int index = screen.visiblePages().indexOf(229);
            check(index >= 0, "Meal page not found");
            var action = screen.visibleActions().get(index);
            check(action.getContents() instanceof TranslatableContents message && message.getKey().equals(key)
                    && !action.getString().isBlank() && !action.getString().contains("absmod."), "Wrong hint " + action);
            System.out.println("TRIP_EARLY hint page=229 key=" + key + " text=" + action.getString());
        });
        run.photo(old ? "03-reinvite" : "03-fresh");
        run.act("close suggestions and book", 6, mc -> {
            mc.screen.onClose();
            check(mc.screen instanceof GuideRouteScreen, "Missing routes");
            mc.screen.onClose();
            check(mc.screen instanceof BookViewScreen, "Missing handbook");
            mc.screen.onClose();
        });
    }
}
