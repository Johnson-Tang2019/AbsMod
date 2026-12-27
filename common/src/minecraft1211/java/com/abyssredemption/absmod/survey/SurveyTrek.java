package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.survey.VeinSurvey.Target;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** A player's field notes. Only actual mark, survey, harvest and report actions advance the account. */
final class SurveyTrek {
    private static final String FOLDER = "absmod:survey_treks";
    private static final int NEAR = 24, FAR = 96, VEIN = 5, CAMP = 3;

    private SurveyTrek() {}

    private enum District {
        OVERWORLD(Target.OPAL, "opal", "dawn_opal", "dawn_opal_ore", "deepslate_dawn_opal_ore"),
        NETHER(Target.EMBER, "silver", "raw_ember_silver", "ember_silver_ore"),
        END(Target.TIDE, "tide", "star_tide_crystal", "star_tide_ore");

        final Target ore;
        final String key;
        final Set<ResourceLocation> samples;

        District(Target ore, String key, String... ids) {
            this.ore = ore;
            this.key = key;
            var accepted = new java.util.HashSet<ResourceLocation>();
            for (String id : ids) accepted.add(Petalweaver.id(id));
            this.samples = Set.copyOf(accepted);
        }

        @Nullable
        static District of(ServerPlayer owner) {
            var dimension = owner.level().dimension();
            if (dimension == Level.OVERWORLD) return OVERWORLD;
            if (dimension == Level.NETHER) return NETHER;
            return dimension == Level.END ? END : null;
        }

        boolean carries(ServerPlayer owner) {
            if (accepts(owner.getOffhandItem())) return true;
            for (var stack : owner.getInventory().items) if (accepts(stack)) return true;
            return false;
        }

        private boolean accepts(ItemStack stack) {
            return !stack.isEmpty() && samples.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        }
    }

    /** The server keeps the precise echo. Only direction, range feedback and results leave the server. */
    private record Trip(BlockPos home, @Nullable BlockPos echo, @Nullable BlockPos sample) {
        boolean inRange(BlockPos ore) {
            double distance = home.distSqr(ore);
            return distance >= NEAR * NEAR && distance <= FAR * FAR;
        }

        boolean matches(BlockPos ore) {
            return echo != null && echo.distSqr(ore) <= VEIN * VEIN && inRange(ore);
        }

        CompoundTag encode() {
            var tag = new CompoundTag();
            tag.putLong("home", home.asLong());
            if (echo != null) tag.putLong("echo", echo.asLong());
            if (sample != null) tag.putLong("sample", sample.asLong());
            return tag;
        }

        static Trip read(CompoundTag tag) {
            if (!tag.contains("home", Tag.TAG_LONG)) return null;
            var home = BlockPos.of(tag.getLong("home"));
            var echo = tag.contains("echo", Tag.TAG_LONG) ? BlockPos.of(tag.getLong("echo")) : null;
            var sample = tag.contains("sample", Tag.TAG_LONG) ? BlockPos.of(tag.getLong("sample")) : null;
            var trip = new Trip(home, echo, sample);
            if (echo != null && !trip.inRange(echo) || sample != null && !trip.matches(sample)) return null;
            return trip;
        }
    }

    @Nullable
    private static Trip active(ServerPlayer player, District district) {
        var data = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getCompound(FOLDER).getCompound(district.key);
        var trip = Trip.read(data);
        return trip != null && trip.home.equals(WaypointLedger.marked(player)) ? trip : null;
    }

    enum Phase { MARK, SCAN, DIG, PICK_UP, RETURN, REPORT }

    /** No coordinates, block reads, messages or writes in the optional personal HUD. */
    static Phase phase(ServerPlayer player) {
        var district = District.of(player);
        var trip = district == null ? null : active(player, district);
        if (trip == null) return Phase.MARK;
        if (trip.echo == null) return Phase.SCAN;
        if (trip.sample == null) return Phase.DIG;
        if (!district.carries(player)) return Phase.PICK_UP;
        return player.blockPosition().distSqr(trip.home) > CAMP * CAMP ? Phase.RETURN : Phase.REPORT;
    }

    private static boolean save(ServerPlayer player, District district, @Nullable Trip trip) {
        var root = player.getPersistentData();
        if (invalid(root, Player.PERSISTED_NBT_TAG)) return false;
        var kept = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (invalid(kept, FOLDER)) return false;
        var data = kept.getCompound(FOLDER);
        if (invalid(data, district.key)) return false;
        if (trip != null) data.put(district.key, trip.encode());
        else data.remove(district.key);
        if (data.isEmpty()) kept.remove(FOLDER);
        else kept.put(FOLDER, data);
        root.put(Player.PERSISTED_NBT_TAG, kept);
        return true;
    }

