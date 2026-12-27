import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** Independent NBT reader. Only the two already-closed player records are read. */
public final class TrophySaveCheck {
    private static final String KEY = "absmod:pending_guardian_trophies";
    private static final String CREST = "absmod:bell_hare_crest";

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static CompoundTag verify(CompoundTag data, String phase, UUID id, boolean conflict) {
        check(id.equals(data.getUUID("UUID")) && data.getInt("playerGameType") == 0
                && data.getFloat("Health") > 0 && !data.getCompound("abilities").getBoolean("invulnerable"),
                "wrong player or mode");
        var saved = data.getCompound("NeoForgeData").getCompound("PlayerPersisted");
        var row = saved.getCompound("absmod:guardian_reviews").getCompound("bell_hare");
        var roles = saved.getCompound("absmod:guardian_roles").getCompound("bell_hare");
        check(row.getInt("wins") == 2 && roles.getDouble("blade") == 96, "wrong solo victories or weapon");
        for (var key : Set.of("wins", "best", "last", "hits", "losses", "clean"))
            check(row.contains(key, Tag.TAG_INT) && row.get(key).equals(roles.get(key)), "row mismatch " + key);
        if (conflict) {
            var root = data.getCompound("NeoForgeData");
            String inbox = "absmod:guardian_inbox";
            var old = saved.get(KEY);
            var values = old instanceof net.minecraft.nbt.IntArrayTag array ? array.getAsIntArray()
                    : saved.getList(KEY, Tag.TAG_INT).stream().mapToInt(v -> ((net.minecraft.nbt.IntTag) v).getAsInt()).toArray();
            check(java.util.Arrays.equals(values, new int[]{431, 432}), "original pending field was lost");
            var list = root.getList(inbox, Tag.TAG_STRING);
            if (phase.equals("fresh")) {
                check(list.size() == 2 && list.stream().allMatch(t -> t.getAsString().equals("bell_hare_crest")),
                        "missing independent pending tokens");
            } else check(!root.contains(inbox), "recovery inbox not drained");
        } else if (phase.equals("fresh")) {
            var list = saved.getList(KEY, Tag.TAG_STRING);
            check(list.size() == 2 && "bell_hare_crest".equals(list.getString(0))
                    && list.getString(0).equals(list.getString(1)), "two pending duplicate IDs required");
        } else if (phase.equals("drain")) {
            var list = saved.getList(KEY, Tag.TAG_INT);
            check(list.size() == 2 && list.getInt(0) == 431 && list.getInt(1) == 432, "wrong synthetic field");
        } else check(phase.equals("proof") && !saved.contains(KEY), "fixture not cleared");
        int crests = 0, occupied = 0, normal = 0, offerings = 0, blade = 0;
        for (var value : data.getList("Inventory", Tag.TAG_COMPOUND)) {
            var stack = (CompoundTag) value;
            int slot = stack.getByte("Slot");
            if (slot >= 0 && slot < 36) ++occupied;
            switch (stack.getString("id")) {
                case CREST -> {
                    check((slot == 7 || slot == 8) && stack.getInt("count") == 1, "stacked or misplaced crest");
                    crests |= 1 << (slot - 7);
                }
                case "minecraft:wooden_shovel" -> normal += stack.getInt("count");
                case "minecraft:carrot", "absmod:cherry_crystal" -> offerings += stack.getInt("count");
                case "absmod:meow_blade_stage_9" -> blade += stack.getInt("count");
            }
        }
        check(occupied == 36 && normal == (phase.equals("fresh") ? 34 : 32) && offerings == 2 && blade == 1
                && crests == (phase.equals("fresh") ? 0 : 3), "inventory mismatch");
        return roles;
    }

    public static void main(String[] args) throws Exception {
        var world = Path.of(args[0]);
        String phase = args[1];
        UUID owner = UUID.fromString(args[2]);
        var level = NbtIo.readCompressed(world.resolve("level.dat"), NbtAccounter.create(64L << 20)).getCompound("Data");
        check(level.getCompound("WorldGenSettings").getLong("seed") == 7044 && !level.getBoolean("allowCommands")
                && level.getInt("GameType") == 0 && level.getCompound("GameRules").getString("keepInventory").equals("true"),
                "not the survival fixture");
        boolean conflict = Boolean.parseBoolean(args[3]);
        var host = verify(level.getCompound("Player"), phase, owner, conflict);
        var player = NbtIo.readCompressed(world.resolve("playerdata").resolve(owner + ".dat"), NbtAccounter.create(16L << 20));
        check(host.equals(verify(player, phase, owner, conflict)), "separate player data differs");
        System.out.println("TROPHY_DISK mode=" + phase + " player=" + owner + " copies=2 wins=2"
                + " best=" + host.getInt("best") + " clean=" + host.getInt("clean") + " last=" + host.getInt("last"));
    }
}
