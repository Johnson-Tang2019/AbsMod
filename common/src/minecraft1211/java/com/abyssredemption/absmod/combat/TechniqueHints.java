package com.abyssredemption.absmod.combat;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.combat.TechniqueRecords.Snapshot;
import com.abyssredemption.absmod.growth.WeaponPaths;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Read just the owner's scores and carried weapon types when an encore entry is pinned. */
public final class TechniqueHints {
    private TechniqueHints() {}

    private static Component text(String key, Object... args) {
        return Component.translatable("pin.absmod.hint." + key, args);
    }

    private static String key(Role role) { return role.name().toLowerCase(Locale.ROOT); }

    @Nullable
    private static Role role(ItemStack stack) {
        var path = WeaponPaths.identify(stack);
        return path == null ? null : path.role();
    }

    private static EnumSet<Role> carried(ServerPlayer player, boolean gunAvailable) {
        var roles = EnumSet.noneOf(Role.class);
        for (var stack : player.getInventory().items) {
            if (stack.isEmpty()) continue;
            var role = role(stack);
            if (role != null) roles.add(role);
        }
        var other = role(player.getOffhandItem());
        if (other != null) roles.add(other);
        if (!gunAvailable) roles.remove(Role.GUN);
        return roles;
    }

    private static Component instruction(@Nullable Role held, Role next, boolean challenge) {
        String action = next != held ? "hold." : challenge ? "encore.goal." : "trial.";
        return text(action + key(next));
    }

    private static Role prefer(Set<Role> choices, @Nullable Role held) {
        return held != null && choices.contains(held) ? held : choices.iterator().next();
    }

    private static Component repeat(Snapshot book, EnumSet<Role> have, @Nullable Role held) {
        // A historical advancement is not a recorded result. Any two new results in the same role work.
        var previous = EnumSet.noneOf(Role.class);
        for (var role : Role.values()) {
            if (book.score(role).count() > 0 && (role != Role.GUN || book.gunAvailable())) previous.add(role);
        }
        var equipped = have.clone();
        equipped.retainAll(previous);
        if (!equipped.isEmpty()) return instruction(held, prefer(equipped, held), false);
        if (!previous.isEmpty()) return instruction(held, previous.iterator().next(), false);
        return have.isEmpty() ? text("encore.twice") : instruction(held, prefer(have, held), false);
    }

    private static Component relay(Snapshot book, EnumSet<Role> have, @Nullable Role held) {
        int done = book.active().size();
        if (done == 0) {
            if (have.size() < 3) return text("encore.pack");
            return instruction(held, prefer(have, held), false);
        }
        if (book.remainingTicks() == 0) return text("encore.final", done);
        have.removeAll(book.active());
        if (have.isEmpty()) {
            // A missing weapon can always be one of the three built-in paths.
            have = EnumSet.of(Role.BLADE, Role.BOW, Role.STAFF);
            have.removeAll(book.active());
        }
        var next = prefer(have, held);
        int seconds = (book.remainingTicks() + 19) / 20;
        var action = text((next == held ? "encore.do." : "encore.take.") + key(next));
        return text("encore.clock", done, seconds, action);
    }

    public static Component hint(ServerPlayer player, String entry) {
        if (player.level().dimension() == CherryArena.DIMENSION) return text("travel.arena");
        if (!TechniqueTrials.participant(player)) return text("mode");
        var book = TechniqueRecords.snapshot(player);
        if (!book.available()) return text("encore.unavailable");
        var held = role(player.getMainHandItem());
        return switch (entry) {
            case "technique_encore.start" -> {
                var have = carried(player, book.gunAvailable());
                yield have.isEmpty() ? text("encore.start") : instruction(held, prefer(have, held), false);
            }
            case "technique_encore.repeat" -> repeat(book, carried(player, book.gunAvailable()), held);
            case "technique_encore.blade" -> instruction(held, Role.BLADE, true);
            case "technique_encore.bow" -> instruction(held, Role.BOW, true);
            case "technique_encore.staff" -> instruction(held, Role.STAFF, true);
            case "technique_encore.relay" -> relay(book, carried(player, book.gunAvailable()), held);
            default -> text("guide");
        };
    }
}
