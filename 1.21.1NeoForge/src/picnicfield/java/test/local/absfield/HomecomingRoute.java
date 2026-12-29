package test.local.absfield;

import static test.local.absfield.PicnicField.check;
import static test.local.absfield.PicnicField.server;
import static test.local.absfield.PicnicTable.id;
import static test.local.absfield.PicnicTable.item;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.client.CatJournalScreen;
import com.abyssredemption.absmod.commission.GuideCompanion;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.spirit.Picnic;
import com.abyssredemption.absmod.survey.Homecoming;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Two complete trips in one disposable world. Never write trip state or force a battle result. */
final class HomecomingRoute {
    private static final List<String> STAMPS = List.of("sample", "victory", "picnic", "deep", "wish", "encore");
    static final BlockPos ALTAR = new BlockPos(0, 236, 0);
    static final int PICK = 4, BLADE = 5, CRYSTAL = 6, SNACK = 7, GUIDE = 8;
    private final PicnicField run;
    private final boolean starter = Boolean.getBoolean("absmod.homecomingStarter");
    private final PicnicTable table = new PicnicTable();
    private final EarlyInvitation early = Boolean.getBoolean("absmod.homecomingEarlyInvite") ? new EarlyInvitation() : null;
    private final WrongBladeTrial twins = Boolean.getBoolean("absmod.homecomingWrongBlade") ? new WrongBladeTrial() : null;
    private final String combatItem = twins != null ? WrongBladeTrial.ITEM : starter ? "meow_blade" : "meow_blade_stage_9";
    private List<RecoveryOre> ore;
    private ItemStack blade;
    private UUID weapon;
    private long first;
    private int priorOpals;
    private GuardianEncounter target;
    private int lastMove;

    HomecomingRoute(PicnicField run) { this.run = run; }

    void schedule(boolean reopen) {
        if (reopen) {
            run.step("check persisted trip", 10, p -> audit(p, "reopen", 0, 2, 63));
            journal("11-restored", 0);
            return;
        }
        run.step("prepare", 20, this::setup);
        if (starter) {
            StarterCraft.schedule(run);
            run.step("keep the freshly crafted blade", 6, p -> blade = StarterCraft.checkKit(p));
        }
        journal("01-start", 0);
        var training = new HomecomingTraining(run);
        for (int i = 0; i < 2; ++i) {
            training.train(i);
            run.step("retain trained original", 3, p -> {
                var id = p.getInventory().getItem(BLADE).get(WeaponMastery.COMPONENT).id();
                if (weapon == null) {
                    weapon = id;
                    System.out.println("TRIP_OWNER " + p.getUUID() + " weapon=" + weapon + " team="
                            + ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow().getTeamId());
                }
                check(id.equals(weapon), "Training changed the original");
            });
            if (twins != null && i == 0) twins.trainSecond(run);
            mine(i);
            journal(i == 0 ? "02-sampled" : "06-deep", 1);
            if (twins != null && i == 0) {
                duel(0, true);
                run.photo("02-other-win");
                journal("02-unfinished", 1);
                run.step("replace the consumed offering", 10, twins::retry);
            }
            boolean atTable = early != null && i == 0;
            if (atTable) {
                arrive(0);
                invite(0);
                run.photo("02-early");
                run.step("keep the pre-victory cup", 6, p -> early.seated(p, table));
            }
            duel(i, false);
            journal(i == 0 ? "03-won" : "07-won", 2);
            if (atTable) {
                early.hint(run, true);
                eat(0, true);
                run.step("ordinary meal only", 5, p -> {
                    early.ate(p, table);
                    audit(p, "ordinary", 2, 0, 3);
                });
                journal("03-pending", 2);
            }
            picnic(i);
            journal(i == 0 ? "05-first" : "09-encore", 0);
        }
        run.step("postflight", 12, p -> audit(p, "closed", 0, 2, 63));
    }