    private static boolean invalid(CompoundTag tag, String key) {
        return tag.contains(key) && !tag.contains(key, Tag.TAG_COMPOUND);
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("trek.absmod." + key, args);
    }

    private static void report(ServerPlayer owner, String key, Object... args) {
        owner.sendSystemMessage(text(key, args).withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    static void marked(ServerPlayer player, BlockPos home, @Nullable BlockPos previous) {
        var district = District.of(player);
        if (district == null || !Expedition.eligible(player)) return;
        boolean begin = player.getOffhandItem().getItem() instanceof VeinLensItem;
        if (home.equals(previous)) {
            if (!begin) return;
            if (active(player, district) != null) {
                hint(player, home);
                return;
            }
        } else if (!begin) {
            var kept = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(FOLDER);
            if (kept.contains(district.key) && save(player, district, null)) report(player, "abandoned");
            return;
        }
        if (!save(player, district, new Trip(home, null, null))) report(player, "unavailable");
        else report(player, "depart", district.ore.label(), NEAR, FAR);
    }

    static void heard(ServerPlayer player, VeinSurvey.Signal signal) {
        var district = District.of(player);
        if (district == null || !Expedition.eligible(player)) return;
        var trip = active(player, district);
        if (trip == null || trip.sample != null) return;
        if (signal.ore() != district.ore) {
            report(player, "filter", district.ore.label());
            return;
        }
        var ore = signal.position();
        if (!trip.inRange(ore)) {
            report(player, trip.home.distSqr(ore) < NEAR * NEAR ? "near" : "far", NEAR, FAR);
            return;
        }
        if (ore.equals(trip.echo)) return;
        if (save(player, district, new Trip(trip.home, ore, null))) report(player, "heard", district.ore.label(), VEIN);
        else report(player, "unavailable");
    }

    static void mined(ServerPlayer player, BlockPos ore, String discovery) {
        var district = District.of(player);
        if (district == null || !discovery.equals("survey/" + district.key)) return;
        var trip = active(player, district);
        if (trip == null || trip.sample != null) return;
        if (!trip.matches(ore)) {
            report(player, "unheard", district.ore.label());
            return;
        }
        if (!save(player, district, new Trip(trip.home, trip.echo, ore))) report(player, "unavailable");
        else report(player, "gathered", CAMP);
    }

    static void hint(ServerPlayer player, BlockPos home) {
        var district = District.of(player);
        if (district == null || !Expedition.eligible(player)) return;
        var trip = active(player, district);
        if (trip == null || !trip.home.equals(home)) return;
        if (trip.sample == null) {
            if (trip.echo == null) report(player, "seek", district.ore.label(), NEAR, FAR);
            else report(player, "dig", district.ore.label(), VEIN);
        } else {
            report(player, "gathered", CAMP);
        }
    }

    static void checkIn(ServerPlayer player, BlockPos home) {
        var district = District.of(player);
        if (district == null || !Expedition.eligible(player)) return;
        var trip = active(player, district);
        if (trip == null || !trip.home.equals(home)) return;
        if (trip.sample == null || player.blockPosition().distSqr(home) > CAMP * CAMP) {
            hint(player, home);
            return;
        }
        if (!district.carries(player)) {
            report(player, "missing", district.ore.label());
            return;
        }
        var path = "trek/" + district.key;
        var entry = player.server.getAdvancements().get(Petalweaver.id("progression/" + path));
        if (entry == null || !entry.value().criteria().containsKey("complete")) {
            report(player, "unavailable");
            return;
        }
        var progress = player.getAdvancements().getOrStartProgress(entry);
        boolean repeat = progress.isDone();
        if (!save(player, district, null)) {
            report(player, "unavailable");
            return;
        }
        if (!repeat) {
            BladeAdvancements.award(player, path);
            if (!progress.isDone()) {
                if (home.equals(WaypointLedger.marked(player))) save(player, district, trip);
                report(player, "unavailable");
                return;
            }
        }
        report(player, repeat ? "repeat" : "completed", district.ore.label(),
                Math.round(Math.sqrt(home.distSqr(trip.sample))));
    }
}
