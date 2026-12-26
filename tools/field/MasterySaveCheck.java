import java.nio.file.Path;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** Inspect the isolated party server's two closed player records with the same 1.21.1 NBT reader. */
public final class MasterySaveCheck {
    private static void require(boolean pass, String detail) {
        if (!pass) throw new AssertionError(detail);
    }

    public static void main(String[] args) throws Exception {
        require(args.length == 5, "Expected world and two pairs of player UUID and final cooldown");
        var directory = Path.of(args[0]).resolve("playerdata");
        var weapons = new HashSet<UUID>();
        long roundTick = -1;
        for (int index = 0; index < 2; index++) {
            var uuid = UUID.fromString(args[1 + index * 2]);
            int cooldown = Integer.parseInt(args[2 + index * 2]);
            var data = NbtIo.readCompressed(directory.resolve(uuid + ".dat"), NbtAccounter.create(8L << 20));
            require(uuid.equals(data.getUUID("UUID")), "Wrong player");
            var slots = data.getList("Inventory", Tag.TAG_COMPOUND);
            var stack = slots.getCompound(0);
            require(slots.size() == 1 && stack.getByte("Slot") == 0 && stack.getInt("count") == 1
                    && stack.getString("id").equals("absmod:blossom_staff"), "Expected just the original staff");
            var components = stack.getCompound("components");
            var progress = components.getCompound("absmod:weapon_mastery");
            require(weapons.add(progress.getUUID("id")), "Shared weapon identity");
            require(progress.getInt("rank") == 3 - index && progress.getInt("art") == 1, "Wrong tempering");
            require(progress.getInt("kills") == 2 && progress.getInt("points") == 2, "Missing personal history");
            require(components.getInt("minecraft:damage") == 3, "Each participant used three charges");
            require(data.getFloat("Health") == 13 - index, "Incorrect healing");
            long ready = data.getCompound("NeoForgeData").getCompound("PlayerPersisted")
                    .getLong("absmod:mastery_ready");
            require(cooldown > 0 && cooldown <= 200 && ready >= cooldown, "Missing cooldown");
            // The world keeps ticking during shutdown. Compare the two deadlines at the same round marker.
            long recorded = ready - cooldown;
            if (index == 0) roundTick = recorded;
            require(recorded == roundTick, "The two persisted cooldowns differ from the round log");
            System.out.println("MASTERY_PLAYER_SAVED index=" + index + " rank=" + progress.getInt("rank")
                    + " ready=" + ready + " finalRound=" + recorded);
        }
    }
}
