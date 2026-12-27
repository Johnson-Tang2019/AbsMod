package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianDamage;
import com.abyssredemption.absmod.boss.GuardianDamage.Source;
import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.boss.GuardianRoleReviews;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.combat.BladeAttackScope;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Independent event ledger. Measure actual post-hit health, including caps, armor and TaCZ's split impact. */
final class RoleLedger {
    static final BlockPos ALTAR = new BlockPos(0, 99, 0);
    static final GuardianKind HARE = GuardianKind.BELL_HARE;
    static final String BLADE = "meow_blade_stage_9", BOW = "blossom_bow_stage_9", STAFF = "blossom_staff_stage_9";
    private static final List<String> GOALS = List.of("bell_hare_victory", "review/clear", "review/again",
            "review/clean", "review/overworld", "review/nether", "review/end");
    private static final List<Integer> SLOTS = List.of(1, 4, 5, 6);
    private final boolean guns;
    private final List<String> plan;
    private final Set<UUID> arrows = new HashSet<>(), bullets = new HashSet<>();
    private final double[] amounts = new double[5];
    private final int[] kills = new int[4];
    private ServerPlayer owner;
    private GuardianEncounter boss;
    private int attempts, rituals, wins, clean, best, hits, losses, last;
    private float before;
    private String problem;
    private Report saved;

    record State(int attempt, boolean alive, boolean gone, Vec3 spot, Stance stance, int hits, float hp) {}
    record Report(GuardianReviews.Summary row, GuardianDamage damage) {}

    RoleLedger(IEventBus bus, boolean guns) {
        this.guns = guns;
        plan = guns ? List.of("mixed", "retreat", "bow", "staff", "gun", "blade")
                : List.of("mixed", "retreat", "bow", "staff", "blade");
        bus.addListener(EventPriority.LOWEST, true, PlayerInteractEvent.RightClickBlock.class, e -> {
            if (e.getEntity() == owner && e.getHand() == InteractionHand.MAIN_HAND && e.getPos().equals(ALTAR)
                    && e.getFace() == Direction.UP && owner.isShiftKeyDown()) rituals++;
        });
        bus.addListener(this::spawn);
        bus.addListener(this::damage);
        bus.addListener(this::death);
    }

