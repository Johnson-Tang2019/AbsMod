package test.local.absfield;

import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.landmark.LandmarkPiece;
import java.nio.file.Files;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Create only old-version terrain. This entrypoint has no post-upgrade dependencies. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class TreasureSeed {
    private static final List<Landmark> SITES = List.of(Landmark.BROOK_WHEEL, Landmark.SUN_DIAL_RUINS,
            Landmark.DEW_OBSERVATORY, Landmark.TIDE_ARCH, Landmark.BLOOM_TEA_HOUSE, Landmark.SNOW_BELL_LODGE);
    private static final int[] X = {104, 5768, -824, 376, 3064, 632};
    private static final int[] Z = {-632, -536, -1512, 280, -1976, 1544};
    private final String name = System.getProperty("absmod.treasureField", "");
    private int index = -1;
    private boolean done;

    public TreasureSeed() {
        check(name.matches("absmod-treasure-[0-9]{13}"), "Bad seed profile");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private void tick(ClientTickEvent.Post e) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (index == -1 && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("season35/treasure-seed") && name.equals("absmod-treasure-" + folder.getFileName())
                        && !Files.exists(save) && Files.isRegularFile(folder.resolve("profile.json")), "Expected new seed folder");
                mc.options.pauseOnLostFocus = false;
                index = 0;
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL,
                        false, Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(-8719L, true, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), new TitleScreen());
                return;
            }
            var game = mc.getSingleplayerServer();
            if (index < 0 || game == null || mc.player == null || mc.player.tickCount < 60 || mc.getOverlay() != null) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && game.getWorldData().getLevelName().equals(name)
                    && game.getWorldPath(LevelResource.ROOT).toRealPath().equals(save), "Unknown seed world");
            var id = mc.player.getUUID();
            game.submit(() -> {
                var p = game.getPlayerList().getPlayer(id);
                if (index < SITES.size()) generate(p, index);
                else {
                    check(!p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).contains("absmod:treasure_hunt"),
                            "Legacy journal already exists");
                    System.out.println("TREASURE_SEED_OWNER " + id);
                    game.saveEverything(true, true, true);
                }
            }).join();
            if (++index > SITES.size()) {
                done = true;
                System.out.println("TREASURE_PASS legacy=true reopen=false imported=false");
                mc.stop();
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("TREASURE_FAIL legacy " + index + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }

    private static String xyz(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    private static void generate(ServerPlayer p, int i) {
        var level = p.serverLevel();
        var site = SITES.get(i);
        var id = site.getSerializedName();
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .get(ResourceLocation.fromNamespaceAndPath("absmod", id));
        var start = level.getChunk(X[i] >> 4, Z[i] >> 4).getStartForStructure(structure);
        check(start != null && start.isValid() && start.getPieces().size() == 1, "No native structure " + id);
        var piece = (LandmarkPiece) start.getPieces().getFirst();
        var box = piece.getBoundingBox();
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++)
            for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) level.getChunk(x, z);
        var center = box.getCenter().atY(box.minY() + 2);
        var biome = level.getBiome(center);
        var boxes = piece.template().filterBlocks(piece.templatePosition(), piece.placeSettings().copy()
                .setBoundingBox(box), Blocks.CHEST);
        check(boxes.size() == 1 && structure.biomes().contains(biome), "Invalid template or biome");
        var pos = boxes.getFirst().pos();
        var chest = (ChestBlockEntity) level.getBlockEntity(pos);
        var seed = chest.getLootTableSeed();
        check(seed != 0 && chest.getLootTable() != null && chest.getLootTable().location().toString()
                .equals("absmod:chests/landmarks/" + id), "No native loot");
        if (i < 2) {
            chest.unpackLootTable(p);
            var kit = List.of("absmod:cherry_crystal", "minecraft:cherry_planks", "minecraft:carrot");
            for (int j = 0; j < kit.size(); j++) {
                int slot = 9 + i * 3 + j;
                check(p.getInventory().getItem(slot).isEmpty(), "Occupied old slot");
                for (int k = 0; k < chest.getContainerSize(); ++k) {
                    if (!BuiltInRegistries.ITEM.getKey(chest.getItem(k).getItem()).toString().equals(kit.get(j))) continue;
                    p.getInventory().setItem(slot, chest.removeItem(k, 1));
                    break;
                }
                check(!p.getInventory().getItem(slot).isEmpty(), "Missing old kit");
            }
            chest.clearContent();
            chest.setChanged();
            if (i == 1) check(level.removeBlock(pos, false), "Cannot remove old chest");
            System.out.println("TREASURE_KIT index=" + i + " altar=minecraft:cherry_planks offering=minecraft:carrot");
        }
        var state = i == 0 ? "empty" : i == 1 ? "removed" : "sealed";
        System.out.println("TREASURE_SITE index=" + i + " id=" + id + " center=" + xyz(center) + " chest="
                + xyz(pos) + " facing=" + piece.getRotation() + " biome=" + biome.unwrapKey().orElseThrow().location()
                + " state=" + state + " legacy=true imported=false seed=" + seed);
    }
}
