package test.local.absfield;

import static test.local.absfield.GeologyField.check;
import static test.local.absfield.GeologyLane.Pick;
import static test.local.absfield.GeologyLane.item;

import com.abyssredemption.absmod.survey.VeinOreBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Match actual server breaks to the client ray, then collect only the resulting drops after their normal delay. */
final class GeologyMining {
    private ServerPlayer owner;
    private GeologyLane lane;
    private Pick tool;
    private String label;
    private int before, time, count;
    private boolean mismatch;

    GeologyMining() {
        NeoForge.EVENT_BUS.addListener(this::observed);
    }

    private void observed(BlockEvent.BreakEvent event) {
        if (owner == null || event.getPlayer() != owner) return;
        ++count;
        if (lane == null || !event.getPos().equals(lane.pos()) || event.getState().getBlock().asItem() != item(lane.block())) {
            mismatch = true;
        }
    }

    private String result() { return tool == Pick.SILK ? lane.block() : lane.drop(); }

    void begin(ServerPlayer p, GeologyLane lane, Pick tool, String label) {
        check(!mismatch && this.lane == null && p.level().dimension() == lane.level()
                && p.onGround() && p.gameMode.isSurvival() && p.blockPosition().equals(lane.feet()), "Position " + label);
        this.owner = p;
        this.lane = lane;
        this.tool = tool;
        this.label = label;
        count = 0;
        var state = p.level().getBlockState(lane.pos());
        boolean natural = !label.equals("placed");
        check(state.getBlock().asItem() == item(lane.block()) && p.canInteractWithBlock(lane.pos(), 0)
                && (lane.old() ? !state.hasProperty(VeinOreBlock.NATURAL) : state.getValue(VeinOreBlock.NATURAL) == natural)
                && p.hasCorrectToolForDrops(state, p.level(), lane.pos()) == (tool != Pick.WRONG),
                "Invalid test block or tool " + state);
        before = p.getInventory().countItem(item(result()));
        check(p.level().getEntitiesOfClass(ItemEntity.class, new AABB(lane.pos()).inflate(2)).isEmpty(), "Stray drop");
        time = p.server.getTickCount();
        System.out.println("GEOLOGY_PICK " + label + " tool=" + BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem())
                + " method=" + tool + " natural=" + (lane.old() ? "-" : natural));
    }

    void finish(ServerPlayer p) {
        int elapsed = p.server.getTickCount() - time;
        check(!mismatch && count == 1 && elapsed > 10 && p == owner && p.isAlive() && p.level().isEmptyBlock(lane.pos()),
                "Unobserved or repeated harvest " + label);
        var expected = item(result());
        for (var drop : p.level().getEntitiesOfClass(ItemEntity.class, new AABB(lane.pos()).inflate(2))) {
            check(!drop.hasPickUpDelay() && drop.getItem().is(expected) && drop.distanceToSqr(p) < 16, "Unexpected drop");
            drop.playerTouch(p);
        }
        int gained = p.getInventory().countItem(expected) - before;
        check(tool == Pick.FORTUNE ? gained >= 1 && gained <= 4 : gained == (tool == Pick.WRONG ? 0 : 1),
                "Unexpected yield " + label + " " + gained);
        var held = p.getMainHandItem();
        check(tool == Pick.FINAL ? held.isEmpty() || held.is(expected) : held.getDamageValue() == 1, "Pick wear " + held);
        System.out.println("GEOLOGY_BREAK " + label + " gained=" + gained + " item=" + result()
                + " elapsed=" + elapsed + " broken=" + (tool == Pick.FINAL));
        lane = null;
    }

    static void holdSample(ServerPlayer p) {
        var inv = p.getInventory();
        var ore = item(GeologyLane.OUTSIDE.block());
        check(inv.countItem(ore) == 1 && p.getMainHandItem() == inv.getItem(7), "No real silk sample");
        GeologyLane.keepTool(p);
        int source = inv.findSlotMatchingItem(ore.getDefaultInstance());
        check(source >= 0 && source != 7, "No carried ore");
        inv.setItem(7, inv.removeItemNoUpdate(source));
        p.inventoryMenu.broadcastFullState();
    }
}