    static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }

    static Item item(String key) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(key)).orElseThrow();
    }

    int count() { return plan.size(); }
    String name(int attempt) { return plan.get(attempt - 1); }

    private void spawn(EntityJoinLevelEvent e) {
        if (owner == null || e.getLevel().isClientSide()) return;
        if (e.getEntity() instanceof GuardianEncounter next) {
            if (next.kind() != HARE || next.isNoAi() || next.awakened() || next.getHealth() != 96
                    || next.getMaxHealth() != 96 || boss != null && !boss.isRemoved() || ++attempts > count()) {
                problem = "unexpected encounter";
                return;
            }
            boss = next;
            hits = losses = last = 0;
            before = 96;
            Arrays.fill(amounts, 0);
            System.out.println("ROLE_SPAWN n=" + attempts + " name=" + name(attempts) + " id=" + boss.getUUID()
                    + " hp=" + before + " ai=" + !boss.isNoAi());
        } else if (e.getEntity() instanceof Projectile shot && shot.getOwner() == owner) {
            boolean arrow = shot instanceof AbstractArrow;
            if (arrow && !owner.getMainHandItem().is(item(BOW)) || !arrow && (!guns || !RoleGun.bullet(shot))
                    || !(arrow ? arrows : bullets).add(shot.getUUID())) problem = "unrecognized projectile";
            System.out.println("ROLE_LAUNCH n=" + attempts + " id=" + shot.getUUID() + " source=" + (arrow ? "bow" : "gun")
                    + " full=" + shot.getPersistentData().getBoolean("absmod:full_draw"));
        }
    }

    private Source observed(LivingDamageEvent.Post e) {
        var source = e.getSource();
        var direct = source.getDirectEntity();
        if (direct instanceof Projectile shot && shot.getOwner() == owner) {
            if (shot instanceof AbstractArrow && arrows.contains(shot.getUUID())) return Source.BOW;
            if (guns && RoleGun.bullet(shot) && bullets.contains(shot.getUUID())) return Source.GUN;
        } else if (direct == owner) {
            var hand = owner.getMainHandItem();
            if (hand.is(item(STAFF)) && source.is(DamageTypes.INDIRECT_MAGIC)) return Source.STAFF;
            if (source.is(DamageTypes.PLAYER_ATTACK)) {
                if (hand.is(item(BLADE)) && BladeAttackScope.authorizedContact(owner, source) == boss) return Source.BLADE;
                if (hand.is(Items.IRON_SWORD)) return Source.OTHER;
            }
        }
        problem = "unattributed hit " + source;
        return Source.OTHER;
    }

    private void damage(LivingDamageEvent.Post e) {
        if (boss == null) return;
        if (e.getEntity() == boss && boss.getHealth() < before) {
            if (e.getSource().getEntity() != owner || boss.isNoAi()) problem = "unexpected contribution";
            var bucket = observed(e);
            float after = boss.getHealth();
            amounts[bucket.ordinal()] += (double) before - after;
            System.out.println("ROLE_HIT n=" + attempts + " seq=" + ++hits + " tick=" + boss.tickCount
                    + " source=" + bucket + " direct=" + e.getSource().getDirectEntity().getUUID()
                    + " from=" + (double) before + " to=" + (double) after + " awake=" + boss.awakened());
            before = after;
        } else if (e.getEntity() == owner && e.getSource().getDirectEntity() == boss
                && (e.getNewDamage() > 0 || e.getReduction(DamageContainer.Reduction.ABSORPTION) > 0)) {
            System.out.println("ROLE_LOSS n=" + attempts + " seq=" + ++losses + " tick=" + boss.tickCount);
        }
    }

    private void death(LivingDeathEvent e) {
        if (e.getEntity() != boss) return;
        if (e.getSource().getEntity() != owner || !boss.awakened() || before != 0 || hits < 2
                || attempts == 2) problem = "unexpected victory";
        last = boss.tickCount;
        best = wins == 0 ? last : Math.min(last, best);
        ++wins;
        if (losses == 0) clean++;
        kills[switch (name(attempts)) {
            case "bow" -> 1;
            case "staff" -> 2;
            case "gun" -> 3;
            default -> 0;
        }]++;
        System.out.println("ROLE_DEATH n=" + attempts + " tick=" + last + " hits=" + hits + " losses=" + losses);
    }

    static void place(ServerPlayer p, double x, double z) {
        p.teleportTo(p.serverLevel(), x, 100.125, z, Set.of(), 180, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    void start(ServerPlayer p, boolean reading) {
        owner = p;
        if (reading) return;
        for (var pos : BlockPos.betweenClosed(-11, 99, -11, 11, 99, 40))
            p.serverLevel().setBlockAndUpdate(pos, pos.equals(ALTAR) ? Blocks.CHERRY_PLANKS.defaultBlockState()
                    : Blocks.SMOOTH_QUARTZ.defaultBlockState());
        var bag = p.getInventory();
        bag.clearContent();
        bag.setItem(0, new ItemStack(item("cherry_crystal"), count() + 1));
        bag.setItem(1, item(BLADE).getDefaultInstance());
        bag.setItem(2, item("field_guide").getDefaultInstance());
        bag.setItem(3, Items.IRON_SWORD.getDefaultInstance());
        bag.setItem(4, item(BOW).getDefaultInstance());
        bag.setItem(5, item(STAFF).getDefaultInstance());
        if (guns) bag.setItem(6, RoleGun.supply(p));
        bag.setItem(9, new ItemStack(Items.ARROW, 32));
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.CARROT, count() + 1));
        p.setItemSlot(EquipmentSlot.HEAD, Items.NETHERITE_HELMET.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.LEGS, Items.NETHERITE_LEGGINGS.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.FEET, Items.NETHERITE_BOOTS.getDefaultInstance());
        var protection = p.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.PROTECTION);
        for (var armor : p.getArmorSlots()) armor.enchant(protection, 4);
        p.inventoryMenu.broadcastFullState();
        place(p, .5, 2.85);
    }

    State state(ServerPlayer p) {
        check(problem == null, problem);
        if (boss == null) return new State(0, false, true, Vec3.ZERO, null, 0, 0);
        check(owner == p && owner.isAlive() && !boss.isNoAi() && rituals == attempts, "unobserved invocation");
        return new State(attempts, boss.isAlive(), boss.isRemoved(), boss.getBoundingBox().getCenter(),
                boss.stance(), hits, boss.getHealth());
    }

    private void awards(ServerPlayer p, GuardianReviews.Summary row) {
        int flags = 0;
        var file = ServerQuestFile.INSTANCE;
        for (int i = 0; i < GOALS.size(); ++i) {
            var key = Petalweaver.id("progression/" + GOALS.get(i));
            var entry = p.server.getAdvancements().get(key);
            check(entry != null, "missing advancement " + key);
            boolean earned = p.getAdvancements().getOrStartProgress(entry).isDone();
            var quest = file.getQuest(0x56D0715C11000000L + (i == 0 ? 0x1E : 0x7A + i));
            check(quest != null && file.getTeamData(p).orElseThrow().isCompleted(quest) == earned, "FTB " + key);
            if (earned) flags |= 1 << i;
        }
        check(flags == ((row.wins() > 0 ? 3 : 0) | (row.wins() > 1 ? 4 : 0) | (row.clean() > 0 ? 8 : 0)),
                "other goal changed " + flags);
    }

    Report audit(ServerPlayer p, String label, boolean restored, boolean legacy) {
        check(owner == p && problem == null, "event trace " + problem);
        check(p.isAlive() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && !p.getAbilities().invulnerable
                && p.level().dimension() == Level.OVERWORLD && (boss == null || !boss.isAlive()), "not between duels");
        var row = GuardianReviews.snapshot(p, HARE);
        var damage = GuardianRoleReviews.snapshot(p, HARE);
        var report = new Report(row, damage);
        var player = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var roles = player.getCompound("absmod:guardian_roles");
        var bag = p.getInventory();
        int crests = bag.countItem(item(HARE.trophy()));
        int stock = restored ? 1 : count() + 1 - attempts;
        check(crests == row.wins() && GuardianRewards.pending(p, HARE) == 0
                && bag.countItem(item("cherry_crystal")) == stock && bag.countItem(Items.CARROT) == (legacy ? 0 : stock),
                "offerings or prizes changed");
        check(row.wins() == (legacy ? 2 : restored ? count() - 1 : wins), "wrong win count " + row);
        check(rituals == attempts && (!restored || attempts == 0), "unexpected replay");
        check(roles.getAllKeys().equals(damage == null ? Set.of() : Set.of(HARE.id())), "other reports changed");
        check((legacy || row.wins() == 0) == (damage == null), "missing or invented role report");
        if (!restored && attempts == 2) check(report.equals(saved), "retreat replaced victory");
        if (!restored && attempts > 0 && attempts != 2) {
            check(row.best() == best && row.last() == last && row.hits() == hits && row.losses() == losses
                    && row.clean() == clean, "base review changed " + row);
            for (var source : Source.values()) check(damage.amount(source) == amounts[source.ordinal()],
                    "wrong " + source + " attribution " + damage + " measured " + Arrays.toString(amounts));
        }
        if (damage != null) {
            check(damage.total() == 96 && Arrays.stream(Source.values()).mapToInt(damage::shareTenths).sum() == 1000,
                    "bad HP or share total");
            var raw = roles.getCompound(HARE.id());
            var summary = player.getCompound("absmod:guardian_reviews").getCompound(HARE.id());
            check(raw.size() == 12 && raw.getInt("v") == 1, "schema mismatch");
            for (String key : List.of("wins", "best", "last", "hits", "losses", "clean"))
                check(raw.contains(key, Tag.TAG_INT) && raw.getInt(key) == summary.getInt(key), "wrong signature " + key);
        }
        int ammo = !legacy && guns ? RoleGun.rounds(bag.getItem(6)) : -1;
        StringBuilder mastery = new StringBuilder();
        if (!legacy) {
            if (!restored && guns) check(ammo == RoleGun.CAPACITY - bullets.size(), "changed ammo");
            for (int i = 0; i < (guns ? 4 : 3); i++) {
                var progress = WeaponMastery.read(bag.getItem(SLOTS.get(i)));
                int expected = restored ? (i == 0 ? 2 : 1) : kills[i];
                check(progress.kills() == expected && progress.points() == expected * 5, "mastery " + i + " " + progress);
                mastery.append(progress.kills()).append(',');
            }
        }
        awards(p, row);
        System.out.println("ROLE_RECORD name=" + label + " wins=" + row.wins() + " best=" + row.best()
                + " last=" + row.last() + " hits=" + row.hits() + " losses=" + row.losses() + " clean=" + row.clean()
                + " crests=" + crests + " stock=" + stock + " ammo=" + ammo + " mastery=" + mastery
                + " damage=" + (damage == null ? "none" : damage.blade() + "," + damage.bow() + "," + damage.staff()
                + "," + damage.gun() + "," + damage.other()));
        return saved = report;
    }
}
