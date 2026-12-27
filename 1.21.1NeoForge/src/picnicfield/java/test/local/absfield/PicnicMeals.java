package test.local.absfield;

import static test.local.absfield.PicnicField.check;

import com.abyssredemption.absmod.spirit.Picnic;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;

/** Observe actual start, interruption, consumption, bottle conversion and the independent save entries. */
final class PicnicMeals {
    private static final List<String> GOALS = List.of("share", "wish", "pair", "camp", "moon", "album");
    private final PicnicTable table;
    private final Set<String> stamps = new HashSet<>();
    private boolean repeated;
    private ServerPlayer owner;
    private long start, finish;
    private int starts, finishes, stops, bottles;
    private ItemStack meal, result;
    private Picnic.History before;

    PicnicMeals(PicnicTable table) {
        this.table = table;
        NeoForge.EVENT_BUS.addListener(this::earned);
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(this::finished);
        NeoForge.EVENT_BUS.addListener(this::stopped);
    }

    private void earned(AdvancementProgressEvent event) {
        if (event.getEntity() != owner || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        var key = event.getAdvancement().id();
        String root = "progression/picnic/";
        if (!key.getNamespace().equals("absmod") || !key.getPath().startsWith(root)) return;
        var name = key.getPath().substring(root.length());
        if (!stamps.add(name)) repeated = true;
        System.out.println("PICNIC_GRANT " + name);
    }

    private void started(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() == owner && meal != null && ItemStack.matches(event.getItem(), meal)) {
            start = owner.serverLevel().getGameTime();
            starts++;
        }
    }

    private void finished(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() == owner && meal != null && ItemStack.matches(event.getItem(), meal)) {
            finish = owner.serverLevel().getGameTime();
            result = event.getResultStack().copy();
            finishes++;
        }
    }

    private void stopped(LivingEntityUseItemEvent.Stop event) {
        if (event.getEntity() == owner && meal != null && ItemStack.matches(event.getItem(), meal)) stops++;
    }

    void attach(ServerPlayer player) { owner = player; }

    void prepare(ServerPlayer p, int round) {
        check(owner == p && (Picnic.snapshot(p) != null) == (round > 0), "Unexpected table for meal " + round);
        before = table.history(p);
        starts = finishes = stops = 0;
        result = null;
        var food = table.food(round);
        meal = PicnicTable.item(food.id());
        var inv = p.getInventory();
        bottles = inv.countItem(Items.GLASS_BOTTLE);
        if (!inv.getItem(7).isEmpty()) {
            check(inv.getItem(7).is(Items.GLASS_BOTTLE) && inv.getItem(10 + bottles).isEmpty(), "Meal slot occupied");
            inv.setItem(10 + bottles, inv.removeItemNoUpdate(7));
        }
        // Hunger is a starting condition, not a substitute for a real 32-tick use. Test drinks at full hunger.
        p.getFoodData().setFoodLevel(food.drink() ? 20 : 8);
        inv.setItem(7, meal.copy());
        p.inventoryMenu.broadcastFullState();
    }

    void interrupted(ServerPlayer p) {
        check(starts == 1 && stops == 1 && finishes == 0 && ItemStack.matches(p.getMainHandItem(), meal)
                && Picnic.snapshot(p) != null && before.equals(table.history(p)), "Partial use consumed the invitation");
        System.out.println("PICNIC_STOP food=retained window=active");
    }

    void eaten(ServerPlayer p, int round, String label) {
        boolean credited = round > 0;
        var food = table.food(round);
        check(starts == (round == 1 ? 2 : 1) && finishes == 1 && stops == (round == 1 ? 1 : 0)
                && finish - start >= 31 && result != null && ItemStack.matches(result, p.getMainHandItem())
                && (food.drink() ? result.is(Items.GLASS_BOTTLE) : result.isEmpty())
                && p.getInventory().countItem(Items.GLASS_BOTTLE) == bottles + (food.drink() ? 1 : 0),
                "Meal or bottle " + label + " " + starts + "/" + finishes + "/" + stops + " ticks=" + (finish - start));
        check(Picnic.snapshot(p) == null && !Picnic.awaiting(p) && (!credited || table.tea(p) > 0), "Ticket leak or tea lost");
        if (!credited) check(before.equals(table.history(p)), "Credited an expired or used invitation");
        table.preserved(p);
        System.out.println("PICNIC_MEAL " + label + " id=" + food.id() + " ticks=" + (finish - start)
                + " bottle=" + food.drink() + " credit=" + credited);
    }

    void state(ServerPlayer p, String label, int count, boolean reopen) {
        var record = table.history(p);
        int mask = count == 0 ? 0 : count == 1 ? 1 : count < 5 ? 31 : 63;
        int combos = 0, wishes = 0, scenery = 0, latest = -1;
        for (int i = 1; i <= count; ++i) {
            int food = table.food(i).ordinal();
            latest = food * 4 + (i - 1) % 5 % 4;
            combos |= 1 << latest;
            if (i > 1) scenery |= 1 << latest;
            if (i == 2 || i >= 3 && table.food(i) == table.treat()) wishes |= 1 << latest;
        }
        check(record != null && record.combinations() == combos && record.latest() == latest && record.wished() == wishes
                && record.paired() == scenery && record.camp() == scenery && record.moon() == scenery
                && record.foodCount() == Math.min(count, 5), "Wrong book " + label + " " + record);
        check(!repeated && stamps.size() == (reopen ? 0 : Integer.bitCount(mask)), "Unexpected rewards " + stamps);
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        for (int i = 0; i < GOALS.size(); ++i) {
            boolean done = (mask & 1 << i) != 0;
            var name = GOALS.get(i);
            var goal = p.server.getAdvancements().get(PicnicTable.id("progression/picnic/" + name));
            var quest = file.getQuest(0x56D0715C1100009FL + i);
            check(stamps.contains(name) == (done && !reopen) && goal != null
                    && p.getAdvancements().getOrStartProgress(goal).isDone() == done
                    && quest != null && team.isCompleted(quest) == done && quest.getTasks().size() == 1,
                    "Personal or FTB mismatch " + label + "/" + name);
            var task = quest.getTasks().iterator().next();
            check(task.getId() == 0x56D0715C2200009FL + i && team.isCompleted(task) == done
                    && team.getProgress(task) == (done ? 1 : 0), "Wrong FTB count " + name);
        }
        System.out.println("PICNIC_STATE " + label + " personal=" + mask + " ftb=" + mask + " count=" + record.foodCount()
                + " combinations=" + combos + " wished=" + wishes + " scenery=" + scenery + " latest=" + latest);
    }
}
