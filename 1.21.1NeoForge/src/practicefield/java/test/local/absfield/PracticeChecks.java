package test.local.absfield;

import com.abyssredemption.absmod.combat.BladePractice;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeAffection;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.AdvancementTask;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** The only mutations here are the test world's initial setup and placing/removing its obstruction. */
final class PracticeChecks {
    static final BlockPos TARGET = new BlockPos(0, 100, 0);
    static final List<String> LESSONS = List.of("draw", "chain", "step");
    private static final long QUEST = 0x56D0715C11000075L, TASK = 0x56D0715C22000075L;
    private ItemStack blade, replacement;
    private Husk obstruction;
    private volatile int damageEvents;

    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    void damage() { ++damageEvents; }

    void setup(ServerPlayer p, boolean reopening) {
        var level = p.serverLevel();
        var bag = p.getInventory();
        if (!reopening) {
            for (var pos : BlockPos.betweenClosed(TARGET.offset(-8, -1, -8), TARGET.offset(8, -1, 8)))
                level.setBlockAndUpdate(pos, Blocks.CHERRY_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(TARGET, Blocks.TARGET.defaultBlockState());
            // Let gravity produce an actual server-side landing before checking the student's stance.
            p.teleportTo(level, .5, 100.125, 2.5, Set.of(), 180, 0);
            bag.clearContent();
            var weapon = BuiltInRegistries.ITEM.getOptional(Petalweaver.id("meow_blade")).orElseThrow().getDefaultInstance();
            var store = BladeSoulStore.forInitialization(p.server);
            BladeSoulService.initialize(store, weapon, p.getUUID());
            BladeSoulService.setTestAffection(store, weapon, 17);
            check(WeaponMastery.imprint(weapon, 1, 1), "mastery setup");
            weapon.setDamageValue(3);
            var sword = Items.DIAMOND_SWORD.getDefaultInstance();
            sword.setDamageValue(7);
            bag.setItem(0, weapon);
            bag.setItem(1, sword);
            p.inventoryMenu.broadcastFullState();
        }
        blade = bag.getItem(0).copy();
        replacement = bag.getItem(1).copy();
        check(bag.selected == 0 && p.getOffhandItem().isEmpty() && BladePractice.snapshot(p) == null,
                "unexpected slot, offhand or hanging session");
        verify(p, reopening ? "reopen" : "start", reopening ? 1 : 0);
        if (reopening && !p.onGround()) {
            System.out.println("PRACTICE_GROUND restored=false");
            p.teleportTo(level, p.getX(), 100.125, p.getZ(), Set.of(), p.getYRot(), p.getXRot());
        }
    }

    void obstruct(ServerPlayer p) {
        var level = p.serverLevel();
        obstruction = EntityType.HUSK.create(level);
        obstruction.moveTo(.5, 100, 1.47, 0, 0);
        obstruction.setNoAi(true);
        obstruction.setSilent(true);
        obstruction.setPersistenceRequired();
        check(level.addFreshEntity(obstruction), "obstruction did not spawn");
    }

    void remove(ServerPlayer p) {
        check(obstruction.isAlive() && obstruction.getHealth() == obstruction.getMaxHealth(), "husk injured");
        obstruction.discard();
        System.out.println("PRACTICE_SAFE entity=husk damage=" + damageEvents);
    }

    record State(String lesson, int cuts, boolean settling) {
        boolean idle() { return lesson.equals("idle"); }
    }

    static State state(ServerPlayer p) {
        var value = BladePractice.snapshot(p);
        if (value == null) return new State("idle", 0, false);
        check(TARGET.equals(value.anchor()), "wrong target");
        return new State(value.lesson(), value.cuts(), value.settling());
    }

    void verify(ServerPlayer p, String label, int expected) {
        var level = p.serverLevel();
        check(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && level.getBlockState(TARGET).is(Blocks.TARGET)
                && level.getBlockState(TARGET.below()).is(Blocks.CHERRY_PLANKS), "arena changed");
        var one = p.getInventory().getItem(0);
        var two = p.getInventory().getItem(1);
        check(ItemStack.matches(blade, one) && ItemStack.matches(replacement, two) && two.is(Items.DIAMOND_SWORD)
                && one.getDamageValue() == 3 && two.getDamageValue() == 7, "stack changed " + label);
        var soul = BladeSoulService.requireRecord(BladeSoulStore.find(p.server).orElseThrow(), one);
        var day = BladeAffection.dailyStatus(p, soul).orElseThrow();
        var progress = WeaponMastery.read(one);
        check(soul.ownerId().orElseThrow().equals(p.getUUID()) && soul.affection().orElseThrow() == 17
                && day.hits() == 0 && day.combat() == 0 && day.targets().isEmpty(), "affection credited");
        check(progress.points() == 0 && progress.kills() == 0 && progress.rank() == 1 && progress.art() == 1,
                "mastery changed");
        check(damageEvents == 0 && p.getStats().getValue(Stats.CUSTOM.get(Stats.DAMAGE_DEALT)) == 0
                && p.getStats().getValue(Stats.CUSTOM.get(Stats.MOB_KILLS)) == 0, "damage or kill credited");
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        int personal = 0, quests = 0;
        for (int i = 0; i < LESSONS.size(); ++i) {
            var id = Petalweaver.id("progression/practice/" + LESSONS.get(i));
            var definition = p.server.getAdvancements().get(id);
            check(definition != null, "missing " + id);
            if (p.getAdvancements().getOrStartProgress(definition).isDone()) personal |= 1 << i;
            var quest = file.getQuest(QUEST + i);
            check(quest != null && quest.getTasks().size() == 1, "missing quest for " + id);
            var task = quest.getTasks().iterator().next();
            check(task instanceof AdvancementTask && task.getId() == TASK + i, "task " + id);
            var data = new CompoundTag();
            task.writeData(data, p.registryAccess());
            check(data.getString("advancement").equals(id.toString()), "wrong binding " + id);
            if (team.isCompleted(quest)) quests |= 1 << i;
        }
        check(personal == expected && (quests & ~personal) == 0, "progress " + personal + "/" + quests + " " + label);
        System.out.println("PRACTICE_CHECK " + label + " personal=" + personal + " quests=" + quests
                + " soul=" + soul.soulId() + " weapon=" + one.get(WeaponMastery.COMPONENT).id()
                + " affection=17 hits=0 points=0 damage=0 wear=3/7");
    }
}
