package com.abyssredemption.absmod.growth;

/** Stable display IDs and saved keys. */
public enum MineralStep {
    OFF(0, "off"),
    DAWN(1, "dawn"),
    EMBER(2, "ember"),
    TIDE(3, "tide");

    private final int id;
    private final String key;

    MineralStep(int id, String key) {
        this.id = id;
        this.key = key;
    }

    public int id() { return id; }
    public String key() { return key; }

    public static MineralStep byId(int id) {
        return switch (id) {
            case 1 -> DAWN;
            case 2 -> EMBER;
            case 3 -> TIDE;
            default -> OFF;
        };
    }

    public static MineralStep byKey(String key) {
        if (key == null) return OFF;
        return switch (key) {
            case "dawn" -> DAWN;
            case "ember" -> EMBER;
            case "tide" -> TIDE;
            default -> OFF;
        };
    }
}
