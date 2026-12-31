package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.block.BlossomSpringBlock;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Optional Overworld spring fishing. The fishing rod alone determines timing, damage and loot. */
public final class SpringFishing {
    private static final Map<ServerPlayer, Session> SESSIONS = new IdentityHashMap<>();
    private static final ResourceLocation LAMP = ResourceLocation.parse("absmod:cherry_blossom_lantern");
    private static final int SETTLE = 20;
    private static final int BREATH = 90 * 20;

    private record Drift(UUID hook, BlockPos spring, long since) {
        boolean matches(FishingHook floatEntity, BlockPos center) {
            return hook.equals(floatEntity.getUUID()) && spring.equals(center);
        }
    }

    private record Reel(UUID hook, BlockPos spring, Item fish, int before, long tick, boolean lantern) {}

    private static final class Session {
        final SpringCreel creel = new SpringCreel();
        @Nullable Drift drift;
        @Nullable Reel pending;
        @Nullable Simmer pot;
    }

    private static final class Simmer {
        final BlockPos center;
        final ItemStack fish;
        final ItemStack bowl;
        final int slot;
        final long start;
        boolean announced;

        Simmer(ServerPlayer player, BlockPos center, long start) {
            this.center = center.immutable();
            this.fish = player.getOffhandItem();
            this.bowl = player.getMainHandItem();
            this.slot = player.getInventory().selected;
            this.start = start;
        }

        boolean holds(ServerPlayer player, SpringCreel creel, long now) {
            return SpringCreel.heat(start, now) != SpringCreel.Heat.EXPIRED
                    && player.getInventory().selected == slot && player.getMainHandItem() == bowl
                    && bowl.is(Items.BOWL) && player.getOffhandItem() == fish && plainFish(fish)
                    && player.containerMenu == player.inventoryMenu && player.canInteractWithBlock(center.below(), 0)
                    && creel.canCook(fish.getItem(), center, now) && heated(player.serverLevel(), center);
        }
    }

    private SpringFishing() {}

    public static void forget(ServerPlayer player) { SESSIONS.remove(player); }
    public static void clear() { SESSIONS.clear(); }

    static boolean survival(ServerPlayer player) {
        return player.server.isSameThread() && player.level().dimension() == Level.OVERWORLD
                && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && player.isAlive()
                && !player.isRemoved() && !player.isChangingDimension() && !player.hasInfiniteMaterials()
                && player.connection != null && player.connection.isAcceptingMessages()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static boolean source(ServerLevel level, BlockPos water) {
        return !level.isOutsideBuildHeight(water) && level.getWorldBorder().isWithinBounds(water)
                && level.isLoaded(water) && level.getBlockState(water).is(Blocks.WATER)
                && level.getFluidState(water).isSource();
    }

    static boolean heated(ServerLevel level, BlockPos center) {
        return source(level, center) && level.getBlockState(center.below()).getBlock() instanceof BlossomSpringBlock;
    }

    @Nullable
    private static BlockPos shoreline(ServerPlayer player, FishingHook hook, @Nullable Drift drift) {
        var level = player.serverLevel();
        if (hook.getPlayerOwner() != player || hook.level() != level || !hook.isAlive()
                || hook.getHookedIn() != null || hook.distanceToSqr(player) > 32 * 32
                || player.fishing != hook || !player.getMainHandItem().is(Items.FISHING_ROD)) return null;
        var at = hook.blockPosition();
        // A biting float may touch the pool floor, dive into a second water block or rebound.
        // Keep an established cast on its surface layer. A dry snag never qualifies.
        boolean tracking = drift != null && drift.hook().equals(hook.getUUID());
        if (!source(level, at)) {
            if (hook.onGround() || !level.isEmptyBlock(at) || hook.getY() - at.getY() > (tracking ? .65 : .25)
                    || !source(level, at.below())) return null;
            at = at.below();
        } else if (tracking && at.getY() == drift.spring().getY() - 1 && source(level, at.above())) {
            at = at.above();
        }
        var center = BlossomSpringBlock.springFor(level, at, at);
        return center != null && heated(level, center) ? center.immutable() : null;
    }

    public static void tick(ServerPlayer player) {
        var session = SESSIONS.get(player);
        var hook = player.fishing;
        if (session == null && hook == null) return;
        if (!survival(player)) {
            forget(player);
            return;
        }
        long now = player.serverLevel().getGameTime();
        if (session != null) {
            settle(player, session, now);
            checkBowl(player, session, now);
        }
        var center = hook == null ? null : shoreline(player, hook, session == null ? null : session.drift);
        if (center == null) {
            if (session != null) {
                session.drift = null;
                if (session.pending == null && session.pot == null && session.creel.empty(now)) forget(player);
            }
            return;
        }
        if (session == null) session = SESSIONS.computeIfAbsent(player, ignored -> new Session());
        var drift = session.drift;
        if (drift == null || !drift.matches(hook, center) || now < drift.since()) {
            session.drift = new Drift(hook.getUUID(), center, now);
        } else if (now - drift.since() == SETTLE) {
            mark(player, "cast");
            say(player, "cast");
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .42F, 1.3F);
        }
    }

