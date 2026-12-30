package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.block.BlossomSpringBlock;
import com.abyssredemption.absmod.block.CherryPollination;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.Map;
import java.util.IdentityHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/** A taste of the harvest stays with the gardener, not the stack they put in a chest. */
public final class OrchardSeason {
    private static final ResourceLocation CORDIAL = ResourceLocation.fromNamespaceAndPath("absmod", "dew_cherry_cordial");
    private static final ResourceLocation TART = ResourceLocation.fromNamespaceAndPath("absmod", "cherry_tart");
    private static final Map<ServerPlayer, Basket> ACTIVE = new IdentityHashMap<>();

    private static final class Basket {
        private final OrchardServing<ItemStack, BlockPos> serving;
        private ItemStack original;
        private ItemStack before;
        private boolean drink;

        Basket(long tick) {
            serving = new OrchardServing<>(tick);
        }

        void stop() {
            serving.cancel();
            original = null;
            before = null;
        }

        boolean consumed(ItemStack prior, ItemStack remainder) {
            if (original == null || before == null || !ItemStack.matches(before, prior)
                    || before.getCount() != original.getCount() + 1) return false;
            if (before.getCount() == 1) return drink ? remainder.is(Items.GLASS_BOTTLE)
                    && remainder.getCount() == 1 : remainder.isEmpty();
            return ItemStack.matches(original, remainder) && ItemStack.isSameItemSameComponents(before, remainder);
        }
    }

    private OrchardSeason() {}

    private static long now(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    private static boolean present(ServerPlayer player) {
        return player.isAlive() && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && player.level().dimension() == Level.OVERWORLD && player.connection != null
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static void mark(ServerPlayer player, String key) {
        BladeAdvancements.award(player, "orchard/" + key);
    }

    public static boolean completed(ServerPlayer player, String key) {
        var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/orchard/" + key);
        var goal = player.server.getAdvancements().get(id);
        return goal != null && player.getAdvancements().getOrStartProgress(goal).isDone();
    }

    public static void garden(ServerPlayer player, CherryPollination.Action action, BlockPos source, BlockPos target) {
        if (!present(player)) return;
        switch (action) {
            case COLLECT -> mark(player, "gather");
            case POLLINATE -> mark(player, "pair");
            case HARVEST -> {
                ACTIVE.put(player, new Basket(now(player)));
                // Only the first pick needs the tutorial. Subsequent harvests just refresh the action bar.
                if (!completed(player, "pick"))
                    player.displayClientMessage(Component.translatable("orchard.absmod.basket.ready"), false);
                mark(player, "pick");
            }
        }
    }

    public static int secondsLeft(ServerPlayer player) {
        var basket = current(player);
        return basket == null ? 0 : basket.serving.seconds(now(player));
    }

    private static Basket current(ServerPlayer player) {
        var basket = ACTIVE.get(player);
        if (basket == null) return null;
        if (!present(player) || basket.serving.seconds(now(player)) == 0) {
            ACTIVE.remove(player);
            return null;
        }
        return basket;
    }

    private static BlockPos pool(ServerPlayer player) {
        var level = player.level();
        if (!level.isLoaded(player.blockPosition())) return null;
        var water = BlossomSpringBlock.waterAt(player);
        if (water == null) return null;
        // The spring search touches at most four chunks. Do not load neighbours for a drink.
        if (!level.isLoaded(water.offset(-1, 0, -1)) || !level.isLoaded(water.offset(-1, 0, 1))
                || !level.isLoaded(water.offset(1, 0, -1)) || !level.isLoaded(water.offset(1, 0, 1))) return null;
        return BlossomSpringBlock.springFor(level, water, water);
    }

    /** Record the actual held stack after the player starts using it. No extra bottle or food is created. */
    public static void begin(ServerPlayer player, ItemStack item) {
        var basket = current(player);
        if (basket == null) return;
        basket.stop();
        if (item.isEmpty() || item != player.getMainHandItem() && item != player.getOffhandItem()) return;
        var itemId = BuiltInRegistries.ITEM.getKey(item.getItem());
        boolean drink = itemId.equals(CORDIAL);
        if (!drink && !itemId.equals(TART)) return;
        basket.original = item;
        basket.before = item.copy();
        basket.drink = drink;
        basket.serving.begin(now(player), item, drink ? OrchardServing.Dish.CORDIAL : OrchardServing.Dish.TART,
                drink ? pool(player) : null);
    }

    public static void tick(ServerPlayer player) {
        var basket = current(player);
        if (basket == null || basket.original == null) return;
        if (player.getUseItem() != basket.original) basket.stop();
        else if (basket.serving.drinkingInSpring()) basket.serving.observe(basket.original, pool(player));
    }

    public static void stop(ServerPlayer player) {
        var basket = ACTIVE.get(player);
        if (basket != null) basket.stop();
    }

    public static void finish(ServerPlayer player, ItemStack prior, ItemStack remainder) {
        var basket = current(player);
        if (basket == null || basket.original == null) return;
        var result = basket.serving.finish(now(player), player.getUseItem(),
                basket.serving.drinkingInSpring() ? pool(player) : null,
                player.isUsingItem() && basket.consumed(prior, remainder));
        basket.stop();
        if (result == null) return;
        ACTIVE.remove(player);
        boolean drink = result.dish() == OrchardServing.Dish.CORDIAL;
        String key = drink ? "cordial" : "tart";
        mark(player, key);
        grant(player, drink ? MobEffects.DIG_SPEED : MobEffects.MOVEMENT_SPEED);
        if (result.spring()) {
            mark(player, "spring");
            grant(player, MobEffects.NIGHT_VISION);
            key = "spring";
        }
        player.displayClientMessage(Component.translatable("orchard.absmod.basket." + key), true);
    }

    static boolean shouldGrant(@javax.annotation.Nullable MobEffectInstance current) {
        return current == null || current.getAmplifier() == 0 && !current.isInfiniteDuration()
                && current.getDuration() < OrchardServing.EFFECT_TICKS;
    }

    private static void grant(ServerPlayer player, Holder<MobEffect> type) {
        if (!shouldGrant(player.getEffect(type))) return;
        player.addEffect(new MobEffectInstance(type, OrchardServing.EFFECT_TICKS, 0, false, false, true));
    }

    public static void forget(ServerPlayer player) { ACTIVE.remove(player); }
    public static void clear() { ACTIVE.clear(); }
}
