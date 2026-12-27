package test.local.absfield;

import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.BlossomStaffItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.Husk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Both clients stay in survival. A target's synchronized name selects whose turn it is to cast. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class MasteryMember {
    private int title, tracked = -1, aiming, observed = -1;

    public MasteryMember() {
        if ("mastery".equals(System.getProperty("absfield.profile"))) NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof DisconnectedScreen) {
            mc.stop();
            return;
        }
        if (mc.screen instanceof TitleScreen && ++title == 25) {
            if (Boolean.getBoolean("absfield.feedback")) new FeedbackCheck();
            mc.options.pauseOnLostFocus = false;
            mc.getWindow().setFramerateLimit(30);
            var address = "127.0.0.1:" + Integer.getInteger("absfield.port");
            ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                    new ServerData("Mastery", address, ServerData.Type.OTHER), false, null);
        }
        if (mc.player == null || mc.level == null || mc.gameMode == null || mc.screen != null) return;
        var player = mc.player;
        var weapon = player.getMainHandItem();
        if (!(weapon.getItem() instanceof BlossomStaffItem)) return;
        var history = WeaponMastery.read(weapon);
        if (observed != history.kills()) {
            observed = history.kills();
            System.out.println("PARTY_SYNC player=" + player.getScoreboardName() + " kills=" + observed
                    + " points=" + history.points());
        }
        for (var target : mc.level.getEntitiesOfClass(Husk.class, player.getBoundingBox().inflate(12))) {
            if (!target.isAlive() || !target.hasCustomName()
                    || !player.getScoreboardName().equals(target.getName().getString())) continue;
            if (tracked != target.getId()) {
                tracked = target.getId();
                aiming = 0;
            }
            var ray = target.getBoundingBox().getCenter().subtract(player.getEyePosition());
            player.setYRot((float)Math.toDegrees(Math.atan2(-ray.x, ray.z)));
            player.setXRot((float)-Math.toDegrees(Math.atan2(ray.y, ray.horizontalDistance())));
            if (++aiming >= 4 && player.hasLineOfSight(target) && !player.getCooldowns().isOnCooldown(weapon.getItem()))
                mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        }
    }
}
