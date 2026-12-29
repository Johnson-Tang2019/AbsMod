package test.local.absfield;

import static test.local.absfield.PicnicField.check;
import static test.local.absfield.PicnicField.server;
import static test.local.absfield.PicnicTable.item;

import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.spirit.Picnic;
import com.abyssredemption.absmod.survey.Homecoming;
import com.abyssredemption.absmod.survey.PicnicCamp;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Three distinct tempered originals in one survival world. Only verified game actions can advance a trip. */
final class RangedHomecoming {
    static final BlockPos ALTAR = new BlockPos(0, 236, 0);
    static final boolean DARK = Boolean.getBoolean("absmod.rangedDark");
    private static final List<Role> ROLES = List.of(Role.BOW, Role.STAFF, Role.GUN);
    private static final List<GuardianKind> DUSK = List.of(GuardianKind.MOONVEIL_HART,
            GuardianKind.SPRING_FOX, GuardianKind.DEW_CRANE);
    private static final int PICK = 6, CRYSTAL = 7, SNACK = 8;
    private final PicnicField run;
    private final PicnicTable table = new PicnicTable();
    private final RangedBattle combat = new RangedBattle();
    private final UUID[] originals = new UUID[3];
    private List<RecoveryOre> veins;
    private int priorOpals;
    private long best;
    private long campAfter;

    RangedHomecoming(PicnicField run) { this.run = run; }

    private static GuardianKind opponent(int round) {
        return DARK ? DUSK.get(round) : GuardianKind.BELL_HARE;
    }

    void schedule() {
        run.step("prepare remote trials", 15, this::setup);
        for (int i = 0; i < ROLES.size(); i++) {
            sample(i);
            duel(i);
            picnic(i);
        }
        run.step("verify completed journeys", 4, p -> {
            var done = Homecoming.snapshot(p);
            check(done.available() && done.stage() == 0 && done.completions() == 3 && done.bestTicks() == best,
                    "Completion replayed during recall");
            for (int i = 0; i < ROLES.size(); i++) {
                var stack = p.getInventory().getItem(3 + i);
                check(originals[i].equals(stack.get(WeaponMastery.COMPONENT).id())
                        && WeaponMastery.read(stack).points() == 5 && WeaponMastery.read(stack).kills() == 1,
                        "Lost or duplicated credit " + ROLES.get(i));
            }
            System.out.println("TRANGE_DONE owner=" + p.getUUID() + " best=" + best);
        });
    }

