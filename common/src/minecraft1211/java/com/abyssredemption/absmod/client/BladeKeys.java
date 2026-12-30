package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/** Route the overlapping weapon controls without rebinding the player's keys or firing a gun. */
public final class BladeKeys {
    static final String CURIOS = "key.curios.open.desc";
    static final String FIRE_MODE = "key.tacz.fire_select.desc";
    private static final IKeyConflictContext DARK_BLADE = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            var mc = Minecraft.getInstance();
            return mc.screen == null && mc.player != null && dark(mc.player.getMainHandItem());
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            // Allow sprint/sneak plus an unmodified binding. NeoForge prefers explicit chords.
            return this == other || other == KeyConflictContext.IN_GAME;
        }
    };

    public static final KeyMapping HEAVY = new KeyMapping("key.absmod.heavy", DARK_BLADE,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, KeyMapping.CATEGORY_GAMEPLAY);
    public static final KeyMapping COMBAT_HUD = new KeyMapping("key.absmod.combat_hud",
            GLFW.GLFW_KEY_UNKNOWN, KeyMapping.CATEGORY_GAMEPLAY);

    private record Chord(InputConstants.Key key, KeyModifier modifier) {
        Chord(KeyMapping binding) {
            this(binding.getKey(), binding.getKeyModifier());
        }
    }

    private record BladePress(ClientLevel level, LocalPlayer owner, ItemStack blade, int slot, Chord chord) {
        BladePress(Minecraft mc) {
            this(mc.level, mc.player, mc.player.getMainHandItem(), mc.player.getInventory().selected, new Chord(HEAVY));
        }
    }

    private final WeaponKeyPress<Chord, BladePress> input = new WeaponKeyPress<>();
    private KeyMapping problem;

    BladeKeys() {}

    private static boolean dark(ItemStack stack) {
        return stack.getItem() instanceof MeowBladeItem blade && blade.stage().route() == BladeRoute.DARK;
    }

    static boolean petalweaver(ItemStack stack) {
        var path = WeaponPaths.identify(stack);
        return path != null && path.role() == Role.GUN;
    }

    static KeyMapping fireMode(Minecraft mc) {
        return binding(mc, FIRE_MODE);
    }

    private static KeyMapping binding(Minecraft mc, String name) {
        for (var binding : mc.options.keyMappings) {
            if (binding.getName().equals(name)) return binding;
        }
        return null;
    }

    static boolean shared(KeyMapping key, KeyMapping other) {
        return other != null && !key.isUnbound() && key.getKey().equals(other.getKey())
                && key.getKeyModifier() == other.getKeyModifier();
    }

    static boolean sharesMenu(Minecraft mc, KeyMapping key) {
        return shared(key, binding(mc, CURIOS));
    }

    /** Unknown actions take precedence. TaCZ already checks for a gun in the main hand. */
    private static KeyMapping conflict(Minecraft mc) {
        if (HEAVY.isUnbound()) return HEAVY;
        for (var other : mc.options.keyMappings) {
            if (other != HEAVY && shared(HEAVY, other) && !CURIOS.equals(other.getName())
                    && !FIRE_MODE.equals(other.getName()) && other.getKeyConflictContext().isActive()) return other;
        }
        return null;
    }

    KeyMapping problem() {
        return problem;
    }

    /** NeoForge posts keyboard and mouse events after vanilla increments the matching mappings. */
    void onInput(Minecraft mc, InputConstants.Key key, int action, boolean eligible) {
        if (key.equals(InputConstants.UNKNOWN)) return;
        var menu = binding(mc, CURIOS);
        boolean menuKey = menu != null && key.equals(menu.getKey());
        boolean heavyKey = key.equals(HEAVY.getKey());
        if (action == GLFW.GLFW_RELEASE) {
            if (menuKey) input.release();
            // The main hand can leave this binding's active context before key-up.
            if (heavyKey || HEAVY.getKeyModifier().matches(key)) HEAVY.setDown(false);
            return;
        }
        boolean click = heavyKey && HEAVY.consumeClick();
        if (!click && !menuKey) return;
        if (mc.screen != null || mc.getOverlay() != null || !mc.isWindowActive() || mc.isPaused()
                || mc.player == null || mc.player.isSpectator() || !mc.player.isAlive() || mc.player.isSleeping()) return;
        boolean repeat = action == GLFW.GLFW_REPEAT;
        boolean heavy = click && !repeat && eligible && dark(mc.player.getMainHandItem()) && conflict(mc) == null;
        var mode = !repeat && menuKey && !heavy ? fireMode(mc) : null;
        boolean fire = mode != null && mc.mouseHandler.isMouseGrabbed()
                && mode.isActiveAndMatches(key) && petalweaver(mc.player.getMainHandItem());
        // Releasing Ctrl before G must not let the remaining repeat open Curios. Only
        // take the initial menu click if the complete binding, including its modifier, matches.
        boolean reserved = input.click(menuKey ? new Chord(menu) : null, repeat, heavy ? new BladePress(mc) : null, fire);
        if (reserved && menu.isActiveAndMatches(key) && (repeat || shared(menu, heavy ? HEAVY : mode))) {
            menu.consumeClick();
        }
    }

    boolean poll(Minecraft mc, boolean eligible) {
        boolean dark = mc.player != null && dark(mc.player.getMainHandItem());
        problem = dark ? conflict(mc) : null;
        boolean ready = eligible && dark && problem == null;
        boolean pressed = input.poll(ready && input.pending() ? new BladePress(mc) : null);
        // Input devices can also emit a mapping click without a GLFW event.
        while (HEAVY.consumeClick()) {
            if (ready) {
                pressed = true;
                var menu = binding(mc, CURIOS);
                if (shared(HEAVY, menu)) menu.consumeClick();
            }
        }
        return pressed;
    }

    void cancel() {
        problem = null;
        input.cancel();
        while (HEAVY.consumeClick()) {
            // Discard pre-reload and pre-login actions.
        }
    }
}
