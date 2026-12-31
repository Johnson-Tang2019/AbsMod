package test.local.absfield;

import static test.local.absfield.SpringTrayField.check;
import static test.local.absfield.SpringTrayField.server;
import static test.local.absfield.TrayShore.*;
import static net.minecraft.world.item.Items.AMETHYST_SHARD;
import static net.minecraft.world.item.Items.COD;
import static net.minecraft.world.item.Items.COPPER_INGOT;

import com.abyssredemption.absmod.client.SupplyPlanScreen;
import com.abyssredemption.absmod.command.SoulCommands;
import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.SpectralBladeItem;
import com.abyssredemption.absmod.spirit.BladeAffection;
import com.abyssredemption.absmod.spirit.BladeGrowthStore;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulRecord;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Resume a sealed crop world. The only new inventory inputs are copper and the daily cod. */
final class SecondStage {
    final SpringTrayField run;
    final TrayInputs input;
    private UUID soul;

    SecondStage(SpringTrayField run) {
        this.run = run;
        input = new TrayInputs(run);
    }

    void schedule(String chapter) {
        run.inspect("source", 3, p -> {
            check(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && p.level() == p.server.overworld()
                    && p.level().getDayTime() == 0 && marks(p) == 7, "Unexpected player or day");
            check(p.getOffhandItem().is(AMETHYST_SHARD) && p.getOffhandItem().getCount() == 2, "Missing reserve");
            if (chapter.equals("shore")) {
                check(p.getInventory().getItem(3).is(item("meow_blade"))
                        && !p.getInventory().getItem(3).has(BladeSoulComponents.REFERENCE)
                        && p.getInventory().getItem(4).getDamageValue() == 3 && stage(p.serverLevel(), A) == 1
                        && stage(p.serverLevel(), B) == 1, "Wrong initial state");
            } else {
                soul = UUID.fromString(System.getProperty("absmod.expectedSoul"));
                existing(p);
            }
            System.out.println("STAGE_BEGIN chapter=" + chapter + " owner=" + p.getUUID() + " tick=" + p.level().getGameTime());
        });
        switch (chapter) {
            case "shore" -> shore();
            case "follow" -> follow();
            case "spar", "upgrade", "recheck" -> new StageWorkshop(this).schedule(chapter);
            case "replace", "clear", "empty" -> new StageChecklist(this).schedule(chapter);
            default -> throw new AssertionError("Unexpected chapter");
        }
        run.inspect("checkpoint", 15, p -> {
            var r = existing(p);
            var d = daily(p);
            check(p.level().getDayTime() == 0 && p.containerMenu == p.inventoryMenu && marks(p) == 7,
                    "World no longer sealed");
            System.out.println("STAGE_END chapter=" + chapter + " soul=" + soul + " stage=" + r.stage()
                    + " revision=" + r.revision() + " bond=" + bond(p) + " form=" + r.form()
                    + " talked=" + d.talked() + " gifted=" + d.gifted() + " bathed=" + d.bathed()
                    + " follow=" + d.follow() + " walking=" + d.walking() + " targets=" + d.targets().size()
                    + " combat=" + d.combat() + " tick=" + p.level().getGameTime());
        });
    }

    BladeSoulRecord existing(ServerPlayer p) {
        var store = BladeSoulStore.find(p.server).orElseThrow();
        check(store.records().size() == 1, "Not a single original soul");
        var r = store.find(soul).orElseThrow();
        check(r.ownerId().orElseThrow().equals(p.getUUID()) && r.valid(), "Wrong owner or invalid soul");
        return r;
    }

    BladeGrowthStore.Day daily(ServerPlayer p) {
        return BladeAffection.dailyStatus(p, existing(p)).orElseThrow();
    }

    double bond(ServerPlayer p) { return existing(p).affection().orElse(0D); }

