package test.local.absfield;

import com.abyssredemption.absmod.commission.Commission.Route;
import com.abyssredemption.absmod.commission.CommissionLedger;
import com.abyssredemption.absmod.commission.CommissionMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static test.local.absfield.BoardTrial.*;

final class BoardAccounts {
    private static final String[] NODES = {"open", "kitchen", "workshop", "hunt", "round", "veteran"};
    private static final long FIRST = 0x56D0715C11000058L;
    final ServerPlayer p;
    final String name;
    final boolean alpha;
    private CompoundTag saved;

    BoardAccounts(ServerPlayer p) {
        this.p = p;
        name = p.getScoreboardName();
        alpha = ALPHA.equals(name);
    }

    UUID team() {
        return FTBTeamsAPI.api().getManager().getTeamForPlayer(p).orElseThrow().getTeamId();
    }

    CommissionMenu menu() {
        return (CommissionMenu) p.containerMenu;
    }

    CompoundTag ledger() {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("absmod_commissions");
    }

    private long now() {
        return p.server.overworld().getGameTime();
    }

    void kit() {
        p.teleportTo(p.serverLevel(), alpha ? -3.5 : 4.5, 90, .5, Set.of(), 0, 8);
        var inv = p.getInventory();
        inv.clearContent();
        inv.selected = 0;
        inv.setItem(0, item("field_guide", 1));
        inv.setItem(1, item("dew_cherries", alpha ? 6 : 4));
        inv.setItem(2, new ItemStack(Items.BREAD, alpha ? 4 : 5));
        inv.setItem(3, new ItemStack(Items.CHERRY_PLANKS, alpha ? 21 : 16));
        inv.setItem(4, new ItemStack(Items.CHARCOAL, alpha ? 6 : 3));
        inv.setItem(5, item("blossom_staff", 1));
        inv.setItem(6, item("blossom_tea", 2));
        inv.setItem(7, new ItemStack(Items.COOKIE, 4));
        p.setItemInHand(InteractionHand.OFF_HAND, paper(alpha));
        p.inventoryMenu.broadcastFullState();
    }

    void swapStaff() {
        var off = p.getOffhandItem();
        p.setItemInHand(InteractionHand.OFF_HAND, p.getInventory().getItem(5));
        p.getInventory().setItem(5, off);
        p.inventoryMenu.broadcastFullState();
    }

    void goods(boolean kitchen, boolean workshop, boolean hunt) {
        var inv = p.getInventory();
        boolean timber = workshop && alpha;
        check(ItemStack.matches(p.getMainHandItem(), item("field_guide", 1))
                && ItemStack.matches(p.getOffhandItem(), paper(alpha)), name + " guide or paper");
        check(inv.countItem(item("dew_cherries", 1).getItem()) == (alpha ? 6 : 4) - (kitchen ? 3 : 0)
                && inv.countItem(Items.BREAD) == (alpha ? 4 : 5) - (kitchen ? 2 : 0)
                && inv.countItem(Items.AMETHYST_SHARD) == (kitchen && alpha ? 4 : 0)
                && inv.countItem(Items.PINK_PETALS) == (kitchen && !alpha ? 6 : 0), name + " kitchen");
        check(inv.countItem(Items.CHERRY_PLANKS) == (alpha ? 21 : 16) - (timber ? 16 : 0)
                && inv.countItem(Items.CHARCOAL) == (alpha ? 6 : 3) - (timber ? 4 : 0)
                && inv.countItem(Items.IRON_INGOT) == (timber ? 3 : 0), name + " workshop");
        check(inv.countItem(item("cherry_crystal", 1).getItem()) == (hunt && alpha ? 1 : 0)
                && inv.countItem(Items.GOLDEN_CARROT) == 0, name + " hunt");
        check(inv.countItem(item("blossom_tea", 1).getItem()) == 2 && inv.countItem(Items.COOKIE) == 4,
                name + " next order consumed");
    }

    void points(int expected) {
        var staff = p.getOffhandItem();
        check(staff.is(item("blossom_staff", 1).getItem()) && staff.getDamageValue() == expected
                && WeaponMastery.read(staff).kills() == expected && WeaponMastery.read(staff).points() == expected
                && ledger().getInt("HuntPoints") == expected, name + " defeat credit " + expected + " " + ledger());
        check(ItemStack.matches(p.getInventory().getItem(5), paper(alpha)), "paper moved across players");
    }

    void tasks(int personal, int shared) {
        var quests = ServerQuestFile.INSTANCE;
        var data = quests.getTeamData(p).orElseThrow();
        int vanilla = 0, ftb = 0;
        for (int i = 0; i < NODES.length; ++i) {
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/commissions/" + NODES[i]);
            var holder = p.server.getAdvancements().get(id);
            check(holder != null, "missing advancement " + id);
            if (p.getAdvancements().getOrStartProgress(holder).isDone()) vanilla |= 1 << i;
            if (data.isCompleted(quests.getQuest(FIRST + i))) ftb |= 1 << i;
        }
        System.out.println("BOARD_TASKS " + name + " personal=" + vanilla + " ftb=" + ftb);
        check(vanilla == personal && ftb == shared, "incorrect masks, expected " + personal + "/" + shared);
        if (p.containerMenu instanceof CommissionMenu menu) check(stamps(menu) == vanilla, "stamp drift " + name);
    }

    void checkEnd() {
        goods(true, true, true);
        tasks(alpha ? 31 : 3, 31);
        check(ledger().getInt("HuntPoints") == (alpha ? 0 : 1), "hunt changed");
        var staff = p.getInventory().getItem(5);
        check(WeaponMastery.read(staff).points() == (alpha ? 4 : 1), "staff points");
        if (p.containerMenu instanceof CommissionMenu menu) journal(menu, alpha);
    }

    private CompoundTag snapshot() {
        var tag = new CompoundTag();
        tag.putUUID("Player", p.getUUID());
        tag.putUUID("Party", team());
        tag.put("Orders", ledger().copy());
        tag.put("Items", p.getInventory().save(new ListTag()));
        return tag;
    }

    void checkpoint() throws IOException {
        var file = FOLDER.resolve(name + ".nbt");
        checkEnd();
        if (REOPEN) {
            if (saved == null) saved = NbtIo.read(file);
            check(saved != null, "no initial snapshot");
            long before = saved.getLong("Clock");
            var expected = saved.copy();
            expected.remove("Clock");
            var actual = snapshot();
            check(actual.equals(expected), name + " save mismatch " + actual + " vs " + expected);
            for (var route : Route.values()) {
                long ready = ledger().getLong(route.key() + "_ready");
                if (ready == 0) {
                    check(!alpha && route != Route.KITCHEN, "missing deadline");
                    continue;
                }
                check(now() > before && ready > now() && ready - before <= CommissionLedger.WAIT_TICKS,
                        "clock did not advance naturally");
                long seconds = (ready - now() + 19) / 20;
                if (p.containerMenu instanceof CommissionMenu menu)
                    check(Math.abs(menu.seconds(route) - seconds) <= 1, "deadline display drift");
                System.out.println("BOARD_CLOCK " + name + " " + route + " due=" + ready + " previous="
                        + (ready - before) + " current=" + (ready - now()));
            }
        } else {
            saved = snapshot();
            saved.putLong("Clock", now());
            NbtIo.write(saved, file);
        }
    }
}
