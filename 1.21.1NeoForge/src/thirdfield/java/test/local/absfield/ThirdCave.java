package test.local.absfield;

import static test.local.absfield.Journey.CAMP;
import static test.local.absfield.Journey.PICK;
import static test.local.absfield.Journey.item;
import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.spirit.ResonanceMenu;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Mine two natural veins in the sealed campaign using ordinary client attack input. */
final class ThirdCave {
    private static final BlockPos LOWER = new BlockPos(-305, -28, 1568);
    private static final BlockPos UPPER = new BlockPos(-315, 9, 1582);
    private final Journey j;
    private final ServerPlayer p;
    private final Company owner;
    // Reuse its existing client callback queue. We do not open the workshop.
    private final JourneyWorkshop client;
    private int mined, before;
    private long pressed;
    private boolean active;

    ThirdCave(Journey journey) {
        j = journey;
        p = j.p;
        owner = new Company(j);
        client = new JourneyWorkshop(j, "cave");
    }

    private int count(Item item) {
        return j.hands.count(item);
    }

    private void identity() {
        owner.identity(false, 2, 10);
        check(
                owner.soul().revision() == 399
                        && count(item("meow_blade_stage_2")) == 1
                        && count(Journey.CORE) == 1
                        && count(PICK) == 1
                        && p.blockPosition().equals(CAMP)
                        && p.isAlive()
                        && p.containerMenu == p.inventoryMenu,
                "Wrong campaign checkpoint");
    }

    void schedule() {
        identity();
        check(
                ResonanceMenu.costs(3)
                                .equals(
                                        List.of(
                                                new ResonanceMenu.Cost(Items.DIAMOND, 2),
                                                new ResonanceMenu.Cost(Items.LAPIS_LAZULI, 16)))
                        && p.totalExperience == 28
                        && count(Items.DIAMOND) == 0
                        && count(Items.LAPIS_LAZULI) == 0
                        && p.getInventory().getItem(14).is(PICK)
                        && p.getInventory().getItem(14).getDamageValue() == 24
                        && p.getInventory().getItem(5).isEmpty(),
                "Unexpected tools or materials");
        j.action(
                () -> {
                    j.hands.select(PICK);
                    j.until = j.now + 15;
                });
        // Each face is already exposed, except the back column which is uncovered by the first.
        client.send(mc -> mc.options.gamma().set(1.0));
        strike(LOWER, LOWER.south(), Direction.NORTH, "cave-diamond");
        strike(LOWER, LOWER.east(), Direction.WEST, null);
        for (int distance = 1; distance <= 2; ++distance) {
            var column = UPPER.north(distance);
            strike(UPPER, column.above(), Direction.SOUTH, distance == 1 ? "cave-lapis" : null);
            strike(UPPER, column, Direction.SOUTH, null);
        }
        j.visit(j.table);
        j.action(
                () -> {
                    identity();
                    check(
                            count(Items.DIAMOND) == 2
                                    && count(Items.LAPIS_LAZULI) >= 16
                                    && mined >= 4
                                    && mined <= 6
                                    && p.getMainHandItem().is(PICK)
                                    && p.getMainHandItem().getDamageValue() == 24 + mined
                                    && p.totalExperience > 28,
                            "Incomplete ore expedition");
                    System.out.println(
                            "CAVE_DONE tick="
                                    + j.now
                                    + " diamonds="
                                    + count(Items.DIAMOND)
                                    + " lapis="
                                    + count(Items.LAPIS_LAZULI)
                                    + " mined="
                                    + mined
                                    + " wear="
                                    + p.getMainHandItem().getDamageValue()
                                    + " xp="
                                    + p.totalExperience);
                    j.hands.select(item("meow_blade_stage_2"));
                    j.mark("cave-ready");
                });
        client.send(mc -> KeyMapping.click(mc.options.keyInventory.getKey()));
        client.send(mc -> check(mc.screen instanceof InventoryScreen, "Missing materials screen"));
        j.photo("cave-ready");
        client.send(mc -> mc.screen.onClose());
    }

