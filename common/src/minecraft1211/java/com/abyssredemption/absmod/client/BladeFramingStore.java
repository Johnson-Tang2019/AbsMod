package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.client.animation.BladeFraming;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

/** Instance-local display preferences only. Never repair an unknown format or follow a linked file. */
final class BladeFramingStore {
    private final Path file;
    private BladeFraming saved = BladeFraming.DEFAULT;
    private boolean temporary;
    private String previous;

    BladeFramingStore(Path directory) {
        file = directory.resolve("config/absmod-blade-view.json");
        try {
            previous = read();
            if (previous != null) saved = parse(previous);
        } catch (IOException | RuntimeException error) {
            preserve(error);
        }
    }

    BladeFraming saved() { return saved; }
    boolean temporary() { return temporary; }

    private String read() throws IOException {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return null;
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 4096)
            throw new IOException("Unexpected blade view file");
        return Files.readString(file);
    }

    private static BladeFraming parse(String text) throws IOException {
        var data = new JsonObject();
        try (var reader = new JsonReader(new StringReader(text))) {
            reader.beginObject();
            while (reader.hasNext()) {
                var key = reader.nextName();
                if (data.has(key)) throw new IOException("Duplicate blade view key");
                if ("showIdle".equals(key) && reader.peek() == JsonToken.BOOLEAN) {
                    data.addProperty(key, reader.nextBoolean());
                } else if (reader.peek() == JsonToken.NUMBER) {
                    data.addProperty(key, Integer.parseInt(reader.nextString()));
                } else throw new IOException("Unexpected blade view value");
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT || data.size() != 6 || !data.has("version")
                    || data.get("version").getAsInt() != 1 || !data.has("showIdle")
                    || !data.get("showIdle").getAsJsonPrimitive().isBoolean())
                throw new IOException("Unsupported blade view file");
        }
        return new BladeFraming(data.get("outward").getAsInt(), data.get("lift").getAsInt(),
                data.get("tilt").getAsInt(), data.get("crop").getAsInt(), data.get("showIdle").getAsBoolean());
    }

    private void preserve(Exception error) {
        temporary = true;
        LogUtils.getLogger().warn("Keeping blade view changes in memory. Check {}.", file, error);
    }

    /** Called only on explicit confirmation. Unchanged defaults do not create a file. */
    void commit(BladeFraming value) {
        if (saved.equals(value)) return;
        saved = value;
        if (temporary) return;
        try {
            var data = new JsonObject();
            data.addProperty("version", 1);
            for (var control : BladeFraming.Control.values()) data.addProperty(control.key, value.get(control));
            data.addProperty("showIdle", value.showIdle());
            String next = data + "\n";
            Files.createDirectories(file.getParent());
            Path draft = Files.createTempFile(file.getParent(), "absmod-blade-view-", ".tmp");
            try {
                Files.writeString(draft, next);
                if (!Objects.equals(previous, read())) throw new IOException("Blade view file modified outside the game");
                if (previous == null) {
                    Files.move(draft, file);
                } else {
                    try {
                        Files.move(draft, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException ignored) {
                        Files.move(draft, file, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                previous = next;
            } finally {
                Files.deleteIfExists(draft);
            }
        } catch (IOException | RuntimeException error) {
            preserve(error);
        }
    }
}
