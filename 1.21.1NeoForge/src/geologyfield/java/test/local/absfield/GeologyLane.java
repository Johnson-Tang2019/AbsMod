package test.local.absfield;

import static test.local.absfield.GeologyField.check;

import com.abyssredemption.absmod.survey.VeinOreBlock;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Fixed surveyed coordinates, validated independently against the old seed's sampler output. */
record GeologyLane(ResourceKey<Level> level, String block, String drop, String biome, BlockPos pos, Direction side) {
    private static final String OPAL = "dawn_opal_ore", DEEP = "deepslate_dawn_opal_ore";
    private static final String GROVE = "cherry_grove", PLAIN = "sunflower_plains";
    static final GeologyLane CHERRY = new GeologyLane(Level.OVERWORLD, "cherry_ore", "cherry_crystal", GROVE,
            new BlockPos(104, 19, 124), Direction.EAST);
    static final GeologyLane ROSE = new GeologyLane(Level.OVERWORLD, "rose_gold_ore", "raw_rose_gold", PLAIN,
            new BlockPos(106, -36, 109), Direction.WEST);
    static final GeologyLane WEAK = new GeologyLane(Level.OVERWORLD, OPAL, "dawn_opal", GROVE,
            new BlockPos(136, 20, 118), Direction.EAST);
    static final GeologyLane SIGNAL = new GeologyLane(Level.OVERWORLD, OPAL, "dawn_opal", GROVE,
            new BlockPos(111, 9, 122), Direction.WEST);
    static final GeologyLane OUTSIDE = new GeologyLane(Level.OVERWORLD, OPAL, "dawn_opal", GROVE,
            new BlockPos(108, 10, 126), Direction.EAST);
    static final GeologyLane EDGE = new GeologyLane(Level.OVERWORLD, OPAL, "dawn_opal", GROVE,
            new BlockPos(108, 9, 126), Direction.SOUTH);
    static final GeologyLane LAYER = new GeologyLane(Level.OVERWORLD, DEEP, "dawn_opal", GROVE,
            new BlockPos(96, -13, 142), Direction.EAST);
    static final GeologyLane HEIGHT = new GeologyLane(Level.OVERWORLD, DEEP, "dawn_opal", PLAIN,
            new BlockPos(116, -14, 96), Direction.EAST);
    static final GeologyLane TRANSFER = new GeologyLane(Level.OVERWORLD, DEEP, "dawn_opal", GROVE,
            new BlockPos(124, -13, 173), Direction.SOUTH);
    static final GeologyLane SILVER = new GeologyLane(Level.NETHER, "ember_silver_ore", "raw_ember_silver",
            "crimson_forest", new BlockPos(235, 28, -241), Direction.WEST);
    static final GeologyLane TIDE = new GeologyLane(Level.END, "star_tide_ore", "star_tide_crystal",
            "end_midlands", new BlockPos(2259, 28, 109), Direction.EAST);
    static final GeologyLane RESTART = new GeologyLane(Level.END, "star_tide_ore", "star_tide_crystal",
            "end_midlands", new BlockPos(2259, 28, 110), Direction.EAST);

    enum Pick { WRONG, SILK, FORTUNE, IRON, FINAL, DIAMOND }

    static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", name)).orElseThrow();
    }

    boolean old() { return this == CHERRY || this == ROSE; }
    BlockPos feet() { return pos.relative(side, 2); }

    private static boolean rock(BlockState state) {
        return state.isAir() || state.is(BlockTags.STONE_ORE_REPLACEABLES)
                || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES) || state.is(Blocks.NETHERRACK) || state.is(Blocks.END_STONE);
    }

    void travel(ServerPlayer p) {
        var destination = p.server.getLevel(level);
        var ore = destination.getBlockState(pos);
        check(ore.getBlock().asItem() == item(block) && (old() || ore.getValue(VeinOreBlock.NATURAL)),
                "Missing pre-existing ore " + pos);
        var found = destination.getBiome(pos).unwrapKey().orElseThrow().location();
        check(found.equals(ResourceLocation.withDefaultNamespace(biome)), "Biome drift " + pos + " " + found);
        // Clear only the adjacent host rock in the copy. Preserve the ore, its state and its supporting block.
        for (int i = 1; i <= 4; ++i) {
            var base = pos.relative(side, i);
            check(destination.getBlockState(base.below()).isFaceSturdy(destination, base.below(), Direction.UP)
                    && !destination.getBlockState(base.below()).is(Blocks.MAGMA_BLOCK), "Unsafe floor " + base);
            for (int j = 0; j < 2; ++j) {
                var cell = base.above(j);
                var material = destination.getBlockState(cell);
                check(rock(material) && !(destination.getBlockState(cell.above()).getBlock() instanceof FallingBlock),
                        "Unapproved wall " + material);
                for (var offset : Direction.values())
                    check(destination.getFluidState(cell.relative(offset)).isEmpty(), "Wet wall " + cell);
                if (!material.isAir()) check(destination.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState()), "Access");
            }
        }
        check(destination.getBlockState(pos).equals(ore), "Changed sample");
        var base = Vec3.atBottomCenterOf(feet());
        p.teleportTo(destination, base.x, base.y + .125, base.z, Set.of(), side.getOpposite().toYRot(), 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
        System.out.println("GEOLOGY_LANE block=" + block + " dim=" + level.location().getPath() + " pos="
                + pos.toShortString().replace(" ", "") + " biome=" + found + " side=" + side.getName());
    }

    void equip(ServerPlayer p, Pick method) {
        ItemStack tool = switch (method) {
            case WRONG -> new ItemStack(Items.STONE_PICKAXE);
            case DIAMOND -> new ItemStack(Items.DIAMOND_PICKAXE);
            default -> new ItemStack(Items.IRON_PICKAXE);
        };
        var enchants = p.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        if (method == Pick.SILK) tool.enchant(enchants.getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        if (method == Pick.FORTUNE) tool.enchant(enchants.getHolderOrThrow(Enchantments.FORTUNE), 3);
        if (method == Pick.FINAL) tool.setDamageValue(tool.getMaxDamage() - 1);
        var inv = p.getInventory();
        keepTool(p);
        inv.setItem(7, tool);
        p.inventoryMenu.broadcastFullState();
    }

    static void keepTool(ServerPlayer p) {
        var inv = p.getInventory();
        if (inv.getItem(7).isEmpty()) return;
        int next = 9;
        while (next < inv.items.size() && !inv.getItem(next).isEmpty()) next++;
        check(next < inv.items.size(), "Full tool bag");
        inv.setItem(next, inv.removeItemNoUpdate(7));
    }
}
