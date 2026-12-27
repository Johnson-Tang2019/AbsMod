package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.enchantment.TrailEnchantments;
import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.landmark.LandmarkPiece;
import com.abyssredemption.absmod.landmark.LandmarkSearch;
import com.abyssredemption.absmod.registry.ModItems;
import com.google.gson.Gson;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Observe one real, unmodified loot table and two overlapping server menus in a new Overworld. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class ChestField {
    private static final String MILL = "brook_wheel";
    private static final String ROLL = "absfield:open_mill";
    private static final String ARRIVAL = "absmod:progression/at_the_threshold";
    private static final String MARK = "absmod:progression/echoes/" + MILL;
    private static final String CRYSTAL = "absmod:cherry_crystal";
    private static final String CHIME = "absmod:harmony/chest_chime";
    private static final String COOLDOWN = "absmod:next_chest_whisper";
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private final boolean quests = "quests".equals(System.getProperty("absfield.matrix"));
    private int stage, start, next;
    private ServerPlayer a, b;
    private ChestBlockEntity chest;
    private CompoundTag untouched, other;
    private Map<String, Integer> rolled;

    public ChestField() {
        if ("chest".equals(System.getProperty("absfield.profile"))) NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static boolean done(ServerPlayer p, String id) {
        var goal = p.server.getAdvancements().get(ResourceLocation.parse(id));
        check(goal != null, "Missing " + id);
        return p.getAdvancements().getOrStartProgress(goal).isDone();
    }

    private static CompoundTag trail(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("absmod:landmark_trail");
    }

    private static Map<String, Integer> contents(Container inventory) {
        var result = new TreeMap<String, Integer>();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (stack.isEmpty() || stack.is(Items.IRON_HELMET) || stack.is(Items.COMPASS)) continue;
            result.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
        }
        return result;
    }

    private void locate() {
        var world = a.serverLevel();
        var entrance = BlockPos.of(trail(a).getLong("Entrance"));
        other = trail(b).copy();
        check(MILL.equals(trail(a).getString("Site")) && "dew_observatory".equals(other.getString("Site"))
                && other.getLong("Entrance") != entrance.asLong(), "Mixed player targets");
        world.getChunkAt(entrance);
        var structure = world.structureManager().getStructureWithPieceAt(entrance,
                value -> value.is(LandmarkSearch.key(Landmark.BROOK_WHEEL)));
        check(structure.isValid(), "Predicted mill did not generate at " + entrance);
        var piece = (LandmarkPiece)structure.getPieces().getFirst();
        check(piece.entrance(Landmark.BROOK_WHEEL).equals(entrance), "Wrong entrance");
        var blocks = piece.template().filterBlocks(piece.templatePosition(),
                piece.placeSettings().copy().setBoundingBox(piece.getBoundingBox()), Blocks.CHEST);
        check(blocks.size() == 1, "Mill template");
        var pos = blocks.getFirst().pos();
        chest = (ChestBlockEntity)world.getBlockEntity(pos);
        check(chest != null && chest.getLootTable() != null && chest.getLootTableSeed() != 0
                && chest.getLootTable().location().toString().equals("absmod:chests/landmarks/" + MILL), "Fresh box");
        untouched = chest.saveWithFullMetadata(world.registryAccess());
        System.out.println("ECHO_CHEST fresh=" + pos.toShortString() + " seed=" + chest.getLootTableSeed()
                + " entrance=" + entrance.toShortString() + " peer=" + BlockPos.of(other.getLong("Entrance")));
        var front = piece.getRotation().rotate(Direction.SOUTH);
        int assigned = 0;
        for (int depth = 1; depth <= 3; depth++) {
            for (int offset : new int[]{0, -1, 1, 2}) {
                var spot = pos.relative(front, depth).relative(front.getClockWise(), offset);
                var player = assigned == 0 ? a : b;
                var feet = Vec3.atBottomCenterOf(spot);
                if (!piece.getBoundingBox().isInside(spot) || !world.getBlockState(spot.below()).isFaceSturdy(world, spot.below(), Direction.UP)
                        || !world.noCollision(player, player.getBoundingBox().move(feet.subtract(player.position())))) continue;
                var delta = Vec3.atCenterOf(pos).subtract(feet);
                player.teleportTo(world, feet.x, feet.y, feet.z, Set.of(),
                        (float)Math.toDegrees(Math.atan2(-delta.x, delta.z)), 33);
                var helmet = new ItemStack(Items.IRON_HELMET);
                helmet.enchant(world.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                        .getHolderOrThrow(TrailEnchantments.CHEST_WHISPER), 1);
                player.setItemSlot(EquipmentSlot.HEAD, helmet);
                // Let the clients render the new room before holding the compass and probing.
                player.setItemInHand(MAIN, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                player.inventoryMenu.broadcastFullState();
                if (++assigned == 2) return;
            }
        }
        throw new AssertionError("No two clear floor tiles by chest");
    }

    private static void probe(ServerPlayer p) {
        p.setShiftKeyDown(true);
        try {
            check(TrailEnchantments.range(p) == 12 && p.gameMode.useItem(p, p.level(),
                    p.getMainHandItem(), MAIN).consumesAction(), "Whisper");
            check(p.getPersistentData().getLong(COOLDOWN) == p.server.overworld().getGameTime() + 100, "Cooldown");
        } finally {
            p.setShiftKeyDown(false);
        }
    }

    private void open(ServerPlayer p) {
        var pos = chest.getBlockPos();
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        check(p.canInteractWithBlock(pos, 0) && p.gameMode.useItemOn(p, p.level(), p.getMainHandItem(), MAIN, hit)
                .consumesAction(), "Use real chest");
        check(p.containerMenu instanceof ChestMenu menu && menu.getContainer() == chest, "Expected chest menu");
    }

    private void probeCheck(String key) {
        for (var p : List.of(a, b)) p.sendSystemMessage(Component.literal("CHEST_CHECK harmony.absmod." + key));
    }

    private void routes() {
        check(done(a, ARRIVAL) && !done(b, ARRIVAL) && !trail(a).contains("Entrance")
                && trail(a).getLongArray(MILL).length == 1 && trail(b).equals(other), "Arrival or history leak");
    }

    private void openTogether() {
        check(untouched.equals(chest.saveWithFullMetadata(a.registryAccess())), "Probe changed loot");
        for (var p : List.of(a, b)) check(done(p, CHIME) && !done(p, ROLL), "Premature roll or missed probe");
        open(a);
        check(chest.getLootTable() == null && done(a, ROLL), "Missing first roll");
        var once = chest.saveWithFullMetadata(a.registryAccess());
        rolled = contents(chest);
        open(b);
        check(!done(b, ROLL) && once.equals(chest.saveWithFullMetadata(b.registryAccess()))
                && rolled.getOrDefault(CRYSTAL, 0) == 1, "Second roll");
        System.out.println("ECHO_OPEN tick=" + a.server.getTickCount() + " both=true rolled=" + rolled);
    }

    private void divide() throws Exception {
        var still = contents(chest);
        var remainder = new TreeMap<>(rolled);
        remainder.remove(CRYSTAL);
        check(still.equals(remainder), "Contested slot changed other contents");
        var alpha = contents(a.getInventory());
        var beta = contents(b.getInventory());
        check(alpha.getOrDefault(CRYSTAL, 0) + beta.getOrDefault(CRYSTAL, 0) == 1, "Crystal count");
        int turns = 0;
        for (int i = 0; i < 27; ++i) {
            if (chest.getItem(i).isEmpty()) continue;
            var player = ++turns % 2 == 0 ? a : b;
            player.containerMenu.clicked(i, 0, ClickType.QUICK_MOVE, player);
        }
        a.closeContainer();
        b.closeContainer();
        alpha = contents(a.getInventory());
        beta = contents(b.getInventory());
        var total = new TreeMap<>(alpha);
        beta.forEach((key, count) -> total.merge(key, count, Integer::sum));
        check(!alpha.isEmpty() && !beta.isEmpty() && rolled.equals(total) && chest.isEmpty(), "Conservation " + total);
        check(a.level().getEntitiesOfClass(ItemEntity.class, a.getBoundingBox().inflate(6)).isEmpty(), "Loose loot");
        open(b);
        open(a);
        check(chest.isEmpty() && !done(b, ROLL) && chest.getLootTable() == null, "Reopened roll");
        a.closeContainer();
        b.closeContainer();
        Files.writeString(Path.of("chest.json"), new Gson().toJson(Map.of("rolled", rolled,
                a.getScoreboardName(), alpha, b.getScoreboardName(), beta)));
        System.out.println("ECHO_DISTRIBUTED alpha=" + alpha + " beta=" + beta);
    }

    private static void bless(ServerPlayer p) {
        var kind = GuardianKind.BELL_HARE;
        var prerequisite = p.server.getAdvancements().get(ResourceLocation.parse("absmod:progression/" + kind.advancement()));
        check(prerequisite != null && p.getAdvancements().award(prerequisite, "complete"), "Victory fixture");
        p.setItemInHand(MAIN, new ItemStack(BuiltInRegistries.ITEM.getOptional(
                ResourceLocation.parse("absmod:" + kind.trophy())).orElseThrow()));
        check(p.gameMode.useItem(p, p.level(), p.getMainHandItem(), MAIN).consumesAction() && done(p, MARK), "Echo");
    }

    private boolean files(String name) {
        return Files.isRegularFile(Path.of("../PetalAlpha/" + name)) && Files.isRegularFile(Path.of("../PetalBeta/" + name));
    }

    private void advance(MinecraftServer server, int tick) throws Exception {
        switch (stage) {
            case 0 -> {
                a = server.getPlayerList().getPlayerByName("PetalAlpha");
                b = server.getPlayerList().getPlayerByName("PetalBeta");
                if (a == null || b == null || a.tickCount < 80 || b.tickCount < 80) return;
                var team = (PartyTeam)FTBTeamsAPI.api().getManager().createPartyTeam(a, "Mill", "", Color4I.WHITE);
                team.invite(a, List.of(b.getGameProfile()));
                team.join(b);
                for (var p : List.of(a, b)) {
                    check(trail(p).isEmpty() && !done(p, MARK) && !done(p, CHIME) && !done(p, ROLL), "Fresh players");
                    p.setGameMode(GameType.SURVIVAL);
                    p.getInventory().clearContent();
                    p.setItemInHand(MAIN, ModItems.FIELD_GUIDE.get().getDefaultInstance());
                    p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COMPASS));
                    p.inventoryMenu.broadcastFullState();
                }
            }
            case 1 -> {
                if (!trail(a).contains("Entrance") || !trail(b).contains("Entrance")) return;
                if (chest == null) {
                    locate();
                    next = tick + 60;
                    return;
                }
                check(!done(a, ARRIVAL), "Already arrived");
                for (var p : List.of(a, b)) {
                    p.setItemInHand(MAIN, new ItemStack(Items.COMPASS));
                    p.inventoryMenu.broadcastFullState();
                }
                probe(a);
                probe(b);
                start = tick;
                next = tick + 24;
            }
            case 2 -> {
                routes();
                probeCheck("echo");
                next = start + 55;
            }
            case 3 -> {
                b.sendSystemMessage(Component.literal("CHEST_CHECK trail.absmod.bearing"));
                openTogether();
            }
            case 4 -> {
                if (!files("slot.txt")) return;
                check(Files.readString(Path.of("../PetalAlpha/slot.txt")).equals(
                        Files.readString(Path.of("../PetalBeta/slot.txt"))), "Different slots");
                Files.writeString(Path.of("race.go"), "click");
            }
            case 5 -> {
                if (!files("click.done") || contents(chest).containsKey(CRYSTAL)) return;
                next = tick + 16;
            }
            case 6 -> {
                divide();
                next = Math.max(start + 110, tick + 8);
            }
            case 7 -> {
                probe(a);
                probe(b);
                next = tick + 24;
            }
            case 8 -> {
                probeCheck("quiet");
                routes();
                bless(a);
                check(!done(b, MARK), "Team leaked personal echo");
                bless(b);
                next = tick + 40;
            }
            case 9 -> {
                routes();
                if (quests) {
                    var file = ServerQuestFile.INSTANCE;
                    for (var p : List.of(a, b)) {
                        for (int id : new int[]{0x28, 0x34, 0x35, 0x37, 0x51}) check(file.getTeamData(p).orElseThrow()
                                .isCompleted(file.getQuest(0x56D0715C11000000L + id)), "Unfinished shared quest " + id);
                    }
                }
                System.out.println("ECHO_PASS quests=" + quests + " chest=shared singleRoll=true personal=2");
                server.halt(false);
            }
        }
        stage++;
    }

    private void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        int tick = server.getTickCount();
        if (stage >= 10 || tick < next) return;
        try {
            var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            check(server.isDedicatedServer() && server.getPort() == Integer.getInteger("absfield.port", -1)
                    && root.getFileName().toString().equals("absmod-party-" + System.getProperty("absfield.session"))
                    && root.getParent().equals(Path.of("").toAbsolutePath().normalize()), "Isolated server only");
            check(tick < 7200, "Stage timeout");
            advance(server, tick);
        } catch (Throwable error) {
            System.out.println("ECHO_FAIL stage=" + stage + " " + error);
            error.printStackTrace();
            stage = 10;
            server.halt(false);
        }
    }
}
