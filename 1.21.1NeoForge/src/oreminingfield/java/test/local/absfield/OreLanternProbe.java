package test.local.absfield;

import com.abyssredemption.absmod.neoforge.CherryLantern;
import com.abyssredemption.absmod.neoforge.client.CherryLanternLighting;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import test.local.absfield.OreMiningField.Spot;

/** Observe the real offhand light. Never write blocks, fake propagation or alter captured images. */
final class OreLanternProbe {
    private enum Phase {
        BASE(false, 2), LIT(true, 2), RETREAT(true, 4), BACK(true, 2),
        CROSS(true, 2), CLEAR(false, 2), OFF(false, 2);

        final boolean lit;
        final int distance;

        Phase(boolean lit, int distance) {
            this.lit = lit;
            this.distance = distance;
        }

        boolean remote() { return this == CROSS || this == CLEAR; }
    }

    private record Light(int center, int face, int rear) {
        String cells() { return center + "\t" + face + "\t" + rear; }
        int highest() { return Math.max(center, Math.max(face, rear)); }
    }

    private record View(Light light, List<BlockState> blocks) {}

    private final StringBuilder rows = new StringBuilder(
            "key\tphase\tdimension\tx\ty\tz\tdistance\theld\tserver_center\tserver_face\tserver_rear"
            + "\tclient_center\tclient_face\tclient_rear\told_detached\n");
    private final List<String> subjects = new ArrayList<>();
    private final String pack = System.getProperty("absfield.pack", "none");
    private Spot home, first;
    private String key, last;
    private Phase phase;
    private int attempts, steady, pairs, crossings;
    private View baseline, remote;
    private LayerLightEventListener earlier;

    private static void check(boolean success, String problem) {
        if (!success) throw new AssertionError(problem);
    }

    /** Allow ambient light, but require headroom to distinguish withdrawal from propagation. */
    static boolean dark(ServerLevel level, BlockPos at, Direction side) {
        for (int n = 1; n <= 4; n++) {
            for (int h = 0; h <= 1; h++) {
                var cell = at.relative(side, n).above(h);
                for (var face : Direction.values()) {
                    var other = cell.relative(face);
                    if (level.getBrightness(LightLayer.BLOCK, other) > 8
                            || level.getBrightness(LightLayer.SKY, other) > 8) return false;
                }
            }
        }
        return true;
    }

    boolean active() { return phase != null; }

    void begin(String label, Spot site) {
        check(!active(), "Nested lantern test");
        key = label;
        home = site;
        if (first == null && site.level().dimension() == Level.OVERWORLD) first = site;
        baseline = null;
        remote = null;
        earlier = null;
        enter(Phase.BASE);
    }

    private void enter(Phase next) {
        phase = next;
        attempts = steady = 0;
        last = "waiting for both sides";
    }

    private static BlockPos feet(Spot site, int distance) {
        return site.at().relative(site.side(), distance);
    }

    private static int blockLight(Level level, BlockPos cell) {
        int value = level.getBrightness(LightLayer.BLOCK, cell);
        check(value == level.getLightEngine().getLayerListener(LightLayer.BLOCK).getLightValue(cell),
                "Block light disagrees with engine at " + cell);
        return value;
    }

    private static View view(Level level, Spot site) {
        var blocks = new ArrayList<BlockState>();
        blocks.add(level.getBlockState(site.at()));
        blocks.add(level.getBlockState(site.at().below()));
        for (int i = 1; i <= 4; i++) {
            var p = feet(site, i);
            for (int h = -1; h <= 2; h++) blocks.add(level.getBlockState(p.above(h)));
        }
        return new View(new Light(blockLight(level, feet(site, 2).above()), blockLight(level, feet(site, 1)),
                blockLight(level, feet(site, 4).above())), List.copyOf(blocks));
    }

    private static boolean holding(ItemStack other, boolean lit) {
        return lit ? other.is(CherryLantern.LANTERN.get()) && other.getCount() == 1 : other.isEmpty();
    }

    private static void switchLamp(ServerPlayer player, boolean lit) {
        check(holding(player.getOffhandItem(), !lit), "Unexpected item in offhand");
        player.setItemInHand(InteractionHand.OFF_HAND, lit ? CherryLantern.LANTERN.toStack() : ItemStack.EMPTY);
        player.inventoryMenu.broadcastFullState();
    }

    private View current(ServerPlayer player, Spot site) {
        if (player.level() != site.level() || !player.onGround()
                || player.distanceToSqr(Vec3.atBottomCenterOf(feet(site, phase.distance))) > 1.0E-5) return null;
        check(holding(player.getOffhandItem(), phase.lit), "Wrong offhand on server");
        var actual = view(player.level(), site);
        var original = phase.remote() ? remote : baseline;
        if (original != null) check(actual.equals(original), "Server light or tunnel changed " + key + " " + phase);
        return actual;
    }

    private boolean crossing() {
        return key.equals("natural-ember_silver_ore") || key.equals("natural-star_tide_ore");
    }

