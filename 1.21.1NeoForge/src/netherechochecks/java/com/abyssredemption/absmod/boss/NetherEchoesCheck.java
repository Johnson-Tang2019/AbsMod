package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.NetherEchoes.Outcome;
import com.abyssredemption.absmod.boss.NetherEchoes.Snapshot;
import com.abyssredemption.absmod.item.FieldGuideItem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;

import static com.abyssredemption.absmod.boss.GuardianKind.CINDER_LION;
import static com.abyssredemption.absmod.boss.GuardianKind.EMBER_PHOENIX;
import static com.abyssredemption.absmod.boss.GuardianKind.MAGMA_SCORPION;

/** Independent NBT and real Inventory tests in one disposable JVM. No world or player entity is loaded. */
public final class NetherEchoesCheck {
    private static final String DATA = "PlayerPersisted", KEY = "absmod:nether_echoes";
    private static final Snapshot EMPTY = new Snapshot(true, 0, 0);
    private static final Snapshot INVALID = new Snapshot(false, 0, 0);
    private static Item guide, ingot;
    private static int refused, protectedRecords, paid;

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    @SuppressWarnings("deprecation") // Never open a game registry in a running world.
    private static void bootstrap() {
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var registry = (MappedRegistry<Item>) BuiltInRegistries.ITEM;
        registry.unfreeze();
        guide = Registry.register(registry, ResourceLocation.fromNamespaceAndPath("absmod", "field_guide"),
                new FieldGuideItem(new Item.Properties()));
        ingot = Registry.register(registry, ResourceLocation.fromNamespaceAndPath("absmod", "rose_gold_ingot"),
                new Item(new Item.Properties()));
        registry.freeze();
    }

