package test.local.absfield;

import static test.local.absfield.OreCharmField.check;

import static test.local.absfield.CharmLode.item;

import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.Geology;
import com.abyssredemption.absmod.survey.GeologyNotes.Entry;
import com.abyssredemption.absmod.survey.GeologyNotes.Ore;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;

/** Observe personal and team progress separately, including after a completely new client connection. */
final class CharmProof {
    private static final List<String> KEYS = List.of("bind", "trace", "gather", "silk", "duet", "bloom");
    private final Set<String> awarded = new HashSet<>();
    private final boolean reopen;
    private ServerPlayer owner;
    private boolean repeat;

    CharmProof(boolean reopen) {
        this.reopen = reopen;
        NeoForge.EVENT_BUS.addListener(this::progress);
    }

    void attach(ServerPlayer player) {
        owner = player;
        var blade = player.getInventory().getItem(4).get(WeaponMastery.COMPONENT);
        check(blade != null && blade.id().toString().equals("caf811e2-a19e-4144-beb2-26a589dd18bd"), "Wrong legacy blade");
        for (String key : List.of("survey/opal", "survey/signal", "survey/mark", "trek/opal", "field_temper/sample",
                "field_temper/defeat", "field_temper/complete", "field_temper/overworld")) {
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + key);
            var goal = player.server.getAdvancements().get(id);
            check(goal != null && player.getAdvancements().getOrStartProgress(goal).isDone(), "Lost legacy credit " + key);
        }
        System.out.println("ORE_CHARMS_OWNER " + player.getUUID() + " blade=" + blade.id() + " team="
                + ServerQuestFile.INSTANCE.getTeamData(player).orElseThrow().getTeamId());
    }

    private void progress(AdvancementProgressEvent event) {
        if (event.getEntity() != owner || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        var id = event.getAdvancement().id();
        var prefix = "progression/ore_charms/";
        if (!id.getNamespace().equals("absmod") || !id.getPath().startsWith(prefix)) return;
        var key = id.getPath().substring(prefix.length());
        if (!awarded.add(key)) repeat = true;
        System.out.println("ORE_CHARMS_GRANT " + key);
    }

    void state(ServerPlayer p, String label, int expected) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        check(p == owner && !repeat && awarded.size() == (reopen ? 0 : Integer.bitCount(expected)),
                "Repeated grant or missing progress " + label + " " + awarded);
        for (int i = 0; i < KEYS.size(); ++i) {
            var key = KEYS.get(i);
            boolean done = (expected & 1 << i) != 0;
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/ore_charms/" + key);
            var goal = p.server.getAdvancements().get(id);
            var quest = file.getQuest(0x56D0715C110000C3L + i);
            check(awarded.contains(key) == (done && !reopen) && goal != null
                    && p.getAdvancements().getOrStartProgress(goal).isDone() == done && quest != null
                    && team.isCompleted(quest) == done && quest.getTasks().size() == 1, "Bad progress " + label + "/" + key);
            var task = quest.getTasks().iterator().next();
            check(task.getId() == 0x56D0715C220000C3L + i && team.isCompleted(task) == done
                    && team.getProgress(task) == (done ? 1 : 0), "Bad FTB task " + key);
        }
        var bag = p.getInventory();
        var blade = bag.getItem(4);
        var credit = WeaponMastery.read(blade);
        var data = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        long waypoint = data.getCompound("absmod:waypoints").getCompound("stops").getLong("minecraft:overworld");
        check(blade.is(item("meow_blade")) && blade.getDamageValue() == 3 && credit.kills() == 1
                && credit.points() == 1 && credit.rank() == 1 && bag.getItem(1).is(Items.IRON_PICKAXE)
                && bag.getItem(1).getDamageValue() == 1 && bag.getItem(0).is(item("rose_wayfinder"))
                && bag.getItem(2).is(item("vein_lens")) && bag.getItem(3).is(item("field_guide"))
                && bag.countItem(item("cherry_blossom_lantern")) == 1 && bag.getItem(5).is(item("dawn_opal"))
                && waypoint == new BlockPos(141, 51, 131).asLong(), "Changed legacy inventory or camp " + label);
        if (label.equals("old")) check(!data.contains("absmod:geology"), "Unexpected notebook");
        System.out.println("ORE_CHARMS_STATE " + label + " personal=" + expected + " ftb=" + expected
                + " now=" + p.level().getGameTime());
    }

    void done(ServerPlayer p, String label) {
        state(p, label, 63);
        var expected = new EnumMap<Ore, Entry>(Ore.class);
        var notes = Geology.snapshot(p).notes();
        if (OreCharmField.REALMS) {
            expected.put(Ore.SILVER, new Entry(2, 22, 40, 22, "minecraft:crimson_forest", 0, 1, 1, 0));
            expected.put(Ore.TIDE, new Entry(2, 32, 44, 44, "minecraft:end_midlands", 1, 1, 0, 0));
            check(notes != null && notes.entries().equals(expected) && notes.worlds() == 2 && notes.span() == 0,
                    "Unexpected cross-realm geology " + notes);
            System.out.println("ORE_CHARMS_NOTE blocks=4 fortune=1 silk=2 plain=1 span=0");
            return;
        }
        expected.put(Ore.STONE, new Entry(10, 8, 42, 28, "minecraft:cherry_grove", 1, 0, 9, 0));
        expected.put(Ore.DEEP, new Entry(1, -7, -7, -7, "minecraft:cherry_grove", 0, 1, 0, 0));
        check(notes != null && notes.entries().equals(expected) && notes.span() == 49, "Changed geology " + notes);
        System.out.println("ORE_CHARMS_NOTE blocks=11 fortune=9 silk=1 plain=1 span=49");
    }
}
