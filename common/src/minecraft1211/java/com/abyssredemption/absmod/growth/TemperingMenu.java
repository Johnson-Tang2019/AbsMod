package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.growth.SupplyReview.Action;
import com.abyssredemption.absmod.item.ResonanceHeartItem;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.abyssredemption.absmod.spirit.ResonanceMenu.Cost;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Read-only inventory view. A button identifies a server-issued preview and an art, never a weapon or cost. */
public final class TemperingMenu extends AbstractContainerMenu {
    public static final MenuType<TemperingMenu> TYPE = new MenuType<>(TemperingMenu::new, FeatureFlags.DEFAULT_FLAGS);
    public static final int PREVIOUS = 0;
    public static final int NEXT = 1;
    private static final int OFFHAND = Inventory.SLOT_OFFHAND;
    // Payment IDs occupy 0..(Short.MAX_VALUE * 8 + 7). Planning can never select a payment.
    private static final int PLAN = 1 << 20;
    private static final int CONVERT = 1 << 4;
    private static final int TRACK = 1 << 21, CLEAR = 1 << 27;
    private static final int RESERVE = 1 << 28;
    private final Inventory inventory;
    private final DataSlot selected = addDataSlot(DataSlot.standalone());
    private final DataSlot revision = addDataSlot(DataSlot.standalone());
    private final DataSlot bond = addDataSlot(DataSlot.standalone());
    private final DataSlot mirror = addDataSlot(DataSlot.standalone());
    private final DataSlot flag = addDataSlot(DataSlot.standalone());
    private final DataSlot completed = addDataSlot(DataSlot.standalone());
    private final DataSlot supply = addDataSlot(DataSlot.standalone());
    private final DataSlot supplyVersion = addDataSlot(DataSlot.standalone());
    private final DataSlot review = addDataSlot(DataSlot.standalone());
    private ItemStack original = ItemStack.EMPTY;
    private ItemStack preview = ItemStack.EMPTY;
    private int planningRoute = -1;
    private int supplyRoute = -1;

    public enum State { READY, EMPTY, CHANGED, OWNER, BUSY, POINTS, LEVELS, MATERIAL, FINISHED, SAME, MAX }

