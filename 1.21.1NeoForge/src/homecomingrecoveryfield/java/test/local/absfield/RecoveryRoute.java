package test.local.absfield;

import static test.local.absfield.HomecomingRecoveryField.check;
import static test.local.absfield.HomecomingRecoveryField.query;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.survey.Homecoming;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Supply gear and access tunnels, then observe real survival breaks, messages, advancement grants and save data. */
final class RecoveryRoute {
    private static final String KEY = "absmod:homecoming";
    private static final int BLADE = 31, BOW = 32, RAW = 33, COPY = 35;
    private static final List<String> GOALS = List.of("sample", "deep", "victory", "picnic", "wish", "encore");
    private enum Trial {
        EMPTY(-1, false, false, ""), PLACED(BLADE, false, false, ""),
        PLAIN(RAW, false, false, "invalid"), WEAK(BLADE, false, false, ""),
        CLONED(BLADE, false, false, "invalid"), BIND(BLADE, false, false, "started"),
        REPEAT(BLADE, true, true, ""), DUPLICATE(BLADE, true, false, "invalid"),
        OTHER(BOW, true, false, "other"), PROTECTED(BOW, true, true, "protected"),
        SWITCH(BOW, true, true, "restarted"), COLD_AGAIN(BOW, false, true, "");

        final int hand;
        final boolean deep, sneak;
        final String notice;
        Trial(int hand, boolean deep, boolean sneak, String notice) {
            this.hand = hand;
            this.deep = deep;
            this.sneak = sneak;
            this.notice = notice;
        }
        boolean cloneItem() { return this == CLONED || this == DUPLICATE; }
        boolean silk() { return this == EMPTY || this == BIND; }
    }

    private final HomecomingRecoveryField run;
    private final List<String> notices = new ArrayList<>();
    private final List<String> earned = new ArrayList<>();
    private List<RecoveryOre> lanes;
    private RecoveryOre lane;
    private ServerPlayer original;
    private CompoundTag bound, damage;
    private UUID owner;
    private int held = -1, breaks, marks;
    private boolean mining;

    RecoveryRoute(HomecomingRecoveryField run) {
        this.run = run;
        NeoForge.EVENT_BUS.addListener(this::notice);
        NeoForge.EVENT_BUS.addListener(this::progress);
        NeoForge.EVENT_BUS.addListener(this::observed);
    }

    private void notice(ClientChatReceivedEvent.System event) {
        String prefix = "homecoming.absmod.";
        if (event.getMessage().getContents() instanceof TranslatableContents value && value.getKey().startsWith(prefix)) {
            notices.add(value.getKey().substring(prefix.length()));
            check(!event.getMessage().getString().contains(prefix), "missing translation " + value.getKey());
        }
    }

