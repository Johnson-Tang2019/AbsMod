import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** Compare closed, integrated-server saves before and after an ordinary-enemy staff hunt. */
public final class HuntSaveCheck {
    private static final String STAFF = "absmod:blossom_staff";
    private static final String HEART = "absmod:resonance_heart";
    private static final String MASTERY = "absmod:weapon_mastery";
    // WeaponPaths.price(1..3), with no changeArt payment.
    private static final Map<String, Integer> FEES = Map.of(
            "minecraft:pink_petals", 2, "minecraft:amethyst_shard", 4, "absmod:cherry_crystal", 6,
            "absmod:rose_gold_ingot", 3, "minecraft:echo_shard", 1);

    private record Inventory(Map<String, Integer> counts, CompoundTag staff, float health) {}
    private record Snapshot(long seed, Inventory inventory) {}

    private static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }

    private static Inventory inventory(CompoundTag player, UUID id, String source) {
        check(player.hasUUID("UUID") && player.getUUID("UUID").equals(id)
                && player.contains("playerGameType", Tag.TAG_INT) && player.getInt("playerGameType") == 0
                && player.getFloat("Health") > 0 && !player.getCompound("abilities").getBoolean("invulnerable"),
                source + ": expected the living survival player " + id);
        var items = player.getList("Inventory", Tag.TAG_COMPOUND);
        var counts = new HashMap<String, Integer>();
        CompoundTag staff = null;
        for (int i = 0; i < items.size(); i++) {
            var stack = items.getCompound(i);
            String item = stack.getString("id");
            if (!STAFF.equals(item) && !HEART.equals(item) && !FEES.containsKey(item)) continue;
            int count = stack.getInt("count");
            check(count > 0 && count <= 64, source + ": malformed stack " + item);
            counts.merge(item, count, Integer::sum);
            if (STAFF.equals(item)) staff = stack.getCompound("components");
        }
        check(staff != null && counts.getOrDefault(STAFF, 0) == 1 && counts.getOrDefault(HEART, 0) == 1,
                source + ": missing or duplicate staff/heart " + counts);
        return new Inventory(counts, staff, player.getFloat("Health"));
    }

    private static Snapshot read(Path world, UUID id) throws Exception {
        var data = NbtIo.readCompressed(world.resolve("level.dat"), NbtAccounter.create(64L << 20)).getCompound("Data");
        var settings = data.getCompound("WorldGenSettings");
        check(settings.contains("seed", Tag.TAG_LONG) && settings.getBoolean("generate_features")
                && !settings.getBoolean("bonus_chest") && data.contains("GameType", Tag.TAG_INT)
                && data.getInt("GameType") == 0 && data.contains("allowCommands", Tag.TAG_BYTE)
                && !data.getBoolean("allowCommands"),
                world + ": unexpected survival world settings");
        var file = world.resolve("playerdata").resolve(id + ".dat");
        var disk = inventory(NbtIo.readCompressed(file, NbtAccounter.create(8L << 20)), id, file.toString());
        var embedded = inventory(data.getCompound("Player"), id, world + "/level.dat");
        check(disk.equals(embedded), world + ": playerdata and embedded staff, balances or health differ");
        return new Snapshot(settings.getLong("seed"), disk);
    }

    public static void main(String[] args) throws Exception {
        check(args.length == 5, "Expected supply world, hunt world, player UUID, points and art ID");
        var source = Path.of(args[0]);
        var hunt = Path.of(args[1]);
        var id = UUID.fromString(args[2]);
        int points = Integer.parseInt(args[3]);
        int art = switch (args[4]) {
            case "dewfall" -> 1;
            case "tailwind" -> 2;
            case "petal_ward" -> 3;
            default -> throw new IllegalArgumentException("Unknown art: " + args[4]);
        };
        check(points >= 30 && !Files.isSameFile(source, hunt), "Expected two distinct saves and at least 30 points");
        var before = read(source, id);
        var after = read(hunt, id);
        check(before.seed == after.seed, "World seed changed");
        // A newly crafted staff has no mastery UUID until its first credited kill.
        check(!before.inventory.staff.contains(MASTERY), "Supply staff already had mastery");
        var record = after.inventory.staff.getCompound(MASTERY);
        check(record.hasUUID("id") && record.getInt("kills") == points && record.getInt("points") == points
                && record.getInt("rank") == 3 && record.getInt("art") == art, "Unexpected final mastery " + record);
        FEES.forEach((item, cost) -> {
            int initial = before.inventory.counts.getOrDefault(item, 0);
            int remaining = after.inventory.counts.getOrDefault(item, 0);
            check(initial - remaining == cost, item + ": expected cost " + cost + ", got " + initial + " -> " + remaining);
        });
        System.out.println("HUNT_NBT seed=" + before.seed + " player=" + id + " inventories=4 id=" + record.getUUID("id")
                + " kills=" + points + " points=" + points + " rank=3 art=" + args[4] + " artId=" + art
                + " wear=" + after.inventory.staff.getInt("minecraft:damage") + " spent=" + FEES);
    }
}
