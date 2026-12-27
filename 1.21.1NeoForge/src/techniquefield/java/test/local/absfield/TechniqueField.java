package test.local.absfield;

import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Use real attacks in a controlled lane. Never grant progress, inject hits or equip the player's actual world. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class TechniqueField {
    private static final List<String> TRIALS = List.of("blade", "bow", "staff", "gun", "complete");
    private static final long FIRST_QUEST = 0x56D0715C11000064L;
    private static final int Y = 204;
    private final String world = System.getProperty("absmod.techniqueField", "");
    private final boolean guns = Boolean.getBoolean("absmod.techniqueGuns");
    private final Map<UUID, Double> origins = new HashMap<>();
    private final Set<UUID> bullets = new HashSet<>();
    private int age, bladeHits, controlHits, arrows, direct, gunEvents, shots;
    private final boolean encore = Boolean.getBoolean("absmod.encore");
    private boolean launched, done, reading;
    private String photo;
    private Husk target;
    private AbstractArrow lastArrow;

    public TechniqueField() {
        if (world.isEmpty()) return;
        check(world.matches("absmod-technique-[0-9]+"), "invalid world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent event) -> {
            if (event.getLevel().isClientSide() || !(event.getEntity() instanceof AbstractArrow arrow)
                    || !(arrow.getOwner() instanceof ServerPlayer player)) return;
            origins.put(arrow.getUUID(), player.getZ());
            lastArrow = arrow;
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post event) -> {
            if (event.getEntity() != target || event.getNewDamage() <= 0
                    || !(event.getSource().getEntity() instanceof ServerPlayer player)) return;
            var source = event.getSource().getDirectEntity();
            if (source instanceof AbstractArrow arrow) {
                arrows++;
                double start = Math.abs(target.getZ() - origins.get(arrow.getUUID()));
                double end = Math.abs(target.getZ() - player.getZ());
                System.out.println("TECH_ARROW full=" + arrow.getPersistentData().getBoolean("absmod:full_draw")
                        + " launch=" + start + " hit=" + end + " slot=" + player.getInventory().selected);
            } else if (guns && TechniqueGun.bullet(source)) {
                gunEvents++;
                bullets.add(source.getUUID());
                System.out.println("TECH_BULLET id=" + source.getUUID() + " tick=" + player.level().getGameTime());
            } else if (source == player) {
                if (player.getInventory().selected <= 1) bladeHits++;
                else direct++;
                System.out.println("TECH_HIT slot=" + player.getInventory().selected + " tick=" + player.level().getGameTime()
                        + " x=" + player.getX() + " noAi=" + target.isNoAi());
            }
        });
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    private void start(Minecraft mc) {
        check(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "existing save");
        check(guns == ModList.get().isLoaded("tacz"), "unexpected gun dependency");
        launched = true;
        mc.options.pauseOnLostFocus = false;
        mc.getWindow().setFramerateLimit(60);
        mc.getWindow().setWindowed(encore ? 960 : 1080, 720);
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.createWorldOpenFlows().createFreshLevel(world,
                new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.EASY, false, new GameRules(),
                        WorldDataConfiguration.DEFAULT), new WorldOptions(314159L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static void move(ServerPlayer player, double z) {
        player.teleportTo(player.serverLevel(), .5, Y, z, Set.of(), 0, 0);
    }

    private void setup(ServerPlayer player) {
        var level = player.serverLevel();
        for (var pos : BlockPos.betweenClosed(-8, Y-1, -10, 8, Y-1, encore ? 38 : 32))
            level.setBlockAndUpdate(pos, Blocks.SMOOTH_QUARTZ.defaultBlockState());
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        move(player, .5);
        var bag = player.getInventory();
        bag.clearContent();
        int slot = 0;
        for (var id : List.of("meow_blade", "meow_blade", "blossom_bow", "blossom_staff"))
            bag.setItem(slot++, BuiltInRegistries.ITEM.getOptional(Petalweaver.id(id)).orElseThrow().getDefaultInstance());
        if (guns) bag.setItem(4, TechniqueGun.create(player));
        bag.setItem(8, new ItemStack(Items.ARROW, 12));
        player.inventoryMenu.broadcastFullState();
        target = EntityType.HUSK.create(level);
        target.moveTo(.5, Y, 2.98, 180, 0);
        target.setPersistenceRequired();
        target.setNoAi(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(500);
        check(level.addFreshEntity(target), "husk spawn");
    }

    private void verify(ServerPlayer player, String point, int mask) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(player).orElseThrow();
        int personal = 0, ftb = 0;
        for (int i = 0; i < TRIALS.size(); ++i) {
            var id = Petalweaver.id("progression/technique/" + TRIALS.get(i));
            var entry = player.server.getAdvancements().get(id);
            if (player.getAdvancements().getOrStartProgress(entry).isDone()) personal |= 1 << i;
            var quest = java.util.Objects.requireNonNull(file.getQuest(FIRST_QUEST + i), "missing quest " + id);
            if (team.isCompleted(quest)) ftb |= 1 << i;
        }
        System.out.println("TECH_RESULT " + point + " personal=" + personal + " ftb=" + ftb + " blade=" + bladeHits
                + " arrows=" + arrows + " staff=" + direct + " bullets=" + bullets.size() + " parts=" + gunEvents);
        check(target.isAlive() && personal == mask && ftb == mask, "wrong progress " + point);
        for (int i = 0; i < (guns ? 5 : 4); ++i)
            check(WeaponMastery.read(player.getInventory().getItem(i)).kills() == 0, "a hit became a kill");
    }

    private void inspect(ServerPlayer player, String point, int mask) {
        player.server.submit(() -> verify(player, point, mask)).join();
        photo = point;
    }

    private static void use(Minecraft mc, boolean draw) {
        if (draw) mc.options.keyUse.setDown(true);
        check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "use failed");
    }

    private static void release(Minecraft mc, boolean full) {
        check(full == (mc.player.getTicksUsingItem() >= 20), "draw duration " + mc.player.getTicksUsingItem());
        mc.options.keyUse.setDown(false);
        mc.gameMode.releaseUsingItem(mc.player);
    }

    private void play(Minecraft mc, ServerPlayer player, int t) {
        var me = mc.player;
        var bag = me.getInventory();
        var server = player.server;
        switch (t) {
            case 0, 58, 77, 96, 116, 135, 154, 173 -> mc.options.keyAttack.setDown(true);
            case 32, 62, 81, 100, 120, 139, 158, 177 -> mc.options.keyAttack.setDown(false);
            case 45 -> {
                inspect(player, "dummy", 0);
                controlHits = bladeHits;
                check(controlHits >= 3, "dummy not struck enough");
                server.submit(() -> target.setNoAi(false)).join();
            }
            case 86 -> bag.selected = 1;
            case 106 -> {
                inspect(player, "swap", 0);
                check(bladeHits == controlHits + 3, "switch control");
            }
            case 111 -> me.setYRot(90);
            case 127 -> me.setYRot(0);
            case 164 -> {
                inspect(player, "miss", 0);
                check(bladeHits == controlHits + 5, "miss control");
            }
            case 193 -> {
                inspect(player, "blade", 1);
                check(bladeHits == controlHits + 6, "chain");
            }
            case 202 -> {
                bag.selected = 2;
                server.submit(() -> {
                    target.moveTo(.5, Y, 21.5, 180, 0);
                    target.getAttribute(Attributes.SCALE).setBaseValue(1.65);
                }).join();
                me.setXRot(-3);
            }
            case 218, 291, 339 -> use(mc, true);
            case 243, 364 -> release(mc, true);
            case 245 -> {
                bag.selected = 3;
                server.submit(() -> move(player, -7.5)).join();
            }
            case 268 -> {
                inspect(player, "near", 1);
                check(arrows == 1, "near arrow missed");
                bag.selected = 2;
                server.submit(() -> {
                    move(player, .5);
                    target.moveTo(.5, Y, 27.5, 180, 0);
                }).join();
            }
            case 284 -> me.setXRot(-5);
            case 309 -> release(mc, false);
            case 331 -> {
                inspect(player, "short", 1);
                check(arrows == 2, "short arrow missed");
                me.setXRot(-4);
            }
            case 369 -> {
                bag.selected = 3;
                server.submit(() -> {
                    // Cross the range boundary behind our arrow. Teleporting into its path can hit its owner.
                    check(lastArrow != null && lastArrow.isAlive() && lastArrow.getZ() > 10 && lastArrow.getZ() < 26,
                            "arrow must pass the landing point before the shooter moves");
                    System.out.println("TECH_CROSS arrowZ=" + lastArrow.getZ() + " playerZ=8.5 targetZ=" + target.getZ());
                    move(player, 8.5);
                }).join();
            }
            case 390 -> {
                inspect(player, "bow", 3);
                check(arrows == 3, "far arrow missed");
                server.submit(() -> {
                    move(player, .5);
                    target.moveTo(.5, Y, 11.5, 180, 0);
                }).join();
            }
            case 420, 450, 508 -> use(mc, false);
            case 467 -> {
                inspect(player, "still", 3);
                check(direct == 2, "stationary spells");
            }
            case 472 -> mc.options.keyLeft.setDown(true);
            case 493 -> mc.options.keyLeft.setDown(false);
            case 503 -> {
                check(Math.abs(me.getX() - .5) >= 3, "no sideways movement");
                me.setYRot((float) Math.toDegrees(Math.atan2(me.getX() - .5, 11.5 - me.getZ())));
            }
            case 528 -> {
                inspect(player, "staff", 23);
                check(direct == 3, "moving spell");
            }
            case 540 -> {
                if (!guns) return;
                bag.selected = 4;
                server.submit(() -> {
                    move(player, .5);
                    target.moveTo(.5, Y, 7.5, 180, 0);
                }).join();
            }
            case 602 -> {
                if (!guns) return;
                inspect(player, "three", 23);
                check(bullets.size() == 3 && gunEvents > bullets.size(), "missing split Tacz hits");
            }
            case 663 -> {
                if (!guns) return;
                inspect(player, "gun", 31);
                check(bullets.size() == 7, "wrong bullet count");
            }
        }
        if (guns && ((t >= 580 && t < 598 && shots < 3) || (t >= 632 && t < 651 && shots < 7))
                && TechniqueGun.fire(me)) shots++;
        if (encore) {
            int after = t - (guns ? 689 : 547);
            switch (after) {
                case 0 -> {
                    // Replay a passed bow trial at a longer distance. Only this shot can earn the rematch.
                    server.submit(() -> {
                        verifyRecords(player, false);
                        move(player, .5);
                        target.moveTo(.5, Y, 34.5, 180, 0);
                    }).join();
                    bag.selected = 2;
                }
                case 14 -> {
                    me.setYRot(0);
                    me.setXRot(-5);
                }
                case 26 -> use(mc, true);
                case 51 -> release(mc, true);
                case 84 -> {
                    check(arrows == 4, "new distance failed");
                    inspect(player, "rematch", guns ? 31 : 23);
                    server.submit(() -> verifyRecords(player, true)).join();
                }
                case 93 -> reading = true;
            }
        } else if (t == (guns ? 689 : 547)) {
            done = true;
            System.out.println("FIELD_PASS technique guns=" + guns + " shots=" + shots);
            mc.stop();
        }
    }

    private void verifyRecords(ServerPlayer player, boolean replay) {
        var data = player.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG)
                .getCompound("absmod:technique_records");
        check(data.size() == (guns ? 4 : 3), "wrong record count");
        for (var name : TRIALS.subList(0, guns ? 4 : 3)) {
            var row = data.getCompound(name);
            boolean again = name.equals("bow") && replay;
            check(row.size() == 5 && row.getInt("count") == (again ? 2 : 1), "bad record " + name);
            int score = row.getInt("last");
            check(row.getInt("best") == score && row.getInt("previous") == (again ? 27 : -1)
                    && row.getInt("prior_best") == (again ? 27 : -1), "bad best " + name);
            check(switch (name) {
                case "blade" -> score > 0 && score <= 40;
                case "bow" -> score == (again ? 34 : 27);
                case "staff" -> score >= 4;
                case "gun" -> score >= 0 && score <= 20;
                default -> false;
            }, "bad score " + name + "/" + score);
            System.out.println("ENCORE_SCORE " + name + " count=" + row.getInt("count") + " best=" + score);
        }
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(player).orElseThrow();
        int personal = 0, ftb = 0, index = 0;
        for (var id : List.of("start", "repeat", "blade", "bow", "staff", "relay")) {
            var key = Petalweaver.id("progression/technique_encore/" + id);
            var goal = player.server.getAdvancements().get(key);
            if (player.getAdvancements().getOrStartProgress(goal).isDone()) personal |= 1 << index;
            var quest = file.getQuest(0x56D0715C11000087L + index);
            if (team.isCompleted(quest)) ftb |= 1 << index;
            index++;
        }
        var stats = com.abyssredemption.absmod.combat.TechniqueRecords.snapshot(player);
        int active = stats.active().size();
        check(active == (guns ? 1 : 0) + (replay ? 1 : 0), "bad relay reset " + active);
        System.out.println("ENCORE_STATE replay=" + replay + " personal=" + personal + " ftb=" + ftb + " active=" + active);
        check(personal == (replay ? 63 : 53) && personal == ftb, "wrong personal records or FTB");
    }

    private void frame(RenderFrameEvent.Post event) {
        if (photo == null || done) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.getOverlay() != null) return;
        Screenshot.grab(mc.gameDirectory, photo + ".png", mc.getMainRenderTarget(), ignored -> {});
        photo = null;
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        try {
            if (!launched && mc.screen instanceof TitleScreen) start(mc);
            if (reading && !done && mc.player != null && mc.level != null) {
                var owner = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                check(owner != null, "lost player before reading scores");
                if (TechniqueBookProbe.tick(mc, owner)) {
                    done = true;
                    System.out.println("FIELD_PASS technique guns=" + guns + " shots=" + shots);
                    mc.stop();
                }
                return;
            }
            if (!launched || done || mc.level == null || mc.player == null || mc.screen != null
                    || mc.getOverlay() != null || mc.gameMode == null) return;
            var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            if (player == null) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            if (++age == 30) player.server.submit(() -> setup(player)).join();
            if (age >= 275) play(mc, player, age - 275);
        } catch (Throwable error) {
            done = true;
            System.out.println("FIELD_FAIL technique tick=" + age + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
