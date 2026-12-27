package test.local.absfield;

import static test.local.absfield.TreasureField.check;
import static test.local.absfield.TreasureField.server;
import static test.local.absfield.TreasureSites.item;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BlossomWeaponStage;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** Controlled gear and travel between sites. Full boss health, normal ritual, regular attacks, no staff swap. */
final class TreasureRitual {
    private static final BlockPos ALTAR = new BlockPos(404, 234, 404);
    static final Vec3 CENTER = Vec3.atBottomCenterOf(ALTAR.above());
    private final TreasureField run;
    private final GuardianKind kind;
    private final int index;
    private final TreasureSteps walk = new TreasureSteps();
    private ServerPlayer owner;
    private GuardianEncounter boss;
    private int beforeWins, beforeTrophies, beforeWear, beforeKills;
    private int deaths;
    private boolean ownerHit;

    TreasureRitual(TreasureField run, int index) {
        this.run = run;
        this.index = index;
        this.kind = TreasureSites.site(index).guardian();
        NeoForge.EVENT_BUS.addListener(this::death);
    }

    static Item staff() {
        return item(new BlossomWeaponStage(BladeRoute.NORMAL, 9).itemId("staff"));
    }

    static void base(ServerPlayer p) {
        var level = p.serverLevel();
        for (int x = -23; x <= 23; ++x) for (int z = -23; z <= 23; ++z) {
            var pos = ALTAR.offset(x, 0, z);
            check(level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above()), "Arena was not empty");
            var tile = Math.floorMod(x, 5) == 2 && Math.floorMod(z, 5) == 2 ? Blocks.SEA_LANTERN : Blocks.CHERRY_PLANKS;
            level.setBlock(pos, tile.defaultBlockState(), 2);
        }
        level.setBlockAndUpdate(ALTAR.above().east(3), Blocks.CHEST.defaultBlockState());
        camp(p);
        p.setItemSlot(EquipmentSlot.HEAD, Items.NETHERITE_HELMET.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.LEGS, Items.NETHERITE_LEGGINGS.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.FEET, Items.NETHERITE_BOOTS.getDefaultInstance());
        var protection = p.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.PROTECTION);
        for (var armor : p.getArmorSlots()) armor.enchant(protection, 4);
        var inv = p.getInventory();
        for (int i = 0; i < 9; i++) if (!inv.getItem(i).isEmpty()) {
            check(inv.getItem(27 + i).isEmpty(), "Occupied gear space");
            inv.setItem(27 + i, inv.removeItemNoUpdate(i));
        }
        var weapon = staff().getDefaultInstance();
        check(WeaponMastery.imprint(weapon, 1, 1), "Cannot prepare tempered staff");
        inv.setItem(0, item("field_guide").getDefaultInstance());
        inv.setItem(1, weapon);
        inv.setItem(3, new ItemStack(Items.GOLDEN_APPLE, 6));
        p.setItemInHand(InteractionHand.OFF_HAND, Items.SPYGLASS.getDefaultInstance());
        p.inventoryMenu.broadcastFullState();
    }

    static void camp(ServerPlayer p) {
        p.teleportTo(p.serverLevel(), CENTER.x + 2, CENTER.y + .125, CENTER.z, Set.of(), 180, -35);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    static void decoy(ServerPlayer p) {
        var fake = ALTAR.above().east(3);
        check(p.serverLevel().getBlockState(fake).is(Blocks.CHEST) && p.blockPosition().distSqr(fake) == 1,
                "Missing fake chest");
    }

    private void prepare(ServerPlayer player) {
        owner = player;
        var level = player.serverLevel();
        level.setDayTime(kind.isHart() ? 15000 : 6000);
        var inv = player.getInventory();
        int slot = TreasureSites.kit(index);
        var crystal = inv.removeItemNoUpdate(slot);
        var altar = inv.removeItemNoUpdate(slot + 1);
        var offering = inv.removeItemNoUpdate(slot + 2);
        check(crystal.is(item("cherry_crystal")) && crystal.getCount() == 1 && altar.is(kind.altar().asItem())
                && altar.getCount() == 1 && offering.is(kind.offering()) && offering.getCount() == 1, "Wrong native supplies");
        for (int reserved : new int[]{2, 4}) if (!inv.getItem(reserved).isEmpty()) {
            int free = 5;
            while (free < inv.items.size() && !inv.getItem(free).isEmpty()) free++;
            check(free < inv.items.size(), "No space for prior trophy");
            inv.setItem(free, inv.removeItemNoUpdate(reserved));
        }
        check(inv.getItem(2).isEmpty() && inv.getItem(4).isEmpty() && player.getOffhandItem().is(Items.SPYGLASS),
                "Unexpected current kit");
        inv.setItem(2, crystal);
        inv.setItem(4, player.getOffhandItem());
        player.setItemInHand(InteractionHand.OFF_HAND, offering);
        level.removeBlock(ALTAR.above().east(3), false);
        level.setBlockAndUpdate(ALTAR, kind.altar().defaultBlockState());
        player.teleportTo(level, CENTER.x, CENTER.y + .125, CENTER.z + 2.8, Set.of(), 180, -30);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.inventoryMenu.broadcastFullState();
        beforeWins = GuardianReviews.snapshot(player, kind).wins();
        beforeTrophies = inv.countItem(item(kind.trophy()));
        beforeWear = inv.getItem(1).getDamageValue();
        beforeKills = WeaponMastery.read(inv.getItem(1)).kills();
    }

    private void death(LivingDeathEvent event) {
        if (event.getEntity() != boss) return;
        deaths++;
        ownerHit = event.getSource().getEntity() == owner;
    }

    private boolean summoned(ServerPlayer player) {
        var list = player.serverLevel().getEntitiesOfClass(GuardianEncounter.class, new AABB(ALTAR).inflate(15));
        if (list.isEmpty()) return false;
        check(list.size() == 1, "Duplicated guardian");
        boss = list.getFirst();
        check(boss.kind() == kind && boss.isAlive() && !boss.isNoAi() && boss.getHealth() == kind.health()
                && boss.getHealth() == boss.getMaxHealth() && player.getOffhandItem().isEmpty()
                && player.getInventory().getItem(2).isEmpty(), "Summon failed " + index);
        System.out.println("TREASURE_DUEL index=" + index + " guardian=" + kind.id() + " health=" + boss.getHealth());
        return true;
    }

    private void finish(ServerPlayer player) {
        var stats = GuardianReviews.snapshot(player, kind);
        var inv = player.getInventory();
        var wand = inv.getItem(1);
        var mastery = WeaponMastery.read(wand);
        check(player == owner && player.isAlive() && boss.isDeadOrDying() && ownerHit && deaths == 1
                && stats.wins() == beforeWins + 1 && stats.hits() > 0 && stats.last() > 0
                && mastery.kills() == beforeKills + 1 && mastery.points() == 5 * mastery.kills() && mastery.rank() == 1
                && wand.getDamageValue() > beforeWear && inv.countItem(item(kind.trophy())) == beforeTrophies + 1,
                "Victory settlement " + index + " " + stats + " " + mastery);
        check(player.getOffhandItem().isEmpty() && inv.getItem(4).is(Items.SPYGLASS),
                "Offhand changed");
        player.setItemInHand(InteractionHand.OFF_HAND, inv.removeItemNoUpdate(4));
        player.serverLevel().setBlockAndUpdate(ALTAR.above().east(3), Blocks.CHEST.defaultBlockState());
        player.serverLevel().setDayTime(6000);
        camp(player);
        player.inventoryMenu.broadcastFullState();
        System.out.println("TREASURE_WIN index=" + index + " wins=" + stats.wins() + " ticks=" + stats.last()
                + " hits=" + stats.hits() + " losses=" + stats.losses() + " kills=" + mastery.kills()
                + " points=" + mastery.points() + " wear=" + wand.getDamageValue());
    }

    void challenge() {
        run.step("ritual kit", 20, this::prepare);
        run.until("loaded altar", mc -> mc.player.onGround() && mc.player.getOffhandItem().is(kind.offering())
                && mc.level.getBlockState(ALTAR).is(kind.altar()));
        run.slot(3);
        run.act("eat apple", 34, mc -> {
            check(mc.player.getMainHandItem().is(Items.GOLDEN_APPLE), "No golden apple");
            mc.options.keyUse.setDown(true);
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.act("release apple", 3, TreasureField::release);
        run.slot(2);
        run.act("sneak", 6, mc -> mc.options.keyShift.setDown(true));
        run.until("aim altar", mc -> {
            var target = CENTER.add(0, -.01, 0).subtract(mc.player.getEyePosition());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-target.x, target.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(target.y, target.horizontalDistance())));
            return mc.player.isShiftKeyDown() && mc.player.getMainHandItem().is(item("cherry_crystal"))
                    && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                    && hit.getDirection() == Direction.UP && hit.getBlockPos().equals(ALTAR);
        });
        run.act("invoke", 1, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("live full-health guardian", mc -> server(mc, this::summoned));
        run.act("release shift", 1, TreasureField::release);
        run.slot(1);
        run.until("live guardian", mc -> mc.level.getEntity(boss.getId()) instanceof GuardianEncounter);
        run.photo("guardian-" + index);
        run.until("fight " + index, mc -> {
            if (server(mc, p -> deaths == 1)) {
                TreasureSteps.release(mc);
                return true;
            }
            if (mc.level.getEntity(boss.getId()) instanceof GuardianEncounter target && target.isAlive()) {
                check(target.kind() == kind && mc.player.getMainHandItem().is(staff()), "Unexpected combatant");
                walk.steer(mc, target);
            } else TreasureSteps.release(mc);
            return false;
        });
        run.act("settle", 34, TreasureField::release);
        run.step("personal victory", 10, this::finish);
        run.slot(0);
    }
}
