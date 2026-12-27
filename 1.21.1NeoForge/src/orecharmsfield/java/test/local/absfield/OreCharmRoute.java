package test.local.absfield;

import static test.local.absfield.CharmLode.*;
import static test.local.absfield.OreCharmField.check;

import com.abyssredemption.absmod.enchantment.OreCharms;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Assisted travel and stock management. Survival mining, placement, screen actions and pickup remain native. */
final class OreCharmRoute {
    private final OreCharmField run;
    private final CharmHarvest harvest = new CharmHarvest();
    private CharmProof proof;
    private int pick = -1, chest = -1;

    OreCharmRoute(OreCharmField run) { this.run = run; }

    void schedule(boolean reopen) {
        proof = new CharmProof(reopen);
        run.step("legacy player", 1, proof::attach);
        if (reopen) {
            run.step("saved record", 3, p -> {
                proof.done(p, "cold");
                checkGear(p);
            });
            run.photo("cold");
            return;
        }
        run.step("initial", 1, p -> proof.state(p, "old", 0));
        var bench = new CharmWorkshop(run);
        bench.open();
        for (int slot = 9; slot <= 13; ++slot) bench.craft(slot, proof);
        for (var lane : CharmLode.values()) {
            if (lane == PLACED) place();
            mine(lane);
        }
        run.step("save", 1, p -> {
            proof.done(p, "saved");
            checkGear(p);
        });
    }

    private static void checkGear(ServerPlayer p) {
        var inv = p.getInventory();
        check(inv.getItem(9).getDamageValue() == 9 && inv.getItem(11).getDamageValue() == 2
                && inv.getItem(13).getDamageValue() == 1 && inv.getItem(14).isEmpty()
                && inv.countItem(Items.COBBLESTONE) == 0 && inv.countItem(Items.ENCHANTED_BOOK) == 0
                && OreCharms.traceLevel(p, inv.getItem(9)) == 1 && OreCharms.traceLevel(p, inv.getItem(11)) == 2
                && OreCharms.gatherLevel(p) == 1 && inv.getItem(12).is(item("rose_chestplate")),
                "Changed enchantments, anvil inputs or tool durability");
    }

    static void aim(Minecraft mc, Vec3 point) {
        var d = point.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    private static boolean target(Minecraft mc, BlockPos pos) {
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(pos);
    }

    private void equip(ServerPlayer p, CharmLode lane) {
        int next = lane == WRONG ? 13 : lane.rose() ? 11 : lane == LAST ? 14 : 9;
        int armor = lane.rose() ? 12 : 10;
        var inv = p.getInventory();
        if (next != pick) {
            if (pick >= 0) {
                check(inv.getItem(pick).isEmpty(), "Someone filled a tool slot");
                inv.setItem(pick, inv.removeItemNoUpdate(7));
            }
            check(inv.getItem(7).isEmpty() && !inv.getItem(next).isEmpty(), "Missing test pick");
            inv.setItem(7, inv.removeItemNoUpdate(next));
            pick = next;
        }
        if (armor != chest) {
            if (chest >= 0) {
                check(inv.getItem(chest).isEmpty(), "Someone filled an armor slot");
                inv.setItem(chest, p.getItemBySlot(EquipmentSlot.CHEST));
            }
            p.setItemSlot(EquipmentSlot.CHEST, inv.removeItemNoUpdate(armor));
            chest = armor;
        }
        if (lane == ROSE) {
            check(inv.countItem(Items.COBBLESTONE) == 0 && inv.countItem(lane.drop()) == 0, "Unknown filler");
            if (!inv.getItem(8).isEmpty()) {
                // An unrelated personalized opal may have bounced into reach. Keep all tool return slots free.
                int free = 15;
                while (free < inv.items.size() && !inv.getItem(free).isEmpty()) ++free;
                check(free < inv.items.size(), "No bag space");
                inv.setItem(free, inv.removeItemNoUpdate(8));
            }
            for (int i = 0; i < inv.items.size(); ++i)
                if (inv.getItem(i).isEmpty()) inv.setItem(i, new ItemStack(Items.COBBLESTONE));
            check(inv.getFreeSlot() == -1, "Bag not full");
        }
        p.inventoryMenu.broadcastFullState();
    }

    private void mine(CharmLode lane) {
        if (lane != PLACED) run.step("access " + lane, 10, lane::travel);
        run.until("ground " + lane, mc -> mc.player.onGround() && mc.player.blockPosition().equals(lane.feet())
                && mc.level.getBlockState(lane.source).getBlock().asItem() == lane.block());
        run.slot(7);
        run.step("equipment " + lane, 5, p -> equip(p, lane));
        run.act("aim " + lane, 3, mc -> aim(mc, Vec3.atCenterOf(lane.source)));
        run.until("ray " + lane, mc -> target(mc, lane.source) && !mc.player.getMainHandItem().isEmpty());
        run.step("observe " + lane, 0, p -> harvest.begin(p, lane));
        run.act("break " + lane, 0, mc -> {
            mc.options.keyAttack.setDown(true);
            KeyMapping.click(mc.options.keyAttack.getKey());
        });
        run.until("broken " + lane, mc -> {
            if (!mc.level.isEmptyBlock(lane.source)) return false;
            OreCharmField.release(mc);
            return true;
        });
        run.act("wait for client", 3, OreCharmField::release);
        run.photo("mine-" + lane.name().toLowerCase(java.util.Locale.ROOT));
        run.act("natural pickup delay", 13, OreCharmField::release);
        run.step("result " + lane, 2, p -> {
            harvest.finish(p);
            proof.state(p, lane.name(), lane.mask);
        });
    }

    private void place() {
        var sample = PLACED.source;
        run.step("free one slot", 12, p -> {
            check(p.getInventory().getItem(8).is(Items.COBBLESTONE), "No filler");
            p.getInventory().removeItemNoUpdate(8);
            p.inventoryMenu.broadcastFullState();
        });
        run.step("delayed pickup", 3, p -> {
            var inv = p.getInventory();
            check(inv.getItem(8).is(ROSE.block()) && inv.countItem(ROSE.block()) == 1, "Missing silk ore");
            for (int i = 0; i < inv.items.size(); ++i)
                if (inv.getItem(i).is(Items.COBBLESTONE)) inv.removeItemNoUpdate(i);
            p.inventoryMenu.broadcastFullState();
            System.out.println("ORE_CHARMS_RELEASE full=true freed=1 ore=1");
        });
        run.slot(8);
        run.act("support face", 4, mc -> aim(mc, Vec3.atBottomCenterOf(sample).add(0, -.005, 0)));
        run.until("support", mc -> target(mc, sample.below()) && mc.player.getMainHandItem().is(PLACED.block())
                && ((BlockHitResult) mc.hitResult).getDirection() == Direction.UP);
        run.act("replace", 6, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.step("placement flag", 1, p -> {
            PLACED.checkOre(p);
            check(p.getInventory().countItem(PLACED.block()) == 0, "Unconsumed ore");
        });
    }
}
