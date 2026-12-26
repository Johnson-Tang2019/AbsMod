import java.nio.file.Path;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** Offline validation for the unspent materials at the end of a no-gift staff run. */
public final class SupplySaveCheck {
    private static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }

    public static void main(String[] args) throws Exception {
        check(args.length == 3, "Expected closed world directory, player and world seed");
        var dir = Path.of(args[0]);
        var id = UUID.fromString(args[1]);
        var data = NbtIo.readCompressed(dir.resolve("level.dat"), NbtAccounter.create(64L << 20)).getCompound("Data");
        var options = data.getCompound("WorldGenSettings");
        check(options.getLong("seed") == Long.parseLong(args[2]) && options.getBoolean("generate_features")
                && !options.getBoolean("bonus_chest"), "Unexpected world generation");
        check(data.contains("GameType", Tag.TAG_INT) && data.getInt("GameType") == 0
                && data.contains("allowCommands", Tag.TAG_BYTE) && !data.getBoolean("allowCommands"), "Expected survival with cheats off");
        var file = NbtIo.readCompressed(dir.resolve("playerdata").resolve(id + ".dat"), NbtAccounter.create(8L << 20));
        var embedded = data.getCompound("Player");
        var stacks = file.getList("Inventory", Tag.TAG_COMPOUND);
        check(file.getUUID("UUID").equals(id) && embedded.getUUID("UUID").equals(id)
                && file.contains("playerGameType", Tag.TAG_INT) && file.getInt("playerGameType") == 0
                && embedded.contains("playerGameType", Tag.TAG_INT) && embedded.getInt("playerGameType") == 0
                && file.getFloat("Health") == embedded.getFloat("Health")
                && file.getFloat("Health") > 0 && stacks.equals(embedded.getList("Inventory", Tag.TAG_COMPOUND)),
                "Unexpected saved player or inventory");
        var counts = new HashMap<String, Integer>();
        for (int i = 0; i < stacks.size(); i++) {
            var stack = stacks.getCompound(i);
            String item = stack.getString("id");
            counts.merge(item, stack.getInt("count"), Integer::sum);
            if (item.equals("absmod:blossom_staff"))
                check(!stack.getCompound("components").contains("absmod:weapon_mastery"), "Staff had prior mastery");
        }
        check(counts.getOrDefault("absmod:blossom_staff", 0) == 1 && counts.getOrDefault("absmod:resonance_heart", 0) == 1
                && counts.getOrDefault("minecraft:pink_petals", 0) >= 2 && counts.getOrDefault("minecraft:amethyst_shard", 0) >= 4
                && counts.getOrDefault("absmod:cherry_crystal", 0) >= 6 && counts.getOrDefault("absmod:rose_gold_ingot", 0) >= 3
                && counts.getOrDefault("minecraft:echo_shard", 0) == 1, "Materials not ready " + counts);
        check(counts.keySet().stream().noneMatch(name -> name.contains("meow_blade") || name.equals("absmod:paw_crystal")),
                "Unexpected blade requirement");
        System.out.println("SUPPLY_NBT survival=true inventories=2 counts=" + counts);
    }
}
