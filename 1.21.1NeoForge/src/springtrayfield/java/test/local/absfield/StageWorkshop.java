package test.local.absfield;

import static test.local.absfield.SpringTrayField.check;
import static test.local.absfield.SpringTrayField.server;
import static test.local.absfield.TrayShore.*;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.ResonanceScreen;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.ResonanceMenu;
import net.minecraft.client.gui.components.Button;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;

/** Exercise ordinary attack input, guarded workshop clicks and the unchanged shopping list. */
final class StageWorkshop {
    private static final int BLADE = 57;
    private static final int GEMS = 55;
    private static final int COPPER = 61;
    private final SecondStage route;
    private final SpringTrayField run;
    private Husk target;
    private int entityId, wear, durability;
    private long revision;
    private float initial;

    StageWorkshop(SecondStage route) {
        this.route = route;
        run = route.run;
    }

    void schedule(String chapter) {
        boolean spar = chapter.equals("spar");
        boolean pay = chapter.equals("upgrade");
        int tier = pay || spar ? 1 : 2;
        int bond = spar ? 6 : 10;
        int count = tier == 1 ? 8 : 0;
        run.inspect("original blade", 3, p -> {
            route.identity(p, false, tier, bond);
            var blade = p.getInventory().getItem(3);
            wear = blade.getDamageValue();
            durability = blade.getMaxDamage();
            revision = route.existing(p).revision();
            check(inventoryMatches(p, tier) && (tier == 1 ? wear == (spar ? 0 : 41) : wear > 0), "Wrong inputs");
        });
        route.list(spar ? "13-ready-low" : pay ? "18-ready" : "22-reopen", count, count);
        run.select(2);
        route.air(false);
        run.until("workshop", 80, mc -> mc.screen instanceof ResonanceScreen);
        move(BLADE, 0);
        if (tier == 1) {
            move(GEMS, 1);
            move(COPPER, 2);
        }
        inspect(tier, bond, false);
        run.capture(spar ? "14-blocked" : pay ? "19-confirm" : "23-next-tier");
        press(pay);
        if (pay) {
            run.until("settled", 100, mc -> ((ResonanceScreen)mc.screen).getMenu().isComplete());
            inspect(2, 10, true);
            run.capture("20-paid");
            press(false);
        }
        int after = pay ? 2 : tier;
        inspect(after, bond, pay);
        move(0, BLADE);
        if (spar) {
            move(1, GEMS);
            move(2, COPPER);
        }
        route.close();
        run.inspect("back from workshop", 10, p -> {
            route.identity(p, false, after, bond);
            var result = p.getInventory().getItem(3);
            int damage = (int)Math.ceil((double)wear * result.getMaxDamage() / durability);
            check(inventoryMatches(p, after) && result.getDamageValue() == damage
                    && route.existing(p).revision() == revision + (pay ? 1 : 0), "Workshop changed the wrong inputs");
            System.out.println("STAGE_SWAP before=" + tier + " after=" + after + " bond=" + bond
                    + " beforeWear=" + wear + " beforeMax=" + durability + " afterWear=" + damage
                    + " afterMax=" + result.getMaxDamage() + " paid=" + (pay ? 8 : 0)
                    + " reserve=" + p.getOffhandItem().getCount() + " tick=" + p.level().getGameTime());
        });
        if (spar) {
            run.select(3);
            run.until("attack ready", 80, mc -> BladeCombatClient.isAvailable() && mc.isWindowActive()
                    && mc.screen == null && mc.player.getMainHandItem().is(item("meow_blade")));
            for (int i = 1; i <= 40; i++) {
                strike(i, false);
                if (i == 1) strike(i, true);
            }
            run.inspect("combat day", 9, p -> {
                route.identity(p, false, 1, 10);
                check(inventoryMatches(p, 1) && p.getMainHandItem().getDamageValue() == 41, "Combat consumed materials");
            });
            run.capture("17-equipped");
        } else if (pay) {
            route.list("21-paid-list", 0, 0);
        } else {
            run.select(3);
            run.capture("24-equipped");
        }
    }

    private void move(int from, int to) {
        run.step("transfer " + from + " to " + to, 4, mc -> {
            var m = ((ResonanceScreen)mc.screen).getMenu();
            check(m.getCarried().isEmpty() && m.getSlot(from).hasItem() && !m.getSlot(to).hasItem(),
                    "Unexpected inputs " + from + " " + to);
            TrayInputs.click(mc, from, 0);
            TrayInputs.click(mc, to, 0);
            check(m.getCarried().isEmpty() && m.getSlot(to).hasItem() && !m.getSlot(from).hasItem(),
                    "Failed transfer " + from + " " + to);
        });
    }

