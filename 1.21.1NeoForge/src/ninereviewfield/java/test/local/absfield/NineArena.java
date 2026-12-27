package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BlossomWeaponStage;
import com.abyssredemption.absmod.item.Petalweaver;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Supply the entire kit once. Only cross the arena boundary between completed encounters. */
final class NineArena {
    static final BlockPos ALTAR = new BlockPos(404, 204, 404);
    static final Vec3 CENTER = Vec3.atBottomCenterOf(ALTAR.above());
    static final GuardianKind[] KINDS = GuardianKind.values();

    private NineArena() {}

    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(id)).orElseThrow();
    }

    static Item staff(GuardianKind kind) {
        return item(new BlossomWeaponStage(BladeRoute.NORMAL, kind.tier()).itemId("staff"));
    }

    static void stock(ServerPlayer player) {
        var inventory = player.getInventory();
        inventory.clearContent();
        inventory.setItem(0, new ItemStack(item("cherry_crystal"), 10));
        inventory.setItem(2, item("field_guide").getDefaultInstance());
        inventory.setItem(3, new ItemStack(Items.GOLDEN_APPLE, 9));
        for (var kind : KINDS) {
            inventory.setItem(9 + kind.ordinal(), staff(kind).getDefaultInstance());
            inventory.setItem(18 + kind.ordinal(), kind.offering().getDefaultInstance());
        }
        player.setItemSlot(EquipmentSlot.HEAD, Items.NETHERITE_HELMET.getDefaultInstance());
        player.setItemSlot(EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE.getDefaultInstance());
        player.setItemSlot(EquipmentSlot.LEGS, Items.NETHERITE_LEGGINGS.getDefaultInstance());
        player.setItemSlot(EquipmentSlot.FEET, Items.NETHERITE_BOOTS.getDefaultInstance());
        var protection = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.PROTECTION);
        for (var armor : player.getArmorSlots()) armor.enchant(protection, 4);
        player.inventoryMenu.broadcastFullState();
    }

    // Adapt GuardianGrounds' standard platform to a flat, lit, obstruction-free test area.
    private static void build(ServerLevel level) {
        var floor = level.dimension() == Level.NETHER ? Blocks.POLISHED_BLACKSTONE_BRICKS
                : level.dimension() == Level.END ? Blocks.PURPUR_BLOCK : Blocks.CHERRY_PLANKS;
        var ring = level.dimension() == Level.NETHER ? Blocks.POLISHED_BASALT
                : level.dimension() == Level.END ? Blocks.END_STONE_BRICKS : Blocks.CALCITE;
        for (int x = -25; x <= 25; ++x) for (int z = -25; z <= 25; ++z) {
            double distance = Math.hypot(x, z);
            if (distance > 25) continue;
            var material = Math.abs(distance - 10) < .55 || Math.abs(distance - 18) < .55 ? ring : floor;
            if (Math.floorMod(x, 5) == 2 && Math.floorMod(z, 5) == 2)
                material = level.dimension() == Level.NETHER ? Blocks.SHROOMLIGHT : Blocks.SEA_LANTERN;
            level.setBlock(ALTAR.offset(x, 0, z), material.defaultBlockState(), 2);
        }
    }

    static void prepare(ServerPlayer player, GuardianKind kind) {
        var level = player.server.getLevel(kind.dimension());
        check(level != null && player.level().getEntitiesOfClass(GuardianEncounter.class,
                new AABB(ALTAR).inflate(48), GuardianEncounter::isAlive).isEmpty(), "live boss at departure");
        if (level != player.level() || kind.tier() == 1) build(level);
        level.setDayTime(kind.isHart() ? 15000 : 5600);
        level.setBlockAndUpdate(ALTAR, kind.altar().defaultBlockState());
        var inventory = player.getInventory();
        int slot = 9 + kind.ordinal();
        var weapon = inventory.removeItemNoUpdate(slot);
        check(weapon.is(staff(kind)) && !weapon.isDamaged() && player.getOffhandItem().isEmpty(),
                "missing prepared equipment " + kind);
        inventory.setItem(slot, inventory.removeItemNoUpdate(1));
        inventory.setItem(1, weapon);
        var offering = inventory.removeItemNoUpdate(18 + kind.ordinal());
        check(offering.is(kind.offering()) && offering.getCount() == 1, "missing offering " + kind);
        player.setItemInHand(InteractionHand.OFF_HAND, offering);
        player.teleportTo(level, CENTER.x, CENTER.y + .125, CENTER.z + 2.8, Set.of(), 180, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        player.inventoryMenu.broadcastFullState();
        System.out.println("NINE_TRAVEL rank=" + kind.tier() + " world=" + level.dimension().location()
                + " altar=" + BuiltInRegistries.BLOCK.getKey(kind.altar()) + " gift=" + BuiltInRegistries.ITEM.getKey(kind.offering())
                + " weapon=" + BuiltInRegistries.ITEM.getKey(weapon.getItem()));
    }
}
