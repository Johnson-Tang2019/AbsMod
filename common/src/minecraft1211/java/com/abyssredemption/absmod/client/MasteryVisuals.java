package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.ResonanceHeartItem;
import com.abyssredemption.absmod.network.MasteryCue;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Short, bounded responses to server confirmations. Nothing rendered here can hit an entity. */
public final class MasteryVisuals {
    private static final DustParticleOptions PINK = new DustParticleOptions(new Vector3f(1F, .52F, .75F), .82F);
    private static final DustParticleOptions LILAC = new DustParticleOptions(new Vector3f(.72F, .42F, 1F), .86F);
    private static final DustParticleOptions PEARL = new DustParticleOptions(new Vector3f(1F, .89F, .95F), .65F);
    private static final int LIFE = 16;
    private final ArrayDeque<Flight> flights = new ArrayDeque<>();
    private ClientLevel world;
    private MasteryCue recent;
    private int remaining;
    private boolean warned;

    private record Flight(MasteryCue cue, long time) {}

    private static Component label(String suffix, Object... args) {
        return Component.translatable("mastery.absmod." + suffix, args);
    }

    private static Component conflict() {
        var key = BladeKeys.HEAVY;
        if (key.isUnbound()) return label("unbound");
        for (var other : Minecraft.getInstance().options.keyMappings) {
            if (other != key && other.getKey().equals(key.getKey()) && other.getKeyModifier() == key.getKeyModifier()
                    && other.getKeyConflictContext().isActive()) {
                return label("conflict", key.getTranslatedKeyMessage(), Component.translatable(other.getName()));
            }
        }
        return null;
    }

