package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianDamage;
import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.boss.GuardianRoleReviews;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.combat.BladeAttackScope;
import com.abyssredemption.absmod.combat.BossPressure;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.tacz.guns.api.event.common.GunFinishReloadEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.DefaultGunAttachments;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Creates matched starting conditions between fights. Server callbacks only observe the live encounter. */
final class EchoTrial {
    enum Role { BLADE, BOW, STAFF, GUN }
    static final boolean RIFLES = Boolean.getBoolean("absmod.echoRifles");
    static final boolean REPLAY = !EchoReplay.SOURCE.isEmpty();
    static final int STARTING_CRYSTALS = REPLAY ? 6 : 9;
    static final int EXPECTED_WINS = REPLAY ? 2 : 1;
    static final int ROUNDS = 3;
    private static final GuardianKind[] GUARDIANS = {
            GuardianKind.CINDER_LION, GuardianKind.MAGMA_SCORPION, GuardianKind.EMBER_PHOENIX
    };
    private static final Role[] MIXED = {Role.BLADE, Role.STAFF, Role.BOW};
    static final BlockPos ALTAR = new BlockPos(0, 159, 0);
    static final Vec3 CENTER = Vec3.atBottomCenterOf(ALTAR.above());
    private static final Vec3 START = CENTER.add(0, 0, 2.8);
    private final Set<UUID> shots = new HashSet<>();
    private ServerPlayer player;
    private GuardianEncounter boss;
    private UUID original;
    private String key;
    private int round, gestures, hits, losses, elapsed, ascended, initialStock, inReach;
    private long start, nanos;
    private float health, received, finalHealth;
    private Vec3 previous;
    private double walk, longest;
    GuardianKind kind;
    Role role;
    volatile boolean won;
    volatile int entityId = -1;

