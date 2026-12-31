package test.local.absfield;

import static test.local.absfield.BatchField.require;
import com.abyssredemption.absmod.garden.GardenTimer;
import com.abyssredemption.absmod.garden.SpringCrystalTray;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** A single chunk with four rows of twelve live crops and an unrelated vanilla timer. */
final class BatchGarden {
    static final BlockPos CONTROL = new BlockPos(14, 100, 14);
    private final BlockPos[] sites = new BlockPos[48];
    private final long[] initial = new long[48], queue = new long[48];
    private ServerPlayer player;
    private ServerLevel level;
    private long begin, leave, unload, firstMissing, lastMissing, home, loaded, ready, trigger;
    private long buttonDue, buttonPlan, firstButtonPlan, released, pre, last;
    private int missed, drops, active, count;
    volatile String image = "";
    volatile Throwable failure;
    volatile boolean finished;
    final StringBuilder stats = new StringBuilder("tick,segment,pre_to_post_ns,post_gap_ns,probe_ns\n");

    BatchGarden() {
        for (int i = 0; i < sites.length; ++i) sites[i] = new BlockPos(2+i%12, 100, 2+i/12*3);
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((ServerTickEvent.Pre e) -> pre = System.nanoTime());
        bus.addListener((ServerTickEvent.Post e) -> { if (player != null && !finished && failure == null) sample(); });
        bus.addListener((ChunkEvent.Unload e) -> {
            if (level != null && e.getLevel() == level && leave > 0 && home == 0 && e.getChunk().getPos().toLong() == 0) {
                unload = level.getGameTime();
                System.out.println("BATCH_UNLOAD tick=" + unload);
            }
        });
        bus.addListener((ChunkEvent.Load e) -> {
            if (level != null && e.getLevel() == level && leave > 0 && e.getChunk().getPos().toLong() == 0) {
                loaded = level.getGameTime();
                System.out.println("BATCH_LOAD tick=" + loaded);
            }
        });
        bus.addListener((EntityJoinLevelEvent e) -> {
            if (level != null && e.getLevel() == level && e.getEntity() instanceof ItemEntity) drops++;
        });
    }

    private void stand() {
        player.connection.teleport(8.5, 100, 14.5, 180, 20);
        player.fallDistance = 0;
    }

