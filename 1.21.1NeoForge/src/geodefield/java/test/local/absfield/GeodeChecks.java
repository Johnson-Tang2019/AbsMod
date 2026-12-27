package test.local.absfield;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.item.Petalweaver;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.AdvancementTask;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

final class GeodeChecks {
    static final String READY = "absmod:aurora_geode_ready";
    static final String GEODE = "aurora_geode";
    static final List<String> MILESTONES = List.of("dawn", "ember", "star", "aurora");
    static final BlockPos HOME = new BlockPos(0, 145, 0);
    private static final long QUEST = 0x56D0715C11000071L;
    private static final long TASK = 0x56D0715C22000071L;

    private GeodeChecks() {}

    static void check(boolean condition, String problem) {
        if (!condition) throw new AssertionError(problem);
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(id)).orElseThrow();
    }

    static void setup(ServerPlayer player) {
        var level = player.serverLevel();
        for (var pos : BlockPos.betweenClosed(HOME.offset(-5, -1, -5), HOME.offset(5, -1, 5)))
            level.setBlockAndUpdate(pos, Blocks.CHERRY_PLANKS.defaultBlockState());
        home(player);
        var bag = player.getInventory();
        bag.clearContent();
        bag.setItem(0, new ItemStack(item(GEODE)));
        bag.setItem(1, new ItemStack(item(GEODE)));
        bag.setItem(2, new ItemStack(item("ember_silver_ingot"), 3));
        bag.setItem(3, new ItemStack(item("star_tide_crystal"), 3));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item("dawn_opal"), 3));
        player.inventoryMenu.broadcastFullState();
        verify(player, "initial", 0, 0);
    }

    static void home(ServerPlayer player) {
        player.teleportTo(player.server.overworld(), .5, HOME.getY(), .5, Set.of(), 0, 0);
    }

    static void arena(ServerPlayer player) {
        var level = player.server.getLevel(CherryArena.DIMENSION);
        check(level != null, "missing Cherry Arena");
        CherryArena.prepare(level);
        var pos = CherryArena.SPAWN;
        player.teleportTo(level, pos.getX() + .5, pos.getY(), pos.getZ() + .5, Set.of(), 180, 0);
    }

    static void swap(ServerPlayer player, int slot) {
        var current = player.getOffhandItem();
        var next = player.getInventory().getItem(slot);
        player.setItemInHand(InteractionHand.OFF_HAND, next);
        player.getInventory().setItem(slot, current);
        player.inventoryMenu.broadcastFullState();
    }

    static long deadline(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong(READY);
    }

    static boolean ready(ServerPlayer player) {
        return player.server.overworld().getGameTime() >= deadline(player);
    }

    static void control(ServerPlayer player) {
        // Negative controls call the ordinary server item path. Successful activations use client input.
        boolean old = player.isShiftKeyDown();
        player.setShiftKeyDown(true);
        try {
            player.getMainHandItem().use(player.level(), player, InteractionHand.MAIN_HAND);
        } finally {
            player.setShiftKeyDown(old);
        }
    }

    static void absent(ServerPlayer player) {
        check(!player.hasEffect(MobEffects.NIGHT_VISION) && !player.hasEffect(MobEffects.DIG_SPEED),
                "partial or denied effects retained");
    }

    static void applied(ServerPlayer player, Holder<MobEffect> first, Holder<MobEffect> second) {
        var a = player.getEffect(first);
        var b = player.getEffect(second);
        check(a != null && b != null && a.getAmplifier() == 0 && b.getAmplifier() == 0
                && a.getDuration() == b.getDuration() && a.getDuration() > 3500 && a.getDuration() <= 3600,
                "duration or level changed");
        check(Math.abs(deadline(player) - player.server.overworld().getGameTime() - a.getDuration() + 3500) <= 1,
                "wrong cooldown or duration");
        System.out.println("GEODE_EFFECT seconds=180 remaining=" + a.getDuration() + " deadline=" + deadline(player));
    }

    static void verify(ServerPlayer p, String label, int expected, int uses) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        int personal = 0, completed = 0, accessible = 0;
        for (int i = 0; i < MILESTONES.size(); ++i) {
            var target = Petalweaver.id("progression/survey/" + MILESTONES.get(i));
            var entry = p.server.getAdvancements().get(target);
            check(entry != null, "missing " + target);
            if (p.getAdvancements().getOrStartProgress(entry).isDone()) personal |= 1 << i;
            var quest = file.getQuest(QUEST + i);
            check(quest != null && quest.getTasks().size() == 1, "missing quest for " + target);
            var task = quest.getTasks().iterator().next();
            check(task instanceof AdvancementTask && task.getId() == TASK + i, "task ID " + target);
            var data = new CompoundTag();
            task.writeData(data, p.registryAccess());
            check(data.getString("advancement").equals(target.toString()), "wrong FTB binding " + target);
            if (team.isCompleted(quest)) completed |= 1 << i;
            if (team.areDependenciesComplete(quest) && team.canStartTasks(quest)) accessible |= 1 << i;
        }
        check(personal == expected && (completed & ~personal) == 0, "unexpected progression " + label);
        int dawn = p.getInventory().countItem(item("dawn_opal"));
        int ember = p.getInventory().countItem(item("ember_silver_ingot"));
        int star = p.getInventory().countItem(item("star_tide_crystal"));
        check(dawn == (uses == 0 ? 3 : uses == 4 ? 1 : 2) && ember == (uses >= 2 ? 2 : 3)
                && star == (uses >= 3 ? 2 : 3) && p.getInventory().countItem(item(GEODE)) == 2,
                "material count " + label + " " + dawn + "/" + ember + "/" + star);
        check(p.getStats().getValue(Stats.ITEM_USED.get(item(GEODE))) == uses, "use count " + label);
        if (uses == 0) check(deadline(p) == 0, "failed activation wrote a deadline");
        System.out.println("GEODE_CHECK " + label + " personal=" + personal + " quests=" + completed + " open="
                + accessible + " uses=" + uses + " stock=" + dawn + ember + star + " deadline=" + deadline(p));
    }
}
