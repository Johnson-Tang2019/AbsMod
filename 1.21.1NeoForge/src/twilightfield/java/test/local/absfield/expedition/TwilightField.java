package test.local.absfield.expedition;

import com.abyssredemption.absmod.combat.BladeAttackExecutor;
import com.abyssredemption.absmod.combat.BossPressure;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFinishReloadEvent;
import com.tacz.guns.api.event.common.GunFirePostEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.util.DefaultGunAttachments;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import twilightforest.entity.boss.Hydra;
import twilightforest.entity.boss.HydraHead;
import twilightforest.entity.boss.Lich;
import twilightforest.entity.boss.Minoshroom;
import twilightforest.entity.projectile.LichBolt;
import twilightforest.util.entities.EntityUtil;

/** Opt-in, fresh-world combat checks. All attacks go through normal client controls and real weapons. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class TwilightField {
    private static final BlockPos POOL = new BlockPos(0, 90, 0);
    private static final int BUNDLES = 4;
    private final String world = System.getProperty("absmod.twilightField", "");
    private final String[] roles = System.getProperty("absmod.fieldRoles",
            System.getProperty("absmod.fieldRole", "staff")).split(",");
    private final Expedition[] route = Arrays.stream(System.getProperty("absmod.fieldBoss", "lich")
            .toUpperCase(Locale.ROOT).split(",")).map(Expedition::valueOf).toArray(Expedition[]::new);
    private volatile String role;
    private volatile Expedition quest;
    private int tier, stageIndex;
    private String name;
    private long questId;
    private final long seed = Long.getLong("absmod.fieldSeed", 314159L);
    private final String court = System.getProperty("absmod.fieldCourt", "");
    private final CourtSample sample = court.isEmpty() ? null : new CourtSample();
    private static final int GUN_SLOT = 0, FOOD_SLOT = 7;
    private volatile boolean launched, done, combat, sight, forward, backward, left, right, heal, eat, reflect, mouth;
    private volatile String frame;
    private volatile Vec3 aim;
    private int buttons, finalFrames, lastSlot = -1, fps;
    private long reloadAt;
    private int projectiles, lastShot, impacts, afterDeath;
    private int fired, incoming, unpaired;
    private int bladeParts, bladeOverlap, bladeDuplicates, repeats;
    private final IdentityHashMap<DamageSource, Float> bladeSources = new IdentityHashMap<>();
    private float healthLoss;
    private final IdentityHashMap<DamageSource, Float> beforeImpact = new IdentityHashMap<>();
    private int ticks, state, time, originalAmmo, spent, lastUse, hits, playerHits, visible, close, heals;
    private float startHealth, bossDamage, playerDamage;
    private String lastPhase = "";
    private LivingEntity boss;
    private ServerPlayer player;
    private BlockPos spawner;
    private int endTicks;
    private BlockPos reward;
    private int rewardSlot = -1;
    private int stewCount;
    private boolean reuseNightVision;

    public TwilightField() {
        if (world.isEmpty()) return;
        require(roles.length == 1 || roles.length == route.length, "role count");
        for (var choice : roles) require(Set.of("blade", "bow", "staff", "gun").contains(choice), "role");
        for (int i = 0; i < route.length; i++) {
            require(route[i].ordinal() <= Expedition.HYDRA.ordinal(), "boss");
            if (i > 0) require(route[i].ordinal() == route[i - 1].ordinal() + 1, "nonconsecutive route");
        }
        require(world.matches("absmod-twilight-[0-9]+"), "world name");
        prepare(0);
        if (sample != null) {
            require(route.length == 1 && quest == Expedition.NAGA && tier == 2
                    && Set.of("open", "hedge").contains(court) && Set.of("blade", "gun").contains(role),
                    "court comparison needs one stage II blade or gun in an open or hedge Naga approach");
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, GunReloadEvent.class, event -> {
                if (combat && event.getEntity() == player && !event.isCanceled()) sample.reload("start");
            });
            NeoForge.EVENT_BUS.addListener((GunFinishReloadEvent event) -> {
                if (combat && event.getEntity() == player) sample.reload("finish");
            });
        }
        NeoForge.EVENT_BUS.addListener(this::client);
        NeoForge.EVENT_BUS.addListener(this::step);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingIncomingDamageEvent.class, this::incoming);
        NeoForge.EVENT_BUS.addListener(this::damage);
        NeoForge.EVENT_BUS.addListener(this::attack);
        NeoForge.EVENT_BUS.addListener(this::fire);
        NeoForge.EVENT_BUS.addListener(this::shot);
        NeoForge.EVENT_BUS.addListener(this::impact);
    }

    private void prepare(int index) {
        stageIndex = index;
        quest = route[index];
        role = roles.length == 1 ? roles[0] : roles[index];
        tier = quest.suggestedTier();
        name = quest.target().getPath();
        questId = 0x56D0715C1100003AL + quest.ordinal();
        ticks = time = spent = lastUse = hits = playerHits = visible = close = heals = endTicks = 0;
        projectiles = lastShot = impacts = afterDeath = 0;
        fired = incoming = unpaired = 0;
        bladeParts = bladeOverlap = bladeDuplicates = 0;
        bladeSources.clear();
        healthLoss = 0;
        beforeImpact.clear();
        reuseNightVision = false;
        playerDamage = bossDamage = startHealth = 0;
        sight = forward = backward = left = right = heal = eat = reflect = mouth = false;
        rewardSlot = -1;
        reward = null;
        boss = null;
        aim = null;
        lastPhase = "";
        System.out.println("FIELD_PLAN leg=" + (index + 1) + "/" + route.length + " boss=" + name + " role=" + role);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }

    private void release(Minecraft mc) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyUse.setDown(false);
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
    }

    private void client(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        int targetFps = combat ? 60 : 20;
        if (fps != targetFps) {
            mc.getWindow().setFramerateLimit(targetFps);
            fps = targetFps;
        }
        if (!launched && mc.screen instanceof TitleScreen) {
            require(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "existing world");
            launched = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.hideGui = false;
            mc.options.gamma().set(1.0D);
            mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
            mc.getWindow().setWindowed(1056, 708);
            mc.createWorldOpenFlows().createFreshLevel(world,
                    new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.EASY, false,
                            new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(seed, true, false),
                    lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), new TitleScreen());
        }
        if (mc.player != null && mc.gameMode != null && mc.screen == null && !done && (combat || eat)) {
            controls(mc);
        } else if (buttons > 0) {
            release(mc);
            buttons = 0;
        }
        if (frame != null && mc.level != null && mc.player != null && mc.getOverlay() == null
                && (mc.screen == null || mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>)) {
            String shot = frame;
            frame = null;
            String prefix = world + "-" + (route.length > 1 ? name + "-" : "");
            Screenshot.grab(mc.gameDirectory, prefix + shot + ".png", mc.getMainRenderTarget(), ignored -> {});
        }
        if (done && ++finalFrames > 15) mc.stop();
    }

    private void controls(Minecraft mc) {
        var p = mc.player;
        ++buttons;
        int slot = eat || heal ? FOOD_SLOT : GUN_SLOT;
        if (lastSlot != slot || p.getInventory().selected != slot) {
            release(mc);
            if (p.isUsingItem()) mc.gameMode.releaseUsingItem(p);
            p.getInventory().selected = slot;
            lastSlot = slot;
            return;
        }
        if (eat || heal) {
            // Release the container target before drinking or eating. A held use key can reopen the loot chest.
            if (eat) p.setXRot(-55.0f);
            var food = p.getMainHandItem();
            if (!p.isUsingItem() && (food.is(Items.POTION) || food.has(net.minecraft.core.component.DataComponents.FOOD))) {
                mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            }
            mc.options.keyUse.setDown(p.isUsingItem());
            return;
        }
        if (aim != null) p.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
        mc.options.keyUp.setDown(forward);
        mc.options.keyDown.setDown(backward);
        mc.options.keyLeft.setDown(left);
        mc.options.keyRight.setDown(right);
        mc.options.keyJump.setDown(forward && p.horizontalCollision);
        if (reflect) {
            release(mc);
            if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LichBolt bolt
                    && bolt.getOwner() != p && p.canInteractWithEntity(bolt, 0) && p.hasLineOfSight(bolt)) {
                mc.gameMode.attack(p, bolt);
                p.swing(InteractionHand.MAIN_HAND);
                System.out.println("FIELD_REFLECT bolt=" + bolt.getId() + " range=" + p.distanceTo(bolt));
            }
            return;
        }
        switch (role) {
            case "bow" -> {
                boolean fire = p.isUsingItem() && p.getTicksUsingItem() >= 21 && sight
                        && (quest != Expedition.HYDRA || mouth || p.getTicksUsingItem() > 55);
                mc.options.keyUse.setDown(!fire);
                if (fire) mc.gameMode.releaseUsingItem(p);
            }
            case "staff" -> {
                if (sight && !p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem())) {
                    mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                }
            }
            case "blade" -> {
                boolean obstructed = !sight || mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK;
                // A background test window still needs the game's local input focus for one continuous attack.
                if (!mc.isWindowActive()) mc.setWindowActive(true);
                mc.options.keyAttack.setDown(!obstructed);
            }
            case "gun" -> {
                var stack = p.getMainHandItem();
                var gun = IGun.getIGunOrNull(stack);
                if (gun == null) return;
                var operator = IClientPlayerGunOperator.fromLocalPlayer(p);
                if (gun.getCurrentAmmoCount(stack) == 0) {
                    long now = net.minecraft.Util.getMillis();
                    if (reloadAt == 0) reloadAt = now + 125;
                    if (now >= reloadAt) {
                        if (sample != null) {
                            var synced = IGunOperator.fromLivingEntity(p);
                            var data = operator.getDataHolder();
                            if (operator.getClientShootCoolDown() > 0 || synced.getSynShootCoolDown() > 0
                                    || data.clientStateLock || data.clientReloadStarting
                                    || synced.getSynReloadState().getStateType().isReloading()) return;
                        }
                        operator.reload();
                        reloadAt = now + (sample == null ? 400 : 150);
                        System.out.println("FIELD_RELOAD buttonTick=" + buttons);
                    }
                } else {
                    reloadAt = 0;
                    if (sight) operator.shoot();
                }
            }
        }
    }

    private static ResourceLocation twilight(String id) {
        return ResourceLocation.fromNamespaceAndPath("twilightforest", id);
    }

    private void advance() {
        state++;
        time = 0;
    }

    private void pool(ServerPlayer p) {
        var level = p.serverLevel();
        for (int x = -3; x <= 4; x++) for (int z = -3; z <= 4; z++) {
            var pos = POOL.offset(x, 0, z);
            level.setBlockAndUpdate(pos.below(), Blocks.DIRT.defaultBlockState());
            level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
            if (x >= -1 && x <= 2 && z >= -1 && z <= 2 && (x < 0 || x > 1 || z < 0 || z > 1))
                level.setBlockAndUpdate(pos.above(), Blocks.POPPY.defaultBlockState());
        }
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++)
            level.setBlockAndUpdate(POOL.offset(x, 0, z), Blocks.WATER.defaultBlockState());
        p.teleportTo(level, 1, 91, -1.5, Set.of(), 0, 46);
        var diamond = p.drop(new ItemStack(Items.DIAMOND), false, true);
        require(diamond != null, "diamond toss");
        diamond.setPos(.8, 90.85, .8);
        diamond.setDeltaMovement(Vec3.ZERO);
    }

    private static ItemStack ingredient(String name) {
        return BuiltInRegistries.ITEM.getOptional(twilight(name)).orElseThrow().getDefaultInstance();
    }

    private static void makeMap(ServerPlayer p) {
        var table = new net.minecraft.world.inventory.CraftingMenu(67, p.getInventory(),
                net.minecraft.world.inventory.ContainerLevelAccess.create(p.level(), p.blockPosition()));
        table.getSlot(1).set(ingredient("raven_feather"));
        table.getSlot(2).set(ingredient("torchberries"));
        table.getSlot(3).set(new ItemStack(Items.GLOWSTONE_DUST));
        var out = table.getSlot(0);
        var focus = out.remove(1);
        require(focus.is(ingredient("magic_map_focus").getItem()), "map focus");
        out.onTake(p, focus);
        for (int i = 1; i <= 9; ++i) table.getSlot(i).set(i == 5 ? focus : new ItemStack(Items.PAPER));
        var map = out.remove(1);
        require(map.is(ingredient("magic_map").getItem()), "map recipe");
        out.onTake(p, map);
        for (int i = 1; i <= 9; ++i) require(!table.getSlot(i).hasItem(), "map remainder");
        p.setItemInHand(InteractionHand.MAIN_HAND, map);
        require(p.gameMode.useItem(p, p.level(), map, InteractionHand.MAIN_HAND).consumesAction(), "open magic map");
        System.out.println("FIELD_MAP " + p.getMainHandItem());
    }


    private BlockPos locate(ServerLevel level, BlockPos origin) {
        String place = switch (quest) {
            case NAGA -> "naga_courtyard";
            case LICH -> "lich_tower";
            case MINOSHROOM -> "labyrinth";
            case HYDRA -> "hydra_lair";
            default -> throw new AssertionError(quest);
        };
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var key = ResourceKey.create(Registries.STRUCTURE, twilight(place));
        var start = level.getChunkSource().getGenerator().findNearestMapStructure(
                level, HolderSet.direct(registry.getHolderOrThrow(key)), origin, 100, false);
        require(start != null, "structure not found " + place);
        var center = start.getFirst();
        System.out.println("FIELD_LOCATE " + place + " center=" + center + " seed=" + seed);
        var target = twilight(name + "_boss_spawner");
        var block = BuiltInRegistries.BLOCK.getOptional(target).orElseThrow();
        var matches = new java.util.ArrayList<BlockPos>();
        for (int r = 0; r <= 6; r++) {
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                var chunk = level.getChunk((center.getX() >> 4) + dx, (center.getZ() >> 4) + dz);
                // Block entities may still be packed when a distant natural room is generated.
                chunk.findBlocks(s -> s.is(block), (pos, s) -> matches.add(pos.immutable()));
                if (!matches.isEmpty()) {
                    var position = matches.getFirst();
                    System.out.println("FIELD_SPAWNER " + target + " at=" + position);
                    return position;
                }
            }
        }
        throw new IllegalStateException("No natural spawner near " + center);
    }

    private boolean progress(ServerPlayer p, String key) {
        var advancement = p.server.getAdvancements().get(twilight(key));
        return advancement != null && p.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private void equip(ServerPlayer p) {
        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        var inv = p.getInventory();
        if (inv.getItem(0).is(ingredient("filled_magic_map").getItem())) {
            inv.setItem(8, inv.removeItemNoUpdate(0));
        }
        // Clear leftover test provisions, including hotbar stacks relocated when retrieving the meal.
        if (stageIndex > 0) {
            for (int i = 0; i < inv.items.size(); i++) {
                var old = inv.getItem(i);
                if (old.is(Items.ARROW) || old.is(Items.GOLDEN_APPLE) || old.getItem() instanceof com.tacz.guns.api.item.IAmmo) {
                    inv.setItem(i, ItemStack.EMPTY);
                }
            }
        }
        inv.selected = 0;
        inv.setItem(FOOD_SLOT, new ItemStack(Items.GOLDEN_APPLE, 4));
        ItemStack stack;
        if (role.equals("gun")) {
            var id = Petalweaver.id("blossom_gun_stage_" + tier);
            int capacity = 22 + 2 * tier;
            stack = GunItemBuilder.create().setId(id).setCount(1)
                    .putAllVirtualAttachment(DefaultGunAttachments.defaults(id))
                    .setAmmoCount(capacity).setFireMode(FireMode.AUTO).build(p.registryAccess());
        } else {
            String stem = role.equals("blade") ? "meow_blade" : "blossom_" + role;
            stack = BuiltInRegistries.ITEM.getOptional(Petalweaver.id(stem + "_stage_" + tier))
                    .orElseThrow().getDefaultInstance();
            if (role.equals("blade")) {
                BladeSoulService.initialize(BladeSoulStore.forInitialization(p.server), stack, p.getUUID());
            }
        }
        // Reserve the main hand before adding ammunition. Otherwise it takes the first stack's slot.
        inv.setItem(0, stack);
        if (role.equals("gun")) {
            int bundles = sample == null ? BUNDLES : 3;
            for (int i = 0; i < bundles; ++i)
                inv.add(AmmoItemBuilder.create().setId(Petalweaver.AMMO).setCount(64).build());
            originalAmmo = IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack) + bundles * 64;
            require(spent(p) == 0, "starting rifle ammunition mismatch");
            System.out.println("FIELD_STOCK ammunition=" + originalAmmo);
        } else if (role.equals("bow")) {
            for (int i = 0; i < BUNDLES; ++i) inv.add(new ItemStack(Items.ARROW, 64));
            require(spent(p) == 0, "starting arrow mismatch");
        }
        p.containerMenu.broadcastChanges();
        System.out.println("FIELD_LOADOUT " + role + " tier=" + tier + " hand=" + stack + " armor=diamond apples=4");
    }

    private int spent(ServerPlayer p) {
        var stack = p.getInventory().getItem(0);
        if (role.equals("gun")) {
            int reserve = 0;
            for (var s : p.getInventory().items) if (s.getItem() instanceof com.tacz.guns.api.item.IAmmo)
                reserve += s.getCount();
            return originalAmmo - reserve - IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack);
        }
        return role.equals("bow") ? 64 * BUNDLES - p.getInventory().countItem(Items.ARROW) : stack.getDamageValue();
    }

    private boolean clear(ServerPlayer p, Vec3 target) {
        return p.level().clip(new ClipContext(p.getEyePosition(), target, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
    }

    private boolean canStand(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                && level.getFluidState(pos).isEmpty() && level.getFluidState(pos.above()).isEmpty()
                && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
    }

    private BlockPos landing(ServerPlayer p) {
        var level = p.serverLevel();
        if (sample != null) return sample.approach(p, level);
        int radius = quest == Expedition.HYDRA ? 14 : 4;
        for (int r = radius; r >= 2; r--) {
            for (int dy = 0; dy <= 8; dy++) for (int h : new int[]{-dy, dy}) {
                for (int i = 0; i < 24; ++i) {
                    var pos = spawner.offset((int) Math.round(r * Math.sin(i * Math.PI / 12)), h,
                            (int) Math.round(-r * Math.cos(i * Math.PI / 12)));
                    if (!canStand(level, pos)) continue;
                    if (level.clip(new ClipContext(pos.getCenter().add(0, 1, 0), spawner.getCenter().add(0, 1, 0),
                            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
                    return pos;
                }
            }
        }
        throw new IllegalStateException("No landing near " + spawner);
    }

    /** Measures opportunities separately from positive damage. Never writes to terrain or combatants. */
    private final class CourtSample {
        private long started, previousMillis;
        private int samples, eyeSight, within18, bodyReach, ray, rayParts, readySight;
        private int firstVisible = -1, firstHit = -1, lastHit = -1, previousShot = -1, previousMagazine;
        private int empty, reloading, feeds, reloadStarts, reloadEnds, transitions;
        private boolean hadSight, betweenMagazines;
        private final IdentityHashMap<Entity, Integer> bulletIds = new IdentityHashMap<>();
        private final Set<Integer> damagingBullets = new java.util.TreeSet<>();
        private int unknownSource;

        private BlockHitResult trace(ServerLevel level, ServerPlayer p, BlockPos pos) {
            // Aim below the intact spawner, across the expected initial head height.
            var eye = Vec3.atBottomCenterOf(pos).add(0, p.getEyeHeight(), 0);
            var end = Vec3.atBottomCenterOf(spawner).add(0, -.25, 0);
            return level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        }

        BlockPos approach(ServerPlayer p, ServerLevel level) {
            // Check both starts before choosing the requested side. Equal elevation, mirrored horizontal offsets.
            for (int[] offset : new int[][]{{6, 15}, {7, 15}, {4, 18}, {4, 17}}) {
                var open = spawner.offset(-offset[0], -2, -offset[1]);
                var hedge = spawner.offset(offset[0], -2, -offset[1]);
                if (!canStand(level, open) || !canStand(level, hedge)) continue;
                if (trace(level, p, open).getType() != HitResult.Type.MISS) continue;
                var blocked = trace(level, p, hedge);
                if (blocked.getType() != HitResult.Type.BLOCK) continue;
                var block = level.getBlockState(blocked.getBlockPos()).getBlock();
                var id = BuiltInRegistries.BLOCK.getKey(block);
                if (!id.equals(twilight("twilight_oak_leaves")) && !id.equals(twilight("twilight_oak_log"))) continue;
                int logs = 0, leaves = 0, footprint = 1;
                for (var pos : BlockPos.betweenClosed(spawner.offset(-21, -2, -21), spawner.offset(21, 1, 21))) {
                    var state = level.getBlockState(pos);
                    int kind = state.isAir() ? 0 : state.is(net.minecraft.tags.BlockTags.LOGS) ? 1
                            : state.is(net.minecraft.tags.BlockTags.LEAVES) ? 2 : 0;
                    if (kind == 1) logs++;
                    if (kind == 2) leaves++;
                    footprint = 31 * footprint + kind;
                }
                System.out.println("FIELD_COURT path=" + court + " open=" + open + " hedge=" + hedge
                        + " radius=" + Math.hypot(offset[0], offset[1]) + " obstruction=" + id
                        + " at=" + blocked.getBlockPos() + " logs=" + logs + " leaves=" + leaves
                        + " layout=" + Integer.toHexString(footprint));
                return court.equals("open") ? open : hedge;
            }
            throw new IllegalStateException("No matched open and leaf-obstructed starts at " + spawner);
        }

        void begin(ServerPlayer p) {
            started = net.minecraft.Util.getMillis();
            previousMagazine = role.equals("gun") ? magazine(p) : 0;
            boolean atSpawn = clear(p, boss.getBoundingBox().getCenter());
            System.out.println("FIELD_APPROACH path=" + court + " player=" + p.position()
                    + " target=" + boss.position() + " centerVisible=" + atSpawn + " magazine=" + previousMagazine);
            frame = "approach-" + court;
        }

        private int magazine(ServerPlayer p) {
            var stack = p.getInventory().getItem(GUN_SLOT);
            return IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack);
        }

        void observe(ServerPlayer p) {
            ++samples;
            if (samples == 1 || hadSight != sight) {
                ++transitions;
                System.out.println("FIELD_SIGHT t=" + time + " clear=" + sight + " distance=" + p.distanceTo(boss));
                hadSight = sight;
            }
            if (sight && firstVisible < 0) firstVisible = time;
            if (p.hasLineOfSight(boss)) eyeSight++;
            if (p.distanceTo(boss) <= 18) within18++;
            if (p.canInteractWithEntity(boss, 0)) bodyReach++;
            // Use the same outline clipping, visible-part checks and interaction distance as the server attack.
            boolean onRay = false;
            if (BladeAttackExecutor.pick(p) instanceof EntityHitResult hit) {
                var target = hit.getEntity();
                if (BossPressure.ownerOfHit(target) == boss && target.isAlive() && target.isAttackable()
                        && p.hasLineOfSight(target) && p.canInteractWithEntity(target, 0)
                        && p.level().getWorldBorder().isWithinBounds(target.blockPosition())) {
                    onRay = true;
                    ++ray;
                    if (target != boss) ++rayParts;
                }
            }
            boolean available = sight && !heal && p.getInventory().selected == GUN_SLOT && !p.isUsingItem();
            if (role.equals("gun")) {
                int rounds = magazine(p);
                boolean loading = IGunOperator.fromLivingEntity(p).getSynReloadState().getStateType().isReloading();
                if (loading) ++reloading;
                if (rounds == 0) ++empty;
                if (rounds > previousMagazine) {
                    ++feeds;
                    betweenMagazines = true;
                    reload("feed");
                }
                previousMagazine = rounds;
                if (available && !loading && rounds > 0) readySight++;
            } else if (available && onRay) readySight++;
        }

        void fire() {
            long now = net.minecraft.Util.getMillis();
            System.out.println("FIELD_CADENCE t=" + time + " n=" + fired + " gap="
                    + (previousShot < 0 ? -1 : time - previousShot)
                    + " ms=" + (previousShot < 0 ? -1 : now - previousMillis) + " fed=" + betweenMagazines);
            previousShot = time;
            previousMillis = now;
            betweenMagazines = false;
        }

        void reload(String event) {
            if (event.equals("start")) reloadStarts++;
            if (event.equals("finish")) reloadEnds++;
            System.out.println("FIELD_MAGAZINE t=" + time + " event=" + event + " shots=" + fired
                    + " loaded=" + magazine(player) + " elapsedMs=" + (net.minecraft.Util.getMillis() - started));
        }

        void hit(DamageSource source) {
            if (firstHit < 0) firstHit = time;
            lastHit = time;
            if (role.equals("gun")) {
                // One TaCZ bullet can cause separate armor and penetration damage events.
                Integer ordinal = bulletIds.get(source.getDirectEntity());
                if (ordinal != null) damagingBullets.add(ordinal);
                else ++unknownSource;
            }
        }

        void report() {
            System.out.println("FIELD_CONTACT path=" + court + " role=" + role + " samples=" + samples
                    + " visible=" + visible + " eyeSight=" + eyeSight + " transitions=" + transitions
                    + " firstVisible=" + firstVisible + " within18=" + within18 + " bodyReach=" + bodyReach
                    + " onRay=" + ray + " rayParts=" + rayParts + " readySight=" + readySight
                    + " firstHit=" + firstHit + " lastHit=" + lastHit + " magEmpty=" + empty
                    + " loading=" + reloading + " reloadStarts=" + reloadStarts
                    + " feeds=" + feeds + " reloadEnds=" + reloadEnds
                    + " positiveBullets=" + damagingBullets.size() + " unmapped=" + unknownSource
                    + " elapsedMs=" + (started == 0 ? 0 : net.minecraft.Util.getMillis() - started));
            if (role.equals("gun")) System.out.println("FIELD_DAMAGING_BULLETS " + damagingBullets);
        }
    }

    private void fire(GunFirePostEvent event) {
        if (player != null && event.getShooter() == player && combat) {
            System.out.println("FIELD_GUN t=" + time + " shot=" + ++fired);
            if (sample != null) sample.fire();
        }
    }

    private void shot(EntityJoinLevelEvent event) {
        if (player != null && !event.getLevel().isClientSide()
                && event.getEntity() instanceof Projectile projectile && projectile.getOwner() == player) {
            if (!combat) {
                if (state == 7) {
                    ++afterDeath;
                    System.out.println("FIELD_LATE_RELEASE t=" + time + " count=" + afterDeath
                            + " kind=" + projectile.getClass().getSimpleName());
                }
                return;
            }
            projectiles++;
            if (sample != null) sample.bulletIds.put(projectile, projectiles);
            System.out.println("FIELD_PROJECTILE t=" + time + " count=" + projectiles + " gap=" + (time - lastShot)
                    + " kind=" + projectile.getClass().getSimpleName() + " mouth=" + mouth);
            lastShot = time;
        }
    }

    private void impact(ProjectileImpactEvent event) {
        if (combat && !event.getProjectile().level().isClientSide() && event.getProjectile().getOwner() == player) {
            impacts++;
            var hit = event.getRayTraceResult();
            System.out.println("FIELD_IMPACT t=" + time + " count=" + impacts + " kind="
                    + (hit instanceof EntityHitResult e ? e.getEntity().getClass().getSimpleName() : hit.getType()));
        }
    }

    private void attack(AttackEntityEvent event) {
        if (!combat || event.getEntity() != player || !role.equals("blade")) return;
        var part = event.getTarget();
        if (!(part instanceof net.neoforged.neoforge.entity.PartEntity<?> segment) || segment.getParent() != boss) return;
        ++bladeParts;
        boolean near = player.canInteractWithEntity(boss, 0)
                && part.getBoundingBox().inflate(1, .25, 1).intersects(boss.getBoundingBox());
        if (near) ++bladeOverlap;
        System.out.println("FIELD_PART t=" + time + " part=" + part.getClass().getSimpleName()
                + " nearParent=" + near + " range=" + player.distanceTo(boss));
    }

    private void incoming(LivingIncomingDamageEvent event) {
        if (combat && event.getEntity() == boss && event.getSource().getEntity() == player) {
            incoming++;
            beforeImpact.put(event.getSource(), boss.getHealth());
        }
    }

    private void damage(LivingDamageEvent.Post event) {
        if (!combat || event.getEntity().level().isClientSide()) return;
        if (event.getEntity() == player && event.getNewDamage() > 0) {
            ++playerHits;
            playerDamage += event.getNewDamage();
            System.out.println("FIELD_TAKEN t=" + time + " hp=" + player.getHealth() + " damage=" + event.getNewDamage()
                    + " source=" + event.getSource().getMsgId());
        } else if (event.getEntity() == boss && event.getSource().getEntity() == player && event.getNewDamage() > 0) {
            ++hits;
            if (sample != null) sample.hit(event.getSource());
            if (role.equals("blade") && event.getSource().getDirectEntity() == player) {
                // A vanilla sweep reuses the primary attack's exact DamageSource instance.
                Float initial = bladeSources.put(event.getSource(), event.getNewDamage());
                if (initial != null) {
                    ++bladeDuplicates;
                    ++repeats;
                    System.out.println("FIELD_DUPLICATE_BLADE t=" + time + " first=" + initial
                            + " repeated=" + event.getNewDamage() + " hp=" + boss.getHealth());
                }
            }
            bossDamage += event.getNewDamage();
            Float before = beforeImpact.remove(event.getSource());
            if (before == null) unpaired++;
            else healthLoss += Math.max(0, before - boss.getHealth());
            System.out.println("FIELD_HIT t=" + time + " hp=" + boss.getHealth() + " damage=" + event.getNewDamage()
                    + " source=" + event.getSource().getMsgId() + " previous=" + before);
        }
    }

    private Entity target(ServerPlayer p) {
        if (!(boss instanceof Hydra hydra)) return boss;
        HydraHead best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (var part : hydra.hc) {
            if (!part.isActive() || part.isDead()) continue;
            var head = part.headEntity;
            if (head.distanceToSqr(hydra) > 32 * 32) continue;
            double score = (clear(p, head.getBoundingBox().getCenter()) ? 80 : 0)
                    + 30 * head.getMouthOpen() - p.distanceTo(head);
            if (score > bestScore) {
                best = head;
                bestScore = score;
            }
        }
        return best == null ? boss : best;
    }

    private String phase() {
        if (boss instanceof Lich lich) {
            return "phase-" + lich.getPhase() + "-shield-" + lich.getShieldStrength()
                    + "-summons-" + lich.getMinionsToSummon();
        }
        if (boss instanceof Hydra hydra) {
            int heads = 0;
            for (var head : hydra.hc) if (head.isActive() && !head.isDead()) ++heads;
            return "heads-" + heads;
        }
        return boss.getHealth() > boss.getMaxHealth() / 2 ? "opening" : "below-half";
    }

    private void fight(ServerPlayer p) {
        var victim = target(p);
        reflect = boss instanceof Lich lich && lich.getShieldStrength() > 0 && !role.equals("staff");
        mouth = victim instanceof HydraHead head && head.getMouthOpen() > 0.5;
        double d = p.distanceTo(victim);
        Vec3 point = victim.getBoundingBox().getCenter();
        if (role.equals("bow") && !reflect) {
            point = point.add(victim.getDeltaMovement().scale(Math.min(d / 3, 4))).add(0, .0025 * d * d, 0);
        }
        aim = point;
        p.lookAt(EntityAnchorArgument.Anchor.EYES, point);
        sight = (!(boss instanceof Hydra) || victim instanceof HydraHead)
                && clear(p, point) && (!role.equals("staff") || d <= 15.9 + tier);
        if (sight) visible++;
        if (sight && d < 3.0 + victim.getBbWidth() / 2) close++;
        forward = (role.equals("blade") && d > 2.25) || d > 17;
        backward = false;
        left = !sight && time % 50 < 25;
        right = !sight && !left;
        if (quest == Expedition.LICH) {
            // Track the tower centre with normal directional inputs. The stairwell has a fatal drop.
            var inward = spawner.getCenter().subtract(p.position()).multiply(1, 0, 1);
            if (inward.length() > 3.75) {
                var look = point.subtract(p.getEyePosition()).multiply(1, 0, 1).normalize();
                var direction = inward.normalize();
                double ahead = look.dot(direction);
                double sideways = look.x * direction.z - look.z * direction.x;
                forward = ahead > 0.4;
                backward = ahead < -0.4;
                right = sideways > 0.4;
                left = sideways < -0.4;
            }
        }
        int apples = p.getInventory().countItem(Items.GOLDEN_APPLE);
        if (heal && apples < 4 - heals) {
            heal = false;
            heals = 4 - apples;
            System.out.println("FIELD_HEAL t=" + time + " consumed=" + heals + " hp=" + p.getHealth());
        }
        if (!heal && p.getHealth() < 10 && apples > 0 && !p.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION))
            heal = true;
        if (sample != null) sample.observe(p);
        String status = phase();
        if (!lastPhase.equals(status)) {
            lastPhase = status;
            System.out.println("FIELD_PHASE t=" + time + " " + status + " hp=" + boss.getHealth());
            frame = time + "-" + status;
        }
        int cost = spent(p);
        if (spent != cost) {
            System.out.println("FIELD_SPENT t=" + time + " total=" + cost + " elapsed=" + (time - lastUse)
                    + " hp=" + boss.getHealth() + " range=" + d + " player=" + p.getHealth() + " mouth=" + mouth);
            spent = cost;
            lastUse = time;
        }
        if (time % 100 == 0) System.out.println("FIELD_POS t=" + time + " hp=" + boss.getHealth() + " range=" + d
                + " sight=" + sight + " player=" + p.blockPosition() + " target=" + victim.blockPosition());
        if (time == 16 || time == 40 || time % 120 == 0) frame = "battle-" + time;
    }

    private void summary(String status) {
        if (sample != null) sample.report();
        System.out.println("FIELD_RESULT boss=" + name + " role=" + role + " tier=" + tier + " status=" + status
                + " ticks=" + (endTicks == 0 ? time : endTicks) + " hits=" + hits + " damage=" + bossDamage
                + " taken=" + playerDamage + " injuries=" + playerHits + " initial=" + startHealth
                + " player=" + (player == null ? "-" : player.getHealth()) + " bossHp=" + (boss == null ? "-" : boss.getHealth())
                + " spent=" + spent + " heals=" + heals + " visible=" + visible + " close=" + close
                + " projectiles=" + projectiles + " impacts=" + impacts + " gunShots=" + fired
                + " incoming=" + incoming + " healthLoss=" + healthLoss + " unpaired=" + unpaired
                + " bladeParts=" + bladeParts + " nearParent=" + bladeOverlap + " duplicateBlade=" + bladeDuplicates);
    }

    private void openReward(ServerPlayer p) {
        var level = p.serverLevel();
        var item = ingredient("meef_stroganoff").getItem();
        require(reward != null, "no natural reward location");
        var pos = reward;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            var next = pos.relative(direction);
            if (!canStand(level, next)) continue;
            p.teleportTo(level, next.getX() + .5, next.getY(), next.getZ() + .5, Set.of(), 0, 0);
            break;
        }
        require(p.distanceToSqr(pos.getCenter()) < 20, "reward out of reach " + pos);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, pos.getCenter());
        var clicked = new BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
        var result = p.gameMode.useItemOn(p, level, p.getMainHandItem(), InteractionHand.MAIN_HAND, clicked);
        require(result.consumesAction() && p.containerMenu != p.inventoryMenu, "natural chest failed at " + pos);
        var menu = p.containerMenu;
        for (int slot = 0; slot < menu.slots.size(); ++slot) {
            var entry = menu.getSlot(slot);
            if (entry.container != p.getInventory() && entry.getItem().is(item)) {
                rewardSlot = slot;
                break;
            }
        }
        require(rewardSlot >= 0, "no natural meal in chest");
        System.out.println("FIELD_CHEST at=" + pos + " slot=" + rewardSlot + " item=" + menu.getSlot(rewardSlot).getItem());
    }

    private void step(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (!launched || done || !server.getWorldData().getLevelName().equals(world) || server.getPlayerCount() == 0) return;
        var p = server.getPlayerList().getPlayers().getFirst();
        player = p;
        try {
            update(p);
        } catch (Throwable error) {
            combat = false;
            summary("failed");
            System.out.println("FIELD_FAIL stage=" + state + " t=" + time + " " + error);
            error.printStackTrace();
            done = true;
        }
    }

    private void update(ServerPlayer p) {
        var level = p.serverLevel();
        // An incoming hit may be rejected by the boss and never emit a post-damage event.
        beforeImpact.clear();
        bladeSources.clear();
        require(++ticks < 3900 && p.isAlive(), "timeout or death");
        time++;
        switch (state) {
            case 0 -> {
                if (time < 65) return;
                require(!quest.completed(p) && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "fresh player");
                pool(p);
                advance();
            }
            case 1 -> {
                var id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(POOL).getBlock());
                require(time < 300, "unlit pool " + id);
                if (!id.getPath().contains("portal")) return;
                System.out.println("FIELD_PORTAL " + id);
                frame = "portal";
                advance();
            }
            case 2 -> {
                if (time == 25) p.teleportTo(level, 1, 90.55, 1, Set.of(), 0, 0);
                require(time < 320, "portal transfer");
                if (!level.dimension().location().equals(twilight("twilight_forest"))) return;
                System.out.println("FIELD_CROSSED " + p.blockPosition());
                advance();
            }
            case 3 -> {
                if (time == 35) makeMap(p);
                if (time == 55) frame = "map";
                if (time == 62 && quest != Expedition.NAGA) p.getInventory().setItem(5, ingredient("naga_scale"));
                if (time == 72 && tier > 3) p.getInventory().setItem(6, ingredient("twilight_scepter"));
                if (time < 100) return;
                if (quest != Expedition.NAGA) {
                    require(progress(p, "progress_naga"), "scale progression");
                    if (tier > 3) require(progress(p, "progress_lich"), "scepter progression");
                    System.out.println("FIELD_ASSIST supplied=naga_scale" + (tier > 3 ? ",twilight_scepter" : ""));
                }
                if (quest == Expedition.HYDRA) {
                    p.getInventory().setItem(FOOD_SLOT, ingredient("meef_stroganoff"));
                    p.getFoodData().setFoodLevel(18);
                    p.containerMenu.broadcastChanges();
                    eat = true;
                    System.out.println("FIELD_ASSIST supplied=meef_stroganoff hunger=18");
                }
                advance();
            }
            case 31 -> {
                if (time < 24) return;
                String required = switch (quest) {
                    case LICH -> "progress_naga";
                    case MINOSHROOM -> "progress_lich";
                    case HYDRA -> "progress_labyrinth";
                    default -> throw new AssertionError(quest);
                };
                require(!quest.completed(p) && progress(p, required), "missing previous step " + required);
                if (time == 24)
                    System.out.println("FIELD_CHAIN gate=" + required + " source=previous-fight hp=" + p.getHealth());
                if (p.getHealth() < 17 && time < 220) {
                    if (!p.isUsingItem() && !eat) {
                        p.getInventory().setItem(FOOD_SLOT, PotionContents.createItemStack(Items.POTION, Potions.STRONG_HEALING));
                        p.containerMenu.broadcastChanges();
                        System.out.println("FIELD_CHAIN supplied=strong_healing");
                        eat = true;
                    }
                    if (p.getInventory().getItem(FOOD_SLOT).is(Items.GLASS_BOTTLE)) eat = false;
                    return;
                }
                eat = false;
                state = 4;
                time = 0;
            }
            case 4 -> {
                require(time < 240, "labyrinth progression");
                if (quest == Expedition.HYDRA && !progress(p, "progress_labyrinth")) return;
                eat = false;
                if (quest == Expedition.HYDRA && stageIndex == 0) System.out.println("FIELD_STEW consumed=1 progress_labyrinth=1");
                var vision = p.getEffect(MobEffects.NIGHT_VISION);
                reuseNightVision = vision != null && vision.getDuration() > 2500;
                if (!reuseNightVision) {
                    p.getInventory().setItem(FOOD_SLOT, PotionContents.createItemStack(Items.POTION, Potions.NIGHT_VISION));
                    p.containerMenu.broadcastChanges();
                    eat = true;
                }
                state = 20;
                time = 0;
            }
            case 20 -> {
                require(time < 145, "night vision drink failed");
                if (!reuseNightVision && !p.getInventory().getItem(FOOD_SLOT).is(Items.GLASS_BOTTLE)) return;
                if (!p.hasEffect(MobEffects.NIGHT_VISION)) return;
                System.out.println("FIELD_NIGHT_VISION consumed=" + (reuseNightVision ? 0 : 1));
                if (quest == Expedition.HYDRA) {
                    p.getInventory().setItem(FOOD_SLOT, PotionContents.createItemStack(Items.POTION, Potions.FIRE_RESISTANCE));
                    p.containerMenu.broadcastChanges();
                    eat = true;
                }
                advance();
            }
            case 21 -> {
                if (quest == Expedition.HYDRA) {
                    require(time < 145, "fire resistance drink failed");
                    if (!p.getInventory().getItem(FOOD_SLOT).is(Items.GLASS_BOTTLE)) return;
                    if (!p.hasEffect(MobEffects.FIRE_RESISTANCE)) return;
                    System.out.println("FIELD_FIRE_RESISTANCE consumed=1");
                }
                eat = false;
                state = 22;
                time = 0;
            }
            case 22 -> {
                if (time < 8) return;
                spawner = locate(level, p.blockPosition());
                var at = landing(p);
                System.out.println("FIELD_LANDING " + at);
                equip(p);
                p.teleportTo(level, at.getX() + .5, at.getY(), at.getZ() + .5, Set.of(), 0, 0);
                p.lookAt(EntityAnchorArgument.Anchor.EYES, spawner.getCenter());
                state = 5;
                time = 0;
            }
            case 5 -> {
                require(time < 300, "natural spawner did not activate");
                var list = level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(65),
                        e -> Expedition.identify(e) == quest);
                if (list.isEmpty()) return;
                boss = list.getFirst();
                if (boss instanceof Minoshroom minoshroom) reward = EntityUtil.bossChestLocation(minoshroom);
                startHealth = p.getHealth();
                require(!(boss instanceof net.minecraft.world.entity.Mob mob) || !mob.isNoAi(), "no AI");
                require(boss.getHealth() == boss.getMaxHealth(), "boss already damaged");
                System.out.println("FIELD_START hp=" + boss.getHealth() + " player=" + startHealth
                        + " spawn=" + boss.blockPosition() + " delay=" + time
                        + " ai=1 apples=" + p.getInventory().countItem(Items.GOLDEN_APPLE)
                        + " effects=" + p.getActiveEffects());
                advance();
                if (sample != null) sample.begin(p);
                combat = true;
            }
            case 6 -> {
                if (boss.isAlive()) {
                    require(time < 2400, "combat time limit");
                    fight(p);
                    return;
                }
                combat = false;
                spent = spent(p);
                endTicks = time;
                frame = "victory";
                summary("defeated");
                require(hits > 0, "no real player hits recorded");
                advance();
            }
            case 7 -> {
                if (time == 30) {
                    System.out.println("FIELD_SETTLED boss=" + name + " role=" + role + " before=" + spent
                            + " final=" + spent(p) + " lateShots=" + afterDeath
                            + " apples=" + p.getInventory().countItem(Items.GOLDEN_APPLE));
                    frame = "settled";
                }
                if (time < (quest == Expedition.NAGA ? 100 : 60)) return;
                require(quest.completed(p), "personal record");
                ExpeditionMastery.check(p, boss, p.getInventory().getItem(0), name, role);
                var file = ServerQuestFile.INSTANCE;
                require(file.getTeamData(p).orElseThrow().isCompleted(file.getQuest(questId)), "FTB quest");
                if (quest == Expedition.NAGA) require(progress(p, "progress_naga"), "Twilight naga advancement");
                if (quest == Expedition.LICH) require(progress(p, "progress_lich"), "Twilight lich advancement");
                if (quest == Expedition.HYDRA) require(progress(p, "progress_hydra"), "Twilight hydra advancement");
                if (quest != Expedition.MINOSHROOM) {
                    pass();
                    return;
                }
                require(time < 235, "no loot at " + reward + " block=" + level.getBlockState(reward));
                if (!boss.isRemoved() || !(level.getBlockEntity(reward) instanceof net.minecraft.world.Container)) return;
                require(!progress(p, "progress_labyrinth"), "meal already counted");
                openReward(p);
                advance();
            }
            case 8 -> {
                if (time == 14) frame = "chest";
                if (time < 24) return;
                var item = ingredient("meef_stroganoff").getItem();
                p.containerMenu.clicked(rewardSlot, 0, ClickType.QUICK_MOVE, p);
                p.closeContainer();
                var inv = p.getInventory();
                stewCount = inv.countItem(item);
                require(stewCount > 0, "no meal retrieved");
                int index = inv.findSlotMatchingItem(item.getDefaultInstance());
                require(index >= 0, "meal unavailable");
                var stack = inv.getItem(index);
                inv.setItem(index, inv.getItem(FOOD_SLOT));
                inv.setItem(FOOD_SLOT, stack);
                if (!p.getFoodData().needsFood()) p.getFoodData().setFoodLevel(18);
                p.containerMenu.broadcastChanges();
                eat = true;
                advance();
            }
            case 9 -> {
                if (time == 20) frame = "meal";
                if (time % 40 == 0) System.out.println("FIELD_MEAL t=" + time + " held=" + p.getMainHandItem()
                        + " menu=" + p.containerMenu.getClass().getSimpleName() + " using=" + p.isUsingItem());
                require(time < 180, "meal did not unlock progression");
                if (!progress(p, "progress_labyrinth")) return;
                eat = false;
                require(p.getInventory().countItem(ingredient("meef_stroganoff").getItem()) == stewCount - 1,
                        "meal not consumed");
                System.out.println("FIELD_STEW consumed=1 source=natural progress_labyrinth=1");
                frame = "labyrinth";
                advance();
            }
            case 10 -> { if (time > 25) pass(); }
        }
    }

    private void pass() {
        boolean last = stageIndex + 1 == route.length;
        if (last) require(repeats == 0, "same blade strike damaged one boss more than once");
        System.out.println((last ? "FIELD_PASS" : "FIELD_LEG") + " boss=" + name + " role=" + role
                + " portal=1 spawner=1 full=1 personal=1 ftb=1"
                + " quest=" + Long.toHexString(questId) + " ticks=" + endTicks);
        if (last) {
            done = true;
        } else {
            prepare(stageIndex + 1);
            state = 31;
        }
    }
}
