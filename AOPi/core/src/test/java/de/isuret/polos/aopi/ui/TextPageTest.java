package de.isuret.polos.aopi.ui;

import de.isuret.polos.aopi.ui.TextPage.WordValue;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextPageTest {

    @Test
    void ranksTheTenHighestOccurrencesWithoutChangingTextOrder() {
        List<WordValue> words = IntStream.rangeClosed(1, 12)
                .mapToObj(index -> new WordValue(index, index + 1, "a", index))
                .toList();

        assertEquals(List.of(12L, 11L, 10L, 9L, 8L, 7L, 6L, 5L, 4L, 3L),
                TextPage.topHits(words).stream().map(WordValue::gv).toList());
        assertEquals(1, words.getFirst().gv());
    }

    @Test
    void preservesTextOrderForTiesAndHandlesShortInputs() {
        List<WordValue> words = List.of(new WordValue(0, 1, "b", 900), new WordValue(2, 3, "a", 900));
        assertEquals(words, TextPage.topHits(words));
        assertEquals(List.of(), TextPage.topHits(List.of()));
    }
}
