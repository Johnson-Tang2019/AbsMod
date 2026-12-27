package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.combat.BladeAttackExecutor;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/** An opt-in personal trial. The server keeps one bounded attempt and never stores it in player or item data. */
public final class FieldTemper {
    public static final int LIMIT_TICKS = 6000, HUNT_RADIUS = 32, HUNT_HEIGHT = 16;
    public static final int RETURN_RADIUS = 4, SETTLE_TICKS = 20;
    private static final int MAX_SHOTS = 256;
    private static final Map<ServerPlayer, Run> ACTIVE = new WeakHashMap<>();
    private static BiConsumer<ServerPlayer, Snapshot> updates = (player, snapshot) -> {};

    private FieldTemper() {}

    public enum Phase { SEARCH, DEFEAT, RETURN }

    public enum Ore {
        OPAL("survey/opal", "overworld"), SILVER("survey/silver", "nether"), TIDE("survey/tide", "end");

        final String discovery, realm;

        Ore(String discovery, String realm) {
            this.discovery = discovery;
            this.realm = realm;
        }

        @Nullable
        static Ore here(ServerPlayer player) {
            var dimension = player.level().dimension();
            if (dimension == Level.OVERWORLD) return OPAL;
            if (dimension == Level.NETHER) return SILVER;
            return dimension == Level.END ? TIDE : null;
        }
    }

    /** Orthogonal bearing and rounded-up distance only. No coordinates, weapon identifiers or other players. */
    public record Snapshot(Phase phase, Ore ore, @Nullable Role role, int remainingTicks, int distance,
                           @Nullable Direction direction, boolean inRange, boolean holdingWeapon,
                           boolean holdingLens, int settleTicks) {}

    /** A null snapshot clears the owner's card. The platform does not send this state to observers. */
    public static void bindUpdates(BiConsumer<ServerPlayer, Snapshot> callback) {
        updates = Objects.requireNonNull(callback);
    }

    private record Shot(WeakReference<Projectile> entity, Role role, UUID weapon) {}

    private static final class Run {
        final WeakReference<ServerPlayer> owner;
        final Ore ore;
        final int start;
        final LinkedHashMap<UUID, Shot> shots = new LinkedHashMap<>();
        BlockPos sample, stance;
        Role role;
        UUID weapon;
        int settled, sentAt;

        Run(ServerPlayer owner, Ore ore) {
            this.owner = new WeakReference<>(owner);
            this.ore = ore;
            start = owner.server.getTickCount();
        }

        Phase phase() {
            if (sample == null) return Phase.SEARCH;
            return weapon == null ? Phase.DEFEAT : Phase.RETURN;
        }

        int remaining(ServerPlayer player) {
            int elapsed = player.server.getTickCount() - start;
            return elapsed < 0 || elapsed >= LIMIT_TICKS ? 0 : LIMIT_TICKS - elapsed;
        }

        boolean hunting(BlockPos pos) {
            if (sample == null) return false;
            long dx = (long) pos.getX() - sample.getX(), dz = (long) pos.getZ() - sample.getZ();
            return Math.abs(pos.getY() - sample.getY()) <= HUNT_HEIGHT && dx * dx + dz * dz <= HUNT_RADIUS * HUNT_RADIUS;
        }

        boolean near(BlockPos pos) {
            return sample != null && sample.distSqr(pos) <= RETURN_RADIUS * RETURN_RADIUS;
        }
    }

    private static boolean online(ServerPlayer player) {
        return player.connection != null && player.connection.isAcceptingMessages()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static boolean eligible(ServerPlayer player) {
        return Expedition.eligible(player) && !player.isRemoved() && !player.isChangingDimension()
                && online(player);
    }

    @Nullable
    private static Run current(ServerPlayer player) {
        var run = ACTIVE.get(player);
        return run != null && run.owner.get() == player && run.remaining(player) > 0
                && Ore.here(player) == run.ore && eligible(player) ? run : null;
    }

    private static boolean hasGoal(ServerPlayer player, String key) {
        var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/field_temper/" + key);
        var holder = player.server.getAdvancements().get(id);
        return holder != null && holder.value().criteria().size() == 1 && holder.value().criteria().containsKey("complete");
    }

    private static boolean defined(ServerPlayer player, Ore ore) {
        return hasGoal(player, "sample") && hasGoal(player, "defeat") && hasGoal(player, "complete")
                && hasGoal(player, ore.realm);
    }

    private static void stamp(ServerPlayer player, String key) {
        BladeAdvancements.award(player, "field_temper/" + key);
    }

    private static void tell(ServerPlayer player, String key, Object... arguments) {
        player.sendSystemMessage(Component.translatable("field_temper.absmod." + key, arguments));
    }

    private static boolean lens(Player player) {
        return player.getOffhandItem().getCount() == 1 && player.getOffhandItem().getItem() instanceof VeinLensItem;
    }

    /** Never create weapon identities as part of a check. A duplicated identity cannot prove which item returned. */
    private static boolean tempered(ItemStack stack, @Nullable Role role, @Nullable UUID id) {
        var record = stack.get(WeaponMastery.COMPONENT);
        if (record == null || id != null && !record.id().equals(id)) return false;
        var stats = record.progress();
        if (stats.rank() < 1 || stats.rank() > WeaponPaths.MAX_RANK
                || stats.art() < 1 || stats.art() > WeaponPaths.ARTS) return false;
        var path = WeaponPaths.identify(stack);
        return path != null && (role == null || role == path.role());
    }

    private static boolean unique(ServerPlayer player, ItemStack stack) {
        var wanted = stack.get(WeaponMastery.COMPONENT);
        if (wanted == null) return false;
        var inventory = player.getInventory();
        int matches = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var record = inventory.getItem(i).get(WeaponMastery.COMPONENT);
            if (record != null && record.id().equals(wanted.id()) && ++matches > 1) return false;
        }
        return matches == 1;
    }