    static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(id)).orElseThrow();
    }

    private int capacity() { return 22 + 2 * kind.tier(); }

    private ItemStack weapon() {
        if (role != Role.GUN) return new ItemStack(item(key));
        var id = Petalweaver.id(key);
        return GunItemBuilder.create().setId(id).setCount(1).setAmmoCount(capacity())
                .setFireMode(FireMode.AUTO).putAllVirtualAttachment(DefaultGunAttachments.defaults(id))
                .build(player.registryAccess());
    }

    private int magazine() {
        var stack = player.getInventory().getItem(round);
        var gun = IGun.getIGunOrNull(stack);
        check(gun != null && Petalweaver.id(key).equals(gun.getGunId(stack))
                && gun.getFireMode(stack) == FireMode.AUTO, "Wrong rifle");
        return gun.getCurrentAmmoCount(stack);
    }

    private int stock() {
        return switch (role) {
            case BOW -> player.getInventory().countItem(Items.ARROW);
            case GUN -> player.getInventory().items.stream()
                    .filter(s -> s.getItem() instanceof IAmmo).mapToInt(ItemStack::getCount).sum();
            default -> 0;
        };
    }

    void prepare(ServerPlayer p, int index) {
        check(boss == null || won && boss.isRemoved(), "Encounter still running");
        round = index;
        player = p;
        boss = null;
        entityId = -1;
        won = false;
        shots.clear();
        hits = losses = ascended = inReach = 0;
        walk = longest = received = 0;
        kind = GUARDIANS[round - 1];
        role = RIFLES ? Role.GUN : MIXED[round - 1];
        key = (role == Role.BLADE ? "meow_blade" : "blossom_" + role.name().toLowerCase(java.util.Locale.ROOT))
                + "_stage_" + kind.tier();
        var level = p.server.getLevel(Level.NETHER);
        var pack = p.getInventory();
        check(level != null && p.isAlive() && level.getDifficulty() == Difficulty.NORMAL, "Missing Nether");
        EchoSeals.checkpoint(p, round - 1, "before");
        if (round == 1 && REPLAY) EchoReplay.prepare(p);
        if (round == 1 && !REPLAY) {
            pack.clearContent();
            for (int x = -34; x <= 34; x++) for (int z = -34; z <= 34; z++) {
                var floor = x % 5 == 0 && z % 5 == 0 ? Blocks.SEA_LANTERN : Blocks.POLISHED_BLACKSTONE_BRICKS;
                level.setBlock(ALTAR.offset(x, 0, z), floor.defaultBlockState(), 2);
            }
            p.server.overworld().setDayTime(6000);
            pack.setItem(0, new ItemStack(item("cherry_crystal"), 9));
            pack.setItem(9, new ItemStack(Items.ARROW, 64));
            for (int slot = 10; slot < 18; slot++)
                pack.setItem(slot, AmmoItemBuilder.create().setId(Petalweaver.AMMO).setCount(64).build());
        }
        // A spent arrow can otherwise be picked up in the next trial.
        for (var arrow : level.getEntitiesOfClass(AbstractArrow.class, new AABB(ALTAR).inflate(70)))
            if (arrow.getOwner() == player) arrow.discard();
        level.setBlockAndUpdate(ALTAR, kind.altar().defaultBlockState());
        p.removeAllEffects();
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5);
        p.getFoodData().setExhaustion(0);
        if (!REPLAY) {
            p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
            p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
            p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
            p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
        }
        var stack = weapon();
        if (role == Role.BLADE)
            BladeSoulService.initialize(BladeSoulStore.forInitialization(p.server), stack, p.getUUID());
        check(WeaponMastery.imprint(stack, 0, 0), "Unsupported weapon");
        original = stack.get(WeaponMastery.COMPONENT).id();
        if (!pack.getItem(round).isEmpty()) {
            int destination = (REPLAY ? 30 : 18) + round;
            check(round > 1 && pack.getItem(round).is(item(GUARDIANS[round - 2].trophy()))
                    && pack.getItem(destination).isEmpty(), "Occupied trophy slot");
            pack.setItem(destination, pack.removeItemNoUpdate(round));
        }
        check(p.getOffhandItem().isEmpty(), "Occupied offhand");
        pack.setItem(round, stack);
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(kind.offering()));
        initialStock = stock();
        check(role != Role.GUN || magazine() == capacity(), "Partial magazine");
        p.teleportTo(level, START.x, START.y + .125, START.z, Set.of(), 180, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.inventoryMenu.broadcastFullState();
        System.out.println("ECHO_PREPARE round=" + round + " kind=" + kind.id() + " role=" + role
                + " weapon=" + original + " key=" + key + " stock=" + initialStock + " tier=" + kind.tier()
                + " catalyst=" + BuiltInRegistries.BLOCK.getKey(kind.altar())
                + " offering=" + BuiltInRegistries.ITEM.getKey(kind.offering()));
    }

    void listen(IEventBus bus) {
        bus.addListener(EventPriority.HIGHEST, true, PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getEntity() == player && event.getHand() == InteractionHand.MAIN_HAND
                    && event.getPos().equals(ALTAR) && event.getFace() == Direction.UP && player.isShiftKeyDown())
                System.out.println("ECHO_RITUAL round=" + round + " count=" + ++gestures
                        + " tick=" + player.level().getGameTime() + " dimension=" + player.level().dimension().location()
                        + " crystals=" + player.getMainHandItem().getCount() + " offerings=" + player.getOffhandItem().getCount());
        });
        bus.addListener(this::spawn);
        bus.addListener(this::track);
        bus.addListener(this::damage);
        bus.addListener(this::death);
        bus.addListener(EventPriority.LOWEST, GunReloadEvent.class, event -> {
            if (event.getEntity() == player && !event.isCanceled()) reload("start");
        });
        bus.addListener((GunFinishReloadEvent event) -> {
            if (event.getEntity() == player) reload("finish");
        });
    }

    private void reload(String stage) {
        System.out.println("ECHO_RELOAD round=" + round + " tick=" + player.level().getGameTime() + " stage=" + stage
                + " magazine=" + magazine() + " stock=" + stock() + " stance=" + boss.stance());
    }

    private void spawn(EntityJoinLevelEvent event) {
        if (player == null || event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof GuardianEncounter guardian) {
            check(boss == null && guardian.kind() == kind && guardian.getHealth() == kind.health()
                    && guardian.getMaxHealth() == kind.health() && !guardian.isNoAi() && !guardian.awakened()
                    && guardian.position().distanceToSqr(CENTER) < .001 && player.position().distanceToSqr(START) < .001
                    && player.level().dimension() == Level.NETHER && player.level().getDifficulty() == Difficulty.NORMAL
                    && !player.isChangingDimension() && player.getHealth() == 20
                    && player.getActiveEffects().isEmpty() && player.getArmorValue() == 20, "Unmatched start");
            previous = player.position();
            boss = guardian;
            health = guardian.getHealth();
            start = System.nanoTime();
            entityId = guardian.getId();
            System.out.println("ECHO_START round=" + round + " target=" + boss.getUUID() + " hp=" + health
                    + " tick=" + player.level().getGameTime() + " dimension=" + player.level().dimension().location());
        } else if (event.getEntity() instanceof Projectile shot && shot.getOwner() == player) {
            check(boss != null && shots.add(shot.getUUID())
                    && (role == Role.BOW && shot instanceof AbstractArrow
                        && shot.getPersistentData().getBoolean("absmod:full_draw")
                        && !shot.getPersistentData().getBoolean("absmod:dark_full_draw")
                    || role == Role.GUN && shot instanceof EntityKineticBullet bullet
                        && Petalweaver.id(key).equals(bullet.getGunId())), "Unexpected projectile or short draw");
            System.out.println("ECHO_SHOT round=" + round + " tick=" + player.level().getGameTime()
                    + " direct=" + shot.getUUID() + " type=" + shot.getClass().getSimpleName());
        }
    }

    private void track(PlayerTickEvent.Post event) {
        if (event.getEntity() != player || boss == null || won) return;
        check(player.isAlive() && !player.getAbilities().invulnerable && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && player.level() == boss.level() && boss.isAlive() && !boss.isNoAi(), "Invalid encounter");
        check(player.level().dimension() == Level.NETHER && player.position().distanceToSqr(CENTER) < 32 * 32,
                "Outside live Nether arena");
        EchoSeals.mask(player, (1 << (round - 1)) - 1);
        double step = previous.distanceTo(player.position());
        longest = Math.max(longest, step);
        walk += step;
        previous = player.position();
        if (player.canInteractWithEntity(boss, 0)) ++inReach;
        if (boss.stance() == Stance.ASCEND) {
            check(health == kind.health() / 2 && boss.getHealth() == health, "Half-health mismatch");
            if (ascended == 0)
                System.out.println("ECHO_AWAKEN round=" + round + " tick=" + player.level().getGameTime()
                        + " hp=" + boss.getHealth() + " mask=" + ((1 << (round - 1)) - 1));
            ascended++;
        }
    }

    private UUID direct(DamageSource source) {
        var stack = player.getMainHandItem();
        check(source.getEntity() == player && original.equals(stack.get(WeaponMastery.COMPONENT).id())
                && player.getInventory().selected == round, "Foreign weapon or owner");
        var direct = source.getDirectEntity();
        if (role == Role.BLADE)
            check(direct == player && source.is(DamageTypes.PLAYER_ATTACK) && BladeAttackScope.primaryHit(player, boss, source)
                    && BladeAttackScope.authorizedWeapon(player, source) == stack, "Unauthorized melee");
        else if (role == Role.STAFF)
            check(direct == player && source.is(DamageTypes.INDIRECT_MAGIC)
                    && player.getUUID().equals(BossPressure.rangedOwner(boss, source)), "Indirect spell");
        else
            check(direct instanceof Projectile shot && shots.contains(shot.getUUID())
                    && MasteryCombat.boundProjectile(player, shot)
                    && original.equals(shot.getPersistentData().getUUID("absmod:mastery_weapon")), "Foreign projectile");
        return direct.getUUID();
    }

    private void damage(LivingDamageEvent.Post event) {
        if (boss == null || won) return;
        if (event.getEntity() == boss && boss.getHealth() != health) {
            check(boss.getHealth() >= 0 && health > boss.getHealth() && boss.stance() != Stance.ASCEND, "Invalid HP");
            System.out.println("ECHO_HIT round=" + round + " tick=" + player.level().getGameTime()
                    + " n=" + ++hits + " direct=" + direct(event.getSource())
                    + " before=" + (double) health + " after=" + (double) boss.getHealth());
            health = boss.getHealth();
        } else if (event.getEntity() == player && event.getNewDamage() > 0) {
            check(event.getSource().getDirectEntity() == boss, "Foreign retaliation");
            System.out.println("ECHO_LOSS round=" + round + " tick=" + player.level().getGameTime()
                    + " hurt=" + event.getNewDamage() + " hp=" + player.getHealth() + " stance=" + boss.stance());
            received += event.getNewDamage();
            losses++;
        }
    }

    private void death(LivingDeathEvent event) {
        if (event.getEntity() != boss) return;
        nanos = System.nanoTime() - start;
        elapsed = boss.tickCount;
        finalHealth = player.getHealth();
        check(!won && health == 0 && boss.awakened() && ascended > 0 && player.isAlive(), "Invalid ending");
        System.out.println("ECHO_KILL round=" + round + " tick=" + player.level().getGameTime()
                + " target=" + boss.getUUID() + " direct=" + direct(event.getSource()) + " nanos=" + nanos);
        won = true;
    }

    void review(ServerPlayer p) {
        var stats = GuardianReviews.snapshot(p, kind);
        var damage = GuardianRoleReviews.snapshot(p, kind);
        var stack = p.getMainHandItem();
        var mastery = WeaponMastery.read(stack);
        EchoSeals.checkpoint(p, round, "after");
        check(p == player && won && gestures == round && p.getOffhandItem().isEmpty()
                && p.getInventory().countItem(item("cherry_crystal")) == STARTING_CRYSTALS - round
                && p.getInventory().countItem(item(kind.trophy())) == EXPECTED_WINS && GuardianRewards.pending(p, kind) == 0
                && stats.wins() == EXPECTED_WINS && stats.hits() == hits && stats.losses() == losses && stats.last() == elapsed
                && damage != null && damage.total() == kind.health()
                && damage.amount(GuardianDamage.Source.valueOf(role.name())) == kind.health()
                && original.equals(stack.get(WeaponMastery.COMPONENT).id()) && mastery.kills() == 1 && mastery.points() == 5
                && mastery.rank() == 0 && walk > 0 && longest < 2.5, "Invalid review " + stats + damage + mastery);
        System.out.println("ECHO_WIN round=" + round + " ticks=" + elapsed + " hits=" + hits + " shots=" + shots.size()
                + " losses=" + losses + " received=" + received + " endHp=" + finalHealth + " wear=" + stack.getDamageValue()
                + " stock=" + stock() + " magazine=" + (role == Role.GUN ? magazine() : -1)
                + " walk=" + walk + " step=" + longest + " reach=" + inReach + " immune=" + ascended);
    }
}
