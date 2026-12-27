package test.local.absfield;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/** Read the original PNGs. Compare display values on the ore face, never the hand, HUD or lamp. */
final class OreLampContrast {
    private record Frame(String hash, int width, int height, int[] face) {}

    private OreLampContrast() {}

    private static Frame read(Path image) throws IOException {
        byte[] bytes = Files.readAllBytes(image);
        final String hash;
        try {
            hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
        BufferedImage frame = javax.imageio.ImageIO.read(new ByteArrayInputStream(bytes));
        if (frame == null || frame.getWidth() != 1320 || frame.getHeight() != 816)
            throw new IOException("Expected the fixed 1320 x 816 field camera for " + image);
        int width = frame.getWidth(), height = frame.getHeight();
        int left = width * 42 / 100, right = width * 58 / 100;
        int top = height * 55 / 100, bottom = height * 65 / 100;
        var face = new int[(right - left) * (bottom - top)];
        int pos = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int rgb = frame.getRGB(x, y);
                int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
                // Rec. 709 luma weights on the display-encoded values, rounded to one 8-bit code.
                face[pos++] = (2126 * r + 7152 * g + 722 * b + 5000) / 10000;
            }
        }
        return new Frame(hash, width, height, face);
    }

    private static double median(int[] samples) {
        Arrays.sort(samples);
        return (samples[(samples.length - 1) / 2] + samples[samples.length / 2]) * 0.5;
    }

    static String inspect(Path images, List<String> subjects) throws IOException {
        var result = new StringBuilder("key\twidth\theight\tunlit_sha256\tlit_sha256"
                + "\tunlit_median\tlit_median\tdelta_median\tbrighter\tpixels\n");
        for (String key : subjects) {
            Frame before = read(images.resolve("unlit-" + key + ".png"));
            Frame after = read(images.resolve(key + ".png"));
            var delta = new int[before.face.length];
            int brighter = 0;
            for (int i = 0; i < delta.length; i++) {
                delta[i] = after.face[i] - before.face[i];
                if (delta[i] >= 2) brighter++;
            }
            result.append(key).append('\t').append(before.width).append('\t').append(before.height)
                    .append('\t').append(before.hash).append('\t').append(after.hash)
                    .append('\t').append(median(before.face)).append('\t').append(median(after.face))
                    .append('\t').append(median(delta)).append('\t').append(brighter)
                    .append('\t').append(delta.length).append('\n');
        }
        return result.toString();
    }
}
