package test.local.absfield;

import static test.local.absfield.MineralStepField.check;

import com.abyssredemption.absmod.growth.MineralStep;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.FieldTemper;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Read the real advancement, initial impulse, effect, shared recovery and FTB records. */
final class StepLedger {
    static final BlockPos HOME = new BlockPos(1000, 174, 1000);
    static final String FILE = "ember_honing_file", LENS = "vein_lens", GUIDE = "field_guide";
    private static final List<String> TRIAL = List.of("sample", "defeat", "complete", "overworld", "nether", "end");
    private static final List<String> STEPS = List.of("first", "dawn", "ember", "tide", "complete", "follow_up");
    private final Set<String> grants = new HashSet<>();
    private ServerPlayer owner;
    private boolean duplicate;
    private Vec3 origin;
    private long deadline;
    private ServerPlayer login;
    private MineralSteps.Snapshot atLogin;
    private long loginTime, loginDeadline;
    private ItemStack before;
    private final UUID[] ids = new UUID[5];

    StepLedger() {
        NeoForge.EVENT_BUS.addListener(this::earned);
        NeoForge.EVENT_BUS.addListener(this::notice);
        if (Boolean.getBoolean("absmod.stepReopen")) NeoForge.EVENT_BUS.addListener(this::loggedIn);
    }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("absmod", path); }

    static Item item(String path) { return BuiltInRegistries.ITEM.getOptional(id(path)).orElseThrow(); }

    static long time(ServerPlayer p) { return p.server.overworld().getGameTime(); }

    private static long ready(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong("absmod:mineral_step_ready");
    }

    /** Read the login tick itself. The integrated server keeps ticking while the client loads the world. */
    private void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        login = p;
        loginTime = time(p);
        loginDeadline = ready(p);
        atLogin = MineralSteps.snapshot(p);
        System.out.println("STEP_LOGIN time=" + loginTime + " ready=" + loginDeadline + " cd="
                + atLogin.cooldownTicks() + " follow=" + atLogin.durationTicks() + " mode=" + atLogin.mode());
    }

    private void notice(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents key
                && key.getKey().startsWith("mineral_step.absmod.")) {
            System.out.println("STEP_NOTICE " + key.getKey() + " text=" + event.getMessage().getString());
        }
    }

    private void earned(AdvancementProgressEvent event) {
        if (event.getEntity() != owner || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        var goal = event.getAdvancement().id();
        if (!goal.getNamespace().equals("absmod") || !goal.getPath().matches("progression/(field_temper|mineral_step)/.+")) return;
        String name = goal.getPath().substring("progression/".length());
        if (!grants.add(name)) duplicate = true;
        System.out.println("STEP_GRANT " + name);
        if (!name.matches("mineral_step/(dawn|ember|tide)")) return;
        // This event fires after the impulse and effects, before ordinary friction or movement packets.
        var state = MineralSteps.snapshot(owner);
        var v = owner.getDeltaMovement();
        var fire = owner.getEffect(MobEffects.FIRE_RESISTANCE);
        var fall = owner.getEffect(MobEffects.SLOW_FALLING);
        System.out.printf(Locale.ROOT, "STEP_IMPULSE mode=%d slot=%d vx=%.4f vy=%.4f vz=%.4f fire=%d fall=%d cd=%d follow=%d%n",
                state.mode(), owner.getInventory().selected, v.x, v.y, v.z, fire == null ? 0 : fire.getDuration(),
                fall == null ? 0 : fall.getDuration(), state.cooldownTicks(), state.durationTicks());
    }

    void attach(ServerPlayer p, boolean reopen) {
        check(owner == null && p.level() == p.server.overworld() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                "Expected one survival player");
        owner = p;
        System.out.println("STEP_OWNER " + p.getUUID() + " team=" + ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow().getTeamId());
        var inv = p.getInventory();
        if (reopen) {
            for (int i = 0; i < ids.length; i++) ids[i] = inv.getItem(i).get(WeaponMastery.COMPONENT).id();
            var state = MineralSteps.snapshot(p);
            deadline = ready(p);
            check(login == p && loginDeadline == deadline && atLogin.mode() == 1 && atLogin.durationTicks() == 0
                    && atLogin.cooldownTicks() > 0 && atLogin.cooldownTicks() <= 120
                    && atLogin.cooldownTicks() + loginTime == deadline, "Lost original recovery at login " + atLogin);
            check(time(p) >= loginTime && state.mode() == 1 && state.durationTicks() == 0
                    && state.cooldownTicks() == Math.max(0, deadline - time(p)), "Recovery drift after world load " + state);
            System.out.println("STEP_REOPEN time=" + time(p) + " ready=" + deadline + " cd=" + state.cooldownTicks() + " follow=0");
            return;
        }
        check(p.getOffhandItem().isEmpty() && inv.countItem(Items.ARROW) == 0, "Expected fresh inventory");
        for (int i = 0; i < 9; i++) if (!inv.getItem(i).isEmpty()) {
            check(inv.getItem(18 + i).isEmpty(), "No room for starter kit");
            inv.setItem(18 + i, inv.removeItemNoUpdate(i));
        }
        int slot = 0;
        for (String name : List.of("meow_blade", "meow_blade", "blossom_bow", "blossom_staff"))
            inv.setItem(slot++, item(name).getDefaultInstance());
        inv.setItem(4, StepOpponent.gun(p));
        inv.setItem(5, item(LENS).getDefaultInstance());
        inv.setItem(6, Items.DIAMOND_PICKAXE.getDefaultInstance());
        inv.setItem(7, item(GUIDE).getDefaultInstance());
        inv.setItem(8, new ItemStack(Items.ARROW, 12));
        p.setItemSlot(EquipmentSlot.OFFHAND, item(FILE).getDefaultInstance());
        for (int i = 1; i <= 4; i++) temper(p, i);
        p.inventoryMenu.broadcastFullState();
    }

    void temper(ServerPlayer p, int slot) {
        var weapon = p.getInventory().getItem(slot);
        check(!weapon.has(WeaponMastery.COMPONENT) && WeaponMastery.imprint(weapon, 1, 1), "Starting kit " + slot);
        ids[slot] = weapon.get(WeaponMastery.COMPONENT).id();
        p.inventoryMenu.broadcastChanges();
    }

    static void station(ServerPlayer p, int realm) {
        var level = p.server.getLevel(switch (realm) {
            case 0 -> Level.OVERWORLD;
            case 1 -> Level.NETHER;
            case 2 -> Level.END;
            default -> throw new AssertionError("Unknown realm");
        });
        for (var cell : BlockPos.betweenClosed(HOME.offset(-8, -1, -8), HOME.offset(8, -1, 11))) {
            if (level.getBlockState(cell).is(Blocks.CHERRY_PLANKS)) continue;
            check(level.isEmptyBlock(cell) && level.setBlockAndUpdate(cell.immutable(), Blocks.CHERRY_PLANKS.defaultBlockState()),
                    "Unsafe platform " + cell);
        }
        var feet = Vec3.atBottomCenterOf(HOME);
        p.teleportTo(level, feet.x, feet.y + .125, feet.z, Set.of(), 0, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    void state(ServerPlayer p, String label, int trials, int steps) {
        check(p == owner && !duplicate && FieldTemper.snapshot(p) == null, "Repeated stamp or hanging trial");
        verify(p, TRIAL, "field_temper", 0x8D, trials);
        verify(p, STEPS, "mineral_step", 0x93, steps);
        System.out.println("STEP_STATE " + label + " field=" + trials + " personal=" + steps + " ftb=" + steps);
    }

    private static void verify(ServerPlayer p, List<String> names, String path, int base, int expected) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        for (int i = 0; i < names.size(); i++) {
            boolean done = (expected & 1 << i) != 0;
            var goal = p.server.getAdvancements().get(id("progression/" + path + "/" + names.get(i)));
            var quest = file.getQuest(0x56D0715C11000000L + base + i);
            check(goal != null && p.getAdvancements().getOrStartProgress(goal).isDone() == done
                    && quest != null && team.isCompleted(quest) == done && quest.getTasks().size() == 1,
                    "Personal or quest mismatch " + names.get(i));
            var task = quest.getTasks().iterator().next();
            check(task.getId() == 0x56D0715C22000000L + base + i && team.isCompleted(task) == done
                    && team.getProgress(task) == (done ? 1 : 0), "FTB mismatch " + names.get(i));
        }
    }

    void prepare(ServerPlayer p, int style, int slot) {
        var pose = MineralSteps.snapshot(p);
        check(p == owner && p.onGround() && !p.isShiftKeyDown() && p.getInventory().selected == slot
                && pose.mode() == style && pose.cooldownTicks() == 0 && pose.durationTicks() == 0
                && p.position().distanceToSqr(Vec3.atBottomCenterOf(HOME)) < .0001, "Invalid start " + pose);
        origin = p.position();
        before = p.getMainHandItem().copy();
    }

    void moved(ServerPlayer p, String label, int style, int side) {
        var state = MineralSteps.snapshot(p);
        var delta = p.position().subtract(origin);
        deadline = time(p) + state.cooldownTicks();
        int cd = state.cooldownTicks(), follow = state.durationTicks();
        check(state.mode() == style && cd > 90 && cd <= 120 && follow == cd - 60
                && ItemStack.matches(before, p.getMainHandItem()), "Wrong step or modified weapon " + label + " " + state);
        if (style == 1) check(delta.z > .6 && Math.abs(delta.x) < .05, "Wrong forward motion " + delta);
        if (style == 2) check((side == 0 ? delta.z < -.55 : delta.x * side > .55)
                && p.hasEffect(MobEffects.FIRE_RESISTANCE), "Wrong dodge or missing fire resistance " + delta);
        if (style == 3) check(delta.y > .4 && (side == 0 || delta.x * side > .2)
                && p.hasEffect(MobEffects.SLOW_FALLING), "Wrong leap or missing slow fall " + delta);
        System.out.printf(Locale.ROOT, "STEP_MOVED %s slot=%d mode=%d dx=%.3f dy=%.3f dz=%.3f cd=%d follow=%d ready=%d%n",
                label, p.getInventory().selected, style, delta.x, delta.y, delta.z, cd, follow, deadline);
    }

    void blocked(ServerPlayer p, String label, boolean recovering) {
        var state = MineralSteps.snapshot(p);
        check(recovering ? state.cooldownTicks() > 0 && time(p) + state.cooldownTicks() == deadline
                : state.cooldownTicks() == 0 && state.durationTicks() == 0, "Unexpected recovery " + state);
        System.out.println("STEP_REJECT " + label + " cd=" + state.cooldownTicks() + " ready=" + deadline);
    }

    void gear(ServerPlayer p, boolean reopen) {
        int[] kills = {1, 4, 1, 1, 1};
        var inv = p.getInventory();
        for (int i = 0; i < kills.length; i++) {
            var rec = inv.getItem(i).get(WeaponMastery.COMPONENT);
            check(rec != null && ids[i].equals(rec.id()) && rec.progress().equals(new WeaponMastery.Progress(kills[i], kills[i], 1, 1)),
                    "Wrong original or extra mastery at slot " + i + " " + rec);
            System.out.println("STEP_GEAR slot=" + i + " id=" + rec.id() + " kills=" + kills[i] + " points=" + kills[i]);
        }
        var state = MineralSteps.snapshot(p);
        check(grants.size() == (reopen ? 0 : 12) && inv.countItem(Items.ARROW) == 11
                && p.getOffhandItem().is(item(FILE)) && inv.getItem(7).is(item(GUIDE)) && inv.getItem(5).is(item(LENS))
                && state.mode() == 1 && (reopen ? state.durationTicks() == 0 : state.durationTicks() > 0)
                && !p.hasEffect(MobEffects.SLOW_FALLING) && !p.hasEffect(MobEffects.FIRE_RESISTANCE),
                "Wrong retained kit, effects or window " + state);
        System.out.println("STEP_FINAL mode=1 cd=" + state.cooldownTicks() + " follow=" + state.durationTicks()
                + " ready=" + deadline + " grants=" + grants.size() + " arrows=11");
    }
}
