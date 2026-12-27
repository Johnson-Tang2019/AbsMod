package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.combat.BladeAttackExecutor;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.survey.AuroraGeodeItem;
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
public final class BladeColorMenu extends AbstractContainerMenu {
    public static final MenuType<BladeColorMenu> TYPE = new MenuType<>(BladeColorMenu::new, FeatureFlags.DEFAULT_FLAGS);
    private static final int CHOOSE = 1 << 18;
    private final DataSlot colors = addDataSlot(DataSlot.standalone());
    private final DataSlot revision = addDataSlot(DataSlot.standalone());
    private final Player owner;
    private int refreshAt;

    private static boolean equipped(Player player) {
        return player.getMainHandItem().getItem() instanceof FieldGuideItem
                && player.getOffhandItem().getItem() instanceof AuroraGeodeItem;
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
        player.openMenu(new SimpleMenuProvider((id, inventory, viewer) -> new BladeColorMenu(id, inventory),
                Component.translatable("container.absmod.blade_color")));
    }

    public BladeColorMenu(int id, Inventory inventory) {
        super(TYPE, id);
        owner = inventory.player;
        if (owner instanceof ServerPlayer player) {
            colors.set(BladeColors.palette(player).bits());
            revision.set(1);
            refreshAt = owner.tickCount + 20;
        } else {
            colors.set(BladeColors.resolve(0, BladeColor.ORIGINAL.key(), true).bits());
        }
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {}
    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player player) {
        return player == owner && player.isAlive() && !player.isSpectator() && equipped(player);
    }

    private BladeColors.Palette palette() { return new BladeColors.Palette(colors.get()); }
    public BladeColor selected() { return palette().selected(); }
    public boolean unlocked(BladeColor color) { return palette().unlocked(color); }
    public boolean available(BladeColor color) { return palette().available(color); }
    public boolean fallback() { return palette().fallback(); }
    public boolean writable() { return palette().writable(); }
    public boolean exhausted() { return revision.get() == Short.MAX_VALUE; }

    public boolean canSelect(BladeColor color) {
        return revision.get() > 0 && !exhausted() && palette().canSelect(color);
    }

    public int action(BladeColor color) {
        return CHOOSE | (revision.get() << 3) | color.id();
    }

    private void refresh(ServerPlayer player) {
        int value = BladeColors.palette(player).bits();
        if (colors.get() != value) {
            colors.set(value);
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
        var color = BladeColor.byId(button & 7);
        // Check the full action, so reserved IDs cannot fall through to the original color.
        if (button != action(color) || !canSelect(color)) return false;
        boolean changed = BladeColors.choose(player, palette(), color);
        refresh(player);
        broadcastChanges();
        if (changed) BladeColors.notifyChanged(player, selected());
        return changed;
    }
}
