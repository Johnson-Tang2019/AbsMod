import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Pack only the original atlas cells. Point-sample at texel centers without repainting the source. */
public final class PackVeinAtlas {
    private static final Path SOURCES = Path.of("art/vein_atlas");
    private static final Path TEXTURES = Path.of("1.21.1NeoForge/src/main/resources/assets/absmod/textures");

    public static void main(String[] args) throws Exception {
        pack("ore-faces", "block", 2, 64, "dawn_opal_ore", "deepslate_dawn_opal_ore",
                "ember_silver_ore", "star_tide_ore");
        pack("field-kit", "item", 3, 128, "dawn_opal", "raw_ember_silver", "ember_silver_ingot",
                "star_tide_crystal", "vein_lens", "rose_wayfinder", "ember_honing_file",
                "star_tide_shuttle", "aurora_geode");
    }

    private static void pack(String sheet, String directory, int columns, int size, String... ids) throws Exception {
        var source = ImageIO.read(SOURCES.resolve(sheet + ".png").toFile());
        boolean icons = directory.equals("item");
        if (source.getHeight() != source.getWidth() || source.getWidth() % columns != 0 ||
                ids.length != columns * columns || icons && !source.getColorModel().hasAlpha())
            throw new IllegalArgumentException("Unexpected atlas layout for " + sheet);
        int tile = source.getWidth() / columns;
        Files.createDirectories(TEXTURES.resolve(directory));
        for (int i = 0; i < ids.length; i++) {
            int ox = i % columns * tile;
            int oy = i / columns * tile;
            var frame = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
                int argb = source.getRGB(ox + (2 * x + 1) * tile / (2 * size),
                        oy + (2 * y + 1) * tile / (2 * size));
                int alpha = argb >>> 24;
                boolean border = x == 0 || y == 0 || x == size - 1 || y == size - 1;
                if (!icons && alpha != 255 || icons && border && alpha >= 128)
                    throw new IllegalStateException("Check the edges of " + ids[i]);
                frame.setRGB(x, y, argb);
            }
            var file = TEXTURES.resolve(directory).resolve(ids[i] + ".png");
            if (!ImageIO.write(frame, "png", file.toFile())) throw new IllegalStateException("No PNG writer");
            System.out.printf("%s (%d,%d) %d -> %d%n", ids[i], ox, oy, tile, size);
        }
    }
}
