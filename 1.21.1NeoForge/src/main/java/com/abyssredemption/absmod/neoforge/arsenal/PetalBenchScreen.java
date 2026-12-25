package com.abyssredemption.absmod.neoforge.arsenal;

import com.abyssredemption.absmod.item.Petalweaver;
import com.mojang.blaze3d.systems.RenderSystem;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.client.gui.GunSmithTableScreen;
import com.tacz.guns.inventory.GunSmithTableMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** A client layer on the real TaCZ workbench. No second container or shadow inventory. */
public final class PetalBenchScreen extends Screen {
    private static final int INK = 0xff4e3141;
    private static final int ROSE = 0xffaa355e;
    private static final int MAUVE = 0xff72536c;
    private static final int PANEL = 0xfffff7fa;
    private static final int WIDTH = 296;
    private static final int HEIGHT = 211;
    private static final int TAB_WIDTH = 94;
    private final GunSmithTableMenu bench;
    private final List<Integer> slots = new ArrayList<>();
    private int index;
    private int left, top, waiting;
    private boolean convert;
    private Button previous, next, route, confirm;
    private ResourceLocation displayed;

    private PetalBenchScreen(GunSmithTableMenu bench) {
        super(text("title"));
        this.bench = bench;
    }

    private static Component text(String id, Object... args) {
        return Component.translatable("arsenal.absmod." + id, args);
    }

