package com.abyssredemption.absmod.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.TreeSet;

/** Instance-local page numbers only. Neither search terms nor player or server data are saved. */
final class GuideNotes {
    private final Path file;
    private final TreeSet<Integer> stars = new TreeSet<>();
    private int last;
    private boolean writable = true;

    GuideNotes(Path gameDirectory) {
        file = gameDirectory.resolve("config/absmod-guide.json");
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 65536)
                throw new IOException("Unexpected guide notes file");
            var data = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            last = data.get("last").getAsInt();
            for (var value : data.getAsJsonArray("stars")) {
                int page = value.getAsInt();
                if (page > 0) stars.add(page);
            }
        } catch (IOException | RuntimeException error) {
            // Keep an unreadable file intact. The guide and temporary bookmarks still work.
            last = 0;
            stars.clear();
            unavailable(error);
        }
    }

    int last() { return last; }
    boolean temporary() { return !writable; }
    boolean saved(int page) { return stars.contains(page); }

    void toggle(int page) {
        if (!stars.remove(page)) stars.add(page);
        write();
    }

    void remember(int page) {
        if (last == page) return;
        last = page;
        write();
    }

    private void unavailable(Exception error) {
        writable = false;
        LogUtils.getLogger().warn("Cannot persist handbook page numbers. Keeping temporary notes.", error);
    }

    private void write() {
        if (!writable) return;
        try {
            var data = new JsonObject();
            data.addProperty("last", last);
            var list = new JsonArray();
            stars.forEach(list::add);
            data.add("stars", list);
            Files.createDirectories(file.getParent());
            var temp = Files.createTempFile(file.getParent(), "absmod-guide-", ".tmp");
            try {
                Files.writeString(temp, data + "\n");
                try {
                    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException | SecurityException error) {
            unavailable(error);
        }
    }
}
