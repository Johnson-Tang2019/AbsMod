package test.local.absfield;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Record the untouched sites before any mining, table placement or gathering. */
final class SupplyRun {
    private static final Block CHERRY = local("cherry_ore"), ROSE = local("rose_gold_ore");
    private final ServerPlayer player;
    private final ServerLevel level;
    private final boolean survey;
    // Fixed reference near the first spawn so randomized player spawn offsets do not change the survey.
    private static final BlockPos ORIGIN = new BlockPos(-117, 64, 9);
    private BlockPos grove;
    private final Map<Block, List<BlockPos>> sites = new LinkedHashMap<>();
    private List<BlockPos> vaults, wrecks;
    private int phase;
    private SupplyJourney journey;

    SupplyRun(ServerPlayer player, boolean survey) {
        this.player = player;
        this.level = player.serverLevel();
        this.survey = survey;
        if (!player.getInventory().isEmpty() || player.totalExperience != 0 || !player.gameMode.isSurvival())
            throw new IllegalStateException("Unexpected starting player");
        System.out.println("SUPPLY_EMPTY survival=true seed=" + level.getSeed() + " spawn=" + player.blockPosition().toShortString());
    }

    static Block local(String path) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", path)).orElseThrow();
    }

    private void scan(Block block, int floor, int roof, int count, int radius) {
        List<BlockPos> found = SupplySurvey.find(level, grove, block, floor, roof, count, radius);
        long exposed = found.stream().filter(pos -> {
            for (var dir : Direction.values()) if (level.isEmptyBlock(pos.relative(dir))) return true;
            return false;
        }).count();
        System.out.println("SUPPLY_FOUND block=" + BuiltInRegistries.BLOCK.getKey(block)
                + " total=" + found.size() + " exposed=" + exposed);
        sites.put(block, found);
    }

    String tick() {
        if (!player.isAlive() || !player.gameMode.isSurvival()) throw new IllegalStateException("Survival lost");
        if (journey != null) return journey.tick();
        switch (++phase) {
            case 1 -> grove = SupplySurvey.grove(level, ORIGIN);
            case 2 -> scan(Blocks.CHERRY_LOG, 55, 210, 36, 2);
            case 3 -> scan(Blocks.PINK_PETALS, 55, 210, 24, 2);
            case 4 -> scan(CHERRY, 16, 128, 180, 4);
            case 5 -> scan(ROSE, -48, 16, 144, 4);
            case 6 -> scan(Blocks.IRON_ORE, -10, 180, 48, 2);
            case 7 -> scan(Blocks.DEEPSLATE_GOLD_ORE, -56, 0, 28, 2);
            case 8 -> scan(Blocks.AMETHYST_CLUSTER, -61, 50, 10, 7);
            case 9 -> {
                vaults = SupplyLoot.chests(level, grove, true, 256);
                System.out.println("SUPPLY_VAULT total=" + vaults.size());
            }
            case 10 -> {
                if (!survey) break;
                wrecks = new java.util.ArrayList<>();
                for (int skip = 0; skip < 8 && wrecks.size() < 3; skip++)
                    wrecks.addAll(SupplyLoot.chests(level, grove, false, 128, skip));
                System.out.println("SUPPLY_WRECK total=" + wrecks.size());
            }
            case 11 -> {
                sites.put(Blocks.STONE, SupplySpot.stone(level, grove));
                if (!survey) break;
                for (var entry : sites.entrySet()) {
                    var spot = SupplySpot.choose(player, entry.getKey(), entry.getValue(), true);
                    System.out.println("SUPPLY_FACE block=" + entry.getKey() + (spot == null ? " none"
                            : " feet=" + spot.feet().toShortString() + " target=" + spot.goal().toShortString()
                            + " first=" + spot.hit().getBlockPos().toShortString()));
                }
            }
            default -> {
                if (vaults.isEmpty()) throw new IllegalStateException("No original city chests");
                if (survey) return "end";
                journey = new SupplyJourney(player, grove, sites, vaults);
            }
        }
        return null;
    }
}
