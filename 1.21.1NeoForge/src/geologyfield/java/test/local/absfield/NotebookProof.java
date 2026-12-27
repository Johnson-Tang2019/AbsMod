package test.local.absfield;

import static test.local.absfield.GeologyField.check;

import static test.local.absfield.GeologyLane.item;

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
final class NotebookProof {
    private static final List<String> KEYS = List.of("first", "echo", "layers", "span", "methods", "worlds");
    private final Set<String> awarded = new HashSet<>();
    private final boolean reopen;
    private ServerPlayer owner;
    private boolean repeat;

    NotebookProof(boolean reopen) {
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
        System.out.println("GEOLOGY_OWNER " + player.getUUID() + " blade=" + blade.id() + " team="
                + ServerQuestFile.INSTANCE.getTeamData(player).orElseThrow().getTeamId());
    }

    private void progress(AdvancementProgressEvent event) {
        if (event.getEntity() != owner || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        var id = event.getAdvancement().id();
        var prefix = "progression/geology/";
        if (!id.getNamespace().equals("absmod") || !id.getPath().startsWith(prefix)) return;
        var key = id.getPath().substring(prefix.length());
        if (!awarded.add(key)) repeat = true;
        System.out.println("GEOLOGY_GRANT " + key);
    }

    void state(ServerPlayer p, String label, int blocks, boolean active) {
        int expected = switch (blocks) {
            case 0 -> 0;
            case 1 -> 1;
            case 2, 3 -> 3;
            case 4 -> 7;
            case 5, 6 -> 31;
            case 7 -> 63;
            default -> throw new IllegalArgumentException("Bad sample count");
        };
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        check(p == owner && !repeat && awarded.size() == (reopen ? 0 : Integer.bitCount(expected)),
                "Repeated grant or missing progress " + label + " " + awarded);
        for (int i = 0; i < KEYS.size(); ++i) {
            var key = KEYS.get(i);
            boolean done = (expected & 1 << i) != 0;
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/geology/" + key);
            var goal = p.server.getAdvancements().get(id);
            var quest = file.getQuest(0x56D0715C110000B7L + i);
            check(awarded.contains(key) == (done && !reopen) && goal != null
                    && p.getAdvancements().getOrStartProgress(goal).isDone() == done && quest != null
                    && team.isCompleted(quest) == done && quest.getTasks().size() == 1, "Bad progress " + label + "/" + key);
            var task = quest.getTasks().iterator().next();
            check(task.getId() == 0x56D0715C220000B7L + i && team.isCompleted(task) == done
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
        var saved = Geology.snapshot(p);
        check(saved.available() && saved.notes() != null && (saved.echoTicks() > 0) == active
                && saved.echoTicks() <= 1200 && data.contains("absmod:geology") == (blocks > 0),
                "Wrong persistence or echo " + label + " " + saved);
        var entries = new EnumMap<Ore, Entry>(Ore.class);
        if (blocks >= 1) {
            int count = Math.min(blocks, 3);
            entries.put(Ore.STONE, new Entry(count, count > 1 ? 9 : 10, 10, count > 1 ? 9 : 10,
                    "minecraft:cherry_grove", count - 1, 1, 0, count > 1 ? 1 : 0));
        }
        if (blocks == 4) entries.put(Ore.DEEP, new Entry(1, -13, -13, -13, "minecraft:cherry_grove", 1, 0, 0, 0));
        if (blocks >= 5) entries.put(Ore.DEEP, new Entry(2, -14, -13, -14, "minecraft:sunflower_plains", 1, 0, 1, 0));
        if (blocks >= 6) entries.put(Ore.SILVER, new Entry(1, 28, 28, 28, "minecraft:crimson_forest", 1, 0, 0, 0));
        if (blocks >= 7) entries.put(Ore.TIDE, new Entry(1, 28, 28, 28, "minecraft:end_midlands", 1, 0, 0, 0));
        int span = blocks >= 5 ? 24 : blocks == 4 ? 23 : blocks >= 2 ? 1 : 0;
        check(saved.notes().entries().equals(entries) && saved.notes().marks() == expected && saved.notes().span() == span,
                "Incorrect recorded ore " + label + " " + saved);
        System.out.println("GEOLOGY_STATE " + label + " personal=" + expected + " ftb=" + expected
                + " blocks=" + blocks + " span=" + span + " echo=" + saved.echoTicks() + " now=" + p.level().getGameTime());
    }
}
