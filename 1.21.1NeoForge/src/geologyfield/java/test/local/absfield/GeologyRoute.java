package test.local.absfield;

import static test.local.absfield.GeologyField.check;
import static test.local.absfield.GeologyLane.*;

import com.abyssredemption.absmod.survey.Geology;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Use the previous field trial's own journal, lens and player in a copy of the old save. */
final class GeologyRoute {
    private final GeologyField run;
    private final GeologyMining miner = new GeologyMining();
    private NotebookProof proof;

    GeologyRoute(GeologyField run) { this.run = run; }

    private void state(String label, int samples, boolean active) {
        run.step("check " + label, 1, p -> proof.state(p, label, samples, active));
    }

    void schedule(boolean reopen) {
        proof = new NotebookProof(reopen);
        var book = new GeologyPages(run);
        run.step("legacy player", 1, proof::attach);
        if (reopen) {
            state("cold", 7, false);
            book.read("restore", true);
            state("noReplay", 7, false);
            return;
        }
        state("old", 0, false);
        run.step("prepare notebook", 5, p -> {
            var inv = p.getInventory();
            check(p.getOffhandItem().is(item("cherry_blossom_lantern")) && inv.getItem(7).isEmpty()
                    && inv.getItem(8).isEmpty() && inv.getItem(5).getCount() == 1, "Wrong old inventory");
            p.level().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, p.server);
            inv.setItem(8, p.getOffhandItem());
            p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.FLINT));
            p.inventoryMenu.broadcastFullState();
        });
        book.read("empty", false);
        state("readOnly", 0, false);
        mine(CHERRY, Pick.IRON, "cherry", 0, false);
        mine(ROSE, Pick.IRON, "rose", 0, false);
        mine(WEAK, Pick.WRONG, "weak", 0, false);
        signal(SIGNAL, "opal", 0);
        check(OUTSIDE.pos().distSqr(SIGNAL.pos()) == 26 && EDGE.pos().distSqr(SIGNAL.pos()) == 25,
                "Echo tests must straddle the inclusive five block edge");
        mine(OUTSIDE, Pick.SILK, "outside", 1, true);
        replace();
        mine(OUTSIDE, Pick.FORTUNE, "placed", 1, true);
        mine(EDGE, Pick.IRON, "edge", 2, false);
        mine(SIGNAL, Pick.IRON, "spent", 3, false);
        mine(LAYER, Pick.IRON, "layer", 4, false);
        mine(HEIGHT, Pick.FORTUNE, "height", 5, false);
        signal(TRANSFER, "transfer", 5);
        mine(SILVER, Pick.FINAL, "silver", 6, false);
        mine(TIDE, Pick.DIAMOND, "tide", 7, false);
        signal(RESTART, "restart", 7);
        book.read("full", true);
        state("saved", 7, true);
    }

    private static void aim(Minecraft mc, Vec3 point) {
        var d = point.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    private static boolean target(Minecraft mc, BlockPos pos) {
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(pos);
    }

    private void travel(GeologyLane lane) {
        run.step("approach " + lane.block(), 12, lane::travel);
        run.until("lane " + lane.pos(), mc -> mc.level.dimension() == lane.level() && mc.player.onGround()
                && mc.player.blockPosition().equals(lane.feet()) && mc.level.getBlockState(lane.pos()).getBlock()
                        .asItem() == item(lane.block()) && !mc.player.isShiftKeyDown());
    }

    private void signal(GeologyLane lane, String label, int blocks) {
        travel(lane);
        run.slot(2);
        run.act("face sample", 3, mc -> aim(mc, Vec3.atCenterOf(lane.pos())));
        run.until("ready for lens", mc -> target(mc, lane.pos()) && mc.player.getMainHandItem().is(item("vein_lens")));
        run.act("lens " + label, 6, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.step("echo " + label, 2, p -> {
            var saved = Geology.snapshot(p);
            check(saved.echoTicks() > 1150 && p.blockPosition().equals(lane.feet()), "No fresh signal " + label);
            System.out.println("GEOLOGY_SIGNAL " + label + " left=" + saved.echoTicks() + " now=" + p.level().getGameTime());
        });
        state(label, blocks, true);
        run.photo("echo-" + label);
    }

    private void mine(GeologyLane lane, Pick tool, String label, int samples, boolean active) {
        if (!label.equals("placed")) travel(lane);
        if (lane == SILVER) state("crossed", 5, false);
        run.slot(7);
        run.step("pick " + label, 5, p -> lane.equip(p, tool));
        run.act("target " + label, 3, mc -> aim(mc, Vec3.atCenterOf(lane.pos())));
        run.until("ray " + label, mc -> target(mc, lane.pos()) && !mc.player.getMainHandItem().isEmpty());
        run.step("observe " + label, 0, p -> miner.begin(p, lane, tool, label));
        if (lane == OUTSIDE || lane == EDGE || lane == HEIGHT || lane == SILVER || lane == TIDE)
            run.photo("ore-" + label);
        run.act("dig " + label, 0, mc -> {
            mc.options.keyAttack.setDown(true);
            KeyMapping.click(mc.options.keyAttack.getKey());
        });
        run.until("remove " + label, mc -> {
            if (!mc.level.isEmptyBlock(lane.pos())) return false;
            GeologyField.release(mc);
            return true;
        });
        run.act("pickup delay", 16, GeologyField::release);
        run.step("finish " + label, 3, miner::finish);
        state(label, samples, active);
    }

    private void replace() {
        var sample = OUTSIDE.pos();
        check(sample.below().equals(EDGE.pos()), "Wrong original ore below sample");
        run.step("hold real silk sample", 5, GeologyMining::holdSample);
        run.act("look down", 4, mc -> aim(mc, Vec3.atBottomCenterOf(sample).add(0, -.005, 0)));
        run.until("support", mc -> target(mc, sample.below())
                && ((BlockHitResult) mc.hitResult).getDirection() == Direction.UP
                && mc.player.getMainHandItem().is(item(OUTSIDE.block())));
        run.act("place", 6, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.step("placed origin", 2, p -> {
            var state = p.level().getBlockState(sample);
            check(state.getBlock().asItem() == item(OUTSIDE.block()) && !state.getValue(VeinOreBlock.NATURAL)
                    && p.getInventory().countItem(item(OUTSIDE.block())) == 0
                    && p.level().getBlockState(EDGE.pos()).getValue(VeinOreBlock.NATURAL),
                    "Lost natural support or forged a natural placement");
        });
        state("putBack", 1, true);
    }
}
