package test.local.absfield;

import com.abyssredemption.absmod.combat.BladeAttackExecutor;
import com.abyssredemption.absmod.combat.BladePractice;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeAffection;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;

/** Server-side setup and observations. No practice grants or attack methods are called here. */
final class DrillWorld {
    static final BlockPos TARGET = new BlockPos(0, 100, 0);
    static final BlockPos DIRT = TARGET.above();
    private ItemStack original;
    private UUID obstacle;

    static void check(boolean value, String problem) {
        if (!value) throw new AssertionError(problem);
    }

    static ItemStack sword(String name) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(name)).orElseThrow().getDefaultInstance();
    }

    void setup(ServerPlayer p) {
        var level = p.serverLevel();
        for (var pos : BlockPos.betweenClosed(-5, 99, -5, 5, 99, 5))
            level.setBlockAndUpdate(pos, Blocks.CHERRY_PLANKS.defaultBlockState());
        level.setBlockAndUpdate(TARGET, Blocks.TARGET.defaultBlockState());
        p.teleportTo(level, .5, 100.125, 2.5, Set.of(), 180, 0);
        var bag = p.getInventory();
        bag.clearContent();
        original = sword("meow_blade_stage_9");
        var souls = BladeSoulStore.forInitialization(p.server);
        BladeSoulService.initialize(souls, original, p.getUUID());
        BladeSoulService.setTestAffection(souls, original, 17);
        check(WeaponMastery.imprint(original, 1, 1), "mastery");
        bag.setItem(0, original.copy());
        bag.setItem(1, sword("dark_meow_blade"));
        p.inventoryMenu.broadcastFullState();
    }

    static void travel(ServerPlayer p, boolean away) {
        var level = p.server.getLevel(away ? Level.NETHER : Level.OVERWORLD);
        if (away) {
            for (var pos : BlockPos.betweenClosed(-2, 99, -4, 2, 104, 4)) {
                boolean wall = Math.abs(pos.getX()) == 2 || Math.abs(pos.getZ()) == 4
                        || pos.getY() == 99 || pos.getY() == 104;
                level.setBlock(pos, (wall ? Blocks.SMOOTH_QUARTZ : Blocks.AIR).defaultBlockState(), 2);
            }
        }
        check(p.teleportTo(level, .5, 100.125, 2.5, Set.of(), 180, 0), "travel");
    }

    void spawn(ServerPlayer p) {
        check(obstacle == null, "overlapping controls");
        var husk = EntityType.HUSK.create(p.serverLevel());
        husk.moveTo(.5, 100, 1.47, 0, 0);
        husk.setSilent(true);
        husk.setNoAi(true);
        husk.setPersistenceRequired();
        husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(80);
        husk.setHealth(80);
        check(p.serverLevel().addFreshEntity(husk), "no control entity");
        obstacle = husk.getUUID();
    }

    boolean aimed(ServerPlayer p) {
        return BladeAttackExecutor.pick(p) instanceof EntityHitResult hit && hit.getEntity().getUUID().equals(obstacle);
    }

    float health(ServerPlayer p) {
        var mob = (Husk) p.serverLevel().getEntity(obstacle);
        check(mob != null && mob.isAlive(), "lost control entity");
        return mob.getHealth();
    }

    void remove(ServerPlayer p) {
        check(health(p) == 80, "control took damage");
        p.serverLevel().getEntity(obstacle).discard();
        obstacle = null;
    }

    void unchanged(ServerPlayer p, int expected) {
        var stack = p.getMainHandItem();
        check(p.level().dimension() == Level.OVERWORLD && p.getInventory().selected == 0
                && ItemStack.matches(original, stack) && BladePractice.snapshot(p) == null, "sword/session");
        var soul = BladeSoulService.requireRecord(BladeSoulStore.find(p.server).orElseThrow(), stack);
        var day = BladeAffection.dailyStatus(p, soul).orElseThrow();
        check(soul.affection().orElseThrow() == 17 && day.hits() == 0 && day.combat() == 0
                && WeaponMastery.read(stack).points() == 0
                && p.getStats().getValue(Stats.CUSTOM.get(Stats.DAMAGE_DEALT)) == 0, "unwanted combat");
        int mask = 0, bit = 1;
        for (String key : List.of("draw", "chain", "step")) {
            var goal = p.server.getAdvancements().get(Petalweaver.id("progression/practice/" + key));
            if (p.getAdvancements().getOrStartProgress(goal).isDone()) mask |= bit;
            bit *= 2;
        }
        check(mask == expected, "early progress " + mask);
    }
}