    private static boolean carryingWeapon(ServerPlayer player) {
        for (var item : player.getInventory().items) {
            if (tempered(item, null, null) && unique(player, item)) return true;
        }
        return false;
    }

    private static boolean holdingWeapon(ServerPlayer player, Run run) {
        var main = player.getMainHandItem();
        return tempered(main, run.role, run.weapon) && unique(player, main);
    }

    public static boolean matches(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown()
                && player.getMainHandItem().getItem() instanceof FieldGuideItem && lens(player);
    }

    /** The normal use latch lasts until release, so holding one press never toggles the run twice. */
    public static InteractionResultHolder<ItemStack> use(Player user) {
        var guide = user.getMainHandItem();
        if (!matches(user, InteractionHand.MAIN_HAND)) return InteractionResultHolder.pass(guide);
        if (user.isAlive() && !user.isSpectator() && !user.isUsingItem()) {
            user.startUsingItem(InteractionHand.MAIN_HAND);
            if (user instanceof ServerPlayer player && online(player) && player.getUseItem() == guide
                    && guide.getCount() == 1 && player.containerMenu == player.inventoryMenu
                    && player.inventoryMenu.getCarried().isEmpty()) toggle(player);
        }
        return InteractionResultHolder.consume(guide);
    }

    private static void toggle(ServerPlayer player) {
        if (player.pick(player.blockInteractionRange(), 1, false).getType() != HitResult.Type.MISS
                || BladeAttackExecutor.pick(player).getType() != HitResult.Type.MISS) {
            tell(player, "air");
            return;
        }
        if (ACTIVE.containsKey(player)) {
            end(player, "cancel");
            return;
        }
        var ore = Ore.here(player);
        if (!eligible(player) || ore == null) {
            tell(player, "mode");
        } else if (!defined(player, ore)) {
            tell(player, "missing");
        } else if (!carryingWeapon(player)) {
            tell(player, "weapon");
        } else {
            var run = new Run(player, ore);
            ACTIVE.put(player, run);
            tell(player, "start." + ore.name().toLowerCase(Locale.ROOT), LIMIT_TICKS / 20);
            publish(player, run);
        }
    }

    /** Called inside the same natural-state, correct-tool branch as the existing ore discovery. */
    static void mined(ServerPlayer player, BlockPos pos, String discovery) {
        var run = current(player);
        if (run == null || run.sample != null || !run.ore.discovery.equals(discovery)) return;
        if (!defined(player, run.ore)) {
            end(player, "missing");
            return;
        }
        run.sample = pos.immutable();
        stamp(player, "sample");
        tell(player, "sample", HUNT_RADIUS, HUNT_HEIGHT);
        publish(player, run);
    }

    /** Only shots fired by this participant after sampling may enter the current trial. */
    public static void launched(ServerPlayer player, Projectile shot, ItemStack weapon, Role role, UUID id) {
        var run = current(player);
        if (run == null || run.phase() != Phase.DEFEAT || (role != Role.BOW && role != Role.GUN)
                || shot.getOwner() != player || shot.level() != player.level()
                || !tempered(weapon, role, id)) return;
        if (run.shots.size() >= MAX_SHOTS) run.shots.pollFirstEntry();
        run.shots.put(shot.getUUID(), new Shot(new WeakReference<>(shot), role, id));
    }

    /** Capture both positions at the original death event, before delayed mastery settlement. */
    @Nullable
    public static Credit capture(ServerPlayer player, LivingEntity victim, Role role, @Nullable UUID id,
                                 ItemStack original, @Nullable Projectile shot) {
        var run = current(player);
        if (run == null || run.phase() != Phase.DEFEAT || id == null || victim.level() != player.level()
                || !run.hunting(player.blockPosition()) || !run.hunting(victim.blockPosition())) return null;
        if (shot != null) {
            var fired = run.shots.get(shot.getUUID());
            if (fired == null || fired.entity.get() != shot || fired.role != role || !fired.weapon.equals(id)
                    || shot.getOwner() != player || shot.level() != player.level()) return null;
        } else if ((role != Role.BLADE && role != Role.STAFF) || !tempered(original, role, id)) return null;
        return new Credit(run, victim, role, id);
    }

