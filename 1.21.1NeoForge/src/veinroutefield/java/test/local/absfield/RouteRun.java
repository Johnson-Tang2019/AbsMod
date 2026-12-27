package test.local.absfield;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;

import static test.local.absfield.RouteWorkshop.*;

/** One player, no quest grants. Only the terrain, raw inputs, samples and long-distance moves are assisted. */
final class RouteRun {
    static final List<String> MARKS = List.of("signal", "opal", "mark", "silver", "smelt", "hone", "tide", "return",
            "dawn", "ember", "star", "aurora");
    static final long QUEST = 0x56D0715C11000069L;
    static final long TASK = 0x56D0715C22000069L;
    private static final BlockPos AWAY = new BlockPos(8, 178, 8);
    private static final BlockPos SAMPLE = HOME.east(2);

    static void progress(ServerPlayer player, int expected) {
        for (int i = 0; i < MARKS.size(); i++) {
            var id = key("progression/survey/" + MARKS.get(i));
            var holder = player.server.getAdvancements().get(id);
            check(holder != null, "missing personal mark " + id);
            boolean done = player.getAdvancements().getOrStartProgress(holder).isDone();
            check(done == (i < expected), "personal mark " + id + " done=" + done + " expected count " + expected);
        }
        System.out.println("ROUTE_PERSONAL done=" + expected + " level=" + player.level().dimension().location());
    }

    static boolean team(ServerPlayer p, boolean expected) {
        var file = ServerQuestFile.INSTANCE;
        var record = file.getTeamData(p).orElseThrow();
        for (int i = 0; i < MARKS.size(); i++) {
            var quest = file.getQuest(QUEST + i);
            check(quest != null && quest.getTasks().size() == 1 && quest.isOptional()
                    && quest.getRewards().isEmpty() && quest.streamDependencies().findAny().isEmpty(), "bad FTB quest " + i);
            var task = quest.getTasks().iterator().next();
            check(task.getCodeString().equals("%016X".formatted(TASK + i)), "bad task " + i);
            if (record.isCompleted(quest) != expected || record.isCompleted(task) != expected) {
                check(expected, "nonempty starting FTB record");
                System.out.println("ROUTE_FTB_PENDING " + quest.getCodeString());
                return false;
            }
        }
        return true;
    }

    static void travel(ServerPlayer p, ResourceKey<Level> where) {
        var level = p.server.getLevel(where);
        var pos = where == Level.OVERWORLD ? HOME : AWAY;
        if (where != Level.OVERWORLD) for (var block : BlockPos.betweenClosed(pos.offset(-4,-1,-4), pos.offset(4,-1,4)))
            level.setBlockAndUpdate(block, Blocks.CHERRY_PLANKS.defaultBlockState());
        p.teleportTo(level, pos.getX() + .5, pos.getY(), pos.getZ() + .5, Set.of(), 0, -23);
        System.out.println("ROUTE_MOVE assisted=" + where.location());
    }

    private static void specimen(ServerPlayer p, BlockPos pos, String id) {
        var state = BuiltInRegistries.BLOCK.getOptional(key(id)).orElseThrow().defaultBlockState();
        var flag = state.getBlock().getStateDefinition().getProperty("natural");
        check(flag instanceof BooleanProperty origin && state.getValue(origin), "missing natural state " + id);
        check(p.level().setBlockAndUpdate(pos, state), "failed to place test specimen " + id);
    }

    static void setup(ServerPlayer p) {
        var level = p.serverLevel();
        progress(p, 0);
        team(p, false);
        tags();
        seed(p);
        level.setDayTime(2500);
        for (var block : BlockPos.betweenClosed(HOME.offset(-5,-1,-5), CAMP.offset(4,-1,4)))
            level.setBlockAndUpdate(block, Blocks.CHERRY_PLANKS.defaultBlockState());
        level.setBlockAndUpdate(TABLE, Blocks.CRAFTING_TABLE.defaultBlockState());
        travel(p, Level.OVERWORLD);
        specimen(p, SAMPLE, "dawn_opal_ore");
    }

