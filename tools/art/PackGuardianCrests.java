import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Crop and downsample the original transparent inventory sheet without drawing or recoloring it. */
public final class PackGuardianCrests {
    private static final String[] ANIMALS = {
            "bell_hare", "dew_crane", "spring_fox", "cinder_lion",
            "magma_scorpion", "ember_phoenix", "astral_ray", "eclipse_drake"
    };

    public static void main(String[] args) throws Exception {
        var source = ImageIO.read(Path.of("art/guardians/crests.png").toFile());
        if (source.getWidth() != 1774 || source.getHeight() != 887 || !source.getColorModel().hasAlpha())
            throw new IllegalStateException("Unexpected inventory sheet");
        var directory = Path.of("1.21.1NeoForge/src/main/resources/assets/absmod/textures/item");
        Files.createDirectories(directory);
        for (int i = 0; i < ANIMALS.length; i++) {
            int x = Math.round(i % 4 * 443.5F);
            int y = i < 4 ? 0 : 438;
            var icon = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB_PRE);
            var graphics = icon.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 1, 1, 127, 127, x, y, x + 443, i < 4 ? 438 : 887, null);
            graphics.dispose();
            ImageIO.write(icon, "png", directory.resolve(ANIMALS[i] + "_crest.png").toFile());
        }
    }
}
