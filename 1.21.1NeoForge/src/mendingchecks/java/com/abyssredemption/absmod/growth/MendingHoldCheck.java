package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.combat.AttackInputTracker;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.MeowBladeStage;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulReference;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.fml.loading.LoadingModList;

/** Isolated JVM. Real game components, unmodified input tracker and private client predicate. No world or orb simulation. */
public final class MendingHoldCheck {
    private static final UUID OWNER = new UUID(17, 42), OTHER = new UUID(17, 43);
    private static final WeaponMastery.Progress BASE = new WeaponMastery.Progress(12, 12, 2, 1);
    private static Item blade, second;
    private static Holder<Enchantment> mending, unbreaking;
    private static Method synchronizedBlade;
    private static int keep, stop;

    private static void require(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }

    private static void prepare() throws Exception {
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Register two test-only item types in this process. Never run this fixture in a game or mod loader.
        var registry = (MappedRegistry<Item>) BuiltInRegistries.ITEM;
        registry.unfreeze();
        blade = Registry.register(registry, ResourceLocation.fromNamespaceAndPath("absmod", "probe_one"),
                new MeowBladeItem(new Item.Properties()));
        second = Registry.register(registry, ResourceLocation.fromNamespaceAndPath("absmod", "probe_two"),
                new MeowBladeItem(new Item.Properties(), MeowBladeStage.STAGE_2));
        registry.freeze();
        var enchantments = VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT);
        mending = enchantments.getOrThrow(Enchantments.MENDING);
        unbreaking = enchantments.getOrThrow(Enchantments.UNBREAKING);
        synchronizedBlade = BladeCombatClient.class.getDeclaredMethod("synchronizedBlade", ItemStack.class, ItemStack.class);
        synchronizedBlade.setAccessible(true);
    }

    private static ItemStack sample(Item item, UUID id, int wear, boolean enchant, int kills,
                                    int points, int rank, int primary, int reserve, int uses) {
        var stack = new ItemStack(item);
        stack.setDamageValue(wear);
        if (enchant) stack.enchant(mending, 1);
        if (id != null) stack.set(WeaponMastery.COMPONENT, new WeaponMastery.Record(id,
                new WeaponMastery.Progress(kills, points, rank, primary)));
        var data = new CompoundTag();
        data.putInt("test:other", 7);
        if (uses > 0) {
            require(ReserveArts.replace(data, id, new ReserveArts.Slot(true, 0, 0),
                    new ReserveArts.Slot(true, reserve, uses)), "fixture charge");
        }
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }

    private static ItemStack original(int damage, int kills, int uses) {
        return sample(blade, OWNER, damage, true, BASE.kills() + kills, BASE.points() + kills,
                BASE.rank(), BASE.art(), 3, uses);
    }

    private static ItemStack wear(ItemStack before, int value) {
        var after = before.copy();
        after.setDamageValue(value);
        return after;
    }

    private static void run(String label, boolean expected, ItemStack before, ItemStack after) throws Exception {
        var old = before.copy();
        var next = after.copy();
        var tracker = new AttackInputTracker();
        tracker.tick(0, false, true, before, 2);
        var held = tracker.tick(1, true, true, before, 2);
        require(held != null && held.held(), label + " start");
        boolean matched = (boolean) synchronizedBlade.invoke(null, before, after);
        require(matched == expected, label);
        require(ItemStack.matches(before, old) && ItemStack.matches(after, next), label + " mutation");
        if (matched) tracker.replaceWeapon(before, after);
        var input = tracker.tick(2, true, true, after, 2);
        if (expected) {
            require(input == null, label + " extra input");
            var pulse = tracker.tick(100, true, true, after, 2);
            require(pulse != null && pulse.held() && pulse.epoch() == held.epoch(), label + " changed epoch");
            require(!tracker.tick(101, true, true, after, 3).held(), label + " switched slot");
            ++keep;
        } else {
            require(input != null && !input.held() && input.epoch() == held.epoch(), label + " stop");
            require(tracker.tick(100, true, true, after, 2) == null, label + " resumed without release");
            tracker.tick(101, false, true, after, 2);
            require(tracker.tick(102, true, true, after, 2).epoch() > held.epoch(), label + " fresh press");
            ++stop;
        }
    }

    public static void main(String[] args) throws Exception {
        prepare();
        for (int damage : new int[] {0, 1, 29, 30, 31}) {
            for (int uses = 0; uses <= 12; ++uses) {
                var before = original(30, 0, uses);
                run("durability only", true, before, original(damage, 0, uses));
                run("kill", true, before, original(damage, 1, uses));
                run("boss", true, before, sample(blade, OWNER, damage, true, 13, 17, 2, 1, 3, uses));
                if (uses > 0) {
                    run("kill and charge", true, before, original(damage, 1, uses - 1));
                    run("no kill but spent", false, before, original(damage, 0, uses - 1));
                    run("wrong reserve", false, before, sample(blade, OWNER, damage, true, 13, 13, 2, 1, 2, uses));
                }
                if (uses >= 2) run("overspend", false, before, original(damage, 1, uses - 2));
                if (uses < 12) run("refill", false, before, original(damage, 1, uses + 1));
                run("other UUID", false, before, sample(blade, OTHER, damage, true, 13, 13, 2, 1, 3, uses));
                run("changed primary", false, before, sample(blade, OWNER, damage, true, 13, 13, 2, 2, 3, uses));
                run("changed rank", false, before, sample(blade, OWNER, damage, true, 13, 13, 3, 1, 3, uses));
                run("changed stage", false, before, sample(second, OWNER, damage, true, 13, 13, 2, 1, 3, uses));
                run("bad points", false, before, sample(blade, OWNER, damage, true, 13, 18, 2, 1, 3, uses));
                var named = original(damage, 1, uses);
                named.set(DataComponents.CUSTOM_NAME, Component.literal("Different"));
                run("name", false, before, named);
                var swapped = original(damage, 1, uses);
                swapped.enchant(unbreaking, 1);
                run("extra enchantment", false, before, swapped);
                var changed = original(damage, 1, uses);
                CustomData.update(DataComponents.CUSTOM_DATA, changed, tag -> tag.putInt("test:other", 8));
                run("other custom data", false, before, changed);
            }
        }
        var plain = sample(blade, OWNER, 30, false, 12, 12, 2, 1, 3, 6);
        run("no Mending", false, plain, wear(plain, 14));
        run("no Mending with kill", false, plain, sample(blade, OWNER, 14, false, 13, 13, 2, 1, 3, 5));
        plain.enchant(unbreaking, 1);
        run("wrong enchantment", false, plain, wear(plain, 14));
        var noId = sample(blade, null, 30, true, 0, 0, 0, 0, 0, 0);
        run("no ID", false, noId, wear(noId, 14));
        run("no ID unchanged", true, noId, noId.copy());
        run("no ID wear", true, noId, wear(noId, 31));
        run("first kill with repair", false, noId, sample(blade, OWNER, 14, true, 1, 1, 0, 0, 0, 0));
        run("first kill normal", true, noId, sample(blade, OWNER, 31, true, 1, 1, 0, 0, 0, 0));
        run("same-slot fresh blade", false, original(30, 0, 0), wear(noId, 14));
        run("vanilla weapon", false, original(30, 0, 0), new ItemStack(Items.DIAMOND_SWORD));
        var broken = original(30, 0, 0);
        broken.setDamageValue(broken.getMaxDamage());
        run("broken", false, broken, wear(broken, 1));
        var bound = original(30, 0, 6);
        bound.set(BladeSoulComponents.REFERENCE, new BladeSoulReference(OWNER));
        run("same soul", true, bound, wear(bound, 14));
        var otherSoul = wear(bound, 14);
        otherSoul.set(BladeSoulComponents.REFERENCE, new BladeSoulReference(OTHER));
        run("changed soul", false, bound, otherSoul);
        run("new soul", false, original(30, 0, 6), bound);
        System.out.println("MENDING_HOLD keep=" + keep + " stop=" + stop + " total=" + (keep + stop));
    }
}
