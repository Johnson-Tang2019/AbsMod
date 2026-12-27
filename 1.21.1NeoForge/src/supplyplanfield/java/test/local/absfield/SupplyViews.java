package test.local.absfield;

import static test.local.absfield.SupplyPlanField.check;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** Read the original HUD screenshots and check visibility independently of current payload state. */
final class SupplyViews {
    private final Map<String, Boolean> requested = new LinkedHashMap<>();
    private final AtomicInteger written = new AtomicInteger();

    void capture(Minecraft mc, String name, boolean visible) {
        check(mc.getWindow().getGuiScale() == 3.0 && requested.put(name, visible) == null, "Expected a fresh 3x frame");
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> written.incrementAndGet());
    }

    // Font pixels in the recorded 1.21.1 frame are up to one channel step below the requested color.
    private static boolean textPixel(int rgba, int requested, int rendered) {
        int rgb = rgba & 0xFFFFFF;
        return rgb == requested || rgb == rendered;
    }

    boolean audit() {
        if (written.get() < requested.size()) return false;
        try {
            for (var shot : requested.entrySet()) {
                var source = Path.of("screenshots", shot.getKey() + ".png");
                var image = ImageIO.read(source.toFile());
                check(image != null && image.getWidth() >= 960 && image.getHeight() >= 720, "Truncated image " + source);
                int stripe = 0, title = 0, hint = 0;
                // The opaque pink stripe occupies GUI x=7..8 y=8..28 at 3x. Text starts at GUI x=32.
                for (int x = 21; x < 27; ++x) for (int y = 24; y < 87; ++y)
                    if ((image.getRGB(x, y) & 0xFFFFFF) == 0xE681AB) ++stripe;
                for (int x = 96; x < Math.min(image.getWidth() - 504, 612); ++x) {
                    for (int y = 27; y < 60; ++y) if (textPixel(image.getRGB(x, y), 0x621D41, 0x611D40)) ++title;
                    for (int y = 60; y < 93; ++y) if (textPixel(image.getRGB(x, y), 0x773452, 0x763351)) ++hint;
                }
                var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(source)));
                System.out.println("SUP_LIST_PIXELS " + shot.getKey() + " visible=" + shot.getValue() + " stripe=" + stripe
                        + " title=" + title + " hint=" + hint + " sha256=" + hash);
                check(shot.getValue() ? stripe >= 320 && title > 10 && hint > 10 : stripe < 40,
                        "Unexpected HUD visibility in " + source);
            }
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        } catch (NoSuchAlgorithmException error) {
            throw new AssertionError(error);
        }
        return true;
    }
}
