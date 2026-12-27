import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** Read both player copies from each closed world. Never rewrite either source. */
public final class ReviewSaveCheck {
    private static final List<String> FIELDS = List.of("wins", "best", "last", "hits", "losses", "clean");
    private static final Map<String, Integer> KIT = Map.of("absmod:cherry_crystal", 1, "absmod:bell_hare_crest", 2,
            "absmod:meow_blade_stage_9", 1, "absmod:dark_meow_blade_stage_7", 1, "absmod:field_guide", 1);

    private static void check(boolean result, String reason) {
        if (!result) throw new AssertionError(reason);
    }

    private static void player(CompoundTag data, UUID id, String[] args) {
        check(data.hasUUID("UUID") && data.getUUID("UUID").equals(id) && data.getInt("playerGameType") == 0
                && data.getFloat("Health") > 0 && !data.getCompound("abilities").getBoolean("invulnerable"),
                "not the original survival player");
        var saved = data.getCompound("NeoForgeData").getCompound("PlayerPersisted");
        var reviews = saved.getCompound("absmod:guardian_reviews");
        check(reviews.getAllKeys().equals(Set.of("bell_hare")), "unexpected records " + reviews);
        var row = reviews.getCompound("bell_hare");
        for (int i = 0; i < FIELDS.size(); ++i) {
            String key = FIELDS.get(i);
            check(row.contains(key, Tag.TAG_INT) && row.getInt(key) == Integer.parseInt(args[3 + i]), "wrong " + key);
        }
        check(saved.getList("absmod:pending_guardian_trophies", Tag.TAG_STRING).isEmpty(), "duplicate pending prize");
        var counts = new HashMap<String, Integer>();
        var inventory = data.getList("Inventory", Tag.TAG_COMPOUND);
        for (int i = 0; i < inventory.size(); ++i) {
            var stack = inventory.getCompound(i);
            String item = stack.getString("id");
            if (KIT.containsKey(item) || item.equals("minecraft:carrot") || item.equals("minecraft:golden_apple"))
                counts.merge(item, stack.getInt("count"), Integer::sum);
        }
        check(counts.equals(KIT), "unexpected equipment " + counts);
    }

    public static void main(String[] args) throws Exception {
        UUID id = UUID.fromString(args[2]);
        for (int i = 0; i < 2; i++) {
            var world = Path.of(args[i]);
            var data = NbtIo.readCompressed(world.resolve("level.dat"), NbtAccounter.create(64L << 20))
                    .getCompound("Data");
            check(data.getCompound("WorldGenSettings").getLong("seed") == 7022
                    && !data.getBoolean("allowCommands") && data.getInt("GameType") == 0, "wrong verification save");
            player(data.getCompound("Player"), id, args);
            var file = world.resolve("playerdata").resolve(id + ".dat");
            player(NbtIo.readCompressed(file, NbtAccounter.create(16L << 20)), id, args);
        }
        System.out.println("REVIEW_DISK player=" + id + " copies=4 wins=2 clean=1 crests=2 pending=0");
    }
}
