package test.local.absfield;

import static test.local.absfield.PondParty.*;

import com.abyssredemption.absmod.garden.SpringFishing;

import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Two actual clients at one spring. Never call the catch, simmer or quest-award code. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class PondPartyServer {
    private final java.lang.reflect.Field nibble;
    private MinecraftServer server;
    private ServerPlayer a, b;
    private UUID team;
    private PondDelay inboundA, inboundB;
    private Step step;
    private int index, connected, time, settle, clicks, attempt, age, rolls;
    private boolean done, kicked, offline, online;
    private Item roll, first, second, third;
    private int before, beginTick, firstWear, secondWear;

    public PondPartyServer() {
        try {
            nibble = FishingHook.class.getDeclaredField("nibble");
            nibble.setAccessible(true);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(
                EventPriority.HIGHEST, PlayerInteractEvent.RightClickBlock.class, this::click);
        NeoForge.EVENT_BUS.addListener(
                EventPriority.LOWEST,
                (ItemFishedEvent e) -> {
                    var p = step == Step.CAST_A ? a : b;
                    check(
                            step != null
                                    && step.fish()
                                    && p == e.getEntity()
                                    && p.fishing == e.getHookEntity()
                                    && !e.isCanceled()
                                    && e.getDrops().size() == 1
                                    && roll == null,
                            "Wrong roll");
                    roll = e.getDrops().getFirst().getItem();
                    int cost = e.getRodDamage();
                    if (p == a) firstWear += cost;
                    else secondWear += cost;
                    System.out.println(
                            "POND_ROLL step="
                                    + step
                                    + " player="
                                    + p.getScoreboardName()
                                    + " item="
                                    + roll
                                    + " number="
                                    + attempt
                                    + " qty="
                                    + e.getDrops().getFirst().getCount()
                                    + " cost="
                                    + cost
                                    + " tick="
                                    + server.getTickCount());
                    ++rolls;
                });
    }

    private int count(ServerPlayer p) {
        return p.getStats().getValue(Stats.CUSTOM.get(Stats.FISH_CAUGHT));
    }

    private void tick(ServerTickEvent.Post event) {
        if (done) return;
        try {
            server = event.getServer();
            if (a == null) {
                validate("server");
                check(
                        server.isDedicatedServer()
                                && server.getPort() == Integer.getInteger("absfield.port")
                                && server.getWorldData()
                                        .getLevelName()
                                        .equals("absmod-party-" + SESSION)
                                && server.getTickCount() < 6000,
                        "Wrong server or login timeout");
                if (server.getPlayerCount() < 2 || ++connected < 80) return;
                setup();
                return;
            }
            if (step == null) {
                step = Step.values()[index];
                time = settle = clicks = age = attempt = 0;
                roll = null;
                prepare();
                mark(step, "start");
                System.out.println("PAIR_BEGIN step=" + step + " tick=" + server.getTickCount());
                return;
            }
            check(++time < (step.fish() ? 4200 : 1060), "Timeout " + step);
            if (step == Step.REJOIN && !rejoin()) return;
            check(
                    a.isAlive()
                            && b.isAlive()
                            && a.connection.isAcceptingMessages()
                            && b.connection.isAcceptingMessages()
                            && server.getPlayerCount() == 2,
                    "Unexpected departure");
            if (!ready(step, "finish")) {
                if (!interact()) return;
                mark(step, "finish");
            }
            if (!ready(step, A) || !ready(step, B) || ++settle < 6) return;
            snapshot();
            if (step == Step.END) {
                inboundA.report(step);
                inboundB.report(step);
                server.saveEverything(true, true, true);
                System.out.println(
                        "PAIR_PASS mode=pondparty steps="
                                + (index + 1)
                                + " team="
                                + team
                                + " rolls="
                                + rolls);
                done = true;
                server.halt(false);
            }
            step = null;
            index++;
        } catch (Throwable error) {
            done = true;
            System.out.println("PAIR_FAIL step=" + step + " time=" + time + " " + error);
            error.printStackTrace();
            server.halt(false);
        }
    }

    private void setup() throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        a = server.getPlayerList().getPlayerByName(A);
        b = server.getPlayerList().getPlayerByName(B);
        check(a != null && b != null && !a.getUUID().equals(b.getUUID()), "Wrong participants");
        inboundA = PondDelay.install(a.connection.getConnection(), A);
        inboundB = PondDelay.install(b.connection.getConnection(), B);
        var world = server.overworld();
        world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        world.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        world.setDayTime(14000L);
        for (int x = 1; x <= 15; ++x)
            for (int z = 1; z <= 15; ++z) {
                boolean pool = Math.abs(x - 8) <= 1 && Math.abs(z - 8) <= 1;
                var base = new BlockPos(x, 98, z);
                world.setBlockAndUpdate(base, Blocks.SMOOTH_QUARTZ.defaultBlockState());
                world.setBlockAndUpdate(
                        base.above(),
                        (pool ? Blocks.WATER : Blocks.CHERRY_PLANKS).defaultBlockState());
                if ((x == 3 || x == 13) && (z == 3 || z == 13))
                    world.setBlockAndUpdate(base.above(2), Blocks.LANTERN.defaultBlockState());
            }
        world.setBlockAndUpdate(
                HEATER,
                BuiltInRegistries.BLOCK
                        .getOptional(ResourceLocation.parse("absmod:blossom_spring_stone"))
                        .orElseThrow()
                        .defaultBlockState());
        var party =
                (PartyTeam)
                        FTBTeamsAPI.api()
                                .getManager()
                                .createPartyTeam(a, "Petal House", "", Color4I.WHITE);
        party.invite(a, List.of(b.getGameProfile()));
        party.join(b);
        team = party.getTeamId();
        for (var p : List.of(a, b)) {
            p.teleportTo(world, 8.5, 100, p == a ? 6.55 : 10.45, Set.of(), p == a ? 0 : 180, 44);
            var pack = p.getInventory();
            pack.clearContent();
            var rod = Items.FISHING_ROD.getDefaultInstance();
            rod.enchant(
                    p.registryAccess()
                            .lookupOrThrow(Registries.ENCHANTMENT)
                            .getOrThrow(Enchantments.LURE),
                    3);
            pack.setItem(0, rod);
            pack.setItem(1, Items.BOWL.getDefaultInstance());
            p.setItemInHand(InteractionHand.OFF_HAND, lamp().getDefaultInstance());
            p.inventoryMenu.broadcastFullState();
            check(count(p) == 0, "Prior rod statistics");
        }
        System.out.println(
                "PAIR_TEAM team=" + team + " alpha=" + a.getUUID() + " beta=" + b.getUUID());
    }

    /** Move one real inventory item into the off hand, returning the former stack. */
    private void off(ServerPlayer p, Item wanted) {
        var pack = p.getInventory();
        if (p.getOffhandItem().is(wanted)) return;
        for (int slot = 2; slot < 36; ++slot)
            if (pack.getItem(slot).is(wanted)) {
                var old = p.getOffhandItem();
                p.setItemInHand(InteractionHand.OFF_HAND, pack.removeItem(slot, 1));
                check(old.isEmpty() || pack.add(old), "No space to put away item");
                p.inventoryMenu.broadcastFullState();
                return;
            }
        throw new IllegalStateException("Missing " + wanted + " for " + p.getScoreboardName());
    }

    private void prepare() {
        // The opposite shore is well inside the pickup path of a short cast.
        // Keep the observer clear until the owner has collected the vanilla loot.
        if (step.fish()
                || step == Step.DENY_FIRST
                || step == Step.START
                || step == Step.NEW_START) {
            for (var p : List.of(a, b)) {
                boolean away = step.fish() && !step.act(p == a);
                p.teleportTo(
                        server.overworld(),
                        away ? 12.5 : 8.5,
                        100,
                        p == a ? 6.55 : 10.45,
                        Set.of(),
                        p == a ? 0 : 180,
                        44);
            }
        }
        switch (step) {
            case CAST_A, CAST_B, RECAST_B -> {
                var p = step == Step.CAST_A ? a : b;
                off(p, lamp());
                before = count(p);
            }
            case DENY_FIRST -> off(b, first);
            case START -> {
                off(a, first);
                off(b, second);
            }
            case RETRY -> off(a, first);
            case NEW_START -> off(b, third);
            default -> {}
        }
    }

    private boolean rejoin() {
        if (!kicked) {
            if (time < 15 || !ready(step, B + "-logout")) return false;
            inboundB.report(step);
            System.out.println(
                    "PAIR_LEAVE tick="
                            + server.getTickCount()
                            + " uuid="
                            + b.getUUID()
                            + " bag="
                            + bag(b));
            b.connection.disconnect(Component.literal("Local reconnect test"));
            kicked = true;
            return false;
        }
        if (online) return true;
        var next = server.getPlayerList().getPlayerByName(B);
        if (next == null) {
            if (!offline)
                System.out.println(
                        "PAIR_OFFLINE tick="
                                + server.getTickCount()
                                + " players="
                                + server.getPlayerCount());
            offline = true;
            return false;
        }
        if (!offline || next == b || !next.connection.isAcceptingMessages()) return false;
        check(next.getUUID().equals(b.getUUID()), "Rejoined with a different identity");
        b = next;
        inboundB = PondDelay.install(b.connection.getConnection(), B);
        System.out.println(
                "PAIR_RETURN tick="
                        + server.getTickCount()
                        + " uuid="
                        + b.getUUID()
                        + " bag="
                        + bag(b));
        online = true;
        return true;
    }

    private boolean interact() throws Exception {
        if (!step.fish() && !step.holdBowl()) return time >= (step == Step.END ? 40 : 18);
        if (!ready(step, "use")) {
            if (step.act(true) && !ready(step, A + "-aim")
                    || step.act(false) && !ready(step, B + "-aim")) return false;
            if (step == Step.SERVE && server.getTickCount() - beginTick < 75) return false;
            if ((step == Step.DENY_REPEAT || step == Step.RETRY_AGAIN || step == Step.NEW_SERVE)
                    && server.getTickCount() - beginTick < 75) return false;
            if (step == Step.START
                    || step == Step.NEW_START
                    || step == Step.DENY_FIRST
                    || step == Step.RETRY) beginTick = server.getTickCount();
            mark(step, "use");
        }
        if (step.fish()) return fish();
        if (clicks == (step.act(true) ? 1 : 0) + (step.act(false) ? 1 : 0)) return ++age >= 12;
        return false;
    }

    private boolean fish() throws Exception {
        var p = step == Step.CAST_A ? a : b;
        if (attempt == 0) attempt = 1;
        if (!ready(step, "cast-" + attempt)) {
            check(attempt <= 10, "No eligible fish after ten attempts");
            mark(step, "cast-" + attempt);
            return false;
        }
        if (!ready(step, "bite-" + attempt)) {
            var hook = p.fishing;
            if (hook == null || nibble.getInt(hook) <= 0) return false;
            System.out.println(
                    "POND_DIP step="
                            + step
                            + " attempt="
                            + attempt
                            + " hook="
                            + hook.getUUID()
                            + " tick="
                            + server.getTickCount());
            mark(step, "bite-" + attempt);
            return false;
        }
        if (roll == null || p.fishing != null || ++age < 36) return false;
        if (!server.overworld()
                .getEntitiesOfClass(ItemEntity.class, new AABB(1, 90, 1, 15, 110, 15))
                .isEmpty()) {
            check(age < 80, "Unclaimed cast at the bank");
            return false;
        }
        if (!edible(roll)) {
            ++attempt;
            roll = null;
            age = 0;
            return false;
        }
        check(count(p) > before && SpringFishing.remaining(p, roll) > 0, "Missing own catch");
        check(p.getInventory().countItem(roll) > 0, "Missed pickup at the bank");
        if (step == Step.CAST_A) {
            first = roll;
            // Control samples are explicitly separate from the vanilla catch count.
            for (var target : List.of(a, b)) {
                check(
                        target.getInventory().add(first.getDefaultInstance()),
                        "Cannot retain the control sample");
                target.inventoryMenu.broadcastFullState();
                System.out.println(
                        "POND_SAMPLE player="
                                + target.getScoreboardName()
                                + " item="
                                + first
                                + " count=1");
            }
        } else if (step == Step.CAST_B) second = roll;
        else third = roll;
        return true;
    }

    private void click(PlayerInteractEvent.RightClickBlock e) {
        if (a == null
                || !(e.getEntity() instanceof ServerPlayer p)
                || !e.getItemStack().is(Items.BOWL)) return;
        boolean valid =
                step != null
                        && step.holdBowl()
                        && step.act(p == a)
                        && (p == a || p == b)
                        && HEATER.equals(e.getPos())
                        && e.getHand() == InteractionHand.MAIN_HAND
                        && e.getFace() == Direction.UP
                        && p.isShiftKeyDown()
                        && p.getOffhandItem().getCount() == 1
                        && edible(p.getOffhandItem().getItem());
        System.out.println(
                "POND_PRESS step="
                        + step
                        + " player="
                        + p.getScoreboardName()
                        + " tick="
                        + server.getTickCount()
                        + " fish="
                        + p.getOffhandItem().getItem()
                        + " valid="
                        + valid);
        if (!valid) System.out.println("PAIR_FAIL unexpected bowl");
        clicks++;
    }

    private void snapshot() {
        int tick = server.getTickCount();
        for (var p : List.of(a, b)) {
            check(
                    FTBTeamsAPI.api()
                                    .getManager()
                                    .getTeamForPlayer(p)
                                    .orElseThrow()
                                    .getTeamId()
                                    .equals(team)
                            && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                    "Team or mode");
            var data = ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow();
            int mask = 0, shared = 0;
            for (int i = 0; i < GOALS.length; ++i) {
                var node =
                        server.getAdvancements()
                                .get(
                                        ResourceLocation.parse(
                                                "absmod:progression/spring_fishing/" + GOALS[i]));
                check(node != null, "No advancement " + i);
                if (p.getAdvancements().getOrStartProgress(node).isDone()) mask |= 1 << i;
                if (data.getCompletedTime(0x56D0715C110000EBL + i).isPresent()) shared |= 1 << i;
            }
            var pack = p.getInventory();
            int cooked = pack.countItem(Items.COOKED_COD) + pack.countItem(Items.COOKED_SALMON);
            int cod = SpringFishing.remaining(p, Items.COD);
            int salmon = SpringFishing.remaining(p, Items.SALMON);
            System.out.println(
                    "POND_STATE step="
                            + step
                            + " player="
                            + p.getScoreboardName()
                            + " tick="
                            + tick
                            + " bag="
                            + bag(p)
                            + " stat="
                            + count(p)
                            + " off="
                            + p.getOffhandItem().getItem()
                            + " cod="
                            + cod
                            + " salmon="
                            + salmon
                            + " personal="
                            + mask
                            + " shared="
                            + shared
                            + " cooked="
                            + cooked);
            boolean caught = step.compareTo(p == a ? Step.CAST_A : Step.CAST_B) >= 0;
            boolean made = step.compareTo(p == a ? Step.SERVE : Step.NEW_SERVE) >= 0;
            boolean credit =
                    caught
                            && !made
                            && (p == a
                                    || step.compareTo(Step.REJOIN) < 0
                                    || step.compareTo(Step.RECAST_B) >= 0);
            int expected = (caught ? 7 : 0) | (made ? 16 : 0);
            int teamMask =
                    (step.compareTo(Step.CAST_A) >= 0 ? 7 : 0)
                            | (step.compareTo(Step.SERVE) >= 0 ? 16 : 0);
            check(
                    (mask & 55) == expected && (shared & 55) == teamMask,
                    "Unexpected personal or team mask");
            check(
                    cooked == (made ? 1 : 0)
                            && pack.countItem(Items.BOWL) == 1
                            && pack.countItem(lamp()) == 1,
                    "Bowl, lamp or meal changed");
            check(
                    (cod > 0 || salmon > 0) == credit
                            && pack.getItem(0).getDamageValue()
                                    == (p == a ? firstWear : secondWear),
                    "Timing or wear");
            if (made) {
                var food =
                        (p == a ? first : third) == Items.COD
                                ? Items.COOKED_COD
                                : Items.COOKED_SALMON;
                check(pack.countItem(food) == 1, "Wrong meal");
            }
        }
        if (step == Step.START)
            check(first != null && second != null, "Two personal catches needed");
        if (step == Step.SERVE) check(tick - beginTick < 300, "Reconnect took too long");
        if (step == Step.END)
            check(
                    server.overworld()
                            .getEntitiesOfClass(ItemEntity.class, new AABB(0, 90, 0, 16, 110, 16))
                            .isEmpty(),
                    "Unclaimed item");
    }
}
