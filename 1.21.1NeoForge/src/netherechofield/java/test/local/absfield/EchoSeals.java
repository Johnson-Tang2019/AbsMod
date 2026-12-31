package test.local.absfield;

import static test.local.absfield.EchoTrial.*;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Observe player NBT and quest completion without invoking an imprint, award or exchange method. */
final class EchoSeals {
    private static final String TABLE = "absmod:nether_echoes";
    private static final String[] STEPS = {"lion", "scorpion", "phoenix", "trio", "exchange", "repeat"};
    private static final Vec3 HOME = new Vec3(.5, 100, 2.5);

    private EchoSeals() {}

    static void mask(ServerPlayer player, int expected) {
        var table = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).get(TABLE);
        if (expected == 0 && !REPLAY) {
            check(table == null, "New player unexpectedly has an echo table " + table);
            return;
        }
        check(table instanceof CompoundTag data && data.getAllKeys().equals(Set.of("schema", "mask", "rounds"))
                && data.contains("schema", Tag.TAG_INT) && data.getInt("schema") == 1
                && data.contains("mask", Tag.TAG_INT) && data.getInt("mask") == expected
                && data.contains("rounds", Tag.TAG_INT) && data.getInt("rounds") == EXPECTED_WINS - 1,
                "Unexpected echo progress " + table + " wanted " + expected);
    }

    static void checkpoint(ServerPlayer player, int victories, String phase) {
        int seals = (1 << victories) - 1;
        mask(player, seals);
        var team = ServerQuestFile.INSTANCE.getTeamData(player).orElseThrow();
        int personal = 0, tasks = 0;
        for (int i = 0; i < STEPS.length; ++i) {
            var key = ResourceLocation.parse("absmod:progression/nether_echoes/" + STEPS[i]);
            var goal = player.server.getAdvancements().get(key);
            check(goal != null, "Missing advancement " + key);
            if (player.getAdvancements().getOrStartProgress(goal).isDone()) personal |= 1 << i;
            if (team.getCompletedTime(0x56D0715C110000D9L + i).isPresent()) tasks |= 1 << i;
        }
        check(player.isAlive() && player.getInventory().countItem(Items.ECHO_SHARD) == EXPECTED_WINS - 1
                && personal == (REPLAY ? 31 : seals == 7 ? 15 : seals) && tasks == personal,
                "Wrong step " + phase + " seals=" + seals + " personal=" + personal + " tasks=" + tasks);
        System.out.println("ECHO_STATE phase=" + phase + " wins=" + victories + " mask=" + seals
                + " rounds=" + (EXPECTED_WINS - 1) + " personal=" + personal + " tasks=" + tasks + " dimension="
                + player.level().dimension().location() + " owner=" + player.getUUID());
    }

    /** A safe daylight platform and raw supplies for the following independent confirmation test. */
    static void bringHome(ServerPlayer p) {
        var overworld = p.server.overworld();
        check(p.level().dimension() == Level.NETHER && p.getOffhandItem().isEmpty(), "Missing return");
        mask(p, 7);
        for (int x = -8; x <= 8; ++x) for (int z = -8; z <= 8; ++z) {
            var block = Math.abs(x) == 8 || Math.abs(z) == 8 ? Blocks.CHERRY_PLANKS : Blocks.GRASS_BLOCK;
            overworld.setBlock(new BlockPos(x, 99, z), block.defaultBlockState(), 2);
        }
        p.teleportTo(overworld, HOME.x, HOME.y + .125, HOME.z, Set.of(), 180, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        if (REPLAY) {
            EchoReplay.restore(p);
            return;
        }
        var pack = p.getInventory();
        for (int slot = 4; slot <= 8; ++slot) {
            if (pack.getItem(slot).isEmpty()) continue;
            check(pack.getItem(20 + slot).isEmpty(), "No spare slot for trophy");
            pack.setItem(20 + slot, pack.removeItemNoUpdate(slot));
        }
        pack.setItem(5, new ItemStack(item("field_guide")));
        pack.setItem(6, new ItemStack(item("rose_gold_ingot"), 2));
        pack.setItem(7, new ItemStack(Items.AMETHYST_SHARD, 8));
        p.inventoryMenu.broadcastFullState();
    }

    static void seal(ServerPlayer p) {
        check(p.level().dimension() == Level.OVERWORLD && p.position().distanceToSqr(HOME) < .1
                && p.onGround() && !p.isChangingDimension() && p.getOffhandItem().isEmpty() != REPLAY, "Unsettled player");
        checkpoint(p, 3, "home");
        if (REPLAY) {
            EchoReplay.seal(p);
            return;
        }
        var pack = p.getInventory();
        check(pack.selected == 0 && pack.getItem(4).isEmpty() && pack.getItem(8).isEmpty()
                && pack.getItem(5).is(item("field_guide")) && pack.getItem(5).getCount() == 1
                && pack.getItem(6).is(item("rose_gold_ingot")) && pack.getItem(6).getCount() == 2
                && pack.getItem(7).is(Items.AMETHYST_SHARD) && pack.getItem(7).getCount() == 8
                && pack.getItem(6).getComponentsPatch().isEmpty() && pack.getItem(7).getComponentsPatch().isEmpty(),
                "Handoff supplies changed");
        System.out.println("ECHO_SUPPLY guide=1 ingots=2 amethyst=8 shards=0 selected=0 offhand=empty");
    }
}
