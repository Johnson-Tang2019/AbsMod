package test.local.absfield;

import static test.local.absfield.CharmLode.*;
import static test.local.absfield.OreCharmField.check;

import com.abyssredemption.absmod.enchantment.OreCharms;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Observe the same native drop across the drop event, entity join, and its first pre-physics tick. */
final class CharmHarvest {
    private static final UUID OTHER = UUID.fromString("efa78e90-35f6-4a78-a000-f27b358ffe5b");
    private ServerPlayer owner;
    private CharmLode trial;
    private ItemEntity entity;
    private Vec3 origin, motion;
    private int broken, events, joined, amount, before, wear, begin;
    private String error;
    private boolean observed, impulse;
    private volatile int notices, distance;

    CharmHarvest() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::destroy);
        bus.addListener(this::drops);
        bus.addListener(this::join);
        bus.addListener(this::beforeTracking);
        bus.addListener(this::beforeTick);
        bus.addListener(this::notice);
    }

    void begin(ServerPlayer p, CharmLode lane) {
        check(trial == null && p.blockPosition().equals(lane.feet()) && p.onGround() && p.gameMode.isSurvival()
                && p.canInteractWithBlock(lane.source, 0), "Bad trial start " + lane);
        lane.checkOre(p.level());
        var world = p.serverLevel();
        if (lane == CARPET) {
            check(world.getBlockState(lane.feet()).is(Blocks.PINK_CARPET)
                    && Math.abs(p.getY() - lane.feet().getY() - .0625) < .001, "Not standing on carpet");
            System.out.println("ORE_CHARMS_GUARD CARPET supported=true air=false");
        }
        var pick = p.getMainHandItem();
        check(p.hasCorrectToolForDrops(world.getBlockState(lane.source), world, lane.source) == !lane.weak(),
                "Invalid pick category");
        int trace = OreCharms.traceLevel(p, pick), gather = OreCharms.gatherLevel(p);
        check(trace == (lane == LAST ? 0 : lane.rose() ? 2 : 1) && gather == (lane.patternedArmor() ? 2 : 1),
                "Wrong enchantment level " + trace + "/" + gather);
        if (lane.otherRealm()) {
            var registry = p.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
            int silk = pick.getEnchantmentLevel(registry.getHolderOrThrow(Enchantments.SILK_TOUCH));
            int fortune = pick.getEnchantmentLevel(registry.getHolderOrThrow(Enchantments.FORTUNE));
            var tool = lane == SILVER_WEAK ? Items.STONE_PICKAXE
                    : lane == TIDE_WEAK || lane == SILVER_RAW ? Items.IRON_PICKAXE : Items.DIAMOND_PICKAXE;
            var biome = world.getBiome(lane.source).unwrapKey().orElseThrow().location();
            check(pick.is(tool) && silk == (lane.silk() ? 1 : 0) && fortune == (tool == Items.IRON_PICKAXE ? 3 : 0)
                    && p.getInventory().countItem(lane.drop()) == 0, "Wrong realm tool or old sample " + lane);
            boolean crossing = (lane.source.getX() >> 4) != (lane.second().getX() >> 4);
            check(crossing == (lane == TIDE_CRYSTAL), "Wrong cross-chunk sample");
            System.out.println("ORE_CHARMS_REALM " + lane + " world=" + world.dimension().location() + " biome=" + biome
                    + " tool=" + BuiltInRegistries.ITEM.getKey(tool) + " silk=" + silk + " fortune=" + fortune
                    + " cross=" + crossing + " drops=" + BuiltInRegistries.ITEM.getKey(lane.drop()));
        }
        owner = p;
        trial = lane;
        broken = events = joined = notices = amount = distance = 0;
        observed = impulse = false;
        entity = null;
        before = p.getInventory().countItem(lane.drop());
        wear = pick.getDamageValue();
        begin = p.server.getTickCount();
        var eye = p.getEyePosition().distanceTo(Vec3.atCenterOf(lane.source));
        check(eye > (lane.steps == 4 ? 4 : 2) && eye < (lane.steps == 4 ? 4.5 : 3), "Eye distance " + eye);
        System.out.println("ORE_CHARMS_LANE " + lane + " from=" + lane.source.toShortString().replace(" ", "")
                + " to=" + lane.second().toShortString().replace(" ", "") + " eye=" + eye
                + " tier=" + trace + "/" + gather + " at=" + begin);
    }

    private void destroy(BlockEvent.BreakEvent event) {
        if (owner != null && event.getPlayer() == owner) {
            if (trial == null || !event.getPos().equals(trial.source)) error = "Wrong block " + event.getPos();
            ++broken;
        }
    }

    private void drops(BlockDropsEvent event) {
        if (trial == null || event.getBreaker() != owner || !event.getPos().equals(trial.source)) return;
        if (++events != 1 || event.getDrops().size() != 1) {
            error = "Unexpected drop batch " + trial + " " + event.getDrops().size();
            return;
        }
        entity = event.getDrops().getFirst();
        origin = entity.position();
        motion = entity.getDeltaMovement();
        amount = entity.getItem().getCount();
        if (!entity.getItem().is(trial.drop()) || !entity.blockPosition().equals(trial.source)
                || !entity.hasPickUpDelay() || entity.isAddedToLevel()) error = "Initial drop " + trial;
        // Act as a second mod between the early capture and native join, never grant or suppress a charm.
        if (trial == CANCEL) event.setCanceled(true);
        if (trial == CUSTOM) entity.getItem().set(DataComponents.CUSTOM_NAME, Component.literal("QA reserved"));
        if (trial == CLAIM) entity.setTarget(OTHER);
        if (trial == STACK) {
            var original = entity.getItem();
            entity.setItem(original.copy());
            check(entity.getItem() != original && ItemStack.matches(entity.getItem(), original),
                    "Replacement failed to preserve contents");
            System.out.println("ORE_CHARMS_GUARD STACK original=false equal=true");
        }
        if (trial == MOVED) {
            entity.setPos(origin.x + .03125, origin.y, origin.z);
            check(!origin.equals(entity.position()) && entity.blockPosition().equals(trial.source), "Invalid nudge");
            origin = entity.position();
            System.out.println("ORE_CHARMS_GUARD MOVED sameCell=true offset=0.03125");
        }
    }

    private void join(EntityJoinLevelEvent event) {
        if (trial == null || event.getLevel() != owner.serverLevel() || !(event.getEntity() instanceof ItemEntity drop)
                || !drop.getItem().is(trial.drop())) return;
        ++joined;
        if (drop != entity || !drop.position().equals(origin) || !drop.hasPickUpDelay()) error = "Replaced before join";
    }

    private void beforeTracking(LevelTickEvent.Pre event) {
        // ServerEntity.sendChanges consumes the impulse flag before the first entity physics tick.
        if (event.getLevel().isClientSide || trial == null || !trial.moved || observed || entity == null
                || event.getLevel() != owner.serverLevel() || !entity.isAddedToLevel()) return;
        impulse = entity.hasImpulse && entity.position().equals(owner.position().add(0, .08, 0))
                && entity.getDeltaMovement().lengthSqr() == 0;
    }

    private void beforeTick(EntityTickEvent.Pre event) {
        if (trial == null || observed || event.getEntity() != entity || entity == null) return;
        observed = true;
        var at = entity.position();
        var feet = owner.position().add(0, .08, 0);
        var velocity = entity.getDeltaMovement();
        if (!entity.hasPickUpDelay() || entity.getAge() != 0 || entity.getItem().getCount() != amount
                || owner.serverLevel().getEntity(entity.getId()) != entity || !entity.isAddedToLevel())
            error = "Identity or pickup delay changed " + trial;
        impulse |= entity.hasImpulse;
        if (trial.moved ? !at.equals(feet) || velocity.lengthSqr() != 0 || !impulse
                : !at.equals(origin) || !velocity.equals(motion)) error = "Invalid movement " + trial + " " + at;
        if (trial == CLAIM && !OTHER.equals(entity.getTarget()) || trial == CUSTOM
                && !entity.getItem().has(DataComponents.CUSTOM_NAME)) error = "Interfering mod data lost";
        System.out.println("ORE_CHARMS_ENTITY " + trial + " id=" + entity.getUUID() + " amount=" + amount
                + " moved=" + at.equals(feet) + " delay=" + entity.hasPickUpDelay() + " age=" + entity.getAge()
                + " motion=" + velocity.lengthSqr() + " impulse=" + impulse);
    }

    private void notice(ClientChatReceivedEvent.System event) {
        if (!(event.getMessage().getContents() instanceof TranslatableContents key)
                || !(key.getKey().equals("ore_charms.absmod.trace")
                || key.getKey().equals("ore_charms.absmod.trace_one"))) return;
        ++notices;
        var args = key.getArgs();
        if (OreCharmField.REALMS && args.length == 2 && args[0] instanceof Component mineral
                && mineral.getContents() instanceof TranslatableContents translated)
            System.out.println("ORE_CHARMS_TARGET " + translated.getKey());
        distance = args.length == 2 ? Integer.parseInt(args[1].toString()) : -1;
        System.out.println("ORE_CHARMS_MESSAGE distance=" + distance + " text=" + event.getMessage().getString());
    }

    void finish(ServerPlayer p) {
        var lane = trial;
        int elapsed = p.server.getTickCount() - begin;
        int delta = p.getInventory().countItem(lane.drop()) - before;
        boolean spawned = !lane.weak() && lane != CANCEL;
        boolean worn = lane == LAST ? p.getMainHandItem().isEmpty() || p.getMainHandItem().is(lane.drop())
                : p.getMainHandItem().getDamageValue() == wear + 1;
        check(error == null && owner == p && broken == 1 && elapsed > 10 && worn && p.level().isEmptyBlock(lane.source),
                "Harvest changed " + lane + " " + error + " count=" + broken);
        check(events == (lane.weak() ? 0 : 1) && joined == (spawned ? 1 : 0) && observed == spawned,
                "Entity lifecycle " + lane + " events=" + events + " joined=" + joined + " observed=" + observed);
        check(distance == lane.message && notices == (distance > 0 ? 1 : 0), "Bad hint " + lane
                + " distance=" + distance + " received=" + notices);
        if (!lane.weak()) check(amount > 0 && amount <= (lane.tool() == 9 ? 4 : 1), "Excessive harvest");
        if (lane.otherRealm()) {
            var neighbor = p.level().getBlockState(lane.second());
            check(neighbor.getBlock().asItem() == lane.block()
                    && neighbor.getValue(com.abyssredemption.absmod.survey.VeinOreBlock.NATURAL),
                    "Neighbor changed during mining " + lane);
        }
        if (lane == ROSE) {
            check(p.getInventory().getFreeSlot() == -1 && delta == 0 && entity.isAlive() && !entity.hasPickUpDelay()
                    && entity.distanceToSqr(p) < 1 && entity.getItem().getCount() == amount, "Full inventory bypass");
        } else if (lane.moved) check(delta == amount && entity.isRemoved(), "Not collected normally " + lane);
        if (!spawned || lane == CLAIM) check(delta == 0, "Unexpected item " + lane);
        if (spawned && !lane.moved) {
            int floor = entity.isRemoved() ? 0 : entity.getItem().getCount();
            check(delta >= 0 && delta + floor == amount, "Duplicate or lost item " + lane);
        }
        System.out.println("ORE_CHARMS_RESULT " + lane + " events=" + events + " spawned=" + joined
                + " hint=" + distance + " amount=" + amount + " received=" + delta + " elapsed=" + elapsed);
        trial = null;
        entity = null;
    }
}
