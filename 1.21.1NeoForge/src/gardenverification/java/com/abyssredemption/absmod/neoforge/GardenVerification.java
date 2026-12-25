package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.client.animation.FinisherMotion;
import com.abyssredemption.absmod.garden.*;
import com.abyssredemption.absmod.registry.CherryGarden;
import com.abyssredemption.daomod.event.ModEvent;
import com.abyssredemption.daomod.registry.ModAttachments;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value="absmod", dist=Dist.CLIENT)
public final class GardenVerification {
    private static final BlockPos ROOT = new BlockPos(36, 180, 40);
    private static final BlockPos BURNER = ROOT.west(4);
    private final String world = System.getProperty("absmod.gardenWorld");
    private final boolean reopen = Boolean.getBoolean("absmod.gardenReopen");
    private boolean opened, sawCut;
    private int frame, ticks, phase;
    private TrialGuard rival;
    private boolean avoidedDraw, avoidedSweep;
    private float before;
    private int strikes;

    public GardenVerification() {
        check(world.matches("absmod-arena-[0-9]+"), "disposable world required");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        if (!opened && client.screen instanceof TitleScreen) {
            opened = true;
            client.options.pauseOnLostFocus = false;
            client.options.hideGui = true;
            client.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
            client.getWindow().setWindowed(1080,700);
            client.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("Missing garden copy"); });
        }
        if (!opened) return;
        check(++frame < 1700, "garden timeout " + phase);
        var server = client.getSingleplayerServer();
        if (client.player == null || server == null || client.level == null || client.player.tickCount < 25) return;
        server.submit(() -> step(server.getPlayerList().getPlayers().getFirst())).join();
        if (phase == 3 && ticks == 65) photo(client,"tree");
        if (phase == 5 && ticks == 25) photo(client,"guide");
        if (phase == 6 && ticks == 13) photo(client, "guard");
        if (phase == 6 && ticks == 29) photo(client, "draw");
        if (phase == 6 && ticks == 35) client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        if (phase == 8) client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        if (phase == 12 && ticks == 14) photo(client, "sweep");
        if (phase == 7 && FinisherMotion.playing(client.player)) {
            sawCut = true;
            if (ticks == 4 || ticks == 8 || ticks == 12) photo(client,"cut-"+ticks);
        }
        if (phase == 99) client.stop();
    }

    private void photo(Minecraft client, String name) {
        client.getToasts().clear();
        Screenshot.grab(client.gameDirectory,"garden-"+name+".png",client.getMainRenderTarget(),ignored->{});
    }

    private void step(ServerPlayer p) {
        var level = p.serverLevel();
        var data = p.getData(ModAttachments.CULTIVATION);
        ticks++;
        if (phase == 0 && reopen) {
            check(GardenPath.unlocked(p) && data.getRealmProgress() > 0, "Dao data survives reopen");
            check(level.getBlockState(ROOT).is(Blocks.CHERRY_LOG), "tree persists");
            check(level.getBlockEntity(BURNER) instanceof GardenTimer timer && timer.remaining(level)>0, "diffuser persists");
            System.out.println("GARDEN_REOPEN_PASS");
            if (Boolean.getBoolean("absmod.gardenPrepareLegacy")) {
                // Keep real DaoMod progress, removing only our gate in this disposable world.
                p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG)
                        .remove("absmod_cultivation");
                check(!GardenPath.unlocked(p), "legacy character prepared");
                System.out.println("GARDEN_LEGACY_PREPARED");
            }
            move(p,p.server.getLevel(CherryArena.DIMENSION),GardenDuel.GUIDE.south(3));
            phase=90;
            ticks=0;
            return;
        }
        if (phase==90 && ticks>=55) {
            var area=new AABB(GardenDuel.GUIDE).inflate(16);
            check(level.getEntitiesOfClass(GardenGuide.class,area).size()==1,"exactly one migrated attendant");
            check(level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,area).isEmpty(),"no former guide");
            var original=new net.minecraft.world.entity.npc.Villager(net.minecraft.world.entity.EntityType.VILLAGER,level);
            original.moveTo(GardenDuel.GUIDE.west(2),0,0);
            check(level.addFreshEntity(original),"unrelated villager preserved");
            original.discard();
            var old=new net.minecraft.world.entity.monster.Husk(net.minecraft.world.entity.EntityType.HUSK,level);
            old.moveTo(GardenDuel.GUIDE.west(2),0,0);
            old.getPersistentData().putUUID("absmod_duelist_owner",p.getUUID());
            check(!level.addFreshEntity(old),"stale trial retired");
            int previousLights=p.getInventory().countItem(item("cherry_blossom_lantern").getItem());
            var cushion=BuiltInRegistries.ITEM.get(ResourceLocation.parse("abyssredemptiondaomod:putuan"));
            int previous=p.getInventory().countItem(cushion);
            p.interactOn(guide(level),InteractionHand.MAIN_HAND);
            check(p.getInventory().countItem(cushion)==previous,"no duplicate Dao reward");
            check(p.getInventory().countItem(item("cherry_blossom_lantern").getItem())==previousLights,"no duplicate lantern after reload");
            System.out.println("COURT_MIGRATION_PASS");
            move(p,p.server.overworld(),ROOT.west(2));
            phase=16;
            ticks=0;
            return;
        }
        if (phase == 0) {
            p.setGameMode(GameType.CREATIVE);
            p.server.setDifficulty(Difficulty.NORMAL, true);
            p.getInventory().clearContent();
            p.server.overworld().setBlockAndUpdate(ROOT.west(2).below(),Blocks.GRASS_BLOCK.defaultBlockState());
            move(p, p.server.overworld(), ROOT.west(2));
            advance();
        } else if (phase == 1 && ticks > 45) {
            check(!GardenPath.unlocked(p),"new character starts locked");
            ModEvent.increaseRealmProgress(p, 50);
            check(data.getRealmProgress()==0, "locked progress");
            var ftb=ServerQuestFile.INSTANCE;
            check(ftb.getChapter(0x1C4E810187B7DDC2L).getQuests().size()==175, "garden chapter");
            for (long id : new long[]{0x3C00000000000000L,0x3E00000000000000L,0x1100000000000001L})
                check(ftb.getChapter(id)!=null, "DaoMod chapter " + id);
            for (int x=-6;x<=3;x++) for (int z=-4;z<=4;z++) level.setBlockAndUpdate(ROOT.offset(x,-1,z),Blocks.GRASS_BLOCK.defaultBlockState());
            move(p,level,ROOT.west(2));
            p.setGameMode(GameType.SURVIVAL);
            p.setHealth(p.getMaxHealth());
            checkRecipes(p);
            checkLeafDrops(p);
            p.addItem(item("cherry_crystal"));
            p.addItem(item("raw_rose_gold"));
            p.getInventory().selected = 4;
            var log = ROOT.north();
            level.setBlockAndUpdate(log,Blocks.CHERRY_LOG.defaultBlockState());
            hold(p,item("cherry_axe"));
            check(level.getBlockState(log).getDestroyProgress(p,level,log)>=1, "instant chop");
            check(p.gameMode.destroyBlock(log) && p.getMainHandItem().getDamageValue()==0 && GardenPath.done(p,"cherry_harvest"), "free chop");
            level.setBlockAndUpdate(log,Blocks.OAK_LOG.defaultBlockState());
            check(p.gameMode.destroyBlock(log) && p.getMainHandItem().getDamageValue()==1,"oak wear");
            hold(p,item("cherry_incense"));
            p.removeAllEffects();
            p.gameMode.useItem(p,level,p.getMainHandItem(),InteractionHand.MAIN_HAND);
            check(p.hasEffect(MobEffects.REGENERATION) && p.getMainHandItem().is(Items.GLASS_BOTTLE),"hand incense");
            level.setBlockAndUpdate(BURNER,CherryGarden.DIFFUSER.get().defaultBlockState());
            hold(p,item("sun_incense"));
            use(p,BURNER);
            check(p.getMainHandItem().is(Items.GLASS_BOTTLE),"diffuser bottle");
            hold(p,item("rose_incense"));
            use(p,BURNER);
            check(p.getMainHandItem().is(item("rose_incense").getItem()),"busy diffuser");
            level.setBlockAndUpdate(ROOT,CherryGarden.SAPLING.get().defaultBlockState());
            advance();
        } else if (phase == 2 && ticks > 12) {
            var timer=(GardenTimer)level.getBlockEntity(ROOT);
            check(timer.remaining(level)==26280-ticks || Math.abs(timer.remaining(level)+ticks-26280)<4,"growth clock "+timer.remaining(level));
            hold(p,new ItemStack(Items.BONE_MEAL));
            use(p,ROOT);
            check(p.getMainHandItem().getCount()==1 && timer.remaining(level)>26250,"bone meal ignored");
            check(p.hasEffect(MobEffects.MOVEMENT_SPEED),"diffuser pulse");
            // Simulate the end of the countdown in the isolated fixture only.
            var tag=timer.saveWithoutMetadata(level.registryAccess());
            tag.putLong("Deadline",level.getGameTime());
            timer.loadWithComponents(tag,level.registryAccess());
            level.setBlockAndUpdate(ROOT.above(),Blocks.GLASS.defaultBlockState());
            level.getBlockState(ROOT).tick(level,ROOT,level.random);
            check(level.getBlockState(ROOT.above()).is(Blocks.GLASS) && level.getBlockEntity(ROOT)==timer,"blocked growth");
            level.removeBlock(ROOT.above(),false);
            level.getBlockState(ROOT).tick(level,ROOT,level.random);
            check(level.getBlockState(ROOT).is(Blocks.CHERRY_LOG) && level.getBlockState(ROOT.above(17)).is(Blocks.CHERRY_LOG),"giant trunk");
            check(GardenPath.done(p,"giant_bloom"),"giant bloom criterion");
            p.setGameMode(GameType.CREATIVE);
            p.getAbilities().flying=true;
            p.onUpdateAbilities();
            move(p,level,ROOT.south(27).above(9));
            System.out.println("GARDEN_ORE_INCENSE_AXE_TREE_PASS");
            advance();
        } else if (phase==3 && ticks>80) {
            p.teleportTo(p.server.getLevel(CherryArena.DIMENSION),4.5,70,41.3,Set.of(),180,14);
            advance();
        } else if (phase==4 && ticks>35) {
            p.setGameMode(GameType.SURVIVAL);
            hold(p,new ItemStack(Items.DIAMOND_SWORD));
            advance();
        } else if (phase==5 && ticks>35) {
            var guide=guide(level);
            p.interactOn(guide,InteractionHand.MAIN_HAND);
            p.interactOn(guide,InteractionHand.MAIN_HAND);
            var guards=level.getEntitiesOfClass(TrialGuard.class,new AABB(GardenDuel.GUIDE).inflate(40),g->GardenDuel.belongsTo(g,p));
            check(guards.size()==1,"one personalized guard");
            var guard=guards.getFirst();
            check(guard.getType()==TrialGuard.type() && guide.getType()==GardenGuide.type(), "custom court types");
            before=p.getHealth();
            rival=guard;
            var arrow=new Arrow(level,p,new ItemStack(Items.ARROW),null);
            check(!guard.hurt(level.damageSources().arrow(arrow,p),4),"arrow rejected");
            hold(p,item("blossom_staff"));
            check(!p.gameMode.useItem(p,level,p.getMainHandItem(),InteractionHand.MAIN_HAND).consumesAction(),"staff blocked");
            hold(p,new ItemStack(Items.DIAMOND_SWORD));
            move(p,level,guard.blockPosition().south(2));
            p.teleportTo(level,guard.getX(),guard.getY(),guard.getZ()+2.6,Set.of(),180,14);
            p.removeAllEffects();
            before=p.getHealth();
            advance();
        } else if (phase==6 && ticks>40) {
            check(p.getHealth()<before || strikes>0,"real guard strike");
            if (ticks%14==0) {
                move(p,level,rival.blockPosition().south(2));
                p.attack(rival);
                strikes++;
                if (rival.isDeadOrDying()) {
                    check(GardenPath.done(p,"garden_duel"),"melee victory");
                    System.out.println("COURT_FIRST_PASS strikes="+strikes);
                    advance();
                }
            }
        } else if (phase==7 && ticks>30) {
            check(sawCut,"finisher packet and animation");
            move(p,level,GardenDuel.GUIDE.south(2));
            var storage = p.getInventory().items;
            var filled = new ArrayList<Integer>();
            for (int i=0; i<storage.size(); i++) {
                if (!storage.get(i).isEmpty()) continue;
                storage.set(i,new ItemStack(Items.STONE,64));
                filled.add(i);
            }
            p.interactOn(guide(level),InteractionHand.MAIN_HAND);
            check(!GardenPath.unlocked(p), "retain reward when inventory full");
            for (int slot : filled) storage.set(slot,ItemStack.EMPTY);
            p.interactOn(guide(level),InteractionHand.MAIN_HAND);
            p.interactOn(guide(level),InteractionHand.MAIN_HAND);
            check(GardenPath.unlocked(p),"Dao unlocked");
            var cushion=BuiltInRegistries.ITEM.get(ResourceLocation.parse("abyssredemptiondaomod:putuan"));
            check(p.getInventory().countItem(cushion)==1,"exactly one cushion");
            move(p,p.server.overworld(),ROOT.west(2));
            var seat=ROOT.west(3);
            var slot = p.getInventory().findSlotMatchingItem(new ItemStack(cushion));
            hold(p,p.getInventory().removeItem(slot,1));
            use(p,seat.below());
            hold(p,ItemStack.EMPTY);
            use(p,seat);
            check(p.isPassenger(),"DaoMod meditation seat");
            check(!GardenPath.done(p,"first_meditation"), "sitting alone does not count");
            advance();
        } else if (phase==8 && ticks>=125) {
            check(data.getRealmProgress()>0 && GardenPath.done(p,"first_meditation"),"DaoMod meditation");
            var file = ServerQuestFile.INSTANCE;
            var team = file.getTeamData(p).orElseThrow();
            for (long id = 0x71E0E638CC9A9001L; id <= 0x71E0E638CC9A900AL; id++)
                check(team.isCompleted(file.getQuest(id)), "FTB garden " + Long.toHexString(id));
            System.out.println("GARDEN_QUEST_PASS count=10");
            p.stopRiding();
            System.out.println("GARDEN_DUEL_DAO_PASS progress="+data.getRealmProgress());
            advance();
        } else if (phase==9 && ticks>8) {
            check(level.getEntitiesOfClass(net.minecraft.world.entity.decoration.ArmorStand.class,
                    p.getBoundingBox().inflate(3), seat->seat.getTags().contains("daomod_seat")).isEmpty(),"seat cleanup");
            System.out.println("GARDEN_SEAT_CLEANUP_PASS");
            move(p,p.server.getLevel(CherryArena.DIMENSION), GardenDuel.GUIDE.south(3));
            advance();
        } else if (phase==10 && ticks>40) {
            p.setHealth(p.getMaxHealth());
            hold(p,ItemStack.EMPTY);
            p.setShiftKeyDown(true);
            p.interactOn(guide(level),InteractionHand.MAIN_HAND);
            p.setShiftKeyDown(false);
            rival=level.getEntitiesOfClass(TrialGuard.class,new AABB(GardenDuel.GUIDE).inflate(40),
                    g->g.belongsTo(p) && g.advanced()).getFirst();
            before=p.getHealth();
            hold(p,new ItemStack(Items.DIAMOND_SWORD));
            move(p,level,rival.blockPosition().south(2));
            advance();
        } else if (phase==11) {
            if (rival.stance()==TrialGuard.DRAW && !avoidedDraw) {
                move(p,level,rival.blockPosition().east(2));
                avoidedDraw=true;
            } else if (rival.stance()==TrialGuard.CLEAVE) {
                check(avoidedDraw && p.getHealth()==before,"dodge first cut");
                p.teleportTo(level,rival.getX()+4.3,rival.getY(),rival.getZ()-1.25,Set.of(),74,9);
                avoidedSweep=true;
                advance();
            }
        } else if (phase==12 && ticks>23) {
            check(avoidedSweep && p.getHealth()==before,"dodge sweep");
            System.out.println("COURT_DODGE_PASS");
            strikes=0;
            advance();
        } else if (phase==13 && ticks%14==0) {
            move(p,level,rival.blockPosition().south(2));
            p.attack(rival);
            strikes++;
            if (rival.isDeadOrDying()) {
                check(GardenPath.done(p,"petal_mastery"),"advanced victory");
                move(p,level,GardenDuel.GUIDE.south(3));
                advance();
            }
        } else if (phase==14 && ticks>22) {
            var lantern=item("cherry_blossom_lantern").getItem();
            int previous=p.getInventory().countItem(lantern);
            var storage = p.getInventory().items;
            var filled = new ArrayList<Integer>();
            for (int i=0; i<storage.size(); i++) {
                if (!storage.get(i).isEmpty()) continue;
                storage.set(i,new ItemStack(Items.STONE,64));
                filled.add(i);
            }
            p.interactOn(guide(level),InteractionHand.MAIN_HAND);
            check(!GardenPath.done(p,"return_lantern"),"lantern retained with full inventory");
            for (int slot : filled) storage.set(slot,ItemStack.EMPTY);
            p.interactOn(guide(level),InteractionHand.MAIN_HAND);
            p.interactOn(guide(level),InteractionHand.MAIN_HAND);
            check(p.getInventory().countItem(lantern)==previous+1 && GardenPath.done(p,"return_lantern"),"single lantern");
            advance();
        } else if (phase==15 && ticks>30) {
            var file=ServerQuestFile.INSTANCE;
            var team=file.getTeamData(p).orElseThrow();
            for(long id=0x71E0E638CC9A900BL;id<=0x71E0E638CC9A900DL;id++)
                check(team.isCompleted(file.getQuest(id)), "FTB court " + Long.toHexString(id));
            hold(p,ItemStack.EMPTY);
            p.setShiftKeyDown(true);
            p.interactOn(guide(level),InteractionHand.MAIN_HAND);
            p.setShiftKeyDown(false);
            rival=level.getEntitiesOfClass(TrialGuard.class,new AABB(GardenDuel.GUIDE).inflate(40),
                    g->g.belongsTo(p) && g.advanced() && g.isAlive()).getFirst();
            System.out.println("COURT_MASTERY_LANTERN_FTB_PASS strikes="+strikes);
            move(p,p.server.overworld(),ROOT.west(2));
            advance();
        } else if (phase==16 && ticks>30) {
            check(rival==null || !rival.isAlive(), "abandoned sparring partner removed");
            phase=99;
        }
    }

    private static void checkLeafDrops(ServerPlayer player) {
        var leaf = Blocks.CHERRY_LEAVES.defaultBlockState();
        int ordinary = 0;
        for (int trial = 1; trial <= 300000; trial++) {
            var drops = Block.getDrops(leaf,player.serverLevel(),ROOT,null);
            boolean sapling = drops.stream().anyMatch(stack -> stack.is(Items.CHERRY_SAPLING));
            if (sapling) ordinary++;
            for (var stack : drops) {
                if (stack.is(CherryGarden.SAPLING.get().asItem())) {
                    check(sapling, "bonus must not consume the ordinary sapling");
                    player.addItem(stack.copy());
                    System.out.println("GARDEN_LEAF_LOOT_PASS leaves="+trial+" saplings="+ordinary);
                    return;
                }
            }
        }
        throw new AssertionError("No giant cherry sapling from "+ordinary+" ordinary saplings");
    }

    private static void checkRecipes(ServerPlayer player) {
        for (var name : List.of("cherry_ore","rose_gold_ore")) {
            check(player.registryAccess().registryOrThrow(Registries.PLACED_FEATURE).containsKey(ResourceLocation.parse("absmod:"+name)),name);
            var state=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("absmod:"+name)).defaultBlockState();
            var drops=Block.getDrops(state,player.serverLevel(),ROOT,null,player,new ItemStack(Items.IRON_PICKAXE));
            check(drops.size()==1 && drops.getFirst().is(item(name.equals("cherry_ore")?"cherry_crystal":"raw_rose_gold").getItem()),"ore loot");
        }
        for (var name : List.of("cherry_incense","sun_incense","tide_incense","twilight_incense","meadow_incense",
                "rose_incense","cherry_axe","incense_base","incense_diffuser","raw_rose_gold_blasting","raw_rose_gold_smelting"))
            check(player.server.getRecipeManager().byKey(ResourceLocation.parse("absmod:"+name)).isPresent(),name);
    }

    private static GardenGuide guide(ServerLevel level) {
        return level.getEntitiesOfClass(GardenGuide.class,new AABB(GardenDuel.GUIDE).inflate(3),GardenDuel::guide).getFirst();
    }
    private static void use(ServerPlayer p, BlockPos pos) {
        p.gameMode.useItemOn(p,p.serverLevel(),p.getMainHandItem(),InteractionHand.MAIN_HAND,
                new BlockHitResult(pos.getCenter(),Direction.UP,pos,false));
    }
    private static void move(ServerPlayer p, ServerLevel level, BlockPos pos) {
        p.teleportTo(level,pos.getX()+.5,pos.getY(),pos.getZ()+.5,Set.of(),180,0);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance=0;
    }
    private static ItemStack item(String key) { return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("absmod:"+key))); }
    private static void hold(ServerPlayer p,ItemStack stack) { p.setItemInHand(InteractionHand.MAIN_HAND,stack); }
    private void advance() { phase++; ticks=0; }
    private static void check(boolean value, String name) { if (!value) throw new AssertionError(name); }
}
