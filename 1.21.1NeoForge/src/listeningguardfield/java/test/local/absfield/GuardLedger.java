package test.local.absfield;

import static test.local.absfield.GuardField.check;

import com.abyssredemption.absmod.growth.ListeningGuard;
import com.abyssredemption.absmod.growth.WeaponMastery;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;

/** Independent personal and FTB state, weapon identity and mastery checks. Never grant an advancement. */
final class GuardLedger {
    static final BlockPos HOME = new BlockPos(1000, 174, 1000);
    private static final List<String> GOALS = List.of("ready", "deflect", "answer", "night", "sidestep", "steadfast");
    private final Set<String> stamps = new HashSet<>();
    private final UUID[] ids = new UUID[2];
    private ServerPlayer owner;
    private boolean repeated;
    private double knockback;

    GuardLedger() { NeoForge.EVENT_BUS.addListener(this::earned); }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("absmod", path); }

    static ItemStack item(String path) {
        return BuiltInRegistries.ITEM.getOptional(id(path)).orElseThrow().getDefaultInstance();
    }

    static long time(ServerPlayer p) { return p.server.overworld().getGameTime(); }

    static long ready(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong("absmod:listening_guard_ready");
    }

    private void earned(AdvancementProgressEvent event) {
        if (event.getEntity() != owner || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        var location = event.getAdvancement().id();
        String root = "progression/listening_guard/";
        if (!location.getNamespace().equals("absmod") || !location.getPath().startsWith(root)) return;
        var goal = location.getPath().substring(root.length());
        if (!stamps.add(goal)) repeated = true;
        System.out.println("GUARD_GRANT " + goal + " tick=" + time(owner));
    }

    void setup(ServerPlayer p) {
        var level = p.server.overworld();
        check(p.level() == level && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && ready(p) == 0
                && p.getOffhandItem().isEmpty() && p.getArmorValue() == 0, "Expected a fresh survival start");
        owner = p;
        level.setDayTime(6000);
        for (var pos : BlockPos.betweenClosed(HOME.offset(-8, -1, -8), HOME.offset(8, -1, 12))) {
            check(level.isEmptyBlock(pos) && level.setBlockAndUpdate(pos.immutable(), Blocks.CHERRY_PLANKS.defaultBlockState()),
                    "Occupied platform " + pos);
        }
        var feet = Vec3.atBottomCenterOf(HOME);
        p.teleportTo(level, feet.x, feet.y + .125, feet.z, Set.of(), 0, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
        // Keep test distances constant during repeated comparisons without changing health, armor or i-frames.
        knockback = p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).getBaseValue();
        p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        var inv = p.getInventory();
        for (int i = 0; i < 9; i++) if (!inv.getItem(i).isEmpty()) {
            check(inv.getItem(18 + i).isEmpty(), "No room for starting gear");
            inv.setItem(18 + i, inv.removeItemNoUpdate(i));
        }
        for (int i = 0; i < 4; ++i) {
            var blade = item(i == 3 ? "dark_meow_blade" : "meow_blade");
            if (i != 2) check(WeaponMastery.imprint(blade, 1, 1), "Invalid starting blade " + i);
            if (i < 2) ids[i] = blade.get(WeaponMastery.COMPONENT).id();
            inv.setItem(i, blade);
        }
        check(!ids[0].equals(ids[1]), "Both blades have one ID");
        inv.setItem(5, item("ember_honing_file"));
        inv.setItem(6, Items.DIAMOND_PICKAXE.getDefaultInstance());
        inv.setItem(7, item("field_guide"));
        inv.setItem(8, Items.GOLDEN_APPLE.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.OFFHAND, item("vein_lens"));
        p.inventoryMenu.broadcastFullState();
        System.out.println("GUARD_OWNER " + p.getUUID() + " team="
                + ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow().getTeamId() + " original=" + ids[0] + " spare=" + ids[1]);
        verify(p, "fresh", 0, 0);
    }

    void verify(ServerPlayer p, String label, int expected, int kills) {
        verify(p, label, expected, kills, false);
    }

    void restoreKnockback(ServerPlayer p) {
        p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(knockback);
    }

    void restored(ServerPlayer p) {
        if (owner == null) {
            owner = p;
            for (int i = 0; i < 2; i++) ids[i] = p.getInventory().getItem(i).get(WeaponMastery.COMPONENT).id();
            System.out.println("GUARD_OWNER " + p.getUUID() + " team=" + ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow().getTeamId()
                    + " original=" + ids[0] + " spare=" + ids[1]);
        }
        verify(p, "restored", 63, 4, true);
    }

    private void verify(ServerPlayer p, String label, int expected, int kills, boolean reopen) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        check(owner == p && p.isAlive() && !repeated && stamps.size() == (reopen ? 0 : Integer.bitCount(expected)),
                "Unexpected grants " + stamps);
        for (int i = 0; i < GOALS.size(); ++i) {
            var name = GOALS.get(i);
            boolean done = (expected & 1 << i) != 0;
            var goal = p.server.getAdvancements().get(id("progression/listening_guard/" + name));
            var quest = file.getQuest(0x56D0715C11000099L + i);
            check(stamps.contains(name) == (done && !reopen) && goal != null && p.getAdvancements().getOrStartProgress(goal).isDone() == done
                    && quest != null && team.isCompleted(quest) == done && quest.getTasks().size() == 1,
                    "Wrong personal or FTB state " + label + " " + name);
            var task = quest.getTasks().iterator().next();
            check(task.getId() == 0x56D0715C22000099L + i && team.isCompleted(task) == done
                    && team.getProgress(task) == (done ? 1 : 0), "Wrong FTB progress " + name);
        }
        for (int i = 0; i < 2; ++i) {
            int count = i == 0 ? kills : 0;
            var rec = p.getInventory().getItem(i).get(WeaponMastery.COMPONENT);
            check(rec != null && ids[i].equals(rec.id())
                    && rec.progress().equals(new WeaponMastery.Progress(count, count, 1, 1)), "Unexpected mastery " + rec);
        }
        var current = ListeningGuard.snapshot(p);
        System.out.println("GUARD_STATE " + label + " personal=" + expected + " ftb=" + expected
                + " kills=" + kills + " points=" + kills + " ready=" + ready(p) + " answer=" + current.answerTicks());
    }
}
