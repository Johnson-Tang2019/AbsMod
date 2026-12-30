package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.garden.OrchardServing.Dish;
import com.abyssredemption.absmod.garden.OrchardServing.Result;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;

/** Closed JVM with real ItemStack identities and existing effect instances. No player, packet or save is created. */
public final class OrchardServingCheck {
    private static final BlockPos SPRING = new BlockPos(-17, 75, 40);
    private static final BlockPos OTHER = SPRING.east();

    private static void check(boolean ok, String explanation) {
        if (!ok) throw new AssertionError(explanation);
    }

    private static int timing(ItemStack stack) {
        int tested = 0;
        for (long start : new long[] {0, Integer.MAX_VALUE - 20L, 1L << 40, Long.MAX_VALUE - 6000}) {
            var countdown = new OrchardServing<ItemStack, BlockPos>(start);
            for (int elapsed = 0; elapsed <= 6000; ++elapsed) {
                long tick = start + elapsed;
                int expected = 300 - elapsed / 20;
                check(countdown.seconds(tick) == expected && countdown.seconds(tick) == expected,
                        "countdown or repeat query");
                var trial = new OrchardServing<ItemStack, BlockPos>(start);
                trial.begin(start, stack, Dish.CORDIAL, SPRING);
                var result = trial.finish(tick, stack, SPRING, true);
                if (elapsed == 0) {
                    check(result == null && trial.seconds(tick) == 300, "instant fake use");
                } else {
                    check(elapsed == 6000 ? result == null : new Result(Dish.CORDIAL, true).equals(result),
                            "finish boundary");
                    check(trial.seconds(tick) == 0 && !trial.drinkingInSpring(), "spent or expired basket");
                    trial.begin(tick, stack, Dish.TART, null);
                    check(trial.finish(tick + 1, stack, null, true) == null, "second serving");
                }
                tested++;
            }
        }
        return tested;
    }

    private static int spring(ItemStack stack) {
        int count = 0;
        var equal = new BlockPos(-17, 75, 40);
        BlockPos[] observations = {SPRING, equal, OTHER, null, SPRING.above(), SPRING.north()};
        for (var dish : Dish.values()) for (var start : observations) for (var middle : observations)
                for (var end : observations) {
            var trial = new OrchardServing<ItemStack, BlockPos>(0);
            trial.begin(24, stack, dish, start);
            boolean inWater = dish == Dish.CORDIAL && start != null;
            check(trial.drinkingInSpring() == inWater, "initial spring condition");
            trial.observe(stack, middle);
            inWater = inWater && start.equals(middle);
            check(trial.drinkingInSpring() == inWater, "pool changed or left");
            trial.observe(stack, start);
            check(trial.drinkingInSpring() == inWater, "leaving then returning to spring");
            var result = trial.finish(56, stack, end, true);
            check(new Result(dish, inWater && start.equals(end)).equals(result), "pool at finish");
            count++;
        }
        return count;
    }

    private static void interrupted(ItemStack stack) {
        var copy = stack.copy();
        check(stack != copy && ItemStack.matches(stack, copy), "need two identical-looking stacks");
        var trial = new OrchardServing<ItemStack, BlockPos>(100);
        trial.begin(101, stack, Dish.CORDIAL, SPRING);
        trial.observe(copy, SPRING);
        trial.observe(stack, SPRING);
        check(trial.finish(133, stack, SPRING, true) == null, "returned to original after swapping");
        trial.begin(133, stack, Dish.TART, null);
        check(trial.finish(165, copy, null, true) == null, "wrong object at finish");
        trial.begin(166, stack, Dish.CORDIAL, SPRING);
        trial.cancel();
        check(!trial.drinkingInSpring() && trial.finish(200, stack, SPRING, true) == null, "cancelled");
        trial.begin(201, stack, Dish.TART, null);
        check(trial.finish(233, stack, null, false) == null, "no consumption");
        trial.begin(234, null, Dish.TART, null);
        check(trial.finish(266, null, null, true) == null, "no object");
        trial.begin(267, stack, null, null);
        check(trial.finish(299, stack, null, true) == null, "no dish");
        check(trial.seconds(6098) == 1, "failure spent or extended the basket");
        trial.begin(6098, stack, Dish.TART, SPRING);
        check(new Result(Dish.TART, false).equals(trial.finish(6099, stack, SPRING, true)), "last usable tick");
        var late = new OrchardServing<ItemStack, BlockPos>(0);
        late.begin(5999, stack, Dish.CORDIAL, SPRING);
        check(late.finish(6000, stack, SPRING, true) == null, "timed out while drinking");
        for (long when : new long[] {-1, 99, 100, 121}) {
            var reversed = new OrchardServing<ItemStack, BlockPos>(100);
            reversed.begin(104, stack, Dish.CORDIAL, SPRING);
            check(reversed.seconds(122) > 0, "valid clock");
            check(reversed.finish(when, stack, SPRING, true) == null && reversed.seconds(123) == 0,
                    "clock reversal must permanently revoke the load");
        }
        var negative = new OrchardServing<ItemStack, BlockPos>(-1);
        check(negative.seconds(0) == 0, "negative harvest clock");
    }

