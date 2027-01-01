package de.isuret.polos.aopi.rates;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateGridTest {

    @Test
    void selectionAndValuesFollowGridCoordinates() {
        RateGrid grid = new RateGrid();
        grid.resize(2, 2);
        grid.turn(-1, -1);
        grid.select(1, 0);
        grid.turn(0, 1);
        grid.select(0, 1);
        grid.turn(1, -1);
        grid.select(1, 1);
        grid.step(1);
        assertEquals("0.0 5.0 10.0 0.1", grid.signature());
        grid.resize(3, 2);
        assertEquals("0.0 5.0 0.0 10.0 0.1 0.0", grid.signature());
        grid.resize(2, 1);
        assertTrue(grid.selected(1, 0));
        grid.resize(1, 0);
        assertEquals("0.0 5.0", grid.signature());
        grid.reset();
        assertEquals("0.0 0.0", grid.signature());
    }

    @Test
    void switchingScalesPreservesPositionsAndClampsFineAdjustments() {
        RateGrid grid = new RateGrid();
        grid.resize(2, 1);
        grid.turn(0, 1);
        grid.select(1, 0);
        grid.turn(1, -1);
        grid.step(1);
        grid.setBase(44);
        assertEquals("22.0 44.0", grid.signature());
        grid.setBase(100);
        assertEquals("50.0 100.0", grid.signature());
        grid.step(-1);
        assertEquals("50.0 99.9", grid.signature());
    }
}
