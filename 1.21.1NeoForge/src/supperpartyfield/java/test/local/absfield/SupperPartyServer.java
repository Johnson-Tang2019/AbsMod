package test.local.absfield;

import static test.local.absfield.PondParty.*;
import static test.local.absfield.ServingStep.*;

import com.abyssredemption.absmod.garden.SpringFishing;
import com.abyssredemption.absmod.garden.SpringSupper;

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
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Two actual clients at one spring. Never call the catch, simmer or quest-award code. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class SupperPartyServer {
    private final java.lang.reflect.Field nibble;
    private MinecraftServer server;
    private ServerPlayer a, b;
    private UUID team;
    private PondDelay inboundA, inboundB;
    private ServingStep step;
    private int index, connected, time, settle, clicks, attempt, age, rolls;
    private boolean done, kicked, offline, online;
    private Item roll, first, second;
    private int starts, stops;
    private int before, beginTick, firstWear, secondWear;

    public SupperPartyServer() {
        try {
            nibble = FishingHook.class.getDeclaredField("nibble");
            nibble.setAccessible(true);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(
                EventPriority.LOWEST, (LivingEntityUseItemEvent.Start e) -> observe(e, false));
        NeoForge.EVENT_BUS.addListener(
                EventPriority.LOWEST, (LivingEntityUseItemEvent.Finish e) -> observe(e, true));
        NeoForge.EVENT_BUS.addListener(
                EventPriority.HIGHEST, PlayerInteractEvent.RightClickBlock.class, this::click);
        NeoForge.EVENT_BUS.addListener(
                EventPriority.LOWEST,
                (ItemFishedEvent e) -> {
                    var p = step == ServingStep.CAST_A ? a : b;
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
                            "SUPPER_ROLL step="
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
                validateSupper("server");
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
                step = ServingStep.values()[index];
                time = settle = clicks = age = attempt = starts = stops = 0;
                roll = null;
                prepare();
                step.mark("start");
                System.out.println("PAIR_BEGIN step=" + step + " tick=" + server.getTickCount());
                return;
            }
            check(++time < (step.fish() ? 4200 : 1060), "Timeout " + step);
            if (step == ServingStep.REJOIN && !rejoin()) return;
            check(
                    a.isAlive()
                            && b.isAlive()
                            && a.connection.isAcceptingMessages()
                            && b.connection.isAcceptingMessages()
                            && server.getPlayerCount() == 2,
                    "Unexpected departure");
            if (!step.ready("finish")) {
                if (!interact()) return;
                step.mark("finish");
            }
            if (!step.ready(A) || !step.ready(B) || ++settle < 6) return;
            snapshot();
            if (step == ServingStep.END) {
                inboundA.report(Step.END);
                inboundB.report(Step.END);
                server.saveEverything(true, true, true);
                System.out.println(
                        "PAIR_PASS mode=supperparty steps="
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

    private void observe(LivingEntityUseItemEvent e, boolean finished) {
        if (!(e.getEntity() instanceof ServerPlayer p) || (p != a && p != b)) return;
        int bit = p == a ? 1 : 2;
        var hand = e.getItem();
        boolean valid =
                step != null
                        && step.dine()
                        && step.act(p == a)
                        && p.getOffhandItem().is(lamp())
                        && hand.getCount() == 1
                        && hand.is(
                                step.drink()
                                        ? tea()
                                        : cooked(step == BORROW || p == a ? first : second))
                        && (finished
                                ? (starts & bit) != 0 && (stops & bit) == 0
                                : (starts & bit) == 0);
        if (!valid)
            System.out.println(
                    "PAIR_FAIL unexpected item use player="
                            + p.getScoreboardName()
                            + " step="
                            + step);
        if (finished) stops |= bit;
        else starts |= bit;
        System.out.println(
                "SUPPER_USE step="
                        + step
                        + " player="
                        + p.getScoreboardName()
                        + " item="
                        + hand.getItem()
                        + " phase="
                        + (finished ? "finish" : "start")
                        + " tick="
                        + server.getTickCount()
                        + " valid="
                        + valid);
    }

    // Preserve any catch or returned bottle already in a hand slot.
    private void place(ServerPlayer p, int slot, ItemStack stack) {
        var pack = p.getInventory();
        var previous = pack.getItem(slot);
        pack.setItem(slot, stack);
        check(previous.isEmpty() || pack.add(previous), "No room for displaced item");
        p.inventoryMenu.broadcastFullState();
    }

    private ItemStack take(ServerPlayer p, Item type) {
        var pack = p.getInventory();
        for (int slot = 2; slot < 36; slot++)
            if (pack.getItem(slot).is(type)) return pack.removeItem(slot, 1);
        throw new IllegalStateException("Missing " + type);
    }

    private void prepare() {
        if (step.fish() || step == START_A || step == START_B)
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
        switch (step) {
            case CAST_A, CAST_B -> {
                var p = step == CAST_A ? a : b;
                off(p, lamp());
                before = count(p);
            }
            case START_A -> off(a, first);
            case START_B -> off(b, second);
            case BORROW -> {
                check(
                        a.getOffhandItem().is(cooked(first)) && a.getOffhandItem().getCount() == 1,
                        "Missing first serving");
                var plate = a.getOffhandItem();
                a.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                off(a, lamp());
                place(b, 2, plate);
                b.getFoodData().setFoodLevel(8);
                System.out.println(
                        "SUPPER_HANDOFF from="
                                + A
                                + " to="
                                + B
                                + " item="
                                + plate.getItem()
                                + " count="
                                + plate.getCount());
            }
            case BOTH_EAT -> {
                // Alpha lent the real serving. An ordinary portion of the same species is accepted.
                off(b, lamp());
                place(b, 2, take(b, cooked(second)));
                place(a, 2, cooked(first).getDefaultInstance());
                System.out.println(
                        "SUPPER_SAMPLE step="
                                + step
                                + " player="
                                + A
                                + " item="
                                + cooked(first)
                                + " count=1");
                for (var p : List.of(a, b)) p.getFoodData().setFoodLevel(8);
            }
            case CONTROL_TEA, BOTH_DRINK -> {
                for (var p : List.of(a, b))
                    if (step.act(p == a)) {
                        place(p, 3, tea().getDefaultInstance());
                        System.out.println(
                                "SUPPER_SAMPLE step="
                                        + step
                                        + " player="
                                        + p.getScoreboardName()
                                        + " item="
                                        + tea()
                                        + " count=1");
                    }
            }
            default -> {}
        }
    }

    private boolean rejoin() {
        if (!kicked) {
            if (time < 15 || !step.ready(A + "-logout")) return false;
            inboundA.report(Step.REJOIN);
            System.out.println(
                    "PAIR_LEAVE tick="
                            + server.getTickCount()
                            + " uuid="
                            + a.getUUID()
                            + " bag="
                            + bag(a));
            check(
                    SpringSupper.status(a) != null && SpringSupper.status(a).drink(),
                    "No pending drink before disconnect");
            a.connection.disconnect(Component.literal("Local reconnect test"));
            kicked = true;
            return false;
        }
        if (online) return true;
        var next = server.getPlayerList().getPlayerByName(A);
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
        if (!offline || next == a || !next.connection.isAcceptingMessages()) return false;
        check(next.getUUID().equals(a.getUUID()), "Rejoined with a different identity");
        a = next;
        inboundA = PondDelay.install(a.connection.getConnection(), A);
        System.out.println(
                "PAIR_RETURN tick="
                        + server.getTickCount()
                        + " uuid="
                        + a.getUUID()
                        + " bag="
                        + bag(a));
        online = true;
        return true;
    }

    private boolean interact() throws Exception {
        if (step.actors == 0) return time >= (step == END ? 45 : 18);
        if (!step.ready("use")) {
            if ((step.act(true) && !step.ready(A + "-aim"))
                    || (step.act(false) && !step.ready(B + "-aim"))) return false;
            if ((step == SERVE_A || step == SERVE_B) && server.getTickCount() - beginTick < 75)
                return false;
            if (step == START_A || step == START_B) beginTick = server.getTickCount();
            step.mark("use");
        }
        if (step.fish()) return fish();
        if (step.dine()) return stops == step.actors && ++age >= 18;
        return clicks == 1 && ++age >= 12;
    }

    private boolean fish() throws Exception {
        var p = step == ServingStep.CAST_A ? a : b;
        if (attempt == 0) attempt = 1;
        if (!step.ready("cast-" + attempt)) {
            check(attempt <= 10, "No eligible fish after ten attempts");
            step.mark("cast-" + attempt);
            return false;
        }
        if (!step.ready("bite-" + attempt)) {
            var hook = p.fishing;
            if (hook == null || nibble.getInt(hook) <= 0) return false;
            System.out.println(
                    "SUPPER_DIP step="
                            + step
                            + " attempt="
                            + attempt
                            + " hook="
                            + hook.getUUID()
                            + " tick="
                            + server.getTickCount());
            step.mark("bite-" + attempt);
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

        if (step == CAST_A) first = roll;
        else second = roll;
        return true;
    }

    private void click(PlayerInteractEvent.RightClickBlock e) {
        if (a == null
                || !(e.getEntity() instanceof ServerPlayer p)
                || !e.getItemStack().is(Items.BOWL)) return;
        boolean valid =
                step != null
                        && step.bowl()
                        && step.act(p == a)
                        && (p == a || p == b)
                        && HEATER.equals(e.getPos())
                        && e.getHand() == InteractionHand.MAIN_HAND
                        && e.getFace() == Direction.UP
                        && p.isShiftKeyDown()
                        && p.getOffhandItem().getCount() == 1
                        && edible(p.getOffhandItem().getItem());
        System.out.println(
                "SUPPER_PRESS step="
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
        for (var p : List.of(a, b)) {
            boolean alpha = p == a;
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
            int personal = 0, shared = 0;
            for (int i = 0; i < SUPPER.length; i++) {
                var node =
                        server.getAdvancements()
                                .get(
                                        ResourceLocation.parse(
                                                "absmod:progression/spring_supper/" + SUPPER[i]));
                check(node != null, "No advancement " + i);
                if (p.getAdvancements().getOrStartProgress(node).isDone()) personal |= 1 << i;
                if (data.getCompletedTime(0x56D0715C110000F1L + i).isPresent()) shared |= 1 << i;
            }
            var plate = SpringSupper.status(p);
            var pack = p.getInventory();
            var hot = p.getEffect(MobEffects.FIRE_RESISTANCE);
            int combo = SpringSupper.combinations(p);
            int drinks = pack.countItem(Items.GLASS_BOTTLE);
            boolean caught = step.reached(alpha ? CAST_A : CAST_B);
            boolean cooked = step.reached(alpha ? SERVE_A : SERVE_B);
            int cod = SpringFishing.remaining(p, Items.COD);
            int salmon = SpringFishing.remaining(p, Items.SALMON);
            boolean ate = step.reached(BOTH_EAT);
            boolean served = step.reached(BOTH_DRINK);
            boolean active = cooked && !step.reached(alpha ? REJOIN : BOTH_DRINK);
            int sharedGoals = served ? 11 : ate ? 1 : 0;
            int ownGoals = alpha && ate ? 1 : sharedGoals;
            int pair = !alpha && served ? (second == Items.COD ? 1 : 4) : 0;
            System.out.println(
                    "SUPPER_STATE step="
                            + step
                            + " player="
                            + p.getScoreboardName()
                            + " tick="
                            + server.getTickCount()
                            + " world="
                            + server.overworld().getGameTime()
                            + " bag="
                            + bag(p)
                            + " stat="
                            + count(p)
                            + " bottles="
                            + drinks
                            + " tea="
                            + pack.countItem(tea())
                            + " cod="
                            + cod
                            + " salmon="
                            + salmon
                            + " personal="
                            + personal
                            + " shared="
                            + shared
                            + " pairs="
                            + combo
                            + " seconds="
                            + (plate == null ? 0 : plate.seconds())
                            + " status="
                            + (plate == null ? "none" : plate.drink() ? "drink" : "eat")
                            + " fire="
                            + (hot == null ? 0 : hot.getDuration())
                            + " off="
                            + p.getOffhandItem().getItem());
            check((cod > 0 || salmon > 0) == (caught && !cooked), "Catch timer leaked");
            check(
                    (plate != null) == active
                            && (plate == null
                                    || (plate.cod() == ((alpha ? first : second) == Items.COD)
                                            && plate.drink() == ate
                                            && plate.seconds() > 0
                                            && plate.near()
                                            && !plate.cat())),
                    "Wrong dinner timer");
            check(
                    combo == pair && personal == ownGoals && shared == sharedGoals,
                    "Team leaked a course");
            check(
                    (hot != null) == (!alpha && served)
                            && (hot == null
                                    || hot.getAmplifier() == 0
                                            && hot.getDuration() > 0
                                            && hot.getDuration() <= 1200)
                            && !p.hasEffect(MobEffects.DOLPHINS_GRACE),
                    "Wrong effect");
            check(
                    pack.countItem(Items.BOWL) == 1
                            && pack.countItem(lamp()) == 1
                            && pack.countItem(tea()) == 0
                            && pack.getItem(0).getDamageValue() == (alpha ? firstWear : secondWear)
                            && drinks
                                    == ((!alpha && step.reached(CONTROL_TEA) ? 1 : 0)
                                            + (served ? 1 : 0)),
                    "Bowl, lamp, rod or bottles");
        }
        if (step == END)
            check(
                    server.overworld()
                            .getEntitiesOfClass(ItemEntity.class, new AABB(0, 90, 0, 16, 110, 16))
                            .isEmpty(),
                    "Unclaimed items");
    }
}
