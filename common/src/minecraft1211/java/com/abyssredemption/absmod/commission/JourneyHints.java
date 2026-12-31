package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.combat.BladePractice;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.commission.Commission.Route;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.survey.LanternPatrol;
import com.abyssredemption.absmod.survey.SurveyHints;
import java.util.EnumSet;
import java.util.Locale;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** One personal next action, evaluated only for the currently pinned open entry on the server thread. */
public final class JourneyHints {
    private JourneyHints() {}

    static Component text(String key, Object... arguments) {
        return Component.translatable("pin.absmod.hint." + key, arguments);
    }

    static Item item(String key) {
        return BuiltInRegistries.ITEM.get(Petalweaver.id(key));
    }

    static boolean has(ServerPlayer player, Item item) {
        return player.getOffhandItem().is(item)
                || player.getInventory().items.stream().anyMatch(stack -> stack.is(item));
    }

    public static Component hint(ServerPlayer player, JourneyLog.Entry entry) {
        if (!Expedition.eligible(player)) return text("mode");
        return switch (entry.key()) {
            case "commissions.open" -> text("job.open");
            case "commissions.kitchen" -> order(player, Route.KITCHEN);
            case "commissions.workshop" -> order(player, Route.WORKSHOP);
            case "commissions.hunt" -> order(player, Route.HUNT);
            case "commissions.round", "commissions.veteran" -> round(player);
            case "echoes.brook_wheel" -> GuardianHints.echo(player, Landmark.BROOK_WHEEL);
            case "echoes.dew_observatory" -> GuardianHints.echo(player, Landmark.DEW_OBSERVATORY);
            case "echoes.tide_arch" -> GuardianHints.echo(player, Landmark.TIDE_ARCH);
            case "echoes.bloom_tea_house" -> GuardianHints.echo(player, Landmark.BLOOM_TEA_HOUSE);
            case "echoes.snow_bell_lodge" -> GuardianHints.echo(player, Landmark.SNOW_BELL_LODGE);
            case "echoes.sun_dial_ruins" -> GuardianHints.echo(player, Landmark.SUN_DIAL_RUINS);
            case "echoes.complete" -> GuardianHints.collection(player);
            case "tempering.plan" -> plan(player);
            case "feedback.relay" -> relay(player, entry);
            case "technique.blade" -> technique(player, Role.BLADE);
            case "technique.bow" -> technique(player, Role.BOW);
            case "technique.staff" -> technique(player, Role.STAFF);
            case "technique.gun" -> technique(player, Role.GUN);
            case "technique.complete" -> nextTrial(player);
            case "keepsakes.four_flavors" -> CompanionHints.tea(player, false);
            case "keepsakes.tea_game" -> CompanionHints.tea(player, true);
            case "outings.first" -> CompanionHints.outing(player, false);
            case "outings.album" -> CompanionHints.outing(player, true);
            case "survey.signal", "survey.opal", "survey.silver", "survey.tide", "survey.mark",
                    "survey.smelt", "survey.hone", "survey.return", "survey.dawn", "survey.ember",
                    "survey.star", "trek.opal", "trek.silver", "trek.tide" -> SurveyHints.hint(player, entry.key());
            case "survey.aurora" -> aurora(player);
            case "practice.draw", "practice.chain", "practice.step" -> practice(player);
            case "review.clear", "review.again", "review.clean" -> GuardianHints.duel(player, entry.key());
            case "review.overworld" -> GuardianHints.region(player, Level.OVERWORLD);
            case "review.nether" -> GuardianHints.region(player, Level.NETHER);
            case "review.end" -> GuardianHints.region(player, Level.END);
            case "picnic.share", "picnic.wish", "picnic.pair", "picnic.camp", "picnic.moon",
                    "picnic.album" -> PicnicHints.hint(player, entry.key());
            case "treasure.riddle", "treasure.trace", "treasure.attune", "treasure.clear",
                    "treasure.volumes", "treasure.all" -> TreasureHints.hint(player, entry.key());
            case "ranged.middle", "ranged.close_in", "ranged.all_ranges", "ranged.left",
                    "ranged.right", "ranged.reverse" -> RangedHints.hint(player, entry.key());
            case "gun_practice.tempo", "gun_practice.switch", "gun_practice.loop",
                    "gun_practice.reload", "gun_practice.follow", "gun_practice.reserve" -> GunPracticeHints.hint(player, entry.key());
            case "geology.first", "geology.echo", "geology.layers",
                    "geology.span", "geology.methods", "geology.worlds" -> GeologyHints.hint(player, entry.key());
            case "reserve.fit", "reserve.trigger", "reserve.refill",
                    "reserve.dawn", "reserve.ember", "reserve.tide" -> ReserveHints.hint(player, entry.key());
            case "ore_charms.bind", "ore_charms.trace", "ore_charms.gather",
                    "ore_charms.silk", "ore_charms.duet", "ore_charms.bloom" -> OreCharmHints.hint(player, entry.key());
            case "spring_fishing.cast", "spring_fishing.catch", "spring_fishing.lantern",
                    "spring_fishing.pair", "spring_fishing.steam", "spring_fishing.gift" ->
                    FishingHints.hint(player, entry.key());
            case "spring_supper.meal", "spring_supper.tea", "spring_supper.cordial",
                    "spring_supper.lantern", "spring_supper.cat", "spring_supper.menu" ->
                    SupperHints.hint(player, entry.key());
            case "sounding.signal", "sounding.closer", "sounding.chord",
                    "sounding.cradle", "sounding.cluster", "sounding.sow" -> SoundingHints.hint(player, entry.key());
            case "spring_tray.seed", "spring_tray.tint", "spring_tray.chime",
                    "spring_tray.harvest", "spring_tray.blossom", "spring_tray.harmony" -> SpringTrayHints.hint(player, entry.key());
            case "homecoming.sample", "homecoming.victory", "homecoming.picnic",
                    "homecoming.deep", "homecoming.wish", "homecoming.encore" -> HomecomingHints.hint(player, entry.key());
            case "listening_guard.ready", "listening_guard.deflect", "listening_guard.answer",
                    "listening_guard.night", "listening_guard.sidestep", "listening_guard.steadfast" ->
                    GuardHints.hint(player, entry.key());
            case "mineral_step.first", "mineral_step.dawn", "mineral_step.ember", "mineral_step.tide",
                    "mineral_step.complete", "mineral_step.follow_up" -> StepHints.hint(player, entry.key());
            case "field_temper.sample", "field_temper.defeat", "field_temper.complete",
                    "field_temper.overworld", "field_temper.nether", "field_temper.end" ->
                    com.abyssredemption.absmod.survey.FieldTemperHints.hint(player, entry.key());
            case "technique_encore.start", "technique_encore.repeat", "technique_encore.blade",
                    "technique_encore.bow", "technique_encore.staff", "technique_encore.relay" ->
                    com.abyssredemption.absmod.combat.TechniqueHints.hint(player, entry.key());
            case "patrol.overworld", "patrol.nether", "patrol.end", "patrol.focus", "patrol.relay",
                    "patrol.complete" -> patrol(player, entry.key());
            default -> text("guide");
        };
    }

