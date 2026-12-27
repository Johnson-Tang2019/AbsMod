package test.local.absfield;

import static test.local.absfield.PatrolField.check;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.FieldTemper;
import dev.architectury.event.EventResult;
import dev.ftb.mods.ftbquests.events.ObjectCompletedEvent;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Control only the two crouch commands. The release jar owns the clock, combat and rewards. */
final class FieldTemperEdge {
    private static final String PREFIX = "absmod:progression/field_temper/";
    private static final String MESSAGE = "field_temper.absmod.";
    private static final List<String> GOALS = List.of("sample", "defeat", "complete", "overworld", "nether", "end");
    private final List<String> notices = new ArrayList<>();
    private final int press;
    private final boolean early;
    private ServerPlayer owner;
    private TeamData team;
    private UUID blade;
    private ItemStack original;
    private int start = -1, personal, tasks, quests, inputs;
    private boolean sprint, invalid;

    FieldTemperEdge(String mode) {
        check(mode.equals("early") || mode.equals("late"), "Bad deadline variant");
        early = mode.equals("early");
        press = early ? 5980 : 5981;
        NeoForge.EVENT_BUS.addListener(this::before);
        NeoForge.EVENT_BUS.addListener(this::grant);
        NeoForge.EVENT_BUS.addListener(this::notice);
        ObjectCompletedEvent.TASK.register(event -> {
            record(event, true);
            return EventResult.pass();
        });
        ObjectCompletedEvent.QUEST.register(event -> {
            record(event, false);
            return EventResult.pass();
        });
    }

    int mask() { return early ? 15 : 3; }

    void arm(ServerPlayer player) {
        owner = player;
        team = ServerQuestFile.INSTANCE.getTeamData(player).orElseThrow();
        var gear = player.getInventory().getItem(1);
        var record = gear.get(WeaponMastery.COMPONENT);
        check(record != null && record.progress().equals(new WeaponMastery.Progress(0, 0, 1, 1)), "Wrong starting blade");
        blade = record.id();
        System.out.println("CAL_EDGE_SETUP owner=" + player.getUUID() + " team=" + team.getTeamId()
                + " press=" + press + " input=server-command");
    }

    void start(int tick) { start = tick; }

    int sprintTicks() {
        var state = FieldTemper.snapshot(owner);
        var main = owner.getMainHandItem();
        var gear = main.get(WeaponMastery.COMPONENT);
        int age = owner.server.getTickCount() - start;
        check(start >= 0 && age < press - 1 && !sprint && !owner.isShiftKeyDown() && owner.onGround()
                && owner.blockPosition().equals(PatrolAudit.HOME) && state != null && ready(state)
                && state.settleTicks() == 0 && main.is(PatrolAudit.item("meow_blade")) && gear != null
                && gear.id().equals(blade) && gear.progress().equals(new WeaponMastery.Progress(1, 1, 1, 1))
                && personal == 3 && tasks == 3 && quests == 3, "Trial not ready for sprint");
        original = main.copy();
        sprint = true;
        int ticks = 6001 - age;
        System.out.println("CAL_EDGE_SPRINT age=" + age + " ticks=" + ticks + " kills=1 points=1");
        return ticks;
    }

    private static boolean ready(FieldTemper.Snapshot view) {
        return view.phase() == FieldTemper.Phase.RETURN && view.role() == Role.BLADE
                && view.inRange() && view.holdingLens() && view.holdingWeapon();
    }

    private void before(PlayerTickEvent.Pre event) {
        if (!sprint || event.getEntity() != owner) return;
        int age = owner.server.getTickCount() - start;
        if (age != press && age != 6001) return;
        // Run the normal server handler in the exact tick. No synthetic network latency or client key claim.
        var action = age == press ? Action.PRESS_SHIFT_KEY : Action.RELEASE_SHIFT_KEY;
        owner.connection.handlePlayerCommand(new ServerboundPlayerCommandPacket(owner, action));
        ++inputs;
        System.out.println("CAL_EDGE_INPUT age=" + age + " action=" + action);
    }

    boolean observe(int age, FieldTemper.Snapshot view) {
        boolean closed = age >= (early ? 5999 : 6000);
        boolean held = age >= press && age <= 6000;
        if (age >= 5979) {
            System.out.println("CAL_EDGE_TICK age=" + age + " held=" + owner.isShiftKeyDown()
                    + " left=" + (view == null ? "none" : view.remainingTicks())
                    + " settled=" + (view == null ? "none" : view.settleTicks()) + " grants=" + personal);
        }
        if (invalid || owner.isShiftKeyDown() != held || closed != (view == null)) return false;
        if (age >= 5979 && (!sprint || !owner.onGround() || !owner.blockPosition().equals(PatrolAudit.HOME)
                || !ItemStack.matches(owner.getMainHandItem(), original) || personal != (closed ? mask() : 3))) return false;
        return closed || view.ore() == FieldTemper.Ore.OPAL && view.remainingTicks() == 6000 - age
                && view.settleTicks() == Math.max(0, age - press + 1) && (!sprint || ready(view));
    }

    private void grant(AdvancementProgressEvent event) {
        if (event.getEntity() != owner) return;
        String id = event.getAdvancement().id().toString();
        if (!id.startsWith(PREFIX)) return;
        int index = GOALS.indexOf(id.substring(PREFIX.length()));
        if (index < 0 || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) {
            invalid = true;
            return;
        }
        personal = mark("personal", personal, index);
    }

    private void record(ObjectCompletedEvent<?> event, boolean task) {
        if (team == null || event.getData() != team) return;
        long index = event.getObject().getId() - (task ? 0x56D0715C2200008DL : 0x56D0715C1100008DL);
        if (index < 0 || index >= GOALS.size()) return;
        if (task) tasks = mark("task", tasks, (int) index);
        else quests = mark("quest", quests, (int) index);
    }

    private int mark(String kind, int seen, int index) {
        int bit = 1 << index;
        if ((seen & bit) != 0 || (mask() & bit) == 0) invalid = true;
        System.out.println("CAL_EDGE_GRANT " + kind + " " + GOALS.get(index)
                + " age=" + (owner.server.getTickCount() - start));
        return seen | bit;
    }

    private void notice(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents text && text.getKey().startsWith(MESSAGE)) {
            String key = text.getKey().substring(MESSAGE.length());
            notices.add(key);
            System.out.println("CAL_EDGE_NOTICE " + key + " text=" + event.getMessage().getString());
        }
    }

    boolean hasNotices() { return notices.size() >= 4; }

    void checkNotices() {
        check(notices.equals(List.of("start.opal", "sample", "defeat", early ? "complete" : "expired")),
                "Unexpected notices " + notices);
    }

    void afterHold(ServerPlayer player) {
        check(player == owner && player.isShiftKeyDown() && player.onGround() && FieldTemper.snapshot(player) == null,
                "Closed trial resumed on a fresh crouch");
    }

    void finish(ServerPlayer player) {
        check(player == owner && !invalid && !player.isShiftKeyDown() && inputs == 2 && FieldTemper.snapshot(player) == null
                && ItemStack.matches(player.getMainHandItem(), original) && player.getOffhandItem().is(PatrolAudit.item("vein_lens"))
                && personal == mask() && tasks == mask() && quests == mask(), "Wrong gear, duplicate grant or lingering trial");
        System.out.println("CAL_EDGE_END personal=" + personal + " tasks=" + tasks + " quests=" + quests
                + " kills=1 points=1 held=false active=false");
    }
}
