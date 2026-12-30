package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.ResonanceHeartItem;
import com.abyssredemption.absmod.network.CombatFeedback;
import com.abyssredemption.absmod.network.CombatFeedback.Burst;
import com.abyssredemption.absmod.network.CombatFeedback.Recovery;
import com.abyssredemption.absmod.network.MasteryCue;
import com.abyssredemption.absmod.network.RelayCue;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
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
    private LocalPlayer wielder;
    private final ArtFeedback arts = new ArtFeedback();
    private final RelayFeedback relay = new RelayFeedback();
    private Component lastWarning;

    private record Flight(Burst cue, long time) {}

    private static Component label(String suffix, Object... args) {
        return Component.translatable("mastery.absmod." + suffix, args);
    }

    private static Component conflict() {
        var key = BladeKeys.HEAVY;
        var other = BladeCombatClient.heavyProblem();
        if (other == null) return null;
        return other == key ? label("unbound")
                : label("conflict", key.getTranslatedKeyMessage(), other.getDisplayName());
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
        boolean dark = stack.getItem() instanceof MeowBladeItem blade && blade.stage().route() == BladeRoute.DARK;
        if (!dark && !BladeKeys.petalweaver(stack)) return;
        var mc = Minecraft.getInstance();
        var mode = BladeKeys.fireMode(mc);
        var key = dark ? BladeKeys.HEAVY : mode;
        if (key == null) return;
        if (key.isUnbound()) {
            lines.add(label(dark ? "unbound" : "fire_unbound").copy().withStyle(ChatFormatting.GOLD));
            return;
        }
        lines.add(label(dark ? "heavy" : "fire_mode", key.getTranslatedKeyMessage()).copy().withStyle(ChatFormatting.GRAY));
        if (dark && BladeKeys.shared(key, mode))
            lines.add(label("shared_fire").copy().withStyle(ChatFormatting.GRAY));
        if (BladeKeys.sharesMenu(mc, key))
            lines.add(label("shared_curios").copy().withStyle(ChatFormatting.GRAY));
    }

    public void accept(CombatFeedback event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.level.dimension().location().equals(event.dimension())) return;
        resetIfChanged(mc);
        if (event instanceof Burst cue) {
            if (CombatVisuals.reduced() || mc.player.distanceToSqr(cue.x(), cue.y(), cue.z()) > 48 * 48) return;
            if (flights.size() >= 10) flights.removeFirst();
            flights.addLast(new Flight(cue, world.getGameTime()));
        } else if (wielder.getId() == event.owner()) {
            if (event instanceof MasteryCue cue) arts.defeat(cue);
            if (event instanceof Recovery update) arts.recover(update.serverTick(), update.ticks());
            if (event instanceof RelayCue cue) relay.accept(cue);
        }
    }

    private void resetIfChanged(Minecraft mc) {
        if (mc.level == world && mc.player == wielder) return;
        world = mc.level;
        wielder = mc.player;
        arts.clear();
        relay.clear();
        DuelHintHud.clear();
        lastWarning = null;
        flights.clear();
    }

    public void tick() {
        var mc = Minecraft.getInstance();
        resetIfChanged(mc);
        if (world == null || mc.player == null || mc.isPaused()) return;
        arts.tick();
        relay.tick(mc);
        if (mc.screen == null && mc.getOverlay() == null && mc.isWindowActive() && mc.player.isAlive()
                && !mc.player.isSpectator() && !mc.player.isSleeping()
                && mc.player.getMainHandItem().getItem() instanceof MeowBladeItem blade && blade.stage().route() == BladeRoute.DARK) {
            var warning = conflict();
            if (warning != null && !warning.equals(lastWarning)) {
                mc.player.displayClientMessage(warning.copy().withStyle(ChatFormatting.GOLD), false);
            }
            lastWarning = warning;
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
            int strands = !CombatVisuals.conservative() && cue.twin() ? 2 : 1;
            for (int sign = 0; sign < strands; sign++) {
                double offset = angle + Math.PI * sign;
                var at = center.add(Math.cos(offset) * .21, 0, Math.sin(offset) * .21);
                world.addParticle(sign == 0 ? tint : PEARL, at.x, at.y, at.z, 0, .015, 0);
            }
            if (cue.aura() == Burst.Aura.NONE || age < 5) continue;
            double radius = cue.aura() == Burst.Aura.TRAIL ? .45 + .5 * t : .64;
            double y = cue.aura() == Burst.Aura.RISE ? 1.2 * t : cue.aura() == Burst.Aura.TRAIL ? .12 : .68;
            var at = source.position().add(radius * Math.cos(angle * 2), y, radius * Math.sin(angle * 2));
            world.addParticle(cue.aura() == Burst.Aura.HALO ? LILAC : PEARL, at.x, at.y, at.z, 0, .02, 0);
        }
    }

    public void render(GuiGraphics g) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player != wielder || mc.level != world || mc.screen != null
                || mc.getOverlay() != null || mc.options.hideGui || !mc.player.isAlive()
                || mc.player.isSpectator() || mc.player.isSleeping()) return;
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
        arts.draw(mc, g);
        if (!DuelHintHud.draw(mc, g)) relay.draw(mc, g);
    }
}
