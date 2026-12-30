package test.local.absfield;

import static test.local.absfield.OrchardSite.*;
import static test.local.absfield.OrchardPlan.Action.*;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** The fixture places only leaves and a safe floor. All branches, stages, fruit and tool wear come from play. */
final class OrchardObserver {
    private ServerPlayer owner;
    private OrchardPlan.Step step;
    private int clicks, drops;
    private boolean unexpected;
    private ItemStack brush, spare;
    private Reading before;
    private int natural = -1;

    record Reading(String garden, int flowers, int meal, int wear, int fruit, int loose, int personal,
                   int quests, boolean ordinary, int slot, long tick) {
        int stage(int index) { return garden.charAt(index) == 'x' ? -1 : garden.charAt(index) - '0'; }
        int total() { return fruit + loose; }

        String fields() {
            return "tick=" + tick + " garden=" + garden + " flowers=" + flowers + " meal=" + meal
                    + " wear=" + wear + " fruit=" + fruit + " loose=" + loose + " personal=" + personal
                    + " quests=" + quests + " ordinary=" + ordinary + " slot=" + slot;
        }
    }

    void register(IEventBus bus) {
        bus.addListener(EventPriority.HIGHEST, true, PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getEntity() != owner) return;
            ++clicks;
            unexpected |= step == null || !step.action().use()
                    || event.getHand() != InteractionHand.MAIN_HAND || owner.isShiftKeyDown()
                    || !event.getPos().equals(step.action() == PLANT ? FRUIT[step.branch()].above() : FRUIT[step.branch()])
                    || step.action() == PLANT && event.getFace() != Direction.DOWN;
            System.out.println("POLLEN_CLICK name=" + (step == null ? "-" : step.name())
                    + " tick=" + owner.level().getGameTime() + " pos=" + event.getPos().asLong()
                    + " face=" + event.getFace() + " slot=" + owner.getInventory().selected);
        });
        bus.addListener((EntityJoinLevelEvent event) -> {
            if (owner == null || event.getLevel() != owner.level() || !(event.getEntity() instanceof ItemEntity entity)
                    || !entity.getItem().is(item("dew_cherries"))) return;
            int amount = entity.getItem().getCount();
            drops += amount;
            unexpected |= step == null || entity.distanceToSqr(Vec3.atCenterOf(FRUIT[step.branch()])) > 3;
            System.out.println("POLLEN_DROP name=" + (step == null ? "-" : step.name())
                    + " tick=" + owner.level().getGameTime() + " amount=" + amount + " uuid=" + entity.getUUID());
        });
    }

    private static void speed(ServerPlayer player, int value) {
        player.serverLevel().getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(value, player.server);
    }

    void setup(ServerPlayer player) {
        owner = player;
        var level = player.serverLevel();
        var pack = player.getInventory();
        if (!MODE.copy()) {
            check(level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING) == 0, "Uncontrolled initial growth");
            level.setDayTime(6000);
            for (int x = 0; x < 16; ++x) for (int z = 0; z < 16; ++z) {
                var block = x < 1 || z < 1 || x > 14 || z > 14 ? Blocks.CHERRY_PLANKS : Blocks.GRASS_BLOCK;
                level.setBlockAndUpdate(new BlockPos(x, 99, z), block.defaultBlockState());
            }
            for (int x = 4; x <= 12; ++x) {
                level.setBlockAndUpdate(new BlockPos(x, 102, 8), Blocks.CHERRY_LEAVES.defaultBlockState()
                        .setValue(LeavesBlock.PERSISTENT, true));
                level.setBlockAndUpdate(new BlockPos(x, 103, 8), Blocks.CHERRY_LOG.defaultBlockState());
                if (x == 4 || x == 12) for (int y = 100; y <= 102; ++y)
                    level.setBlockAndUpdate(new BlockPos(x, y, 8), Blocks.CHERRY_LOG.defaultBlockState());
            }
            level.setBlockAndUpdate(new BlockPos(8, 102, 8), Blocks.SEA_LANTERN.defaultBlockState());
            pack.clearContent();
            pack.selected = EMPTY;
            pack.setItem(FLOWER, new ItemStack(item("fragrant_cherry_blossom"), 8));
            pack.setItem(BRUSH, new ItemStack(Items.BRUSH));
            pack.setItem(MEAL, new ItemStack(Items.BONE_MEAL, 32));
            pack.setItem(SPARE, new ItemStack(Items.BRUSH));
            pack.setItem(STICK, new ItemStack(Items.STICK));
            player.teleportTo(level, HOME.x, HOME.y, HOME.z, Set.of(), 180, 0);
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
            player.inventoryMenu.broadcastFullState();
        }
        var state = read(player);
        String expected = MODE == Scenario.UPGRADE ? "0123" : MODE == Scenario.REOPEN ? "0720" : "xxxx";
        check(state.garden.equals(expected) && state.loose == 0 && level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING) == 0,
                "Unexpected baseline " + state);
        check(state.personal == (MODE == Scenario.REOPEN ? 3 : 0) && state.quests == state.personal,
                "Unexpected loaded progress " + state);
        System.out.println("POLLEN_INIT mode=" + MODE + " " + state.fields());
    }

    private boolean advancement(String key) {
        var holder = owner.server.getAdvancements().get(ResourceLocation.parse("absmod:progression/" + key));
        check((holder == null) == (MODE == Scenario.LEGACY && key.startsWith("orchard/")), "Wrong definition " + key);
        return holder != null && owner.getAdvancements().getOrStartProgress(holder).isDone();
    }

    Reading read(ServerPlayer player) {
        check(owner == player && player.isAlive() && player.level().dimension() == Level.OVERWORLD
                && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && !player.getAbilities().instabuild
                && player.getOffhandItem().isEmpty() && !player.isShiftKeyDown(), "Unexpected owner or mode");
        var level = player.serverLevel();
        var pack = player.getInventory();
        StringBuilder crop = new StringBuilder();
        for (var pos : FRUIT) {
            var state = level.getBlockState(pos);
            check(level.getBlockState(pos.above()).is(Blocks.CHERRY_LEAVES)
                    && (state.isAir() || age(state) >= 0 && state.canSurvive(level, pos)), "Detached or replaced branch");
            crop.append(state.isAir() ? 'x' : (char) ('0' + age(state) + (marked(state) ? 4 : 0)));
        }
        var fruit = item("dew_cherries");
        int loose = level.getEntitiesOfClass(ItemEntity.class, new AABB(FRUIT[1]).inflate(10),
                entity -> entity.isAlive() && entity.getItem().is(fruit)).stream().mapToInt(i -> i.getItem().getCount()).sum();
        var team = ServerQuestFile.INSTANCE.getTeamData(player).orElseThrow();
        int personal = 0, quests = 0;
        for (int i = 0; i < TASKS.length; ++i) {
            if (advancement("orchard/" + TASKS[i])) personal |= 1 << i;
            if (team.getCompletedTime(0x56D0715C110000D3L + i).isPresent()) quests |= 1 << i;
        }
        check(pack.getItem(BRUSH).is(Items.BRUSH) && pack.getItem(SPARE).is(Items.BRUSH)
                && pack.getItem(SPARE).getDamageValue() == 0 && pack.getItem(STICK).is(Items.STICK)
                && pack.getItem(EMPTY).isEmpty(), "Invalid hotbar");
        return new Reading(crop.toString(), pack.countItem(item("fragrant_cherry_blossom")), pack.countItem(Items.BONE_MEAL),
                pack.getItem(BRUSH).getDamageValue(), pack.countItem(fruit), loose, personal, quests,
                advancement("harvest_dew_cherries"), pack.selected, level.getGameTime());
    }

    void begin(ServerPlayer p, OrchardPlan.Step command) {
        check(step == null && !unexpected, "Unsolicited action");
        step = command;
        before = read(p);
        check(before.slot == step.action().hand && before.stage(step.branch()) == step.before() && before.loose == 0,
                "Wrong start " + command + " " + before);
        clicks = drops = 0;
        brush = p.getInventory().getItem(BRUSH);
        spare = p.getInventory().getItem(SPARE);
        if (step.action() == SUN) {
            check(p.serverLevel().getRawBrightness(FRUIT[step.branch()], 0) >= 9, "Need a lit branch");
            natural = before.stage(step.branch());
            speed(p, 256);
        }
    }

    Vec3 groundFruit(ServerPlayer p) {
        var items = p.serverLevel().getEntitiesOfClass(ItemEntity.class, new AABB(FRUIT[1]).inflate(10),
                entity -> entity.isAlive() && entity.getItem().is(item("dew_cherries")));
        check(items.size() <= 1, "Unexpected split drop");
        return items.isEmpty() ? null : items.getFirst().position();
    }

    boolean ripe(ServerPlayer p) {
        var state = p.serverLevel().getBlockState(FRUIT[step.branch()]);
        check(marked(state) && age(state) + 4 >= natural, "Lost pollination during natural growth");
        if (age(state) + 4 > natural) {
            natural = age(state) + 4;
            System.out.println("POLLEN_GROW name=" + step.name() + " stage=" + natural + " tick=" + p.level().getGameTime());
        }
        if (natural < 7) return false;
        speed(p, 0);
        return true;
    }

    int finish(ServerPlayer p, String cue) {
        var after = read(p);
        var action = step.action();
        check(!unexpected && clicks == (action.use() ? 1 : 0) && after.slot == action.hand
                && after.tick > before.tick && after.stage(step.branch()) == step.after(),
                "Unexpected branch or click " + step + " " + after + " clicks=" + clicks);
        for (int i = 0; i < FRUIT.length; ++i)
            if (i != step.branch() && action != SUN) check(before.stage(i) == after.stage(i), "Unrelated branch changed");
        check(after.flowers == before.flowers - (action == PLANT ? 1 : 0)
                && after.meal == before.meal - (action == GROW ? 1 : 0)
                && after.wear == before.wear + (step.gain() == 2 ? 1 : 0), "Wrong materials " + after);
        check(p.getInventory().getItem(BRUSH) == (action == REPLACE ? spare : brush)
                && p.getInventory().getItem(SPARE) == (action == REPLACE ? brush : spare), "Brush identity mismatch");
        check(drops >= step.least() && drops <= step.most() && after.total() == before.total() + drops,
                "Harvest amount " + drops + " / " + after);
        check(after.personal == (before.personal | step.gain()) && after.ordinary ==
                (before.ordinary || drops > 1 && (action == PICK || action == TAP)), "Unexpected credit " + after);
        check(step.cue().equals(cue), "Wrong action bar " + cue + " for " + step);
        System.out.println("POLLEN_STEP name=" + step.name() + " action=" + action + " branch=" + step.branch()
                + " start=" + before.tick + " cue=" + cue + " drops=" + drops + " clicks=" + clicks + " " + after.fields());
        step = null;
        return after.total();
    }

    void complete(ServerPlayer p) {
        var state = read(p);
        check(!unexpected && step == null && state.loose == 0 && state.personal == state.quests
                && p.serverLevel().getGameRules().getInt(GameRules.RULE_RANDOMTICKING) == 0, "Unfinished test " + state);
        System.out.println("POLLEN_RESULT mode=" + MODE + " " + state.fields());
    }
}
