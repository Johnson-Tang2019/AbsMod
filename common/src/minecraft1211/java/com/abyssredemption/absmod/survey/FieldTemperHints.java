package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.survey.FieldTemper.Ore;
import com.abyssredemption.absmod.survey.FieldTemper.Snapshot;
import java.util.HashSet;
import java.util.Locale;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Advice for one pinned stamp. Earned stamps never substitute for the steps of the current attempt. */
public final class FieldTemperHints {
    private FieldTemperHints() {}

    private static Component text(String key, Object... args) {
        return Component.translatable("pin.absmod.hint." + key, args);
    }

    private static Component field(String key, Object... args) {
        return text("field_temper." + key, args);
    }

    /** Count all identities, but only main inventory slots can carry a weapon while using the guide and lens. */
    @Nullable
    private static Component missingWeapon(ServerPlayer player) {
        var inventory = player.getInventory();
        var seen = new HashSet<UUID>();
        var duplicates = new HashSet<UUID>();
        var usable = new HashSet<UUID>();
        boolean weapon = false;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.isEmpty()) continue;
            var record = stack.get(WeaponMastery.COMPONENT);
            if (record != null && !seen.add(record.id())) duplicates.add(record.id());
            if (slot >= inventory.items.size() || !WeaponMastery.supports(stack)) continue;
            weapon = true;
            if (record == null) continue;
            var progress = record.progress();
            if (progress.rank() >= 1 && progress.rank() <= WeaponPaths.MAX_RANK
                    && progress.art() >= 1 && progress.art() <= WeaponPaths.ARTS) usable.add(record.id());
        }
        if (!usable.isEmpty()) return duplicates.containsAll(usable) ? field("duplicate") : null;
        if (WeaponMastery.read(player.getOffhandItem()).rank() > 0) return field("stow");
        return field(weapon ? "temper" : "weapon");
    }

    @Nullable
    private static Component missingPick(ServerPlayer player, Ore ore) {
        var target = switch (ore) {
            case OPAL -> VeinSurvey.Target.OPAL;
            case SILVER -> VeinSurvey.Target.EMBER;
            case TIDE -> VeinSurvey.Target.TIDE;
        };
        var state = BuiltInRegistries.BLOCK.get(Petalweaver.id(target.id())).defaultBlockState();
        if (player.getOffhandItem().isCorrectToolForDrops(state)) return null;
        for (var stack : player.getInventory().items) if (stack.isCorrectToolForDrops(state)) return null;
        return text(ore == Ore.TIDE ? "ore.diamond" : "ore.iron");
    }

    private static Component prepare(ServerPlayer player, Ore ore) {
        var missing = missingWeapon(player);
        if (missing != null) return missing;
        var offhand = player.getOffhandItem();
        if (!(offhand.getItem() instanceof VeinLensItem)
                && player.getInventory().items.stream().noneMatch(stack -> stack.getItem() instanceof VeinLensItem))
            return SurveyHints.hint(player, "survey.signal");
        var pick = missingPick(player, ore);
        if (pick != null) return pick;
        if (!(player.getMainHandItem().getItem() instanceof FieldGuideItem)) return field("guide");
        if (!(offhand.getItem() instanceof VeinLensItem)) return field("lens");
        if (player.isUsingItem()) return field("release");
        return field("start");
    }

    private static Component defeat(ServerPlayer player, Snapshot attempt) {
        if (!attempt.inRange()) return field("near", FieldTemper.HUNT_RADIUS, FieldTemper.HUNT_HEIGHT);
        if (!attempt.holdingWeapon()) {
            var missing = missingWeapon(player);
            return missing != null ? missing : field("hold");
        }
        var held = WeaponPaths.identify(player.getMainHandItem());
        return held == null ? field("hold") : field("defeat." + held.role().name().toLowerCase(Locale.ROOT));
    }

    private static Component finish(ServerPlayer player, Snapshot attempt) {
        if (!attempt.inRange()) return field("return", FieldTemper.RETURN_RADIUS);
        if (!attempt.holdingWeapon()) {
            var role = attempt.role();
            return role == null ? field("hold") : field("return." + role.name().toLowerCase(Locale.ROOT));
        }
        if (!attempt.holdingLens()) return field("lens");
        if (player.isUsingItem() || WeaponPaths.busy(player)) return field("release");
        if (!player.onGround() || player.isPassenger() || player.isSleeping()) return field("land");
        if (attempt.settleTicks() > 0) return field("steady", FieldTemper.SETTLE_TICKS - attempt.settleTicks());
        return field("sneak", FieldTemper.SETTLE_TICKS / 20);
    }

    public static Component hint(ServerPlayer player, String key) {
        if (!Expedition.eligible(player)) return text("mode");
        if (player.level().dimension() == CherryArena.DIMENSION) return text("travel.arena");
        var here = Ore.here(player);
        var target = switch (key) {
            case "field_temper.sample", "field_temper.defeat", "field_temper.complete" ->
                    here == null ? Ore.OPAL : here;
            case "field_temper.overworld" -> Ore.OPAL;
            case "field_temper.nether" -> Ore.SILVER;
            case "field_temper.end" -> Ore.TIDE;
            default -> null;
        };
        if (target == null) return text("guide");
        var attempt = FieldTemper.snapshot(player);
        if (here != target) return attempt == null ? text("travel." + target.realm) : field("change." + target.realm);
        if (attempt == null) return prepare(player, target);
        return switch (attempt.phase()) {
            case SEARCH -> SurveyHints.hint(player, target.discovery.replace('/', '.'));
            case DEFEAT -> defeat(player, attempt);
            case RETURN -> finish(player, attempt);
        };
    }
}
