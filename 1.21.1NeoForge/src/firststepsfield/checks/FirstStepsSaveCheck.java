import java.nio.file.Path;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** Inspect closed test saves without starting a game, loading registries or changing player data. */
public final class FirstStepsSaveCheck {
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        require(args.length == 7, "Expected world, player, original item, kills, uses, levels and deadline");
        var directory = Path.of(args[0]);
        var player = UUID.fromString(args[1]);
        var original = UUID.fromString(args[2]);
        int kills = Integer.parseInt(args[3]);
        int wear = Integer.parseInt(args[4]);
        int levels = Integer.parseInt(args[5]);
        long deadline = Long.parseLong(args[6]);
        require(kills == 33 || kills == 5, "Unexpected route");
        var disk = NbtIo.readCompressed(directory.resolve("playerdata").resolve(player + ".dat"),
                NbtAccounter.create(8L << 20));
        var level = NbtIo.readCompressed(directory.resolve("level.dat"), NbtAccounter.create(32L << 20))
                .getCompound("Data");
        var embedded = level.getCompound("Player");
        require(disk.getList("Inventory", Tag.TAG_COMPOUND).equals(embedded.getList("Inventory", Tag.TAG_COMPOUND))
                && player.equals(disk.getUUID("UUID")) && player.equals(embedded.getUUID("UUID")),
                "Integrated save and player inventory differ");
        var slots = disk.getList("Inventory", Tag.TAG_COMPOUND);
        var counts = new HashMap<String, Integer>();
        for (int i = 0; i < slots.size(); i++) {
            var stack = slots.getCompound(i);
            String id = stack.getString("id");
            counts.merge(id, stack.getInt("count"), Integer::sum);
            if (!id.equals("absmod:meow_blade")) continue;
            var parts = stack.getCompound("components");
            var state = parts.getCompound("absmod:weapon_mastery");
            require(stack.getByte("Slot") == 0 && original.equals(state.getUUID("id"))
                    && parts.getInt("minecraft:damage") == wear, "Missing original blade or changed wear");
            require(state.getInt("kills") == kills && state.getInt("points") == kills
                    && state.getInt("art") == 2 && state.getInt("rank") == (kills == 33 ? 3 : 1), "Wrong mastery");
        }
        require(counts.getOrDefault("absmod:meow_blade", 0) == 1 && counts.getOrDefault("absmod:resonance_heart", 0) == 1,
                "Lost or duplicated item");
        require(counts.getOrDefault("minecraft:amethyst_shard", 0) == 4 && counts.getOrDefault("minecraft:pink_petals", 0) == 2,
                "Wrong rank I balance");
        if (kills == 33) {
            require(counts.getOrDefault("absmod:cherry_crystal", 0) == 4
                    && counts.getOrDefault("absmod:rose_gold_ingot", 0) == 2
                    && counts.getOrDefault("minecraft:echo_shard", 0) == 1, "Wrong rank II/III balance");
        }
        for (var data : new net.minecraft.nbt.CompoundTag[]{disk, embedded}) {
            require(data.getFloat("Health") > 0 && data.getInt("XpLevel") == levels && data.getInt("XpTotal") == 5 * kills,
                    "Saved health or XP mismatch");
            long ready = data.getCompound("NeoForgeData").getCompound("PlayerPersisted").getLong("absmod:mastery_ready");
            require(ready > 0 && (deadline < 0 || ready == deadline), "Missing or changed absolute cooldown");
        }
        System.out.println("STEPS_NBT checks=2 id=" + original + " kills=" + kills + " wear=" + wear + " levels=" + levels
                + " total=" + disk.getInt("XpTotal") + " ready="
                + disk.getCompound("NeoForgeData").getCompound("PlayerPersisted").getLong("absmod:mastery_ready"));
    }
}