    private static Component order(ServerPlayer player, Route route) {
        if (!JourneyLog.earned(player, "commissions/open")) return text("job.open");
        int ticks = CommissionLedger.remaining(player, route);
        if (ticks > 0) return text("job.wait", (ticks + 19) / 20);
        var job = Commission.at(route, Commission.index(route, CommissionLedger.completed(player, route)));
        for (var cost : job.supplies()) {
            int need = cost.amount() - CommissionLedger.available(player.getInventory(), cost);
            if (need > 0) return text("cost." + cost.key().getPath(), need);
        }
        if (route == Route.HUNT) {
            int points = CommissionLedger.progress(player);
            if (points < job.target()) return text("job.hunt", points, job.target());
        }
        return text("job.turnin." + route.key());
    }

    private static Component round(ServerPlayer player) {
        long total = 0;
        int wait = Integer.MAX_VALUE;
        for (var route : Route.values()) {
            int n = CommissionLedger.completed(player, route);
            if (n == 0) return order(player, route);
            total += n;
            wait = Math.min(wait, CommissionLedger.remaining(player, route));
        }
        if (wait > 0) return text("job.wait", (wait + 19) / 20);
        // A revoked advancement can require another genuine hand-in, even after the numeric threshold.
        return total < CommissionLedger.VETERAN ? text("job.total", total, CommissionLedger.VETERAN) : text("job.more");
    }

