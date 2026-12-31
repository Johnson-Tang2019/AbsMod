package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.combat.BladePractice;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.growth.SupplyReview;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.item.MeowBladeRecipe;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.network.GuideCompanionPayload;
import com.abyssredemption.absmod.network.GuideCompanionPayload.Row;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.abyssredemption.absmod.survey.SurveyHints;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Read once on the server thread for the ordinary guide. Never open a menu or transact on a player's behalf. */
public final class GuideCompanion {
    private static final List<JourneyLog.Entry> STAMPS = JourneyLog.PAGES.stream().flatMap(List::stream).toList();
    private final ServerPlayer player;
    private final List<ItemStack> bag;
    private final List<Row> rows = new ArrayList<>();
    private final boolean survival;

    private GuideCompanion(ServerPlayer player) {
        this.player = player;
        bag = player.getInventory().items;
        survival = Expedition.eligible(player);
    }

    private static BiConsumer<ServerPlayer, GuideCompanionPayload> sender = (player, snapshot) -> {};

    public static void bind(BiConsumer<ServerPlayer, GuideCompanionPayload> deliver) {
        sender = java.util.Objects.requireNonNull(deliver);
    }

    public static void send(ServerPlayer player) {
        if (player.connection != null && player.connection.isAcceptingMessages()
                && player.server.isSameThread() && player.server.getPlayerList().getPlayer(player.getUUID()) == player)
            sender.accept(player, suggest(player));
    }

