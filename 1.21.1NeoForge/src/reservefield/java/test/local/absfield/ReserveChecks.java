package test.local.absfield;

import static test.local.absfield.ReserveField.check;

import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.ReserveArts;
import com.abyssredemption.absmod.growth.WeaponMastery;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;

/** Old, real weapon records get preset ranks, never a reserve, a kill or a quest. */
final class ReserveChecks {
    private static final List<String> GOALS = List.of("fit", "trigger", "refill", "dawn", "ember", "tide");
    private final Set<String> awarded = new HashSet<>();
    private final UUID[] ids = new UUID[4];
    private final boolean reopen;
    private ServerPlayer owner;
    private boolean repeated;

    ReserveChecks(boolean reopen) {
        this.reopen = reopen;
        NeoForge.EVENT_BUS.addListener(this::progress);
    }

    static ItemStack item(String name, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", name))
                .orElseThrow(), count);
    }

    private void progress(AdvancementProgressEvent event) {
        if (event.getEntity() != owner || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        var id = event.getAdvancement().id();
        String prefix = "progression/reserve/";
        if (!id.getNamespace().equals("absmod") || !id.getPath().startsWith(prefix)) return;
        var key = id.getPath().substring(prefix.length());
        if (!awarded.add(key)) repeated = true;
        System.out.println("RESERVE_GRANT " + key);
    }

    void attach(ServerPlayer p) {
        owner = p;
        var bag = p.getInventory();
        if (!reopen) {
            var level = p.serverLevel();
            level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, p.server);
            for (var pos : BlockPos.betweenClosed(-9, 89, -6, 9, 89, 12))
                level.setBlockAndUpdate(pos, Blocks.SMOOTH_QUARTZ.defaultBlockState());
            p.teleportTo(level, .5, 90.125, .5, Set.of(), 0, 0);
            bag.clearContent();
            bag.selected = 0;
            bag.setItem(0, item("resonance_heart", 1));
            bag.setItem(1, item("meow_blade", 1));
            bag.setItem(2, item("blossom_staff", 1));
            bag.setItem(3, item("blossom_staff", 1));
            bag.setItem(4, item("blossom_bow", 1));
            for (int i = 1; i <= 4; ++i)
                check(WeaponMastery.imprint(bag.getItem(i), i == 4 ? 1 : 2, i == 3 ? 2 : 1), "Rank " + i);
            bag.setItem(5, PotionContents.createItemStack(Items.POTION, Potions.STRONG_SWIFTNESS));
            var named = item("ember_silver_ingot", 1);
            named.set(DataComponents.CUSTOM_NAME, Component.literal("Keep"));
            bag.setItem(6, named);
            bag.setItem(9, item("dawn_opal", 1));
            bag.setItem(10, item("star_tide_crystal", 1));
            bag.setItem(11, new ItemStack(Items.PINK_PETALS));
            p.inventoryMenu.broadcastFullState();
        }
        for (int i = 0; i < ids.length; ++i) ids[i] = bag.getItem(i+1).get(WeaponMastery.COMPONENT).id();
        check(Set.of(ids).size() == 4, "Repeated identity in baseline");
        System.out.println("RESERVE_OWNER " + p.getUUID() + " team=" + ServerQuestFile.INSTANCE.getTeamData(p)
                .orElseThrow().getTeamId() + " ids=" + String.join(",", java.util.Arrays.stream(ids).map(UUID::toString).toList()));
    }

    void snapshot(ServerPlayer p, String label, int expected, String record, String resources) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        check(p == owner && !repeated && awarded.size() == (reopen ? 0 : Integer.bitCount(expected)),
                "Repeated or missing grant " + label + " " + awarded);
        for (int i = 0; i < GOALS.size(); i++) {
            var key = GOALS.get(i);
            boolean done = (expected & 1 << i) != 0;
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/reserve/" + key);
            var goal = p.server.getAdvancements().get(id);
            var quest = file.getQuest(0x56D0715C110000BDL + i);
            check(awarded.contains(key) == (done && !reopen) && goal != null
                    && p.getAdvancements().getOrStartProgress(goal).isDone() == done && quest != null
                    && team.isCompleted(quest) == done && quest.getTasks().size() == 1, "Bad progress " + label + "/" + key);
            var task = quest.getTasks().iterator().next();
            check(task.getId() == 0x56D0715C220000BDL + i && team.isCompleted(task) == done
                    && team.getProgress(task) == (done ? 1 : 0), "Bad FTB task " + key);
        }
        var bag = p.getInventory();
        var parts = new java.util.ArrayList<String>();
        for (int i = 0; i < ids.length; ++i) {
            var stack = bag.getItem(i+1);
            var owner = stack.get(WeaponMastery.COMPONENT);
            var mastery = WeaponMastery.read(stack);
            var reserve = ReserveArts.read(stack);
            check(owner != null && owner.id().equals(ids[i]) && reserve.valid() && mastery.rank() == (i == 3 ? 1 : 2)
                    && mastery.kills() == mastery.points(), "Damaged original " + label + " slot " + (i+1));
            parts.add(mastery.art() + ":" + reserve.art() + ":" + reserve.uses() + ":" + mastery.kills());
        }
        String actual = String.join(",", parts);
        String left = ReserveArts.available(bag, 1) + "," + ReserveArts.available(bag, 2) + ","
                + ReserveArts.available(bag, 3) + "," + bag.countItem(Items.PINK_PETALS);
        check(actual.equals(record) && left.equals(resources), "Bad ledger " + label + " " + actual + " left=" + left);
        check(bag.getItem(6).getHoverName().getString().equals("Keep") && bag.getItem(6).getCount() == 1
                && bag.getItem(6).is(ReserveArts.material(3)) && bag.getItem(0).is(item("resonance_heart", 1).getItem()),
                "Modified named material or workshop key");
        System.out.println("RESERVE_STATE " + label + " personal=" + expected + " ftb=" + expected
                + " record=" + actual + " left=" + left + " cooldown=" + MasteryCombat.cooldownTicks(p)
                + " tick=" + p.level().getGameTime());
    }
}