    private static void separateServings(ItemStack stack) {
        var first = new OrchardServing<ItemStack, BlockPos>(0);
        var second = new OrchardServing<ItemStack, BlockPos>(0);
        var another = stack.copy();
        first.begin(10, stack, Dish.CORDIAL, SPRING);
        check(second.finish(42, stack, SPRING, true) == null, "no second user's start");
        second.begin(43, another, Dish.CORDIAL, OTHER);
        check(second.finish(75, stack, OTHER, true) == null, "spent another user's item");
        check(new Result(Dish.CORDIAL, true).equals(first.finish(75, stack, SPRING, true)), "other basket interfered");
        second.begin(76, another, Dish.TART, null);
        check(new Result(Dish.TART, false).equals(second.finish(108, another, null, true)), "other win interfered");
        check(first.seconds(110) == 0 && second.seconds(110) == 0, "both spent");
    }

    private static int protections() {
        check(OrchardServing.EFFECT_TICKS == 1800 && OrchardSeason.shouldGrant(null), "missing or wrong buff");
        int checks = 0;
        for (var type : List.of(MobEffects.DIG_SPEED, MobEffects.MOVEMENT_SPEED, MobEffects.NIGHT_VISION)) {
            for (int strength : new int[] {0, 1, 2, 255}) {
                for (int duration : new int[] {-1, 0, 1, 1799, 1800, 1801, Integer.MAX_VALUE}) {
                    var effect = new MobEffectInstance(type, duration, strength, true, false, false);
                    boolean eligible = strength == 0 && duration >= 0 && duration < 1800;
                    check(OrchardSeason.shouldGrant(effect) == eligible, "overwriting stronger or longer effect");
                    check(effect.getEffect().equals(type) && effect.getDuration() == duration
                            && effect.getAmplifier() == strength && effect.isAmbient()
                            && !effect.isVisible() && !effect.showIcon(), "inspecting modified an active effect");
                    checks++;
                }
            }
        }
        return checks;
    }

    /** Access the actual server-side receipt check without creating a player or exposing a test setter in production. */
    private static int receipts() throws ReflectiveOperationException {
        Class<?> basket = Class.forName(OrchardSeason.class.getName() + "$Basket");
        var ctor = basket.getDeclaredConstructor(long.class);
        var before = basket.getDeclaredField("before");
        var original = basket.getDeclaredField("original");
        var drink = basket.getDeclaredField("drink");
        var consumed = basket.getDeclaredMethod("consumed", ItemStack.class, ItemStack.class);
        ctor.setAccessible(true);
        before.setAccessible(true);
        original.setAccessible(true);
        drink.setAccessible(true);
        consumed.setAccessible(true);
        int checks = 0;
        for (boolean liquid : new boolean[] {false, true}) for (int amount : new int[] {1, 2, 16}) {
            var receipt = ctor.newInstance(0L);
            var item = liquid ? Items.HONEY_BOTTLE : Items.APPLE;
            var held = new ItemStack(item, amount);
            held.set(DataComponents.CUSTOM_NAME, Component.literal("Orchard"));
            var prior = held.copy();
            var wrong = new ItemStack(item, amount);
            var saved = held.copy();
            var bottle = new ItemStack(Items.GLASS_BOTTLE);
            drink.setBoolean(receipt, liquid);
            original.set(receipt, held);
            before.set(receipt, saved);
            check(!((boolean) consumed.invoke(receipt, prior, held)), "no item consumed");
            held.shrink(1);
            var remainder = liquid && amount == 1 ? bottle : held;
            check((boolean) consumed.invoke(receipt, prior, remainder), "valid consumption rejected");
            check((boolean) consumed.invoke(receipt, prior.copy(), remainder.copy()), "copied event data rejected");
            check(!((boolean) consumed.invoke(receipt, wrong, remainder)), "different prior components");
            check(!((boolean) consumed.invoke(receipt, prior, prior)), "restored the original count");
            check(!((boolean) consumed.invoke(receipt, prior, new ItemStack(Items.GLASS_BOTTLE, 2))),
                    "duplicated bottle");
            check(!((boolean) consumed.invoke(receipt, prior, new ItemStack(Items.BOWL))), "foreign remainder");
            var badResult = amount == 1 ? (liquid ? ItemStack.EMPTY : bottle) : new ItemStack(item, amount - 1);
            check(!((boolean) consumed.invoke(receipt, prior, badResult)), "missing or unexpected container or name");
            check(ItemStack.matches(saved, prior) && held.getCount() == amount - 1, "receipt mutated event data");
            original.set(receipt, null);
            check(!((boolean) consumed.invoke(receipt, prior, remainder)), "missing original");
            original.set(receipt, held);
            before.set(receipt, null);
            check(!((boolean) consumed.invoke(receipt, prior, remainder)), "missing snapshot");
            checks += 11;
        }
        return checks;
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var item = new ItemStack(Items.APPLE, 2);
        interrupted(item);
        separateServings(item);
        System.out.println("ORCHARD_SERVING_OK clocks=" + timing(item) + " springRoutes=" + spring(item)
                + " effects=" + protections() + " receipts=" + receipts() + " baskets=2");
    }
}
