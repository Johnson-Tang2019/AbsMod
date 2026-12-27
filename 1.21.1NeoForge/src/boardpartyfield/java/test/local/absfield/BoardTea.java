package test.local.absfield;

import com.abyssredemption.absmod.block.MilkshakeTrayBlockEntity;
import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.item.MilkshakeVariant;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.abyssredemption.absmod.spirit.SpiritTransformationService;
import com.abyssredemption.absmod.spirit.TeaKeepsakes;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static test.local.absfield.BoardTrial.*;

final class BoardTea {
    private final ServerPlayer owner, visitor;
    private final BladeSpiritEntity spirit;
    private final MilkshakeTrayBlockEntity tray;
    private final ItemStack original;

    BoardTea(ServerPlayer owner, ServerPlayer visitor) {
        this.owner = owner;
        this.visitor = visitor;
        var world = owner.serverLevel();
        owner.teleportTo(world, .5, 90, -3.5, Set.of(), -10, 14);
        visitor.teleportTo(world, 2.5, 90, -2.5, Set.of(), 20, 20);
        for (var p : new ServerPlayer[]{owner, visitor}) {
            p.getInventory().setItem(30, p.getMainHandItem());
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        use("cherry_tea_table", top(TABLE.below()));
        use("milkshake_tray", top(TABLE));
        use("milkshake", cup(0));
        use("pink_milkshake", cup(1));
        tray = (MilkshakeTrayBlockEntity) world.getBlockEntity(TABLE);
        check(!tray.cup(0).isEmpty() && !tray.cup(1).isEmpty(), "tea table");
        owner.setItemInHand(InteractionHand.MAIN_HAND, item("meow_blade", 1));
        BladeSoulService.initialize(BladeSoulStore.forInitialization(owner.server), owner.getMainHandItem(), owner.getUUID());
        original = owner.getMainHandItem().copy();
        spirit = SpiritTransformationService.manifest(owner);
        owner.getInventory().setItem(31, owner.getMainHandItem());
        owner.setItemInHand(InteractionHand.MAIN_HAND, item("bond_bell", 1));
        visitor.inventoryMenu.broadcastFullState();
        owner.inventoryMenu.broadcastFullState();
    }

    private static BlockHitResult top(BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(pos).add(0, .49, 0), Direction.UP, pos, false);
    }

    private void use(String name, BlockHitResult hit) {
        if (name != null) owner.setItemInHand(InteractionHand.MAIN_HAND, item(name, 1));
        owner.gameMode.useItemOn(owner, owner.serverLevel(), owner.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }

    void invite(int slot) {
        if (slot == 0) owner.interactOn(spirit, InteractionHand.MAIN_HAND);
        use(null, cup(slot));
        check(spirit.tea.tick(spirit, owner.serverLevel()), "invitation rejected " + slot);
    }

    void checkCup(boolean settled) {
        check(tray.cup(0).isEmpty() && tray.cup(1).isEmpty() == settled
                && visitor.getInventory().countItem(item("milkshake", 1).getItem()) == 1
                && visitor.getInventory().countItem(Items.BUCKET) == 0
                && owner.getInventory().countItem(Items.BUCKET) == (settled ? 1 : 0), "cup duplication");
        check(TeaKeepsakes.read(visitor, spirit.soulId()).tasted().isEmpty()
                && TeaKeepsakes.read(owner, spirit.soulId()).tasted().equals(settled ? Set.of(MilkshakeVariant.PINK) : Set.of())
                && spirit.tea.secondsLeft(visitor) == 0 && (spirit.tea.secondsLeft(owner) > 0) == settled, "tea credited to guest");
        System.out.println("BOARD_TEA visitor=1 owner=" + (settled ? 1 : 0) + " visitorNotes=0");
    }

    void recall() {
        var inv = owner.getInventory();
        owner.setItemInHand(InteractionHand.MAIN_HAND, inv.removeItemNoUpdate(31));
        SpiritTransformationService.recall(owner, spirit, 0);
        check(ItemStack.matches(original, owner.getMainHandItem()), "wrong sword");
        for (var p : new ServerPlayer[]{owner, visitor}) {
            var bag = p.getInventory();
            // The visitor may have received the drink in the formerly empty active slot.
            bag.setItem(31, p.getMainHandItem());
            p.setItemInHand(InteractionHand.MAIN_HAND, bag.removeItemNoUpdate(30));
            p.inventoryMenu.broadcastFullState();
        }
    }
}
