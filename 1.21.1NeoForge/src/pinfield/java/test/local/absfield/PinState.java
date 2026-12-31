package test.local.absfield;

import static test.local.absfield.PinField.check;

import com.abyssredemption.absmod.commission.CommissionMenu;
import com.abyssredemption.absmod.commission.JourneyLog;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Read the player's real state and the real FTB team. This fixture never issues advancements. */
final class PinState {
    static final int NONE = -1, SIGNAL = 24, OPAL = 25, DRAW = 36;
    private static final String KEY = "absmod:journey_pin";
    private static final BlockPos HOME = new BlockPos(0, 174, 0);
    private static final BlockPos ORE = HOME.offset(4, 0, 5);

    private PinState() {}

    static JourneyLog.Entry entry(int index) {
        return JourneyLog.PAGES.get(index / 6).get(index % 6);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("absmod", path);
    }

    static String pin(int index) {
        return index == NONE ? "-" : entry(index).advancement().toString();
    }

    private static ItemStack kit(int slot) {
        return switch (slot) {
            case 0 -> BuiltInRegistries.ITEM.getOptional(id("field_guide")).orElseThrow().getDefaultInstance();
            case 1 -> BuiltInRegistries.ITEM.getOptional(id("vein_lens")).orElseThrow().getDefaultInstance();
            case 2 -> new ItemStack(BuiltInRegistries.ITEM.getOptional(id("dew_cherries")).orElseThrow(), 3);
            case 3 -> new ItemStack(Items.BREAD, 2);
            case 40 -> new ItemStack(Items.PAPER, 2);
            default -> ItemStack.EMPTY;
        };
    }

    private static void platform(ServerLevel level) {
        for (var pos : BlockPos.betweenClosed(HOME.offset(-6, -1, -5), HOME.offset(6, -1, 6))) {
            check(level.isEmptyBlock(pos), "Expected an empty isolated platform site");
            level.setBlockAndUpdate(pos.immutable(), Blocks.CHERRY_PLANKS.defaultBlockState());
        }
        check(level.isEmptyBlock(HOME) && level.isEmptyBlock(HOME.above()), "Obstructed test platform");
    }

    static void setup(ServerPlayer player) {
        check(player.getInventory().isEmpty() && player.serverLevel() == player.server.overworld(), "Expected a fresh save");
        var level = player.serverLevel();
        platform(level);
        platform(player.server.getLevel(Level.NETHER));
        var sample = BuiltInRegistries.BLOCK.getOptional(id("dawn_opal_ore")).orElseThrow().defaultBlockState();
        var flag = sample.getBlock().getStateDefinition().getProperty("natural");
        check(flag != null && Boolean.TRUE.equals(sample.getValues().get(flag)) && level.isEmptyBlock(ORE)
                && level.setBlockAndUpdate(ORE, sample), "Expected a controlled natural-state sample");
        for (int slot : new int[]{0, 1, 2, 3, 40}) player.getInventory().setItem(slot, kit(slot));
        player.inventoryMenu.broadcastFullState();
        travel(player, level);
        System.out.println("PIN_SETUP controlled=true ore=4,174,5 guide=1 lens=1 paper=2 cherries=3 bread=2");
    }

    static void travel(ServerPlayer player, ServerLevel level) {
        check(player.containerMenu == player.inventoryMenu && level.isEmptyBlock(HOME)
                && level.getBlockState(HOME.below()).is(Blocks.CHERRY_PLANKS), "Unsafe transfer");
        player.teleportTo(level, .5, HOME.getY() + .125, .5, 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }

    private static void task(ServerPlayer player, int suffix, boolean expected) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(player).orElseThrow();
        var quest = file.getQuest(0x56D0715C11000000L + suffix);
        check(quest != null && quest.getTasks().size() == 1, "Missing FTB quest " + suffix);
        var task = quest.getTasks().iterator().next();
        check(task.getCodeString().equals("%016X".formatted(0x56D0715C22000000L + suffix))
                && team.isCompleted(quest) == expected && team.isCompleted(task) == expected, "FTB mismatch " + suffix);
    }

    static void verify(ServerPlayer player, String name, int expected, boolean opened, boolean finished, boolean menu) {
        check(player.isAlive() && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && player.blockPosition().equals(HOME) && !player.isPassenger(), "Wrong test player or location");
        check(player.getInventory().getContainerSize() == 41 && player.totalExperience == 0, "Unexpected inventory or XP");
        for (int i = 0; i < 41; ++i)
            check(ItemStack.matches(player.getInventory().getItem(i), kit(i)), "Inventory changed at slot " + i);
        var data = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (expected == NONE) check(!data.contains(KEY), "Did not remove saved pin");
        else check(data.contains(KEY, Tag.TAG_STRING) && data.getString(KEY).equals(pin(expected)),
                "Wrong saved pin " + data.get(KEY));
        var board = data.getCompound("absmod_commissions");
        check(opened ? board.getAllKeys().equals(Set.of("Started")) && board.getBoolean("Started") : board.isEmpty(),
                "Tracking changed commission state " + board);
        check(menu ? player.containerMenu instanceof CommissionMenu : player.containerMenu == player.inventoryMenu,
                "Wrong server menu");
        for (int i = 0; i < JourneyLog.PAGES.size() * 6; ++i) {
            var goal = player.server.getAdvancements().get(entry(i).advancement());
            check(goal != null, "Missing personal stamp " + entry(i));
            boolean done = player.getAdvancements().getOrStartProgress(goal).isDone();
            check(done == (i == 0 && opened || i == SIGNAL && finished), "Unexpected personal stamp " + entry(i));
            if (menu) check(((CommissionMenu) player.containerMenu).pinned(i / 6, i % 6) == (i == expected),
                    "Wrong server menu pin at " + i);
        }
        task(player, 0x58, opened);
        task(player, 0x59, false);
        task(player, 0x69, finished);
        task(player, 0x6A, false);
        task(player, 0x75, false);
        for (int suffix = 0xC9; suffix <= 0xCE; ++suffix) task(player, suffix, false);
        for (int suffix = 0xDF; suffix <= 0xE4; ++suffix) task(player, suffix, false);
        var source = player.server.overworld().getBlockState(ORE);
        check(source.is(BuiltInRegistries.BLOCK.getOptional(id("dawn_opal_ore")).orElseThrow()), "Unexpected harvest");
        System.out.println("PIN_STATE " + name + " owner=" + player.getUUID() + " dimension="
                + player.level().dimension().location().getPath() + " key=" + pin(expected) + " menu=" + menu
                + " board=" + opened + " signal=" + finished + " ftb=" + finished + " paid=0");
    }
}
