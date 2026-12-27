package de.isuret.polos.aopi.broadcast;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SuperFastRepeaterDialogTest {

    @Test
    void fitsEachLineUsingScaledCharacterWidths() {
        var font = new BitmapFont.BitmapFontData();
        var narrow = new BitmapFont.Glyph();
        narrow.xadvance = 5;
        font.setGlyph('i', narrow);
        var wide = new BitmapFont.Glyph();
        wide.xadvance = 15;
        font.setGlyph('M', wide);

        assertEquals(4, SuperFastRepeaterDialog.lineEnd(font, "iiiiMM", 0, 20));
        assertEquals(5, SuperFastRepeaterDialog.lineEnd(font, "iiiiMM", 4, 20));
        font.scaleX = 2;
        assertEquals(2, SuperFastRepeaterDialog.lineEnd(font, "iiiiMM", 0, 20));
        assertEquals(1, SuperFastRepeaterDialog.lineEnd(font, "MM", 0, 1));
    }
}
