package test.local.absfield;

import static test.local.absfield.NaturalTrekField.check;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Server observations. Only the isolated starting kit, initial location and walkable tunnel are supplied. */
final class NaturalProof {
    static final String NEEDLE = "rose_wayfinder", LENS = "vein_lens", LAMP = "cherry_blossom_lantern", RAW = "dawn_opal";
    private static final String[] TRIPS = {"opal", "silver", "tide"};
    private ServerPlayer owner;
    private SurveyTunnel route;
    private int startWalk, grants;
    private boolean logging;
    private final List<BlockPos> breaks = new ArrayList<>();
    private final StringBuilder walk = new StringBuilder("tick\tx\ty\tz\tmain\toff\twalk_cm\topal\n");
    private List<ItemStack> pack;
    private long initialTick;
    private BlockPos signal;

    NaturalProof() {
        NeoForge.EVENT_BUS.addListener(this::step);
        NeoForge.EVENT_BUS.addListener(this::mined);
        NeoForge.EVENT_BUS.addListener(this::earned);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("absmod", path);
    }

    static Item item(String path) { return BuiltInRegistries.ITEM.getOptional(id(path)).orElseThrow(); }

    private int walked() { return owner.getStats().getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM)); }

    private void step(PlayerTickEvent.Post event) {
        if (!logging || event.getEntity() != owner) return;
        var pos = owner.position();
        walk.append(owner.server.getTickCount() - initialTick).append('\t').append(pos.x).append('\t')
                .append(pos.y).append('\t').append(pos.z).append('\t')
                .append(BuiltInRegistries.ITEM.getKey(owner.getMainHandItem().getItem())).append('\t')
                .append(BuiltInRegistries.ITEM.getKey(owner.getOffhandItem().getItem())).append('\t')
                .append(walked() - startWalk).append('\t').append(owner.getInventory().countItem(item(RAW))).append('\n');
    }

    private void mined(BlockEvent.BreakEvent event) {
        if (event.getPlayer() != owner) return;
        breaks.add(event.getPos().immutable());
        System.out.println("TREK_NATURAL_BREAK " + event.getPos().toShortString() + " tool="
                + BuiltInRegistries.ITEM.getKey(owner.getMainHandItem().getItem()) + " state=" + event.getState());
    }

    private void earned(AdvancementProgressEvent event) {
        if (event.getEntity() != owner || event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()) return;
        var goal = event.getAdvancement().id();
        if (goal.getNamespace().equals("absmod") && goal.getPath().startsWith("progression/trek/")) {
            ++grants;
            System.out.println("TREK_NATURAL_GRANT " + goal + " owner=" + owner.getUUID());
        }
    }

    SurveyTunnel begin(ServerPlayer player) {
        check(owner == null && player.serverLevel() == player.server.overworld() && player.getInventory().isEmpty()
                && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Not a fresh survival survey copy");
        owner = player;
        try {
            route = SurveyTunnel.prepare(owner.serverLevel());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        check(!goal("survey/opal") && !goal("survey/mark") && !goal("survey/signal") && credit(false),
                "Existing survey or trek credit");
        check(player.getInventory().selected == 0, "Wrong starting slot");
        player.getInventory().setItem(0, item(NEEDLE).getDefaultInstance());
        player.getInventory().setItem(1, Items.IRON_PICKAXE.getDefaultInstance());
        player.getInventory().setItem(2, item(LAMP).getDefaultInstance());
        player.setItemInHand(InteractionHand.OFF_HAND, item(LENS).getDefaultInstance());
        player.inventoryMenu.broadcastFullState();
        return route;
    }

    void position() {
        // Allow any already tracked chunks to receive the opened path before the sole initial teleport.
        var player = owner;
        var feet = Vec3.atBottomCenterOf(route.home());
        player.teleportTo(player.serverLevel(), feet.x, feet.y + .125, feet.z, route.outward().getOpposite().toYRot(), 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        System.out.println("TREK_NATURAL_OWNER " + player.getUUID() + " home=" + route.home().toShortString());
    }

    private void playerReady() {
        check(owner.isAlive() && owner.server.getPlayerList().getPlayer(owner.getUUID()) == owner && owner.onGround()
                && owner.serverLevel() == owner.server.overworld() && !owner.isPassenger()
                && owner.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Lost walking player");
    }

    void start() {
        playerReady();
        check(owner.position().distanceToSqr(Vec3.atBottomCenterOf(route.home())) < 1E-5, "Wrong start");
        startWalk = walked();
        initialTick = owner.server.getTickCount();
        logging = true;
    }

    private boolean goal(String path) {
        var goal = owner.server.getAdvancements().get(id("progression/" + path));
        check(goal != null, "Missing advancement " + path);
        return owner.getAdvancements().getOrStartProgress(goal).isDone();
    }

    private boolean credit(boolean done) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(owner).orElseThrow();
        for (int i = 0; i < TRIPS.length; i++) {
            var quest = file.getQuest(0x56D0715C11000078L + i);
            check(quest != null && quest.streamDependencies().findAny().isEmpty() && quest.getTasks().size() == 1,
                    "Unexpected FTB quest " + i);
            var task = quest.getTasks().iterator().next();
            check(task.getCodeString().equals("%016X".formatted(0x56D0715C22000078L + i)), "Wrong FTB task " + i);
            boolean expected = i == 0 && done;
            if (goal("trek/" + TRIPS[i]) != expected || team.isCompleted(quest) != expected
                    || team.isCompleted(task) != expected) return false;
        }
        return grants == (done ? 1 : 0);
    }

    private void note(boolean heard, boolean harvested) {
        var saved = owner.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var trip = saved.getCompound("absmod:survey_treks").getCompound("opal");
        check(trip.contains("home", Tag.TAG_LONG) && trip.getLong("home") == route.home().asLong()
                && saved.getCompound("absmod:waypoints").getCompound("stops").getLong("minecraft:overworld") == route.home().asLong()
                && trip.contains("echo", Tag.TAG_LONG) == heard && trip.contains("sample", Tag.TAG_LONG) == harvested
                && (!heard || trip.getLong("echo") == route.target().asLong())
                && (!harvested || trip.getLong("sample") == route.target().asLong()), "Unexpected trek state " + trip);
        check(credit(false), "Early credit");
    }

    void marked() {
        playerReady();
        note(false, false);
        check(goal("survey/mark") && owner.getMainHandItem().is(item(NEEDLE))
                && owner.getOffhandItem().is(item(LENS)), "Wrong starting hands");
        System.out.println("TREK_NATURAL_MARK needle=main lens=off");
    }

    void heard() {
        playerReady();
        note(true, false);
        signal = owner.blockPosition();
        check(goal("survey/signal") && !goal("survey/opal") && owner.getMainHandItem().is(item(LENS))
                && owner.getOffhandItem().is(item(LAMP)) && signal.distSqr(route.target()) >= 36
                && signal.distSqr(route.target()) <= 64 && breaks.isEmpty(), "Unexpected signal");
        try {
            route.inspect(owner.serverLevel(), false);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        System.out.println("TREK_NATURAL_SIGNAL at=" + signal.toShortString() + " ore=" + route.target().toShortString()
                + " distance2=" + (int) signal.distSqr(route.target()));
    }

    void harvest() {
        playerReady();
        note(true, true);
        var pick = owner.getMainHandItem();
        int mined = owner.getStats().getValue(Stats.BLOCK_MINED.get(BuiltInRegistries.BLOCK.getOptional(id(route.block())).orElseThrow()));
        int collected = owner.getStats().getValue(Stats.ITEM_PICKED_UP.get(item(RAW)));
        check(breaks.equals(List.of(route.target())) && pick.is(Items.IRON_PICKAXE) && !pick.isEnchanted()
                && pick.getDamageValue() == 1 && owner.getInventory().countItem(item(RAW)) == 1
                && goal("survey/opal") && mined == 1 && collected == 1, "Expected one normal harvest " + mined + "/" + collected);
        System.out.println("TREK_NATURAL_HARVEST mined=" + mined + " pickup=" + collected + " wear=" + pick.getDamageValue());
    }

    void arrived() {
        playerReady();
        note(true, true);
        check(owner.blockPosition().distSqr(route.home()) <= 9 && owner.getMainHandItem().is(item(NEEDLE))
                && owner.getOffhandItem().is(item(LAMP)) && owner.getInventory().countItem(item(RAW)) == 1,
                "Wrong hands or distance on return");
        pack = new ArrayList<>();
        for (int i = 0; i < owner.getInventory().getContainerSize(); ++i) pack.add(owner.getInventory().getItem(i).copy());
        System.out.println("TREK_NATURAL_ARRIVED " + owner.blockPosition().toShortString() + " distance2="
                + (int) owner.blockPosition().distSqr(route.home()) + " ftb=false personal=false");
    }

    boolean reported() {
        playerReady();
        if (!credit(true)) return false;
        check(!owner.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getCompound("absmod:survey_treks").contains("opal"), "Finished trek still active");
        for (int i = 0; i < pack.size(); ++i) check(ItemStack.matches(pack.get(i), owner.getInventory().getItem(i)),
                "Report changed slot " + i);
        return true;
    }

    void finish() {
        check(reported() && logging && walked() - startWalk >= 5500 && breaks.equals(List.of(route.target())),
                "Expected a complete walk with one harvest");
        logging = false;
        try {
            route.inspect(owner.serverLevel(), true);
            Files.writeString(Path.of("walk.tsv"), walk);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        owner.server.saveEverything(true, true, true);
        System.out.println("TREK_NATURAL_PASS walkedCm=" + (walked() - startWalk)
                + " ftb=56D0715C11000078 task=56D0715C22000078 personal=1 opal=1 paid=0 protected="
                + (route.preserved().size() - 1));
    }
}
