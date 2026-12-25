import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Crop and downsample the original transparent inventory sheet without drawing or recoloring it. */
public final class PackLandmarkKeepsakes {
    private static final String[] SITES = {
            "bloom_tea_house", "brook_wheel", "dew_observatory",
            "snow_bell_lodge", "sun_dial_ruins", "tide_arch"
    };

    public static void main(String[] args) throws Exception {
        var source = ImageIO.read(Path.of("art/landmarks/keepsakes.png").toFile());
        if (source.getWidth() != 1536 || source.getHeight() != 1024 || !source.getColorModel().hasAlpha())
            throw new IllegalStateException("Unexpected inventory sheet");
        var directory = Path.of("1.21.1NeoForge/src/main/resources/assets/absmod/textures/item");
        Files.createDirectories(directory);
        for (int i = 0; i < SITES.length; i++) {
            int x = i % 3 * 512;
            int y = i / 3 * 512;
            var icon = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB_PRE);
            var graphics = icon.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 1, 1, 127, 127, x, y, x + 512, y + 512, null);
            graphics.dispose();
            ImageIO.write(icon, "png", directory.resolve(SITES[i] + "_keepsake.png").toFile());
        }
    }
}