    public static void open(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider((id, inv, viewer) -> new TemperingMenu(id, inv),
                Component.translatable("container.absmod.tempering")));
        if (player.containerMenu instanceof TemperingMenu)
            BladeAdvancements.award(player, "tempering/open");
    }

    public TemperingMenu(int id, Inventory inventory) {
        super(TYPE, id);
        this.inventory = inventory;
        for (int i = 0; i <= inventory.items.size(); i++) {
            addSlot(new Slot(inventory, i == inventory.items.size() ? OFFHAND : i, -1000, -1000) {
                @Override public boolean isActive() { return false; }
                @Override public boolean mayPickup(Player player) { return false; }
                @Override public boolean mayPlace(ItemStack stack) { return false; }
            });
        }
        selected.set(-1);
        if (inventory.player instanceof ServerPlayer player) {
            supply.set(SupplyPlan.current(player));
            List<Integer> weapons = weapons();
            int preferred = inventory.getSelected().getItem() instanceof ResonanceHeartItem ? OFFHAND : inventory.selected;
            select(player, weapons.contains(preferred) ? preferred : weapons.isEmpty() ? -1 : weapons.getFirst());
        }
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {}
    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player player) {
        return player == inventory.player && player.isAlive() && !player.isSpectator()
                && (player.getMainHandItem().getItem() instanceof ResonanceHeartItem
                    || player.getOffhandItem().getItem() instanceof ResonanceHeartItem);
    }

    public List<Integer> weapons() {
        var ids = new ArrayList<Integer>();
        for (int i = 0; i < inventory.items.size(); i++) {
            if (WeaponMastery.supports(inventory.getItem(i))) ids.add(i);
        }
        if (WeaponMastery.supports(inventory.getItem(OFFHAND))) ids.add(OFFHAND);
        return ids;
    }

    public int position() { return selected.get(); }
    public int version() { return revision.get(); }
    public int affectionTenths() { return bond.get(); }
    public boolean cleared() { return mirror.get() == 1; }
    public boolean done() { return completed.get() != 0; }
    public ItemStack weapon() { return position() < 0 ? ItemStack.EMPTY : inventory.getItem(position()); }
    public int available(Item item) { return SupplyPlan.count(inventory, item); }

    private void nextSupplyVersion() {
        supplyVersion.set(Math.min(Short.MAX_VALUE, supplyVersion.get() + 1));
    }

    private void select(ServerPlayer player, int slot) {
        planningRoute = supplyRoute = -1;
        review.set(0);
        nextSupplyVersion();
        selected.set(slot);
        revision.set(revision.get() + 1);
        original = weapon();
        preview = original.copy();
        readState(player);
    }

    private void readState(ServerPlayer player) {
        State state = State.READY;
        if (original.isEmpty()) state = State.EMPTY;
        else if (original != weapon() || !ItemStack.matches(preview, original) || !WeaponMastery.supports(original))
            state = State.CHANGED;
        else if (WeaponPaths.busy(player)) state = State.BUSY;
        if (state == State.READY && original.has(BladeSoulComponents.REFERENCE)) {
            try {
                var store = BladeSoulStore.find(player.serverLevel().getServer());
                var soul = store.map(data -> BladeSoulService.requireRecord(data, original));
                if (soul.isEmpty() || soul.get().ownerId().filter(player.getUUID()::equals).isEmpty()) {
                    state = State.OWNER;
                } else {
                    bond.set(Math.clamp((int) Math.floor(10 * soul.get().affection().orElse(0D)), 0, Short.MAX_VALUE));
                    mirror.set(soul.get().mirrorCleared() ? 1 : 0);
                }
            } catch (IllegalStateException invalidSoul) {
                state = State.OWNER;
            }
        }
        if (state != State.READY || !original.has(BladeSoulComponents.REFERENCE)) {
            bond.set(0);
            mirror.set(0);
        }
        if (state != State.READY) {
            planningRoute = supplyRoute = -1;
            if (flag.get() == State.READY.ordinal() || review.get() != 0) endReview();
        }
        flag.set(state.ordinal());
    }

    @Override public void broadcastChanges() {
        if (inventory.player instanceof ServerPlayer player && !done()) readState(player);
        super.broadcastChanges();
    }

    public State check(boolean change, int art) {
        if (done()) return State.FINISHED;
        if (flag.get() != State.READY.ordinal()) return State.values()[flag.get()];
        if (!WeaponMastery.supports(weapon())) return State.EMPTY;
        var current = WeaponMastery.read(weapon());
        if (art < 1 || art > WeaponPaths.ARTS) return State.CHANGED;
        if (change && (current.rank() == 0 || current.art() == art)) return State.SAME;
        if (!change && current.rank() >= WeaponPaths.MAX_RANK) return State.MAX;
        var price = change ? WeaponPaths.changeArt() : WeaponPaths.price(current.rank() + 1);
        if (current.points() < price.points()) return State.POINTS;
        if (inventory.player.experienceLevel < price.levels()) return State.LEVELS;
        for (Cost cost : price.items()) if (available(cost.item()) < cost.count()) return State.MATERIAL;
        return State.READY;
    }

    public int action(boolean change, int art) {
        return version() * 8 + (change ? 4 : 0) + art;
    }

    /** Target zero opens the planner. A positive target reports viewing the combined bill. */
    public int planAction(boolean convert, int target) {
        if (target < 0 || target >= CONVERT) throw new IllegalArgumentException("Invalid target tier");
        return PLAN | (version() << 5) | (convert ? CONVERT : 0) | target;
    }

    private boolean viewPlan(ServerPlayer player, int button) {
        if ((button - PLAN) >>> 5 != version()) return false;
        readState(player);
        if (flag.get() != State.READY.ordinal()) return false;
        var path = WeaponPaths.identify(original);
        int branch = button & CONVERT;
        boolean convert = branch != 0;
        if (path == null || !path.reaches(convert, path.firstTarget(convert))) return false;
        int target = button & (CONVERT - 1);
        if (target == 0) {
            planningRoute = supplyRoute = branch;
            return true;
        }
        if (planningRoute != branch || !path.reaches(convert, target)
                || target <= path.firstTarget(convert)) return false;
        planningRoute = -1;
        BladeAdvancements.award(player, "tempering/plan");
        return true;
    }

    public boolean hasSupplyPlan() { return supply.get() > 0; }
    public boolean writableSupplyPlan() { return supply.get() >= 0 && supplyVersion.get() < Short.MAX_VALUE; }

    public boolean tracks(boolean convert, int target) {
        var path = WeaponPaths.identify(weapon());
        return hasSupplyPlan() && SupplyPlan.valid(path, convert, target)
                && supply.get() == new SupplyPlan.Selection(path, convert, target).value();
    }

    /** Independent of the one-shot combined-cost advancement. Saving never issues payment or advancement buttons. */
    public int supplyAction(boolean convert, int target) {
        if (target < 0 || target >= CONVERT) throw new IllegalArgumentException("Invalid target tier");
        return TRACK | (supplyVersion.get() << 5) | (convert ? CONVERT : 0) | target;
    }

    public int clearSupplyAction() {
        return hasSupplyPlan() ? CLEAR | (supplyVersion.get() << 12) | supply.get() : -1;
    }

    /** The client can request this exact proposal, never choose its route, start or target. */
    public SupplyPlan.Selection continuation() {
        if (done() || !hasSupplyPlan() || !writableSupplyPlan() || flag.get() != State.READY.ordinal()
                || review.get() == 0 && supplyVersion.get() >= Short.MAX_VALUE - 1) return null;
        return SupplyReview.next(SupplyPlan.unpack(supply.get()), WeaponPaths.identify(weapon()));
    }

    public boolean goalReached() {
        var saved = SupplyPlan.unpack(supply.get());
        var path = WeaponPaths.identify(weapon());
        return path != null && saved != null && path.stage() >= saved.target() && SupplyReview.advanced(saved, path);
    }

    public SupplyPlan.Selection reviewed() { return SupplyPlan.unpack(review.get()); }

    public int reviewAction(Action action) {
        return action.code(supplyVersion.get(), supply.get());
    }

    private void endReview() {
        review.set(0);
        nextSupplyVersion();
    }

    private boolean reviewSupply(ServerPlayer player, int button) {
        readState(player);
        int current = SupplyPlan.current(player);
        if (current != supply.get()) {
            supply.set(current);
            endReview();
            broadcastChanges();
            return false;
        }
        if (review.get() != 0 && button == reviewAction(Action.BACK)) {
            endReview();
        } else {
            var proposal = continuation();
            if (proposal == null) return false;
            if (review.get() == 0) {
                if (button != reviewAction(Action.PREVIEW)) return false;
                // Expire all pre-review controls before allowing a separate confirmation.
                planningRoute = supplyRoute = -1;
                revision.set(version() + 1);
                nextSupplyVersion();
                review.set(proposal.value());
            } else {
                if (button != reviewAction(Action.REPLACE) || !proposal.equals(reviewed())
                        || !SupplyPlan.update(player, current, proposal)) return false;
                supply.set(proposal.value());
                nextSupplyVersion();
            }
        }
        broadcastChanges();
        return true;
    }

    private boolean changeSupply(ServerPlayer player, int button) {
        if (!writableSupplyPlan()) return false;
        SupplyPlan.Selection next = null;
        if (button >= CLEAR) {
            // Removing a saved bill must still work without the old weapon or its optional loader.
            if (button != clearSupplyAction()) return false;
        } else {
            int target = button & (CONVERT - 1);
            boolean convert = (button & CONVERT) != 0;
            if (button != supplyAction(convert, target)) return false;
            readState(player);
            if (flag.get() != State.READY.ordinal() || supplyRoute != (button & CONVERT)) return false;
            var source = WeaponPaths.identify(original);
            if (!SupplyPlan.valid(source, convert, target)) return false;
            next = new SupplyPlan.Selection(source, convert, target);
        }
        boolean changed = SupplyPlan.update(player, supply.get(), next);
        int current = SupplyPlan.current(player);
        if (current != supply.get()) {
            supply.set(current);
            nextSupplyVersion();
            broadcastChanges();
        }
        return changed;
    }

    public int reserveAction(int art) {
        return art >= 1 && art <= WeaponPaths.ARTS ? RESERVE | (version() << 3) | art : -1;
    }

    public ReserveArts.State reserveCheck(int art) {
        if (done()) return ReserveArts.State.FINISHED;
        State state = State.values()[flag.get()];
        if (state != State.READY) return ReserveArts.State.valueOf(state.name());
        return ReserveArts.check(inventory, weapon(), art);
    }

    private boolean installReserve(ServerPlayer player, int button) {
        int art = button & 7;
        if (button != reserveAction(art)) return false;
        readState(player);
        if (reserveCheck(art) != ReserveArts.State.READY) return false;
        boolean refill = ReserveArts.read(original).present();
        if (!ReserveArts.install(player, original, art)) return false;
        completed.set(1);
        inventory.setChanged();
        broadcastChanges();
        BladeAdvancements.award(player, refill ? "reserve/refill" : "reserve/fit");
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, .72F, 1.24F);
        return true;
    }

    @Override public boolean clickMenuButton(Player viewer, int button) {
        if (!(viewer instanceof ServerPlayer player) || player.containerMenu != this
                || !stillValid(player) || done() || !getCarried().isEmpty()) return false;
        if (button == PREVIOUS || button == NEXT) {
            var weapons = weapons();
            if (weapons.isEmpty() || version() >= Short.MAX_VALUE) return false;
            int index = weapons.indexOf(position());
            int offset = button == NEXT ? 1 : -1;
            select(player, weapons.get(index < 0 ? 0 : Math.floorMod(index + offset, weapons.size())));
            broadcastChanges();
            return true;
        }
        if (button >= Action.FIRST) return reviewSupply(player, button);
        if (review.get() != 0) return false;
        if (button >= RESERVE) return installReserve(player, button);
        if (button >= TRACK) return changeSupply(player, button);
        if (button >= PLAN) return viewPlan(player, button);
        if (button < 8 || button / 8 != version()) return false;
        boolean change = (button & 4) != 0;
        int art = button & 3;
        readState(player);
        if (check(change, art) != State.READY) return false;

        var current = WeaponMastery.read(original);
        int rank = change ? current.rank() : current.rank() + 1;
        var price = change ? WeaponPaths.changeArt() : WeaponPaths.price(rank);
        // All inputs are validated before the first edit. Never take custody of a soul or a gun.
        if (!WeaponMastery.imprint(original, rank, art)) return false;
        completed.set(1);
        for (var cost : price.items()) {
            int left = cost.count();
            for (var stack : inventory.items) {
                if (!stack.is(cost.item())) continue;
                int amount = Math.min(stack.getCount(), left);
                stack.shrink(amount);
                left -= amount;
                if (left == 0) break;
            }
        }
        if (price.levels() != 0) player.giveExperienceLevels(-price.levels());
        inventory.setChanged();
        broadcastChanges();
        BladeAdvancements.award(player, "tempering/" + (change ? "change" : "rank_" + rank));
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, .72F, 1F + rank * .16F);
        return true;
    }
}