    private void setup(ServerPlayer p) {
        ore = RecoveryOre.scan(p, 1, 1).stream().sorted(java.util.Comparator.comparing(RecoveryOre::deep)).toList();
        check(!ore.getFirst().deep() && ore.getLast().deep(), "Missing generated blocks");
        var level = p.serverLevel();
        for (var pos : BlockPos.betweenClosed(ALTAR.offset(-12, 0, -12), ALTAR.offset(12, 0, 12))) {
            check(level.isEmptyBlock(pos), "Unexpected sky structure");
            level.setBlockAndUpdate(pos.immutable(), (pos.equals(ALTAR) ? Blocks.CHERRY_PLANKS : Blocks.QUARTZ_BLOCK)
                    .defaultBlockState());
        }
        level.setDayTime(6000);
        place(p, .5, 2.85);
        var bag = p.getInventory();
        for (int i = 0; i < 9; i++) if (!bag.getItem(i).isEmpty()) {
            check(bag.getItem(27 + i).isEmpty(), "Starting kit");
            bag.setItem(27 + i, bag.removeItemNoUpdate(i));
        }
        bag.setItem(PICK, new ItemStack(Items.IRON_PICKAXE));
        HomecomingTraining.supply(p, starter);
        if (starter) StarterCraft.prepare(p);
        else {
            blade = item(combatItem);
            bag.setItem(BLADE, blade);
            bag.setItem(GUIDE, item("field_guide"));
        }
        bag.setItem(CRYSTAL, item("cherry_crystal").copyWithCount(2));
        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
        p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
        p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
        var protection = p.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.PROTECTION);
        for (var armor : p.getArmorSlots()) armor.enchant(protection, 4);
        p.inventoryMenu.broadcastFullState();
        audit(p, "ready", 0, 0, 0);
    }

    static void place(ServerPlayer p, double x, double z) {
        p.teleportTo(p.serverLevel(), x, ALTAR.getY() + 1.125, z, Set.of(), 180, 0);
        p.resetFallDistance();
        p.setDeltaMovement(Vec3.ZERO);
    }

    static void aim(Minecraft mc, Vec3 point) {
        var d = point.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    private static void press(KeyMapping key) {
        key.setDown(true);
        KeyMapping.click(key.getKey());
    }

    private static void faceSky(Minecraft mc) { mc.player.setXRot(-60); }

    private void journal(String frame, int stage) {
        run.slot(GUIDE);
        run.step("hold the sample", 6, p -> {
            check(p.getOffhandItem().isEmpty(), "Unreturned offhand stack");
            p.setItemInHand(InteractionHand.OFF_HAND, item("dawn_opal"));
            p.inventoryMenu.broadcastFullState();
            var trip = Homecoming.snapshot(p);
            check(trip.available() && trip.stage() == stage, "Wrong stage before " + frame);
            if (stage == 1) {
                var bag = p.getInventory();
                // Inventory[9] is the top-left backpack slot. Restore its contents before the menu broadcast.
                int other = frame.startsWith("02") ? 9 : 35;
                var destination = bag.removeItemNoUpdate(other);
                bag.setItem(other, bag.removeItemNoUpdate(BLADE));
                try {
                    int index = other == 9 ? 1 : 27;
                    checkHint(p, other, "bag", index);
                } finally {
                    bag.setItem(BLADE, bag.removeItemNoUpdate(other));
                    bag.setItem(other, destination);
                }
                checkHint(p, BLADE, "hotbar", BLADE + 1);
            }
            if (stage != 0) check(GuideCompanion.suggest(p).rows().stream().anyMatch(r -> r.page() == 227 + stage),
                    "Missing next action");
        });
        run.act("face air", 4, HomecomingRoute::faceSky);
        run.act("read guide", 2, mc -> press(mc.options.keyUse));
        run.act("release", 6, PicnicField::release);
        run.until("journal", mc -> mc.screen instanceof CatJournalScreen);
        run.act("refresh", 8, mc -> {
            var refresh = Component.translatable("homecoming.absmod.ui.refresh").getString();
            mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b -> b.getMessage().getString().equals(refresh)).findFirst().orElseThrow().onPress();
        });
        run.act("check rendered snapshot", 3, mc -> {
            var parts = mc.screen.getTitle().getSiblings();
            check(parts.size() == 4 && parts.get(2).getSiblings().size() == 5
                    && parts.get(0).getString().equals(Component.translatable("homecoming.absmod.ui.title").getString())
                    && !mc.screen.getTitle().getString().contains("homecoming.absmod."), "Journal text or structure");
        });
        run.photo(frame);
        run.act("close guide", 6, mc -> mc.screen.onClose());
        run.step("stow guide", 5, p -> {
            check(p.getOffhandItem().is(item("dawn_opal").getItem()) && p.getOffhandItem().getCount() == 1
                    && Homecoming.snapshot(p).stage() == stage, "Reading consumed the opal or changed the stage");
            p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            p.inventoryMenu.broadcastFullState();
        });
    }

    private static void checkHint(ServerPlayer p, int slot, String group, int index) {
        var place = Component.translatable("homecoming.absmod.ui." + group, index);
        var hint = Component.translatable("pin.absmod.hint.homecoming.slot", place);
        check(Homecoming.slot(p) == slot && Homecoming.inventoryLabel(slot).equals(place)
                && GuideCompanion.suggest(p).rows().stream().anyMatch(r -> r.page() == 228 && hint.equals(r.action())),
                "Slot mismatch " + slot);
        System.out.println("TRIP_SLOT " + slot + " " + group + "=" + index);
    }

    private void mine(int round) {
        run.slot(PICK);
        run.step("travel to worldgen vein", 12, p -> {
            ore.get(round).travel(p);
            priorOpals = p.getInventory().countItem(item("dawn_opal").getItem());
            var original = p.getInventory().removeItemNoUpdate(BLADE);
            check(weapon.equals(original.get(WeaponMastery.COMPONENT).id()), "Wrong blade");
            p.setItemInHand(InteractionHand.OFF_HAND, original);
            p.inventoryMenu.broadcastFullState();
        });
        run.until("on the ground", mc -> mc.player.onGround() && mc.player.blockPosition().equals(ore.get(round).feet()));
        run.act("aim at ore", 4, mc -> aim(mc, Vec3.atCenterOf(ore.get(round).sample())));
        run.until("ray trace ore", mc -> mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(ore.get(round).sample()));
        run.act("mine", 0, mc -> press(mc.options.keyAttack));
        run.until("break natural opal", mc -> {
            if (!mc.level.isEmptyBlock(ore.get(round).sample())) return false;
            PicnicField.release(mc);
            return true;
        });
        run.act("settle", 22, PicnicField::release);
        run.step("collect mined opal", 8, p -> {
            var opal = item("dawn_opal").getItem();
            for (var drop : p.serverLevel().getEntitiesOfClass(ItemEntity.class,
                    new AABB(ore.get(round).sample()).inflate(2))) {
                if (!drop.getItem().is(opal)) continue;
                check(!drop.hasPickUpDelay() && drop.distanceToSqr(p) < 16, "Unreachable opal");
                drop.playerTouch(p);
            }
            int gained = p.getInventory().countItem(opal) - priorOpals;
            check(gained > 0, "No new opal drop");
            System.out.println("TRIP_MINED round=" + round + " gain=" + gained + " pos=" + ore.get(round).sample());
        });
        run.step("check sampling", 10, p -> {
            check(Homecoming.slot(p) == 40 && p.serverLevel().isEmptyBlock(ore.get(round).sample()), "Not sampled");
            audit(p, "sample" + round, 1, round, round == 0 ? 1 : 15);
            blade = p.getOffhandItem();
            p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            var bag = p.getInventory();
            if (!bag.getItem(BLADE).isEmpty()) {
                int spare = bag.getFreeSlot();
                check(spare >= 0, "No room for opal");
                bag.setItem(spare, bag.removeItemNoUpdate(BLADE));
            }
            bag.setItem(BLADE, blade);
            place(p, .5, 2.85);
            p.inventoryMenu.broadcastFullState();
            check(Homecoming.slot(p) == BLADE, "Wrong bound location");
        });
    }

    private void duel(int round, boolean wrong) {
        boolean atTable = early != null && round == 0;
        var altar = atTable ? EarlyInvitation.ALTAR : ALTAR;
        run.slot(CRYSTAL);
        run.step("prepare offering", 8, p -> {
            p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.CARROT));
            p.inventoryMenu.broadcastFullState();
            target = null;
            lastMove = -1;
        });
        run.act("sneak", 8, mc -> mc.options.keyShift.setDown(true));
        run.act("aim at altar", 6, mc -> aim(mc, Vec3.atLowerCornerOf(altar).add(.5, .99, .5)));
        run.until("altar", mc -> mc.player.isShiftKeyDown() && mc.hitResult instanceof BlockHitResult h
                && h.getType() == HitResult.Type.BLOCK && h.getDirection() == Direction.UP && h.getBlockPos().equals(altar));
        run.act("offer", 1, mc -> press(mc.options.keyUse));
        run.act("stop offering", 3, PicnicField::release);
        run.until("live guardian", mc -> server(mc, p -> {
            var bosses = p.serverLevel().getEntitiesOfClass(GuardianEncounter.class, new AABB(altar).inflate(32));
            if (bosses.isEmpty()) return false;
            target = bosses.getFirst();
            check(bosses.size() == 1 && target.kind() == GuardianKind.BELL_HARE && target.getMaxHealth() == 96
                    && !target.isNoAi() && p.getOffhandItem().isEmpty(), "Unexpected arena conditions");
            if (twins != null) twins.begin(p, target, wrong);
            System.out.println("TRIP_BOSS " + (wrong ? "other" : round) + " uuid=" + target.getUUID());
            return true;
        }));
        run.slot(BLADE);
        if (wrong) {
            run.until("open with the sampled blade", mc -> {
                if (server(mc, p -> target.awakened() && target.isAlive())) {
                    PicnicField.release(mc);
                    return true;
                }
                check(!attack(mc, false, weapon), "Lost first phase");
                return false;
            });
            run.slot(WrongBladeTrial.SECOND);
            run.photo("02-switch");
        }
        run.until("attack", mc -> attack(mc, atTable, wrong ? twins.other() : weapon));
        run.act("settle battle", 52, PicnicField::release);
        run.step("check solo round", 5, p -> {
            int wins = round + 1 + (twins != null && !wrong ? 1 : 0);
            check(GuardianReviews.snapshot(p, GuardianKind.BELL_HARE).wins() == wins, "Solo win missing");
            if (twins != null) twins.settled(p, wins);
            if (wrong) {
                audit(p, "other", 1, 0, 1);
                return;
            }
            var actual = p.getMainHandItem();
            var progress = WeaponMastery.read(actual);
            check(progress.kills() == (round == 0 ? 5 : 9) && progress.points() == (round == 0 ? 9 : 17)
                    && weapon.equals(actual.get(WeaponMastery.COMPONENT).id()), "Mastery mismatch " + progress);
            audit(p, "victory" + round, 2, round, round == 0 ? 3 : 15);
            if (atTable) early.won(p);
        });
    }

    private boolean attack(Minecraft mc, boolean atTable, UUID expected) {
        int now = mc.player.tickCount;
        Vec3[] aim = {null};
        boolean over = server(mc, p -> {
            var held = p.getMainHandItem();
            check(p.isAlive() && held.is(item(combatItem).getItem())
                    && expected.equals(held.get(WeaponMastery.COMPONENT).id()), "Combat equipment");
            if (!target.isAlive()) return true;
            if (target.stance() == Stance.CHARGE || target.stance() == Stance.ASCEND) return false;
            var spot = target.getBoundingBox().getCenter();
            double distance = p.position().subtract(spot).horizontalDistance();
            if (distance < 1.65 || distance > 2.85) {
                if (now - lastMove > 5) {
                    if (atTable) EarlyInvitation.position(p, spot.x);
                    else place(p, spot.x, spot.z + (spot.z > .5 ? -2.35 : 2.35));
                    lastMove = now;
                }
            } else aim[0] = spot;
            return false;
        });
        if (over) {
            PicnicField.release(mc);
            return true;
        }
        if (aim[0] != null) {
            aim(mc, aim[0]);
            if (now - lastMove >= 4 && mc.hitResult instanceof EntityHitResult hit
                    && hit.getEntity() instanceof GuardianEncounter && hit.getEntity().getId() == target.getId()) {
                if (!mc.options.keyAttack.isDown()) press(mc.options.keyAttack);
                return false;
            }
        }
        mc.options.keyAttack.setDown(false);
        return false;
    }

    private void arrive(int round) {
        run.slot(0);
        run.step("return to table", 20, p -> {
            var inv = p.getInventory();
            if (round == 0) {
                var pos = PicnicTable.TABLE;
                var level = p.serverLevel();
                for (var cell : BlockPos.betweenClosed(pos.offset(-8, -1, -9), pos.offset(8, 6, 6)))
                    if (!level.isEmptyBlock(cell)) level.setBlockAndUpdate(cell.immutable(), Blocks.AIR.defaultBlockState());
                table.setup(p);
                for (int i = 3; i <= GUIDE; i++) inv.setItem(i, inv.removeItemNoUpdate(18 + i));
                p.inventoryMenu.broadcastFullState();
            } else {
                PicnicTable.look(p, false);
                table.resume(p);
            }
            check(Homecoming.slot(p) == BLADE, "Combat original changed");
        });
        run.until("at table", mc -> mc.player.onGround());
    }

    private void invite(int round) {
        run.slot(1);
        run.step("invite", 9, p -> {
            table.invite(p, round);
            check(!Picnic.needsNewInvitation(p), "Unexpected stale invitation");
        });
        run.until("served", mc -> server(mc, p -> table.served(p, round, false)));
    }

    private void picnic(int round) {
        boolean stillHere = early != null && round == 0;
        if (!stillHere) arrive(round);
        invite(early == null ? round : round + 1);
        if (stillHere) early.hint(run, false);
        run.act("see guest", 5, mc -> {
            mc.player.setYRot(0);
            mc.player.setXRot(13);
        });
        run.photo(round == 0 ? "04-welcome" : "08-wish");
        if (round == 1) {
            run.act("hide HUD", 5, mc -> {
                mc.options.hideGui = true;
                mc.player.setXRot(19);
            });
            run.photo("10-guest");
            run.act("show HUD", 4, mc -> mc.options.hideGui = false);
        }
        eat(round, false);
        run.step("time and stamp", 3, p -> {
            table.preserved(p);
            check(Picnic.snapshot(p) == null, "Meal did not complete");
            var trip = Homecoming.snapshot(p);
            if (round == 0) first = trip.lastTicks();
            check(trip.lastTicks() > 0 && trip.bestTicks() == Math.min(first, trip.lastTicks()), "Best time mismatch");
            audit(p, "finish" + round, 0, round + 1, round == 0 ? 7 : 63);
        });
        run.slot(0);
        run.step("return guest blade", 8, p -> {
            if (!starter) table.recall(p);
            else {
                var combat = p.getInventory().getItem(BLADE);
                check(weapon.equals(combat.get(WeaponMastery.COMPONENT).id()), "Lost crafted original");
                table.recall(p, combat);
            }
        });
    }

    private void eat(int round, boolean old) {
        run.step("choose snack", 3, p -> {
            var food = old ? table.treat() : round == 0 ? table.food(0) : table.food(2);
            boolean match = old || round == 1;
            check(Picnic.snapshot(p).wish().accepts(food) == match && Picnic.needsNewInvitation(p) == old, "Wrong meal");
            p.getFoodData().setFoodLevel(food.drink() ? 20 : 8);
            var bag = p.getInventory();
            if (!bag.getItem(SNACK).isEmpty()) {
                int free = bag.getFreeSlot();
                check(free >= 0, "No room for snack");
                bag.setItem(free, bag.removeItemNoUpdate(SNACK));
            }
            bag.setItem(SNACK, item(food.id()));
            System.out.println("TRIP_FOOD " + (old ? "old" : round) + " id=" + food.id() + " match=" + match);
            p.inventoryMenu.broadcastFullState();
        });
        run.slot(SNACK);
        run.act("face clear air", 5, HomecomingRoute::faceSky);
        run.act("start snack", 35, mc -> press(mc.options.keyUse));
        run.act("finish snack", 25, PicnicField::release);
    }

    private void audit(ServerPlayer p, String label, int stage, int count, int mask) {
        var trip = Homecoming.snapshot(p);
        check(p.isAlive() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && !p.getAbilities().invulnerable
                && trip.available() && trip.stage() == stage && trip.completions() == count
                && (stage == 0 ? trip.weapon() == null && trip.elapsedTicks() == 0 : weapon.equals(trip.weapon())),
                "Snapshot " + label + " " + trip);
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        for (int i = 0; i < STAMPS.size(); ++i) {
            boolean expected = (mask & 1 << i) != 0;
            var entry = p.server.getAdvancements().get(id("progression/homecoming/" + STAMPS.get(i)));
            var quest = file.getQuest(0x56D0715C110000C9L + i);
            check(entry != null && p.getAdvancements().getOrStartProgress(entry).isDone() == expected
                    && quest != null && quest.getTasks().size() == 1 && team.isCompleted(quest) == expected,
                    label + " stamp " + STAMPS.get(i));
            var task = quest.getTasks().iterator().next();
            check(task.getId() == 0x56D0715C220000C9L + i && team.isCompleted(task) == expected
                    && team.getProgress(task) == (expected ? 1 : 0), "FTB " + STAMPS.get(i));
        }
        System.out.println("TRIP_AUDIT " + label + " stage=" + stage + " count=" + count + " mask=" + mask
                + " last=" + trip.lastTicks() + " best=" + trip.bestTicks());
    }
}
