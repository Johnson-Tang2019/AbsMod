package test.local.absfield;

import static test.local.absfield.PatrolField.check;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.LanternPatrol;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;

/** Cross-check the public snapshot, stored records, vanilla grants, original gear and FTB tasks. */
final class PatrolAudit {
    static final BlockPos HOME = new BlockPos(1000, 174, 1000);
    static final List<ResourceKey<Level>> WORLDS = List.of(Level.OVERWORLD, Level.NETHER, Level.END);
    private static final List<Direction> ORDER = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    private static final List<String> GOALS = List.of("overworld", "nether", "end", "focus", "relay", "complete");
    private static final String PATROLS = "absmod:lantern_patrols";
    private final Set<String> grants = new HashSet<>();
    private final List<ItemStack> before = new ArrayList<>();
    private int beforeXp;
    private ServerPlayer owner;

    PatrolAudit() {
        NeoForge.EVENT_BUS.addListener(this::earned);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("absmod", path);
    }

    static Item item(String path) {
        return BuiltInRegistries.ITEM.getOptional(id(path)).orElseThrow();
    }

    private void earned(AdvancementProgressEvent event) {
        if (event.getEntity() != owner || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        var path = event.getAdvancement().id().toString();
        if (!path.startsWith("absmod:progression/patrol/")) return;
        check(grants.add(path), "Repeated patrol grant " + path);
        System.out.println("PATROL_GRANT " + path + " owner=" + owner.getUUID());
    }

    void attach(ServerPlayer player) {
        check(owner == null && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Expected one survival player");
        owner = player;
        System.out.println("PATROL_OWNER " + owner.getUUID());
    }

    static boolean safeToMark(ServerPlayer player) {
        var saved = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return saved.getCompound("absmod:waypoints").getLong("peace_after") <= player.server.overworld().getGameTime();
    }

    void beforeUse(ServerPlayer player, boolean charcoal) {
        check(owner == player && before.isEmpty() && player.onGround() && player.getMainHandItem().is(item("rose_wayfinder"))
                && player.getOffhandItem().is(charcoal ? Items.CHARCOAL : item("cherry_blossom_lantern"))
                && !player.getCooldowns().isOnCooldown(player.getMainHandItem().getItem()), "Invalid starting hands");
        beforeXp = player.totalExperience;
        for (int i = 0; i < player.getInventory().getContainerSize(); ++i)
            before.add(player.getInventory().getItem(i).copy());
    }

    void afterUse(ServerPlayer player) {
        check(owner == player && before.size() == player.getInventory().getContainerSize()
                && player.totalExperience == beforeXp, "Report changed experience or backpack size");
        for (int i = 0; i < before.size(); ++i)
            check(ItemStack.matches(before.get(i), player.getInventory().getItem(i)), "Report changed slot " + i);
        before.clear();
    }

    private static char letter(Role role) {
        return role == null ? '-' : switch (role) {
            case BLADE -> 'B';
            case BOW -> 'A';
            case STAFF -> 'S';
            case GUN -> 'G';
        };
    }

    static String records(ServerPlayer p) {
        var saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var log = saved.getCompound(PATROLS);
        var result = new ArrayList<String>();
        var route = LanternPatrol.snapshot(p);
        int active = 0;
        for (int i = 0; i < 3; i++) {
            String key = GOALS.get(i);
            boolean here = p.level().dimension() == WORLDS.get(i);
            if (!log.contains(key)) {
                if (here) check(!route.active() && route.count() == 0, "Ghost patrol at " + key);
                result.add("....");
                continue;
            }
            ++active;
            var data = log.getCompound(key);
            check(data.contains("home", Tag.TAG_LONG) && data.getLong("home") == HOME.asLong(), "Wrong camp " + data);
            var marks = new StringBuilder();
            var roles = new HashSet<Role>();
            int count = 0;
            for (var d : ORDER) {
                String side = d.getName();
                Role role = data.contains(side) ? Role.valueOf(data.getString(side).toUpperCase(Locale.ROOT)) : null;
                if (role != null) {
                    ++count;
                    roles.add(role);
                }
                if (here) check(route.roles().get(d) == role, "Wrong current role " + side);
                marks.append(letter(role));
            }
            check(count <= 3, "Fourth direction added");
            if (here) {
                var pos = p.blockPosition();
                int dx = pos.getX() - HOME.getX(), dz = pos.getZ() - HOME.getZ();
                check(route.active() && route.hasLantern() && route.count() == count && route.distinctRoles() == roles.size()
                        && route.atCamp() == (pos.distSqr(HOME) <= 9) && route.tooFar() == (dx * dx + dz * dz > 6400),
                        "Wrong public patrol snapshot " + route);
            }
            result.add(marks.toString());
        }
        check(active == log.size(), "Unexpected dimension notes " + log);
        return String.join("/", result);
    }

    void state(ServerPlayer p, String label, String wanted, int mask) {
        check(owner == p && owner.isAlive() && owner.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && p.getInventory().countItem(item("cherry_blossom_lantern")) == 1
                && p.getInventory().countItem(item("rose_wayfinder")) == 1
                && p.getInventory().countItem(Items.CHARCOAL) == 1, "Lost tools, ownership or survival");
        String actual = records(p);
        check(wanted.equals(actual), label + " expected " + wanted + " got " + actual);
        int personal = 0, ftb = 0;
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        for (int i = 0; i < GOALS.size(); ++i) {
            var id = id("progression/patrol/" + GOALS.get(i));
            var goal = p.server.getAdvancements().get(id);
            check(goal != null && goal.value().criteria().containsKey("complete"), "Missing goal " + id);
            if (p.getAdvancements().getOrStartProgress(goal).isDone()) personal |= 1 << i;
            var quest = file.getQuest(0x56D0715C11000081L + i);
            check(quest != null && quest.getTasks().size() == 1, "Missing FTB " + id);
            var task = quest.getTasks().iterator().next();
            check(task.getCodeString().equals("%016X".formatted(0x56D0715C22000081L + i))
                    && team.isCompleted(quest) == team.isCompleted(task), "Wrong FTB task " + id);
            if (team.isCompleted(task)) ftb |= 1 << i;
        }
        check(mask == personal && mask == ftb && grants.size() == Integer.bitCount(mask),
                "Unexpected credits " + label + ": " + personal + "/" + ftb + "/" + grants);
        System.out.println("PATROL_STATE " + label + " dimension=" + p.level().dimension().location().getPath()
                + " notes=" + actual + " personal=" + personal + " ftb=" + ftb + " grants=" + grants.size());
    }

    static void gear(ServerPlayer player, String label, boolean gun, int blade, int bow, int staff, int shots) {
        int[] counts = {blade, bow, staff, shots};
        for (int i = 0; i < (gun ? 4 : 3); ++i) {
            var stack = player.getInventory().getItem(i + 1);
            var progress = WeaponMastery.read(stack);
            check(progress.kills() == counts[i] && progress.points() == counts[i] && progress.rank() == 0
                    && progress.art() == 0, "Unexpected weapon record " + i + ": " + progress);
            var record = stack.get(WeaponMastery.COMPONENT);
            System.out.println("PATROL_GEAR " + label + " role=" + Role.values()[i] + " kills=" + progress.kills()
                    + " id=" + (record == null ? "-" : record.id()));
        }
        check(player.getInventory().countItem(Items.ARROW) == 12 - bow, "Unexpected arrows remaining");
    }
}
