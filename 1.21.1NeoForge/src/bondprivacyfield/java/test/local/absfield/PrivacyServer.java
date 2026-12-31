package test.local.absfield;

import static test.local.absfield.PrivacyStep.*;

import com.abyssredemption.absmod.spirit.BladeGrowthStore;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulRecord;
import com.abyssredemption.absmod.spirit.BladeSoulReference;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Two separate survival inventories. Setup supplies isolated fixtures, never the campaign world's swords. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class PrivacyServer {
    private MinecraftServer server;
    private ServerPlayer a, b;
    private BladeSoulStore souls;
    private BladeGrowthStore ledger;
    private final Map<UUID, BladeSoulRecord> originals = new HashMap<>();
    private final Map<UUID, BladeGrowthStore.Day> days = new HashMap<>();
    private int login, index, age;
    private boolean done, released;

    public PrivacyServer() {
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ServerTickEvent.Post event) {
        if (done) return;
        try {
            server = event.getServer();
            if (a == null) {
                location("server");
                check(server.isDedicatedServer() && server.getPort() == Integer.getInteger("absfield.port")
                        && server.getWorldData().getLevelName().equals("absmod-party-" + SESSION)
                        && server.getTickCount() < 6000, "Wrong world or login timeout");
                if (server.getPlayerCount() < 2 || ++login < 80) return;
                setup();
            }
            check(server.getPlayerCount() == 2 && a.isAlive() && b.isAlive(), "Participant lost");
            var step = values()[index];
            if (++age == 1) {
                start(step);
                step.mark("start");
                return;
            }
            check(age < 600, "Server timeout at " + step);
            if (!released) {
                if (!step.ready("input-" + A) || !step.ready("input-" + B)) return;
                if (!step.received(a) || !step.received(b)) {
                    if (age == 15 || age % 60 == 0) {
                        System.out.println("PAIR_WAIT phase=" + step + " age=" + age
                                + " alpha=" + state(a) + " beta=" + state(b));
                    }
                    return;
                }
                // No artificial rebroadcast. Both real server menus must have received the input.
                System.out.println("PAIR_READY phase=" + step + " age=" + age + " tick=" + server.getTickCount());
                step.mark("server");
                released = true;
                return;
            }
            if (!step.ready(A) || !step.ready(B) || age < 18) return;
            for (var p : List.of(a, b)) {
                step.inspect(p);
                if (!step.menu()) auditInventory(p);
            }
            check(souls.records().size() == 4 && originals.values().stream()
                    .allMatch(r -> r.equals(souls.find(r.soulId()).orElseThrow())
                            && ledger.day(r.soulId(), 3).equals(days.get(r.soulId()))), "Preview mutated a record");
            System.out.println("PAIR_BOND phase=" + step + " clock=" + server.overworld().getDayTime()
                    + " tick=" + server.getTickCount());
            age = 0;
            released = false;
            if (++index == values().length) {
                server.saveEverything(true, true, true);
                System.out.println("PAIR_PASS mode=bondprivacy sessions=2 steps=" + index + " souls=4");
                done = true;
                server.halt(false);
            }
        } catch (Throwable failure) {
            done = true;
            System.out.println("PAIR_FAIL index=" + index + " " + failure);
            failure.printStackTrace();
            server.halt(false);
        }
    }

    private void setup() {
        a = server.getPlayerList().getPlayerByName(A);
        b = server.getPlayerList().getPlayerByName(B);
        check(a != null && b != null && !a.getUUID().equals(b.getUUID()), "Wrong pair");
        var world = server.overworld();
        world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        world.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        clock(false, 95960);
        for (int x = 3; x < 14; ++x) for (int z = 3; z < 14; ++z)
            world.setBlockAndUpdate(new BlockPos(x, 99, z), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        souls = BladeSoulStore.forInitialization(server);
        ledger = BladeGrowthStore.get(server);
        check(souls.records().isEmpty(), "Fixture world must be fresh");
        for (var p : List.of(a, b)) {
            check(p.gameMode.isSurvival(), "Expected survival");
            p.teleportTo(world, 8.5, 100, p == a ? 6.5 : 10.5, Set.of(), 0, -35);
            var pack = p.getInventory();
            pack.clearContent();
            pack.selected = 0;
            pack.setItem(0, new ItemStack(item("resonance_heart")));
            pack.setItem(1, blade(p, false));
            pack.setItem(2, blade(p, true));
            pack.setItem(3, new ItemStack(item("dark_meow_blade")));
            pack.setItem(4, new ItemStack(Items.STICK));
            var malformed = new ItemStack(item("meow_blade"));
            malformed.set(BladeSoulComponents.REFERENCE, new BladeSoulReference(p.getUUID()));
            pack.setItem(5, malformed);
            if (p == b) pack.setItem(6, new ItemStack(Items.COD));
            p.inventoryMenu.broadcastFullState();
        }
    }

    private ItemStack blade(ServerPlayer owner, boolean dark) {
        boolean alpha = owner == a;
        var stack = new ItemStack(item(dark ? "dark_meow_blade_stage_2" : "meow_blade_stage_2"));
        BladeSoulService.initialize(souls, stack, owner.getUUID());
        var r = BladeSoulService.setTestAffection(souls, stack, dark ? (alpha ? 11 : 6) : (alpha ? 10 : 17));
        int hits = alpha ? 0 : (dark ? 9 : 3);
        var d = new BladeGrowthStore.Day(r.soulId(), 3, dark ? (alpha ? 5990 : 0) : (alpha ? 20 : 1250),
                dark ? (alpha ? 3 : 4) : (alpha ? 3 : 1), hits, 0, true, dark || alpha,
                IntStream.range(0, hits).mapToObj(i -> UUID.randomUUID()).toList(), dark || !alpha);
        originals.put(r.soulId(), r);
        days.put(r.soulId(), d);
        ledger.put(d);
        System.out.println("BOND_FIXTURE who=" + owner.getScoreboardName() + " user=" + owner.getUUID()
                + " dark=" + dark + " soul=" + r.soulId() + " revision=" + r.revision());
        return stack;
    }

    private void clock(boolean cycle, long time) {
        var level = server.overworld();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(cycle, server);
        level.setDayTime(time);
    }

    private void start(PrivacyStep step) {
        switch (step) {
            case REWIND -> clock(false, 49000);
            case THAW -> clock(true, 49000);
            case TOMORROW -> clock(true, 96120);
            case ORIGINAL -> clock(false, 84000);
            case REOPEN, RETURN -> {
                trade();
                if (step == RETURN) {
                    for (var p : List.of(a, b)) {
                        // Remove only the deliberately dangling test input, never either registered blade.
                        var fake = p.getInventory().removeItemNoUpdate(find(p, item("meow_blade")));
                        check(fake.get(BladeSoulComponents.REFERENCE).soulId().equals(p.getUUID()), "Wrong test input");
                        p.inventoryMenu.broadcastFullState();
                    }
                }
            }
            default -> {}
        }
        if (step == OPEN || step == REOPEN) for (var p : List.of(a, b)) {
            check(p.containerMenu == p.inventoryMenu && p.getMainHandItem().is(item("resonance_heart")), "Wrong hand");
            p.getMainHandItem().use(p.level(), p, InteractionHand.MAIN_HAND);
        }
    }

    private static int find(ServerPlayer p, Item type) {
        var bag = p.getInventory();
        return IntStream.range(0, 36).filter(i -> bag.getItem(i).is(type)).findFirst().orElseThrow();
    }

    private void trade() {
        var type = item("meow_blade_stage_2");
        int first = find(a, type), second = find(b, type);
        var left = a.getInventory().removeItemNoUpdate(first);
        var right = b.getInventory().removeItemNoUpdate(second);
        a.getInventory().setItem(first, right);
        b.getInventory().setItem(second, left);
        a.inventoryMenu.broadcastFullState();
        b.inventoryMenu.broadcastFullState();
    }

    private void auditInventory(ServerPlayer p) {
        var bag = p.getInventory();
        for (String id : List.of("meow_blade_stage_2", "dark_meow_blade_stage_2")) {
            var type = item(id);
            var row = BladeSoulService.requireRecord(souls, bag.getItem(find(p, type)));
            var expected = values()[index] == LAST_CLOSE && id.equals("meow_blade_stage_2") ? (p == a ? b : a) : p;
            check(bag.countItem(type) == 1 && row.ownerId().orElseThrow().equals(expected.getUUID()),
                    "Original duplicated, missing or wrong owner");
        }
        check(bag.countItem(Items.COD) == (p == b ? 1 : 0) && bag.countItem(Items.STICK) == 1
                && !bag.getItem(find(p, item("dark_meow_blade"))).has(BladeSoulComponents.REFERENCE),
                "Fixture changed or initialized a blank sword");
    }
}
