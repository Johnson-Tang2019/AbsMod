package com.abyssredemption.absmod.client;

import net.minecraft.client.KeyMapping;

public final class BladeKeys {
    private static final net.neoforged.neoforge.client.settings.IKeyConflictContext DARK_BLADE =
            new net.neoforged.neoforge.client.settings.IKeyConflictContext() {
                @Override
                public boolean isActive() {
                    var mc = net.minecraft.client.Minecraft.getInstance();
                    return mc.screen == null && mc.player != null
                            && mc.player.getMainHandItem().getItem() instanceof com.abyssredemption.absmod.item.MeowBladeItem blade
                            && blade.stage().route() == com.abyssredemption.absmod.item.BladeRoute.DARK;
                }

                @Override
                public boolean conflicts(net.neoforged.neoforge.client.settings.IKeyConflictContext other) {
                    return this == other;
                }
            };
    public static final KeyMapping HEAVY = new KeyMapping("key.absmod.heavy", DARK_BLADE,
            com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_G, "key.categories.gameplay");
    public static final KeyMapping COMBAT_HUD = new KeyMapping("key.absmod.combat_hud",
            org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN, "key.categories.gameplay");
    private BladeKeys(){}
}