    public static void reel(ServerPlayer player, FishingHook hook, ItemStack loot) {
        if (!survival(player) || !SpringCreel.eligible(loot.getItem()) || loot.getCount() != 1) return;
        var session = SESSIONS.get(player);
        if (session == null || session.drift == null || session.pending != null) return;
        var center = shoreline(player, hook, session.drift);
        var now = player.serverLevel().getGameTime();
        if (center == null || !session.drift.matches(hook, center) || now - session.drift.since() < SETTLE) return;
        long day = Math.floorMod(player.serverLevel().getDayTime(), 24000L);
        boolean light = day >= 13000 && day < 23000
                && LAMP.equals(BuiltInRegistries.ITEM.getKey(player.getOffhandItem().getItem()));
        session.pending = new Reel(hook.getUUID(), center, loot.getItem(), total(player), now, light);
    }

    private static int total(ServerPlayer player) {
        return player.getStats().getValue(Stats.CUSTOM.get(Stats.FISH_CAUGHT));
    }

    /** The loader event precedes the vanilla cancellation check and the actual statistic. */
    private static void settle(ServerPlayer player, Session session, long now) {
        var reel = session.pending;
        if (reel == null) return;
        session.pending = null;
        if (now < reel.tick() || now - reel.tick() > 1 || total(player) != reel.before() + 1
                || player.fishing != null && reel.hook().equals(player.fishing.getUUID())) return;
        var creel = session.creel;
        boolean pair = creel.recordFish(reel.fish(), reel.spring(), now);
        mark(player, "catch");
        if (reel.lantern()) mark(player, "lantern");
        if (pair) {
            mark(player, "pair");
            var previous = player.getEffect(MobEffects.WATER_BREATHING);
            if (previous == null || previous.getAmplifier() == 0 && !previous.isInfiniteDuration()
                    && previous.getDuration() < BREATH) {
                player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, BREATH, 0, false, false, true));
            }
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .65F, 1.65F);
        }
        String status = pair ? "pair" : reel.lantern() ? "lantern" : "catch";
        say(player, status, reel.fish().getDescription(), text(reel.fish() == Items.COD
                ? "cod" : reel.fish() == Items.SALMON ? "salmon" : "other"));
    }

    private static void checkBowl(ServerPlayer player, Session session, long now) {
        var pot = session.pot;
        if (pot == null) return;
        if (!pot.holds(player, session.creel, now)) {
            session.pot = null;
            say(player, "stop");
        } else if (!pot.announced && SpringCreel.heat(pot.start, now) == SpringCreel.Heat.READY) {
            pot.announced = true;
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .75F, 1.5F);
            say(player, "ready");
        }
    }

    private static boolean plainFish(ItemStack fish) {
        return fish.getCount() == 1 && (fish.is(Items.COD) || fish.is(Items.SALMON))
                && ItemStack.isSameItemSameComponents(fish, fish.getItem().getDefaultInstance());
    }

    public static boolean cookingGesture(Player player, BlockHitResult hit) {
        var level = player.level();
        var p = hit.getBlockPos();
        var fish = player.getOffhandItem();
        return level.dimension() == Level.OVERWORLD && !player.isCreative() && !player.isSpectator()
                && player.isShiftKeyDown() && player.mayBuild() && player.getMainHandItem().is(Items.BOWL)
                && (fish.is(Items.COD) || fish.is(Items.SALMON)) && hit.getType() == HitResult.Type.BLOCK
                && hit.getDirection() == Direction.UP && level.isLoaded(p)
                && level.getBlockState(p).getBlock() instanceof BlossomSpringBlock;
    }

    public static void cook(ServerPlayer player, BlockHitResult hit) {
        if (!survival(player) || !cookingGesture(player, hit) || player.containerMenu != player.inventoryMenu) return;
        var pos = hit.getBlockPos();
        var level = player.serverLevel();
        var point = hit.getLocation();
        if (!level.mayInteract(player, pos) || !player.canInteractWithBlock(pos, 0)
                || !(player.getEyePosition().distanceTo(point) <= Math.min(8, player.blockInteractionRange()) + .05)
                || !(player.pick(Math.min(8, player.blockInteractionRange()), 1, false) instanceof BlockHitResult ray)
                || ray.getType() != HitResult.Type.BLOCK || ray.getDirection() != Direction.UP
                || !ray.getBlockPos().equals(pos)) return;
        var water = pos.above();
        var fish = player.getOffhandItem();
        if (!heated(level, water)) {
            say(player, "cold");
            return;
        }
        if (!plainFish(fish)) {
            say(player, "single");
            return;
        }
        var session = SESSIONS.get(player);
        long now = level.getGameTime();
        if (session == null || !session.creel.canCook(fish.getItem(), water, now)) {
            say(player, "needed");
            return;
        }
        var pot = session.pot;
        if (pot == null || !pot.center.equals(water) || !pot.holds(player, session.creel, now)) {
            if (!session.creel.canStart(fish.getItem(), water, now)) {
                say(player, "late");
                return;
            }
            session.pot = new Simmer(player, water, now);
            say(player, "start");
            return;
        }
        if (SpringCreel.heat(pot.start, now) == SpringCreel.Heat.WARMING) {
            say(player, "wait");
            return;
        }
        // There is exactly one ordinary raw fish. Replace only that slot, even when the pack is full.
        var meal = fish.is(Items.COD) ? Items.COOKED_COD : Items.COOKED_SALMON;
        if (!session.creel.spend(fish.getItem(), now)) return;
        session.pot = null;
        player.setItemInHand(InteractionHand.OFF_HAND, meal.getDefaultInstance());
        SpringSupper.simmered(player, water, meal, now);
        mark(player, "steam");
        say(player, "steam", meal.getDescription());
    }

    /** Called only after the existing owner, gift, daily limit and payment checks succeeded. */
    public static void afterPaidGift(ServerPlayer player) {
        if (!survival(player)) return;
        var session = SESSIONS.get(player);
        if (session == null || !session.creel.spend(Items.COD, player.serverLevel().getGameTime())) return;
        mark(player, "gift");
    }

    public static int remaining(ServerPlayer player, Item fish) {
        var session = SESSIONS.get(player);
        return session == null ? 0 : session.creel.seconds(fish, player.serverLevel().getGameTime());
    }

    public static int pairSeconds(ServerPlayer player) {
        var session = SESSIONS.get(player);
        return session == null ? 0 : session.creel.pairSeconds(player.serverLevel().getGameTime());
    }

    private static void mark(ServerPlayer player, String key) {
        BladeAdvancements.award(player, "spring_fishing/" + key);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("angling.absmod." + key, args);
    }

    private static void say(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(text(key, args), true);
    }
}