    private void progress(AdvancementProgressEvent event) {
        if (event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        String prefix = "absmod:progression/homecoming/";
        String key = event.getAdvancement().id().toString();
        if (key.startsWith(prefix)) {
            earned.add(key.substring(prefix.length()));
            System.out.println("RECOVERY_GRANT " + key.substring(prefix.length()));
        }
    }

    private void observed(BlockEvent.BreakEvent event) {
        if (event.getPlayer() != original) return;
        if (!mining || !event.getPos().equals(lane.sample())) breaks = -1000;
        else breaks++;
    }

    private static ItemStack item(String id) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(id)).orElseThrow().getDefaultInstance();
    }

    private static CompoundTag persisted(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static CompoundTag trip(ServerPlayer p) { return persisted(p).getCompound(KEY); }

    private void setup(ServerPlayer p, boolean reopen) {
        owner = p.getUUID();
        original = p;
        check(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && !p.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY), "not ordinary survival");
        if (reopen) {
            marks = 3;
            held = BOW;
            bound = trip(p).copy();
            audit(p, "reopened", Inventory.SLOT_OFFHAND);
            check(Homecoming.ready(p, p.getOffhandItem()), "bound bow unavailable after restart");
            lanes = RecoveryOre.scan(p, 1, 0);
            return;
        }
        audit(p, "fresh", -1);
        var bag = p.getInventory();
        for (int slot : List.of(BLADE, BOW, RAW, COPY, Inventory.SLOT_OFFHAND))
            check(bag.getItem(slot).isEmpty(), "occupied test slot " + slot);
        var blade = item("meow_blade_stage_2");
        var bow = item("blossom_bow_stage_2");
        check(WeaponMastery.imprint(blade, 1, 1) && WeaponMastery.imprint(bow, 1, 2), "fixture tempering");
        bag.setItem(BLADE, blade);
        bag.setItem(BOW, bow);
        bag.setItem(RAW, item("meow_blade_stage_2"));
        p.inventoryMenu.broadcastFullState();
        lanes = RecoveryOre.scan(p, 5, 5);
    }

    private void audit(ServerPlayer p, String label, int expectedSlot) {
        var status = Homecoming.snapshot(p);
        check(owner.equals(p.getUUID()) && status.available() && status.completions() == 0
                && status.bestTicks() == 0 && status.lastTicks() == 0 && Homecoming.slot(p) == expectedSlot,
                "wrong owner, time or slot " + label + " " + status + " slot=" + Homecoming.slot(p));
        if (marks == 0) {
            check(status.stage() == 0 && !persisted(p).contains(KEY), "false start " + label);
        } else {
            check(status.stage() == 1 && status.role() == (marks == 1 ? Role.BLADE : Role.BOW)
                    && status.weapon().equals(bound.getUUID("weapon")) && bound.equals(trip(p))
                    && status.elapsedTicks() == p.server.overworld().getGameTime() - bound.getLong("started"),
                    "trip changed " + label + " " + status);
        }
        int actual = 0;
        for (int i = 0; i < GOALS.size(); ++i) {
            var goal = p.server.getAdvancements().get(Petalweaver.id("progression/homecoming/" + GOALS.get(i)));
            check(goal != null, "missing " + GOALS.get(i));
            if (p.getAdvancements().getOrStartProgress(goal).isDone()) actual |= 1 << i;
        }
        check(actual == marks, "unexpected advancement mask " + actual);
        System.out.println("RECOVERY_STATE " + label + " stage=" + status.stage() + " slot=" + expectedSlot
                + " marks=" + marks + " owner=" + owner + " weapon=" + status.weapon() + " round="
                + (bound == null ? "-" : bound.getUUID("round")) + " start=" + (bound == null ? -1 : bound.getLong("started"))
                + " time=" + p.server.overworld().getGameTime());
    }

    private void prepare(ServerPlayer p, Trial trial) {
        if (trial != Trial.PLACED) {
            lane = lanes.stream().filter(l -> l.deep() == trial.deep).findFirst().orElseThrow();
            lanes.remove(lane);
            lane.travel(p);
        }
        var bag = p.getInventory();
        if (held != trial.hand) {
            if (held >= 0) {
                check(bag.getItem(held).isEmpty(), "reserved weapon slot filled");
                bag.setItem(held, bag.removeItemNoUpdate(Inventory.SLOT_OFFHAND));
            }
            held = trial.hand;
            if (held >= 0) p.setItemInHand(InteractionHand.OFF_HAND, bag.removeItemNoUpdate(held));
        }
        if (trial.cloneItem()) {
            check(bag.getItem(COPY).isEmpty(), "unexpected copy");
            bag.setItem(COPY, p.getOffhandItem().copy());
        }
        if (trial == Trial.PROTECTED) {
            check(bound.equals(trip(p)), "lost active record");
            damage = bound.copy();
            damage.putInt("version", 2);
            damage.putString("future", "preserve");
            persisted(p).put(KEY, damage.copy());
            check(!Homecoming.snapshot(p).available(), "unknown ledger accepted");
        }
        var tool = new ItemStack(trial == Trial.WEAK ? Items.STONE_PICKAXE : Items.IRON_PICKAXE);
        if (trial.silk()) tool.enchant(p.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        p.setItemInHand(InteractionHand.MAIN_HAND, tool);
        p.inventoryMenu.broadcastFullState();
    }

    private void begin(ServerPlayer p, Trial trial) {
        var state = p.level().getBlockState(lane.sample());
        check(p == original && p.onGround() && p.isShiftKeyDown() == trial.sneak && p.canInteractWithBlock(lane.sample(), 0)
                && state.getValue(VeinOreBlock.NATURAL) == (trial != Trial.PLACED)
                && p.hasCorrectToolForDrops(state, p.level(), lane.sample()) == (trial != Trial.WEAK),
                "invalid trial posture or target " + trial);
        check(Homecoming.ready(p, p.getOffhandItem()) == (held >= 0 && held != RAW && !trial.cloneItem()),
                "unexpected qualification " + trial);
        check(breaks == 0 && !mining, "unplanned break");
        mining = true;
    }

    private void finish(ServerPlayer p, Trial trial) {
        check(breaks == 1 && mining && p.level().isEmptyBlock(lane.sample()) && p.getMainHandItem().getDamageValue() == 1,
                "wrong break count or pick wear " + trial + " count=" + breaks);
        breaks = 0;
        mining = false;
        if (trial == Trial.PROTECTED) {
            check(damage.equals(trip(p)) && !Homecoming.snapshot(p).available(), "future record overwritten");
            persisted(p).put(KEY, bound.copy());
        }
        if (trial == Trial.BIND || trial == Trial.SWITCH) {
            var fresh = trip(p).copy();
            check(fresh.getUUID("weapon").equals(p.getOffhandItem().get(WeaponMastery.COMPONENT).id())
                    && (bound == null || !bound.getUUID("round").equals(fresh.getUUID("round"))
                    && fresh.getLong("started") > bound.getLong("started")), "stale ticket");
            bound = fresh;
            marks = trial == Trial.BIND ? 1 : 3;
        }
        int slot = marks == 0 ? -1 : trial.cloneItem() ? -2 : marks == 1 && held != BLADE ? BLADE : Inventory.SLOT_OFFHAND;
        audit(p, trial.name(), slot);
        if (trial.cloneItem()) {
            check(ItemStack.matches(p.getOffhandItem(), p.getInventory().getItem(COPY)), "duplicate fixture changed");
            p.getInventory().removeItemNoUpdate(COPY);
            p.inventoryMenu.broadcastFullState();
        }
        System.out.println("RECOVERY_BREAK " + trial + " pos=" + lane.sample().toShortString().replace(" ", "")
                + " natural=" + (trial != Trial.PLACED) + " deep=" + trial.deep + " sneak=" + trial.sneak
                + " silk=" + trial.silk());
    }

    private static void aim(Minecraft mc, Vec3 point) {
        var d = point.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    private static boolean target(Minecraft mc, BlockPos pos) {
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(pos);
    }

    private void mine(Trial trial) {
        run.server("approach " + trial, 9, p -> prepare(p, trial));
        run.until("gear " + trial, mc -> mc.player.onGround() && mc.player.blockPosition().equals(lane.feet())
                && mc.player.getMainHandItem().is(trial == Trial.WEAK ? Items.STONE_PICKAXE : Items.IRON_PICKAXE)
                && mc.level.getBlockState(lane.sample()).hasProperty(VeinOreBlock.NATURAL));
        run.act("posture " + trial, 5, mc -> mc.options.keyShift.setDown(trial.sneak));
        run.act("aim " + trial, 3, mc -> aim(mc, Vec3.atCenterOf(lane.sample())));
        run.until("target " + trial, mc -> mc.player.isShiftKeyDown() == trial.sneak && target(mc, lane.sample()));
        run.server("begin " + trial, 0, p -> begin(p, trial));
        run.act("attack " + trial, 0, mc -> {
            mc.options.keyAttack.setDown(true);
            KeyMapping.click(mc.options.keyAttack.getKey());
        });
        run.until("break " + trial, mc -> {
            if (!mc.level.isEmptyBlock(lane.sample())) return false;
            HomecomingRecoveryField.release(mc);
            return true;
        });
        run.act("settle " + trial, 16, HomecomingRecoveryField::release);
        run.server("verify " + trial, 3, p -> finish(p, trial));
        run.act("notices " + trial, 0, mc -> {
            check(notices.equals(trial.notice.isEmpty() ? List.of() : List.of(trial.notice)), "unexpected " + notices);
            notices.clear();
        });
    }

    private void placeBack() {
        run.server("pickup silk ore", 5, p -> {
            var ore = item("dawn_opal_ore").getItem();
            for (var drop : p.serverLevel().getEntitiesOfClass(ItemEntity.class, new AABB(lane.sample()).inflate(2))) {
                check(drop.getItem().is(ore) && !drop.hasPickUpDelay() && drop.distanceToSqr(p) < 16, "wrong silk drop");
                drop.playerTouch(p);
            }
            var bag = p.getInventory();
            check(bag.countItem(ore) == 1, "missing silk block");
            p.setItemInHand(InteractionHand.MAIN_HAND, bag.removeItemNoUpdate(bag.findSlotMatchingItem(ore.getDefaultInstance())));
            p.inventoryMenu.broadcastFullState();
        });
        run.act("aim support", 4, mc -> aim(mc, Vec3.atBottomCenterOf(lane.sample()).add(0, -.005, 0)));
        run.until("support", mc -> target(mc, lane.sample().below())
                && ((BlockHitResult) mc.hitResult).getDirection() == Direction.UP);
        run.act("replace", 7, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.server("verify placement", 2, p -> {
            var state = p.level().getBlockState(lane.sample());
            check(state.getBlock().asItem() == item("dawn_opal_ore").getItem()
                    && !state.getValue(VeinOreBlock.NATURAL) && p.getMainHandItem().isEmpty(), "forged natural flag");
        });
    }

    private void death(ServerPlayer p) {
        audit(p, "before_death", Inventory.SLOT_OFFHAND);
        p.kill();
        check(p.isDeadOrDying(), "death canceled");
        int copies = 0;
        for (var item : p.serverLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(5))) {
            var mark = item.getItem().get(WeaponMastery.COMPONENT);
            if (mark != null && mark.id().equals(bound.getUUID("weapon"))) copies++;
        }
        check(copies == 1, "expected exactly one dropped bow");
        System.out.println("RECOVERY_DEATH dropped=1 keepInventory=false");
    }

    void schedule(boolean reopen) {
        run.server("setup", 4, p -> setup(p, reopen));
        if (reopen) {
            mine(Trial.COLD_AGAIN);
            run.server("death", 1, this::death);
            run.until("respawn", mc -> query(mc, p -> p != null && p != original && p.isAlive()));
            run.server("verify respawn", 6, p -> audit(p, "after_death", -1));
        } else {
            mine(Trial.EMPTY);
            placeBack();
            for (var trial : Trial.values()) if (trial != Trial.EMPTY && trial != Trial.COLD_AGAIN) mine(trial);
        }
        run.server("exit", 1, p -> {
            check(lanes.isEmpty() && !mining && breaks == 0 && earned.equals(reopen ? List.of() : List.of("sample", "deep")),
                    "missing or repeated advancement " + earned);
            audit(p, "saved", reopen ? -1 : Inventory.SLOT_OFFHAND);
        });
    }
}
