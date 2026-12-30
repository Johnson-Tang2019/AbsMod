package test.local.absfield;

import static test.local.absfield.HeavyInputField.check;
import static test.local.absfield.HeavyInputField.trace;

import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.network.HeavyIntentPayload;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Read-only observers. All requests and confirmations pass through unchanged. */
final class InputTrace extends ChannelOutboundHandlerAdapter {
    private final Field messages;
    private final Set<GuiMessage> reported = Collections.newSetFromMap(new IdentityHashMap<>());

    InputTrace(Minecraft mc, boolean guns) throws ReflectiveOperationException {
        messages = ChatComponent.State.class.getDeclaredField("messages");
        check(messages.trySetAccessible(), "Cannot read the local chat history");
        if (guns) InputGun.listen();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, (InputEvent.Key event) ->
                trace("EVENT", "code=" + event.getKey() + " action=" + event.getAction()));
        bus.addListener(EventPriority.LOWEST, (InputEvent.MouseButton.Post event) ->
                trace("EVENT", "code=" + (-1 - event.getButton()) + " action=" + event.getAction()));
        bus.addListener((ClientChatReceivedEvent.System event) -> {
            if (event.isOverlay() && event.getMessage().getContents() instanceof TranslatableContents text
                    && text.getKey().startsWith("combat.absmod.heavy_")) trace("NOTICE", "key=" + text.getKey());
        });
        var status = ClientPayloadBridge.status;
        ClientPayloadBridge.status = packet -> {
            status.accept(packet);
            if (packet.dark()) trace("STATUS", "slot=" + packet.slot() + " windup=" + packet.windupTicks()
                    + " cooldown=" + packet.cooldownSeconds() + " origin=" + packet.windupOrigin().isPresent());
        };
        var swing = ClientPayloadBridge.swing;
        ClientPayloadBridge.swing = packet -> {
            swing.accept(packet);
            trace("ACK", "style=" + packet.style() + " id=" + packet.attackId() + " seq=" + packet.sequence()
                    + " owner=" + packet.playerId() + " tick=" + packet.startedTick());
        };
        mc.getConnection().getConnection().channel().pipeline().addBefore("packet_handler", "absfield_input", this);
    }

    @Override
    public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
        if (message instanceof ServerboundCustomPayloadPacket packet && packet.payload() instanceof HeavyIntentPayload intent)
            trace("REQUEST", "active=" + intent.active() + " slot=" + intent.slot() + " seq=" + intent.sequence());
        context.write(message, promise);
    }

    void chat(Minecraft mc) throws IllegalAccessException {
        for (var row : (List<?>) messages.get(mc.gui.getChat().storeState())) {
            if (row instanceof GuiMessage line && reported.add(line)
                    && line.content().getContents() instanceof TranslatableContents text
                    && text.getKey().startsWith("mastery.absmod."))
                trace("CHAT", "key=" + text.getKey() + " text=" + line.content().getString().replace(' ', '_'));
        }
    }

    static void tooltip(Minecraft mc, int slot) {
        var stack = mc.player.getInventory().getItem(slot);
        for (var line : stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.Default.NORMAL)) {
            if (line.getContents() instanceof TranslatableContents text && text.getKey().startsWith("mastery.absmod."))
                trace("TIP", "slot=" + slot + " key=" + text.getKey() + " text=" + line.getString().replace(' ', '_'));
        }
    }
}
