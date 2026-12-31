package test.local.absfield;

import static test.local.absfield.SpringTrayField.check;
import static test.local.absfield.SpringTrayField.server;
import static test.local.absfield.TrayShore.item;

import com.abyssredemption.absmod.garden.SpringFishing;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;

import java.lang.reflect.Field;
import java.util.List;

/** Isolated survival pond. Observe real bites and catches without touching hook state or loot. */
final class AnglingField {
    private static final List<String> GOALS =
            List.of("cast", "catch", "lantern", "pair", "steam", "gift");
    private static final List<Item> FISH =
            List.of(Items.COD, Items.SALMON, Items.TROPICAL_FISH, Items.PUFFERFISH);
    private static final BlockPos STONE = new BlockPos(8, 98, 8);
    private static final String LAMP = "cherry_blossom_lantern";
    private final SpringTrayField run;
    private final Field nibble;
    private final int delay = Integer.getInteger("absfield.biteDelay", 0);
    private boolean cancel;
    private Item loot;
    private int events;
    private int expectedStat;
    private int wear;
    private int vanillaCost;
    private Item first;
    private boolean paired;
    private Item meal;
    private boolean gifted;
    private boolean cooked;
    private int catches;
    private int cod;
    private int salmon;
    private int reels;

    AnglingField(SpringTrayField run) {
        this.run = run;
        check(delay >= 0 && delay <= 14, "Invalid reel delay");
        try {
            nibble = FishingHook.class.getDeclaredField("nibble");
            nibble.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        NeoForge.EVENT_BUS.addListener(
                EventPriority.LOWEST,
                (ItemFishedEvent event) -> {
                    check(
                            !event.isCanceled() && event.getDrops().size() == 1,
                            "Expected single untouched roll");
                    var drop = event.getDrops().getFirst();
                    loot = drop.getItem();
                    events++;
                    vanillaCost = event.getRodDamage();
                    var hook = event.getHookEntity();
                    System.out.println(
                            "ANGLING_ROLL sequence="
                                    + events
                                    + " tick="
                                    + hook.level().getGameTime()
                                    + " item="
                                    + loot
                                    + " count="
                                    + drop.getCount()
                                    + " cancelled="
                                    + cancel
                                    + " pos="
                                    + hook.position()
                                    + " grounded="
                                    + hook.onGround()
                                    + " vanillaCost="
                                    + vanillaCost);
                    if (cancel) event.setCanceled(true);
                });
    }

    private void prepare(ServerPlayer p) {
        var level = p.serverLevel();
        check(
                p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                        && p.getInventory().isEmpty(),
                "Unexpected player");
        level.setDayTime(14000L);
        for (int x = 1; x <= 15; x++)
            for (int z = 1; z <= 15; z++) {
                boolean pond = Math.abs(x - 8) <= 1 && Math.abs(z - 8) <= 1;
                var base = new BlockPos(x, 98, z);
                level.setBlockAndUpdate(base, Blocks.SMOOTH_QUARTZ.defaultBlockState());
                level.setBlockAndUpdate(
                        base.above(),
                        (pond ? Blocks.WATER : Blocks.CHERRY_PLANKS).defaultBlockState());
                if (x == 1 || x == 15 || z == 1 || z == 15) {
                    level.setBlockAndUpdate(base.above(2), Blocks.CHERRY_FENCE.defaultBlockState());
                    if (x % 4 == 0 || z % 4 == 0)
                        level.setBlockAndUpdate(base.above(3), Blocks.LANTERN.defaultBlockState());
                }
            }
        // Stand on the last shore block so a low catch at the edge can be picked up naturally.
        p.teleportTo(8.5, 100, 6.55);
        var rod = Items.FISHING_ROD.getDefaultInstance();
        rod.enchant(
                p.registryAccess()
                        .lookupOrThrow(Registries.ENCHANTMENT)
                        .getOrThrow(Enchantments.LURE),
                3);
        var inventory = p.getInventory();
        inventory.setItem(0, rod);
        inventory.setItem(1, Items.BOWL.getDefaultInstance());
        inventory.setItem(3, item("meow_blade").getDefaultInstance());
        inventory.setItem(2, Items.STICK.getDefaultInstance());
        inventory.setItem(4, new ItemStack(Items.SALMON, 2));
        p.setItemInHand(InteractionHand.OFF_HAND, item(LAMP).getDefaultInstance());
        p.inventoryMenu.broadcastChanges();
        check(stat(p) == 0, "Expected no previous fishing stats");
        System.out.println(
                "ANGLING_POND night="
                        + level.getDayTime()
                        + " rod="
                        + rod
                        + " lure=3 survival=true delay="
                        + delay);
    }

    private void heat(ServerPlayer p, boolean hot) {
        var heater =
                net.minecraft.core.registries.BuiltInRegistries.BLOCK
                        .getOptional(ResourceLocation.parse("absmod:blossom_spring_stone"))
                        .orElseThrow();
        check(
                p.serverLevel()
                        .setBlockAndUpdate(
                                STONE, (hot ? heater : Blocks.SMOOTH_QUARTZ).defaultBlockState()),
                "Failed to switch test heater");
    }

    private int stat(ServerPlayer p) {
        return p.getStats().getValue(Stats.CUSTOM.get(Stats.FISH_CAUGHT));
    }

    private boolean biting(FishingHook hook) {
        try {
            return nibble.getInt(hook) > 0;
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    private void progress(ServerPlayer p, int mask, String point) {
        var team = ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow();
        check(team.getTeamId().equals(p.getUUID()), "Unexpected party");
        for (int i = 0; i < GOALS.size(); i++) {
            var key = ResourceLocation.parse("absmod:progression/spring_fishing/" + GOALS.get(i));
            var goal = p.server.getAdvancements().get(key);
            boolean on = (mask & (1 << i)) != 0;
            check(
                    goal != null && p.getAdvancements().getOrStartProgress(goal).isDone() == on,
                    "Wrong personal advancement " + key + " at " + point + " expected=" + on);
            check(
                    team.getCompletedTime(0x56D0715C110000EBL + i).isPresent() == on
                            && team.getProgress(0x56D0715C220000EBL + i) == (on ? 1 : 0),
                    "Wrong quest state " + key + " at " + point);
        }
        var effect = p.getEffect(MobEffects.WATER_BREATHING);
        System.out.println(
                "ANGLING_STATE point="
                        + point
                        + " mask="
                        + mask
                        + " stat="
                        + stat(p)
                        + " cod="
                        + SpringFishing.remaining(p, Items.COD)
                        + " salmon="
                        + SpringFishing.remaining(p, Items.SALMON)
                        + " pair="
                        + SpringFishing.pairSeconds(p)
                        + " breath="
                        + (effect == null ? 0 : effect.getDuration())
                        + " tick="
                        + p.level().getGameTime()
                        + " wear="
                        + p.getInventory().getItem(0).getDamageValue());
    }

    private static void click(Minecraft mc) {
        KeyMapping.click(mc.options.keyUse.getKey());
    }

    private void pose() {
        run.step(
                "aim for pool",
                6,
                mc -> {
                    mc.player.setYRot(0);
                    mc.player.setXRot(44);
                });
    }

    private boolean castReady(ServerPlayer p) {
        var hook = p.fishing;
        if (hook == null || hook.tickCount < 28) return false;
        System.out.println(
                "ANGLING_FLOAT tick="
                        + p.level().getGameTime()
                        + " at="
                        + hook.position()
                        + " owner="
                        + hook.getPlayerOwner().getUUID()
                        + " grounded="
                        + hook.onGround());
        check(
                !hook.onGround()
                        && hook.getHookedIn() == null
                        && p.getMainHandItem().is(Items.FISHING_ROD)
                        && Math.abs(hook.getX() - 8.5) < 1.5
                        && Math.abs(hook.getZ() - 8.5) < 1.5,
                "Missed the pool");
        return true;
    }

    private void dryRun(boolean warm) {
        pose();
        run.step("ordinary cast", 5, AnglingField::click);
        run.until("settled float", 80, mc -> server(mc, this::castReady));
        run.inspect("check cast", 5, p -> progress(p, warm ? 1 : 0, warm ? "cast" : "cold"));
        if (warm) run.capture("01-warm");
        run.step("empty reel", 2, AnglingField::click);
        run.inspect(
                "no catch",
                9,
                p -> {
                    check(
                            p.fishing == null
                                    && stat(p) == 0
                                    && events == 0
                                    && p.getMainHandItem().getDamageValue() == 0,
                            "Empty line changed loot or wear");
                    progress(p, warm ? 1 : 0, warm ? "empty" : "cold-empty");
                });
    }

    private void cancelled() {
        run.inspect("enable cancellation", 2, p -> cancel = true);
        pose();
        run.step("cast to cancel", 5, AnglingField::click);
        run.until(
                "first bite", 1100, mc -> server(mc, p -> p.fishing != null && biting(p.fishing)));
        run.step("reel cancelled catch", 1, AnglingField::click);
        run.inspect(
                "cancelled reel",
                15,
                p -> {
                    check(
                            p.fishing == null
                                    && stat(p) == 0
                                    && events == 1
                                    && SpringFishing.pairSeconds(p) == 0
                                    && SpringFishing.remaining(p, Items.COD) == 0
                                    && SpringFishing.remaining(p, Items.SALMON) == 0,
                            "Cancelled roll counted");
                    wear = p.getMainHandItem().getDamageValue();
                    check(wear == vanillaCost, "Cancellation changed vanilla wear");
                    cancel = false;
                    progress(p, 1, "cancelled");
                });
    }

    private enum Phase {
        CAST,
        FLOAT,
        BITE,
        REACT,
        TAKE,
        RESULT
    }

    private static void frame(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("ANGLING_FRAME name=" + name);
    }

    private void reelUntil(boolean forGift) {
        reelUntil(forGift, null);
    }

    void dinnerTrip() {
        run.inspect("set up the fishing grounds", 3, p -> {
            prepare(p);
            p.getInventory().setItem(4, ItemStack.EMPTY);
            heat(p, true);
        });
        run.step("wait for shore", 35, mc -> check(mc.player.onGround(), "Missing shore"));
    }

    void catchForDinner(Item target) {
        check(target == Items.COD || target == Items.SALMON, "Invalid recipe");
        reelUntil(false, target);
    }

    private void reelUntil(boolean forGift, Item target) {
        run.select(0);
        pose();
        run.until(
                "catch for " + (forGift ? "gift" : "supper"),
                18000,
                new java.util.function.Predicate<Minecraft>() {
                    Phase phase = Phase.CAST;
                    int time;
                    int since;
                    int iteration;
                    int before;
                    int ingredients;
                    boolean reached;

                    public boolean test(Minecraft mc) {
                        time++;
                        int elapsed = time - since;
                        check(elapsed < 1300, "Reel stalled at " + phase);
                        switch (phase) {
                            case CAST -> {
                                if (elapsed < 6) return false;
                                check(++iteration <= 28, "No suitable vanilla rolls");
                                before =
                                        server(
                                                mc,
                                                p -> {
                                                    check(
                                                            p.fishing == null
                                                                    && p.getMainHandItem()
                                                                            .is(Items.FISHING_ROD)
                                                                    && p.getOffhandItem()
                                                                            .is(item(LAMP)),
                                                            "Invalid fishing equipment");
                                                    if (target != null) ingredients = p.getInventory().countItem(target);
                                                    loot = null;
                                                    return events;
                                                });
                                click(mc);
                                phase = Phase.FLOAT;
                            }
                            case FLOAT -> {
                                if (!server(mc, AnglingField.this::castReady)) return false;
                                phase = Phase.BITE;
                            }
                            case BITE -> {
                                if (!server(mc, p -> p.fishing != null && biting(p.fishing)))
                                    return false;
                                phase = Phase.REACT;
                                if (delay == 0) {
                                    click(mc);
                                    phase = Phase.TAKE;
                                }
                            }
                            case REACT -> {
                                server(
                                        mc,
                                        p -> {
                                            var bobber = p.fishing;
                                            check(
                                                    bobber != null,
                                                    "Line disappeared during reaction");
                                            System.out.println(
                                                    "ANGLING_DIP tick="
                                                            + p.level().getGameTime()
                                                            + " sequence="
                                                            + (events + 1)
                                                            + " y="
                                                            + bobber.getY()
                                                            + " grounded="
                                                            + bobber.onGround());
                                            return true;
                                        });
                                if (elapsed < delay) return false;
                                check(
                                        server(mc, p -> p.fishing != null && biting(p.fishing)),
                                        "Missed the bite");
                                click(mc);
                                phase = Phase.TAKE;
                            }
                            case TAKE -> {
                                if (elapsed < 17) return false;
                                if (elapsed < 45 && !server(mc, p -> target == null
                                        ? pickedUp(p)
                                        : loot != target || p.getInventory().countItem(target) > ingredients))
                                    return false;
                                reached =
                                        server(
                                                mc,
                                                p -> {
                                                    check(
                                                            p.fishing == null
                                                                    && events == before + 1
                                                                    && loot != null,
                                                            "Missing real catch event");
                                                    if (target == null) return evaluate(p, forGift);
                                                    reels++;
                                                    if (loot != target) return false;
                                                    check(p.getInventory().countItem(target) == ingredients + 1
                                                            && SpringFishing.remaining(p, target) >= 297,
                                                            "Catch did not arrive with a fresh cooking window");
                                                    System.out.println("SUPPER_CATCH item=" + target + " roll=" + events);
                                                    return true;
                                                });
                                frame(mc, "catch-" + reels);
                                phase = Phase.RESULT;
                            }
                            case RESULT -> {
                                if (elapsed < 10) return false;
                                if (reached) return true;
                                phase = Phase.CAST;
                            }
                        }
                        since = time;
                        return false;
                    }
                });
    }

    private boolean pickedUp(ServerPlayer p) {
        if (loot == Items.COD)
            return p.getInventory().countItem(loot) == cod - (gifted ? 1 : 0) + 1;
        if (loot == Items.SALMON) return p.getInventory().countItem(loot) == salmon + 3;
        return true;
    }

    private boolean evaluate(ServerPlayer p, boolean forGift) {
        reels++;
        wear += vanillaCost;
        check(
                p.getMainHandItem().getDamageValue() == wear,
                "Unexpected wear beyond the vanilla event");
        if (FISH.contains(loot)) {
            expectedStat++;
            catches++;
            if (loot == Items.COD) cod++;
            if (loot == Items.SALMON) salmon++;
            if (first != null && first != loot) {
                paired = true;
                first = null;
                var effect = p.getEffect(MobEffects.WATER_BREATHING);
                check(
                        effect != null
                                && effect.getDuration() > 1730
                                && effect.getDuration() <= 1800,
                        "Missing pair effect " + effect);
            } else first = loot;
            if (loot == Items.COD || loot == Items.SALMON) {
                check(
                        SpringFishing.remaining(p, loot) >= 297,
                        "Missing fresh cooking window " + loot);
                if (!forGift) meal = loot;
            }
        }
        check(stat(p) == expectedStat, "Unexpected fishing statistic");
        progress(p, mask(), "reel-" + reels);
        check(
                p.getInventory().countItem(Items.COD) == cod - (gifted ? 1 : 0)
                        && p.getInventory().countItem(Items.SALMON) == salmon + 2,
                "Missed a natural fish " + p.getInventory().items);
        return forGift ? loot == Items.COD : meal != null && paired;
    }

    private int mask() {
        return 1 | (catches > 0 ? 6 : 0) | (paired ? 8 : 0) | (cooked ? 16 : 0) | (gifted ? 32 : 0);
    }

    static void pickup(Minecraft mc, int slot, int button) {
        mc.gameMode.handleInventoryMouseClick(
                mc.player.containerMenu.containerId, slot, button, ClickType.PICKUP, mc.player);
    }

    static int slot(Minecraft mc, Item item) {
        var inv = mc.player.getInventory();
        for (int i = 0; i < 36; i++) if (inv.getItem(i).is(item)) return i < 9 ? i + 36 : i;
        throw new IllegalStateException("No " + item + " in " + inv.items);
    }

    private void gift() {
        var friend = new SecondStage(run);
        run.inspect("step back from shore", 2, p -> p.teleportTo(8.5, 100, 2.5));
        run.step("face path", 10, mc -> mc.player.setYRot(90));
        friend.manifest(0);
        run.step(
                "move cod to hand",
                5,
                mc ->
                        mc.gameMode.handleInventoryMouseClick(
                                mc.player.containerMenu.containerId,
                                slot(mc, Items.COD),
                                2,
                                ClickType.SWAP,
                                mc.player));
        run.select(2);
        friend.target();
        friend.use();
        run.inspect(
                "paid gift",
                6,
                p -> {
                    check(
                            p.getInventory().countItem(Items.COD) == cod - 1
                                    && SpringFishing.remaining(p, Items.COD) == 0,
                            "Gift payment or cooking window lost");
                    gifted = true;
                    progress(p, mask(), "gift");
                });
        run.capture("02-gift");
        friend.recall(2);
        run.inspect("return to shore", 2, p -> p.teleportTo(8.5, 100, 6.55));
        run.step("settle", 12, mc -> check(mc.player.onGround(), "Player off the dock"));
    }

    void top() {
        run.select(1);
        run.step(
                "crouch and aim",
                5,
                mc -> {
                    mc.options.keyShift.setDown(true);
                    SecondStage.aim(mc, Vec3.atBottomCenterOf(STONE.above()));
                });
        run.until(
                "heater top",
                60,
                mc -> {
                    SecondStage.aim(mc, Vec3.atBottomCenterOf(STONE.above()));
                    return mc.hitResult instanceof BlockHitResult hit
                            && hit.getType() == HitResult.Type.BLOCK
                            && hit.getBlockPos().equals(STONE)
                            && hit.getDirection() == net.minecraft.core.Direction.UP
                            && server(mc, ServerPlayer::isShiftKeyDown);
                });
    }

    void useBowl(String key) {
        run.step("bowl " + key, 5, AnglingField::click);
        run.verifyCue(key);
    }

    private void coldMeal() {
        run.step(
                "swap lantern for raw stack",
                6,
                mc -> {
                    pickup(mc, 40, 0);
                    pickup(mc, 45, 0);
                    pickup(mc, 40, 0);
                });
        top();
        useBowl("single");
        run.step(
                "leave one fish",
                5,
                mc -> {
                    pickup(mc, 45, 1);
                    pickup(mc, 12, 0);
                });
        useBowl("needed");
        run.inspect(
                "no unearned meal",
                6,
                p -> {
                    check(
                            p.getOffhandItem().is(Items.SALMON)
                                    && p.getOffhandItem().getCount() == 1
                                    && p.getInventory().countItem(Items.SALMON) == 2,
                            "Free supper");
                    progress(p, 1, "without-catch");
                });
        run.step(
                "retrieve lantern",
                5,
                mc -> {
                    mc.options.keyShift.setDown(false);
                    pickup(mc, 40, 0);
                    pickup(mc, 45, 0);
                    pickup(mc, 12, 0);
                });
    }

    private void supper() {
        run.step(
                "separate fresh meal",
                6,
                mc -> {
                    check(
                            mc.player.getOffhandItem().is(item(LAMP))
                                    && mc.player.getInventory().getItem(35).isEmpty(),
                            "Lamp moved");
                    pickup(mc, 45, 0);
                    pickup(mc, 35, 0);
                    int source = slot(mc, meal);
                    pickup(mc, source, 0);
                    pickup(mc, 45, 1);
                    if (!mc.player.containerMenu.getCarried().isEmpty()) pickup(mc, source, 0);
                });
        top();
        useBowl("start");
        useBowl("wait");
        run.select(2);
        run.verifyCue("stop");
        run.inspect(
                "interrupted",
                5,
                p -> {
                    check(
                            SpringFishing.remaining(p, meal) > 0
                                    && p.getOffhandItem().is(meal)
                                    && p.getOffhandItem().getCount() == 1,
                            "Interruption spent the raw fish");
                    progress(p, mask(), "interrupted");
                });
        if (Boolean.getBoolean("absfield.steamInterruptions")) {
            top();
            useBowl("start");
            run.inspect("remove heat", 5, p -> heat(p, false));
            run.verifyCue("stop");
            run.capture("heat-stopped");
            run.inspect("restore heat", 5, p -> {
                check(p.getOffhandItem().is(meal) && p.getOffhandItem().getCount() == 1
                        && SpringFishing.remaining(p, meal) > 0, "Cold pot consumed the meal");
                progress(p, mask(), "cold-pot");
                heat(p, true);
            });
            top();
            useBowl("start");
            run.step("let the serving window close", 302, mc -> {});
            run.verifyCue("stop");
            run.capture("time-stopped");
            run.inspect("expired simmer", 5, p -> {
                check(p.getOffhandItem().is(meal) && p.getOffhandItem().getCount() == 1
                        && SpringFishing.remaining(p, meal) > 0, "Late pot consumed the meal");
                progress(p, mask(), "expired-pot");
            });
        }
        top();
        useBowl("start");
        run.capture("03-start");
        run.step("wait three seconds", 55, mc -> {});
        run.verifyCue("ready");
        run.capture("04-ready");
        useBowl("steam");
        run.capture("05-steam");
        run.inspect(
                "finished meal",
                3,
                p -> {
                    var result = meal == Items.COD ? Items.COOKED_COD : Items.COOKED_SALMON;
                    check(
                            p.getMainHandItem().is(Items.BOWL)
                                    && p.getMainHandItem().getCount() == 1
                                    && p.getOffhandItem().is(result)
                                    && p.getOffhandItem().getCount() == 1
                                    && SpringFishing.remaining(p, meal) == 0,
                            "Wrong meal result");
                    cooked = true;
                    progress(p, mask(), "cooked");
                });
        run.step("stand", 3, mc -> mc.options.keyShift.setDown(false));
    }

    void schedule() {
        run.inspect("build pond", 2, this::prepare);
        run.step("prepare chunks", 35, mc -> check(mc.player.onGround(), "Player not at pond"));
        run.select(0);
        dryRun(false);
        run.inspect("install heater", 4, p -> heat(p, true));
        dryRun(true);
        cancelled();
        coldMeal();
        reelUntil(true);
        gift();
        reelUntil(false);
        supper();
        run.inspect(
                "final",
                12,
                p -> {
                    check(
                            mask() == 63
                                    && stat(p) == catches
                                    && p.fishing == null
                                    && p.containerMenu.getCarried().isEmpty(),
                            "Unfinished angling trip");
                    progress(p, 63, "complete");
                    System.out.println(
                            "ANGLING_PASS reels="
                                    + reels
                                    + " fish="
                                    + catches
                                    + " cod="
                                    + cod
                                    + " salmon="
                                    + salmon
                                    + " meal="
                                    + meal
                                    + " damage="
                                    + wear
                                    + " owner="
                                    + p.getUUID());
                });
    }
}
