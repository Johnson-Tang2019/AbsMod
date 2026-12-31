package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.spirit.BondAdvice;
import com.abyssredemption.absmod.spirit.BladeAffection;
import com.abyssredemption.absmod.spirit.ResonanceMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Pink resonance workshop with server-owned inputs and a standard container button. */
public final class ResonanceScreen extends AbstractContainerScreen<ResonanceMenu> {
    private static final int INK = 0xFF562342;
    private static final int PAPER = 0xFFFFEAF3;
    private static final int BORDER = 0xFFAD557E;
    private static final int SLOT_EDGE = 0xFFDA95B4;
    private static final int SLOT_FILL = 0xFFFFF6FA;
    private static final Component ACTION = label("action");
    private Button confirmButton;
    private Button temperButton;

    public ResonanceScreen(ResonanceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = ResonanceMenu.WIDTH;
        imageHeight = ResonanceMenu.HEIGHT;
    }

    @Override
    protected void init() {
        super.init();
        temperButton = addRenderableWidget(TemperingScreen.button(leftPos + 132, topPos + 4, 74, 17,
                Component.translatable("container.absmod.tempering"), button -> {
                    var mode = Minecraft.getInstance().gameMode;
                    if (mode != null) mode.handleInventoryButtonClick(menu.containerId, ResonanceMenu.TEMPER_BUTTON);
                }));
        confirmButton = addRenderableWidget(new ResonanceButton(leftPos + 130, topPos + 111, button -> {
            var mode = Minecraft.getInstance().gameMode;
            if (mode != null) {
                mode.handleInventoryButtonClick(menu.containerId, ResonanceMenu.CONFIRM_BUTTON);
            }
        }));
        updateConfirmButton();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateConfirmButton();
    }

    private void updateConfirmButton() {
        confirmButton.active = problem() == null;
        temperButton.visible = menu.canOpenTempering();
    }

    private Component problem() {
        if (menu.isComplete()) {
            return label("close_to_continue");
        }
        if (!(menu.getSlot(0).getItem().getItem() instanceof MeowBladeItem blade)) {
            return label("insert_blade");
        }
        var stage = blade.stage();
        int next = stage.number() + 1;
        if (!stage.route().accepts(next)) return label("max_stage");
        if (next == 9 && !menu.mirrorCleared()) return label("limit");
        if (menu.currentAffection() < 0) {
            return label("check_identity");
        }
        int required = ResonanceMenu.affection(stage.route(), next);
        if (menu.currentAffection() < required) {
            double shortage = Math.round((required - menu.currentAffection()) * 10) / 10.0;
            return label("insufficient_bond", shortage);
        }
        if (!menu.hasMaterials(ResonanceMenu.costs(stage.route(), next))) {
            return label("insufficient_items");
        }
        return null;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float delta, int mouseX, int mouseY) {
        drawPanel(graphics);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        var advice = menu.advice();
        if (advice.step() != BondAdvice.Step.HIDDEN && menu.getCarried().isEmpty()
                && (isHovering(121, 76, 85, 29, mouseX, mouseY) || isHovering(126, 32, 80, 12, mouseX, mouseY))) {
            graphics.renderComponentTooltip(font, adviceLines(advice), mouseX, mouseY);
        } else {
            renderTooltip(graphics, mouseX, mouseY);
        }
    }

    private static String adviceKey(BondAdvice advice) {
        return "advice." + advice.step().name().toLowerCase(Locale.ROOT);
    }

