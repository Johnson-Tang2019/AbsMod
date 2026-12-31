package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.garden.SupperOrder.Food;
import com.abyssredemption.absmod.spirit.BladeAdvancements;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * Temporary dining windows belong to a player. Only vanilla advancement criteria survive logout.
 */
public final class SpringSupper {
    private static final ResourceLocation LANTERN = id("cherry_blossom_lantern");
    private static final ResourceLocation TEA = id("blossom_tea");
    private static final ResourceLocation CORDIAL = id("dew_cherry_cordial");
    private static final ResourceLocation MENU = id("progression/spring_supper/menu");
    public static final List<String> PAIRS =
            List.of("cod_tea", "cod_cordial", "salmon_tea", "salmon_cordial");
    private static final Map<ServerPlayer, Plate> ACTIVE = new IdentityHashMap<>();

    public record Status(
            boolean cod,
            boolean drink,
            int seconds,
            boolean cat,
            boolean near,
            boolean seated,
            boolean sameNight,
            boolean light) {}

    private static final class Plate {
        final BlockPos spring;
        final SupperOrder<ItemStack> order;
        ItemStack held, before;

        Plate(Food type, BlockPos spring, long now) {
            this.spring = spring.immutable();
            order = new SupperOrder<>(type, now);
        }

        void cancel() {
            order.cancel();
            held = before = null;
        }

        boolean consumed(ItemStack prior, ItemStack remainder) {
            if (held == null
                    || before == null
                    || !ItemStack.matches(before, prior)
                    || before.getCount() != held.getCount() + 1) return false;
            if (before.getCount() > 1)
                return ItemStack.matches(held, remainder)
                        && ItemStack.isSameItemSameComponents(before, remainder);
            return order.readyForDrink()
                    ? remainder.is(Items.GLASS_BOTTLE) && remainder.getCount() == 1
                    : remainder.isEmpty();
        }

        boolean near(ServerPlayer p) {
            return spring.distToCenterSqr(p.position()) <= 36.0
                    && SpringFishing.heated(p.serverLevel(), spring);
        }

        long night(ServerPlayer p) {
            long day = p.serverLevel().getDayTime();
            long time = Math.floorMod(day, 24000L);
            return time >= 13000 && time < 23000 ? Math.floorDiv(day, 24000L) : -1;
        }

        boolean holdingLight(ServerPlayer p) {
            return LANTERN.equals(BuiltInRegistries.ITEM.getKey(p.getOffhandItem().getItem()));
        }

        long light(ServerPlayer p) {
            return holdingLight(p) && near(p) ? night(p) : -1;
        }
    }

    private SpringSupper() {}

    private static ResourceLocation id(String key) {
        return ResourceLocation.fromNamespaceAndPath("absmod", key);
    }

    @Nullable
    private static Food food(ItemStack item) {
        if (item.is(Items.COOKED_COD)) return Food.COD;
        if (item.is(Items.COOKED_SALMON)) return Food.SALMON;
        var key = BuiltInRegistries.ITEM.getKey(item.getItem());
        if (TEA.equals(key)) return Food.TEA;
        if (CORDIAL.equals(key)) return Food.CORDIAL;
        return null;
    }

    @Nullable
    private static Plate current(ServerPlayer p) {
        var plate = ACTIVE.get(p);
        if (plate == null) return null;
        if (!SpringFishing.survival(p) || plate.order.seconds(p.serverLevel().getGameTime()) == 0) {
            forget(p);
            return null;
        }
        return plate;
    }

    public static void forget(ServerPlayer p) {
        ACTIVE.remove(p);
    }

    public static void clear() {
        ACTIVE.clear();
    }

    static void simmered(ServerPlayer p, BlockPos spring, Item meal, long now) {
        boolean firstTime = !ACTIVE.containsKey(p) && !completed(p, "meal");
        ACTIVE.put(p, new Plate(meal == Items.COOKED_COD ? Food.COD : Food.SALMON, spring, now));
        if (firstTime) p.displayClientMessage(text("serve"), false);
    }

    public static void begin(ServerPlayer p, ItemStack stack) {
        var plate = current(p);
        if (plate == null) return;
        plate.cancel();
        if (stack.isEmpty() || stack != p.getMainHandItem() && stack != p.getOffhandItem()) return;
        if (!plate.order.begin(p.serverLevel().getGameTime(), food(stack), stack)) return;
        plate.held = stack;
        plate.before = stack.copy();
    }