    public static void tooltip(ItemStack stack, List<Component> lines) {
        if (stack.getItem() instanceof ResonanceHeartItem) {
            lines.add(label("open_hint").copy().withStyle(ChatFormatting.LIGHT_PURPLE));
            return;
        }
        if (!WeaponMastery.supports(stack)) return;
        var p = WeaponMastery.read(stack);
        lines.add(label("summary", p.kills(), p.points(), p.rank(), label("art." + p.art()))
                .copy().withStyle(ChatFormatting.LIGHT_PURPLE));
        if (p.rank() < WeaponPaths.MAX_RANK) {
            int needed = WeaponPaths.price(p.rank() + 1).points();
            boolean enough = p.points() >= needed;
            lines.add(label(enough ? "eligible" : "remaining", Math.max(0, needed - p.points()))
                    .copy().withStyle(enough ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }
        if (stack.getItem() instanceof MeowBladeItem blade && blade.stage().route() == BladeRoute.DARK) {
            var key = BladeKeys.HEAVY;
            lines.add(label("heavy", key.getTranslatedKeyMessage()).copy().withStyle(ChatFormatting.GRAY));
        }
    }

    public void accept(MasteryCue cue) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        resetIfChanged(mc.level);
        if (mc.player.getId() == cue.owner()) {
            recent = cue;
            remaining = 45;
        }
        if (CombatVisuals.reduced() || mc.player.distanceToSqr(cue.x(), cue.y(), cue.z()) > 48 * 48) return;
        if (flights.size() >= 10) flights.removeFirst();
        flights.addLast(new Flight(cue, world.getGameTime()));
    }

    private void resetIfChanged(ClientLevel level) {
        if (level == world) return;
        world = level;
        recent = null;
        warned = false;
        flights.clear();
    }

    public void tick() {
        var mc = Minecraft.getInstance();
        resetIfChanged(mc.level);
        if (world == null || mc.player == null || mc.isPaused()) return;
        if (recent != null && --remaining <= 0) recent = null;
        if (!warned && mc.screen == null && mc.player.getMainHandItem().getItem() instanceof MeowBladeItem blade
                && blade.stage().route() == BladeRoute.DARK) {
            var warning = conflict();
            if (warning != null) {
                mc.player.displayClientMessage(warning.copy().withStyle(ChatFormatting.GOLD), false);
                warned = true;
            }
        }
        if (CombatVisuals.reduced()) flights.clear();
        for (var iterator = flights.iterator(); iterator.hasNext();) {
            var f = iterator.next();
            long age = world.getGameTime() - f.time();
            var cue = f.cue();
            var source = world.getEntity(cue.owner());
            if (age < 0 || age >= LIFE || source == null || !source.isAlive()) {
                iterator.remove();
                continue;
            }
            if (CombatVisuals.conservative() && age % 2 != 0) continue;
            var point = source.position().add(0, source.getBbHeight() * .58, 0);
            Vec3 origin = new Vec3(cue.x(), cue.y(), cue.z());
            double t = (age + 1D) / LIFE;
            double angle = t * 2 * Math.PI;
            // Fold two short streams toward the wielder and keep the camera clear at the end.
            var center = origin.lerp(point, t * .89).add(0, Math.sin(Math.PI * t) * .8, 0);
            var tint = cue.dark() ? LILAC : PINK;
            int strands = !CombatVisuals.conservative() && (cue.gain() == 5 || cue.rank() >= 2) ? 2 : 1;
            for (int sign = 0; sign < strands; sign++) {
                double offset = angle + Math.PI * sign;
                var at = center.add(Math.cos(offset) * .21, 0, Math.sin(offset) * .21);
                world.addParticle(sign == 0 ? tint : PEARL, at.x, at.y, at.z, 0, .015, 0);
            }
            if (!cue.triggered() || age < 5) continue;
            double radius = cue.art() == 2 ? .45 + .5 * t : .64;
            double y = cue.art() == 1 ? 1.2 * t : cue.art() == 2 ? .12 : .68;
            var at = source.position().add(radius * Math.cos(angle * 2), y, radius * Math.sin(angle * 2));
            world.addParticle(cue.art() == 3 ? LILAC : PEARL, at.x, at.y, at.z, 0, .02, 0);
        }
    }

    public void render(GuiGraphics g) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level != world || mc.screen != null || mc.options.hideGui
                || mc.player.isSpectator()) return;
        var active = mc.player.getUseItem();
        if (active.getItem() instanceof BlossomBowItem bow && mc.options.getCameraType().isFirstPerson()) {
            // A slim reticle signals full draw even with all decorative particles disabled.
            float draw = BowItem.getPowerForTime(mc.player.getTicksUsingItem());
            int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
            int offset = 9 + Math.round((1 - draw) * 9);
            int tint = draw < 1F ? 0xBBFFF0F8 : bow.stage().dark() ? 0xFFF0AFFF : 0xFFFF94C1;
            for (int side : new int[]{-1, 1}) {
                int x = cx + offset * side;
                g.fill(x - 1, cy - 4, x + 2, cy + 5, 0x663E1936);
                g.fill(x, cy - 3, x + 1, cy + 4, tint);
                if (draw >= 1) g.fill(x - 2, cy, x + 3, cy + 1, tint);
            }
        }
        if (recent == null) return;
        int rank = recent.rank();
        boolean ready = rank < WeaponPaths.MAX_RANK && recent.points() >= WeaponPaths.price(rank + 1).points();
        int seconds = recent.secondsLeft(world.getGameTime(), 45 - remaining);
        var state = recent.triggered() ? label("activated", label("art." + recent.art()))
                : ready ? label("ready_short")
                : seconds > 0 ? label("cooling", seconds)
                : label("art." + recent.art());
        var line = label("hit", recent.gain(), recent.points(), state);
        int width = mc.font.width(line);
        // Keep feedback above the chat area, including the kill and advancement announcements.
        var chat = mc.gui.getChat();
        int chatHeight = (int) Math.ceil(chat.getHeight() * chat.getScale());
        int x = 11, y = Math.max(46, g.guiHeight() - 58 - chatHeight);
        float opacity = Mth.clamp(remaining / 8F, 0F, 1F);
        int alpha = (int) (255 * opacity) << 24;
        g.fill(x - 5, y - 4, x + width + 5, y + 12, ((int) (180 * opacity) << 24) | 0x382034);
        int accent = recent.dark() ? 0xEEB0FF : 0xFFC0DC;
        int size = rank >= WeaponPaths.MAX_RANK ? width :
                Math.round(width * Math.min(1F, recent.points() / (float) WeaponPaths.price(rank + 1).points()));
        g.fill(x, y + 10, x + size, y + 11, alpha | accent);
        g.drawString(mc.font, line, x, y, alpha | 0xFFF2F7, false);
    }
}