    private static List<Component> adviceLines(BondAdvice advice) {
        List<Component> lines = new ArrayList<>();
        String key = adviceKey(advice);
        lines.add(label(key).copy().withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
        var step = advice.step();
        if (step == BondAdvice.Step.BATH) lines.add(label(key + ".how"));
        if (step == BondAdvice.Step.TALK || step == BondAdvice.Step.GIFT || step == BondAdvice.Step.BATH
                || step == BondAdvice.Step.WALK) lines.add(label("advice.manifest.how"));
        lines.add(switch (step) {
            case BATH -> label("advice.pool");
            case WALK -> label(key + ".how", advice.walkingSeconds());
            case HUNT -> label(key + ".how", advice.uniqueTargets());
            default -> label(key + ".how");
        });
        if (!advice.available()) return lines;
        lines.add(label("advice.claims", advice.talked() ? 1 : 0, advice.gifted() ? 1 : 0, advice.bathed() ? 1 : 0));
        lines.add(label("advice.counts", advice.follow(), BladeAffection.DAILY_FOLLOW_LIMIT,
                advice.combat(), BladeAffection.DAILY_COMBAT_LIMIT));
        if (advice.shortWalk()) lines.add(label("advice.short", advice.walkingSeconds()));
        if (advice.shortBath()) lines.add(label("advice.short_bath"));
        if (advice.locked()) lines.add(label("advice.locked"));
        if (advice.rewound()) lines.add(label("advice.rewound"));
        if (!advice.locked() && !advice.rewound()) lines.add(label("advice.clock", advice.secondsLeft()));
        lines.add(label("advice.reset"));
        return lines;
    }

    private void drawPanel(GuiGraphics graphics) {
        int x = leftPos;
        int y = topPos;
        graphics.fill(x + 2, y + 3, x + imageWidth + 2, y + imageHeight + 3, 0xAA49243C);
        graphics.fill(x, y, x + imageWidth, y + imageHeight, BORDER);
        graphics.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, PAPER);
        graphics.fill(x + 2, y + 2, x + imageWidth - 2, y + 25, 0xFFF2B6CE);
        graphics.fill(x + 2, y + 24, x + imageWidth - 2, y + 25, SLOT_EDGE);
        graphics.fill(x + 10, y + 74, x + imageWidth - 10, y + 75, SLOT_EDGE);
        graphics.fill(x + 10, y + 132, x + imageWidth - 10, y + 133, SLOT_EDGE);
        for (var slot : menu.slots) {
            if (slot.isActive()) {
                int slotX = x + slot.x;
                int slotY = y + slot.y;
                graphics.fill(slotX - 1, slotY - 1, slotX + 17, slotY + 17, SLOT_EDGE);
                graphics.fill(slotX, slotY, slotX + 16, slotY + 16, SLOT_FILL);
            }
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, 16, 10, INK, false);
        graphics.drawString(font, label("blade"), 16, 34, INK, false);
        graphics.drawString(font, label("materials"), 53, 34, INK, false);
        graphics.drawString(font, label("preview"), 16, 77, INK, false);
        graphics.drawString(font, label("required"), 53, 77, INK, false);
        var advice = menu.advice();
        if (advice.step() == BondAdvice.Step.HIDDEN) {
            graphics.drawString(font, label("bond"), 121, 77, INK, false);
        } else {
            TemperingScreen.fit(graphics, font, label(adviceKey(advice)), 126, 34, 80, INK, false);
            TemperingScreen.fit(graphics, font, label("advice.hover"), 121, 77, 85, INK, false);
        }
        graphics.drawString(font, playerInventoryTitle, 28, 135, INK, false);
        if (menu.getSlot(0).getItem().getItem() instanceof MeowBladeItem blade) {
            var stage = blade.stage();
            int next = stage.number() + 1;
            if (next == 9 && stage.route().accepts(next)) {
                var status = label(menu.mirrorCleared() ? "trial_passed" : "trial_needed");
                graphics.drawString(font, status, imageWidth-13-font.width(status), 10, INK, false);
            }
            if (stage.route().accepts(next) && menu.currentAffection() >= 0) {
                graphics.drawString(font, label("bond_progress", menu.currentAffection(),
                        ResonanceMenu.affection(stage.route(), next)), 121, 92, INK, false);
            }
        }
        Component problem = problem();
        if (problem != null) {
            graphics.drawString(font, problem, 16, 117, INK, false);
        }
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("screen.absmod.resonance." + key, args);
    }

    private static final class ResonanceButton extends Button {
        private ResonanceButton(int x, int y, OnPress onPress) {
            super(x, y, 70, 19, ACTION, onPress, DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            int fill = active ? isHoveredOrFocused() ? 0xFFAA3D73 : 0xFF8E2C61 : 0xFFF0C9DC;
            graphics.fill(x, y, x + getWidth(), y + getHeight(), BORDER);
            graphics.fill(x + 1, y + 1, x + getWidth() - 1, y + getHeight() - 1, fill);
            var font = Minecraft.getInstance().font;
            graphics.drawString(font, getMessage(), x + (getWidth() - font.width(getMessage())) / 2,
                    y + (getHeight() - 8) / 2, active ? 0xFFFFFFFF : INK, false);
        }
    }
}
