package test.local.absfield;

import com.abyssredemption.absmod.combat.BladeAttackExecutor;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.util.DefaultGunAttachments;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Server-side accounting. Never submits attacks, moves combatants or modifies damage. */
final class Fighter {
    final ServerPlayer player;
    final String name, role;
    private final String weaponId;
    private final ItemStack equipped;
    private final String syncMode = System.getProperty("absfield.unboundSync", "off");
    private int fifthTick = -1, syncTick = -1, guardedHits = -1;
    private final List<Impact> impacts = new ArrayList<>();
    private final List<Integer> shots = new ArrayList<>();
    private final List<Integer> uses = new ArrayList<>();
    private final List<Integer> reloadRequests = new ArrayList<>(), feeds = new ArrayList<>(), finishes = new ArrayList<>();
    private final IdentityHashMap<DamageSource, Impact> pending = new IdentityHashMap<>();
    private int sight, reach, focused, close, empty, reloaded, previous, lastSpent, spent;
    private float endHealth;
    float damage, received;

    Fighter(ServerPlayer player, String role, int index) {
        this.player = player;
        this.name = player.getScoreboardName();
        this.role = role;
        player.stopUsingItem();
        player.setGameMode(GameType.SURVIVAL);
        player.setDeltaMovement(0, 0, 0);
        player.teleportTo(player.serverLevel(), index == 0 ? -4.5 : 5.5, 91, -4.5, Set.of(), index == 0 ? -45 : 45, 4);
        player.removeAllEffects();
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(5);
        ItemStack weapon;
        String prefix = PartyServer.DARK ? "dark_" : "";
        if (role.equals("gun")) {
            var id = Petalweaver.id(prefix + "blossom_gun_stage_4");
            weapon = GunItemBuilder.create().setId(id).setCount(1)
                    .putAllVirtualAttachment(DefaultGunAttachments.defaults(id)).setAmmoCount(30)
                    .setFireMode(FireMode.AUTO).build(player.registryAccess());
            var gun = IGun.getIGunOrNull(weapon);
            PartyServer.check(gun != null && id.equals(gun.getGunId(weapon)), "TaCZ profile " + id);
            weaponId = id.toString();
            previous = 30;
        } else if (role.equals("unbound")) {
            var grid = CraftingInput.of(3, 3, List.of(
                    new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.COD), new ItemStack(Items.PINK_DYE),
                    new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.AMETHYST_SHARD),
                    new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.AMETHYST_SHARD),
                    ItemStack.EMPTY, ItemStack.EMPTY));
            var recipe = player.server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, player.serverLevel())
                    .orElseThrow().value();
            weapon = recipe.assemble(grid, player.registryAccess());
            weaponId = BuiltInRegistries.ITEM.getKey(weapon.getItem()).toString();
            PartyServer.check(weapon.is(BuiltInRegistries.ITEM.get(Petalweaver.id("meow_blade")))
                    && !weapon.has(BladeSoulComponents.REFERENCE), "unbound blade recipe");
            // The existing diagnostic command only logs authorized swings, without changing authorization.
            player.server.getCommands().performPrefixedCommand(player.server.createCommandSourceStack(),
                    "absmod combat probe " + name + " true");
        } else {
            String key = role.equals("blade") ? "meow_blade_stage_4" : "blossom_" + role + "_stage_4";
            weapon = BuiltInRegistries.ITEM.getOptional(Petalweaver.id(prefix + key)).orElseThrow().getDefaultInstance();
            weaponId = BuiltInRegistries.ITEM.getKey(weapon.getItem()).toString();
            if (role.equals("blade"))
                BladeSoulService.initialize(BladeSoulStore.forInitialization(player.server), weapon, player.getUUID());
        }
        equipped = weapon;
        player.setItemSlot(EquipmentSlot.MAINHAND, weapon);
        if (role.equals("bow")) player.getInventory().add(new ItemStack(Items.ARROW, 64));
        if (role.equals("gun")) for (int i = 0; i < 3; i++)
            player.getInventory().add(AmmoItemBuilder.create().setId(Petalweaver.AMMO).setCount(64).build());
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        endHealth = player.getHealth();
    }

    void fired(int tick) {
        shots.add(tick);
    }

    void reload(int tick, boolean complete) {
        (complete ? finishes : reloadRequests).add(tick);
        System.out.println("PARTY_RELOAD " + name + " tick=" + tick + " event=" + (complete ? "finish" : "start")
                + " shots=" + shots.size());
    }

    void observe(Mob target, int tick) {
        var hand = player.getMainHandItem();
        if (player.hasLineOfSight(target)) sight++;
        if (player.canInteractWithEntity(target, 0)) reach++;
        if (player.distanceTo(target) <= 18) close++;
        if (role.equals("unbound")) {
            PartyServer.check(!hand.has(BladeSoulComponents.REFERENCE), "unexpected binding");
            if (!syncMode.equals("off")) probeRefresh(hand, tick);
            if (player.isAlive() && tick % 40 == 0)
                player.server.getCommands().performPrefixedCommand(player.server.createCommandSourceStack(),
                        "absmod combat inspect " + name);
            if (player.isAlive() && tick % 20 == 0)
                System.out.println("PARTY_INPUT tick=" + tick + " worn=" + hand.getDamageValue()
                        + " sameWeapon=" + (equipped == hand) + " slot=" + player.getInventory().selected
                        + " cd=" + player.getCooldowns().isOnCooldown(hand.getItem())
                        + " menu=" + (player.containerMenu != player.inventoryMenu));
        }
        if ((role.equals("blade") || role.equals("unbound"))
                && BladeAttackExecutor.pick(player) instanceof EntityHitResult hit
                && hit.getEntity() == target) focused++;
        endHealth = player.getHealth();
        if (role.equals("gun")) {
            var gun = IGun.getIGunOrNull(hand);
            PartyServer.check(gun != null, "expected rifle");
            int magazine = gun.getCurrentAmmoCount(hand);
            if (magazine == 0) empty++;
            if (magazine > previous) {
                reloaded++;
                feeds.add(tick);
                System.out.println("PARTY_RELOAD " + name + " tick=" + tick + " event=feed magazine=" + magazine);
            }
            previous = magazine;
            int reserve = 0;
            for (var ammo : player.getInventory().items) if (ammo.getItem() instanceof IAmmo) reserve += ammo.getCount();
            spent = 30 + 192 - magazine - reserve;
        } else if (role.equals("bow")) {
            spent = 64 - player.getInventory().countItem(Items.ARROW);
        } else {
            spent = hand.getDamageValue();
            if (spent != lastSpent) uses.add(tick);
            lastSpent = spent;
        }
    }

    /** Once, between hits five and six, resend unchanged state or install a component-identical replacement. */
    private void probeRefresh(ItemStack hand, int tick) {
        if (fifthTick < 0 && hand.getDamageValue() == 5) fifthTick = tick;
        if (fifthTick < 0) return;
        if (tick == fifthTick + 3) {
            PartyServer.check(equipped == hand && hand.getDamageValue() == 5
                    && impacts.stream().filter(hit -> hit.loss > 0).count() == 5, "not at fifth hit");
            boolean replace = syncMode.equals("replace");
            if (replace) player.setItemSlot(EquipmentSlot.MAINHAND, hand.copy());
            player.inventoryMenu.broadcastFullState();
            var after = player.getMainHandItem();
            PartyServer.check((after != hand) == replace && ItemStack.isSameItemSameComponents(hand, after)
                    && after.getCount() == hand.getCount(), "unexpected refresh semantics");
            syncTick = tick;
            System.out.println("PARTY_SYNC mode=" + syncMode + " tick=" + tick + " replaced=" + (after != hand)
                    + " worn=" + after.getDamageValue());
        }
        if (syncTick >= 0 && tick == syncTick + 35) {
            guardedHits = (int) impacts.stream().filter(hit -> hit.loss > 0).count() - 5;
            System.out.println("PARTY_SYNC mode=" + syncMode + " tick=" + tick + " guardedHits=" + guardedHits);
        }
    }

    void incoming(LivingIncomingDamageEvent event, int tick, Mob boss) {
        var source = event.getSource();
        var arrow = source.getDirectEntity() instanceof AbstractArrow projectile ? projectile : null;
        Impact row = new Impact(tick, boss.getHealth(), event.getOriginalAmount(), event.getAmount(), boss.invulnerableTime,
                source.getDirectEntity() == null ? -1 : source.getDirectEntity().getId(),
                arrow != null && arrow.getPersistentData().getBoolean("absmod:full_draw"),
                arrow != null && arrow.getPersistentData().getBoolean("absmod:dark_full_draw"));
        impacts.add(row);
        pending.put(source, row);
    }

    void applied(LivingDamageEvent.Post event, int tick, Mob boss) {
        var row = pending.remove(event.getSource());
        PartyServer.check(row != null && row.tick == tick, "unpaired damage callback");
        row.committed = true;
        row.loss = Math.max(0, row.before - boss.getHealth());
        damage += row.loss;
    }

    Report result() {
        int hits = 0, rejected = 0, duringWindow = 0;
        for (Impact row : impacts) {
            if (row.loss > 0) hits++;
            if (!row.committed) {
                rejected++;
                if (row.invulnerableTicks > 10) duringWindow++;
            }
        }
        return new Report(name, role, weaponId, damage, player.isAlive() ? endHealth : 0, received,
                player.isAlive(), spent, sight, close, reach,
                focused, empty, reloaded, hits, rejected, duringWindow, shots, uses, reloadRequests, feeds, finishes,
                syncMode, syncTick, guardedHits, impacts);
    }

    void verifyArrows() {
        if (!role.equals("bow")) return;
        for (var impact : impacts) {
            PartyServer.check(impact.fullDraw && impact.darkDraw == PartyServer.DARK, "unexpected draw " + name);
            float ratio = PartyServer.DARK ? 1.12F : 1F;
            PartyServer.check(Math.abs(impact.raw * ratio - impact.incoming) < 0.001F,
                    "arrow scaling " + impact.raw + " -> " + impact.incoming);
        }
    }

    void verifyRefresh() {
        if (syncMode.equals("off")) return;
        PartyServer.check(syncTick >= 0 && guardedHits >= 0, "missing inventory synchronization probe");
        if (syncMode.equals("replace")) {
            PartyServer.check(guardedHits == 0, "held attack transferred to a replacement");
            PartyServer.check(uses.size() > 5 && uses.get(5) > syncTick + 35, "no recovery after release");
        }
    }

    static final class Impact {
        final int tick, invulnerableTicks, directId;
        final float before, raw, incoming;
        final boolean fullDraw, darkDraw;
        float loss;
        boolean committed;

        Impact(int tick, float before, float raw, float incoming, int window, int id, boolean fullDraw, boolean darkDraw) {
            this.tick = tick;
            this.before = before;
            this.raw = raw;
            this.incoming = incoming;
            this.invulnerableTicks = window;
            this.directId = id;
            this.fullDraw = fullDraw;
            this.darkDraw = darkDraw;
        }
    }

    record Report(String name, String role, String weaponId, float damage, float health, float received, boolean survived,
                  int spent, int visible, int within18, int reach, int onRay, int emptyMagazine, int reloads,
                  int damageEvents, int rejectedEvents, int rejectedInWindow, List<Integer> shots, List<Integer> uses,
                  List<Integer> reloadRequests, List<Integer> feeds, List<Integer> finishes,
                  String syncMode, int syncTick, int guardedHits, List<Impact> impacts) {}

    @Override
    public String toString() {
        return role + " hp=" + player.getHealth() + " dealt=" + damage + " spent=" + spent + " ray=" + focused;
    }
}