    private static boolean accepts(Screen screen) {
        return screen instanceof GunSmithTableScreen table && Petalweaver.BENCH.equals(table.getMenu().getBlockId());
    }

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((ScreenEvent.Render.Post event) -> {
            if (!accepts(event.getScreen())) return;
            var g = event.getGuiGraphics();
            int x = event.getScreen().width - TAB_WIDTH - 5;
            g.pose().pushPose();
            g.pose().translate(0, 0, 480);
            card(g, x, 4, TAB_WIDTH, 17, inside(event.getScreen(), event.getMouseX(), event.getMouseY()) ? 0xffffccdf : PANEL);
            var font = Minecraft.getInstance().font;
            var caption = text("tab");
            g.drawString(font, caption, x + (TAB_WIDTH-font.width(caption))/2, 9, ROSE, false);
            g.pose().popPose();
        });
        bus.addListener((ScreenEvent.MouseButtonPressed.Pre event) -> {
            if (event.getButton() != 0 || !accepts(event.getScreen())
                    || !inside(event.getScreen(), event.getMouseX(), event.getMouseY())) return;
            event.setCanceled(true);
            open(event.getScreen());
        });
        bus.addListener((ScreenEvent.KeyPressed.Pre event) -> {
            if (event.getKeyCode() == GLFW.GLFW_KEY_P && accepts(event.getScreen())) {
                event.setCanceled(true);
                open(event.getScreen());
            }
        });
    }

    private static boolean inside(Screen screen, double x, double y) {
        return y >= 4 && y < 21 && x >= screen.width - TAB_WIDTH - 5 && x < screen.width - 5;
    }

    private static void open(Screen screen) {
        Minecraft.getInstance().pushGuiLayer(new PetalBenchScreen(((GunSmithTableScreen) screen).getMenu()));
    }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
        previous = button(10, 31, 21, Component.literal("<"), b -> select(-1));
        next = button(WIDTH-31, 31, 21, Component.literal(">"), b -> select(1));
        route = button(10, 183, 91, text("dusk"), b -> { convert = !convert; update(); });
        confirm = button(105, 183, 99, text("advance"), b -> submit());
        button(208, 183, 78, text("back"), b -> onClose());
        update();
    }

    private Button button(int x, int y, int w, Component title, Button.OnPress press) {
        return addRenderableWidget(new Button(left+x, top+y, w, 19, title, press, label -> label.get()) {
            @Override
            protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
                boolean hot = isHoveredOrFocused() && active;
                card(g, getX(), getY(), getWidth(), height, hot ? 0xffffbbd4 : active ? 0xffffe1ec : 0xffefe6eb);
                var f = Minecraft.getInstance().font;
                g.drawString(f, getMessage(), getX()+(getWidth()-f.width(getMessage()))/2, getY()+6,
                        active ? ROSE : 0xff907e87, false);
            }
        });
    }

    private void select(int delta) {
        if (slots.isEmpty()) return;
        index = Math.floorMod(index+delta, slots.size());
        convert = false;
        update();
    }

    private void update() {
        slots.clear();
        var inventory = minecraft.player.getInventory();
        for (int i = 0; i < inventory.items.size(); ++i) {
            if (Petalweaver.owns(PetalGuns.source(inventory.items.get(i)))) slots.add(i);
        }
        index = Math.min(index, Math.max(0, slots.size()-1));
        var key = slots.isEmpty() ? null : PetalGuns.source(inventory.items.get(slots.get(index)));
        if (displayed != null && !displayed.equals(key)) convert = false;
        displayed = key;
        previous.active = next.active = waiting == 0 && slots.size() > 1;
        route.active = waiting == 0 && Petalweaver.upgrade(key, true).isPresent();
        route.setMessage(text(convert ? "day" : "dusk"));
        var step = Petalweaver.upgrade(key, convert).orElse(null);
        confirm.setMessage(text(convert ? "convert" : "advance"));
        confirm.active = waiting == 0 && step != null && (minecraft.player.isCreative()
                || PetalGuns.find(inventory, step.catalyst()) >= 0 && PetalGuns.find(inventory, step.material()) >= 0);
    }

    private void submit() {
        if (!confirm.active || displayed == null || minecraft.player.containerMenu != bench) return;
        PacketDistributor.sendToServer(new PetalUpgradePayload(bench.containerId, slots.get(index), displayed, convert));
        waiting = 12;
        update();
    }

    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != bench) {
            onClose();
            return;
        }
        if (waiting > 0) --waiting;
        update();
    }

    private static void card(GuiGraphics g, int x, int y, int w, int h, int fill) {
        g.fill(x, y, x+w, y+h, fill);
        g.renderOutline(x, y, w, h, 0xffe6aec4);
    }

    private void center(GuiGraphics g, Component value, int x, int y, int color) {
        g.drawString(font, value, left+x-font.width(value)/2, top+y, color, false);
    }

    private void material(GuiGraphics g, int x, Item material) {
        int start = left+x;
        boolean ready = minecraft.player.isCreative() || PetalGuns.find(minecraft.player.getInventory(), material) >= 0;
        card(g, start, top+134, 135, 23, ready ? 0xfff1faf6 : 0xffffedf0);
        g.renderItem(material.getDefaultInstance(), start+4, top+137);
        g.drawString(font, material.getDescription(), start+24, top+142, ready ? 0xff326454 : ROSE, false);
    }

    private void preview(GuiGraphics g, ResourceLocation id, int center) {
        var texture = Petalweaver.id("textures/gun/hud/" + (id.getPath().startsWith("dark_") ? "moonlight" : "daydream") + ".png");
        g.fillGradient(left+center-66, top+55, left+center+66, top+101, 0xff755468, 0xff493442);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(texture, left+center-63, top+57, 126, 42, 0, 0, 576, 192, 576, 192);
        RenderSystem.disableBlend();
        center(g, Component.translatable("gun.absmod." + id.getPath()), center, 103, INK);
        TimelessAPI.getCommonGunIndex(id).ifPresent(gun -> {
            var data = gun.getGunData();
            center(g, text("stats", String.format(Locale.ROOT, "%.2f", data.getBulletData().getDamageAmount()),
                    data.getAmmoAmount()), center, 116, MAUVE);
        });
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, width, height, 0xa1221524);
        card(g, left, top, WIDTH, HEIGHT, PANEL);
        g.fill(left+1, top+1, left+WIDTH-1, top+24, 0xffffd9e7);
        center(g, title, 148, 9, ROSE);
        if (displayed == null) {
            center(g, text("empty"), 148, 67, ROSE);
            center(g, text("recipe"), 148, 91, INK);
            center(g, text("charges"), 148, 110, INK);
        } else {
            var current = minecraft.player.getInventory().items.get(slots.get(index));
            center(g, text("item", index+1, slots.size(), slots.get(index)+1,
                    font.plainSubstrByWidth(current.getHoverName().getString(), 108)), 148, 37, MAUVE);
            var step = Petalweaver.upgrade(displayed, convert).orElse(null);
            preview(g, displayed, step == null ? 148 : 77);
            if (step != null) {
                center(g, Component.literal("→"), 148, 78, ROSE);
                preview(g, step.result(), 219);
                material(g, 10, step.catalyst());
                material(g, 151, step.material());
                center(g, text(convert ? "warning" : "preserve"), 148, 165, convert ? ROSE : MAUVE);
            } else {
                center(g, text("cap"), 148, 147, ROSE);
            }
        }
        super.render(g, mouseX, mouseY, delta);
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {}
    @Override public void onClose() { minecraft.popGuiLayer(); }
    @Override public boolean isPauseScreen() { return false; }
}
