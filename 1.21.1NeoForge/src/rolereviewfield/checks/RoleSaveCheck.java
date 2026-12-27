import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** Compare each closed world's host copy and separate player file, with no production classes on the classpath. */
public final class RoleSaveCheck {
    private static final List<String> FIELDS = List.of("wins", "best", "last", "hits", "losses", "clean");
    private static final List<String> ROLES = List.of("blade", "bow", "staff", "gun", "other");

    private static void check(boolean result, String reason) {
        if (!result) throw new AssertionError(reason);
    }

    private static void player(CompoundTag data, UUID id, String[] args, boolean old) {
        check(data.hasUUID("UUID") && id.equals(data.getUUID("UUID")) && data.getInt("playerGameType") == 0
                && data.getFloat("Health") > 0 && !data.getCompound("abilities").getBoolean("invulnerable"),
                "not the same survival player");
        var saved = data.getCompound("NeoForgeData").getCompound("PlayerPersisted");
        var summary = saved.getCompound("absmod:guardian_reviews");
        check(summary.getAllKeys().equals(Set.of("bell_hare")), "extra base reviews");
        var row = summary.getCompound("bell_hare");
        String root = "absmod:guardian_roles";
        var rows = saved.getCompound(root);
        var report = rows.getCompound("bell_hare");
        if (old) check(!saved.contains(root), "legacy data was backfilled");
        else check(rows.getAllKeys().equals(Set.of("bell_hare")) && report.size() == 12
                && report.contains("v", Tag.TAG_INT) && report.getInt("v") == 1, "bad report shape");
        for (int i = 0; i < FIELDS.size(); i++) {
            String key = FIELDS.get(i);
            int value = Integer.parseInt(args[4 + i]);
            check(row.contains(key, Tag.TAG_INT) && row.getInt(key) == value && (old
                    || report.contains(key, Tag.TAG_INT) && report.getInt(key) == value), "bad signature " + key);
        }
        if (!old) for (String key : ROLES)
            check(report.contains(key, Tag.TAG_DOUBLE) && report.getDouble(key) == (key.equals("blade") ? 96 : 0),
                    "wrong last victory " + key);
        check(saved.getList("absmod:pending_guardian_trophies", Tag.TAG_STRING).isEmpty(), "pending prize");
        int crests = 0, crystals = 0, carrots = 0;
        var inventory = data.getList("Inventory", Tag.TAG_COMPOUND);
        for (int i = 0; i < inventory.size(); ++i) {
            var stack = inventory.getCompound(i);
            switch (stack.getString("id")) {
                case "absmod:bell_hare_crest" -> crests += stack.getInt("count");
                case "absmod:cherry_crystal" -> crystals += stack.getInt("count");
                case "minecraft:carrot" -> carrots += stack.getInt("count");
            }
        }
        check(crests == row.getInt("wins") && crystals == 1 && carrots == (old ? 0 : 1), "wrong prizes or offerings");
    }

    public static void main(String[] args) throws Exception {
        UUID id = UUID.fromString(args[2]);
        boolean old = args[3].equals("legacy");
        for (int i = 0; i < 2; ++i) {
            var world = Path.of(args[i]);
            var level = NbtIo.readCompressed(world.resolve("level.dat"), NbtAccounter.create(64L << 20)).getCompound("Data");
            check(level.getCompound("WorldGenSettings").getLong("seed") == (old ? 7022 : 7043)
                    && !level.getBoolean("allowCommands") && level.getInt("GameType") == 0, "unexpected world");
            player(level.getCompound("Player"), id, args, old);
            player(NbtIo.readCompressed(world.resolve("playerdata").resolve(id + ".dat"),
                    NbtAccounter.create(16L << 20)), id, args, old);
        }
        System.out.println("ROLE_DISK copies=4 player=" + id + " wins=" + args[4] + " legacy=" + old);
    }
}
