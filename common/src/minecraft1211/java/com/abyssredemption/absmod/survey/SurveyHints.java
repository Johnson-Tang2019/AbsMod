package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.item.Petalweaver;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Read the travel journal and the player's kit. Never scan for blocks, entities or safe destinations. */
public final class SurveyHints {
    private SurveyHints() {}

    private enum Ore {
        OPAL("opal", Level.OVERWORLD, VeinSurvey.Target.OPAL, "dawn_opal", MobEffects.NIGHT_VISION, MobEffects.DIG_SPEED),
        SILVER("silver", Level.NETHER, VeinSurvey.Target.EMBER, "ember_silver_ingot", MobEffects.FIRE_RESISTANCE, MobEffects.WATER_BREATHING),
        TIDE("tide", Level.END, VeinSurvey.Target.TIDE, "star_tide_crystal", MobEffects.SLOW_FALLING, MobEffects.JUMP);

        final String key, material;
        final ResourceKey<Level> dimension;
        final VeinSurvey.Target ore;
        final Holder<MobEffect> first, second;

        Ore(String key, ResourceKey<Level> dimension, VeinSurvey.Target ore, String material,
            Holder<MobEffect> first, Holder<MobEffect> second) {
            this.key = key;
            this.dimension = dimension;
            this.ore = ore;
            this.material = material;
            this.first = first;
            this.second = second;
        }

        Component travel() {
            return text("travel." + switch (this) {
                case OPAL -> "overworld";
                case SILVER -> "nether";
                case TIDE -> "end";
            });
        }
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("pin.absmod.hint." + key, args);
    }

    private static Item item(String key) {
        return BuiltInRegistries.ITEM.get(Petalweaver.id(key));
    }

    private static boolean has(ServerPlayer p, Item type) {
        return p.getOffhandItem().is(type) || p.getInventory().items.stream().anyMatch(stack -> stack.is(type));
    }

    private static boolean plain(ServerPlayer p, Item material, boolean allowOffhand) {
        var sample = material.getDefaultInstance();
        if (allowOffhand && ItemStack.isSameItemSameComponents(sample, p.getOffhandItem())) return true;
        for (var stack : p.getInventory().items) if (ItemStack.isSameItemSameComponents(sample, stack)) return true;
        return false;
    }

