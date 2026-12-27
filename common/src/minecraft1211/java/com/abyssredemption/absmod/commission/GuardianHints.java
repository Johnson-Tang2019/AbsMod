package com.abyssredemption.absmod.commission;

import static com.abyssredemption.absmod.commission.JourneyHints.has;
import static com.abyssredemption.absmod.commission.JourneyHints.item;
import static com.abyssredemption.absmod.commission.JourneyHints.text;

import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.MoonveilRitual;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.landmark.Landmark;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/** A trophy activation needs the original personal victory. Only a solo review counts towards the realm totals. */
final class GuardianHints {
    private GuardianHints() {}

    static Component echo(ServerPlayer player, Landmark site) {
        if (player.level().dimension() != Level.OVERWORLD) return text("travel.overworld");
        var kind = site.guardian();
        if (!JourneyLog.earned(player, kind.advancement())) return text("echo.win." + kind.id());
        var trophy = item(kind.trophy());
        if (!has(player, trophy)) return text("echo.bring." + kind.id());
        if (player.getCooldowns().isOnCooldown(trophy)) return text("echo.wait");
        boolean occupied = switch (kind) {
            case BELL_HARE -> {
                var boost = player.getEffect(MobEffects.JUMP);
                yield boost != null && boost.getAmplifier() >= 1;
            }
            case DEW_CRANE -> player.hasEffect(MobEffects.SLOW_FALLING);
            case SPRING_FOX -> player.hasEffect(MobEffects.WATER_BREATHING);
            case MOONVEIL_HART -> player.hasEffect(MobEffects.ABSORPTION);
            default -> false;
        };
        return occupied ? text("echo.active") : text("echo." + site.getSerializedName());
    }

    static Component collection(ServerPlayer player) {
        Landmark next = null;
        int priority = -1;
        for (var site : Landmark.values()) {
            if (JourneyLog.earned(player, "echoes/" + site.getSerializedName())) continue;
            var kind = site.guardian();
            var trophy = item(kind.trophy());
            int rank = !JourneyLog.earned(player, kind.advancement()) ? 0
                    : player.getMainHandItem().is(trophy) ? 3 : has(player, trophy) ? 2 : 1;
            if (rank > priority) {
                next = site;
                priority = rank;
            }
        }
        if (next != null) return echo(player, next);
        var bag = player.getInventory();
        return text(bag.getFreeSlot() < 0 && bag.getSlotWithRemainingSpace(Items.ECHO_SHARD.getDefaultInstance()) < 0
                ? "echo.space" : "echo.claim");
    }

    static Component duel(ServerPlayer player, String key) {
        boolean repeat = key.equals("review.again");
        GuardianKind next = null;
        int priority = -1;
        for (var kind : GuardianKind.values()) {
            int rank = preference(player, kind);
            if (repeat && GuardianReviews.snapshot(player, kind).wins() > 0) rank += 8;
            if (rank > priority) {
                next = kind;
                priority = rank;
            }
        }
        return next == null ? text("guide") : action(player, next, key.equals("review.clean"));
    }

    static Component region(ServerPlayer player, ResourceKey<Level> realm) {
        int done = 0, total = 0;
        GuardianKind next = null;
        for (var kind : GuardianKind.values()) {
            if (kind.dimension() != realm) continue;
            total++;
            if (GuardianReviews.snapshot(player, kind).wins() > 0) done++;
            else if (next == null || preference(player, kind) > preference(player, next)) next = kind;
        }
        return text("review.count", done, total, next == null ? text("guide") : action(player, next, false));
    }

    private static int preference(ServerPlayer player, GuardianKind kind) {
        return (kind.dimension() == player.level().dimension() ? 4 : 0)
                + (player.getOffhandItem().is(kind.offering()) ? 2 : has(player, kind.offering()) ? 1 : 0);
    }

    private static Component action(ServerPlayer player, GuardianKind kind, boolean clean) {
        if (player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL) return text("review.mode");
        if (player.level().getDifficulty() == Difficulty.PEACEFUL) return text("review.peaceful");
        if (player.level().dimension() != kind.dimension()) {
            if (kind.dimension() == Level.OVERWORLD) return text("travel.overworld");
            return text(kind.dimension() == Level.NETHER ? "travel.nether" : "travel.end");
        }
        // A weapon in hand may mean combat. Do not advise putting it away, or guess a fight's outcome.
        if (WeaponPaths.identify(player.getMainHandItem()) != null)
            return clean ? text("review.clean") : text("review.solo", kind.rankLabel());
        if (!MoonveilRitual.isCrystal(player.getMainHandItem())) return text("review.crystal");
        if (!player.getOffhandItem().is(kind.offering())) return text("offering." + kind.id());
        long time = Math.floorMod(player.level().getDayTime(), 24_000L);
        if (kind.isHart() && (time < 13_000 || time >= 23_000)) return text("review.night");
        return text("altar." + kind.id());
    }
}