    public static void tick(ServerPlayer p) {
        var plate = current(p);
        if (plate != null && plate.held != null && p.getUseItem() != plate.held) plate.cancel();
    }

    public static void stop(ServerPlayer p) {
        var plate = ACTIVE.get(p);
        if (plate != null) plate.cancel();
    }

    @Nullable
    private static Cat companion(ServerPlayer p, UUID selected) {
        if (selected != null)
            return p.serverLevel().getEntity(selected) instanceof Cat cat && seated(cat, p)
                    ? cat
                    : null;
        return p
                .serverLevel()
                .getEntitiesOfClass(Cat.class, p.getBoundingBox().inflate(4), cat -> seated(cat, p))
                .stream()
                .min(
                        Comparator.comparingDouble((Cat cat) -> p.distanceToSqr(cat))
                                .thenComparing(Cat::getUUID))
                .orElse(null);
    }

    private static boolean seated(Cat cat, ServerPlayer p) {
        return cat.isAlive()
                && cat.isTame()
                && cat.isOwnedBy(p)
                && cat.isOrderedToSit()
                && cat.isInSittingPose()
                && p.distanceToSqr(cat) <= 16;
    }

    public static void finish(ServerPlayer p, ItemStack prior, ItemStack remainder) {
        var plate = current(p);
        if (plate == null || plate.held == null) return;
        boolean paid = p.isUsingItem() && plate.consumed(prior, remainder);
        Cat cat = paid ? companion(p, plate.order.diner()) : null;
        var result =
                plate.order.finish(
                        p.serverLevel().getGameTime(),
                        p.getUseItem(),
                        paid,
                        plate.light(p),
                        cat == null ? null : cat.getUUID());
        plate.cancel();
        if (result == null) return;
        if (result.combination() == null) {
            mark(p, "meal");
            p.displayClientMessage(text(cat == null ? "drink" : "drink_cat"), true);
            return;
        }

        // Retire the serving before any event from advancements, effects or sounds can re-enter.
        forget(p);
        boolean tea = result.food() == Food.TEA;
        mark(p, tea ? "tea" : "cordial");
        if (result.lantern()) mark(p, "lantern");
        if (result.cat() && cat != null) {
            mark(p, "cat");
            p.playNotifySound(SoundEvents.CAT_PURR, SoundSource.NEUTRAL, .7F, 1F);
        }
        var menu = p.server.getAdvancements().get(MENU);
        if (menu != null && menu.value().criteria().containsKey(result.combination()))
            p.getAdvancements().award(menu, result.combination());
        grant(p, tea ? MobEffects.FIRE_RESISTANCE : MobEffects.DOLPHINS_GRACE);
        p.displayClientMessage(
                text(tea ? "tea" : "cordial", Integer.bitCount(combinations(p))), true);
    }

    private static void grant(ServerPlayer p, Holder<MobEffect> effect) {
        var prior = p.getEffect(effect);
        if (prior == null
                || prior.getAmplifier() == 0
                        && !prior.isInfiniteDuration()
                        && prior.getDuration() < SupperOrder.EFFECT_TICKS)
            p.addEffect(
                    new MobEffectInstance(effect, SupperOrder.EFFECT_TICKS, 0, false, false, true));
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("supper.absmod." + key, args);
    }

    private static void mark(ServerPlayer p, String name) {
        BladeAdvancements.award(p, "spring_supper/" + name);
    }

    public static boolean completed(ServerPlayer p, String name) {
        var node = p.server.getAdvancements().get(id("progression/spring_supper/" + name));
        return node != null && p.getAdvancements().getOrStartProgress(node).isDone();
    }

    public static int combinations(ServerPlayer p) {
        var node = p.server.getAdvancements().get(MENU);
        if (node == null) return 0;
        var progress = p.getAdvancements().getOrStartProgress(node);
        int mask = 0;
        for (int i = 0; i < PAIRS.size(); ++i) {
            var check = progress.getCriterion(PAIRS.get(i));
            if (check != null && check.isDone()) mask |= 1 << i;
        }
        return mask;
    }

    @Nullable
    public static Status status(ServerPlayer p) {
        var plate = current(p);
        if (plate == null) return null;
        return new Status(
                plate.order.fish() == Food.COD,
                plate.order.readyForDrink(),
                plate.order.seconds(p.serverLevel().getGameTime()),
                plate.order.diner() != null,
                plate.near(p),
                plate.order.diner() != null && companion(p, plate.order.diner()) != null,
                plate.order.sameNight(plate.night(p)),
                plate.holdingLight(p));
    }
}
