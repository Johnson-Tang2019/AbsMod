package test.local.absfield;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.BladeKeys;
import com.abyssredemption.absmod.client.CombatVisuals;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.combat.BladeAttackScope;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.network.BladeSwingPayload;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import org.joml.Vector3f;

/** One isolated survival range. Only use real controls, observe the original packet handler and count actual losses. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class WristShowcaseField {
    private record Action(String name, int delay, Predicate<Minecraft> run) {}
    private static final BlockPos HOME = new BlockPos(1000, 174, 1000);
    private static final int LIFE = 800;
    private static final boolean STAINED = Boolean.getBoolean("absmod.wristStained");
    private static final Item OFF_HAND_BLOCK = STAINED ? Items.PINK_STAINED_GLASS : Items.GLASS;
    private final String world = System.getProperty("absmod.wristWorld", "");
    private final String pack = System.getProperty("absmod.wristPack", "");
    private final ArrayDeque<Action> queue = new ArrayDeque<>();
    private final Set<UUID> ids = new HashSet<>();
    private final AtomicInteger writes = new AtomicInteger();
    private boolean opened, live, done;
    private int delay, busy, photos;
    private volatile String problem;
    private volatile int targetId;
    private Husk target;
    private ServerPlayer owner;
    private int hits;
    private float damage;
    private Shot shot;

    private static final class Shot {
        final String name;
        final HumanoidArm arm;
        final boolean heavy;
        boolean input, finished;
        int before, count, sameTick, last = -1, cutFrames;
        long received = -1;
        float catchUp, strike;

        Shot(String name, HumanoidArm arm, boolean heavy) {
            this.name = name;
            this.arm = arm;
            this.heavy = heavy;
        }
    }

    public WristShowcaseField() {
        check(world.matches("absmod-wrist-[0-9]{13}"), "Unexpected wrist launch");
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> WristFrames.before());
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderHandEvent.class, event -> {
            if (event.getHand() == InteractionHand.MAIN_HAND)
                WristFrames.event(event.getItemStack(), event.getPoseStack(), event.getPartialTick(), event.getEquipProgress());
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::frame);
        NeoForge.EVENT_BUS.addListener(this::damage);
        schedule();
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.submit(() -> action.accept(server.getPlayerList().getPlayer(id))).join();
    }

    private static ItemStack item(String path) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", path))
                .orElseThrow().getDefaultInstance();
    }

    private void setup(ServerPlayer player) {
        owner = player;
        var level = player.serverLevel();
        check(player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && level == player.server.overworld(),
                "Expected fresh survival world");
        level.setDayTime(7800);
        for (var cell : BlockPos.betweenClosed(HOME.offset(-10, -1, -5), HOME.offset(10, -1, 20))) {
            var pos = cell.immutable();
            int x = Math.abs(pos.getX() - HOME.getX()), z = pos.getZ() - HOME.getZ();
            var block = x == 3 || z % 5 == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.CHERRY_PLANKS;
            check(level.isEmptyBlock(pos) && level.setBlockAndUpdate(pos, block.defaultBlockState()), "Occupied deck");
            if (x == 10 || z == 20) {
                boolean column = x == 10 ? z % 5 == 0 : x % 5 == 0;
                level.setBlockAndUpdate(pos.above(), (column ? Blocks.CHERRY_LOG : Blocks.CHERRY_FENCE).defaultBlockState());
                if (column) level.setBlockAndUpdate(pos.above(2), Blocks.LANTERN.defaultBlockState());
            }
        }
        var feet = Vec3.atBottomCenterOf(HOME);
        player.teleportTo(level, feet.x, feet.y + .125, feet.z, Set.of(), 0, 4);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        var bag = player.getInventory();
        for (int slot = 0; slot < 9; slot++) if (!bag.getItem(slot).isEmpty()) {
            check(bag.getItem(18 + slot).isEmpty(), "No spare test slot");
            bag.setItem(18 + slot, bag.removeItemNoUpdate(slot));
        }
        var blade = item("meow_blade");
        check(WeaponMastery.imprint(blade, 1, 1), "No persistent test weapon identity");
        bag.setItem(0, blade);
        bag.setItem(1, Items.DIAMOND_SWORD.getDefaultInstance());
        bag.setItem(2, item("dark_meow_blade_stage_8"));
        player.setItemInHand(InteractionHand.OFF_HAND, OFF_HAND_BLOCK.getDefaultInstance());
        player.inventoryMenu.broadcastFullState();
        target = EntityType.HUSK.create(level);
        target.moveTo(feet.x, feet.y, feet.z + 2.5, 180, 0);
        target.setNoAi(true);
        target.setPersistenceRequired();
        target.setSilent(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(LIFE);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(LIFE);
        check(level.addFreshEntity(target), "Spawn failed");
        targetId = target.getId();
        System.out.println("WRIST_SETUP owner=" + player.getUUID() + " dummy=" + target.getUUID()
                + " assisted=true health=" + LIFE + " temper=1 offhand=" + (STAINED ? "pink_stained_glass" : "glass"));
    }

    private void damage(LivingDamageEvent.Post event) {
        if (target == null || event.getEntity() != target || event.getNewDamage() <= 0) return;
        if (event.getSource().getDirectEntity() != owner
                || BladeAttackScope.authorizedContact(owner, event.getSource()) != target) problem = "Unapproved damage";
        hits++;
        damage += event.getNewDamage();
        System.out.println("WRIST_HIT n=" + hits + " tick=" + owner.level().getGameTime()
                + " damage=" + event.getNewDamage() + " slot=" + owner.getInventory().selected);
    }

    private void confirm(Minecraft mc, BladeSwingPayload packet) {
        check(shot != null && shot.input && shot.received < 0 && packet.playerId().equals(mc.player.getUUID())
                && packet.sequence() == ids.size() + 1L && ids.add(packet.attackId())
                && packet.origin().matches(mc.player, true) && packet.style() == (shot.heavy
                ? BladeSwingStyle.HEAVY_IMPACT : BladeSwingStyle.NORMAL), "Wrong or duplicate confirmation " + packet);
        mc.options.keyAttack.setDown(false);
        shot.received = mc.level.getGameTime();
        shot.strike = shot.heavy ? 2.5F : Math.clamp(.85F * packet.intervalTicks(), 1.5F, 6F);
        shot.catchUp = Math.clamp(shot.received - packet.startedTick(), 0F, .28F * shot.strike);
        check(BladeMotionPlayer.pose(mc.player, .5F) != null, "Confirmation had no matching pose");
        System.out.println("WRIST_ACK shot=" + shot.name + " n=" + packet.sequence() + " id=" + packet.attackId()
                + " server=" + packet.startedTick() + " client=" + shot.received + " catchUp=" + shot.catchUp
                + " strike=" + shot.strike + " style=" + packet.style() + " slot=" + packet.origin().slot());
    }

    private void act(String label, int ticks, Consumer<Minecraft> action) {
        queue.add(new Action(label, ticks, mc -> { action.accept(mc); return true; }));
    }

    private void waitFor(String label, Predicate<Minecraft> ready) {
        queue.add(new Action(label, 0, ready));
    }

    private void equip(int slot) {
        act("hotbar " + slot, 10, mc -> KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey()));
        waitFor("selected " + slot, mc -> mc.player.getInventory().selected == slot
                && mc.player.getOffhandItem().is(OFF_HAND_BLOCK) && BladeMotionPlayer.pose(mc.player, .5F) == null);
    }

    private void schedule() {
        act("setup", 70, mc -> {
            server(mc, this::setup);
            var handler = ClientPayloadBridge.swing;
            ClientPayloadBridge.swing = packet -> {
                handler.accept(packet);
                try { confirm(mc, packet); }
                catch (Throwable error) { problem = error.toString(); }
            };
        });
        waitFor("ready", mc -> BladeMotionPlayer.isReady() && BladeCombatClient.isAvailable() && mc.player.onGround()
                && mc.player.blockPosition().equals(HOME) && mc.player.getOffhandItem().is(OFF_HAND_BLOCK));
        for (var arm : new HumanoidArm[]{HumanoidArm.RIGHT, HumanoidArm.LEFT}) {
            act("change hand " + arm, 14, mc -> {
                mc.options.mainHand().set(arm);
                mc.options.broadcastOptions();
            });
            equip(0);
            act("check shader " + arm, 0, mc -> pipeline(mc, arm));
            for (int clip = 1; clip <= 5; clip++)
                cut(arm.name().toLowerCase(Locale.ROOT) + "-" + clip, arm, false);
            equip(1);
            act("vanilla " + arm, 0, mc -> {
                check(mc.player.getMainHandItem().is(Items.DIAMOND_SWORD), "Missing control sword");
                shot = new Shot("vanilla-" + arm.name().toLowerCase(Locale.ROOT), arm, false);
                WristFrames.reset(true);
            });
            waitFor("sword drawn", mc -> shot.finished);
            act("end control", 3, mc -> { WristFrames.reset(false); shot = null; });
        }
        equip(2);
        waitFor("ready to charge", mc -> {
            var status = BladeCombatClient.motionStatus(mc);
            return status.dark() && status.stage() == 8 && status.slot() == 2 && status.cooldownSeconds() == 0;
        });
        cut("heavy-left", HumanoidArm.LEFT, true);
        act("watch after release", 35, mc -> pipeline(mc, HumanoidArm.LEFT));
        act("final damage", 1, mc -> server(mc, p -> {
            float lost = LIFE - target.getHealth();
            check(p == owner && target.isAlive() && hits == 11 && Math.abs(lost - damage) < .005F, "Damage mismatch");
            check(p.getInventory().getItem(1).getDamageValue() == 0, "Control sword took part");
            System.out.println("WRIST_TOTAL hits=" + hits + " damage=" + damage + " loss=" + lost);
            p.server.saveEverything(true, true, true);
        }));
    }

    private void cut(String name, HumanoidArm hand, boolean heavy) {
        waitFor(name + " aim", mc -> mc.hitResult instanceof EntityHitResult hit && hit.getEntity().getId() == targetId
                && BladeMotionPlayer.pose(mc.player, .5F) == null && !mc.options.keyAttack.isDown());
        act(name + " pre-roll", 0, mc -> {
            shot = new Shot(name, hand, heavy);
            WristFrames.reset(true);
        });
        waitFor(name + " settled", mc -> shot.before >= 3);
        act(name + " input", 0, mc -> {
            check(mc.player.getMainArm() == hand && mc.hitResult instanceof EntityHitResult hit
                    && hit.getEntity().getId() == targetId, "Wrong target or arm");
            shot.input = true;
            if (heavy) KeyMapping.click(BladeKeys.HEAVY.getKey());
            else {
                mc.options.keyAttack.setDown(true);
                KeyMapping.click(mc.options.keyAttack.getKey());
            }
        });
        waitFor(name + " return", mc -> shot.finished);
        act(name + " confirm loss", 4, mc -> {
            int total = ids.size();
            server(mc, player -> check(hits == total && player == owner && target.isAlive(), "Hit/ack mismatch"));
            WristFrames.reset(false);
            shot = null;
        });
    }

    private void pipeline(Minecraft mc, HumanoidArm hand) {
        try {
            boolean enabled = !"none".equals(pack) && !"(off)".equals(pack);
            check(enabled == CombatVisuals.conservative() && !CombatVisuals.manualSoft(), "Wrong effect pipeline");
            if (!"none".equals(pack)) {
                var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                var iris = Class.forName("net.irisshaders.iris.Iris");
                check(Boolean.valueOf(enabled).equals(api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null)))
                        && Boolean.FALSE.equals(iris.getMethod("isFallback").invoke(null))
                        && pack.equals(iris.getMethod("getCurrentPackName").invoke(null)), "Iris fallback or wrong pack");
            }
            check(mc.player.getMainArm() == hand && mc.getCameraEntity() == mc.player && !mc.options.hideGui
                    && mc.options.getCameraType().isFirstPerson(), "Viewer changed");
            System.out.println("WRIST_PIPELINE pack=" + pack + " enabled=" + enabled + " hand=" + hand.name());
        } catch (ReflectiveOperationException problem) {
            throw new AssertionError("Cannot verify Iris", problem);
        }
    }

    private static String coords(Vector3f value) {
        return value.x + "," + value.y + "," + value.z;
    }

    private void frame(RenderFrameEvent.Post event) {
        if (done || shot == null || shot.finished || !WristFrames.live) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.getOverlay() != null || mc.player == null) return;
        try {
            int tick = mc.player.tickCount;
            var pose = WristFrames.sample;
            boolean vanilla = shot.name.startsWith("vanilla-");
            if (vanilla) {
                check(WristFrames.draws == 0 && WristFrames.vanilla == 1
                        && BladeMotionPlayer.pose(mc.player, .5F) == null, "Custom blade leaked onto sword");
            } else check(WristFrames.draws == 1 && pose != null,
                    "Expected one hand draw " + WristFrames.problem + " " + WristFrames.diagnostic());
            if (shot.count == 0) System.out.println("WRIST_HAND_PASS shot=" + shot.name + " " + WristFrames.diagnostic());
            check(mc.player.getMainArm() == shot.arm && mc.player.getOffhandItem().is(OFF_HAND_BLOCK), "Hands changed");
            boolean active = shot.received >= 0;
            float age = active ? mc.level.getGameTime() - shot.received + pose.partial() + shot.catchUp : -1;
            // The first two real draws are mandatory even if both arrived within the same game tick.
            if (shot.last != tick) shot.sameTick = 0;
            if (shot.last == tick && (!active || shot.cutFrames >= 2 && (age >= 2 || shot.sameTick >= 4))) return;
            shot.last = tick;
            shot.sameTick++;
            if (active) shot.cutFrames++;
            String step = vanilla ? "sword" : active ? "cut" : shot.input ? "pressed" : "idle";
            if (!shot.input) shot.before++;
            if (vanilla || active && age >= shot.strike + 8 && pose.home() > .999F) shot.finished = true;
            String name = String.format(Locale.ROOT, "%s-%03d", shot.name, shot.count++);
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> writes.incrementAndGet());
            photos++;
            System.out.println("WRIST_FRAME name=" + name + " tick=" + tick + " nanos=" + (vanilla ? System.nanoTime() : pose.nanos())
                    + " arm=" + shot.arm + " state=" + step + " draws=" + WristFrames.draws
                    + " age=" + age + " windup=" + BladeCombatClient.motionStatus(mc).windupTicks()
                    + (vanilla ? "" : " partial=" + pose.partial() + " equip=" + pose.equip() + " home=" + pose.home()
                    + " roll=" + pose.roll() + " weight=" + pose.weight() + " tip=" + coords(pose.tip())
                    + " grip=" + coords(pose.grip()) + " raw=" + coords(pose.raw()) + " prior=" + coords(pose.previous())
                    + " jump=" + pose.step()
                    + " direct=" + pose.rawStep() + " clock=" + pose.clock() + " gap=" + pose.gap()));
        } catch (Throwable error) {
            if (problem == null) Screenshot.grab(mc.gameDirectory, "failed-hand.png", mc.getMainRenderTarget(), message -> {});
            problem = error.toString();
        }
    }

    private void tick(ClientTickEvent.Post ignored) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(world);
            if (!opened && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("forge18/wrist-showcase")
                        && world.equals("absmod-wrist-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && Files.notExists(save)
                        && Files.notExists(folder.resolve("config/absmod-blade-view.json")), "Not a fresh QA folder");
                check(mc.getLanguageManager().getSelected().equals("zh_cn"), "Unexpected locale");
                var jar = ModList.get().getModFileById("absmod").getFile().getFilePath().toRealPath();
                check(jar.getParent().equals(folder.resolve("mods").toRealPath()), "Loaded external game classes");
                var digest = MessageDigest.getInstance("SHA-256");
                try (var stream = Files.newInputStream(jar)) {
                    byte[] buffer = new byte[65536];
                    int count;
                    while ((count = stream.read(buffer)) > 0) digest.update(buffer, 0, count);
                }
                String sha = HexFormat.of().formatHex(digest.digest());
                check(sha.equals(System.getProperty("absmod.wristJarHash")), "Different loaded JAR");
                System.out.println("WRIST_ARTIFACT world=" + world + " jar=" + jar.getFileName() + " sha256=" + sha);
                opened = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.options.autoJump().set(false);
                mc.options.mainHand().set(HumanoidArm.RIGHT);
                mc.getWindow().setWindowed(1280, 720);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBLOOT).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                        Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(34811L, false, false),
                        ctx -> ctx.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
                return;
            }
            var server = mc.getSingleplayerServer();
            if (!opened || server == null || mc.level == null || mc.player == null || mc.player.tickCount < 50) return;
            if (!live && (mc.getOverlay() != null || mc.screen != null)) return;
            check(!server.isPublished() && server.getPlayerCount() == 1 && server.getWorldData().getLevelName().equals(world)
                    && server.getWorldPath(LevelResource.ROOT).toRealPath().equals(save), "Not the isolated world");
            live = true;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            check(problem == null && WristFrames.problem == null, problem + " " + WristFrames.problem);
            if (delay > 0) { --delay; return; }
            check(++busy < 360, "Timeout at " + mc.screen);
            if (mc.getOverlay() != null || mc.screen != null) return;
            if (queue.isEmpty()) {
                if (writes.get() != photos) return;
                check(shot == null && ids.size() == 11 && !mc.options.keyAttack.isDown(), "Bad finish");
                System.out.println("WRIST_PASS photos=" + photos + " acks=" + ids.size());
                done = true;
                mc.stop();
                return;
            }
            if (queue.getFirst().run().test(mc)) {
                busy = 0;
                delay = queue.removeFirst().delay();
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("WRIST_FAIL " + (queue.isEmpty() ? "finish" : queue.getFirst().name()) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