    private void press(boolean enabled) {
        run.step("confirm " + enabled, 5, mc -> {
            var screen = (ResonanceScreen)mc.screen;
            int x = screen.getGuiLeft() + 130, y = screen.getGuiTop() + 111;
            var button = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b -> b.getX() == x && b.getY() == y).findFirst().orElseThrow();
            check(button.active == enabled && button.visible, "Unexpected button state");
            boolean accepted = screen.mouseClicked(x+32, y+9, 0);
            screen.mouseReleased(x+32, y+9, 0);
            check(!enabled || accepted, "Click rejected");
            System.out.println("STAGE_CLICK enabled=" + enabled + " accepted=" + accepted);
        });
    }

    private void inspect(int tier, int bond, boolean paid) {
        run.inspect("validate workshop", 9, p -> {
            var m = (ResonanceMenu)p.containerMenu;
            var blade = m.getSlot(0).getItem();
            var gems = m.getSlot(1).getItem();
            var copper = m.getSlot(2).getItem();
            var preview = m.getSlot(10).getItem();
            check(m.getCarried().isEmpty() && m.isComplete() == paid && m.currentAffection() == bond
                    && blade.is(item(tier == 1 ? "meow_blade" : "meow_blade_stage_2"))
                    && blade.get(BladeSoulComponents.REFERENCE).soulId().equals(route.existing(p).soulId())
                    && route.existing(p).stage() == tier && preview.is(item("meow_blade_stage_" + (tier+1)))
                    && !preview.has(BladeSoulComponents.REFERENCE)
                    && m.hasMaterials(ResonanceMenu.costs(tier+1)) == (tier == 1), "Invalid preview " + preview);
            if (tier == 1) {
                check(gems.is(Items.AMETHYST_SHARD) && gems.getCount() == 8
                        && copper.is(Items.COPPER_INGOT) && copper.getCount() == 8, "Missing costs");
            } else {
                check(gems.isEmpty() && copper.isEmpty(), "Unexpected items after settlement");
            }
            System.out.println("STAGE_GUARD tier=" + tier + " bond=" + bond + " done=" + paid
                    + " gems=" + gems.getCount() + " copper=" + copper.getCount()
                    + " preview=" + id(preview) + " tick=" + p.level().getGameTime());
        });
    }

    private boolean inventoryMatches(ServerPlayer p, int tier) {
        return p.getInventory().getItem(3).is(item(tier == 1 ? "meow_blade" : "meow_blade_stage_2"))
                && plain(p, Items.AMETHYST_SHARD) == (tier == 1 ? 8 : 0)
                && plain(p, Items.COPPER_INGOT) == (tier == 1 ? 8 : 0)
                && p.getOffhandItem().is(Items.AMETHYST_SHARD) && p.getOffhandItem().getCount() == 2;
    }

    private void strike(int number, boolean repeated) {
        run.inspect("husk " + number, 9, p -> {
            if (!repeated) {
                target = EntityType.HUSK.create(p.serverLevel());
                target.moveTo(p.getX(), p.getY(), p.getZ() + (p.getZ() < 24.5 ? 2.25 : -2.25), 0, 0);
                target.setPersistenceRequired();
                target.setNoAi(true);
                target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
                check(p.serverLevel().noCollision(target) && p.serverLevel().addFreshEntity(target),
                        "Invalid stationary target");
                entityId = target.getId();
            }
            initial = target.getHealth();
            check(target.isAlive() && repeated == (initial < target.getMaxHealth()) && p.onGround()
                    && p.getInventory().selected == 3 && p.getMainHandItem().is(item("meow_blade")),
                    "Target or held weapon changed");
        });
        run.until("face husk", 60, mc -> {
            var body = mc.level.getEntity(entityId);
            if (body == null) return false;
            SecondStage.aim(mc, body.getBoundingBox().getCenter());
            return mc.hitResult instanceof EntityHitResult h && h.getEntity() == body;
        });
        run.step("press attack", 4, mc -> mc.options.keyAttack.setDown(true));
        run.until("attack landed", 65, mc -> server(mc, p -> target.getHealth() < initial));
        run.step("release attack", 1, mc -> mc.options.keyAttack.setDown(false));
        if (!repeated && (number == 1 || number == 40)) run.capture(number == 1 ? "15-first" : "16-fortieth");
        run.inspect("one live hit", 4, p -> {
            var d = route.daily(p);
            int damage = p.getMainHandItem().getDamageValue();
            check(target.isAlive() && target.getLastHurtByMob() == p && initial > target.getHealth()
                    && d.targets().contains(target.getUUID()) && d.targets().size() == number
                    && d.combat() == number/10 && d.hits() == number%10 && route.bond(p) == 6 + d.combat()
                    && damage == (number == 1 && !repeated ? 1 : number+1), "Wrong credit " + d + " wear " + damage);
            System.out.println("STAGE_HIT number=" + number + " repeat=" + repeated + " target=" + target.getUUID()
                    + " before=" + initial + " after=" + target.getHealth() + " wear=" + damage
                    + " bond=" + route.bond(p) + " tick=" + p.level().getGameTime());
            if (number > 1 || repeated) target.discard();
        });
    }
}