    private static boolean canPlan(ItemStack stack) {
        var path = WeaponPaths.identify(stack);
        return path != null && path.reaches(false, path.stage() + 2);
    }

    private static Component plan(ServerPlayer player) {
        var heart = item("resonance_heart");
        if (!has(player, heart)) return text("plan.make");
        if (!canPlan(player.getOffhandItem()) && player.getInventory().items.stream().noneMatch(JourneyHints::canPlan))
            return text("plan.weapon");
        return text(player.getMainHandItem().is(heart) || player.getOffhandItem().is(heart) ? "plan.total" : "plan.open");
    }

    private static Role role(ItemStack stack) {
        var path = WeaponPaths.identify(stack);
        return path == null ? null : path.role();
    }

    private static String key(Role role) {
        return role.name().toLowerCase(Locale.ROOT);
    }

    private static EnumSet<Role> weapons(ServerPlayer player) {
        var have = EnumSet.noneOf(Role.class);
        for (var stack : player.getInventory().items) {
            if (stack.isEmpty()) continue;
            var type = role(stack);
            if (type != null) have.add(type);
        }
        var other = role(player.getOffhandItem());
        if (other != null) have.add(other);
        return have;
    }

    private static Component relay(ServerPlayer player, JourneyLog.Entry entry) {
        if (player.level().dimension() == CherryArena.DIMENSION) return text("travel.arena");
        var have = weapons(player);
        if (have.size() < 2) return text("relay.carry");
        var holder = player.server.getAdvancements().get(entry.advancement());
        if (holder == null) return text("guide");
        int count = 0;
        for (String done : player.getAdvancements().getOrStartProgress(holder).getCompletedCriteria()) {
            for (var candidate : Role.values()) if (key(candidate).equals(done)) {
                count++;
                have.remove(candidate);
            }
        }
        if (have.isEmpty()) return text("relay.new");
        if (count == 0) return text("relay.switch");
        return text("relay." + key(have.iterator().next()), count);
    }