    /** No independent kill or team tracker. The authorized mastery claim is the sole caller of commit. */
    public static final class Credit {
        private final Run run;
        private final LivingEntity target;
        private final Role role;
        private final UUID weapon;

        private Credit(Run run, LivingEntity target, Role role, UUID weapon) {
            this.run = run;
            this.target = target;
            this.role = role;
            this.weapon = weapon;
        }

        public void commit(ServerPlayer player, LivingEntity victim, ItemStack item) {
            if (target != victim || current(player) != run || run.phase() != Phase.DEFEAT
                    || !tempered(item, role, weapon) || !unique(player, item)) return;
            if (!defined(player, run.ore)) {
                end(player, "missing");
                return;
            }
            run.weapon = weapon;
            run.role = role;
            run.shots.clear();
            stamp(player, "defeat");
            tell(player, "defeat", RETURN_RADIUS, SETTLE_TICKS / 20);
            publish(player, run);
        }
    }

    @Nullable
    private static Direction direction(BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX(), dy = to.getY() - from.getY(), dz = to.getZ() - from.getZ();
        if (dx == 0 && dy == 0 && dz == 0) return null;
        if (Math.abs(dx) >= Math.abs(dz) && Math.abs(dx) >= Math.abs(dy))
            return dx > 0 ? Direction.EAST : Direction.WEST;
        if (Math.abs(dz) >= Math.abs(dy)) return dz > 0 ? Direction.SOUTH : Direction.NORTH;
        return dy > 0 ? Direction.UP : Direction.DOWN;
    }

    @Nullable
    public static Snapshot snapshot(ServerPlayer player) {
        var run = current(player);
        if (run == null) return null;
        var feet = player.blockPosition();
        var site = run.sample;
        int distance = site == null ? -1 : (int) Math.ceil(Math.sqrt(feet.distSqr(site)));
        return new Snapshot(run.phase(), run.ore, run.role, run.remaining(player), distance,
                site == null ? null : direction(feet, site),
                run.weapon == null ? run.hunting(feet) : run.near(feet), holdingWeapon(player, run),
                lens(player), run.settled);
    }

    private static void publish(ServerPlayer player, Run run) {
        if (current(player) != run) return;
        run.sentAt = player.server.getTickCount();
        updates.accept(player, snapshot(player));
    }

    private static void end(ServerPlayer player, String reason) {
        var run = ACTIVE.remove(player);
        if (run == null || run.owner.get() != player || !online(player)) return;
        updates.accept(player, null);
        tell(player, reason);
    }

    /** Never write, restore or transfer pending state across a player or dimension transition. */
    public static void leave(ServerPlayer player) { end(player, "left"); }
    public static void forget(ServerPlayer player) { ACTIVE.remove(player); }
    public static void clear() { ACTIVE.clear(); }

    private static boolean steady(ServerPlayer player, Run run) {
        return player.isShiftKeyDown() && player.onGround() && !player.isPassenger() && !player.isSleeping()
                && !player.isUsingItem() && player.containerMenu == player.inventoryMenu
                && player.inventoryMenu.getCarried().isEmpty() && run.near(player.blockPosition())
                && lens(player) && holdingWeapon(player, run) && !WeaponPaths.busy(player);
    }

    /** A single server callback per participant. No entity or chunk search at any point. */
    public static void tick(ServerPlayer player) {
        if (ACTIVE.isEmpty()) return;
        var run = ACTIVE.get(player);
        if (run == null) return;
        if (current(player) != run) {
            end(player, run.remaining(player) == 0 ? "expired" : "left");
            return;
        }
        int since = player.server.getTickCount() - run.sentAt;
        if (since >= 20 && !defined(player, run.ore)) {
            end(player, "missing");
            return;
        }
        if (run.phase() != Phase.RETURN) {
            if (since >= 20) publish(player, run);
            return;
        }
        if (!steady(player, run)) {
            boolean interrupted = run.settled > 0;
            run.settled = 0;
            run.stance = null;
            if (interrupted || since >= 20) publish(player, run);
            return;
        }
        var feet = player.blockPosition();
        if (!feet.equals(run.stance)) {
            run.stance = feet.immutable();
            run.settled = 0;
        }
        if (++run.settled >= SETTLE_TICKS) {
            if (!defined(player, run.ore)) {
                end(player, "missing");
                return;
            }
            end(player, "complete");
            stamp(player, "complete");
            stamp(player, run.ore.realm);
        } else if (run.settled == 1 || run.settled % 5 == 0) publish(player, run);
    }
}
