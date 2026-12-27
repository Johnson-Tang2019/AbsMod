package com.abyssredemption.absmod.survey;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** An immutable notebook, bounded to the four marked ore blocks. No coordinates are persisted. */
public record GeologyNotes(Map<Ore, Entry> entries) {
    public static final int SPAN = 24, ECHO_TICKS = 1200, ECHO_RADIUS = 5;
    public static final int FIRST = 1, ECHO = 2, LAYERS = 4, DEPTH = 8, METHODS = 16, WORLDS = 32;
    public static final GeologyNotes EMPTY = new GeologyNotes(Map.of());
    private static final Pattern BIOME = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");

    public GeologyNotes {
        entries = Map.copyOf(entries);
    }

    public enum Family { OPAL, SILVER, TIDE }

    public enum Ore {
        STONE("dawn_opal_ore", Family.OPAL),
        DEEP("deepslate_dawn_opal_ore", Family.OPAL),
        SILVER("ember_silver_ore", Family.SILVER),
        TIDE("star_tide_ore", Family.TIDE);

        private final String block;
        private final Family family;

        Ore(String block, Family family) {
            this.block = block;
            this.family = family;
        }

        public String key() { return name().toLowerCase(Locale.ROOT); }
        public String block() { return block; }
        public Family family() { return family; }
    }

    enum Method {
        PLAIN, SILK, FORTUNE;

        static Method of(int silk, int fortune) {
            return silk > 0 ? SILK : fortune > 0 ? FORTUNE : PLAIN;
        }
    }

    /** The aggregate count refers to blocks, never item drops or the number of enchantment levels. */
    public record Entry(int count, int lowest, int highest, int last, String biome,
                        int plain, int silk, int fortune, int echoes) {
        public Entry {
            if (count < 1 || plain < 0 || silk < 0 || fortune < 0 || echoes < 0 || echoes > count
                    || (long) plain + silk + fortune != count || !validY(lowest) || !validY(highest)
                    || last < lowest || last > highest || count == 1 && lowest != highest
                    || count == 2 && last != lowest && last != highest || !validBiome(biome)) {
                throw new IllegalArgumentException("Inconsistent natural ore observation");
            }
        }
    }

    private static boolean validY(int y) { return y >= -2032 && y <= 2031; }
    private static boolean validBiome(String id) {
        return id != null && id.length() <= 256 && BIOME.matcher(id).matches();
    }

    public Entry entry(Ore ore) { return entries.get(ore); }
    public int found() { return entries.size(); }
    public boolean found(Family family) {
        for (var ore : entries.keySet()) if (ore.family == family) return true;
        return false;
    }

    public int worlds() {
        int result = 0;
        for (var family : Family.values()) if (found(family)) result++;
        return result;
    }

    public boolean hasSilk(Family family) {
        for (var ore : entries.keySet()) if (ore.family == family && entry(ore).silk > 0) return true;
        return false;
    }

    public boolean hasFortune(Family family) {
        for (var ore : entries.keySet()) if (ore.family == family && entry(ore).fortune > 0) return true;
        return false;
    }

    private int extreme(boolean high) {
        var stone = entry(Ore.STONE);
        var deep = entry(Ore.DEEP);
        if (stone == null && deep == null) return 0;
        if (stone == null) return high ? deep.highest : deep.lowest;
        if (deep == null) return high ? stone.highest : stone.lowest;
        return high ? Math.max(stone.highest, deep.highest) : Math.min(stone.lowest, deep.lowest);
    }

    public int span() { return extreme(true) - extreme(false); }

    /** Suggest the closer of the two attainable thresholds to the natural placement peak, Y 8. */
    public record DepthGoal(boolean higher, int y) {}

    public DepthGoal depthGoal() {
        if (!found(Family.OPAL) || span() >= SPAN) return null;
        int above = extreme(false) + SPAN;
        int below = extreme(true) - SPAN;
        return Math.abs(above - 8) < Math.abs(below - 8)
                ? new DepthGoal(true, Math.min(64, Math.max(-48, above)))
                : new DepthGoal(false, Math.max(-48, Math.min(64, below)));
    }

    public int marks() {
        int result = found() == 0 ? 0 : FIRST;
        for (var entry : entries.values()) if (entry.echoes > 0) result |= ECHO;
        if (entry(Ore.STONE) != null && entry(Ore.DEEP) != null) result |= LAYERS;
        if (span() >= SPAN) result |= DEPTH;
        for (var family : Family.values()) if (hasSilk(family) && hasFortune(family)) result |= METHODS;
        if (worlds() == 3) result |= WORLDS;
        return result;
    }

    GeologyNotes mine(Ore ore, int y, String biome, Method method, boolean echo) {
        var old = entry(ore);
        if (!validY(y) || !validBiome(biome) || method == null || old != null && old.count == Integer.MAX_VALUE)
            return this;
        int count = old == null ? 0 : old.count;
        int plain = old == null ? 0 : old.plain;
        int silk = old == null ? 0 : old.silk;
        int fortune = old == null ? 0 : old.fortune;
        int echoes = old == null ? 0 : old.echoes;
        int low = old == null ? y : Math.min(y, old.lowest);
        int high = old == null ? y : Math.max(y, old.highest);
        switch (method) {
            case PLAIN -> plain++;
            case SILK -> silk++;
            case FORTUNE -> fortune++;
        }
        var next = new EnumMap<Ore, Entry>(Ore.class);
        next.putAll(entries);
        next.put(ore, new Entry(count + 1, low, high, y, biome, plain, silk, fortune, echoes + (echo ? 1 : 0)));
        return new GeologyNotes(next);
    }

    /** One transient signal. Its exact center never appears on the menu or in the persisted notebook. */
    record Signal(Family family, long heard, int x, int y, int z) {
        boolean active(Family here, long now) {
            return here == family && heard >= 0 && now >= heard && now - heard <= ECHO_TICKS;
        }

        boolean matches(Family here, long now, int bx, int by, int bz) {
            if (!active(here, now)) return false;
            long dx = (long) bx - x, dy = (long) by - y, dz = (long) bz - z;
            if (Math.abs(dx) > ECHO_RADIUS || Math.abs(dy) > ECHO_RADIUS || Math.abs(dz) > ECHO_RADIUS) return false;
            return dx * dx + dy * dy + dz * dz <= ECHO_RADIUS * ECHO_RADIUS;
        }
    }
}