    static void use(ServerPlayer p, String id, boolean sneak) {
        check(p.containerMenu == p.inventoryMenu && !p.isUsingItem(), "busy before " + id);
        hold(p, id);
        check(!p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem()), "cooldown " + id);
        p.setShiftKeyDown(sneak);
        try {
            check(p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND).consumesAction(),
                    "rejected " + id);
        } finally {
            p.setShiftKeyDown(false);
            if (p.isUsingItem()) p.stopUsingItem();
        }
        System.out.println("ROUTE_USE " + id + " sneak=" + sneak);
    }

    private static void mine(ServerPlayer p, BlockPos pos, String output) {
        hold(p, PICK);
        var expected = balance(p);
        var level = p.serverLevel();
        check(p.gameMode.destroyBlock(pos) && level.getBlockState(pos).isAir(), "failed to mine " + pos);
        for (var drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.0))) {
            if (!drop.getItem().is(item(output).getItem())) continue;
            drop.setNoPickUpDelay();
            drop.playerTouch(p);
        }
        adjust(expected, output, 1);
        verify(p, expected);
        System.out.println("ROUTE_MINE assisted=true output=" + output);
    }

    static void opal(ServerPlayer p) {
        mine(p, SAMPLE, OPAL);
        progress(p, 2);
        craft(p, FINDER);
    }

    static void silver(ServerPlayer p) {
        for (var pos : List.of(AWAY.east(2), AWAY.west(2))) {
            specimen(p, pos, "ember_silver_ore");
            mine(p, pos, RAW);
            progress(p, 4);
        }
    }

    static void tide(ServerPlayer p) {
        specimen(p, AWAY.east(2), "star_tide_ore");
        mine(p, AWAY.east(2), STAR);
        progress(p, 7);
    }

    private static void off(ServerPlayer p, String name) {
        check(p.getOffhandItem().isEmpty(), "occupied off hand");
        p.setItemInHand(InteractionHand.OFF_HAND, take(p, name, 1));
    }

    private static void putAway(ServerPlayer p) {
        var stack = p.getOffhandItem();
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        if (!stack.isEmpty()) give(p, stack);
    }

    static void hone(ServerPlayer p) {
        craft(p, FILE);
        hold(p, FILE);
        off(p, PICK);
        var pick = p.getOffhandItem();
        check(pick.getDamageValue() == 3, "mining wear " + pick.getDamageValue());
        var expected = balance(p);
        use(p, FILE, false);
        verify(p, expected);
        use(p, FILE, true);
        adjust(expected, SILVER, -1);
        verify(p, expected);
        check(p.getOffhandItem() == pick && !pick.isDamaged(), "pick not repaired in place");
        putAway(p);
        progress(p, 6);
    }

    static void pack(ServerPlayer p) {
        craft(p, SHUTTLE);
        craft(p, GEODE);
        progress(p, 7);
        hold(p, SHUTTLE);
        check(count(p, PEARL) == 1 && count(p, OPAL) == 2 && count(p, SILVER) == 1 && count(p, STAR) == 1,
                "wrong supplies after crafting " + balance(p));
        p.connection.teleport(CAMP.getX() + .5, CAMP.getY(), CAMP.getZ() + .5, 0, -23);
    }

    static void returned(ServerPlayer p) {
        check(p.blockPosition().equals(HOME) && count(p, PEARL) == 0 && !p.isUsingItem(), "recall failed");
        progress(p, 8);
        System.out.println("ROUTE_SHUTTLE returned=1 pearls=1");
    }

    static void tune(ServerPlayer p, int index) {
        String material = List.of(OPAL, SILVER, STAR).get(index);
        var expected = balance(p);
        hold(p, GEODE);
        off(p, material);
        use(p, GEODE, true);
        adjust(expected, material, -1);
        check(p.getOffhandItem().isEmpty(), "fuel not consumed " + material);
        verify(p, expected);
        progress(p, index == 2 ? 12 : 9 + index);
        if (index == 2) {
            off(p, OPAL);
            use(p, GEODE, true);
            verify(p, expected);
            putAway(p);
            progress(p, 12);
            System.out.println("ROUTE_REPEAT fuel=unchanged");
        }
    }

    static void board(ServerPlayer p) {
        off(p, "minecraft:paper");
        use(p, "field_guide", false);
    }

    static void guide(ServerPlayer p) {
        putAway(p);
        use(p, "field_guide", false);
    }

    static void checkpoint(ServerPlayer p, Path path, boolean reopen) {
        progress(p, 12);
        check(team(p, true), "incomplete FTB after reading pages");
        check(p.containerMenu == p.inventoryMenu && p.getOffhandItem().isEmpty(), "menu or paper left out");
        var bag = balance(p);
        for (var name : List.of(PICK, "field_guide", "minecraft:paper", LENS, FINDER, FILE, SHUTTLE, GEODE, OPAL))
            check(count(p, name) == 1, "wrong final count " + name);
        check(bag.size() == 9 && p.getInventory().getItem(slot(p, PICK, 1)).getDamageValue() == 1,
                "unexpected final material or wear " + bag);
        var snapshot = new JsonObject();
        snapshot.addProperty("player", p.getStringUUID());
        snapshot.addProperty("level", p.experienceLevel);
        snapshot.addProperty("xp", p.totalExperience);
        snapshot.addProperty("pickWear", 1);
        snapshot.add("inventory", new com.google.gson.Gson().toJsonTree(bag));
        try {
            if (!reopen) Files.writeString(path, snapshot.toString());
            else check(snapshot.equals(JsonParser.parseString(Files.readString(path))), "reopen inventory or xp changed " + snapshot);
        } catch (IOException problem) {
            throw new UncheckedIOException(problem);
        }
        p.server.saveEverything(true, true, true);
        System.out.println("ROUTE_BALANCE " + snapshot);
    }
}
