package test.local.absfield;

import com.abyssredemption.absmod.api.journey.JourneyMilestone;
import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.neoforge.journey.JourneyMilestoneEvent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;

import static test.local.absfield.RouteWorkshop.check;
import static test.local.absfield.RouteWorkshop.key;

/** Compare real survey grants with the separate immutable notification. Never grant a goal from the probe. */
final class JourneyEventProbe {
    private static final List<JourneyMilestone> NATIVE = new ArrayList<>();
    private static final List<JourneyMilestone> NOTICES = new ArrayList<>();

    private JourneyEventProbe() {}

    static void register() {
        check(!ICancellableEvent.class.isAssignableFrom(JourneyMilestoneEvent.class), "cancellable milestone");
        NeoForge.EVENT_BUS.addListener(JourneyEventProbe::granted);
        NeoForge.EVENT_BUS.addListener(JourneyEventProbe::received);
    }

    private static boolean survey(ResourceLocation id) {
        return id.getNamespace().equals("absmod") && id.getPath().startsWith("progression/survey/");
    }

    private static void granted(AdvancementProgressEvent event) {
        if (event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !(event.getEntity() instanceof ServerPlayer player) || !survey(event.getAdvancement().id())
                || !event.getAdvancementProgress().isDone()) return;
        NATIVE.add(new JourneyMilestone(player.getUUID(), player.level().dimension().location(),
                event.getAdvancement().id(), player.serverLevel().getGameTime()));
    }

    private static void received(JourneyMilestoneEvent event) {
        var notice = event.milestone();
        if (survey(notice.advancement())) NOTICES.add(notice);
    }

    static void verify(ServerPlayer player, boolean reopen) {
        var entries = JourneyLog.PAGES.stream().flatMap(List::stream).map(JourneyLog.Entry::advancement).toList();
        var goals = RouteRun.MARKS.stream().map(name -> key("progression/survey/" + name)).toList();
        int expected = 36 + RoutePages.LAST.size();
        check(JourneyLog.PAGES.size() == 24 && JourneyLog.PAGES.stream().allMatch(page -> page.size() == 6)
                && entries.size() == expected && entries.stream().distinct().count() == expected
                && entries.subList(24, 36).equals(goals), "missing, misplaced or duplicate personal milestones");
        for (int i = 0; i < RoutePages.LAST.size(); ++i) {
            var id = key("progression/" + RoutePages.LAST.get(i));
            var entry = JourneyLog.PAGES.get(6 + i / 6).get(i % 6);
            var advancement = player.server.getAdvancements().get(id);
            check(entry.advancement().equals(id) && entry.page() == RoutePages.targetPage(i) && advancement != null
                    && player.getAdvancements().getOrStartProgress(advancement).isDone()
                            == RoutePages.GEOLOGY.contains(RoutePages.LAST.get(i)), "unexpected stamp state " + id);
        }
        check(NATIVE.equals(NOTICES), "different native grants and notifications " + NATIVE + " vs " + NOTICES);
        check(NOTICES.size() == (reopen ? 0 : 12), "unexpected journey count " + NOTICES);
        if (!reopen) {
            check(NOTICES.stream().map(JourneyMilestone::advancement).toList().equals(goals),
                    "unexpected journey order " + NOTICES);
            for (var notice : NOTICES) {
                check(notice.playerId().equals(player.getUUID()), "wrong journey owner");
                System.out.println("ROUTE_NOTICE " + notice.advancement() + " " + notice.dimension()
                        + " tick=" + notice.gameTime());
            }
        }
        System.out.println("ROUTE_JOURNEY_EVENTS emitted=" + NOTICES.size() + " native=" + NATIVE.size()
                + " entries=" + entries.size() + " reopen=" + reopen);
        NATIVE.clear();
        NOTICES.clear();
    }
}
