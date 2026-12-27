package com.abyssredemption.absmod.growth;

/** Stable display IDs and saved keys. Client rendering owns the actual palette. */
public enum BladeColor {
    ORIGINAL(0, "original"),
    DAWN(1, "dawn"),
    EMBER(2, "ember"),
    TIDE(3, "tide"),
    AURORA(4, "aurora");

    private final int id;
    private final String key;

    BladeColor(int id, String key) {
        this.id = id;
        this.key = key;
    }

    public int id() { return id; }
    public String key() { return key; }

    public static BladeColor byId(int id) {
        return switch (id) {
            case 1 -> DAWN;
            case 2 -> EMBER;
            case 3 -> TIDE;
            case 4 -> AURORA;
            default -> ORIGINAL;
        };
    }

    public static BladeColor byKey(String key) {
        if (key == null) return ORIGINAL;
        return switch (key) {
            case "dawn" -> DAWN;
            case "ember" -> EMBER;
            case "tide" -> TIDE;
            case "aurora" -> AURORA;
            default -> ORIGINAL;
        };
    }
}
