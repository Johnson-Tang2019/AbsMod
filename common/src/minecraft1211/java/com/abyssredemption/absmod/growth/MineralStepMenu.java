package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.combat.BladeAttackExecutor;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.survey.EmberHoningFileItem;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;

/** Owner-only palette. No slots, material transfers or client-supplied unlock data. */
public final class MineralStepMenu extends AbstractContainerMenu {
    public static final MenuType<MineralStepMenu> TYPE = new MenuType<>(MineralStepMenu::new, FeatureFlags.DEFAULT_FLAGS);
    private static final int CHOOSE = 1 << 18;
    private final DataSlot styles = addDataSlot(DataSlot.standalone());
    private final DataSlot revision = addDataSlot(DataSlot.standalone());
    private final Player owner;
    private int refreshAt;

    private static boolean equipped(Player player) {
        return player.getMainHandItem().getItem() instanceof FieldGuideItem
                && player.getOffhandItem().getCount() == 1
                && player.getOffhandItem().getItem() instanceof EmberHoningFileItem;
    }

    public static boolean matches(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown() && equipped(player);
    }

    private static boolean online(ServerPlayer player) {
        return player.connection != null && player.connection.isAcceptingMessages()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    public static void open(ServerPlayer player) {
        if (!matches(player, InteractionHand.MAIN_HAND) || !online(player) || !player.isAlive() || player.isSpectator()
                || player.containerMenu != player.inventoryMenu || !player.inventoryMenu.getCarried().isEmpty()) return;
        if (player.pick(player.blockInteractionRange(), 1, false).getType() != HitResult.Type.MISS
                || BladeAttackExecutor.pick(player).getType() != HitResult.Type.MISS) return;
        MineralSteps.refresh(player);
        player.openMenu(new SimpleMenuProvider((id, inventory, viewer) -> new MineralStepMenu(id, inventory),
                Component.translatable("container.absmod.mineral_step")));
    }

    public MineralStepMenu(int id, Inventory inventory) {
        super(TYPE, id);
        owner = inventory.player;
        if (owner instanceof ServerPlayer player) {
            styles.set(MineralSteps.palette(player).bits());
            revision.set(1);
            refreshAt = owner.tickCount + 20;
        } else {
            styles.set(MineralStepRules.resolve(0, MineralStep.OFF.key(), true).bits());
        }
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {}
    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player player) {
        return player == owner && player.isAlive() && !player.isSpectator() && equipped(player);
    }

    private MineralStepRules.Palette palette() { return new MineralStepRules.Palette(styles.get()); }
    public MineralStep selected() { return palette().selected(); }
    public boolean unlocked(MineralStep mode) { return palette().unlocked(mode); }
    public boolean available(MineralStep mode) { return palette().available(mode); }
    public boolean fallback() { return palette().fallback(); }
    public boolean writable() { return palette().writable(); }
    public boolean exhausted() { return revision.get() == Short.MAX_VALUE; }

    public boolean canSelect(MineralStep mode) {
        return revision.get() > 0 && !exhausted() && palette().canSelect(mode);
    }

    public int action(MineralStep mode) {
        return CHOOSE | (revision.get() << 3) | mode.id();
    }

    private void refresh(ServerPlayer player) {
        int value = MineralSteps.palette(player).bits();
        if (styles.get() != value) {
            styles.set(value);
            MineralSteps.refresh(player);
            revision.set(Math.min(Short.MAX_VALUE, revision.get() + 1));
        }
        refreshAt = owner.tickCount + 20;
    }

    @Override public void broadcastChanges() {
        if (owner instanceof ServerPlayer player && owner.tickCount >= refreshAt) refresh(player);
        super.broadcastChanges();
    }

    @Override public boolean clickMenuButton(Player viewer, int button) {
        if (!(viewer instanceof ServerPlayer player) || player.containerMenu != this || !stillValid(viewer)
                || !online(player) || !getCarried().isEmpty()) return false;
        var mode = MineralStep.byId(button & 7);
        // Check the full action, so reserved IDs cannot fall through to the off state.
        if (button != action(mode) || !canSelect(mode)) return false;
        boolean changed = MineralSteps.choose(player, palette(), mode);
        refresh(player);
        broadcastChanges();
        return changed;
    }
}