    public static GuideCompanionPayload suggest(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || !(player.getMainHandItem().getItem() instanceof FieldGuideItem))
            return GuideCompanionPayload.EMPTY;
        return new GuideCompanion(player).collect();
    }

    private GuideCompanionPayload collect() {
        // A read never removes a completed or unavailable bookmark.
        int pin = JourneyPins.index(player);
        if (pin >= 0 && pin < STAMPS.size()) {
            var entry = STAMPS.get(pin);
            if (JourneyLog.status(player, entry.advancement()) == JourneyLog.Status.OPEN)
                add(new Row(entry.icon(), entry.page(), Component.translatable("journey.absmod." + entry.key() + ".name"),
                        JourneyHints.hint(player, entry)));
        }
        var plan = SupplyPlan.snapshot(player);
        var review = SupplyReview.inspect(plan, player.getInventory());
        if (review.needsReview()) {
            add(row("supply", Items.AMETHYST_SHARD, 159, review.hint()));
        } else if (plan.status() == SupplyPlan.Status.ACTIVE) {
            plan.lines().stream().filter(line -> line.missing() > 0).findFirst().ifPresent(line ->
                    add(row("supply", Items.AMETHYST_SHARD, 159, need(line.item(), line.missing()))));
        } else if (plan.status() == SupplyPlan.Status.READY) {
            add(row("supply", Items.AMETHYST_SHARD, 159, text("stocked")));
        } else if (plan.status() == SupplyPlan.Status.UNAVAILABLE) {
            add(row("supply", Items.AMETHYST_SHARD, 159, text("gun_plan")));
        }

        var route = com.abyssredemption.absmod.survey.Homecoming.snapshot(player);
        if (route.available() && route.stage() > 0) {
            boolean meal = route.stage() == 2;
            add(row("homecoming", JourneyHints.item(meal ? "cherry_tea_table" : "dawn_opal"), meal ? 229 : 228,
                    HomecomingHints.hint(player, meal ? "homecoming.picnic" : "homecoming.victory")));
        }
        var weapon = equipment();
        if (weapon != null) add(weapon.row());
        // A first blade remains a special seven-slot recipe, never a vanilla recipe-book unlock.
        if (weapon == null && !has("spectral_meow_blade") && open("normal_stage_1"))
            firstBlade();
        if (survival && rows.size() < GuideCompanionPayload.LIMIT) explore();
        if (survival && weapon != null && rows.size() < GuideCompanionPayload.LIMIT) practice(weapon);
        if (rows.size() < GuideCompanionPayload.LIMIT) home();
        if (survival && open("commissions/open"))
            add(row("jobs", Items.PAPER, 113, text(count(Items.PAPER) > 0 ? "paper" : "bring_paper")));
        if (rows.isEmpty()) add(row("browse", Items.BOOK, 1, text("routes")));
        return new GuideCompanionPayload(rows);
    }

    private void add(Row row) {
        if (rows.size() == GuideCompanionPayload.LIMIT || row.page() > JourneyLog.LAST_GUIDE_PAGE) return;
        if (rows.stream().noneMatch(other -> other.page() == row.page())) rows.add(row);
    }

    private static Row row(String name, Item icon, int page, Component action) {
        return new Row(BuiltInRegistries.ITEM.getKey(icon), page, text("title." + name), action);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("guide.absmod.companion." + key, args);
    }

    private static Component need(Item item, int count) {
        return text("need", item.getDescription(), count);
    }

    private boolean open(String path) {
        return JourneyLog.status(player, Petalweaver.id("progression/" + path)) == JourneyLog.Status.OPEN;
    }

    private int count(Item item) {
        int total = 0;
        for (var stack : bag) if (stack.is(item)) total += stack.getCount();
        return total;
    }

    private boolean has(String id) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(id)).filter(item -> count(item) > 0).isPresent();
    }

    private void firstBlade() {
        var recipe = player.server.getRecipeManager().byKey(Petalweaver.id("meow_blade")).orElse(null);
        if (recipe == null || recipe.value() != MeowBladeRecipe.INSTANCE) return;
        for (var item : List.of(Items.DIAMOND_SWORD, Items.AMETHYST_SHARD, Items.COD, Items.PINK_DYE)) {
            int missing = (item == Items.AMETHYST_SHARD ? 4 : 1) - count(item);
            if (missing > 0) {
                add(row("blade", Items.DIAMOND_SWORD, 2, need(item, missing)));
                return;
            }
        }
        add(row("blade", Items.DIAMOND_SWORD, 2, text("forge")));
    }

    /** Avoid routing a borrowed blade or an unavailable soul to the workshop. No initialization or recovery here. */
    private boolean owned(ItemStack stack) {
        if (!stack.has(BladeSoulComponents.REFERENCE)) return true;
        try {
            return BladeSoulStore.find(player.server).map(store -> BladeSoulService.requireRecord(store, stack))
                    .flatMap(record -> record.ownerId()).filter(player.getUUID()::equals).isPresent();
        } catch (IllegalStateException invalid) {
            return false;
        }
    }

    private record Weapon(ItemStack item, Role role, int rank, int priority, Row row) {}

    @Nullable
    private Weapon equipment() {
        Weapon best = null;
        for (var stack : bag) {
            var path = WeaponPaths.identify(stack);
            if (path == null || !stack.isItemEnabled(player.level().enabledFeatures()) || !owned(stack)) continue;
            if (stack.isDamageableItem() && stack.getDamageValue() >= stack.getMaxDamage()) {
                if (path.role() == Role.BLADE && best == null)
                    best = new Weapon(stack, path.role(), -1, 0, row("repair", Items.ANVIL, 12, text("anvil")));
                continue;
            }
            var current = WeaponMastery.read(stack);
            if (current.rank() == WeaponPaths.MAX_RANK) {
                if (best == null || best.priority() < 1)
                    best = new Weapon(stack, path.role(), current.rank(), 1, row("arts", Items.PINK_PETALS, 110, text("art")));
                continue;
            }
            var price = WeaponPaths.price(current.rank() + 1);
            Component action = null;
            int priority = 6, page = 107;
            if (current.points() < price.points()) {
                priority = 2;
                page = 108;
                action = survival ? text("points", price.points() - current.points()) : text("mode");
            } else if (!has("resonance_heart")) {
                priority = 3;
                action = text("heart");
            } else if (player.experienceLevel < price.levels()) {
                priority = 4;
                page = 109;
                action = text("levels", price.levels() - player.experienceLevel);
            } else {
                for (var cost : price.items()) {
                    int missing = cost.count() - count(cost.item());
                    if (missing > 0) {
                        priority = 5;
                        page = 109;
                        action = need(cost.item(), missing);
                        break;
                    }
                }
            }
            if (best == null || priority > best.priority()) {
                var title = text("temper." + path.role().name().toLowerCase(Locale.ROOT), current.rank() + 1);
                var row = new Row(BuiltInRegistries.ITEM.getKey(icon(stack, path.role())), page, title,
                        action == null ? text("workshop") : action);
                best = new Weapon(stack, path.role(), current.rank(), priority, row);
            }
        }
        return best;
    }

    // A TaCZ registry item without its GunId has no defined firearm model. Follow the gun trial's icon.
    private static Item icon(ItemStack stack, Role role) {
        return role == Role.GUN ? Items.SPYGLASS : stack.getItem();
    }

    private void explore() {
        var level = player.level().dimension();
        if (level == Level.OVERWORLD && count(Items.SPYGLASS) > 0 && open("treasure/riddle")) {
            add(row("scroll", Items.SPYGLASS, 191, text("spyglass")));
            return;
        }
        if (level != Level.OVERWORLD && level != Level.NETHER && level != Level.END) return;
        if (has("vein_lens") && open("survey/signal")) {
            add(row("survey", JourneyHints.item("vein_lens"), 129, text("lens")));
            return;
        }
        if (count(Items.FLINT) > 0 && open("geology/first")) {
            add(row("rock", Items.FLINT, 209, text("flint")));
            return;
        }
        String ore = level == Level.NETHER ? "silver" : level == Level.END ? "tide" : "opal";
        if (has("vein_lens") && open("survey/" + ore)) {
            add(row("survey", JourneyHints.item("vein_lens"), level == Level.NETHER ? 132 : level == Level.END ? 135 : 130,
                    SurveyHints.hint(player, "survey." + ore)));
        } else if (level == Level.OVERWORLD && count(Items.COMPASS) > 0 && open("follow_the_compass")) {
            add(row("landmark", Items.COMPASS, 101, text("compass")));
        }
    }

    private void practice(Weapon weapon) {
        if (weapon.rank() < 0 || player.level().dimension() == CherryArena.DIMENSION) return;
        if (player.level().dimension() == Level.OVERWORLD && BladePractice.normalSword(weapon.item())
                && (open("practice/draw") || open("practice/chain") || open("practice/step"))) {
            boolean ready = count(Items.TARGET) > 0 && count(Items.CHERRY_PLANKS) > 0;
            add(row("practice", Items.TARGET, 141, text(ready ? "target" : "build")));
            return;
        }
        String role = weapon.role().name().toLowerCase(Locale.ROOT);
        if (open("technique/" + role))
            add(row("trial", icon(weapon.item(), weapon.role()), switch (weapon.role()) {
                case BLADE -> 125;
                case BOW -> 126;
                case STAFF -> 127;
                case GUN -> 128;
            }, text("trial." + role)));
    }

    private void home() {
        if (open("cat_observe")) add(row("cat", Items.COD, 13, text("observe")));
        else if (open("cat_collection")) add(row("cat", Items.BOOK, 25, text("collection")));
        else if (has("bond_bell") && open("cat_bell")) add(row("cat", JourneyHints.item("bond_bell"), 28, text("bell")));
        else if (has("cat_nest") && has("bond_bell") && open("cat_nest"))
            add(row("cat", JourneyHints.item("cat_nest"), 27, text("nest")));
    }
}
