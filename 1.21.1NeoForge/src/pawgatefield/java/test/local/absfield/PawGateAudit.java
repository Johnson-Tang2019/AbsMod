package test.local.absfield;

import static test.local.absfield.PawGateField.*;

import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Observe natural criteria and FTB updates. Never submit a quest or backfill a player's advancement. */
final class PawGateAudit {
    static final long PAW = 0x0D575533E7E4BE32L, TASK = 0x7EBCDA2AD3FDFD82L;
    private static final long DARK = 0x1956B7BEEE9F4513L, NORMAL = 0x10D294E7E7DE7BAAL;
    private static final List<String> GOALS = List.of("dark_stage_1", "paw_crystal", "normal_stage_1");
    volatile int personal, quests, selected = -1;
    volatile long engraved, normal, now;
    volatile Throwable failure;
    private ServerPlayer owner;
    private int clicks, pickups, recipes;
    private ItemStack blade, original, crystal;
    private String previous;

    PawGateAudit() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::observe);
        bus.addListener((PlayerEvent.ItemCraftedEvent event) -> {
            if (event.getEntity() != owner) return;
            var result = event.getCrafting();
            System.out.println("PAW_CRAFT tick=" + time() + " item=" + BuiltInRegistries.ITEM.getKey(result.getItem()));
            recipes++;
            if (result.is(item("meow_blade"))) normal = time();
        });
        bus.addListener((ItemEntityPickupEvent.Post event) -> {
            if (event.getPlayer() == owner && event.getOriginalStack().is(item("paw_crystal"))) pickups++;
        });
        bus.addListener(EventPriority.LOWEST, true, PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getEntity() != owner || !event.getPos().equals(SMITH)) return;
            clicks++;
            if (event.getHand() == InteractionHand.MAIN_HAND && event.isCanceled() && owner.getMainHandItem() == blade
                    && owner.getOffhandItem().isEmpty() && owner.getInventory().countItem(item("paw_crystal")) == 1) {
                engraved = time();
                crystal = owner.getInventory().items.stream().filter(s -> s.is(item("paw_crystal"))).findFirst().orElseThrow();
                System.out.println("PAW_ENGRAVE tick=" + engraved + " accepted=true offhand=0 paw=1");
            }
        });
    }

    static Item item(String key) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:" + key)).orElseThrow();
    }

    private long time() { return owner.serverLevel().getGameTime(); }

    private int progress() {
        int flags = 0;
        for (int i = 0; i < GOALS.size(); ++i) {
            var id = ResourceLocation.parse("absmod:progression/" + GOALS.get(i));
            var adv = owner.server.getAdvancements().get(id);
            check(adv != null, "Missing " + id);
            if (owner.getAdvancements().getOrStartProgress(adv).isDone()) flags |= 1 << i;
        }
        return flags;
    }

    private static int completed(TeamData team) {
        return (team.getCompletedTime(DARK).isPresent() ? 1 : 0) | (team.getCompletedTime(PAW).isPresent() ? 2 : 0)
                | (team.getCompletedTime(NORMAL).isPresent() ? 4 : 0);
    }

    void prepare(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.submit(() -> {
            owner = server.getPlayerList().getPlayer(id);
            var bag = owner.getInventory();
            check(progress() == 0 && bag.isEmpty() && completed(ServerQuestFile.INSTANCE.getTeamData(owner).orElseThrow()) == 0,
                    "Expected empty survival start");
            var level = owner.serverLevel();
            for (int x = 4; x <= 12; x++) for (int z = 5; z <= 13; z++)
                level.setBlockAndUpdate(new BlockPos(x, 99, z), Blocks.CHERRY_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(TABLE, Blocks.CRAFTING_TABLE.defaultBlockState());
            level.setBlockAndUpdate(SMITH, Blocks.SMITHING_TABLE.defaultBlockState());
            owner.teleportTo(8.5, 100, 10.5);
            owner.fallDistance = 0;
            bag.setItem(9, new ItemStack(Items.NETHERITE_SWORD));
            bag.setItem(10, new ItemStack(Items.CRYING_OBSIDIAN, 4));
            bag.setItem(11, new ItemStack(Items.PURPLE_DYE));
            bag.setItem(12, new ItemStack(Items.DIAMOND_SWORD));
            bag.setItem(13, new ItemStack(Items.AMETHYST_SHARD, 4));
            bag.setItem(14, new ItemStack(Items.COD));
            bag.setItem(15, new ItemStack(Items.PINK_DYE));
            owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.AMETHYST_SHARD));
            owner.inventoryMenu.broadcastChanges();
            System.out.println("PAW_SETUP owner=" + id + " tick=" + time());
        }).join();
    }

    private void observe(PlayerTickEvent.Post event) {
        if (event.getEntity() != owner || failure != null) return;
        try {
            check(owner.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && owner.isAlive(), "Mode changed");
            var file = ServerQuestFile.INSTANCE;
            var team = file.getTeamData(owner).orElseThrow();
            var bag = owner.getInventory();
            selected = bag.selected;
            var current = bag.getItem(0);
            if (blade == null && current.is(item("dark_meow_blade"))) {
                blade = current;
                original = current.copy();
                check(owner.getOffhandItem().is(Items.AMETHYST_SHARD) && owner.getOffhandItem().getCount() == 1,
                        "Expected one amethyst in offhand");
            }
            if (engraved > 0) {
                check(current == blade && ItemStack.matches(original, current), "Changed original dark sword");
                check(bag.items.stream().anyMatch(s -> s == crystal) && bag.countItem(item("paw_crystal")) == 1
                        && owner.getOffhandItem().isEmpty() && pickups == 0 && clicks == 1, "Paw continuity or cost");
            }
            personal = progress();
            quests = completed(team);
            String value = "personal=" + personal + " ftb=" + quests + " progress=" + team.getProgress(TASK)
                    + " paw=" + bag.countItem(item("paw_crystal")) + " normal=" + bag.countItem(item("meow_blade"))
                    + " dark=" + bag.countItem(item("dark_meow_blade")) + " offhand=" + owner.getOffhandItem().getCount();
            if (!value.equals(previous)) System.out.println("PAW_STATE tick=" + time() + " " + value);
            previous = value;
            now = time();
        } catch (Throwable error) {
            failure = error;
        }
    }

    void confirm(Minecraft mc, String phase, int expected) {
        var file = ClientQuestFile.getInstance();
        var target = file.getQuest(PAW);
        var team = file.selfTeamData;
        var deps = target.streamDependencies().map(q -> q.getCodeString()).toList();
        check(deps.equals(List.of("10D294E7E7DE7BAA")) && target.getTasks().size() == 1
                && target.getTasks().iterator().next().getCodeString().equals("7EBCDA2AD3FDFD82"), "Changed gate");
        int client = completed(team);
        boolean done = (client & 2) != 0;
        check(client == quests && personal == expected && team.getTeamId().equals(mc.player.getUUID())
                && team.isCompleted(target) == done && team.getCompletedTime(TASK).isPresent() == done
                && team.getProgress(TASK) == (done ? 1 : 0), "Unexpected client task data");
        mc.getSingleplayerServer().submit(() -> {
            var saved = ServerQuestFile.INSTANCE.getTeamData(owner).orElseThrow();
            long stamp = saved.getCompletedTime(PAW).map(java.util.Date::getTime).orElse(0L);
            check(completed(saved) == client && saved.getCompletedTime(TASK).isPresent() == done
                    && saved.getProgress(TASK) == (done ? 1 : 0) && recipes == (expected == 3 ? 1 : 2)
                    && pickups == 0 && clicks == 1 && engraved > 0, "Unexpected server evidence");
            System.out.println("PAW_CONFIRM phase=" + phase + " tick=" + time() + " personal=" + expected
                    + " server=" + quests + " client=" + client + " progress=" + saved.getProgress(TASK)
                    + " clicks=" + clicks + " pickups=" + pickups + " recipes=" + recipes + " timestamp=" + stamp);
        }).join();
    }
}