    private static Component technique(ServerPlayer player, Role type) {
        if (player.level().dimension() == CherryArena.DIMENSION) return text("travel.arena");
        if (type == Role.GUN && !BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("tacz:modern_kinetic_gun")))
            return text("trial.optional");
        return text((role(player.getMainHandItem()) == type ? "trial." : "hold.") + key(type));
    }

    private static Component nextTrial(ServerPlayer player) {
        var held = role(player.getMainHandItem());
        var have = weapons(player);
        Role fallback = null;
        for (var candidate : Role.values()) {
            if (JourneyLog.earned(player, "technique/" + key(candidate))) continue;
            if (held == candidate) return technique(player, candidate);
            if (fallback == null || !have.contains(fallback) && have.contains(candidate)) fallback = candidate;
        }
        return fallback == null ? text("guide") : technique(player, fallback);
    }

    private static Component aurora(ServerPlayer player) {
        String next = null;
        int priority = -1;
        for (String tone : new String[]{"dawn", "ember", "star"}) {
            if (JourneyLog.earned(player, "survey/" + tone)) continue;
            var material = item(switch (tone) {
                case "dawn" -> "dawn_opal";
                case "ember" -> "ember_silver_ingot";
                default -> "star_tide_crystal";
            });
            int match = player.getOffhandItem().is(material) ? 2 : has(player, material) ? 1 : 0;
            if (match > priority) {
                priority = match;
                next = tone;
            }
        }
        return next == null ? text("guide") : SurveyHints.hint(player, "survey." + next);
    }

    private static Component patrol(ServerPlayer player, String key) {
        var dimension = player.level().dimension();
        if (dimension == CherryArena.DIMENSION) return text("travel.arena");
        String here = dimension == Level.OVERWORLD ? "overworld" : dimension == Level.NETHER ? "nether"
                : dimension == Level.END ? "end" : "";
        boolean focus = key.equals("patrol.focus"), relay = key.equals("patrol.relay");
        if (key.equals("patrol.complete")) {
            // Resolve the current world first, then the first remaining personal realm.
            if (here.isEmpty() || JourneyLog.earned(player, "patrol/" + here)) {
                for (String world : new String[]{"overworld", "nether", "end"})
                    if (!JourneyLog.earned(player, "patrol/" + world)) return text("travel." + world);
            }
        } else if (!focus && !relay && !key.equals("patrol." + here)) {
            return text("travel." + key.substring("patrol.".length()));
        }
        if (here.isEmpty()) return text("travel.overworld");
        var patrol = LanternPatrol.snapshot(player);
        int count = patrol.count();
        if (!patrol.hasLantern()) return text("patrol.lantern");
        if (!patrol.active() || count == 3) {
            if (patrol.active() && !patrol.atCamp()) return text("patrol.home");
            if (!has(player, item("rose_wayfinder"))) return SurveyHints.hint(player, "survey.mark");
            if (!player.getMainHandItem().is(item("rose_wayfinder"))) return text("mark.hold");
            if (!player.getOffhandItem().is(item("cherry_blossom_lantern"))) return text("patrol.offhand");
            if (!patrol.active()) return SurveyHints.hint(player, "survey.mark");
            if ((focus && patrol.distinctRoles() != 1) || (relay && patrol.distinctRoles() != 3))
                return text("patrol.retry");
            return text("patrol.report");
        }
        if (patrol.tooFar()) return text("patrol.near");
        // A direction records only the first credited class defeat on that side of camp.
        boolean mixed = (focus && patrol.distinctRoles() > 1) || (relay && patrol.distinctRoles() < count);
        var held = role(player.getMainHandItem());
        if (!mixed && focus && count > 0) {
            Role needed = patrol.roles().values().iterator().next();
            if (held != needed) return text("hold." + key(needed));
        }
        if (!mixed && relay && count > 0 && (held == null || patrol.roles().containsValue(held))) {
            for (Role next : weapons(player)) if (!patrol.roles().containsValue(next)) return text("hold." + key(next));
            return text("patrol.swap");
        }
        if (held == null) return text("patrol.weapon");
        if (count == 0) return text(focus ? "patrol.one" : relay ? "patrol.three" : "patrol.hunt");
        var open = Component.empty();
        for (var side : Direction.Plane.HORIZONTAL) {
            if (patrol.roles().containsKey(side)) continue;
            if (!open.getSiblings().isEmpty()) open.append("/");
            open.append(text("patrol." + side.getName()));
        }
        return text(mixed ? "patrol.finish" : "patrol.next", count, open);
    }

    private static Component practice(ServerPlayer player) {
        if (player.level().dimension() != Level.OVERWORLD) return text("travel.overworld");
        var drill = BladePractice.snapshot(player);
        if (drill == null) return text(BladePractice.normalSword(player.getMainHandItem()) ? "practice.start" : "practice.blade");
        if (drill.settling()) return text("practice.wait");
        int cuts = drill.cuts();
        return switch (drill.lesson()) {
            case "draw" -> text(cuts == 0 ? "practice.draw" : "practice.release");
            case "chain" -> cuts < 5 ? text("practice.chain", cuts) : text("practice.release");
            case "step" -> text(cuts == 0 ? "practice.left" : cuts == 1 ? "practice.right" : "practice.release");
            default -> text("guide");
        };
    }
}
