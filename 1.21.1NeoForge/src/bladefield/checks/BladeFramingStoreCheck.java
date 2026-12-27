package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.client.animation.BladeFraming;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Require a newly created test folder, never an existing profile or save. */
public final class BladeFramingStoreCheck {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory(Path.of("."), "blade-view-");
        Path file = directory.resolve("config/absmod-blade-view.json");
        try {
            var first = new BladeFramingStore(directory);
            first.commit(BladeFraming.DEFAULT);
            check(!Files.exists(file.getParent()), "Default settings wrote a folder");
            var target = new BladeFraming(-12, 15, 24, 40, false);
            first.commit(target);
            var saved = Files.readString(file);
            var second = new BladeFramingStore(directory);
            check(!second.temporary() && target.equals(second.saved()), "Failed to load saved view");
            second.commit(BladeFraming.DEFAULT);
            check(new BladeFramingStore(directory).saved().equals(BladeFraming.DEFAULT), "Reset failed");
            int errors = 0;
            for (String invalid : List.of("{", saved + "[]", saved.replace("\"version\":1", "\"version\":2"),
                    saved.replace("\"lift\":15", "\"lift\":16"), saved.replace("\"tilt\":24", "\"tilt\":0.1"),
                    saved.replace("\"showIdle\":false", "\"showIdle\":\"false\""), saved.replace("{", "{\"extra\":1,"),
                    saved.replace("{", "{\"version\":1,"), saved.replace("\"crop\":40", "\"distance\":38"),
                    saved + " ".repeat(4096))) {
                Files.writeString(file, invalid);
                var broken = new BladeFramingStore(directory);
                check(broken.temporary() && broken.saved().equals(BladeFraming.DEFAULT), "Bad config accepted");
                broken.commit(target);
                check(Files.readString(file).equals(invalid) && broken.saved().equals(target), "Bad config overwritten");
                ++errors;
            }
            Files.writeString(file, saved);
            var externallyEdited = new BladeFramingStore(directory);
            Files.writeString(file, "external");
            externallyEdited.commit(BladeFraming.DEFAULT);
            check(externallyEdited.temporary() && Files.readString(file).equals("external"), "Concurrent edit lost");
            System.out.printf("BLADE_VIEW_STORE default=ok roundtrip=ok reset=ok edited=ok malformed=%d%n", errors);
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.getParent());
            Files.deleteIfExists(directory);
        }
    }
}