    private void setup(ServerPlayer p) {
        var old = Homecoming.snapshot(p);
        check(old.available() && old.stage() == 0 && old.completions() == 0, "Not a new save");
        veins = RecoveryOre.scan(p, 1, 2).stream().sorted(Comparator.comparing(RecoveryOre::deep)).toList();
        var level = p.serverLevel();
        for (var pos : BlockPos.betweenClosed(ALTAR.offset(-12, 0, -12), ALTAR.offset(12, 0, 12))) {
            check(level.isEmptyBlock(pos), "Occupied combat deck");
            level.setBlockAndUpdate(pos.immutable(), (pos.equals(ALTAR) ? Blocks.CHERRY_PLANKS : Blocks.QUARTZ_BLOCK)
                    .defaultBlockState());
        }
        level.setDayTime(6000);
        move(p, .5, 2.85);
        var bag = p.getInventory();
        for (int i = 0; i < 10; i++) if (!bag.getItem(i).isEmpty()) {
            check(bag.getItem(26 + i).isEmpty(), "Occupied kit slot");
            bag.setItem(26 + i, bag.removeItemNoUpdate(i));
        }
        var weapons = List.of(item(DARK ? "dark_blossom_bow_stage_8" : "blossom_bow_stage_9"),
                item(DARK ? "dark_blossom_staff_stage_8" : "blossom_staff_stage_9"), RoleGun.supply(p));
        for (int i = 0; i < weapons.size(); i++) {
            var stack = weapons.get(i);
            check(WeaponMastery.imprint(stack, 1, 1) && WeaponMastery.read(stack).points() == 0,
                    "Cannot supply fresh tempered weapon");
            originals[i] = stack.get(WeaponMastery.COMPONENT).id();
            bag.setItem(3 + i, stack);
        }
        check(Set.of(originals).size() == 3 && RoleGun.rounds(weapons.get(2)) == (DARK ? 38 : 40), "Unexpected kit");
        bag.setItem(PICK, new ItemStack(Items.IRON_PICKAXE));
        bag.setItem(CRYSTAL, item("cherry_crystal").copyWithCount(3));
        bag.setItem(9, new ItemStack(Items.ARROW, 32));
        p.setItemSlot(EquipmentSlot.HEAD, Items.NETHERITE_HELMET.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.LEGS, Items.NETHERITE_LEGGINGS.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.FEET, Items.NETHERITE_BOOTS.getDefaultInstance());
        var protection = p.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.PROTECTION);
        for (var armor : p.getArmorSlots()) armor.enchant(protection, 4);
        p.inventoryMenu.broadcastFullState();
        System.out.println("TRANGE_KIT dark=" + DARK + " owner=" + p.getUUID() + " bow=" + originals[0] + " staff=" + originals[1]
                + " gun=" + originals[2]);
    }

    static void move(ServerPlayer p, double x, double z) {
        p.teleportTo(p.serverLevel(), x, ALTAR.getY() + 1.125, z, Set.of(), 180, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    static void aim(Minecraft mc, Vec3 point) {
        var d = point.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    private static void press(KeyMapping key) {
        key.setDown(true);
        KeyMapping.click(key.getKey());
    }

    private static void clearSlot(ServerPlayer p, int slot) {
        var bag = p.getInventory();
        if (bag.getItem(slot).isEmpty()) return;
        int free = bag.getFreeSlot();
        check(free >= 0, "No free inventory slot");
        bag.setItem(free, bag.removeItemNoUpdate(slot));
    }

    private void state(ServerPlayer p, int round, int step) {
        var trip = Homecoming.snapshot(p);
        int count = round + (step == 0 ? 1 : 0);
        int slot = Homecoming.slot(p);
        check(p.isAlive() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && !p.getAbilities().invulnerable
                && trip.available() && trip.stage() == step && trip.completions() == count
                && (step == 0 ? trip.weapon() == null && slot == -1 && trip.elapsedTicks() == 0
                : originals[round].equals(trip.weapon()) && trip.role() == ROLES.get(round)
                && slot == (step == 1 ? 40 : 3 + round)), "Unexpected progress " + trip + " slot=" + slot);
        if (step == 0) best = best == 0 ? trip.lastTicks() : Math.min(best, trip.lastTicks());
        check(trip.bestTicks() == best && (count > 0) == (trip.lastTicks() > 0), "Wrong best time");
        System.out.println("TRANGE_STATE role=" + ROLES.get(round) + " step=" + step + " slot=" + slot
                + " count=" + count + " weapon=" + trip.weapon() + " elapsed=" + trip.elapsedTicks()
                + " last=" + trip.lastTicks() + " best=" + trip.bestTicks() + " tick=" + p.level().getGameTime());
    }

    private void sample(int round) {
        int slot = 3 + round;
        run.slot(PICK);
        run.step("visit natural opal", 12, p -> {
            var vein = veins.get(round);
            vein.travel(p);
            check(p.getOffhandItem().isEmpty() && p.level().getBlockState(vein.sample()).getValue(VeinOreBlock.NATURAL)
                    && Homecoming.snapshot(p).stage() == 0, "Invalid start");
            priorOpals = p.getInventory().countItem(item("dawn_opal").getItem());
            var stack = p.getInventory().removeItemNoUpdate(slot);
            check(originals[round].equals(stack.get(WeaponMastery.COMPONENT).id()), "Missing original");
            p.setItemInHand(InteractionHand.OFF_HAND, stack);
            p.inventoryMenu.broadcastFullState();
            check(Homecoming.ready(p, stack), "Weapon cannot start trip");
        });
        run.until("arrive", mc -> mc.player.onGround() && mc.player.blockPosition().equals(veins.get(round).feet()));
        run.act("face sample", 4, mc -> aim(mc, Vec3.atCenterOf(veins.get(round).sample())));
        run.until("ray hits sample", mc -> mc.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(veins.get(round).sample()));
        run.act("mine", 0, mc -> press(mc.options.keyAttack));
        run.until("break worldgen ore", mc -> {
            if (!mc.level.isEmptyBlock(veins.get(round).sample())) return false;
            PicnicField.release(mc);
            return true;
        });
        run.act("wait for pickup", 22, PicnicField::release);
        run.step("verify sample", 18, p -> {
            var vein = veins.get(round);
            var opal = item("dawn_opal").getItem();
            for (var drop : p.serverLevel().getEntitiesOfClass(ItemEntity.class, new AABB(vein.sample()).inflate(2))) {
                if (!drop.getItem().is(opal)) continue;
                check(!drop.hasPickUpDelay() && drop.distanceToSqr(p) < 16, "Unreachable opal");
                drop.playerTouch(p);
            }
            check(p.getInventory().countItem(opal) == priorOpals + 1 && p.serverLevel().isEmptyBlock(vein.sample())
                    && p.getMainHandItem().getDamageValue() == round + 1, "No new ore drop or wrong pick wear");
            state(p, round, 1);
            System.out.println("TRANGE_MINE role=" + ROLES.get(round) + " deep=" + vein.deep()
                    + " pos=" + vein.sample().toShortString().replace(" ", ""));
            var original = p.getOffhandItem();
            p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            clearSlot(p, slot);
            p.getInventory().setItem(slot, original);
            move(p, .5, 2.85);
            p.inventoryMenu.broadcastFullState();
            check(Homecoming.slot(p) == slot, "Wrong weapon slot");
        });
    }

    private void duel(int round) {
        var kind = opponent(round);
        run.slot(CRYSTAL);
        run.step("prepare ritual", 6, p -> {
            check(p.getMainHandItem().is(item("cherry_crystal").getItem()) && p.getMainHandItem().getCount() == 3 - round,
                    "Wrong ritual supply");
            p.serverLevel().setBlockAndUpdate(ALTAR, kind.altar().defaultBlockState());
            p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(kind.offering()));
            p.getFoodData().setFoodLevel(20);
            p.inventoryMenu.broadcastFullState();
            combat.prepare(p, ROLES.get(round), originals[round], kind);
        });
        if (kind.isHart()) {
            offer();
            run.photo("daylight");
            run.step("reject daytime offering", 6, p -> {
                combat.rejected(p);
                p.serverLevel().setDayTime(16000);
            });
        }
        offer();
        run.until("guardian", mc -> server(mc, combat::present));
        run.slot(3 + round);
        run.until("first effective hit", combat::firstHit);
        run.photo("fight-" + round);
        if (DARK) {
            run.until("reach half health", combat::ascension);
            run.act("wait for second phase metadata", 5, PicnicField::release);
            run.photo("awakened-" + round);
        }
        run.until("finish the duel", combat::fight);
        run.act("settle victory", 48, PicnicField::release);
        run.step("verify solo attribution", 4, p -> {
            combat.verify(p, round);
            state(p, round, 2);
            // A real attack prevents personal waypoints for 300 server ticks. Let combat expire normally.
            campAfter = p.serverLevel().getGameTime() + 305;
        });
    }

    private void offer() {
        run.act("sneak", 8, mc -> mc.options.keyShift.setDown(true));
        run.act("face altar", 6, mc -> aim(mc, Vec3.atLowerCornerOf(ALTAR).add(.5, .99, .5)));
        run.until("altar", mc -> mc.player.isShiftKeyDown() && mc.hitResult instanceof BlockHitResult hit
                && hit.getDirection() == Direction.UP && hit.getBlockPos().equals(ALTAR));
        run.act("offer", 1, mc -> press(mc.options.keyUse));
        run.act("release", 3, PicnicField::release);
    }

    private void picnic(int round) {
        run.slot(0);
        run.step("invite a new guest", 20, p -> {
            var bag = p.getInventory();
            if (round == 0) {
                var center = PicnicTable.TABLE;
                var level = p.serverLevel();
                for (var pos : BlockPos.betweenClosed(center.offset(-8, -1, -9), center.offset(8, 6, 6)))
                    if (!level.isEmptyBlock(pos)) level.setBlockAndUpdate(pos.immutable(), Blocks.AIR.defaultBlockState());
                table.setup(p);
                for (int i = 3; i <= SNACK; ++i) bag.setItem(i, bag.removeItemNoUpdate(18 + i));
                p.inventoryMenu.broadcastFullState();
            } else {
                PicnicTable.look(p, false);
                table.resume(p);
            }
            check(Homecoming.slot(p) == 3 + round, "Original lost during manifestation");
        });
        run.until("table", mc -> mc.player.onGround());
        if (round == 2) {
            run.until("leave combat", mc -> server(mc, p -> p.serverLevel().getGameTime() >= campAfter));
            run.slot(2);
            run.act("face sky", 4, mc -> mc.player.setXRot(-60));
            run.act("sneak", 5, mc -> mc.options.keyShift.setDown(true));
            run.act("mark camp", 4, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
            run.act("release", 5, PicnicField::release);
            run.step("check personal camp", 4, p -> {
                check(PicnicCamp.nearby(p, PicnicTable.TABLE), "Missing camp");
                p.serverLevel().setDayTime(16000);
            });
        }
        run.slot(1);
        run.step("ring bell", 9, p -> table.invite(p, round));
        run.until("guest served", mc -> server(mc, p -> table.served(p, round)));
        run.act("watch guest", 5, mc -> {
            mc.player.setYRot(0);
            mc.player.setXRot(13);
        });
        run.photo("meal-" + round);
        run.step("select snack", 3, p -> {
            var food = round == 0 ? table.food(0) : round == 1 ? table.food(2) : table.treat();
            check(Picnic.snapshot(p).wish().accepts(food) == (round > 0), "Unexpected wish");
            p.getFoodData().setFoodLevel(food.drink() ? 20 : 8);
            clearSlot(p, SNACK);
            p.getInventory().setItem(SNACK, item(food.id()));
            p.inventoryMenu.broadcastFullState();
        });
        run.slot(SNACK);
        run.act("clear air", 5, mc -> mc.player.setXRot(-60));
        run.act("eat", 35, mc -> press(mc.options.keyUse));
        run.act("finish", 25, PicnicField::release);
        run.step("meal accepted", 4, p -> {
            table.preserved(p);
            check(Picnic.snapshot(p) == null, "Meal still open");
            state(p, round, 0);
        });
        run.slot(0);
        run.step("recall", 10, table::recall);
    }
}
