package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.survey.GeologyNotes.Ore;
import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/** A personal, repeatable route. Only existing harvest, solo combat and completed meal transactions advance it. */
public final class Homecoming {
    private Homecoming() {}

    public record Snapshot(int stage, int completions, long bestTicks, long lastTicks, long elapsedTicks,
                           @Nullable UUID weapon, @Nullable Role role, boolean available) {}

    private static long now(ServerPlayer player) { return player.server.overworld().getGameTime(); }

    private static boolean eligible(ServerPlayer player) {
        return player.level().dimension() == Level.OVERWORLD && player.server.isSameThread()
                && player.isAlive() && !player.isRemoved() && !player.isChangingDimension()
                && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && player.connection != null && player.connection.isAcceptingMessages()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static void tell(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(Component.translatable("homecoming.absmod." + key, args));
    }

    public static String seconds(long ticks) {
        long time = Math.max(0, ticks);
        return String.format(Locale.ROOT, "%d.%02d", time / 20, time % 20 * 5);
    }

    @Nullable
    private static HomecomingLedger read(ServerPlayer player, long time) {
        return HomecomingLedger.read(player.getPersistentData(), player.getUUID(), time);
    }

    public static Snapshot snapshot(ServerPlayer player) {
        long time = now(player);
        var trip = read(player, time);
        if (trip == null) return new Snapshot(0, 0, 0, 0, 0, null, null, false);
        return new Snapshot(trip.stage(), trip.completions(), trip.best(), trip.last(),
                trip.stage() == 0 ? 0 : time - trip.started(), trip.weapon(), trip.role(), true);
    }

    /** Include armor and offhand in the duplicate check. Neither a copy nor a ghost blade proves custody. */
    private static int locate(ServerPlayer player, UUID id) {
        int found = -1;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var item = inventory.getItem(i);
            var mark = item.get(WeaponMastery.COMPONENT);
            if (mark == null || !mark.id().equals(id)) continue;
            if (found >= 0 || item.getCount() != 1) return -2;
            found = i;
        }
        return found < Inventory.INVENTORY_SIZE || found == Inventory.SLOT_OFFHAND ? found : -1;
    }

    /** Read-only location. -1 absent, -2 ambiguous, 0..35 inventory, 40 offhand. */
    public static int slot(ServerPlayer player) {
        var trip = read(player, now(player));
        return trip == null || trip.weapon() == null ? -1 : locate(player, trip.weapon());
    }

    /** User-facing locations count hotbar and backpack slots separately in both the journal and pinned hint. */
    public static Component inventoryLabel(int slot) {
        int hotbar = Inventory.getSelectionSize();
        return slot < hotbar ? Component.translatable("homecoming.absmod.ui.hotbar", slot + 1)
                : Component.translatable("homecoming.absmod.ui.bag", slot - hotbar + 1);
    }

    public static boolean ready(ServerPlayer player, ItemStack stack) {
        var mark = stack.get(WeaponMastery.COMPONENT);
        if (mark == null) return false;
        int slot = locate(player, mark.id());
        return slot >= 0 && player.getInventory().getItem(slot) == stack && MineralSteps.original(player, stack);
    }

    /** Geology has checked the pre-wear tool, natural flag, registry key, dimension and loaded chunk. */
    static void mined(ServerPlayer player, Ore ore) {
        if ((ore != Ore.STONE && ore != Ore.DEEP) || !eligible(player)) return;
        var stack = player.getOffhandItem();
        var path = WeaponPaths.identify(stack);
        if (path == null) return;
        long time = now(player);
        var trip = read(player, time);
        if (trip == null) {
            tell(player, "protected");
            return;
        }
        if (trip.stage() == 2) return;
        if (!ready(player, stack)) {
            tell(player, "invalid");
            return;
        }
        var id = stack.get(WeaponMastery.COMPONENT).id();
        if (id.equals(trip.weapon())) return;
        var next = trip.sample(id, path.role(), time, player.isShiftKeyDown());
        if (trip == next) {
            tell(player, "other");
            return;
        }
        if (!trip.replace(player.getPersistentData(), player.getUUID(), time, next)) return;
        BladeAdvancements.award(player, "homecoming/sample");
        if (ore == Ore.DEEP) BladeAdvancements.award(player, "homecoming/deep");
        tell(player, trip.stage() == 0 ? "started" : "restarted", stack.getHoverName());
    }

    /** The altar needs both hands, so the sampled weapon may be in any ordinary inventory slot. */
    @Nullable
    public static Duel summoned(ServerPlayer player, GuardianEncounter guardian) {
        if (!eligible(player) || player.level() != guardian.level() || guardian.kind().dimension() != Level.OVERWORLD)
            return null;
        var trip = read(player, now(player));
        if (trip == null || trip.stage() != 1) return null;
        int index = locate(player, trip.weapon());
        if (index >= 0) {
            var stack = player.getInventory().getItem(index);
            if (MineralSteps.original(player, stack) && WeaponPaths.identify(stack).role() == trip.role())
                return new Duel(player, trip.round());
        }
        tell(player, "absent");
        return null;
    }

    /** Lives on exactly one encounter. Only the existing solo result can validate this ticket. */
    public static final class Duel {
        private final WeakReference<ServerPlayer> owner;
        private final UUID round;
        private boolean won;

        private Duel(ServerPlayer player, UUID round) {
            owner = new WeakReference<>(player);
            this.round = round;
        }

        public void won(ServerPlayer winner) { won = owner.get() == winner; }

        public boolean confirms(ServerPlayer winner, UUID current) {
            return won && owner.get() == winner && round.equals(current);
        }
    }

    /** Called after the mastery queue resolves the real finishing weapon, including arrows and bullets. */
    public static void settle(ServerPlayer player, GuardianEncounter guardian, ItemStack weapon) {
        if (!eligible(player) || player.level() != guardian.level() || !guardian.isDeadOrDying()) return;
        long time = now(player);
        var trip = read(player, time);
        if (trip == null || trip.stage() != 1 || !guardian.confirmsHomecoming(player, trip.round())
                || !ready(player, weapon)) return;
        var next = trip.victory(weapon.get(WeaponMastery.COMPONENT).id(), WeaponPaths.identify(weapon).role(), time);
        if (!trip.replace(player.getPersistentData(), player.getUUID(), time, next)) return;
        BladeAdvancements.award(player, "homecoming/victory");
        tell(player, "victory");
    }

    /** Capture the round at invitation time, so a table started before the victory cannot finish it. */
    @Nullable
    public static UUID invited(ServerPlayer player) {
        if (!eligible(player)) return null;
        var trip = read(player, now(player));
        return trip != null && trip.stage() == 2 ? trip.round() : null;
    }

    public static void picnic(ServerPlayer player, UUID round, long invited, boolean matched) {
        if (!eligible(player)) return;
        long time = now(player);
        var trip = read(player, time);
        if (trip == null) return;
        var next = trip.finish(round, invited, time);
        if (!trip.replace(player.getPersistentData(), player.getUUID(), time, next)) return;
        BladeAdvancements.award(player, "homecoming/picnic");
        if (matched) BladeAdvancements.award(player, "homecoming/wish");
        if (next.completions() >= 2) BladeAdvancements.award(player, "homecoming/encore");
        tell(player, "finished", next.completions(), seconds(next.last()), seconds(next.best()));
    }
}
