package test.local.absfield;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.item.BlossomStaffItem;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.item.IGun;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Only normal control inputs and TaCZ's own client operator. No hit or damage packets are synthesized. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class PartyClient {
    private int title, age, lastReload, enemyId = -1, round;
    private int heldTicks, replacements, missedHold, emptyTick;
    private long drawStarted;
    private boolean joined, holding, bound;
    private ItemStack lastBlade = ItemStack.EMPTY;
    private final String syncMode = System.getProperty("absfield.unboundSync", "off");
    private int fifthAge = -1, duplicateAge = -1, releaseAge = -1;

    public PartyClient() {
        NeoForge.EVENT_BUS.addListener(this::client);
        NeoForge.EVENT_BUS.addListener((GunReloadEvent event) -> {
            if (event.getEntity() == Minecraft.getInstance().player)
                System.out.println("PARTY_RELOAD round=" + round + " age=" + age + " event=local"
                        + " side=" + event.getLogicalSide());
        });
    }

    private void client(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof DisconnectedScreen) {
            System.out.println("PARTY_DISCONNECT " + mc.screen.getNarrationMessage().getString());
            mc.stop();
            return;
        }
        if (mc.screen instanceof TitleScreen && ++title == 25) {
            mc.options.pauseOnLostFocus = false;
            var address = "127.0.0.1:" + Integer.getInteger("absfield.port");
            ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                    new ServerData("Party field", address, ServerData.Type.OTHER), false, null);
        }
        if (holding && !bound && mc.screen != null)
            System.out.println("PARTY_INPUT age=" + age + " interrupt=" + mc.screen.getClass().getName());
        if (mc.player == null || mc.level == null || mc.gameMode == null || mc.screen != null) return;
        var player = mc.player;
        if (!joined) {
            System.out.println("PARTY_CONNECTED " + player.getScoreboardName());
            joined = true;
        }
        mc.getToasts().clear();
        mc.gui.getChat().clearMessages(false);
        var targets = mc.level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(52),
                e -> e.isAlive() && Expedition.identify(e) == Expedition.MINOSHROOM);
        if (targets.isEmpty()) {
            if (age != 0) {
                if (holding) System.out.println("PARTY_HOLD round=" + round + " ticks=" + heldTicks
                        + " syncedStacks=" + replacements + " keyUpTicks=" + missedHold + " bound=" + bound);
                release(mc);
            }
            age = 0;
            return;
        }
        Mob boss = targets.getFirst();
        if (boss.getId() != enemyId) {
            enemyId = boss.getId();
            age = 0;
            lastReload = -60;
            emptyTick = -1;
            drawStarted = 0;
            heldTicks = replacements = missedHold = 0;
            fifthAge = duplicateAge = releaseAge = -1;
            lastBlade = ItemStack.EMPTY;
            holding = false;
            ++round;
        }
        ++age;
        var stack = player.getMainHandItem();
        boolean spectator = player.isSpectator();
        var gun = IGun.getIGunOrNull(stack);
        boolean blade = stack.getItem() instanceof MeowBladeItem;
        boolean bow = stack.getItem() instanceof BlossomBowItem;
        boolean staff = stack.getItem() instanceof BlossomStaffItem;
        double distance = player.distanceTo(boss);
        Vec3 aim = boss.getBoundingBox().getCenter();
        if (bow) aim = aim.add(boss.getDeltaMovement().scale(Math.min(distance / 3, 3))).add(0, .0025 * distance * distance, 0);
        Vec3 delta = aim.subtract(player.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
        boolean pairedPhoto = (age == 14 || age == 36 || age == 53) && !spectator
                && mc.level.players().stream().anyMatch(p -> p != player && !p.isSpectator());
        if (pairedPhoto || age == 25 || age == 74 || age == 132) {
            String role = spectator ? "view" : blade ? "blade" : bow ? "bow" : staff ? "staff" : "gun";
            Screenshot.grab(mc.gameDirectory, "party-" + round + "-" + role + "-" + age + ".png",
                    mc.getMainRenderTarget(), ignored -> {});
        }
        if (spectator || !player.isAlive()) return;
        boolean clear = player.hasLineOfSight(boss);
        if (blade) {
            // Both test windows share a desktop. Allow the held input when the other test window has focus.
            boolean focused = mc.isWindowActive();
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.options.keyUp.setDown(distance > 2.1);
            // Press once per fight. A durability sync must not require another key press.
            if (!holding && age > 2 && clear) {
                mc.options.keyAttack.setDown(true);
                holding = true;
                lastBlade = stack;
                bound = stack.has(BladeSoulComponents.REFERENCE);
            }
            if (holding) {
                if (!bound && !syncMode.equals("off")) refreshInput(mc, stack);
                ++heldTicks;
                if (!mc.options.keyAttack.isDown()) ++missedHold;
                boolean mining = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK;
                if (!bound && (age % 20 == 0 || mining || !focused || stack != lastBlade || !mc.options.keyAttack.isDown())) {
                    ItemStack worn = lastBlade.copy();
                    worn.setDamageValue(stack.getDamageValue());
                    System.out.println("PARTY_INPUT age=" + age + " held=" + heldTicks
                            + " keyUp=" + missedHold + " focused=" + focused + " block=" + mining
                            + " destroying=" + mc.gameMode.isDestroying() + " busy=" + player.isHandsBusy()
                            + " use=" + (player.isUsingItem() || mc.options.keyUse.isDown())
                            + " worn=" + stack.getDamageValue() + " newStack=" + (stack != lastBlade)
                            + " sameAfterWear=" + ItemStack.isSameItemSameComponents(worn, stack));
                }
                if (stack != lastBlade) {
                    var soul = stack.get(BladeSoulComponents.REFERENCE);
                    if (bound && soul != null && soul.equals(lastBlade.get(BladeSoulComponents.REFERENCE))
                            || !bound && soul == null && stack.is(lastBlade.getItem())
                            && stack.getDamageValue() > lastBlade.getDamageValue()) ++replacements;
                    lastBlade = stack;
                }
            }
            return;
        }
        mc.options.keyUp.setDown(distance > 14);
        mc.options.keyDown.setDown(distance < 4.5);
        mc.options.keyLeft.setDown(distance < 5 && player.horizontalCollision);
        if (bow) {
            // Client catch-up ticks after a frame stall can advance the local draw clock in a burst.
            // Require both the original tick count and 21 real tick intervals from the first observed use.
            long now = System.nanoTime();
            if (!player.isUsingItem()) drawStarted = 0;
            else if (drawStarted == 0) drawStarted = now;
            long elapsed = drawStarted == 0 ? 0 : (now - drawStarted) / 1_000_000L;
            boolean fire = player.isUsingItem() && player.getTicksUsingItem() >= 22 && clear && elapsed >= 1050;
            mc.options.keyUse.setDown(!fire);
            if (fire) {
                System.out.println("PARTY_BOW round=" + round + " age=" + age + " draw=" + player.getTicksUsingItem()
                        + " elapsedMs=" + elapsed);
                mc.gameMode.releaseUsingItem(player);
                drawStarted = 0;
            }
        } else if (staff) {
            if (age > 2 && clear && distance < 19.9 && !player.getCooldowns().isOnCooldown(stack.getItem()))
                mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        } else if (gun != null) {
            var operator = IClientPlayerGunOperator.fromLocalPlayer(player);
            if (gun.getCurrentAmmoCount(stack) == 0) {
                var synced = IGunOperator.fromLivingEntity(player);
                var data = operator.getDataHolder();
                long cooldown = operator.getClientShootCoolDown();
                long serverCooldown = synced.getSynShootCoolDown();
                if (emptyTick < 0) {
                    emptyTick = age;
                    System.out.println("PARTY_RELOAD round=" + round + " age=" + age + " event=empty clientCd="
                            + cooldown + " syncedCd=" + serverCooldown + " locked=" + data.clientStateLock);
                }
                // The final shot can empty the magazine before TaCZ permits a reload request.
                if (age - lastReload >= 3 && cooldown <= 0 && serverCooldown <= 0
                        && !data.clientStateLock && !data.clientReloadStarting
                        && !synced.getSynReloadState().getStateType().isReloading()) {
                    lastReload = age;
                    System.out.println("PARTY_RELOAD round=" + round + " age=" + age + " event=request after="
                            + (age - emptyTick));
                    operator.reload();
                }
            } else {
                emptyTick = -1;
                if (age > 2 && clear) operator.shoot();
            }
        }
    }

    /** Use only the observed slot contents. Never submit synthetic attack confirmations. */
    private void refreshInput(Minecraft mc, ItemStack stack) {
        if (stack.getDamageValue() == 5) {
            if (fifthAge < 0) fifthAge = age;
            else if (duplicateAge < 0 && lastBlade != stack && ItemStack.isSameItemSameComponents(stack, lastBlade)) {
                duplicateAge = age;
                System.out.println("PARTY_SYNC mode=" + syncMode + " age=" + age + " event=duplicate");
            }
        }
        if (fifthAge < 0) return;
        int trigger = duplicateAge >= 0 ? duplicateAge + 37 : fifthAge + 41;
        if (age == trigger && (syncMode.equals("replace") || stack.getDamageValue() == 5)) {
            mc.options.keyAttack.setDown(false);
            releaseAge = age;
            System.out.println("PARTY_SYNC mode=" + syncMode + " age=" + age + " event=release worn="
                    + stack.getDamageValue());
        }
        if (releaseAge >= 0 && age == releaseAge + 2) {
            mc.options.keyAttack.setDown(true);
            System.out.println("PARTY_SYNC mode=" + syncMode + " age=" + age + " event=press");
        }
    }

    private static void release(Minecraft mc) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyUse.setDown(false);
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        if (mc.player.isUsingItem() && mc.player.getMainHandItem().getItem() instanceof BlossomBowItem)
            mc.gameMode.releaseUsingItem(mc.player);
    }
}