    void identity(ServerPlayer p, boolean active, int tier, int expected) {
        var record = existing(p);
        var copies = SoulCommands.findLoadedCopies(p.server, soul);
        int armed = 0, links = 0, live = 0;
        for (var stack : p.getInventory().items) {
            if (stack.getItem() instanceof MeowBladeItem) armed++;
            else if (stack.getItem() instanceof SpectralBladeItem) links++;
            else continue;
            check(stack.getCount() == 1 && stack.get(BladeSoulComponents.REFERENCE).soulId().equals(soul), "Wrong identity");
        }
        for (var e : p.serverLevel().getAllEntities())
            if (e instanceof BladeSpiritEntity s && s.isAlive() && s.active() && s.soulId().equals(soul)) live++;
        check(copies.size() == armed && armed == (active ? 0 : 1) && links == live && links == (active ? 1 : 0)
                && record.stage() == tier && record.form().equals(active ? "spirit" : "sword") && bond(p) == expected,
                "Wrong form, tier, bond or ownership " + copies + " " + record);
        System.out.println("STAGE_ID soul=" + soul + " form=" + record.form() + " tier=" + tier
                + " armed=" + armed + " links=" + links + " active=" + live + " bond=" + expected
                + " revision=" + record.revision() + " tick=" + p.level().getGameTime());
    }

    void list(String name, int gems, int copper) {
        run.select(5);
        air(false);
        run.until("supply list", 70, mc -> mc.screen instanceof SupplyPlanScreen);
        run.inspect("list " + name, 6, p -> {
            var saved = SupplyPlan.snapshot(p);
            var status = gems == 8 && copper == 8 ? SupplyPlan.Status.READY : SupplyPlan.Status.ACTIVE;
            check(saved.status() == status && !saved.selection().convert() && saved.selection().target() == 2
                    && saved.selection().source().stage() == 1 && saved.requiredBond() == 10 && saved.lines().size() == 2,
                    "Changed list " + saved);
            check(saved.lines().getFirst().item() == AMETHYST_SHARD && saved.lines().getLast().item() == COPPER_INGOT
                    && saved.lines().getFirst().available() == gems && saved.lines().getLast().available() == copper
                    && saved.lines().stream().allMatch(l -> l.required() == 8), "Wrong costs " + saved);
            System.out.println("STAGE_LIST name=" + name + " status=" + status + " gems=" + gems + " copper=" + copper
                    + " bond=10 from=1 to=2 tick=" + p.level().getGameTime());
        });
        run.capture(name);
        close();
    }

    void close() {
        run.step("close", 4, mc -> mc.screen.onClose());
        run.until("back", 60, mc -> mc.screen == null && server(mc, p -> p.containerMenu == p.inventoryMenu));
    }

    void air(boolean sneak) {
        run.step("look at sky", 4, mc -> {
            mc.player.setXRot(-50);
            mc.options.keyShift.setDown(sneak);
        });
        run.until("sky", 50, mc -> mc.hitResult.getType() == HitResult.Type.MISS
                && server(mc, p -> p.isShiftKeyDown() == sneak));
        use();
    }