    private static CompoundTag notes(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static int waitSeconds(ServerPlayer p, String field) {
        long left = notes(p).getLong(field) - WaypointLedger.now(p);
        return left > 0 && left <= 100 ? (int) ((left + 19) / 20) : 0;
    }

    public static Component hint(ServerPlayer p, String key) {
        if (p.level().dimension() == CherryArena.DIMENSION) return text("travel.arena");
        return switch (key) {
            case "survey.signal" -> lens(p);
            case "survey.opal" -> ore(p, Ore.OPAL, false);
            case "survey.silver" -> ore(p, Ore.SILVER, false);
            case "survey.tide" -> ore(p, Ore.TIDE, false);
            case "survey.mark" -> mark(p, false);
            case "survey.smelt" -> text(has(p, item("raw_ember_silver")) || has(p, item("ember_silver_ore"))
                    ? "smelt.fire" : "smelt.take");
            case "survey.hone" -> hone(p);
            case "survey.return" -> shuttle(p);
            case "survey.dawn" -> tone(p, Ore.OPAL);
            case "survey.ember" -> tone(p, Ore.SILVER);
            case "survey.star" -> tone(p, Ore.TIDE);
            case "trek.opal" -> trek(p, Ore.OPAL);
            case "trek.silver" -> trek(p, Ore.SILVER);
            case "trek.tide" -> trek(p, Ore.TIDE);
            default -> text("guide");
        };
    }

    private static Component buildLens(ServerPlayer p) {
        if (!has(p, Items.AMETHYST_SHARD)) return text("lens.amethyst");
        if (!has(p, Items.GLASS_PANE)) return text("lens.glass");
        if (!has(p, Items.COPPER_INGOT)) return text("lens.copper");
        if (!has(p, Items.PINK_PETALS)) return text("lens.petals");
        return text("lens.make");
    }

    private static Component lens(ServerPlayer p) {
        if (VeinSurvey.modes(p.level()).isEmpty()) return text("travel.overworld");
        if (!has(p, item("vein_lens"))) return buildLens(p);
        if (!p.getMainHandItem().is(item("vein_lens"))) return text("lens.hold");
        int wait = waitSeconds(p, "absmod:vein_lens_ready");
        return wait > 0 ? text("lens.wait", wait) : text("lens.use");
    }

    private static Component ore(ServerPlayer p, Ore kind, boolean echo) {
        if (p.level().dimension() != kind.dimension) return kind.travel();
        var state = BuiltInRegistries.BLOCK.get(Petalweaver.id(kind.ore.id())).defaultBlockState();
        var hand = p.getMainHandItem();
        if (!hand.isCorrectToolForDrops(state) && !p.getOffhandItem().isCorrectToolForDrops(state)
                && p.getInventory().items.stream().noneMatch(stack -> stack.isCorrectToolForDrops(state)))
            return text(kind == Ore.TIDE ? "ore.diamond" : "ore.iron");
        if (echo) return text("trek.dig." + kind.key);
        if (hand.is(item("vein_lens"))) return filter(p, kind);
        return text("ore." + kind.key);
    }

    private static Component filter(ServerPlayer p, Ore kind) {
        if (!kind.ore.id().equals(notes(p).getString("absmod:vein_lens_mode"))
                && kind == Ore.OPAL) return text("lens.filter");
        return lens(p);
    }

    private static Component mark(ServerPlayer p, boolean trek) {
        if (!has(p, item("rose_wayfinder"))) {
            if (!has(p, Items.COMPASS)) return text("mark.compass");
            if (!has(p, item("dawn_opal"))) return text("mark.opal");
            if (!has(p, Items.PINK_PETALS)) return text("mark.petals");
            return text("mark.make");
        }
        if (trek && !has(p, item("vein_lens"))) return buildLens(p);
        if (!p.getMainHandItem().is(item("rose_wayfinder"))) return text("mark.hold");
        if (trek && !p.getOffhandItem().is(item("vein_lens"))) return text("mark.lens");
        if (WaypointLedger.fighting(p)) return text("travel.peace");
        return text("mark.use");
    }

    private static Component trek(ServerPlayer p, Ore kind) {
        if (p.level().dimension() != kind.dimension) return kind.travel();
        var phase = SurveyTrek.phase(p);
        return switch (phase) {
            case MARK -> mark(p, true);
            case SCAN -> {
                if (!has(p, item("vein_lens"))) yield buildLens(p);
                if (!p.getMainHandItem().is(item("vein_lens"))) yield text("lens.hold");
                var home = WaypointLedger.marked(p);
                double distance = home == null ? 0 : p.blockPosition().distSqr(home);
                // Use the lens radius only to rule out impossible signals. Never infer an ore's position.
                if (distance < 8 * 8) yield text("trek.out");
                if (distance > 112 * 112) yield text("trek.in");
                yield filter(p, kind);
            }
            case DIG -> ore(p, kind, true);
            case PICK_UP -> text("trek.sample." + kind.key);
            case RETURN, REPORT -> {
                if (!has(p, item("rose_wayfinder"))) yield text("mark.make");
                if (!p.getMainHandItem().is(item("rose_wayfinder"))) yield text("mark.hold");
                yield text(phase == SurveyTrek.Phase.REPORT ? "trek.report" : "trek.home");
            }
        };
    }

    private static Component shuttle(ServerPlayer p) {
        var target = WaypointLedger.marked(p);
        if (target == null) return mark(p, false);
        var tool = item("star_tide_shuttle");
        if (!has(p, tool)) return text("shuttle.make");
        if (!plain(p, Items.ENDER_PEARL, true)) return text("shuttle.pearl");
        if (WaypointLedger.fighting(p)) return text("travel.peace");
        if (WaypointLedger.remaining(p) > 0) return text("shuttle.wait");
        double d = p.distanceToSqr(Vec3.atBottomCenterOf(target));
        if (d <= 1) return text("shuttle.leave");
        if (d > 80 * 80) return text("shuttle.near");
        if (!p.getMainHandItem().is(tool)) return text("shuttle.hold");
        return text(p.getUseItem().is(tool) ? "shuttle.still" : "shuttle.use");
    }

    private static Component hone(ServerPlayer p) {
        var tool = item("ember_honing_file");
        if (!has(p, tool)) return text("hone.make");
        if (!plain(p, item("ember_silver_ingot"), false)) return text("hone.ingot");
        if (!p.getMainHandItem().is(tool)) return text("hone.hold");
        var gear = p.getOffhandItem();
        if (!EmberHoningFileItem.supported(gear) || !gear.isDamaged()) return text("hone.tool");
        return text(p.isUsingItem() ? "hone.release" : "hone.use");
    }

    private static Component tone(ServerPlayer p, Ore kind) {
        if (!has(p, item("aurora_geode"))) return text("tone.make");
        if (p.hasEffect(kind.first) || p.hasEffect(kind.second)) return text("tone.buff");
        if (!has(p, item(kind.material))) return text("tone.find." + kind.key);
        if (!p.getMainHandItem().is(item("aurora_geode"))) return text("tone.hold");
        if (!p.getOffhandItem().is(item(kind.material))) return text("tone.off." + kind.key);
        int wait = waitSeconds(p, "absmod:aurora_geode_ready");
        return wait > 0 ? text("tone.wait", wait) : text("tone.use");
    }
}
