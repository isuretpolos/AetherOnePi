package de.isuret.polos.aopi.rates;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.nio.ByteOrder;

/** Cache the engraved dial faces once. Only the pointer and numeric readout move. */
final class DialArtwork implements Disposable {

    private static final Color SILVER = new Color(0xe0e8e7);
    private static final Color GOLD = new Color(0xe6b967);
    private static final Color TEAL = new Color(0x91d5d3);
    private static final Color EDGE = new Color(0x536267);
    private final Texture large = face(1024, false);
    private final Texture small = face(384, false);
    private final Texture selected = face(384, true);
    private final Texture numbers;
    private final TextureRegion[] glyphs = new TextureRegion[11];
    private final TextureRegion pointer;

    DialArtwork(Texture white) {
        pointer = new TextureRegion(white);
        BufferedImage strip = new BufferedImage(11 * 80, 128, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = graphics(strip);
        g.setColor(GOLD);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 116));
        for (int i = 0; i < glyphs.length; i++) {
            centered(g, i == 10 ? "." : Integer.toString(i), 40 + i * 80, 105);
        }
        g.dispose();
        numbers = texture(strip);
        for (int i = 0; i < glyphs.length; i++) {
            glyphs[i] = new TextureRegion(numbers, i * 80, 0, 80, 128);
        }
    }

    private static Graphics2D graphics(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    private static Texture texture(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        Pixmap pixels = new Pixmap(width, height, Pixmap.Format.RGBA8888);
        var buffer = pixels.getPixels().order(ByteOrder.BIG_ENDIAN).asIntBuffer();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                buffer.put(Integer.rotateLeft(image.getRGB(x, y), 8));
            }
        }
        Texture texture = new Texture(pixels, true);
        pixels.dispose();
        texture.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
        return texture;
    }

    private static Texture face(int size, boolean selected) {
        boolean compact = size < 1024;
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = graphics(image);
        g.scale(size / 1024.0, size / 1024.0);
        g.translate(512, 512);
        g.setColor(new Color(0x161e21));
        g.fillOval(-500, -500, 1000, 1000);
        g.setColor(selected ? GOLD : EDGE);
        g.setStroke(new BasicStroke(selected ? 15 : compact ? 6 : 2));
        g.drawOval(-500, -500, 1000, 1000);
        g.setColor(new Color(0x344246));
        g.drawOval(-486, -486, 972, 972);
        scale(g, 100, 10, 469, SILVER, compact);
        scale(g, 44, 4, 381, GOLD, compact);
        scale(g, 10, 1, 292, TEAL, compact);

        g.setColor(new Color(0x090f10));
        g.fillOval(-201, -193, 402, 402);
        g.setPaint(new RadialGradientPaint(-34, -52, 250, new float[]{0, 1},
                new Color[]{new Color(0x354246), new Color(0x1b2528)}));
        g.fillOval(-188, -188, 376, 376);
        g.setColor(EDGE);
        g.setStroke(new BasicStroke(5));
        g.drawOval(-188, -188, 376, 376);
        g.setColor(new Color(0x11191c));
        g.fillOval(-14, -14, 28, 28);
        if (!compact) {
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
            g.setColor(SILVER);
            centered(g, "RATE", 0, 241);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 18));
            legend(g, 279, TEAL, "BASE 10");
            legend(g, 311, GOLD, "BASE 44");
            legend(g, 343, SILVER, "BASE 100");
        }
        g.dispose();
        return texture(image);
    }

    private static void legend(Graphics2D g, int y, Color color, String text) {
        g.setColor(color);
        g.fillRoundRect(-54, y - 8, 21, 3, 3, 3);
        g.drawString(text, -24, y);
    }

    private static void scale(Graphics2D g, int base, int interval, int radius, Color color, boolean compact) {
        g.setColor(color.darker());
        g.setStroke(new BasicStroke(compact ? 4 : 1));
        g.drawArc(-radius, -radius, radius * 2, radius * 2, -45, 270);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, compact ? 32 : 19));
        g.setColor(color);
        for (int i = 0; i <= base; i++) {
            boolean major = i % interval == 0;
            double angle = Math.toRadians(225 - 270.0 * i / base);
            double x = Math.cos(angle);
            double y = -Math.sin(angle);
            int inner = radius - (major ? 30 : 14);
            g.setStroke(new BasicStroke((major ? 2.5f : 1f) * (compact ? 2 : 1)));
            g.draw(new Line2D.Double(x * (radius - 6), y * (radius - 6), x * inner, y * inner));
            if (major) {
                centered(g, Integer.toString(i), (int) (x * (radius - 55)),
                        (int) (y * (radius - 55)) + (compact ? 11 : 7));
            }
        }
    }

    private static void centered(Graphics2D g, String text, int x, int y) {
        g.drawString(text, x - g.getFontMetrics().stringWidth(text) / 2, y);
    }

    void draw(Batch batch, float x, float y, float size, double position, String value, boolean master, boolean active) {
        batch.draw(master ? large : active ? selected : small, x, y, size, size);
        float length = size * 0.06f;
        float thickness = Math.max(2, size * (master ? 0.008f : 0.014f));
        float offset = size * 0.11f;
        batch.draw(pointer, x + size / 2 + offset, y + size / 2 - thickness / 2,
                -offset, thickness / 2, length, thickness, 1, 1, (float) (225 - 270 * position));

        float height = size * (master ? 0.12f : 0.21f);
        float width = height * 80 / 128;
        float cursor = x + (size - (value.length() - 0.5f) * width) / 2;
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            boolean dot = character == '.';
            batch.draw(glyphs[dot ? 10 : character - '0'], cursor - (dot ? width / 4 : 0),
                    y + size * (master ? 0.035f : 0.08f), width, height);
            cursor += dot ? width / 2 : width;
        }
    }

    @Override
    public void dispose() {
        large.dispose();
        small.dispose();
        selected.dispose();
        numbers.dispose();
    }
}
