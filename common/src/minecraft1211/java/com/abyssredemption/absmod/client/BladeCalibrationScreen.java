package com.abyssredemption.absmod.client;

import static com.abyssredemption.absmod.client.BladeCalibration.text;

import com.abyssredemption.absmod.client.animation.BladeFraming;
import com.abyssredemption.absmod.client.animation.BladeFraming.Control;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.network.BladeOrigin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** The transparent side panel owns the entire draft. Closing, replacing or invalidating it discards the draft. */
public final class BladeCalibrationScreen extends Screen {
    private static final int WIDTH = 146, HEIGHT = 208;
    private static final int PLUM = 0xFF743252, INK = 0xFF4A243A, MUTED = 0xFF775669;
    private static final int PAPER = 0xFCFFF8FB, PINK = 0xFFFFDFEC, EDGE = 0xFFBE6287;
    private final BladeFramingStore store;
    private final LocalPlayer owner;
    private final ClientLevel world;
    private final HumanoidArm hand;
    private final BladeOrigin origin;
    private final long generation;
    private final ItemStack original;
    private BladeFraming draft;
    private int x, y;
    private boolean comparing;
    private final Adjust[] sliders = new Adjust[Control.values().length];
    private Button visibility, reset, confirm;

    BladeCalibrationScreen(Minecraft mc, BladeFramingStore store) {
        super(text("title"));
        this.store = store;
        owner = mc.player;
        world = mc.level;
        hand = owner.getMainArm();
        origin = BladeOrigin.capture(owner);
        original = owner.getMainHandItem().copy();
        generation = BladeMotionPlayer.generation();
        draft = store.saved();
    }

    boolean valid(Minecraft mc) {
        return owner == mc.player && world == mc.level && generation == BladeMotionPlayer.generation()
                && mc.getOverlay() == null && BladeCalibration.available(mc) && hand == owner.getMainArm()
                && origin.matches(owner, true) && ItemStack.matches(original, owner.getMainHandItem());
    }

    public BladeFraming preview() { return comparing ? store.saved() : draft; }

    @Override protected void init() {
        x = hand == HumanoidArm.RIGHT ? 8 : width - WIDTH - 8;
        y = (height - HEIGHT) / 2;
        comparing = false;
        addRenderableWidget(TemperingScreen.button(x + 117, y + 4, 22, 18, text("close"), b -> onClose()));
        for (var control : Control.values()) sliders[control.ordinal()] = addRenderableWidget(new Adjust(control));
        visibility = addRenderableWidget(TemperingScreen.button(x + 8, y + 146, 130, 19, Component.empty(), b -> {
            draft = draft.toggleIdle();
            refresh();
        }));
        reset = addRenderableWidget(TemperingScreen.button(x + 8, y + 178, 62, 22, text("reset"), b -> {
            draft = BladeFraming.DEFAULT;
            refresh();
        }));
        confirm = addRenderableWidget(TemperingScreen.button(x + 76, y + 178, 62, 22,
                text(store.temporary() ? "use" : "save"), b -> save()));
        refresh();
    }

    private void refresh() {
        for (var slider : sliders) {
            slider.active = !comparing && draft.showIdle();
            slider.updateMessage();
        }
        visibility.setMessage(text(preview().showIdle() ? "shown" : "action_only"));
        visibility.active = confirm.active = !comparing;
        reset.active = !comparing && !draft.equals(BladeFraming.DEFAULT);
    }

    private void save() {
        if (comparing || minecraft.screen != this || !valid(minecraft)) return;
        store.commit(draft);
        onClose();
        owner.displayClientMessage(text(store.temporary() ? "temporary" : "saved"), true);
    }

    @Override public void tick() {
        if (!valid(minecraft) || owner.hurtTime > 0) {
            onClose();
        } else if (comparing && !minecraft.isWindowActive()) {
            comparing = false;
            refresh();
        }
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE && mods == 0) {
            comparing = true;
            refresh();
            return true;
        }
        if (comparing && key != GLFW.GLFW_KEY_ESCAPE) return true;
        if (mods == 0 && draft.showIdle() && key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_4) {
            setFocused(sliders[key - GLFW.GLFW_KEY_1]);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override public boolean keyReleased(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            comparing = false;
            refresh();
            return true;
        }
        return super.keyReleased(key, scan, mods);
    }

    /** Intentionally omit the usual world blur. The item renderer alone supplies the preview. */
    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        TemperingScreen.panel(g, x, y, WIDTH, HEIGHT, EDGE, PAPER);
        TemperingScreen.panel(g, x + 3, y + 3, WIDTH - 6, 20, PINK, PINK);
        TemperingScreen.fit(g, font, title, x + 10, y + 9, 102, PLUM, false);
        var help = text(comparing ? "compare" : store.temporary() ? "readonly" : "hint");
        TemperingScreen.fit(g, font, help, x + 6, y + 167, 134, comparing ? PLUM : MUTED, true);
    }

    private final class Adjust extends AbstractSliderButton {
        private final Control control;

        Adjust(Control control) {
            super(BladeCalibrationScreen.this.x + 8, BladeCalibrationScreen.this.y + 26 + control.ordinal() * 30,
                    130, 28, Component.empty(), 0);
            this.control = control;
            updateMessage();
        }

        private String number() {
            int n = preview().get(control);
            return (n > 0 ? "+" : "") + n + (control == Control.TILT ? "°" : "%");
        }

        @Override protected void updateMessage() {
            value = (preview().get(control) - control.min) / (double) (control.max - control.min);
            setMessage(text(control.key).copy().append(" ").append(number()));
        }

        @Override protected void applyValue() {
            if (active && !comparing) {
                int next = (int) Math.round(control.min + value * (control.max - control.min));
                draft = draft.with(control, Math.clamp(next, control.min, control.max));
                refresh();
            }
        }

        @Override public boolean keyPressed(int key, int scan, int mods) {
            if (!active || comparing || mods != 0) return false;
            int n = draft.get(control);
            switch (key) {
                case GLFW.GLFW_KEY_LEFT -> n--;
                case GLFW.GLFW_KEY_RIGHT -> n++;
                case GLFW.GLFW_KEY_HOME -> n = 0;
                default -> { return false; }
            }
            draft = draft.with(control, Math.clamp(n, control.min, control.max));
            refresh();
            return true;
        }

        @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
            int left = getX(), top = getY(), span = getWidth() - 8;
            boolean focus = active && isHoveredOrFocused();
            int fill = !active ? 0xFFF3EBEF : focus ? 0xFFFFE6F1 : 0xFFFFFFFF;
            int tint = active ? PLUM : MUTED;
            TemperingScreen.panel(g, left, top, width, height, focus ? EDGE : 0xFFF2CFDB, fill);
            TemperingScreen.fit(g, font, text(control.key), left + 5, top + 4, 85, active ? INK : MUTED, false);
            var digits = Component.literal(number());
            g.drawString(font, digits, getRight() - font.width(digits) - 5, top + 4, tint, false);
            int track = top + 19;
            int at = left + 4 + (int) Math.round(value * span);
            int middle = left + 4 + Math.round((float) -control.min * span / (control.max - control.min));
            g.fill(left + 4, track - 1, getRight() - 4, track + 2, 0xFFE6CCD8);
            g.fill(Math.min(middle, at), track - 1, Math.max(middle, at), track + 2, active ? EDGE : MUTED);
            g.fill(middle, track - 3, middle + 1, track + 4, MUTED);
            TemperingScreen.panel(g, at - 3, track - 4, 7, 9, tint, focus ? PLUM : 0xFFFFC2DA);
        }
    }
}