    private boolean loaded(BlockPos pos) {
        return j.level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    private static String xyz(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    private static boolean aligned(HitResult hit, BlockPos target, Direction face) {
        return hit instanceof BlockHitResult ray
                && ray.getType() == HitResult.Type.BLOCK
                && ray.getBlockPos().equals(target)
                && ray.getDirection() == face;
    }

    private void strike(BlockPos feet, BlockPos target, Direction face, String photo) {
        boolean diamond = feet.equals(LOWER);
        Block ore = diamond ? Blocks.DEEPSLATE_DIAMOND_ORE : Blocks.LAPIS_ORE;
        Item drop = diamond ? Items.DIAMOND : Items.LAPIS_LAZULI;
        var aim = Vec3.atCenterOf(target).relative(face, .40);
        j.action(
                () -> {
                    before = count(drop);
                    active = before < (diamond ? 2 : 16);
                    if (!active) return;
                    check(
                            loaded(feet)
                                    && loaded(target)
                                    && SupplySpot.dry(j.level, feet)
                                    && j.level.getBlockState(target).is(ore)
                                    && j.level.getBlockState(target.relative(face)).isAir(),
                            "Missing exposed face or dry footing at " + target);
                    if (!p.blockPosition().equals(feet)) j.hands.travel(feet, aim);
                    else p.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
                    j.until = j.now + 18;
                });
        if (photo != null) j.photo(photo);
        j.action(
                () -> {
                    if (!active) return;
                    var tool = p.getMainHandItem();
                    var state = j.level.getBlockState(target);
                    check(
                            p.blockPosition().equals(feet)
                                    && p.onGround()
                                    && !p.isInWater()
                                    && state.is(ore)
                                    && tool.is(PICK)
                                    && !tool.isEnchanted()
                                    && tool.getDamageValue() == 24 + mined
                                    && p.canInteractWithBlock(target, 0)
                                    && p.hasCorrectToolForDrops(state, j.level, target)
                                    && aligned(
                                            p.pick(p.blockInteractionRange(), 1, true),
                                            target,
                                            face),
                            "Missing tool, footing or server ray at " + target);
                    pressed = j.now;
                    System.out.println(
                            "CAVE_AIM tick="
                                    + j.now
                                    + " pos="
                                    + xyz(target)
                                    + " feet="
                                    + xyz(feet)
                                    + " face="
                                    + face
                                    + " ore="
                                    + BuiltInRegistries.BLOCK.getKey(ore)
                                    + " wear="
                                    + tool.getDamageValue()
                                    + " before="
                                    + before);
                });
        client.send(
                mc -> {
                    if (!active) return;
                    check(
                            mc.screen == null
                                    && mc.player.getMainHandItem().is(PICK)
                                    && mc.player.blockPosition().equals(feet)
                                    && !mc.options.keyAttack.isDown()
                                    && aligned(mc.hitResult, target, face),
                            "Lost client ray at " + target);
                    KeyMapping.click(mc.options.keyAttack.getKey());
                    mc.options.keyAttack.setDown(true);
                    System.out.println("CAVE_KEY pos=" + xyz(target) + " down=true");
                });
        j.steps.add(
                () -> {
                    if (!active) return true;
                    var state = j.level.getBlockState(target);
                    check(
                            (state.is(ore) || state.isAir()) && j.now - pressed < 110,
                            "Ore did not break at " + target);
                    if (!state.isAir()) return false;
                    System.out.println("CAVE_BREAK tick=" + j.now + " pos=" + xyz(target));
                    return true;
                });
        client.send(
                mc -> {
                    if (!active) return;
                    mc.options.keyAttack.setDown(false);
                    System.out.println("CAVE_KEY pos=" + xyz(target) + " down=false");
                });
        j.action(
                () -> {
                    if (active) j.until = j.now + 30;
                });
        j.action(
                () -> {
                    if (!active) return;
                    int assisted = 0;
                    // Only the ordinary pickup callback is allowed once the real drop's delay has
                    // ended.
                    for (var entity :
                            j.level.getEntitiesOfClass(
                                    ItemEntity.class, new AABB(target).inflate(2))) {
                        if (entity.isAlive()
                                && !entity.hasPickUpDelay()
                                && entity.getItem().is(drop)
                                && p.distanceToSqr(entity) < 36) {
                            int amount = count(drop);
                            entity.playerTouch(p);
                            assisted += count(drop) - amount;
                        }
                    }
                    var tool = p.getMainHandItem();
                    int gained = count(drop) - before;
                    ++mined;
                    check(
                            tool.is(PICK)
                                    && tool.getDamageValue() == 24 + mined
                                    && j.level.getBlockState(target).isAir()
                                    && (diamond ? gained == 1 : gained >= 4 && gained <= 9),
                            "Wrong wear or drops at " + target);
                    System.out.println(
                            "CAVE_TAKE tick="
                                    + j.now
                                    + " pos="
                                    + xyz(target)
                                    + " item="
                                    + drop
                                    + " gained="
                                    + gained
                                    + " total="
                                    + count(drop)
                                    + " assisted="
                                    + assisted
                                    + " wear="
                                    + tool.getDamageValue()
                                    + " xp="
                                    + p.totalExperience);
                    j.until = j.now + 10;
                });
    }
}
