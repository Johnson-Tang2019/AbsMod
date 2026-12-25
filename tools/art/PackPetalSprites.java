import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Only pack, crop and fit image-model originals. No geometry renders or synthesized artwork. */
public final class PackPetalSprites {
    private static final Path SOURCE = Path.of("art/petalweaver");
    private static final Path TEXTURES = Path.of("1.21.1NeoForge/src/main/resources/assets/absmod/textures");

    private static BufferedImage read(String name, int width, int height) throws IOException {
        var image = ImageIO.read(SOURCE.resolve(name + ".png").toFile());
        if (image.getWidth() != width || image.getHeight() != height)
            throw new IOException("Check UVs before changing the source dimensions of " + name);
        return image;
    }

    private static void write(BufferedImage image, String name) throws IOException {
        var path = TEXTURES.resolve(name + ".png");
        Files.createDirectories(path.getParent());
        ImageIO.write(image, "png", path.toFile());
    }

    private static void fit(BufferedImage source, String name, int width, int height, double angle, double span)
            throws IOException {
        var sprite = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = sprite.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.translate(width * .5, height * .5);
        graphics.rotate(angle);
        double scale = span / source.getWidth();
        graphics.scale(scale, scale);
        graphics.drawImage(source, -source.getWidth()/2, -source.getHeight()/2, null);
        graphics.dispose();
        write(sprite, name);
    }

    private static void pack(BufferedImage original, BufferedImage trim, BufferedImage eyepiece, String name) throws IOException {
        var atlas = new BufferedImage(2172, 1978, BufferedImage.TYPE_INT_ARGB);
        var graphics = atlas.createGraphics();
        graphics.drawImage(original, 0, 0, null);
        graphics.drawImage(trim, 0, 724, null);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.drawImage(eyepiece, 1262, 732, 900, 720, null);
        graphics.dispose();
        write(atlas, "gun/uv/" + name);
        fit(original, "gun/slot/" + name, 384, 384, -.769, 434);
        fit(original, "gun/hud/" + name, 576, 192, 0, 564);
    }

    public static void main(String[] args) throws IOException {
        var heart = ImageIO.read(Path.of("art/moonveil_hart/moonveil_heart.png").toFile());
        fit(heart, "item/moonveil_heart", 128, 128, 0, 128);
        var day = read("daydream", 2172, 724);
        var night = read("moonlight", 2172, 724);
        var trim = read("opal", 1254, 1254);
        var effects = read("effects", 1254, 1254);
        var eyepiece = read("eyepiece", 1402, 1122);
        pack(day, trim, eyepiece, "daydream");
        pack(night, trim, eyepiece, "moonlight");
        fit(day.getSubimage(919, 0, 896, 221), "attachment/slot/snowfall", 256, 256, -.48, 263);
        fit(effects.getSubimage(0, 627, 627, 627), "ammo/slot/petal_charge", 256, 256, 0, 256);
        fit(effects.getSubimage(0, 0, 627, 627), "particle/petal_glint", 64, 64, 0, 64);
        fit(effects.getSubimage(627, 0, 627, 627), "particle/petal_glint_dusk", 64, 64, 0, 64);
        write(effects.getSubimage(0, 0, 627, 627), "flash/petal_dawn");
        write(effects.getSubimage(627, 0, 627, 627), "flash/petal_dusk");
    }
}
