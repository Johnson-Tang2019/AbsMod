package test.local.absfield.expedition;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.event.common.GunFinishReloadEvent;
import com.tacz.guns.api.event.common.GunFirePostEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.util.DefaultGunAttachments;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** A fresh, isolated Survival run. Native structures, altars, AI, combat and quest rewards. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class CataclysmField {
    private enum Route {
        MONSTROSITY(Expedition.NETHERITE_MONSTROSITY, Level.NETHER, "soul_black_smith", "monstrous_eye", "", 0x56D0715C1100003EL),
        IGNIS(Expedition.IGNIS, Level.NETHER, "burning_arena", "flame_eye", "altar_of_fire", 0x56D0715C1100003FL),
        LEVIATHAN(Expedition.THE_LEVIATHAN, Level.OVERWORLD, "sunken_city", "abyss_eye", "altar_of_abyss", 0x56D0715C11000040L),
        ENDER_GUARDIAN(Expedition.ENDER_GUARDIAN, Level.END, "ruined_citadel", "void_eye", "altar_of_void", 0x56D0715C11000041L);

        final Expedition target;
        final ResourceKey<Level> dimension;
        final String structure, eye, altar;
        final long task;

        Route(Expedition target, ResourceKey<Level> dimension, String structure, String eye, String altar, long task) {
            this.target = target;
            this.dimension = dimension;
            this.structure = structure;
            this.eye = eye;
            this.altar = altar;
            this.task = task;
        }
    }

    private final String world = System.getProperty("absmod.cataclysmField", "");
    private final String role = System.getProperty("absmod.fieldRole", "bow");
    private final String name = System.getProperty("absmod.fieldBoss", "monstrosity");
    private final Route route = Route.valueOf(name.toUpperCase(java.util.Locale.ROOT));
    private final int tier = route.target.suggestedTier();
    private final long seed = Long.getLong("absmod.fieldSeed", 314159L);
    private final int protection = Integer.getInteger("absmod.fieldProtection", 4);
    private final int reserveStacks = 8;
    private final int apples = 4;
    private boolean launched;
    private volatile boolean done, combat, approach, withdraw, inSight, sidestep, eating, evading;
    private int consumedApples;
    private volatile String frame;
    private volatile int provision;
    private int startedProvision;
    private volatile ItemStack ration;
    private int ticks, state, time, battleTicks, spentUnits, startAmmo, fired, incoming, lastReload = -50;
    private int lastHealthBucket = 5, targetTicks, sightTicks, counterHits, playerHits;
    private volatile int reloads, tacticalRequests, localShots;
    private int previousMagazine = -1, unchangedTicks;
    private boolean returningToForge;
    private record ForgeStep(BlockPos next, boolean hold) {}
    private volatile ForgeStep forgeStep;
    private int nextForgeSearch;
    private int emptyTicks, reloadStarts, reloadCompletions;
    private int buttons, dry, approachTicks, attacksReceived, contactTicks, idleTicks, blindedTicks;
    private volatile int bladeBlocked, bladeUsing, bladeUnfocused, bladePressed;
    private float startHealth, lowestHp, damageTaken, damageGiven;
    private String lastPhase = "";
    private BlockPos site, entry;
    private Mob boss;
    private ServerPlayer player;
    private ItemStack weapon;

    public CataclysmField() {
        if (world.isEmpty()) return;
        require(Set.of("blade", "bow", "staff", "gun").contains(role), "invalid role");
        require(world.matches("absmod-cataclysm-[0-9]+"), "fresh world required");
        NeoForge.EVENT_BUS.addListener(this::client);
        NeoForge.EVENT_BUS.addListener(this::step);
        NeoForge.EVENT_BUS.addListener(this::damage);
        NeoForge.EVENT_BUS.addListener(this::incomingAttack);
        if (role.equals("gun")) {
            NeoForge.EVENT_BUS.addListener((GunFirePostEvent event) -> {
                if (combat && event.getShooter() == player) {
                    fired++;
                    System.out.println("CAT_SHOT tick=" + time + " ordinal=" + fired);
                }
            });
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, GunReloadEvent.class, event -> {
                if (combat && event.getEntity() == player && !event.isCanceled()) {
                    reloadStarts++;
                    System.out.println("CAT_RELOAD tick=" + time + " start=" + reloadStarts);
                }
            });
            NeoForge.EVENT_BUS.addListener((GunFinishReloadEvent event) -> {
                if (combat && event.getEntity() == player) {
                    reloadCompletions++;
                    System.out.println("CAT_RELOAD tick=" + time + " completed=" + reloadCompletions);
                }
            });
        }
    }

    private static void require(boolean test, String why) {
        if (!test) throw new IllegalStateException(why);
    }

    private static ResourceLocation cat(String id) {
        return ResourceLocation.fromNamespaceAndPath("cataclysm", id);
    }

    private static ItemStack item(String id) {
        var key = id.startsWith("c/") ? cat(id.substring(2)) : ResourceLocation.withDefaultNamespace(id);
        return BuiltInRegistries.ITEM.getOptional(key).orElseThrow(() -> new IllegalArgumentException(id)).getDefaultInstance();
    }

    private void client(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done) {
            release(mc);
            mc.stop();
            return;
        }
        if (!launched && mc.screen instanceof TitleScreen) {
            require(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "world already exists");
            launched = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.hideGui = false;
            mc.options.framerateLimit().set(36);
            mc.options.renderDistance().set(4);
            mc.getWindow().setWindowed(1056, 708);
            mc.createWorldOpenFlows().createFreshLevel(world,
                    new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.EASY, false,
                            new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(seed, true, false),
                    lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)
                            .value().createWorldDimensions(), new TitleScreen());
        }
        if (mc.level == null || mc.player == null || mc.gameMode == null || mc.getOverlay() != null) return;
        var provisionStack = ration;
        if (provisionStack != null && mc.screen == null) {
            release(mc);
            var held = mc.player.getOffhandItem();
            if (ItemStack.isSameItemSameComponents(held, provisionStack)) {
                if (startedProvision != provision) {
                    if (mc.player.isUsingItem()) mc.gameMode.releaseUsingItem(mc.player);
                    mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND);
                    startedProvision = provision;
                }
                mc.options.keyUse.setDown(true);
            }
        } else if (combat && mc.screen == null) {
            if (startedProvision != 0) {
                mc.options.keyUse.setDown(false);
                if (mc.player.isUsingItem()) mc.gameMode.releaseUsingItem(mc.player);
                startedProvision = 0;
            }
            ++buttons;
            if (eating) release(mc);
            else fight(mc);
        } else if (evading && mc.screen == null) {
            // Lingering magic can outlast the Leviathan. Keep swimming without attacking.
            release(mc);
            mc.options.keyJump.setDown(mc.player.isInWater());
            mc.options.keyRight.setDown(!mc.player.horizontalCollision);
            mc.options.keyDown.setDown(true);
        } else if (buttons > 0 || startedProvision != 0) {
            release(mc);
            buttons = 0;
            startedProvision = 0;
        }
        String photo = frame;
        if (photo != null && (mc.screen == null || !mc.player.isAlive())) {
            frame = null;
            Screenshot.grab(mc.gameDirectory, world + "-" + name + "-" + role + "-" + photo + ".png",
                    mc.getMainRenderTarget(), ignored -> {});
            System.out.println("CAT_PHOTO " + photo);
        }
    }

    private void fight(Minecraft mc) {
        var p = mc.player;
        var stack = p.getMainHandItem();
        mc.options.keyUp.setDown(approach);
        mc.options.keyDown.setDown(withdraw);
        mc.options.keyLeft.setDown(sidestep && buttons % 100 < 50);
        mc.options.keyRight.setDown(sidestep && buttons % 100 >= 50);
        mc.options.keyJump.setDown(p.isInLava() || (p.horizontalCollision && approach && !p.isInWater()));
        if (route == Route.MONSTROSITY && role.equals("gun")) {
            // Stop backing over the furnace rim. If knocked into a lava chute, swim off its wall.
            var stepToSight = forgeStep;
            if (stepToSight != null) {
                Vec3 direction = stepToSight.next().getBottomCenter().subtract(p.position()).multiply(1, 0, 1);
                Vec3 forward = p.getLookAngle().multiply(1, 0, 1).normalize();
                Vec3 left = new Vec3(forward.z, 0, -forward.x);
                boolean moving = !stepToSight.hold() && direction.lengthSqr() > .04;
                Vec3 input = moving ? direction.normalize() : Vec3.ZERO;
                mc.options.keyUp.setDown(input.dot(forward) > .38);
                mc.options.keyDown.setDown(input.dot(forward) < -.38);
                mc.options.keyLeft.setDown(input.dot(left) > .38);
                mc.options.keyRight.setDown(input.dot(left) < -.38);
                mc.options.keyJump.setDown(moving && (p.horizontalCollision || stepToSight.next().getY() > p.getY() + .4));
            } else if (p.isInLava() && !inSight) {
                int step = buttons % 80;
                mc.options.keyUp.setDown(step < 24);
                mc.options.keyRight.setDown(step >= 24 && step < 44);
                mc.options.keyDown.setDown(step >= 44 && step < 60);
                mc.options.keyLeft.setDown(step >= 60);
            } else steerOnForgeFloor(mc);
        }
        switch (role) {
            case "bow" -> {
                boolean release = p.isUsingItem() && p.getTicksUsingItem() >= 22 && inSight;
                mc.options.keyUse.setDown(!release);
                if (release) {
                    mc.gameMode.releaseUsingItem(p);
                    fired++;
                }
            }
            case "staff" -> {
                if (inSight && !p.getCooldowns().isOnCooldown(stack.getItem())) {
                    mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                    fired++;
                }
            }
            case "blade" -> {
                boolean blocked = !inSight || mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK;
                mc.options.keyAttack.setDown(!blocked && buttons % 24 != 0);
                if (blocked) bladeBlocked++;
                if (mc.options.keyUse.isDown() || p.isUsingItem()) bladeUsing++;
                if (!mc.isWindowActive()) bladeUnfocused++;
                if (mc.options.keyAttack.isDown()) bladePressed++;
                if (buttons % 120 == 0) System.out.println("CAT_INPUT ticks=" + buttons + " block=" + bladeBlocked
                        + " using=" + bladeUsing + " unfocused=" + bladeUnfocused + " pressed=" + bladePressed);
            }
            case "gun" -> {
                var gun = IGun.getIGunOrNull(stack);
                if (gun == null) return;
                var operator = IClientPlayerGunOperator.fromLocalPlayer(p);
                var synced = IGunOperator.fromLivingEntity(p);
                var local = operator.getDataHolder();
                var reloadState = synced.getSynReloadState().getStateType();
                int magazine = gun.getCurrentAmmoCount(stack);
                if (inSight && magazine > 0 && previousMagazine == magazine && !reloadState.isReloading()
                        && !local.clientReloadStarting && !p.isUsingItem()) unchangedTicks++;
                else unchangedTicks = 0;
                previousMagazine = magazine;
                // A stale local muzzle flash is not a server-confirmed shot. Release the trigger,
                // then make a normal tactical reload request if rounds have stopped being consumed.
                boolean stalled = unchangedTicks >= 40;
                String action = "wait";
                if (magazine == 0 || stalled) {
                    // The final shot empties the magazine before TaCZ accepts another input.
                    if ((!stalled || unchangedTicks == 50 || unchangedTicks == 80)
                            && buttons - lastReload >= 3 && operator.getClientShootCoolDown() <= 0
                            && synced.getSynShootCoolDown() <= 0 && !local.clientStateLock
                            && !local.clientReloadStarting && !reloadState.isReloading()) {
                        lastReload = buttons;
                        reloads++;
                        if (stalled) tacticalRequests++;
                        action = "reload";
                        operator.reload();
                    }
                    if (unchangedTicks > 80) unchangedTicks = 0;
                } else if (inSight) {
                    var response = operator.shoot();
                    action = response.name();
                    if (response == ShootResult.SUCCESS) localShots++;
                }
                if (buttons % 20 == 0 || action.equals("reload") || stalled && unchangedTicks % 10 == 0) {
                    System.out.println("CAT_GUN_CLIENT tick=" + buttons + " action=" + action + " ammo=" + magazine
                            + " barrel=" + gun.hasBulletInBarrel(stack) + " sight=" + inSight + " still=" + unchangedTicks
                            + " cd=" + operator.getClientShootCoolDown() + " syncedCd=" + synced.getSynShootCoolDown()
                            + " locked=" + local.clientStateLock + " recorded=" + local.isShootRecorded
                            + " pending=" + local.hasPendingShoot() + " reload=" + reloadState
                            + " keyUse=" + mc.options.keyUse.isDown() + " using=" + p.isUsingItem() + " shots=" + localShots);
                }
            }
        }
    }

    private void steerOnForgeFloor(Minecraft mc) {
        var p = mc.player;
        Vec3 forward = p.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 left = new Vec3(forward.z, 0, -forward.x);
        // The boss can chase us to the edge. Leave knockback room relative to its original
        // platform, even while airborne, without changing aim or applying velocity.
        Vec3 inward = site.getCenter().subtract(p.position()).multiply(1, 0, 1);
        double leash = returningToForge ? 6 : 8;
        returningToForge = inward.lengthSqr() > leash * leash;
        if (returningToForge) {
            int walk = 0, strafe = 0;
            double best = 0;
            for (int w = -1; w <= 1; w++) for (int s = -1; s <= 1; s++) {
                if (w == 0 && s == 0) continue;
                Vec3 direction = forward.scale(w).add(left.scale(s)).normalize();
                double score = inward.dot(direction);
                if (score <= best || p.onGround() && !supported(mc, direction)) continue;
                best = score;
                walk = w;
                strafe = s;
            }
            if (best > 0) {
                mc.options.keyUp.setDown(walk > 0);
                mc.options.keyDown.setDown(walk < 0);
                mc.options.keyLeft.setDown(strafe > 0);
                mc.options.keyRight.setDown(strafe < 0);
                mc.options.keyJump.setDown(p.isInLava() || p.horizontalCollision);
                return;
            }
        }
        if (p.onGround()) {
            if (!supported(mc, forward)) mc.options.keyUp.setDown(false);
            if (!supported(mc, forward.reverse())) mc.options.keyDown.setDown(false);
            if (!supported(mc, left)) mc.options.keyLeft.setDown(false);
            if (!supported(mc, left.reverse())) mc.options.keyRight.setDown(false);
        }
    }

    private static boolean supported(Minecraft mc, Vec3 direction) {
        for (double step : new double[]{0.8, 1.6}) {
            BlockPos feet = BlockPos.containing(mc.player.position().add(direction.scale(step)));
            if (!mc.level.getFluidState(feet).isEmpty() || !mc.level.getFluidState(feet.below()).isEmpty()) return false;
            if (!mc.level.getBlockState(feet.above()).getCollisionShape(mc.level, feet.above()).isEmpty()) return false;
            if (!mc.level.getBlockState(feet.below()).isFaceSturdy(mc.level, feet.below(), Direction.UP)
                    && !mc.level.getBlockState(feet.below(2)).isFaceSturdy(mc.level, feet.below(2), Direction.UP)) return false;
        }
        return true;
    }

    private void recoverForgeSight(Vec3 aim, boolean blinded) {
        // A charging boss can fall through the side of the hall. Returning to the upper
        // platform then hides it behind a two-block ceiling. Hold a clear firing angle.
        boolean lowerDeck = Math.min(player.getY(), boss.getY()) < entry.getY() - 3;
        if (inSight || blinded || !lowerDeck && dry < 15) {
            forgeStep = inSight && lowerDeck ? new ForgeStep(player.blockPosition(), true) : null;
            nextForgeSearch = 0;
            return;
        }
        if (forgeStep != null && forgeStep.hold()) forgeStep = null;
        if (time < nextForgeSearch || !player.onGround() && !player.isInLava()) return;
        nextForgeSearch = time + 5;
        var level = player.serverLevel();
        var origin = player.blockPosition();
        boolean fireproof = player.hasEffect(MobEffects.FIRE_RESISTANCE);
        // Only follow the boss down a ledge with a visible landing and enough health.
        int bottom = Math.max(origin.getY() - (player.getHealth() > 12 ? 8 : 2),
                Math.min(origin.getY(), boss.getBlockY()) - 1);
        record Node(BlockPos feet, BlockPos first) {}
        var queue = new ArrayDeque<Node>();
        var seen = new HashSet<BlockPos>();
        queue.add(new Node(origin, null));
        seen.add(origin);
        forgeStep = null;
        while (!queue.isEmpty() && seen.size() <= 900) {
            var pos = queue.removeFirst();
            Vec3 eyes = pos.feet().getBottomCenter().add(0, player.getEyeHeight(), 0);
            if (pos.first() != null && boss.getBoundingBox().distanceToSqr(eyes) <= 17 * 17
                    && clear(level, eyes, aim)) {
                forgeStep = new ForgeStep(pos.first(), false);
                if (time % 25 < 5) System.out.println("CAT_FORGE_ROUTE tick=" + time + " from=" + origin
                        + " next=" + pos.first() + " lookout=" + pos.feet());
                return;
            }
            for (var dir : Direction.Plane.HORIZONTAL) {
                var next = pos.feet().relative(dir);
                if (!open(level, next.above(), false)) continue;
                if (!level.getBlockState(next).getCollisionShape(level, next).isEmpty()) {
                    if (!open(level, pos.feet().above(2), false) || !open(level, next.above(2), false)) continue;
                    next = next.above();
                } else {
                    while (next.getY() > bottom && open(level, next, false)
                            && level.getBlockState(next.below()).getCollisionShape(level, next.below()).isEmpty())
                        next = next.below();
                }
                if (seen.contains(next) || !level.getBlockState(next.below()).isFaceSturdy(level, next.below(), Direction.UP))
                    continue;
                if (!open(level, next, false) && !(fireproof && level.getBlockState(next).getCollisionShape(level, next).isEmpty()))
                    continue;
                seen.add(next);
                queue.addLast(new Node(next, pos.first() == null ? next : pos.first()));
            }
        }
    }

    private static void release(Minecraft mc) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyUse.setDown(false);
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
    }

    private void damage(LivingDamageEvent.Post event) {
        if (!combat || event.getEntity().level().isClientSide()) return;
        float dealt = event.getNewDamage();
        var source = event.getSource().getEntity();
        if (event.getEntity() == player) {
            incoming++;
            damageTaken += dealt;
            if (source == boss) counterHits++;
            System.out.println("CAT_COUNTER src=" + (source == null ? "-" : source.getType())
                    + " type=" + event.getSource().getMsgId() + " hpDamage=" + dealt
                    + " health=" + player.getHealth() + " absorption=" + player.getAbsorptionAmount() + " tick=" + time);
        }
        if (event.getEntity() == boss && source == player) {
            playerHits++;
            idleTicks = 0;
            damageGiven += dealt;
            if (playerHits <= 3 || playerHits % 10 == 0 || boss.getHealth() <= 0)
                System.out.println("CAT_STRIKE n=" + playerHits + " source=" + event.getSource().getMsgId()
                        + " amount=" + dealt + " hp=" + boss.getHealth() + " tick=" + time);
        }
    }

    private void incomingAttack(LivingIncomingDamageEvent event) {
        if (!combat || event.getEntity() != player || event.getSource().getEntity() != boss) return;
        attacksReceived++;
        if (attacksReceived <= 4 || attacksReceived % 10 == 0)
            System.out.println("CAT_HOSTILE tick=" + time + " attack=" + event.getSource().getMsgId()
                    + " amountBeforeMitigation=" + event.getAmount() + " n=" + attacksReceived);
    }

    private ItemStack craft(String result, String... ingredients) {
        var menu = new CraftingMenu(65, player.getInventory(),
                ContainerLevelAccess.create(player.level(), player.blockPosition()));
        for (int i = 0; i < ingredients.length; i++) {
            if (!ingredients[i].isEmpty()) menu.getSlot(i + 1).set(item(ingredients[i]));
        }
        var out = menu.getSlot(0);
        var stack = out.remove(1);
        require(stack.is(item("c/" + result).getItem()), "craft " + result + " returned " + stack);
        out.onTake(player, stack);
        int returned = 0;
        for (int i = 1; i <= 9; i++) {
            var left = menu.getSlot(i).getItem();
            if (left.is(Items.BUCKET)) returned++;
            else require(left.isEmpty(), "unconsumed ingredient " + left);
        }
        require(returned == (result.equals("monstrous_eye") ? 4 : 0), "unexpected bucket return");
        System.out.println("CAT_CRAFT output=" + result + " returnedBuckets=" + returned);
        return stack;
    }

    private ItemStack eye() {
        return switch (route) {
            case MONSTROSITY -> craft(route.eye, "lava_bucket","netherite_scrap","lava_bucket",
                    "blackstone","ender_eye","blackstone","lava_bucket","netherite_scrap","lava_bucket");
            case IGNIS -> craft(route.eye, "blaze_powder","blaze_powder","blaze_powder",
                    "netherite_scrap","ender_eye","netherite_scrap","soul_sand","soul_sand","soul_sand");
            case LEVIATHAN -> craft(route.eye, "crying_obsidian","obsidian","crying_obsidian",
                    "obsidian","ender_eye","obsidian","crying_obsidian","obsidian","crying_obsidian");
            case ENDER_GUARDIAN -> craft(route.eye, "purpur_pillar","shulker_shell","purpur_pillar",
                    "end_stone_bricks","ender_eye","end_stone_bricks","purpur_block","shulker_shell","purpur_block");
        };
    }

    private ItemStack offering() {
        return switch (route) {
            case IGNIS -> craft("burning_ashes", "c/dying_ember","c/dying_ember","","c/dying_ember","c/dying_ember");
            case LEVIATHAN -> craft("abyssal_sacrifice", "nautilus_shell","c/athame","c/crystallized_coral",
                    "diamond_block","heart_of_the_sea","emerald_block","iron_block","amethyst_block","gold_block");
            default -> ItemStack.EMPTY;
        };
    }

    private void enchant(ItemStack stack, ResourceKey<Enchantment> key, int rank) {
        if (rank > 0) stack.enchant(player.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key), rank);
    }

    private void suit(EquipmentSlot slot, ItemStack armor) {
        require(protection >= 0 && protection <= 4, "legal protection level");
        enchant(armor, Enchantments.PROTECTION, protection);
        if (slot == EquipmentSlot.FEET) {
            enchant(armor, Enchantments.FEATHER_FALLING, 4);
            if (route == Route.LEVIATHAN) enchant(armor, Enchantments.DEPTH_STRIDER, 3);
        }
        player.setItemSlot(slot, armor);
    }

    private void prepare() {
        suit(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        suit(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        suit(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        suit(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        weapon = switch (role) {
            case "gun" -> {
                var id = Petalweaver.id("blossom_gun_stage_" + tier);
                int magazine = 22 + 2 * tier;
                var rifle = GunItemBuilder.create().setId(id).setCount(1)
                        .putAllVirtualAttachment(DefaultGunAttachments.defaults(id))
                        .setAmmoCount(magazine).setFireMode(FireMode.AUTO).build(player.registryAccess());
                for (int i = 0; i < reserveStacks; i++)
                    player.getInventory().add(AmmoItemBuilder.create().setId(Petalweaver.AMMO).setCount(64).build());
                startAmmo = ammunition(rifle, true);
                require(startAmmo >= magazine + reserveStacks * 64, "missing ammunition at start");
                yield rifle;
            }
            case "blade" -> {
                var sword = BuiltInRegistries.ITEM.getOptional(Petalweaver.id("meow_blade_stage_" + tier))
                        .orElseThrow().getDefaultInstance();
                BladeSoulService.initialize(BladeSoulStore.forInitialization(player.server), sword, player.getUUID());
                yield sword;
            }
            default -> BuiltInRegistries.ITEM.getOptional(Petalweaver.id("blossom_" + role + "_stage_" + tier))
                    .orElseThrow().getDefaultInstance();
        };
        if (role.equals("bow")) for (int i = 0; i < 3; i++) player.getInventory().add(new ItemStack(Items.ARROW, 64));
        System.out.println("CAT_LOADOUT route=" + name + " role=" + role + " tier=" + tier + " hand=" + weapon.getItem()
                + " seed=" + seed + " diamondProtection=" + protection + " feather=4 depthStrider="
                + (route == Route.LEVIATHAN ? 3 : 0) + " apples=" + apples);
    }

    private void consume(ItemStack stack) {
        require(ration == null, "previous item still in use");
        player.setItemInHand(InteractionHand.OFF_HAND, stack);
        player.inventoryMenu.broadcastFullState();
        provision++;
        ration = stack.copy();
        System.out.println("CAT_USE " + stack + " tick=" + ticks);
    }

    private int ammunition(ItemStack stack, boolean report) {
        var gun = IGun.getIGunOrNull(stack);
        require(gun != null && gun.getGunId(stack).equals(Petalweaver.id("blossom_gun_stage_" + tier)),
                "unexpected gun");
        int reserve = 0;
        for (var s : player.getInventory().items) if (s.getItem() instanceof com.tacz.guns.api.item.IAmmo)
            reserve += s.getCount();
        int magazine = gun.getCurrentAmmoCount(stack);
        int chamber = gun.hasBulletInBarrel(stack) ? 1 : 0;
        if (report) System.out.println("CAT_AMMO magazine=" + magazine + " chamber=" + chamber + " reserve=" + reserve);
        return magazine + chamber + reserve;
    }

    private int spent() {
        if (role.equals("gun")) return startAmmo - ammunition(player.getMainHandItem(), false);
        return role.equals("bow") ? 192 - player.getInventory().countItem(Items.ARROW) : weapon.getDamageValue();
    }

    private BlockPos locate(ServerLevel level) {
        var key = ResourceKey.create(Registries.STRUCTURE, cat(route.structure));
        var holder = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        var origin = new BlockPos(route == Route.ENDER_GUARDIAN ? 1200 : 0, 64, 0);
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(
                level, HolderSet.direct(holder), origin, 100, false);
        require(found != null, "no " + key);
        var center = found.getFirst();
        System.out.println("CAT_LOCATED dimension=" + level.dimension().location() + " id=" + key.location() + " center=" + center);
        var start = level.getChunkAt(center).getStartForStructure(holder.value());
        if (route == Route.MONSTROSITY) {
            require(start != null && start.isValid(), "missing jigsaw structure");
            for (var piece : start.getPieces()) {
                if (!(piece instanceof PoolElementStructurePiece jigsaw)) continue;
                String id = jigsaw.getElement().toString();
                System.out.println("CAT_PIECE " + id + " " + piece.getBoundingBox());
                if (id.contains("monstrosity")) return piece.getBoundingBox().getCenter();
            }
            throw new IllegalStateException("missing natural monstrosity piece");
        }
        for (int r = 0; r <= 5; r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            var chunk = level.getChunk((center.getX() >> 4) + dx, (center.getZ() >> 4) + dz);
            for (var be : chunk.getBlockEntities().values()) {
                if (BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).equals(cat(route.altar))) return be.getBlockPos();
            }
        }
        throw new IllegalStateException("no natural " + route.altar + " near " + center);
    }

    private static boolean open(ServerLevel level, BlockPos pos, boolean wet) {
        var block = level.getBlockState(pos);
        return block.getCollisionShape(level, pos).isEmpty() && (wet ? block.getFluidState().is(Fluids.WATER)
                : block.getFluidState().isEmpty() && !block.is(net.minecraft.tags.BlockTags.FIRE));
    }

    private boolean clear(ServerLevel level, Vec3 start, Vec3 end) {
        return level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                .getType() == HitResult.Type.MISS;
    }

    private BlockPos floor(ServerLevel level, BlockPos center, int min, int max, int vertical, boolean wet, boolean arena) {
        for (int dy = 0; dy <= vertical * 2; dy++) {
            int offset = (dy % 2 == 0 ? -1 : 1) * ((dy + 1) / 2);
            for (int radius = min; radius <= max; radius++) {
                for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    if (dx * dx + dz * dz > max * max) continue;
                    var at = center.offset(dx, offset, dz);
                    if (!open(level, at, wet) || !open(level, at.above(), wet)) continue;
                    var base = level.getBlockState(at.below());
                    if (!base.isFaceSturdy(level, at.below(), Direction.UP) || base.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK))
                        continue;
                    if (arena) {
                        Vec3 eyes = at.getBottomCenter().add(0, 1.62, 0);
                        Vec3 focus = site.getCenter();
                        if (route == Route.MONSTROSITY) {
                            if (!clear(level, eyes, focus) || !clear(level, eyes, focus.add(0, 1.5, 0))) continue;
                        } else {
                            var hit = level.clip(new ClipContext(eyes, focus, ClipContext.Block.COLLIDER,
                                    ClipContext.Fluid.NONE, player));
                            if (hit.getType() == HitResult.Type.BLOCK && !hit.getBlockPos().equals(site)) continue;
                        }
                    }
                    return at;
                }
            }
        }
        return null;
    }

    private BlockPos staging(ServerLevel level) {
        if (player.level() == level) return player.blockPosition();
        for (int[] offset : new int[][]{{-100, 0}, {100, 0}, {0, -100}, {0, 100}, {75, 75}, {-75, -75}}) {
            var target = new BlockPos(site.getX() + offset[0], 68, site.getZ() + offset[1]);
            var pos = floor(level, target, 1, 10, 55, false, false);
            if (pos != null) return pos;
        }
        throw new IllegalStateException("No safe staging point around " + site);
    }

    private void travel(ServerLevel level, BlockPos to, Vec3 focus) {
        player.teleportTo(level, to.getX() + .5, to.getY(), to.getZ() + .5, Set.of(), 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, focus);
        System.out.println("CAT_TRAVEL " + to + " dimension=" + level.dimension().location());
    }

    private void advance() {
        state++;
        time = 0;
    }

    private boolean ftb() {
        var file = ServerQuestFile.INSTANCE;
        var task = file.getQuest(route.task);
        require(task != null, "missing FTB quest");
        return file.getTeamData(player).orElseThrow().isCompleted(task);
    }

    private boolean advancement(String id) {
        var goal = player.server.getAdvancements().get(cat(id));
        require(goal != null, "missing advancement " + id);
        return player.getAdvancements().getOrStartProgress(goal).isDone();
    }

    private String phase() {
        var methods = switch (route) {
            case MONSTROSITY -> new String[]{"getIsAwaken", "getIsBerserk"};
            case IGNIS -> new String[]{"getBossPhase","getIsShieldBreak"};
            case LEVIATHAN -> new String[]{"getMeltDown"};
            case ENDER_GUARDIAN -> new String[]{"getIsHelmetless","getUsedMassDestruction"};
        };
        var description = new StringBuilder();
        for (String method : methods) {
            try {
                description.append(method).append('=').append(boss.getClass().getMethod(method).invoke(boss)).append(' ');
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("cannot observe " + method, ex);
            }
        }
        return description.toString();
    }

    private void moveAndAttack() {
        var aim = boss.getBoundingBox().getCenter();
        double edge = Math.sqrt(boss.getBoundingBox().distanceToSqr(player.getEyePosition()));
        double d = player.distanceTo(boss);
        if (role.equals("bow")) aim = aim.add(boss.getDeltaMovement().scale(Math.min(d / 3, 4))).add(0, .0025 * d * d, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
        boolean blinded = player.getEyeInFluidType() == Fluids.LAVA.getFluidType();
        if (blinded) blindedTicks++;
        inSight = !blinded && clear(player.serverLevel(), player.getEyePosition(), aim) && edge <= 17;
        if (route == Route.MONSTROSITY && role.equals("gun")) recoverForgeSight(aim, blinded);
        boolean ignisRanged = route == Route.IGNIS && !role.equals("blade");
        boolean guardianRanged = route == Route.ENDER_GUARDIAN && !role.equals("blade");
        double far = role.equals("blade") ? 1.6 : ignisRanged ? 12 : guardianRanged ? 9 : 10.5;
        double near = ignisRanged ? 10.5 : guardianRanged ? 7 : 3.5;
        approach = edge > far || (!inSight && edge > 2.5);
        withdraw = !approach && !role.equals("blade") && edge < near
                && player.distanceToSqr(site.getCenter()) < (ignisRanged ? 625 : 120);
        sidestep = !inSight || (!approach && edge < (ignisRanged ? 13 : 7));
        if (inSight && edge < 3) contactTicks++;
        if (++idleTicks > 300) {
            approach = edge > 1.8;
            withdraw = false;
        }
        // Do not use the collision ray to fire through an opaque lava overlay.
        if (blinded) {
            approach = true;
            withdraw = false;
            sidestep = false;
        }
        if (inSight) sightTicks++;
        if (approach) approachTicks++;
        if (boss.getTarget() == player) targetTicks++;
        if (player.getHealth() <= 12 && player.getAbsorptionAmount() < 1 && !eating
                && player.getOffhandItem().is(Items.ENCHANTED_GOLDEN_APPLE)) {
            eating = true;
            if (player.isUsingItem()) player.stopUsingItem();
            consume(player.getOffhandItem());
        }
        if (eating && ration == null) eating = false;
        lowestHp = Math.min(lowestHp, player.getHealth());
        int used = spent();
        if (role.equals("gun") && IGun.getIGunOrNull(player.getMainHandItem())
                .getCurrentAmmoCount(player.getMainHandItem()) == 0) emptyTicks++;
        if (used == spentUnits) dry++; else dry = 0;
        if (role.equals("gun") && dry >= 20 && dry % 20 == 0) {
            var synced = IGunOperator.fromLivingEntity(player);
            System.out.println("CAT_GUN_SERVER tick=" + time + " dry=" + dry + " sight=" + inSight
                    + " using=" + player.isUsingItem() + " shots=" + fired + " cd=" + synced.getSynShootCoolDown()
                    + " reload=" + synced.getSynReloadState().getStateType());
            ammunition(player.getMainHandItem(), true);
        }
        spentUnits = used;
        if (time % 10 == 1) {
            var current = phase();
            if (!current.equals(lastPhase)) {
                System.out.println("CAT_PHASE tick=" + time + " hp=" + boss.getHealth() + " " + current);
                lastPhase = current;
                frame = "phase-" + time;
            }
        }
        int bucket = (int)(4 * boss.getHealth() / boss.getMaxHealth());
        if (bucket < lastHealthBucket || time == 20 || time == 80 || time == 160 || time % 240 == 0) {
            lastHealthBucket = bucket;
            frame = "combat-" + time;
        }
        if (time % 50 == 0) System.out.println("CAT_POS tick=" + time + " hp=" + boss.getHealth()
                + " you=" + player.getHealth() + "+" + player.getAbsorptionAmount() + " used=" + spentUnits
                + " edge=" + edge + " sight=" + inSight + " aiming=" + (boss.getTarget() == player)
                + " p=" + player.blockPosition() + " target=" + boss.blockPosition() + " water=" + boss.isInWater());
        require(dry < 420, "no resource used for 21 seconds");
    }

    private void result() {
        if (role.equals("gun") && player != null && IGun.getIGunOrNull(player.getMainHandItem()) != null)
            ammunition(player.getMainHandItem(), true);
        System.out.println("FIELD_RESULT boss=" + name + " role=" + role + " tier=" + tier + " seed=" + seed
                + " ticks=" + (battleTicks > 0 ? battleTicks : time) + " units=" + spentUnits
                + " start=" + startHealth + " low=" + lowestHp + " end=" + player.getHealth()
                + " absorption=" + player.getAbsorptionAmount() + " apples=" + consumedApples
                + " playerHits=" + playerHits + " playerDamage=" + damageGiven + " counters=" + counterHits
                + " incoming=" + incoming + " damageTaken=" + damageTaken + " sightTicks=" + sightTicks
                + " pursuitTicks=" + approachTicks + " targetTicks=" + targetTicks + " shotsOrCasts=" + fired
                + " bossIncoming=" + attacksReceived + " meleeReachTicks=" + contactTicks
                + " bladeBlocked=" + bladeBlocked + " bladeUsing=" + bladeUsing + " bladeUnfocused=" + bladeUnfocused
                + " blindedTicks=" + blindedTicks
                + " localShots=" + localShots + " tacticalRequests=" + tacticalRequests
                + " reloadAttempts=" + reloads + " reloadStarts=" + reloadStarts + " reloadCompletions=" + reloadCompletions
                + " emptyTicks=" + emptyTicks + " remainingBossHP=" + (boss == null ? "-" : boss.getHealth()));
    }

    private void step(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (!launched || done || !server.getWorldData().getLevelName().equals(world) || server.getPlayerCount() == 0) return;
        player = server.getPlayerList().getPlayers().getFirst();
        if (state == -1) {
            if (++time > 20) done = true;
            return;
        }
        try {
            runPhase();
        } catch (RuntimeException problem) {
            combat = false;
            evading = false;
            if (battleTicks == 0) result();
            System.out.println("FIELD_FAIL boss=" + name + " role=" + role + " state=" + state + " time=" + time + " why=" + problem);
            problem.printStackTrace();
            frame = "failure";
            time = 0;
            state = -1;
        }
    }

    private void runPhase() {
        var level = player.serverLevel();
        require(++ticks < 4400 && player.isAlive(), "timeout or player death");
        if (ration != null && (!ItemStack.isSameItemSameComponents(ration, player.getOffhandItem())
                || player.getOffhandItem().getCount() < ration.getCount())) {
            if (ration.is(Items.ENCHANTED_GOLDEN_APPLE)) consumedApples++;
            System.out.println("CAT_CONSUMED tick=" + ticks + " stack=" + ration + " left=" + player.getOffhandItem()
                    + " effects=" + player.getActiveEffects());
            ration = null;
        }
        time++;
        switch (state) {
            case 0 -> {
                if (time < 65) return;
                require(route.target.available(), "Cataclysm required");
                require(!route.target.completed(player) && !ftb() && !advancement("kill_" + name), "new records required");
                require(player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && level.getDifficulty() == Difficulty.EASY,
                        "expected Survival / Easy");
                player.setItemInHand(InteractionHand.MAIN_HAND, eye());
                prepare();
                var dungeon = player.server.getLevel(route.dimension);
                require(dungeon != null, "missing dimension");
                site = locate(dungeon);
                System.out.println("CAT_SITE " + site + " " + dungeon.getBlockState(site));
                boolean water = route == Route.LEVIATHAN;
                entry = route == Route.MONSTROSITY
                        ? floor(dungeon, site.below(2), 7, 12, 4, false, true)
                        : floor(dungeon, site, 2, 3, 4, water, true);
                require(entry != null, "no clear entry near " + site);
                System.out.println("CAT_ENTRY " + entry);
                travel(dungeon, staging(dungeon), site.getCenter());
                advance();
            }
            case 1 -> {
                if (time == 20) {
                    var eye = player.getMainHandItem();
                    var result = player.gameMode.useItem(player, level, eye, InteractionHand.MAIN_HAND);
                    System.out.println("CAT_EYE " + route.eye + " use=" + result + " remaining=" + eye.getCount());
                    require(result.consumesAction(), "eye activation");
                    var shots = level.getEntities(player, player.getBoundingBox().inflate(6),
                            e -> e.getClass().getSimpleName().equals("Eye_Of_Dungeon_Entity"));
                    require(!shots.isEmpty(), "no dungeon eye projectile");
                    System.out.println("CAT_LOCATOR projectile=" + shots.getFirst().getUUID());
                }
                if (time == 26) frame = "eye";
                if (time == 45) {
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    var potion = switch (route) {
                        case LEVIATHAN -> Potions.LONG_WATER_BREATHING;
                        case ENDER_GUARDIAN -> Potions.LONG_SLOW_FALLING;
                        default -> Potions.LONG_FIRE_RESISTANCE;
                    };
                    consume(PotionContents.createItemStack(Items.POTION, potion));
                }
                if (time == 95) consume(PotionContents.createItemStack(Items.POTION, Potions.LONG_NIGHT_VISION));
                if (time == 145) consume(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, apples));
                if (time < 195) return;
                require(player.getOffhandItem().getCount() == apples - 1, "preparation apple not consumed");
                var offer = offering();
                player.setItemInHand(InteractionHand.MAIN_HAND, offer.isEmpty() ? weapon : offer);
                travel(level, entry, site.getCenter());
                advance();
            }
            case 2 -> {
                if (time == 14) frame = "arrival";
                if (time < 28) return;
                if (route == Route.IGNIS || route == Route.LEVIATHAN) {
                    var stack = player.getMainHandItem();
                    require(!stack.isEmpty(), "missing offering");
                    var hit = new BlockHitResult(site.getCenter().add(0,.4,0), Direction.UP, site, false);
                    require(player.canInteractWithBlock(site, 0), "out of reach");
                    var result = player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, hit);
                    System.out.println("CAT_OFFER " + result + " remaining=" + stack.getCount());
                    require(result.consumesAction() && player.getMainHandItem().isEmpty(), "offering rejected");
                    player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
                }
                advance();
            }
            case 3 -> {
                if (time == 25 || time == 90) frame = "summon-" + time;
                require(time < 540, "no natural boss");
                var list = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(80),
                        e -> Expedition.identify(e) == route.target);
                if (list.isEmpty()) return;
                require(list.size() == 1, "unexpected number of bosses");
                boss = list.getFirst();
                require(!boss.isNoAi() && boss.getHealth() == boss.getMaxHealth(), "disabled AI or pre-damaged boss");
                startHealth = lowestHp = player.getHealth();
                System.out.println("CAT_START id=" + route.target.target() + " hp=" + boss.getHealth() + "/" + boss.getMaxHealth()
                        + " ai=" + !boss.isNoAi() + " position=" + boss.blockPosition() + " uuid=" + boss.getUUID());
                combat = true;
                advance();
            }
            case 4 -> {
                if (!boss.isAlive()) {
                    combat = false;
                    evading = route == Route.LEVIATHAN;
                    battleTicks = time;
                    spentUnits = spent();
                    result();
                    frame = "victory";
                    advance();
                    return;
                }
                moveAndAttack();
            }
            case 5 -> {
                if (time == 55) frame = "aftermath";
                if (time < 150) return;
                evading = false;
                System.out.println("CAT_SURVIVED hp=" + player.getHealth() + " absorption=" + player.getAbsorptionAmount()
                        + " position=" + player.blockPosition() + " apples=" + consumedApples);
                boolean personal = route.target.completed(player), quest = ftb(), nativeKill = advancement("kill_" + name);
                boolean discovered = advancement("find_" + route.structure);
                System.out.println("CAT_PROOF native=" + nativeKill + " personal=" + personal + " ftb=" + quest
                        + " id=" + Long.toHexString(route.task) + " site=" + discovered);
                require(playerHits > 0 && damageGiven > 0 && spentUnits > 0, "no player weapon damage or no resource use");
                if (role.equals("gun")) require(fired == spentUnits, "server shots do not match net ammunition use");
                require(attacksReceived > 0 && counterHits > 0, "no resolved hostile counterattack");
                require(discovered && quest && personal && nativeKill, "victory checks");
                ExpeditionMastery.check(player, boss, weapon, name, role);
                System.out.println("FIELD_PASS route=" + name + " role=" + role + " tier=" + tier
                        + " native=1 personal=1 ftb=1 world=" + world);
                done = true;
            }
        }
    }
}
