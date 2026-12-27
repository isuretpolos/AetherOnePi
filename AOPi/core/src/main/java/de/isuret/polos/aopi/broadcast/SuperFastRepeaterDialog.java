package de.isuret.polos.aopi.broadcast;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.utils.Align;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Full-stage animated display backed by two bounded character-generation workers. */
final class SuperFastRepeaterDialog extends Dialog {

    private final ExecutorService workers;
    private final Runnable stopped;
    private boolean stoppedNotified;

    SuperFastRepeaterDialog(Skin skin, String rate, Runnable stopped) {
        super("SUPER FAST REPEATER", skin);
        this.stopped = stopped;

        AtomicBoolean running = new AtomicBoolean(true);
        AtomicReference<String> firstFrame = new AtomicReference<>(rate);
        AtomicReference<String> secondFrame = new AtomicReference<>(rate);
        workers = Executors.newFixedThreadPool(2, task -> {
            Thread thread = new Thread(task, "aopi-super-fast-repeater");
            thread.setDaemon(true);
            return thread;
        });
        workers.execute(() -> generateFrames(rate.toCharArray(), 0, running, firstFrame));
        workers.execute(() -> generateFrames(rate.toCharArray(), 1, running, secondFrame));

        getContentTable().add(new RepeaterVisual(skin, firstFrame, secondFrame)).grow();
    }

    private void generateFrames(char[] rate, int workerIndex, AtomicBoolean running,
                                AtomicReference<String> currentFrame) {
        final int frameLength = 32_768;
        int offset = workerIndex;
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            StringBuilder frame = new StringBuilder(frameLength);
            for (int index = 0; index < frameLength; index++) {
                char rateCharacter = rate[(offset + index) % rate.length];
                frame.append(rateCharacter);
            }
            currentFrame.set(frame.toString());
            offset = (offset + 1) % rate.length;
            try {
                Thread.sleep(16);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    protected void result(Object object) {
        workers.shutdownNow();
        if (!stoppedNotified) {
            stoppedNotified = true;
            stopped.run();
        }
    }

    static int lineEnd(BitmapFont.BitmapFontData font, String frame, int start, float width) {
        float used = 0;
        BitmapFont.Glyph previous = null;
        for (int index = start; index < frame.length(); index++) {
            char character = frame.charAt(index);
            BitmapFont.Glyph glyph = font.getGlyph(character);
            if (glyph == null) {
                glyph = font.missingGlyph;
            }
            if (glyph == null) {
                continue;
            }
            int kerning = previous == null ? 0 : previous.getKerning(character);
            used += (glyph.xadvance + kerning) * font.scaleX;
            if (used > width) {
                return Math.max(start + 1, index);
            }
            previous = glyph;
        }
        return frame.length();
    }

    private static final class RepeaterVisual extends Widget {

        private static final Color FIRST_COLOR = new Color(0.45f, 0.95f, 1f, 1f);
        private static final Color SECOND_COLOR = new Color(1f, 0.55f, 0.9f, 1f);

        private final Skin skin;
        private final AtomicReference<String> firstFrame;
        private final AtomicReference<String> secondFrame;

        private RepeaterVisual(Skin skin, AtomicReference<String> firstFrame,
                               AtomicReference<String> secondFrame) {
            this.skin = skin;
            this.firstFrame = firstFrame;
            this.secondFrame = secondFrame;
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            Color originalColor = new Color(batch.getColor());
            batch.setColor(0.015f, 0.01f, 0.035f, parentAlpha);
            skin.getDrawable("white").draw(batch, getX(), getY(), getWidth(), getHeight());

            var font = skin.getFont("default-font");
            Color originalFontColor = new Color(font.getColor());
            float lineWidth = getWidth() * 0.95f;
            float lineHeight = Math.max(1, font.getLineHeight());
            int rows = Math.max(1, (int) Math.ceil(getHeight() / lineHeight));
            String first = firstFrame.get();
            String second = secondFrame.get();

            int offset = 0;
            for (int row = 0; row < rows; row++) {
                String frame = row % 2 == 0 ? first : second;
                Color color = row % 2 == 0 ? FIRST_COLOR : SECOND_COLOR;
                int start = offset % frame.length();
                int end = lineEnd(font.getData(), frame, start, lineWidth);
                offset += end - start;
                font.setColor(color.r, color.g, color.b, parentAlpha);
                font.draw(batch, frame, getX(), getY() + getHeight() - row * lineHeight,
                        start, end, getWidth(), Align.center, false);
            }

            font.setColor(originalFontColor);
            batch.setColor(originalColor);
        }
    }
}