    private static byte[] binary(CompoundTag root) throws IOException {
        var stream = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(stream)) {
            NbtIo.write(root, out);
        }
        return stream.toByteArray();
    }

    private static CompoundTag reopen(CompoundTag root) throws IOException {
        try (var in = new DataInputStream(new ByteArrayInputStream(binary(root)))) {
            var copy = NbtIo.read(in);
            check(root.equals(copy), "NBT round trip");
            return copy;
        }
    }

    private static CompoundTag table(CompoundTag root) {
        return root.getCompound(DATA).getCompound(KEY);
    }

    private static CompoundTag fixture(int mask, int rounds) {
        var root = new CompoundTag();
        var saved = new CompoundTag();
        var table = new CompoundTag();
        table.putInt("schema", 1);
        table.putInt("mask", mask);
        table.putInt("rounds", rounds);
        table.putIntArray("future", new int[] {5, 6, 7});
        saved.put(KEY, table);
        saved.putString("absmod:guardian_reviews", "unrelated");
        root.put(DATA, saved);
        root.putByte("external", (byte) 42);
        return root;
    }

    private static ItemStack named(Item type, int count) {
        var stack = new ItemStack(type, count);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Reserved"));
        return stack;
    }

    private static Inventory bag() {
        // Inventory uses its owner for world interaction. The exchange must never call such a path.
        var bag = new Inventory(null);
        bag.items.set(0, new ItemStack(guide));
        bag.items.set(1, new ItemStack(Items.AMETHYST_SHARD, 4));
        bag.offhand.set(0, new ItemStack(ingot));
        return bag;
    }

    /** Verify that reads, previews and rejected submissions leave every live stack and all NBT intact. */
    private static void inspect(CompoundTag root, Inventory bag, int round, Outcome expected) throws IOException {
        byte[] frozen = binary(root);
        var references = new ItemStack[bag.getContainerSize()];
        var copies = new ItemStack[references.length];
        int changed = bag.getTimesChanged(), selection = bag.selected;
        for (int i = 0; i < references.length; i++) {
            references[i] = bag.getItem(i);
            copies[i] = references[i].copy();
        }
        for (int attempt = 0; attempt < (expected == Outcome.SUCCESS ? 1 : 3); ++attempt) {
            var outcome = NetherEchoes.transact(root, bag, round, attempt != 0);
            check(outcome == expected, "expected " + expected + ", got " + outcome);
            check(Arrays.equals(frozen, binary(root)), "wrote record during " + outcome);
            check(changed == bag.getTimesChanged() && selection == bag.selected, "changed inventory state");
            for (int i = 0; i < references.length; ++i) {
                check(bag.getItem(i) == references[i] && ItemStack.matches(copies[i], bag.getItem(i)),
                        "modified stack during " + outcome);
            }
        }
        if (expected != Outcome.SUCCESS) refused++;
    }

    private static void reject(CompoundTag root) throws IOException {
        byte[] frozen = binary(root);
        check(INVALID.equals(NetherEchoes.read(root)), "damaged data looked valid");
        for (var boss : List.of(CINDER_LION, MAGMA_SCORPION, EMBER_PHOENIX)) {
            check(!NetherEchoes.remember(root, boss), "damaged data accepted a seal");
        }
        inspect(root, bag(), 0, Outcome.INVALID);
        check(Arrays.equals(frozen, binary(root)), "rewrote damaged data");
        protectedRecords++;
    }

    private static void malformed() throws IOException {
        List<Tag> samples = List.of(ByteTag.valueOf((byte) 1), ShortTag.valueOf((short) 1), IntTag.valueOf(1),
                LongTag.valueOf(1), FloatTag.valueOf(1), DoubleTag.valueOf(1), new ByteArrayTag(new byte[] {1}),
                StringTag.valueOf("1"), new ListTag(), new CompoundTag(), new IntArrayTag(new int[] {1}),
                new LongArrayTag(new long[] {1}));
        for (var value : samples) {
            if (!(value instanceof CompoundTag)) {
                var parent = fixture(7, 0);
                parent.put(DATA, value.copy());
                reject(parent);
                var child = fixture(7, 0);
                child.getCompound(DATA).put(KEY, value.copy());
                reject(child);
            }
            if (!(value instanceof IntTag)) for (var field : List.of("schema", "mask", "rounds")) {
                var row = fixture(7, 0);
                table(row).put(field, value.copy());
                reject(row);
            }
        }
        for (var field : List.of("schema", "mask", "rounds")) {
            var partial = fixture(7, 0);
            table(partial).remove(field);
            reject(partial);
        }
        for (int value : new int[] {Integer.MIN_VALUE, -1, 0, 2, Integer.MAX_VALUE}) {
            var version = fixture(7, 0);
            table(version).putInt("schema", value);
            reject(version);
        }
        for (int mask : new int[] {Integer.MIN_VALUE, -1, 8, 15, Integer.MAX_VALUE}) reject(fixture(mask, 0));
        reject(fixture(7, -1));
        reject(fixture(0, Integer.MIN_VALUE));
        var blank = fixture(7, 0);
        blank.getCompound(DATA).put(KEY, new CompoundTag());
        reject(blank);
    }

    private static void legacy(CompoundTag root) throws IOException {
        var old = root.copy();
        check(EMPTY.equals(NetherEchoes.read(root)), "legacy credit");
        inspect(root, bag(), 0, Outcome.INCOMPLETE);
        check(root.equals(old), "legacy preview created data");
        check(NetherEchoes.remember(root, MAGMA_SCORPION), "first seal");
        var copy = reopen(root);
        check(new Snapshot(true, 2, 0).equals(NetherEchoes.read(copy)), "lost first seal");
        check(table(copy).size() == 3 && table(copy).get("schema").equals(IntTag.valueOf(1)), "bad first table");
        copy.getCompound(DATA).remove(KEY);
        if (!old.contains(DATA)) copy.remove(DATA);
        check(old.equals(copy), "legacy sibling data changed");
    }

    private static void ownershipAndMasks() throws IOException {
        check(NetherEchoes.preview(null, 0) == Outcome.UNAVAILABLE
                && NetherEchoes.exchange(null, 0) == Outcome.UNAVAILABLE
                && !NetherEchoes.earned(null, CINDER_LION) && INVALID.equals(NetherEchoes.snapshot(null)),
                "absent player");
        var first = new CompoundTag();
        var second = new CompoundTag();
        first.putString("name", "SameName");
        second.putString("name", "SameName");
        first.putUUID("UUID", new UUID(0, 1));
        second.putUUID("UUID", new UUID(0, 2));
        var other = second.copy();
        var before = NetherEchoes.read(first);
        check(!NetherEchoes.remember(first, null) && !first.contains(DATA), "null boss created record");
        check(NetherEchoes.remember(first, CINDER_LION) && before.equals(EMPTY), "live snapshot");
        check(other.equals(second) && EMPTY.equals(NetherEchoes.read(second)), "shared names");
        check(NetherEchoes.remember(second, EMBER_PHOENIX)
                && NetherEchoes.read(first).mask() == 1 && NetherEchoes.read(second).mask() == 4, "owner mixup");
        for (int mask = 0; mask <= 7; mask++) {
            for (var guardian : GuardianKind.values()) {
                var data = fixture(mask, 52);
                int bit = switch (guardian.tier()) { case 5 -> 1; case 6 -> 2; case 7 -> 4; default -> 0; };
                boolean expected = (mask | bit) != mask;
                check(NetherEchoes.remember(data, guardian) == expected, "wrong boss or duplicate");
                check(!NetherEchoes.remember(data, guardian), "repeated boss paid twice");
                check(reopen(data).equals(fixture(mask | bit, 52)), "unknown field lost");
            }
        }
    }

    private static void negativeInventory() throws IOException {
        var full = fixture(7, 0);
        for (int i = 0; i < 7; i++) inspect(fixture(i, 0), bag(), 0, Outcome.INCOMPLETE);
        for (int i : new int[] {Integer.MIN_VALUE, -1, 1, Integer.MAX_VALUE}) inspect(full, bag(), i, Outcome.STALE);
        for (var hand : List.of(ItemStack.EMPTY, new ItemStack(Items.WRITTEN_BOOK), new ItemStack(ingot),
                new ItemStack(guide, 2))) {
            var inventory = bag();
            inventory.items.set(0, hand);
            inspect(full, inventory, 0, Outcome.HANDS);
        }
        for (var gold : List.of(ItemStack.EMPTY, new ItemStack(Items.GOLD_INGOT), new ItemStack(ingot, 65),
                named(ingot, 1), named(ingot, 64))) {
            var inventory = bag();
            inventory.offhand.set(0, gold);
            inventory.items.set(2, new ItemStack(ingot, 64));
            inspect(full, inventory, 0, Outcome.HANDS);
        }
        var modified = bag();
        modified.offhand.getFirst().remove(DataComponents.RARITY);
        inspect(full, modified, 0, Outcome.HANDS);
        for (int i : new int[] {-1, 1, 8, 9, 35}) {
            var inventory = bag();
            inventory.selected = i;
            inspect(full, inventory, 0, Outcome.HANDS);
        }
        for (int count : new int[] {0, 1, 2, 3, 65}) {
            var inventory = bag();
            inventory.items.set(1, count == 0 ? ItemStack.EMPTY : new ItemStack(Items.AMETHYST_SHARD, count));
            inventory.items.set(2, named(Items.AMETHYST_SHARD, 64));
            var changed = new ItemStack(Items.AMETHYST_SHARD, 4);
            changed.remove(DataComponents.RARITY);
            inventory.items.set(3, changed);
            inventory.armor.set(0, new ItemStack(Items.AMETHYST_SHARD, 4));
            inspect(full, inventory, 0, Outcome.MATERIALS);
        }
        for (var blocked : List.of(new ItemStack(Items.ECHO_SHARD, 64), named(Items.ECHO_SHARD, 63),
                new ItemStack(Items.PAPER))) {
            var inventory = bag();
            inventory.items.set(2, blocked);
            for (int i = 3; i < inventory.items.size(); i++) inventory.items.set(i, new ItemStack(Items.STONE));
            inventory.armor.set(1, new ItemStack(Items.ECHO_SHARD, 63));
            // Exact payment would free a slot. The old inventory must have somewhere to put the shard first.
            inspect(full, inventory, 0, Outcome.FULL);
        }
    }

    private static void pay(CompoundTag root, Inventory bag, int rounds) throws IOException {
        var snapshot = NetherEchoes.read(root);
        var guideBefore = bag.getSelected();
        var goldBefore = bag.offhand.getFirst();
        int gold = goldBefore.getCount();
        int changes = bag.getTimesChanged();
        int amethyst = bag.countItem(Items.AMETHYST_SHARD);
        int echoes = bag.countItem(Items.ECHO_SHARD);
        inspect(root, bag, rounds, Outcome.SUCCESS);
        check(NetherEchoes.transact(root, bag, rounds, true) == Outcome.SUCCESS, "exchange failed after preview");
        check(root.equals(fixture(0, rounds + 1)), "wrong post-payment record or lost extension");
        check(snapshot.equals(new Snapshot(true, 7, rounds)), "old snapshot changed");
        check(NetherEchoes.read(reopen(root)).equals(new Snapshot(true, 0, rounds + 1)), "reopen after payment");
        check(bag.getSelected() == guideBefore && bag.getTimesChanged() == changes + 1, "guide or dirty counter");
        check(bag.offhand.getFirst().getCount() == gold - 1 && goldBefore.getCount() == gold, "ingot changed twice");
        check(bag.countItem(Items.AMETHYST_SHARD) == amethyst - 4, "incorrect amethyst cost");
        check(bag.countItem(Items.ECHO_SHARD) == echoes + 1, "reward absent or duplicated");
        inspect(root, bag, rounds, Outcome.STALE);
        paid++;
    }

    private static void slots() throws IOException {
        for (int selected = 0; selected < 9; ++selected) for (int slot = 0; slot < 36; ++slot) {
            if (slot == selected) continue;
            for (boolean merge : new boolean[] {false, true}) {
                var bag = new Inventory(null);
                for (int i = 0; i < 36; ++i) bag.items.set(i, new ItemStack(Items.STONE, 64));
                bag.selected = selected;
                bag.items.set(selected, named(guide, 1));
                bag.offhand.set(0, new ItemStack(ingot, merge ? 64 : 1));
                bag.items.set(slot, merge ? new ItemStack(Items.ECHO_SHARD, 63) : ItemStack.EMPTY);
                int donor = (slot + 1) % 36;
                if (donor == selected) donor = (donor + 1) % 36;
                bag.items.set(donor, new ItemStack(Items.AMETHYST_SHARD, 4));
                pay(fixture(7, 12), bag, 12);
                var reward = bag.items.get(slot);
                check(reward.is(Items.ECHO_SHARD) && reward.getCount() == (merge ? 64 : 1)
                        && reward.getComponentsPatch().isEmpty(), "wrong destination or output");
                check(bag.items.get(donor).isEmpty() && bag.selected == selected, "wrong payment slot");
            }
        }
    }

    private static void repeated() throws IOException {
        var data = fixture(7, 0);
        var bag = bag();
        bag.offhand.set(0, new ItemStack(ingot, 3));
        var reserved = named(Items.AMETHYST_SHARD, 4);
        var reward = named(Items.ECHO_SHARD, 63);
        bag.items.set(1, reserved);
        bag.items.set(2, reward);
        bag.items.set(10, new ItemStack(Items.AMETHYST_SHARD, 1));
        bag.items.set(16, new ItemStack(Items.AMETHYST_SHARD, 2));
        bag.items.set(19, new ItemStack(Items.AMETHYST_SHARD, 5));
        bag.items.set(35, new ItemStack(Items.ECHO_SHARD, 62));
        bag.armor.set(2, new ItemStack(Items.AMETHYST_SHARD, 16));
        pay(data, bag, 0);
        check(bag.items.get(1) == reserved && reserved.getCount() == 4 && bag.items.get(2) == reward
                && reward.getCount() == 63 && bag.armor.get(2).getCount() == 16, "modified reserved slots");
        check(bag.items.get(3).isEmpty() && bag.items.get(35).getCount() == 63 && bag.items.get(19).getCount() == 4,
                "split payment and merge priority");
        data = reopen(data);
        check(NetherEchoes.remember(data, EMBER_PHOENIX) && NetherEchoes.remember(data, CINDER_LION)
                && NetherEchoes.remember(data, MAGMA_SCORPION), "new cycle");
        inspect(data, bag, 0, Outcome.STALE);
        pay(data, bag, 1);
        check(bag.items.get(35).getCount() == 64 && bag.offhand.getFirst().getCount() == 1
                && bag.items.get(19).isEmpty(), "second cycle");
        int limit = Integer.MAX_VALUE;
        var end = fixture(7, limit - 1);
        pay(end, bag(), limit - 1);
        check(!NetherEchoes.remember(end, CINDER_LION), "round counter overflow");
        inspect(end, bag(), limit, Outcome.STALE);
        inspect(fixture(7, limit), bag(), limit, Outcome.STALE);
    }

    public static void main(String[] archives) throws IOException {
        bootstrap();
        malformed();
        ownershipAndMasks();
        negativeInventory();
        slots();
        repeated();
        legacy(new CompoundTag());
        var old = fixture(7, 4);
        old.getCompound(DATA).remove(KEY);
        old.getCompound(DATA).putBoolean("absmod:landmark_echoes_claimed", true);
        legacy(old);
        for (String file : archives) {
            var path = Path.of(file);
            check(Files.size(path) <= 16L << 20, "archive too large");
            byte[] bytes = Files.readAllBytes(path);
            var player = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(16L << 20));
            check(player.hasUUID("UUID") && player.get("NeoForgeData") instanceof CompoundTag, "not a player archive");
            var root = player.getCompound("NeoForgeData");
            legacy(root.copy());
            check(Arrays.equals(bytes, Files.readAllBytes(path)), "archive changed");
            System.out.println("NETHER_ECHO_LEGACY_OK " + path.getParent().getParent().getFileName()
                    + " guardianReviews=" + root.getCompound(DATA).contains("absmod:guardian_reviews"));
        }
        System.out.println("NETHER_ECHO_OK masks=72 protected=" + protectedRecords + " transactions=" + paid
                + " rejected=" + refused + " archives=" + archives.length);
    }
}