    void use() {
        run.step("press use", 5, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
    }

    static void aim(Minecraft mc, Vec3 at) {
        var v = at.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float)Math.toDegrees(Math.atan2(-v.x, v.z)));
        mc.player.setXRot((float)-Math.toDegrees(Math.atan2(v.y, v.horizontalDistance())));
    }

    void target() {
        run.until("face spirit", 150, mc -> {
            var group = mc.level.getEntitiesOfClass(BladeSpiritEntity.class, mc.player.getBoundingBox().inflate(15));
            if (group.size() != 1) return false;
            var spirit = group.getFirst();
            aim(mc, spirit.getBoundingBox().getCenter());
            return mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == spirit;
        });
    }

    void manifest(int expected) {
        run.select(3);
        air(true);
        run.until("manifest", 120, mc -> server(mc, p -> p.getMainHandItem().getItem() instanceof SpectralBladeItem));
        run.step("release crouch", 2, mc -> mc.options.keyShift.setDown(false));
        run.inspect("bound", 8, p -> {
            var id = p.getMainHandItem().get(BladeSoulComponents.REFERENCE).soulId();
            if (soul == null) soul = id;
            check(id.equals(soul) && !p.isShiftKeyDown(), "Wrong manifested spirit");
            identity(p, true, 1, expected);
        });
    }

    void recall(int expected) {
        run.select(3);
        run.step("crouch", 4, mc -> mc.options.keyShift.setDown(true));
        run.until("crouched", 40, mc -> server(mc, ServerPlayer::isShiftKeyDown));
        target();
        use();
        run.until("recall", 120, mc -> server(mc, p -> p.getMainHandItem().is(item("meow_blade"))));
        run.step("stand", 2, mc -> mc.options.keyShift.setDown(false));
        run.inspect("restored", 8, p -> identity(p, false, 1, expected));
    }

    private void shore() {
        list("01-reopened", 0, 0);
        run.inspect("prepare copper and one cod", 4, p -> {
            var bag = p.getInventory();
            check(bag.getItem(6).isEmpty() && bag.getItem(7).isEmpty(), "Occupied supply slots");
            bag.setItem(6, new ItemStack(COD));
            bag.setItem(7, new ItemStack(COPPER_INGOT,8));
            p.inventoryMenu.broadcastChanges();
            System.out.println("STAGE_FIXTURE copper=8 cod=1");
        });
        list("02-only-copper", 0, 8);
        input.touch(A, 0, "center", "bud");
        run.until("mature both replants", 1800, mc -> server(mc, p -> stage(p.serverLevel(), A) == 3
                && stage(p.serverLevel(), B) == 3));
        run.capture("03-ripe");
        for (int n = 1; n <= 3; n++) input.touch(A, 4, "correct", n == 3 ? "chime" : "note");
        input.touch(A, 0, "center", "harvest");
        stock("six", 6);
        run.capture("04-six");
        input.touch(A, 1, "center", "seed");
        stock("seed-a",5);
        input.touch(B, 0, "center", "harvest");
        stock("four",9);
        run.capture("05-four");
        input.touch(B, 1, "center", "seed");
        stock("seed-b",8);
        list("06-materials-ready",8,8);
        manifest(0);
        run.select(0);
        target();
        use();
        run.until("talked", 60, mc -> server(mc, p -> daily(p).talked() && bond(p) == 1));
        run.capture("07-talk");
        run.select(6);
        target();
        use();
        run.until("gifted", 60, mc -> server(mc, p -> daily(p).gifted() && plain(p,COD)==0 && bond(p) == 3));
        run.capture("08-gift");
        bath();
        recall(4);
        run.inspect("restore dry bank", 3, p -> {
            var l = p.serverLevel();
            for (int x = 8; x <= 9; x++) {
                l.removeBlock(new BlockPos(x,101,10),false);
                l.setBlockAndUpdate(new BlockPos(x,99,10),Blocks.CHERRY_PLANKS.defaultBlockState());
            }
            p.teleportTo(8.5,100,10.5);
            p.fallDistance = 0;
        });
        run.capture("10-return");
    }

    private void stock(String name, int gems) {
        run.inspect(name, 5, p -> {
            check(plain(p,AMETHYST_SHARD) == gems && p.getOffhandItem().getCount() == 2
                    && p.getInventory().getItem(4).getDamageValue() == 6, "Wrong balance " + name);
            System.out.println("STAGE_HARVEST name=" + name + " gems=" + gems + " offhand=2 tick=" + p.level().getGameTime());
        });
    }

    private void bath() {
        run.inspect("build two-place bath", 5, p -> {
            var l = p.serverLevel();
            check(p.blockPosition().equals(new BlockPos(8,100,10)), "Wrong position " + p.position());
            var stone = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("absmod:blossom_spring_stone")).orElseThrow();
            l.setBlockAndUpdate(new BlockPos(8,98,10),stone.defaultBlockState());
            l.setBlockAndUpdate(new BlockPos(9,98,10),Blocks.CALCITE.defaultBlockState());
            for (int x = 8; x <= 9; x++) l.setBlockAndUpdate(new BlockPos(x,99,10),Blocks.WATER.defaultBlockState());
        });
        run.until("enter bath", 150, mc -> server(mc,p -> {
            var l = p.serverLevel();
            var spirit = l.getEntity(existing(p).carrier().orElseThrow().entityId());
            if (p.getY() > 99.2 || spirit.getY() > 99.2) return false;
            for (int x = 8; x <= 9; x++) l.setBlockAndUpdate(new BlockPos(x,101,10),Blocks.GLASS.defaultBlockState());
            System.out.println("STAGE_BATH tick=" + l.getGameTime() + " player=" + p.getY() + " spirit=" + spirit.getY());
            return true;
        }));
        run.until("shared spring", 300, mc -> server(mc,p -> daily(p).bathed() && bond(p)==4));
        run.capture("09-bath");
    }

    private int following;
    private long lastReport;
    private double length;
    private Vec3 previous;

    private void follow() {
        run.inspect("prepare trail", 3, p -> {
            identity(p, false, 1, 4);
            for (int x = 0; x < 16; x++) for (int z = 16; z < 32; z++)
                p.serverLevel().setBlockAndUpdate(new BlockPos(x,99,z),
                        (x == 0 || z == 16 || x == 15 || z == 31 ? Blocks.STRIPPED_CHERRY_LOG
                                : Blocks.CHERRY_PLANKS).defaultBlockState());
            check(p.getInventory().getItem(3).is(item("meow_blade")), "Wrong blade slot");
            System.out.println("STAGE_TRAIL x=" + p.getX() + " z=" + p.getZ() + " started=" + p.level().getGameTime());
        });
        run.select(0);
        walkTo(12.5,10.5);
        walkTo(12.5,24.5);
        manifest(4);
        run.select(0);
        for (int goal = 1; goal <= 2; goal++) {
            int target = goal;
            run.until("bond for moving " + target, 9200, mc -> {
                double angle = Math.atan2(mc.player.getZ()-24.5,mc.player.getX()-8.5) + .42;
                approach(mc,8.5 + 4.25*Math.cos(angle),24.5 + 4.25*Math.sin(angle));
                if (mc.player.tickCount % 10 != 0) return false;
                return server(mc,p -> {
                    var daily = daily(p);
                    if (previous != null) {
                        double step = previous.distanceTo(p.position());
                        check(step < 4.0, "Unexpected walking speed " + step);
                        length += step;
                    }
                    previous = p.position();
                    var entity = p.serverLevel().getEntity(existing(p).carrier().orElseThrow().entityId());
                    check(entity instanceof BladeSpiritEntity spirit && spirit.active() && entity.distanceTo(p)<16
                            && p.isAlive() && p.getY() == 100 && !p.isSprinting() && daily.day()==0,
                            "Out of range or sprinting " + p.position());
                    long tick = p.level().getGameTime();
                    if (tick-lastReport >= 600 || daily.follow()>following) {
                        System.out.println("STAGE_TRACK tick=" + tick + " wall=" + System.nanoTime() + " total=" + length
                                + " moving=" + daily.walking() + " credits=" + daily.follow() + " bond=" + bond(p)
                                + " range=" + entity.distanceTo(p) + " x=" + p.getX() + " z=" + p.getZ());
                        lastReport = tick;
                        following = daily.follow();
                    }
                    return daily.follow() >= target;
                });
            });
            run.step("pause", 1, mc -> mc.options.keyUp.setDown(false));
            run.inspect("point " + target, 9, p -> identity(p,true,1,4+target));
            run.until("near companion", 200, mc -> {
                var list = mc.level.getEntitiesOfClass(BladeSpiritEntity.class,mc.player.getBoundingBox().inflate(15));
                if (list.size()!=1) return false;
                var spirit = list.getFirst();
                aim(mc, spirit.getBoundingBox().getCenter());
                boolean ready = mc.player.distanceTo(spirit)<2.3;
                mc.options.keyUp.setDown(!ready);
                return ready;
            });
            target();
            run.capture("11-follow-" + target);
            run.step("next sample",12,mc -> previous = null);
        }
        recall(6);
        run.capture("12-back");
    }

    private void walkTo(double x, double z) {
        run.until("walk " + x + "," + z, 210, mc -> {
            if (Math.hypot(x-mc.player.getX(),z-mc.player.getZ()) > .55) {
                approach(mc,x,z);
                return false;
            }
            mc.options.keyUp.setDown(false);
            return true;
        });
        run.step("settle",8,mc -> check(mc.player.onGround(), "Expected flat trail"));
    }

    private static void approach(Minecraft mc, double x, double z) {
        var p = mc.player;
        check(p.getX() > .5 && p.getX() < 15.5 && p.getZ() > 8 && p.getZ() < 31.5, "Out of bounds");
        p.setYRot((float) Math.toDegrees(Math.atan2(p.getX() - x,z - p.getZ())));
        p.setXRot(8);
        mc.options.keyUp.setDown(true);
    }
}