    void begin(ServerPlayer p) {
        player = p;
        level = p.serverLevel();
        require(level == p.server.overworld() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Mode");
        begin = level.getGameTime();
        var stone = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("absmod:blossom_spring_stone"));
        var tray = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("absmod:spring_crystal_tray"));
        for (int x = 0; x < 16; ++x) for (int z = 0; z < 16; ++z)
            level.setBlockAndUpdate(new BlockPos(x, 99, z), Blocks.CHERRY_PLANKS.defaultBlockState());
        for (var pos : sites) {
            level.setBlockAndUpdate(pos.north().below(2), stone.defaultBlockState());
            level.setBlockAndUpdate(pos.north().below(), Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(pos, tray.defaultBlockState());
        }
        stand();
        p.getInventory().clearContent();
        p.getInventory().selected = 0;
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.AMETHYST_SHARD, 48));
        p.inventoryMenu.broadcastChanges();
        System.out.println("BATCH_START tick=" + begin + " trays=48 supplies=48");
    }

    private void seed(int row, long now) {
        for (int j = 0; j < 12; ++j) {
            int i = row*12 + j;
            BlockPos at = sites[i];
            if (j % 6 == 0) player.teleportTo(at.getX()+3.0, 100, at.getZ()+1.5);
            var hit = new BlockHitResult(Vec3.atBottomCenterOf(at).add(0, .3125, 0), Direction.UP, at, false);
            var stack = player.getMainHandItem();
            require(stack.is(Items.AMETHYST_SHARD) && stack.getCount() == 48-i
                    && player.getEyePosition().distanceTo(hit.getLocation()) < 4.5, "Out of reach or wrong stack");
            var result = player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, hit);
            require(result.consumesAction() && stack.getCount() == 47-i
                    && level.getBlockState(at).getValue(SpringCrystalTray.AGE) == 1
                    && level.getBlockEntity(at) instanceof GardenTimer timer
                    && timer.remaining(level) == 900, "Failed to plant " + i);
            initial[i] = now + 900;
        }
        stand();
        System.out.println("BATCH_SEED row=" + row + " tick=" + now + " due=" + (now+900)
                + " count=12 left=" + player.getMainHandItem().getCount());
    }

    private void control(long now) {
        for (int i = 0; i < 48; i += 4) level.setBlockAndUpdate(sites[i].above(), Blocks.CALCITE.defaultBlockState());
        level.setBlockAndUpdate(CONTROL, Blocks.STONE_BUTTON.defaultBlockState()
                .setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR)
                .setValue(BlockStateProperties.POWERED, true));
        require(!level.getBlockTicks().hasScheduledTick(CONTROL, Blocks.STONE_BUTTON), "Unexpected earlier button tick");
        buttonDue = now + 520;
        level.scheduleTick(CONTROL, Blocks.STONE_BUTTON, 520);
        System.out.println("BATCH_BUTTON tick=" + now + " due=" + buttonDue + " delay=520");
    }

    private void plans(LevelChunk chunk) {
        Arrays.fill(queue, 0);
        buttonPlan = 0;
        count = 0;
        if (!(chunk.getBlockTicks() instanceof LevelChunkTicks<Block> ticks)) throw new AssertionError("Tick queue");
        ticks.getAll().forEach(t -> {
            if (t.type() == Blocks.STONE_BUTTON && t.pos().equals(CONTROL)) {
                require(buttonPlan == 0, "Duplicate button");
                buttonPlan = t.triggerTick();
            }
            if (!(t.type() instanceof SpringCrystalTray)) return;
            int index = (t.pos().getZ()-2)/3*12 + t.pos().getX()-2;
            require(t.pos().equals(sites[index]) && queue[index] == 0, "Duplicate or unrelated tray");
            queue[index] = t.triggerTick();
            count++;
        });
    }

    private void sample() {
        long post = System.nanoTime();
        long now = level.getGameTime();
        try {
            int segment = run(now);
            long end = System.nanoTime();
            stats.append(now).append(',').append(segment).append(',').append(post-pre).append(',')
                    .append(last == 0 ? 0 : post-last).append(',').append(end-post).append('\n');
            last = post;
            if (segment == 6) finished = true;
        } catch (Throwable e) {
            failure = e;
        }
    }

    private int run(long now) {
        require(drops == 0 && player.isAlive() && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                "Unexpected items, death or mode");
        var source = level.getChunkSource();
        long elapsed = now - begin;
        if (leave == 0) {
            if (elapsed >= 30 && elapsed <= 75 && elapsed % 15 == 0) seed((int) (elapsed-30)/15, now);
            if (elapsed == 85) control(now);
            if (elapsed == 110) image = "01-crops";
            if (elapsed == 150) {
                plans(source.getChunkNow(0, 0));
                require(count == 48 && Arrays.equals(initial, queue) && buttonPlan == buttonDue
                        && player.getInventory().isEmpty(), "Wrong pre-trip schedules or supplies");
                leave = now;
                player.teleportTo(648.5, -59, 8.5);
                player.fallDistance = 0;
                System.out.println("BATCH_LEAVE tick=" + now + " scheduled=" + count);
            }
            return 0;
        }
        if (home == 0) {
            require(loaded == 0 && now < initial[47]+970, "Premature reload or timeout");
            if (unload > 0 && source.getChunkNow(0, 0) == null && !source.isPositionTicking(0L)) {
                if (firstMissing == 0) firstMissing = now;
                lastMissing = now;
                missed++;
                if (now == buttonDue || now == initial[0] || now == initial[12] || now == initial[24]
                        || now == initial[36] || now == initial[47]+900)
                    System.out.println("BATCH_ABSENT tick=" + now + " resident=false");
            }
            if (now == initial[47]+920) {
                require(firstMissing > 0 && firstMissing < buttonDue && lastMissing == now
                        && missed == lastMissing-firstMissing+1 && player.getBlockX() == 648 && player.onGround(),
                        "Interrupted absence");
                home = now;
                System.out.println("BATCH_RETURN tick=" + home + " first=" + firstMissing + " last=" + lastMissing
                        + " samples=" + missed);
                stand();
            }
            return 1;
        }
        if (ready == 0 && (loaded == 0 || !source.isPositionTicking(0L))) {
            require(now < home + 240, "Could not resume");
            return 2;
        }
        require(source.isPositionTicking(0L), "Interrupted active chunk");
        LevelChunk chunk = source.getChunkNow(0, 0);
        require(chunk != null, "Unavailable active chunk");
        plans(chunk);
        boolean powered = chunk.getBlockState(CONTROL).getValue(BlockStateProperties.POWERED);
        if (ready == 0) {
            ready = now;
            firstButtonPlan = buttonPlan;
            int firstAge = chunk.getBlockState(sites[1]).getValue(SpringCrystalTray.AGE);
            trigger = firstAge == 2 ? now : now + 1;
            // savedDelay is the time left at the event. The independent observer reads LastUpdate from disk.
            System.out.println("BATCH_ACTIVE tick=" + now + " planned=" + count + " earliest=" + Arrays.stream(queue).min().orElseThrow()
                    + " latest=" + Arrays.stream(queue).max().orElseThrow() + " button=" + buttonPlan
                    + " savedDelay=" + (buttonDue-unload) + " firstAge=" + firstAge);
            require(firstButtonPlan > ready && firstButtonPlan < trigger+900, "Missing unrelated plan");
        }
        require(powered == (now < firstButtonPlan) && buttonPlan == (powered ? firstButtonPlan : 0),
                "Vanilla button changed at wrong time");
        if (now == firstButtonPlan) {
            released = now;
            System.out.println("BATCH_RELEASE tick=" + now + " powered=" + powered + " pending=" + buttonPlan);
        }
        long delta = now-trigger;
        if (delta == 40) {
            for (int i = 0; i < 48; i += 4) level.removeBlock(sites[i].above(), false);
            System.out.println("BATCH_AIR tick=" + now + " count=12");
        }
        int seeds = 0, buds = 0, ripe = 0;
        for (int i = 0; i < 48; ++i) {
            BlockPos at = sites[i];
            boolean covered = i % 4 == 0;
            int expected = delta < 0 ? 1 : (covered ? 1 : 2) + (delta >= 900 ? 1 : 0);
            int age = chunk.getBlockState(at).getValue(SpringCrystalTray.AGE);
            if (age == 1) seeds++;
            if (age == 2) buds++;
            if (age == 3) ripe++;
            long due = delta < 0 ? trigger : delta < 900 ? trigger+900 : covered ? trigger+1800 : 0;
            require(age == expected && queue[i] == due && (chunk.getBlockState(at.above()).isAir() == (!covered || delta >= 40))
                    && chunk.getBlockEntities().get(at) instanceof GardenTimer timer
                    && timer.remaining(level) == (delta < 0 || due == 0 ? 0 : due-now),
                    "Invalid crop " + i + " tick " + now + " age " + age + " plan " + queue[i]);
        }
        active++;
        if (delta <= 0 || delta == 40 || delta == 899 || delta == 900 || delta == 970)
            System.out.println("BATCH_STEP tick=" + now + " delta=" + delta + " seeds=" + seeds + " buds=" + buds
                    + " ripe=" + ripe + " plans=" + count + " button=" + buttonPlan + " drops=" + drops);
        if (delta == 20) image = "02-resumed";
        if (delta == 930) image = "03-mature";
        if (delta == 970) {
            require(released == firstButtonPlan && player.getInventory().isEmpty() && active == now-ready+1,
                    "Unexpected inventory or observation gap");
            System.out.println("BATCH_FINAL tick=" + now + " samples=" + active + " inspections=" + active*48
                    + " drops=" + drops + " plans=" + count);
            return 6;
        }
        return delta <= 0 ? 3 : delta < 900 ? 4 : 5;
    }
}
