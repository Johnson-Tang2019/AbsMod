package test.local.absfield;

import static test.local.absfield.PicnicField.check;
import static test.local.absfield.PicnicTable.item;

import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.growth.ReserveArts;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;

/** Earn spirit and pay for both ranks. The second rank consumes the opal from the first trip as reserve fuel. */
final class HomecomingTraining {
    static final int HEART = 3;
    private final PicnicField run;
    private final int slot;
    private Husk husk;
    private int mob;
    private boolean pressed;
    private int originalStock;

    HomecomingTraining(PicnicField run) { this(run, HomecomingRoute.BLADE); }

    HomecomingTraining(PicnicField run, int slot) {
        this.run = run;
        this.slot = slot;
    }

    static void supply(ServerPlayer p, boolean starter) {
        var bag = p.getInventory();
        if (!starter) bag.setItem(HEART, item("resonance_heart"));
        bag.setItem(9, new ItemStack(Items.AMETHYST_SHARD, starter ? 12 : 4));
        bag.setItem(10, new ItemStack(Items.PINK_PETALS, 2));
        bag.setItem(11, item("rose_gold_ingot"));
        check(bag.countItem(item("dawn_opal").getItem()) == 0, "Starting kit must not include opal");
        p.giveExperienceLevels(3);
    }

    void train(int round) {
        run.slot(slot);
        run.step("check training kit", 12, p -> {
            HomecomingRoute.place(p, .5, 3.25);
            if (round == 1) {
                var bag = p.getInventory();
                originalStock = bag.countItem(item("dawn_opal").getItem());
                check(originalStock > 0, "Missing ore from first trip");
                check(bag.getItem(HomecomingRoute.CRYSTAL).getCount() == 1, "First offering");
                bag.getItem(HomecomingRoute.CRYSTAL).grow(2);
                p.inventoryMenu.broadcastFullState();
            }
        });
        for (int i = 1; i <= (round == 0 ? 4 : 3); i++) {
            int points = (round == 0 ? 0 : 9) + i;
            run.step("place training target " + points, 0, p -> {
                check(WeaponMastery.read(p.getMainHandItem()).points() == points - 1, "Unexpected starting spirit");
                husk = EntityType.HUSK.create(p.serverLevel());
                husk.moveTo(.5, HomecomingRoute.ALTAR.getY() + 1, -2.75, 0, 0);
                check(husk.getHealth() == 20 && !husk.isBaby() && !husk.isNoAi()
                        && p.serverLevel().noCollision(husk) && p.serverLevel().addFreshEntity(husk), "Training target");
                mob = husk.getId();
                pressed = false;
            });
            run.until("earn spirit " + points, mc -> {
                if (mc.level.getEntity(mob) instanceof LivingEntity target && target.isAlive()) {
                    var d = target.position().add(0, 1.28, 0).subtract(mc.player.getEyePosition());
                    mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
                    mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
                    boolean aligned = mc.player.distanceTo(target) < 2.85
                            && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == target;
                    pressed |= aligned;
                    mc.options.keyAttack.setDown(aligned);
                    return false;
                }
                mc.options.keyAttack.setDown(false);
                return pressed && WeaponMastery.read(mc.player.getMainHandItem()).points() == points;
            });
            run.step("reset training lane", 16, p -> {
                check(!husk.isAlive(), "Living training target");
                HomecomingRoute.place(p, .5, 3.25);
                System.out.println("TRIP_TRAINING points=" + points + " uuid=" + husk.getUUID());
            });
        }
        pay(round + 1, false);
        if (round == 1) pay(2, true);
    }

    private static TemperingMenu menu(Minecraft mc) {
        return ((TemperingScreen) mc.screen).getMenu();
    }

    private void pay(int rank, boolean reserve) {
        run.slot(HEART);
        run.act("sneak with heart", 6, mc -> {
            mc.player.setXRot(-55);
            mc.options.keyShift.setDown(true);
        });
        run.act("open workshop", 2, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.act("release heart", 6, PicnicField::release);
        run.until("workshop opened", mc -> mc.screen instanceof TemperingScreen);
        run.act("select original", 8, mc -> {
            var menu = menu(mc);
            if (menu.position() != slot)
                mc.gameMode.handleInventoryButtonClick(menu.containerId, TemperingMenu.NEXT);
        });
        run.until("original selected", mc -> menu(mc).position() == slot);
        run.act("submit workshop action", 6, mc -> {
            var menu = menu(mc);
            mc.gameMode.handleInventoryButtonClick(menu.containerId, reserve ? menu.reserveAction(1) : menu.action(false, 2));
        });
        run.until("workshop payment", mc -> menu(mc).done());
        run.act("close workshop", 8, mc -> mc.screen.onClose());
        run.step("verify exact payment", 8, p -> {
            var bag = p.getInventory();
            var blade = bag.getItem(slot);
            var progress = WeaponMastery.read(blade);
            check(progress.rank() == rank && progress.art() == 2 && progress.points() == (rank == 1 ? 4 : 12),
                    "Wrong rank " + progress);
            check(bag.countItem(Items.PINK_PETALS) == 0 && bag.countItem(Items.AMETHYST_SHARD) == 0, "Rank I cost");
            if (rank == 2) check(bag.countItem(item("rose_gold_ingot").getItem()) == 0
                    && bag.getItem(HomecomingRoute.CRYSTAL).getCount() == 1, "Rank II cost");
            if (reserve) check(bag.countItem(item("dawn_opal").getItem()) == originalStock - 1
                    && ReserveArts.read(blade).art() == 1 && ReserveArts.read(blade).uses() == ReserveArts.BATCH,
                    "Dawn reserve not installed");
            System.out.println("TRIP_TEMPER rank=" + rank + " reserve=" + reserve + " spirit=" + progress.points());
        });
    }
}
