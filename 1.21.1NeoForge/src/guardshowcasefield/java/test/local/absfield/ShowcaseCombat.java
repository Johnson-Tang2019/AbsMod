package test.local.absfield;

import static test.local.absfield.GuardShowcaseField.check;

import com.abyssredemption.absmod.growth.ListeningGuard;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** A lit practice deck and two one-health AI husks. No free advancement, guard, step or killing callbacks. */
final class ShowcaseCombat {
    static final BlockPos HOME = new BlockPos(1000, 174, 1000), NODE = HOME.south(2);
    private ServerPlayer owner;
    private UUID blade;
    private Husk target;
    private int mined, kills, uses, hitCount;
    private volatile int targetId;
    private float raw;
    private boolean staged, struck;
    private volatile Throwable failure;

    ShowcaseCombat() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::damage);
        NeoForge.EVENT_BUS.addListener(this::death);
        NeoForge.EVENT_BUS.addListener(this::used);
    }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("absmod", path); }

    private static ItemStack item(String name) {
        return BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow().getDefaultInstance();
    }

    void setup(ServerPlayer p) {
        owner = p;
        var level = p.serverLevel();
        check(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && level == p.server.overworld()
                && p.getArmorValue() == 0 && p.getOffhandItem().isEmpty(), "Nonstandard first join");
        level.setDayTime(7850);
        for (var cell : BlockPos.betweenClosed(HOME.offset(-9, -1, -4), HOME.offset(9, -1, 19))) {
            var pos = cell.immutable();
            int x = Math.abs(pos.getX() - HOME.getX());
            int z = pos.getZ() - HOME.getZ();
            var deck = x == 3 || z % 5 == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.CHERRY_PLANKS;
            check(level.isEmptyBlock(pos) && level.setBlockAndUpdate(pos, deck.defaultBlockState()), "Occupied deck");
            if (x == 9 || z == 19) {
                boolean pier = x == 9 ? z % 5 == 0 : x % 5 == 0;
                level.setBlockAndUpdate(pos.above(), (pier ? Blocks.CHERRY_LOG : Blocks.CHERRY_FENCE).defaultBlockState());
                if (pier) level.setBlockAndUpdate(pos.above(2), Blocks.LANTERN.defaultBlockState());
            }
        }
        var feet = Vec3.atBottomCenterOf(HOME);
        p.teleportTo(level, feet.x, feet.y + .125, feet.z, Set.of(), 0, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
        p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        var inv = p.getInventory();
        for (int n = 0; n < 9; n++) if (!inv.getItem(n).isEmpty()) {
            check(inv.getItem(18 + n).isEmpty(), "Occupied start slot");
            inv.setItem(18 + n, inv.removeItemNoUpdate(n));
        }
        var sword = item("meow_blade");
        check(WeaponMastery.imprint(sword, 1, 1), "Missing temper");
        blade = sword.get(WeaponMastery.COMPONENT).id();
        inv.setItem(0, sword);
        inv.setItem(5, item("ember_honing_file"));
        inv.setItem(6, Items.DIAMOND_PICKAXE.getDefaultInstance());
        inv.setItem(7, item("field_guide"));
        p.setItemSlot(EquipmentSlot.OFFHAND, item("vein_lens"));
        p.inventoryMenu.broadcastFullState();
        System.out.println("SHOWCASE_OWNER " + p.getUUID() + " blade=" + blade);
    }

    void beginSample(ServerPlayer p) {
        var level = p.serverLevel();
        var state = BuiltInRegistries.BLOCK.get(id("dawn_opal_ore")).defaultBlockState().setValue(VeinOreBlock.NATURAL, true);
        check(level.isEmptyBlock(NODE) && p.canInteractWithBlock(NODE, 0) && p.getMainHandItem().is(Items.DIAMOND_PICKAXE)
                && level.setBlockAndUpdate(NODE, state) && p.hasCorrectToolForDrops(state, level, NODE), "Invalid ore setup");
        mined = p.server.getTickCount() + (int) Math.ceil(1 / state.getDestroyProgress(p, level, NODE)) + 1;
        p.gameMode.handleBlockBreakAction(NODE, Action.START_DESTROY_BLOCK, Direction.NORTH, level.getMaxBuildHeight(), 0);
    }

    boolean endSample(ServerPlayer p) {
        if (p.server.getTickCount() < mined) return false;
        var level = p.serverLevel();
        if (!level.isEmptyBlock(NODE))
            p.gameMode.handleBlockBreakAction(NODE, Action.STOP_DESTROY_BLOCK, Direction.NORTH, level.getMaxBuildHeight(), 0);
        check(level.isEmptyBlock(NODE), "Break did not finish");
        System.out.println("SHOWCASE_SAMPLE assisted_ore=true tool=diamond_pickaxe");
        return true;
    }

    int id() { return targetId; }

    void opponent(ServerPlayer p) {
        check(p == owner && p.onGround() && p.invulnerableTime == 0 && Math.abs(p.getYRot()) < .05F
                && (target == null || target.isDeadOrDying()), "Bad opponent timing");
        target = EntityType.HUSK.create(p.serverLevel());
        target.moveTo(p.getX(), p.getY(), p.getZ() + 2.36, 180, 0);
        target.setPersistenceRequired();
        target.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(1);
        check(!target.isNoAi() && p.serverLevel().noCollision(target) && p.serverLevel().addFreshEntity(target),
                "Invalid husk");
        target.setTarget(p);
        targetId = target.getId();
        staged = kills == 1;
    }

    private void used(PlayerInteractEvent.RightClickItem event) {
        if (staged && event.getEntity() == owner && event.getHand() == InteractionHand.MAIN_HAND) ++uses;
    }

    private void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() != owner || !staged || struck || failure != null) return;
        try {
            var state = ListeningGuard.snapshot(owner);
            if (state.stanceTicks() != 1) return;
            int stepAge = 120 - MineralSteps.snapshot(owner).cooldownTicks();
            check(uses == 1 && stepAge >= 6 && stepAge < 60 && target.isAlive(), "Not a live step link");
            struck = true;
            var start = target.position();
            float before = owner.getHealth();
            target.moveTo(owner.getX(), owner.getY(), owner.getZ() + 1, 180, 0);
            check(target.isWithinMeleeAttackRange(owner) && target.doHurtTarget(owner), "Melee failed");
            target.moveTo(start.x, start.y, start.z, 180, 0);
            float lost = before - owner.getHealth();
            check(hitCount == 1 && raw > 0 && Math.abs(lost - raw * .55F) < .0001F, "Guard did not mitigate");
            System.out.printf(Locale.ROOT, "SHOWCASE_DEFLECT stepAge=%d raw=%.5f lost=%.5f%n", stepAge, raw, lost);
        } catch (Throwable e) { failure = e; }
    }

    private void damage(LivingDamageEvent.Pre event) {
        if (event.getEntity() != owner) return;
        if (!struck || event.getSource().getDirectEntity() != target || ++hitCount != 1)
            failure = new AssertionError("Unexpected damage source");
        raw = event.getNewDamage();
    }

    private void death(LivingDeathEvent event) {
        if (event.getEntity() != target) return;
        if (event.getSource().getDirectEntity() != owner || target.isNoAi())
            failure = new AssertionError("Unexpected target credit");
        ++kills;
    }

    void verifyKill(ServerPlayer p, int expected) {
        healthy();
        var record = p.getMainHandItem().get(WeaponMastery.COMPONENT);
        check(record != null && record.id().equals(blade) && record.progress().kills() == expected
                && record.progress().points() == expected && kills == expected && target.isDeadOrDying()
                && target.getPersistentData().getBoolean("absmod:mastery_counted"), "Wrong blade or credit");
        if (expected == 2) {
            check(uses == 1 && hitCount == 1 && ListeningGuard.snapshot(p).answerTicks() == 0
                    && MineralSteps.snapshot(p).durationTicks() == 0, "Counter timing mismatch");
        }
        System.out.println("SHOWCASE_KILL " + kills + " blade=" + blade + " incoming=" + hitCount);
    }

    void healthy() {
        if (failure != null) throw new AssertionError("Combat observation failed", failure);
    }
}