    private void checkRenderer() {
        boolean iris = ModList.get().isLoaded("iris"), sodium = ModList.get().isLoaded("sodium");
        boolean active = false, fallback = false;
        String actual = "none";
        check(iris == !pack.equals("none") && sodium == iris, "Wrong Iris or Sodium profile");
        if (iris) {
            try {
                var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                var engine = Class.forName("net.irisshaders.iris.Iris");
                active = (boolean) api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null));
                fallback = (boolean) engine.getMethod("isFallback").invoke(null);
                actual = (String) engine.getMethod("getCurrentPackName").invoke(null);
            } catch (ReflectiveOperationException error) {
                throw new AssertionError("Cannot read active Iris shader pack", error);
            }
        }
        System.out.println("MINING_RENDER " + key + " " + phase + " pack=" + actual + " active=" + active
                + " fallback=" + fallback + " iris=" + iris + " sodium=" + sodium);
        check(!fallback && pack.equals(actual) && active == (iris && !pack.equals("(off)")),
                "Renderer mismatch or fallback, expected " + pack);
    }

    void tick(Minecraft mc, MinecraftServer server, ServerPlayer player, Consumer<String> capture) {
        if (++attempts > 260) throw new AssertionError("No stable lantern reading " + key + " " + phase + " " + last);
        var site = phase.remote() ? first : home;
        if (attempts < 8 || mc.level.dimension() != site.level().dimension()
                || mc.level.getChunkSource().getChunkNow(site.at().getX() >> 4, site.at().getZ() >> 4) == null
                || !mc.player.onGround() || mc.player.distanceToSqr(Vec3.atBottomCenterOf(feet(site, phase.distance))) > 1.0E-5
                || !holding(mc.player.getOffhandItem(), phase.lit)) {
            steady = 0;
            return;
        }
        var actual = server.submit(() -> current(player, site)).join();
        if (actual == null) {
            steady = 0;
            return;
        }
        var client = view(mc.level, site);
        var engine = mc.level.getLightEngine().getLayerListener(LightLayer.BLOCK);
        var expected = !phase.lit ? actual.light : phase == Phase.RETREAT ? new Light(12, 10, 14) : new Light(14, 12, 12);
        boolean detached = earlier != null && earlier != engine
                && CherryLanternLighting.emission(earlier, feet(home, 2).above().asLong(), 0) == 0;
        last = "server=" + actual.light + " client=" + client.light + " expected=" + expected
                + " sameBlocks=" + actual.blocks.equals(client.blocks) + " detached=" + detached;
        if (!actual.blocks.equals(client.blocks) || !client.light.equals(expected) || earlier != null && !detached) {
            steady = 0;
            return;
        }
        // Allow additional frames for chunk meshes and eye adaptation before paired images.
        boolean exposure = phase == Phase.BASE || phase == Phase.LIT;
        if (++steady < (exposure && !pack.equals("none") ? 48 : 10)) return;
        checkRenderer();
        check(mc.options.gamma().get() == 1.0, "Expected in-game brightness 100 percent");
        check(actual.light.highest() <= 8, "Excessive ambient block light " + last);
        for (int n = 1; n <= 4; n++) {
            int start = 2 + (n - 1) * 4;
            check(actual.blocks.get(start + 1).isAir() && actual.blocks.get(start + 2).isAir(), "Occupied shaft");
        }
        rows.append(key).append('\t').append(phase).append('\t').append(site.level().dimension().location())
                .append('\t').append(site.at().getX()).append('\t').append(site.at().getY()).append('\t')
                .append(site.at().getZ()).append('\t').append(phase.distance).append('\t').append(phase.lit)
                .append('\t').append(actual.light.cells()).append('\t').append(client.light.cells())
                .append('\t').append(detached).append('\n');
        System.out.println("MINING_LIGHT " + key + " " + phase + " " + last);
        switch (phase) {
            case BASE -> {
                baseline = actual;
                capture.accept("unlit-" + key);
                server.executeBlocking(() -> switchLamp(player, true));
                enter(Phase.LIT);
            }
            case LIT -> {
                capture.accept(key);
                server.executeBlocking(() -> OreMiningField.stand(player, home, 4));
                enter(Phase.RETREAT);
            }
            case RETREAT -> {
                server.executeBlocking(() -> OreMiningField.stand(player, home, 2));
                enter(Phase.BACK);
            }
            case BACK -> {
                if (crossing()) {
                    check(first != null && first.level() != home.level(), "No Overworld return site");
                    check(CherryLanternLighting.emission(engine, feet(home, 2).above().asLong(), 0) == 14,
                            "Missing old emitter before transfer");
                    earlier = engine;
                    server.executeBlocking(() -> OreMiningField.stand(player, first, 2));
                    enter(Phase.CROSS);
                } else {
                    server.executeBlocking(() -> switchLamp(player, false));
                    enter(Phase.OFF);
                }
            }
            case CROSS -> {
                remote = actual;
                server.executeBlocking(() -> switchLamp(player, false));
                enter(Phase.CLEAR);
            }
            case CLEAR -> {
                server.executeBlocking(() -> OreMiningField.stand(player, home, 2));
                crossings++;
                enter(Phase.OFF);
            }
            case OFF -> {
                check(actual.equals(baseline) && client.equals(baseline), "Unlit state did not return to baseline");
                earlier = null;
                subjects.add(key);
                pairs++;
                phase = null;
            }
        }
    }

    void finish() throws IOException {
        check(!active() && pairs == 8 && crossings == 2, "Incomplete lantern sequence");
        Files.writeString(Path.of("lantern.tsv"), rows);
        Files.writeString(Path.of("lamp-contrast.tsv"), OreLampContrast.inspect(Path.of("screenshots"), subjects));
        System.out.println("MINING_LANTERN_PASS pairs=8 returns=8 dimensions=2 gamma=1.0");
    }
}
