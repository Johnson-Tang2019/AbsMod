package test.local.absfield;

import com.abyssredemption.absmod.combat.BladeAttackExecutor;
import com.abyssredemption.absmod.combat.BladeStun;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import java.nio.file.Files;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import twilightforest.entity.boss.Hydra;
import twilightforest.entity.boss.HydraHead;

/** Deterministic contact checks. These are separate from the field trials in natural structures. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class MultipartChecks {
    private final String world = System.getProperty("absmod.balanceField", "");
    private boolean launched;
    private volatile boolean done;
    private Hydra hydra;
    private int tick, hits;
    private float applied, scale;
    private ItemStack staff;

    public MultipartChecks() {
        if (!world.matches("absmod-balance-[0-9]+")) throw new IllegalStateException("Fresh test world required");
        NeoForge.EVENT_BUS.addListener(this::boot);
        NeoForge.EVENT_BUS.addListener(this::advance);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() == hydra && event.getSource().getEntity() instanceof ServerPlayer)
                scale = event.getAmount() / event.getOriginalAmount();
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post event) -> {
            if (event.getEntity() == hydra && event.getSource().getEntity() instanceof ServerPlayer) {
                ++hits;
                applied += event.getNewDamage();
            }
        });
    }

    private static void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }

    private void boot(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done) {
            mc.stop();
            return;
        }
        if (launched || !(mc.screen instanceof TitleScreen)) return;
        require(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "Existing world");
        launched = true;
        mc.options.pauseOnLostFocus = false;
        mc.createWorldOpenFlows().createFreshLevel(world,
                new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.EASY, false,
                        new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(314159, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static ItemStack item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:" + id)).orElseThrow().getDefaultInstance();
    }

    private void advance(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (done || !launched || !server.getWorldData().getLevelName().equals(world) || server.getPlayerCount() != 1) return;
        try {
            step(server.getPlayerList().getPlayers().getFirst());
        } catch (Throwable error) {
            System.out.println("FIELD_FAIL tick=" + tick + " " + error);
            error.printStackTrace(System.out);
            done = true;
        }
    }

    private HydraHead position(ServerPlayer player, double extra) {
        for (var container : hydra.hc) {
            if (!container.isActive() || container.isDead()) continue;
            var head = container.headEntity;
            Vec3 middle = head.getBoundingBox().getCenter();
            var outward = middle.subtract(hydra.position()).multiply(1, 0, 1).normalize();
            var eye = middle.add(outward.scale(head.getBbWidth() * .5 + extra));
            player.teleportTo(player.serverLevel(), eye.x, eye.y - player.getEyeHeight(), eye.z, Set.of(), 0, 0);
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
            player.lookAt(EntityAnchorArgument.Anchor.EYES, middle);
            if (extra > 3 || BladeAttackExecutor.pick(player) instanceof EntityHitResult r && r.getEntity() == head) return head;
        }
        throw new IllegalStateException("No visible active head");
    }

    private void step(ServerPlayer player) {
        ++tick;
        var level = player.serverLevel();
        if (tick == 60) {
            for (var p : BlockPos.betweenClosed(-17, 80, -17, 17, 80, 17))
                level.setBlockAndUpdate(p, Blocks.OBSIDIAN.defaultBlockState());
            player.teleportTo(level, 0, 81, 12, Set.of(), 180, 0);
            hydra = (Hydra) BuiltInRegistries.ENTITY_TYPE.getOptional(
                    ResourceLocation.parse("twilightforest:hydra")).orElseThrow().create(level);
            hydra.moveTo(.5, 81, .5, 0, 0);
            require(level.addFreshEntity(hydra) && hydra.getHealth() == hydra.getMaxHealth(), "Fresh Hydra");
            staff = item("blossom_staff_stage_5");
            player.setItemSlot(EquipmentSlot.MAINHAND, staff);
        }
        if (tick == 88) {
            var head = position(player, 6);
            Vec3 mid = player.getEyePosition().lerp(head.getBoundingBox().getCenter(), .35);
            var block = BlockPos.containing(mid);
            level.setBlockAndUpdate(block, Blocks.OBSIDIAN.defaultBlockState());
            float before = hydra.getHealth();
            player.gameMode.useItem(player, level, staff, InteractionHand.MAIN_HAND);
            require(staff.getDamageValue() == 1 && hydra.getHealth() == before && hits == 0, "Wall must block the spell");
            level.setBlockAndUpdate(block, Blocks.AIR.defaultBlockState());
            System.out.println("FIELD_WALL blocked=1");
        }
        if (tick == 112) {
            var head = position(player, 1.3);
            float before = hydra.getHealth();
            player.gameMode.useItem(player, level, staff, InteractionHand.MAIN_HAND);
            float loss = before - hydra.getHealth();
            System.out.println("FIELD_STAFF mouth=" + head.getMouthOpen() + " loss=" + loss + " hits=" + hits);
            require(hits == 1 && loss > 0 && Math.abs(loss - applied) < .001 && staff.getDamageValue() == 2,
                    "One real spell and one damage application");
            require(Math.abs(loss - (head.getMouthOpen() > .5 ? 17 : 2)) < .001, "Twilight mouth reduction");
            var blade = item("meow_blade_stage_5");
            BladeSoulService.initialize(BladeSoulStore.forInitialization(player.server), blade, player.getUUID());
            player.setItemSlot(EquipmentSlot.MAINHAND, blade);
        }
        if (tick == 119) {
            var head = position(player, 1.3);
            var hit = BladeAttackExecutor.pick(player);
            require(hit instanceof EntityHitResult entity && entity.getEntity() == head, "Blade ray must hit actual head");
            float before = hydra.getHealth();
            boolean accepted = BladeAttackExecutor.attack(player, hit);
            System.out.println("FIELD_BLADE accepted=" + accepted + " scale=" + scale + " loss="
                    + (before - hydra.getHealth()) + " hits=" + hits + " wear=" + player.getMainHandItem().getDamageValue());
            require(accepted && hits == 2 && before > hydra.getHealth(), "Part must acknowledge exactly one primary loss");
            require(Math.abs(scale - .84F) < .0001 && player.getMainHandItem().getDamageValue() == 1,
                    "Tier V scale and durability must apply once");
            require(!BladeStun.apply(hydra) && !BladeStun.active(hydra), "No boss stun");
            System.out.println("FIELD_PASS multipart=hydra wall=1 staff=1 blade=1 stun=0");
            done = true;
        }
    }
}
