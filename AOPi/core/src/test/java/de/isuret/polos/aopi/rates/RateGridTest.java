package de.isuret.polos.aopi.rates;

import com.badlogic.gdx.files.FileHandle;
import de.isuret.polos.aopi.settings.SettingsRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateGridTest {

    @Test
    void settingsRestoreDimensionsPositionsScaleAndSelection(@TempDir Path directory) throws IOException {
        FileHandle folder = new FileHandle(directory.toFile());
        SettingsRepository repository = new SettingsRepository(folder);
        var settings = repository.load();
        RateGrid grid = settings.getRateGrid();
        grid.resize(3, 2);
        grid.setBase(44);
        grid.step(123);
        grid.select(2, 1);
        grid.step(439);
        repository.save(settings);

        RateGrid restored = new SettingsRepository(folder).load().getRateGrid();
        assertEquals(3, restored.columns());
        assertEquals(2, restored.rows());
        assertEquals(44, restored.base());
        assertTrue(restored.selected(2, 1));
        assertEquals("12.3 0.0 0.0 0.0 0.0 43.9", restored.signature());

        grid.reset();
        repository.save(settings);
        assertEquals("0.0 0.0 0.0 0.0 0.0 0.0", new SettingsRepository(folder).load().getRateGrid().signature());
    }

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
