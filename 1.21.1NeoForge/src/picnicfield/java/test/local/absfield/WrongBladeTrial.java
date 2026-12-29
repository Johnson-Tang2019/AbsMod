package test.local.absfield;

import static test.local.absfield.HomecomingRoute.BLADE;
import static test.local.absfield.HomecomingRoute.CRYSTAL;
import static test.local.absfield.PicnicField.check;
import static test.local.absfield.PicnicTable.item;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.GuardianRoleReviews;
import com.abyssredemption.absmod.combat.BladeAttackScope;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.Homecoming;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Two independently tempered dark blades. Only the server-authorized finishing hit may advance the sampled one. */
final class WrongBladeTrial {
    static final String ITEM = "dark_meow_blade_stage_8";
    static final int SECOND = HomecomingRoute.SNACK;
    private static final int STOWED = 17;
    private UUID original, other;
    private GuardianEncounter guardian;
    private ServerPlayer player;
    private boolean switchAtHalf;
    private int hits;
    private float health;
    private CompoundTag sample;

    WrongBladeTrial() { NeoForge.EVENT_BUS.addListener(this::hit); }

    UUID other() { return other; }

    private static WeaponMastery.Record record(ServerPlayer p, int slot) {
        var stack = p.getInventory().getItem(slot);
        check(stack.is(item(ITEM).getItem()) && Homecoming.ready(p, stack), "Ineligible dark blade at " + slot);
        return stack.get(WeaponMastery.COMPONENT);
    }

    void trainSecond(PicnicField run) {
        run.step("supply another fresh dark blade and rank I cost", 5, p -> {
            var bag = p.getInventory();
            check(bag.getItem(SECOND).isEmpty(), "Occupied comparison slot");
            bag.setItem(SECOND, item(ITEM));
            check(bag.add(new ItemStack(Items.AMETHYST_SHARD, 4)) && bag.add(new ItemStack(Items.PINK_PETALS, 2)),
                    "No room for second workshop payment");
            p.giveExperienceLevels(1);
            p.inventoryMenu.broadcastFullState();
        });
        new HomecomingTraining(run, SECOND).train(0);
        run.step("compare the two trained originals", 5, p -> {
            var a = record(p, BLADE);
            var b = record(p, SECOND);
            original = a.id();
            other = b.id();
            check(!original.equals(other) && a.progress().equals(new WeaponMastery.Progress(4, 4, 1, 2))
                    && a.progress().equals(b.progress()) && p.getInventory().getItem(BLADE).getHoverName()
                    .equals(p.getInventory().getItem(SECOND).getHoverName()), "Expected two equal-rank namesakes");
            System.out.println("TRIP_PAIR ready first=" + original + " other=" + other + " item=" + ITEM);
        });
    }

    private static CompoundTag ledger(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("absmod:homecoming");
    }

    void begin(ServerPlayer p, GuardianEncounter boss, boolean wrong) {
        check(guardian == null && Homecoming.slot(p) == BLADE && Homecoming.snapshot(p).stage() == 1
                && original.equals(Homecoming.snapshot(p).weapon()) && original.equals(record(p, BLADE).id())
                && other.equals(record(p, wrong ? SECOND : STOWED).id()), "Missing battle originals");
        if (wrong) sample = ledger(p).copy();
        else if (sample != null) check(sample.equals(ledger(p)), "Retry restarted the trip");
        player = p;
        guardian = boss;
        switchAtHalf = wrong;
        health = boss.getHealth();
        hits = 0;
        check(health == 96, "Unexpected initial health");
    }

    private void hit(LivingDamageEvent.Post event) {
        if (event.getEntity() != guardian || guardian.getHealth() == health) return;
        var source = event.getSource();
        var expected = switchAtHalf && health <= 48 ? other : original;
        float left = guardian.getHealth();
        check(left >= 0 && left < health && source.getEntity() == player && source.getDirectEntity() == player
                && BladeAttackScope.primaryHit(player, guardian, source)
                && BladeAttackScope.authorizedWeapon(player, source) instanceof ItemStack stack
                && expected.equals(stack.get(WeaponMastery.COMPONENT).id()), "Wrong authorized blade");
        System.out.println("TRIP_PAIR hit boss=" + guardian.getUUID() + " weapon=" + expected
                + " before=" + health + " after=" + left);
        health = left;
        hits++;
    }

    void settled(ServerPlayer p, int wins) {
        var summary = GuardianReviews.snapshot(p, GuardianKind.BELL_HARE);
        var roles = GuardianRoleReviews.snapshot(p, GuardianKind.BELL_HARE);
        var a = record(p, BLADE);
        var b = record(p, switchAtHalf ? SECOND : STOWED);
        check(player == p && health == 0 && hits >= 2 && summary.hits() == hits && summary.last() > 0
                && roles != null && roles.total() == 96 && roles.blade() == 96 && original.equals(a.id())
                && other.equals(b.id()) && b.progress().equals(new WeaponMastery.Progress(5, 9, 1, 2)),
                "Wrong review or five-point credit");
        if (switchAtHalf) {
            var review = p.server.getAdvancements().get(PicnicTable.id("progression/review/clear"));
            var file = ServerQuestFile.INSTANCE;
            var team = file.getTeamData(p).orElseThrow();
            var quest = file.getQuest(0x56D0715C1100007BL);
            check(review != null && p.getAdvancements().getOrStartProgress(review).isDone()
                    && quest != null && team.isCompleted(quest) && quest.getTasks().size() == 1
                    && team.getProgress(quest.getTasks().iterator().next()) == 1, "Missing ordinary first win");
            check(sample.equals(ledger(p)) && Homecoming.invited(p) == null && Homecoming.slot(p) == BLADE
                    && a.progress().equals(new WeaponMastery.Progress(4, 4, 1, 2)), "Wrong final hit advanced the trip");
        } else sample = null;
        System.out.println("TRIP_PAIR report wins=" + wins + " hits=" + hits + " ticks=" + summary.last()
                + " first=" + a.progress().points() + " other=" + b.progress().points());
        guardian = null;
    }

    void retry(ServerPlayer p) {
        var bag = p.getInventory();
        check(sample.equals(ledger(p)) && bag.getItem(STOWED).isEmpty() && bag.getItem(CRYSTAL).getCount() == 1
                && other.equals(record(p, SECOND).id()), "Lost original or wrong offering cost");
        bag.setItem(STOWED, bag.removeItemNoUpdate(SECOND));
        bag.getItem(CRYSTAL).grow(1);
        HomecomingRoute.place(p, .5, 2.85);
        p.inventoryMenu.broadcastFullState();
    }
}
