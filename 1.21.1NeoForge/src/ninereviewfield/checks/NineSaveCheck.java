import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** Independently read both player copies on each close. No game process or writable save API. */
public final class NineSaveCheck {
    private static final List<String> IDS = List.of("bell_hare", "dew_crane", "spring_fox", "moonveil_hart",
            "cinder_lion", "magma_scorpion", "ember_phoenix", "astral_ray", "eclipse_drake");
    private static final int[] HEALTH = {96, 156, 228, 320, 420, 560, 720, 900, 1000};
    private static final boolean WITH_ROLES = Boolean.getBoolean("absmod.nineRoles");
    private static final Set<String> USED = Set.of("minecraft:golden_apple", "minecraft:carrot", "minecraft:feather",
            "minecraft:glow_ink_sac", "absmod:fragrant_cherry_blossom", "minecraft:blaze_powder",
            "minecraft:magma_cream", "minecraft:ghast_tear", "minecraft:chorus_fruit", "minecraft:dragon_breath");

    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    private static void read(CompoundTag p, UUID owner, String[] args) {
        check(p.hasUUID("UUID") && p.getUUID("UUID").equals(owner) && p.contains("playerGameType", Tag.TAG_INT)
                && p.getInt("playerGameType") == 0 && !p.getCompound("abilities").getBoolean("invulnerable")
                && p.getFloat("Health") > 0 && p.getString("Dimension").equals("minecraft:the_end"),
                "wrong survival character");
        var saved = p.getCompound("NeoForgeData").getCompound("PlayerPersisted");
        var reviews = saved.getCompound("absmod:guardian_reviews");
        var roles = saved.getCompound("absmod:guardian_roles");
        check(WITH_ROLES ? roles.getAllKeys().equals(Set.copyOf(IDS)) : !saved.contains("absmod:guardian_roles"),
                "unexpected role ledger");
        check(reviews.getAllKeys().equals(Set.copyOf(IDS))
                && saved.getList("absmod:pending_guardian_trophies", Tag.TAG_STRING).isEmpty(),
                "missing, extra or pending credit");
        var counts = new HashMap<String, Integer>();
        var wear = new HashMap<String, Integer>();
        var stacks = p.getList("Inventory", Tag.TAG_COMPOUND);
        for (int i = 0; i < stacks.size(); ++i) {
            var stack = stacks.getCompound(i);
            String item = stack.getString("id");
            check(!USED.contains(item), "unspent supply " + item);
            counts.merge(item, stack.getInt("count"), Integer::sum);
            wear.put(item, stack.getCompound("components").getInt("minecraft:damage"));
        }
        for (String item : List.of("absmod:cherry_crystal", "absmod:field_guide", "minecraft:glass_bottle"))
            check(counts.getOrDefault(item, 0) == 1, "wrong count " + item);
        for (int i = 0; i < IDS.size(); i++) {
            String key = IDS.get(i);
            String prize = i == 3 ? "absmod:moonveil_heart" : "absmod:" + key + "_crest";
            String staff = "absmod:blossom_staff" + (i == 0 ? "" : "_stage_" + (i + 1));
            var row = reviews.getCompound(key);
            int offset = 3 + i * 4;
            int ticks = Integer.parseInt(args[offset]), hits = Integer.parseInt(args[offset + 1]);
            int losses = Integer.parseInt(args[offset + 2]), casts = Integer.parseInt(args[offset + 3]);
            for (String field : List.of("wins", "best", "last", "hits", "losses", "clean"))
                check(row.contains(field, Tag.TAG_INT), "missing number " + field);
            check(row.getInt("wins") == 1 && row.getInt("best") == ticks && row.getInt("last") == ticks
                    && row.getInt("hits") == hits && row.getInt("losses") == losses
                    && row.getInt("clean") == (losses == 0 ? 1 : 0), "wrong review " + key);
            if (WITH_ROLES) {
                var detail = roles.getCompound(key);
                check(detail.size() == 12 && detail.contains("v", Tag.TAG_INT) && detail.getInt("v") == 1,
                        "wrong report schema " + key);
                for (String field : List.of("wins", "best", "last", "hits", "losses", "clean"))
                    check(detail.contains(field, Tag.TAG_INT) && detail.getInt(field) == row.getInt(field),
                            "wrong report signature " + key + "/" + field);
                for (String field : List.of("blade", "bow", "staff", "gun", "other"))
                    check(detail.contains(field, Tag.TAG_DOUBLE)
                            && detail.getDouble(field) == (field.equals("staff") ? HEALTH[i] : 0),
                            "wrong HP loss " + key + "/" + field);
            }
            check(counts.getOrDefault(prize, 0) == 1 && counts.getOrDefault(staff, 0) == 1
                    && wear.get(staff) == casts && casts >= hits, "wrong prize or staff " + key);
        }
    }

    public static void main(String[] args) throws Exception {
        var owner = UUID.fromString(args[2]);
        for (int i = 0; i < 2; ++i) {
            Path save = Path.of(args[i]);
            var data = NbtIo.readCompressed(save.resolve("level.dat"), NbtAccounter.create(64L << 20)).getCompound("Data");
            check(data.getCompound("WorldGenSettings").getLong("seed") == 9022
                    && !data.getBoolean("allowCommands") && data.getInt("GameType") == 0, "wrong nine-guardian save");
            read(data.getCompound("Player"), owner, args);
            var file = save.resolve("playerdata").resolve(owner + ".dat");
            read(NbtIo.readCompressed(file, NbtAccounter.create(16L << 20)), owner, args);
        }
        System.out.println("NINE_DISK player=" + owner + " copies=4 records=9 prizes=9 staves=9 pending=0");
        if (WITH_ROLES) System.out.println("NINE_ARCHIVE copies=4 reports=9 source=staff");
    }
}
