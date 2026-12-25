package com.abyssredemption.absmod.neoforge.expedition;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.util.DefaultGunAttachments;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Files;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Fresh-world route check. A real portal and courtyard spawn, with assisted travel and aiming. */
@Mod(value = "absmod", dist = Dist.CLIENT)
public final class NagaVerification {
    private static final BlockPos POOL = new BlockPos(0, 90, 0);
    private static final long QUEST = 0x56D0715C1100003AL;
    private final String world = System.getProperty("absmod.nagaTest", "");
    private boolean launched;
    private final String role = System.getProperty("absmod.nagaRole", "bow");
    private volatile boolean done, combat, approach, inSight;
    private int buttons, lastReload, originalAmmo;
    private float startHealth;
    private volatile String frame;
    private int ticks, state, time, spentUnits;
    private LivingEntity naga;

    public NagaVerification() {
        if (world.isEmpty()) return;
        require(Set.of("blade", "bow", "staff", "gun").contains(role), "role");
        require(world.matches("absmod-naga-[0-9]+"), "fresh profile name");
        NeoForge.EVENT_BUS.addListener(this::client);
        NeoForge.EVENT_BUS.addListener(this::step);
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException("Courtyard: " + reason);
    }

    private void client(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done) {
            releaseKeys(mc);
            mc.stop();
            return;
        }
        if (!launched && mc.screen instanceof TitleScreen) {
            require(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "world already exists");
            launched = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.hideGui = false;
            mc.getWindow().setWindowed(1056, 708);
            mc.createWorldOpenFlows().createFreshLevel(world,
                    new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.EASY, false,
                            new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(314159, true, false),
                    lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), new TitleScreen());
        }
        if (combat && mc.player != null && mc.gameMode != null && mc.screen == null) {
            ++buttons;
            switch (role) {
                case "bow" -> {
                    boolean release = mc.player.isUsingItem() && mc.player.getTicksUsingItem() >= 22;
                    mc.options.keyUse.setDown(!release);
                    if (release) mc.gameMode.releaseUsingItem(mc.player);
                }
                case "staff" -> {
                    if (inSight && !mc.player.getCooldowns().isOnCooldown(mc.player.getMainHandItem().getItem()))
                        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                }
                case "blade" -> {
                    // Release the real attack key when a hedge blocks the ray. Press again on a clear line.
                    boolean obstructed = !inSight || mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                            && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK;
                    mc.options.keyUp.setDown(approach);
                    mc.options.keyLeft.setDown(obstructed && buttons % 44 < 22);
                    mc.options.keyJump.setDown(mc.player.horizontalCollision && approach);
                    mc.options.keyAttack.setDown(!obstructed && buttons % 24 != 0);
                }
                case "gun" -> {
                    var stack = mc.player.getMainHandItem();
                    var gun = IGun.getIGunOrNull(stack);
                    if (gun == null) return;
                    var operator = IClientPlayerGunOperator.fromLocalPlayer(mc.player);
                    if (gun.getCurrentAmmoCount(stack) == 0 && buttons - lastReload > 42) {
                        lastReload = buttons;
                        operator.reload();
                    } else if (inSight && gun.getCurrentAmmoCount(stack) > 0) operator.shoot();
                }
            }
        } else if (buttons > 0 && !combat && mc.player != null) {
            releaseKeys(mc);
            buttons = 0;
        }
        if (frame != null && mc.level != null && mc.player != null && mc.getOverlay() == null && mc.screen == null) {
            String name = frame;
            frame = null;
            Screenshot.grab(mc.gameDirectory, world + "-" + name + ".png", mc.getMainRenderTarget(), ignored -> {});
        }
    }

    private static void releaseKeys(Minecraft mc) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyUse.setDown(false);
        mc.options.keyUp.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyJump.setDown(false);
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

    private BlockPos findSpawner(ServerLevel level, BlockPos origin) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var key = ResourceKey.create(Registries.STRUCTURE, twilight("naga_courtyard"));
        var holder = registry.getHolderOrThrow(key);
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(
                level, HolderSet.direct(holder), origin, 100, false);
        require(found != null, "courtyard not located");
        var center = found.getFirst();
        System.out.println("NAGA_LOCATE " + center);
        for (int r = 0; r <= 3; r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            var chunk = level.getChunk((center.getX() >> 4) + dx, (center.getZ() >> 4) + dz);
            for (var e : chunk.getBlockEntities().values()) {
                var id = BuiltInRegistries.BLOCK.getKey(e.getBlockState().getBlock());
                if (id.getNamespace().equals("twilightforest") && id.getPath().contains("naga") && id.getPath().contains("spawner"))
                    return e.getBlockPos();
            }
        }
        throw new IllegalStateException("No natural courtyard spawner near " + center);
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
        System.out.println("NAGA_MAP " + p.getMainHandItem());
    }

    private void equip(ServerPlayer p) {
        var stack = switch (role) {
            case "gun" -> {
                var id = Petalweaver.id("blossom_gun_stage_2");
                var rifle = GunItemBuilder.create().setId(id).setCount(1)
                        .putAllVirtualAttachment(DefaultGunAttachments.defaults(id))
                        .setAmmoCount(26).setFireMode(FireMode.AUTO).build(p.registryAccess());
                for (int i = 0; i < 2; i++)
                    p.getInventory().add(AmmoItemBuilder.create().setId(Petalweaver.AMMO).setCount(64).build());
                originalAmmo = 26 + 128;
                yield rifle;
            }
            case "blade" -> {
                var sword = BuiltInRegistries.ITEM.getOptional(Petalweaver.id("meow_blade_stage_2")).orElseThrow().getDefaultInstance();
                BladeSoulService.initialize(BladeSoulStore.forInitialization(p.server), sword, p.getUUID());
                yield sword;
            }
            default -> BuiltInRegistries.ITEM.getOptional(Petalweaver.id("blossom_" + role + "_stage_2"))
                    .orElseThrow().getDefaultInstance();
        };
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        if (role.equals("bow")) p.getInventory().add(new ItemStack(Items.ARROW, 64));
        System.out.println("NAGA_LOADOUT " + role + " tier=2 hand=" + stack.getItem());
    }

    private int spent(ServerPlayer p) {
        var stack = p.getMainHandItem();
        if (role.equals("gun")) {
            int reserve = 0;
            for (var s : p.getInventory().items) if (s.getItem() instanceof com.tacz.guns.api.item.IAmmo)
                reserve += s.getCount();
            return originalAmmo - reserve - IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack);
        }
        return role.equals("bow") ? 64 - p.getInventory().countItem(Items.ARROW) : stack.getDamageValue();
    }

    private void step(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (!launched || done || !server.getWorldData().getLevelName().equals(world) || server.getPlayerCount() == 0) return;
        var p = server.getPlayerList().getPlayers().getFirst();
        var level = p.serverLevel();
        require(++ticks < 2600 && p.isAlive(), "timeout or death, phase " + state);
        time++;
        switch (state) {
            case 0 -> {
                if (time < 65) return;
                require(!Expedition.NAGA.completed(p) && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "fresh player");
                pool(p);
                advance();
            }
            case 1 -> {
                var id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(POOL).getBlock());
                require(time < 300, "unlit pool " + id);
                if (!id.getPath().contains("portal")) return;
                System.out.println("NAGA_PORTAL " + id);
                frame = "portal";
                advance();
            }
            case 2 -> {
                if (time == 25) p.teleportTo(level, 1, 90.55, 1, Set.of(), 0, 0);
                require(time < 320, "portal transfer");
                if (!level.dimension().location().equals(twilight("twilight_forest"))) return;
                System.out.println("NAGA_CROSSED " + p.blockPosition());
                advance();
            }
            case 3 -> {
                if (time == 35) makeMap(p);
                if (time == 55) frame = "map";
                if (time < 85) return;
                var spawner = findSpawner(level, p.blockPosition());
                System.out.println("NAGA_SPAWNER " + spawner);
                p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
                p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
                p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
                p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
                equip(p);
                p.teleportTo(level, spawner.getX() + .5, spawner.getY() + 2, spawner.getZ() - 3.5, Set.of(), 0, 8);
                advance();
            }
            case 4 -> {
                require(time < 340, "spawner did not activate");
                var list = level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(72),
                        e -> Expedition.identify(e) == Expedition.NAGA);
                if (list.isEmpty()) return;
                naga = list.getFirst();
                startHealth = p.getHealth();
                combat = true;
                require(naga.getHealth() == naga.getMaxHealth(), "already damaged");
                System.out.println("NAGA_START hp=" + naga.getHealth() + " spawn=" + naga.blockPosition());
                advance();
            }
            case 5 -> {
                if (!naga.isAlive()) {
                    combat = false;
                    spentUnits = spent(p);
                    System.out.println("NAGA_BATTLE role=" + role + " spent=" + spentUnits + " ticks=" + time
                            + " player=" + startHealth + "/" + p.getHealth());
                    frame = "victory";
                    advance();
                    return;
                }
                double d = p.distanceTo(naga);
                var aim = naga.getBoundingBox().getCenter();
                if (role.equals("bow")) aim = aim.add(naga.getDeltaMovement().scale(Math.min(d / 3, 4)))
                        .add(0, .0025 * d * d, 0);
                approach = d > 2.25;
                inSight = (d <= 17.9 || role.equals("gun")) && p.hasLineOfSight(naga);
                p.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
                int used = spent(p);
                if (used != spentUnits) {
                    spentUnits = used;
                    System.out.println("NAGA_SPENT " + spentUnits + " health=" + naga.getHealth() + " range=" + d + " hp=" + p.getHealth());
                }
                if (time == 18 || time == 80 || time == 140 || time == 260 || time == 420) frame = "fight-" + time;
                if (inSight && time % 90 == 0) frame = "direct-" + time;
                if (time % 120 == 0) System.out.println("NAGA_POSITION health=" + naga.getHealth() + " range=" + d
                        + " player=" + p.getHealth() + " sight=" + inSight);
            }
            case 6 -> {
                if (time < 100) return;
                require(Expedition.NAGA.completed(p), "personal record");
                var file = ServerQuestFile.INSTANCE;
                require(file.getTeamData(p).orElseThrow().isCompleted(file.getQuest(QUEST)), "FTB quest");
                var goal = server.getAdvancements().get(twilight("progress_naga"));
                require(goal != null && p.getAdvancements().getOrStartProgress(goal).isDone(), "Twilight advancement");
                System.out.println("NAGA_NATURAL_PASS portal=1 spawner=1 role=" + role + " tier=2 advancement=1 ftb=1");
                done = true;
            }
        }
    }
}
