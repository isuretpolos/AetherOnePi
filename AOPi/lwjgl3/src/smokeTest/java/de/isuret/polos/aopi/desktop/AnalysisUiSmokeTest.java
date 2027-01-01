package de.isuret.polos.aopi.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import de.isuret.polos.aopi.AopiApplication;
import de.isuret.polos.aopi.analysis.AnalysisResult;
import de.isuret.polos.aopi.analysis.AnalysisStore;
import de.isuret.polos.aopi.hotbits.HotbitsBackend;
import de.isuret.polos.aopi.hotbits.HotbitsPackageStore;
import de.isuret.polos.aopi.session.CaseRepository;
import de.isuret.polos.aopi.settings.SettingsRepository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/** Full analysis workflow with isolated fixture hotbits; no physical hardware or user data. */
public final class AnalysisUiSmokeTest {

    private AnalysisUiSmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory(Path.of("lwjgl3/build"), "analysis-ui-");
        System.setProperty("aopi.dataDirectory", directory.toAbsolutePath().toString());
        Files.createDirectories(directory.resolve("rates"));
        Random fixture = new Random(456);
        HotbitsPackageStore packages = new HotbitsPackageStore(directory.resolve("hotbits"));
        for (int index = 0; index < 2; index++) {
            packages.write(fixture.ints(10000, 0, Integer.MAX_VALUE).toArray(), HotbitsBackend.Kind.ESP32);
        }
        SettingsRepository repository = new SettingsRepository(new FileHandle(directory.toFile()));
        var settings = repository.load();
        DesktopWindowController controller = new DesktopWindowController(settings);
        Lwjgl3ApplicationConfiguration configuration = new Lwjgl3ApplicationConfiguration();
        configuration.setTitle("AOPi analysis UI test");
        configuration.setForegroundFPS(30);
        controller.configure(configuration);
        configuration.setWindowedMode(1900, 1000);
        CaseRepository cases = new CaseRepository(directory);
        AnalysisStore store = new AnalysisStore(directory);
        Path sourceFolder = Files.createDirectories(directory.resolve("import-source"));
        Path importOne = sourceFolder.resolve("Import-one.txt");
        Path importTwo = sourceFolder.resolve("Import-two.tsv");
        Path importEmpty = sourceFolder.resolve("Empty.txt");
        Files.writeString(importOne, "Imported first rate");
        Files.writeString(importTwo, "Imported second rate\t\tMineral\tFamily");
        Files.writeString(importEmpty, "# No usable entries");
        de.isuret.polos.aopi.analysis.RateFilePicker picker = (selected, error) ->
                selected.accept(java.util.List.of(importOne, importEmpty, importTwo));
        HotbitsBackend backend = new HotbitsBackend() {
            @Override
            public java.util.List<Device> discover(Kind kind) {
                return java.util.List.of();
            }

            @Override
            public Source create(Device device) {
                throw new UnsupportedOperationException("This test uses cached packages only.");
            }
        };
        new Lwjgl3Application(new AopiApplication(settings, repository, controller, false, backend, picker) {
            private int frames;
            private int phase;
            private String caseId;
            private AnalysisResult snapshot;
            private int resumeFrame;

            @Override
            public void render() {
                super.render();
                if (++frames > 600) {
                    throw new AssertionError("Analysis test timed out at phase " + phase);
                }
                Stage stage = (Stage) ((InputMultiplexer) Gdx.input.getInputProcessor()).getProcessors().get(1);
                try {
                    if (phase == 0 && frames > 8) {
                        click(stage, "session-tab");
                        phase++;
                    } else if (phase == 1 && enabled(stage, "session-save")) {
                        field(stage, "session-name").setText("Analysis test case");
                        click(stage, "session-save");
                        phase++;
                    } else if (phase == 2 && enabled(stage, "session-save")) {
                        caseId = cases.list().cases().getFirst().id();
                        click(stage, "analysis-tab");
                        phase++;
                    } else if (phase == 3 && enabled(stage, "analysis-run")) {
                        require(enabled(stage, "analysis-import-github"), "Missing first-run GitHub import.");
                        require(!stage.getRoot().findActor("analysis-hotbits-video").getParent().isVisible(),
                                "Hotbits guidance appeared with cached packages.");
                        click(stage, "analysis-import");
                        phase = 32;
                    } else if (phase == 32 && enabled(stage, "analysis-run")) {
                        require(stage.getRoot().findActor("analysis-import-github") == null,
                                "GitHub import remained visible after local import.");
                        Files.writeString(directory.resolve("rates/fixture.tsv"),
                                "NAME\tURL\tCLASSIFICATION\tSUBFAMILY\nAlpha\t\tPlants\tFamily\n"
                                        + String.join("\n", java.util.stream.IntStream.range(1, 100)
                                        .mapToObj(index -> "Rate " + index).toList()));
                        require(text(stage, "analysis-status").contains("Imported 2")
                                        && text(stage, "analysis-status").contains("Skipped 1"),
                                "Multi-file import did not report successful and rejected lists.");
                        require(Files.exists(directory.resolve("rates/Import-one.txt"))
                                        && Files.exists(directory.resolve("rates/Import-two.tsv")),
                                "Imported lists are not in the local rates folder.");
                        require(settings.getLastRateList().equals("Import-two.tsv"), "Imported list was not selected.");
                        String guidance = text(stage, "analysis-guidance");
                        require(guidance.contains("Import-one.txt") && guidance.contains("Import-two.tsv")
                                        && guidance.contains("SELECT DATA"),
                                "Import guidance must list the imported files and the next step.");
                        click(stage, "analysis-select");
                        phase = 30;
                    } else if (phase == 30 && stage.getRoot().findActor("analysis-list-search") != null) {
                        require(stage.getRoot().findActor("analysis-list-Import-one.txt") != null
                                        && stage.getRoot().findActor("analysis-list-Import-two.tsv") != null,
                                "Imported lists were not available for selection.");
                        field(stage, "analysis-list-search").setText("FIXTURE");
                        click(stage, "analysis-list-fixture.tsv");
                        phase = 31;
                    } else if (phase == 31 && enabled(stage, "analysis-run")
                            && stage.getRoot().findActor("analysis-list-dialog") == null) {
                        require(stage.getRoot().findActor("analysis-selection-prompt").isVisible()
                                        && text(stage, "analysis-selection-prompt").equals("Rate list fixture.tsv is selected. "
                                        + "Click on ANALYZE or press the CTRL key on your keyboard."),
                                "Missing analysis instructions after selection.");
                        stage.setKeyboardFocus(field(stage, "analysis-filter"));
                        Gdx.input.getInputProcessor().keyDown(com.badlogic.gdx.Input.Keys.CONTROL_LEFT);
                        Gdx.input.getInputProcessor().keyUp(com.badlogic.gdx.Input.Keys.CONTROL_LEFT);
                        phase = 4;
                    } else if (phase == 4 && enabled(stage, "analysis-gv-next")) {
                        require(!stage.getRoot().findActor("analysis-selection-prompt").isVisible(),
                                "Selection prompt remained visible after analysis.");
                        String guidance = text(stage, "analysis-guidance");
                        require(guidance.contains("ENTER or RETURN") && guidance.contains("GV TOP 20"),
                                "Analysis must explain both GV check options.");
                        snapshot = store.load();
                        require(snapshot.rows().size() == 20, "Result must contain only the top 20 rates.");
                        click(stage, "analysis-queue-0");
                        click(stage, "analysis-queue-0");
                        require(text(stage, "analysis-status").contains(snapshot.rows().getFirst().name()),
                                "Queue feedback did not identify the selected rate.");
                        require(((TextButton) stage.getRoot().findActor("analysis-tab")).isChecked(),
                                "Queuing a rate switched away from Analysis.");
                        phase = 40;
                    } else if (phase == 40) {
                        click(stage, "broadcast-tab");
                        require(text(stage, "broadcast-current").contains("Idle | Queued: 2"),
                                "Repeated QUEUE clicks did not append duplicates, or started broadcasting.");
                        require(field(stage, "broadcast-signature").getText().isEmpty(),
                                "Queueing a rate overwrote the Broadcast input.");
                        click(stage, "broadcast-clear");
                        click(stage, "analysis-tab");
                        clickHeading(stage, "analysis-sort-ev");
                        require(stage.getRoot().findActor("analysis-result-19").getY()
                                        > stage.getRoot().findActor("analysis-result-0").getY(),
                                "EV header did not sort ascending.");
                        clickHeading(stage, "analysis-sort-ev");
                        require(stage.getRoot().findActor("analysis-result-0").getY()
                                        > stage.getRoot().findActor("analysis-result-19").getY(),
                                "EV header did not toggle descending.");
                        clickHeading(stage, "analysis-sort-rank");
                        field(stage, "analysis-filter").setText("pLaNtS");
                        long plantRows = snapshot.rows().stream().filter(row -> row.classification().equals("Plants")).count();
                        require(visibleRates(stage) == plantRows, "Metadata filter failed.");
                        field(stage, "analysis-filter").setText("no matching rate");
                        require(visibleRates(stage) == 0, "Empty filter failed.");
                        field(stage, "analysis-filter").setText("");
                        Gdx.input.getInputProcessor().keyDown(com.badlogic.gdx.Input.Keys.ENTER);
                        Gdx.input.getInputProcessor().keyUp(com.badlogic.gdx.Input.Keys.ENTER);
                        require(stage.getRoot().findActor("analysis-guidance") == null,
                                "GV guidance must disappear as soon as the check starts.");
                        phase = 5;
                    } else if (phase == 5 && enabled(stage, "analysis-gv-all")) {
                        require(store.load().generalVitality() != null, "Target GV not persisted.");
                        requireNextRate(stage, "analysis-result-0");
                        require(stage.getRoot().findActor("analysis-recheck-gv") == null,
                                "Re-check appeared before the last rate.");
                        require(stage.getRoot().findActor("analysis-broadcast-hint") == null,
                                "Broadcast guidance appeared before all rates were checked.");
                        click(stage, "analysis-gv-next");
                        phase = 50;
                    } else if (phase == 50 && enabled(stage, "analysis-gv-all")) {
                        require(store.load().rows().getFirst().generalVitality() != null, "First rate GV not checked.");
                        requireNextRate(stage, "analysis-result-1");
                        requireGreenOutline(stage);
                        requireHoverOutline(stage);
                        field(stage, "analysis-filter").setText("no matching rate");
                        requireNextRate(stage, null);
                        field(stage, "analysis-filter").setText("");
                        requireNextRate(stage, "analysis-result-1");
                        click(stage, "analysis-gv-all");
                        phase = 6;
                    } else if (phase == 6 && enabled(stage, "analysis-save-case")) {
                        Label hint = stage.getRoot().findActor("analysis-broadcast-hint");
                        var summary = stage.getRoot().findActor("analysis-summary");
                        require(hint != null && hint.getText().toString().contains("USE ANALYSIS")
                                        && hint.getWidth() > 0 && hint.getRight() <= summary.getX(),
                                "Broadcast guidance must appear to the left of the summary after GV checks.");
                        snapshot = store.load();
                        require(snapshot.rows().subList(0, 20).stream().allMatch(row -> row.generalVitality() != null), "GV ALL failed.");
                        requireNextRate(stage, null);
                        require(!enabled(stage, "analysis-gv-next") && !enabled(stage, "analysis-gv-all")
                                        && enabled(stage, "analysis-recheck-gv"),
                                "Completed GV checks must require an explicit re-check.");
                        Gdx.input.getInputProcessor().keyDown(com.badlogic.gdx.Input.Keys.ENTER);
                        Gdx.input.getInputProcessor().keyUp(com.badlogic.gdx.Input.Keys.ENTER);
                        phase = 60;
                    } else if (phase == 60 && enabled(stage, "analysis-save-case")) {
                        require(snapshot.equals(store.load()), "Extra Return reset completed GV checks.");
                        click(stage, "analysis-recheck-gv");
                        require(stage.getRoot().findActor("analysis-recheck-gv") == null
                                        && enabled(stage, "analysis-gv-next") && enabled(stage, "analysis-gv-all")
                                        && snapshot.equals(store.load()), "Unlocking must leave GV values unchanged.");
                        Gdx.input.getInputProcessor().keyDown(com.badlogic.gdx.Input.Keys.ENTER);
                        Gdx.input.getInputProcessor().keyUp(com.badlogic.gdx.Input.Keys.ENTER);
                        phase = 61;
                    } else if (phase == 61 && enabled(stage, "analysis-save-case")) {
                        var targetOnly = store.load();
                        require(targetOnly.generalVitality() != null
                                        && targetOnly.rows().stream().allMatch(row -> row.generalVitality() == null),
                                "Return after unlocking must check only the target.");
                        click(stage, "analysis-gv-all");
                        phase = 62;
                    } else if (phase == 62 && enabled(stage, "analysis-save-case")) {
                        var checked = store.load();
                        require(enabled(stage, "analysis-recheck-gv") && !enabled(stage, "analysis-gv-next")
                                        && !snapshot.id().equals(checked.id()) && checked.generalVitality() != null
                                        && checked.rows().stream().allMatch(row -> row.generalVitality() != null),
                                "Completing another GV pass must lock the checks again.");
                        snapshot = checked;
                        click(stage, "analysis-save-case");
                        phase = 7;
                    } else if (phase == 7 && enabled(stage, "session-save")) {
                        var entries = cases.load(caseId).sessionList();
                        require(entries.size() == 1 && snapshot.equals(entries.getFirst().analysis()), "Snapshot was not saved.");
                        click(stage, "session-view-analysis-" + snapshot.id());
                        phase++;
                    } else if (phase == 8) {
                        require(visibleRates(stage) == 20, "History did not reopen analysis.");
                        com.badlogic.gdx.scenes.scene2d.ui.Table summary = stage.getRoot().findActor("analysis-summary");
                        require(summary.hasChildren(), "History did not restore the classification summary.");
                        require(text(stage, "analysis-target-gv").contains(snapshot.generalVitality().toString()), "Target GV missing from heading.");
                        Label target = stage.getRoot().findActor("analysis-target-gv");
                        Label selected = stage.getRoot().findActor("analysis-selected");
                        require(target.getX() < selected.getX() && Math.abs(target.getTop() - selected.getTop()) < 1,
                                "Target GV and selected list must share the heading, in that order.");
                        requireCompactRows(stage);
                        requireHeaderPlacement(stage);
                        click(stage, "analysis-broadcast");
                        require(field(stage, "broadcast-signature").getText().lines().count() == 20,
                                "Analysis rates did not transfer to Broadcast.");
                        require(((TextButton) stage.getRoot().findActor("broadcast-tab")).isChecked(),
                                "Analysis BROADCAST did not open the Broadcast tab.");
                        click(stage, "analysis-tab");
                        settings.setFontSize(32);
                        // Native resizing may invoke render before setWindowedMode returns.
                        phase = 9;
                        Gdx.graphics.setWindowedMode(800, 600);
                    } else if (phase == 9) {
                        NavigationLayoutSmokeTest.requireVisibleFooter(stage);
                        require(field(stage, "analysis-filter").getStyle().font.getCapHeight() > 16, "Font did not update.");
                        requireCompactRows(stage);
                        requireHeaderPlacement(stage);
                        com.badlogic.gdx.scenes.scene2d.ui.ScrollPane columns = stage.getRoot().findActor("analysis-result-columns");
                        require(columns.getMaxX() > 0, "Wide result columns cannot scroll in a small window.");
                        click(stage, "analysis-save-case");
                        phase++;
                    } else if (phase == 10 && enabled(stage, "session-save")) {
                        require(cases.load(caseId).sessionList().size() == 1, "Duplicate snapshot saved.");
                        click(stage, "analysis-tab");
                        click(stage, "analysis-run");
                        click(stage, "analysis-stop");
                        phase++;
                    } else if (phase == 11 && enabled(stage, "analysis-run")) {
                        require(text(stage, "analysis-status").startsWith("Cancelled"), "Cancellation was not reported.");
                        require(snapshot.equals(store.load()), "Cancellation replaced the completed result.");
                        // Consume the remaining test cache, then verify exhaustion keeps the completed snapshot.
                        try (var files = Files.list(directory.resolve("hotbits"))) {
                            for (Path file : files.filter(Files::isRegularFile).toList()) {
                                Files.delete(file);
                            }
                        }
                        // An intentionally oversized list exhausts even the reader's efficient in-memory bit buffer.
                        Files.writeString(directory.resolve("rates/fixture.tsv"), String.join("\n",
                                java.util.stream.IntStream.range(0, 40000).mapToObj(index -> "Rate " + index).toList()));
                        click(stage, "analysis-run");
                        phase++;
                    } else if (phase == 12 && enabled(stage, "analysis-run")) {
                        require(stage.getRoot().findActor("analysis-hotbits-video").getParent().isVisible()
                                        && enabled(stage, "analysis-hotbits-video"),
                                "Missing hotbits guidance after exhaustion.");
                        require(text(stage, "analysis-status").contains("complete"), "Analysis did not finish with SecureRandom fallback.");
                        require(((de.isuret.polos.aopi.ui.StatusLight) stage.getRoot().findActor("secure-random-indicator")).getState()
                                == de.isuret.polos.aopi.ui.StatusLight.State.WARNING, "Fallback warning LED is not orange.");
                        packages.write(new java.util.Random(789).ints(10000, 0, Integer.MAX_VALUE).toArray(), HotbitsBackend.Kind.ESP32);
                        resumeFrame = frames;
                        phase = 13;
                    } else if (phase == 13 && frames > resumeFrame + 5) {
                        click(stage, "analysis-gv-next");
                        phase = 14;
                    } else if (phase == 14 && enabled(stage, "analysis-gv-next")) {
                        require(!stage.getRoot().findActor("analysis-hotbits-video").getParent().isVisible(),
                                "Hotbits guidance remained visible with buffered hotbits.");
                        require(((de.isuret.polos.aopi.ui.StatusLight) stage.getRoot().findActor("secure-random-indicator")).getState()
                                == de.isuret.polos.aopi.ui.StatusLight.State.OFF, "Fallback warning did not clear when hotbits resumed.");
                        System.out.println("Analysis UI passed: scoring, filtering, GV, case save/reopen, cancellation, SecureRandom fallback, orange warning, recovery, font and footer.");
                        Gdx.app.exit();
                    }
                } catch (Exception exception) {
                    throw new RuntimeException(exception);
                }
            }
        }, configuration);
        var restoredSettings = new SettingsRepository(new FileHandle(directory.toFile())).load();
        require(restoredSettings.getLastRateList().equals("fixture.tsv"), "Last selected rate list was not saved on close.");
    }

    private static boolean enabled(Stage stage, String id) {
        TextButton button = stage.getRoot().findActor(id);
        return button != null && !button.isDisabled();
    }

    private static void clickHeading(Stage stage, String id) {
        stage.draw();
        com.badlogic.gdx.scenes.scene2d.Actor header = stage.getRoot().findActor(id);
        var point = header.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(header.getWidth() / 2, header.getHeight() / 2));
        stage.stageToScreenCoordinates(point);
        stage.touchDown(Math.round(point.x), Math.round(point.y), 0, com.badlogic.gdx.Input.Buttons.LEFT);
        stage.touchUp(Math.round(point.x), Math.round(point.y), 0, com.badlogic.gdx.Input.Buttons.LEFT);
        stage.draw();
    }

    private static void requireCompactRows(Stage stage) {
        Label first = stage.getRoot().findActor("analysis-result-0");
        Label second = stage.getRoot().findActor("analysis-result-1");
        require(first != null && second != null, "Missing compact result rows.");
        require(first.getHeight() <= first.getPrefHeight() + 1, "Result row has excessive vertical padding.");
        require(Math.abs(first.getY() - second.getY()) <= first.getPrefHeight() + 1,
                "Results have card-sized gaps between rows.");
    }

    private static void requireNextRate(Stage stage, String expected) {
        de.isuret.polos.aopi.analysis.AnalysisResultsTable results = stage.getRoot().findActor("analysis-results");
        var actor = results.getNextRate();
        require(expected == null ? actor == null : actor != null && expected.equals(actor.getName()),
                "Next-GV outline targets the wrong rate.");
    }

    private static void requireGreenOutline(Stage stage) {
        de.isuret.polos.aopi.analysis.AnalysisResultsTable results = stage.getRoot().findActor("analysis-results");
        var row = results.getNextRate();
        var position = results.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(1,
                row.getY() + row.getHeight() / 2));
        float scaleX = Gdx.graphics.getBackBufferWidth() / stage.getWidth();
        float scaleY = Gdx.graphics.getBackBufferHeight() / stage.getHeight();
        var pixel = com.badlogic.gdx.graphics.Pixmap.createFromFrameBuffer(
                (int) (position.x * scaleX), (int) (position.y * scaleY), 1, 1);
        try {
            require(pixel.getPixel(0, 0) == 0xA3DF39FF, "Green outline did not render around the next rate.");
        } finally {
            pixel.dispose();
        }
    }

    private static void requireHoverOutline(Stage stage) {
        de.isuret.polos.aopi.analysis.AnalysisResultsTable results = stage.getRoot().findActor("analysis-results");
        // Hovering the QUEUE cell should outline its entire rate, including when it is next for GV.
        com.badlogic.gdx.scenes.scene2d.Actor queue = stage.getRoot().findActor("analysis-queue-1");
        var pointer = queue.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(queue.getWidth() / 2, queue.getHeight() / 2));
        stage.stageToScreenCoordinates(pointer);
        stage.mouseMoved(Math.round(pointer.x), Math.round(pointer.y));
        stage.act(0);
        stage.draw();
        require(results.getHoveredRate() == results.getNextRate(), "Hover did not identify the rate under its QUEUE cell.");
        var row = results.getHoveredRate();
        var position = results.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(3, row.getY() + row.getHeight() / 2));
        var pixel = com.badlogic.gdx.graphics.Pixmap.createFromFrameBuffer(
                (int) (position.x * Gdx.graphics.getBackBufferWidth() / stage.getWidth()),
                (int) (position.y * Gdx.graphics.getBackBufferHeight() / stage.getHeight()), 1, 1);
        try {
            require(pixel.getPixel(0, 0) == 0xffffffff, "White hover rectangle did not render.");
        } finally {
            pixel.dispose();
        }
        requireGreenOutline(stage);
        stage.mouseMoved(0, 0);
        stage.act(0);
        require(results.getHoveredRate() == null, "Hover outline remained after leaving the table.");
    }

    private static void requireHeaderPlacement(Stage stage) {
        com.badlogic.gdx.scenes.scene2d.Actor commands = stage.getRoot().findActor("analysis-commands");
        com.badlogic.gdx.scenes.scene2d.Actor information = stage.getRoot().findActor("analysis-information");
        require(information.getTop() <= commands.getY() + 1, "Target/status must sit below the command buttons.");
        Label target = stage.getRoot().findActor("analysis-target-gv");
        Label status = stage.getRoot().findActor("analysis-status");
        Label selected = stage.getRoot().findActor("analysis-selected");
        TextField filter = field(stage, "analysis-filter");
        float center = filter.getY() + filter.getHeight() / 2;
        require(target.getParent() == filter.getParent() && selected.getParent() == filter.getParent()
                        && Math.abs(target.getY() + target.getHeight() / 2 - center) < 1
                        && Math.abs(selected.getY() + selected.getHeight() / 2 - center) < 1
                        && target.getX() < status.getX() && status.getX() < filter.getX()
                        && filter.getX() < selected.getX(),
                "Target/status, search, and selected list must share one aligned row.");
    }

    private static int visibleRates(Stage stage) {
        com.badlogic.gdx.scenes.scene2d.ui.Table results = stage.getRoot().findActor("analysis-results");
        int count = 0;
        for (var actor : results.getChildren()) {
            if (actor.getName() != null && actor.getName().startsWith("analysis-result-")) {
                count++;
            }
        }
        return count;
    }

    private static void click(Stage stage, String id) {
        TextButton button = stage.getRoot().findActor(id);
        require(button != null && !button.isDisabled(), "Button unavailable: " + id);
        button.fire(new ChangeListener.ChangeEvent());
    }

    private static TextField field(Stage stage, String id) {
        return stage.getRoot().findActor(id);
    }

    private static String text(Stage stage, String id) {
        return ((Label) stage.getRoot().findActor(id)).getText().toString();
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
