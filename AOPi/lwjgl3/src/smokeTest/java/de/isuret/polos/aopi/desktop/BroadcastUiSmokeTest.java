package de.isuret.polos.aopi.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import de.isuret.polos.aopi.AopiApplication;
import de.isuret.polos.aopi.session.CaseRepository;
import de.isuret.polos.aopi.settings.Setting;
import de.isuret.polos.aopi.settings.SettingsRepository;
import de.isuret.polos.aopi.ui.StatusLight;

import java.nio.file.Files;
import java.nio.file.Path;

/** Real-window workflow with isolated data and no device or hotbits access. */
public final class BroadcastUiSmokeTest {

    private BroadcastUiSmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory(Path.of("lwjgl3/build"), "broadcast-ui-");
        System.setProperty("aopi.dataDirectory", directory.toAbsolutePath().toString());
        var collection = new de.isuret.polos.aopi.image.SigilCollection("Broadcast Test", 80, 60);
        collection.addLayer("Overlay");
        collection.save(directory.resolve("data_images"));
        new de.isuret.polos.aopi.image.SigilCollection("Other", 80, 60).save(directory.resolve("data_images"));
        SettingsRepository repository = new SettingsRepository(new FileHandle(directory.toFile()));
        var settings = repository.load();
        settings.setEnabled(Setting.BROADCAST_SINGLE_RATES, true);
        settings.setEnabled(Setting.NOTIFICATIONS, true);
        var notifications = new java.util.ArrayList<String>();
        DesktopWindowController controller = new DesktopWindowController(settings) {
            @Override
            public boolean showNotification(String message) {
                notifications.add(message);
                return true;
            }
        };
        Lwjgl3ApplicationConfiguration configuration = new Lwjgl3ApplicationConfiguration();
        configuration.setTitle("AOPi broadcast UI check");
        configuration.setForegroundFPS(30);
        DesktopIcons.configure(configuration);
        controller.configure(configuration);
        CaseRepository cases = new CaseRepository(directory);
        new Lwjgl3Application(new AopiApplication(settings, repository, controller, false) {
            private int frames;
            private int phase;
            private String caseId;
            private int previewFrame;

            @Override
            public void render() {
                super.render();
                if (++frames > 600) {
                    throw new AssertionError("Broadcast UI timed out at phase " + phase);
                }
                Stage stage = (Stage) ((InputMultiplexer) Gdx.input.getInputProcessor()).getProcessors().get(1);
                try {
                    if (phase == 0 && frames > 8) {
                        click(stage, "session-tab");
                        phase++;
                    } else if (phase == 1 && enabled(stage, "session-save")) {
                        field(stage, "session-name").setText("Broadcast test case");
                        click(stage, "session-save");
                        phase++;
                    } else if (phase == 2 && enabled(stage, "session-save")) {
                        caseId = cases.list().cases().getFirst().id();
                        click(stage, "broadcast-tab");
                        click(stage, "broadcast-images-LAYERS");
                        phase = 20;
                    } else if (phase == 20 && stage.getRoot().findActor("broadcast-layers-search") != null) {
                        field(stage, "broadcast-layers-search").setText("BROADCAST_TEST");
                        require(stage.getRoot().findActor("broadcast-layers-IMAGE_OTHER") == null, "Collection search did not filter the list.");
                        click(stage, "broadcast-layers-IMAGE_BROADCAST_TEST");
                        require(text(stage, "broadcast-status").contains("2 layers loaded and enabled"), "Image layers were not loaded.");
                        phase = 21;
                    } else if (phase == 21 && stage.getRoot().findActor("broadcast-layers-dialog") == null) {
                        field(stage, "broadcast-signature").setText("Alpha\nBeta");
                        field(stage, "broadcast-seconds").setText("0");
                        click(stage, "broadcast-start");
                        require(text(stage, "broadcast-status").contains("Cannot queue"), "Invalid duration accepted.");
                        field(stage, "broadcast-seconds").setText("1");
                        click(stage, "broadcast-add");
                        phase = 3;
                    } else if (phase == 3 && enabled(stage, "broadcast-clear")) {
                        requireAlignedInputs(stage);
                        require(stage.getRoot().findActor("broadcast-remove-0") == null,
                                "Queue list buttons remain below the broadcast units.");
                        click(stage, "broadcast-clear");
                        field(stage, "broadcast-seconds").setText("60");
                        click(stage, "broadcast-add");
                        field(stage, "broadcast-seconds").setText("0");
                        click(stage, "broadcast-start");
                        require(text(stage, "broadcast-status").contains("Cannot start"), "Queued start accepted invalid duration.");
                        field(stage, "broadcast-seconds").setText("1");
                        click(stage, "broadcast-start");
                        require(text(stage, "broadcast-status").contains("1 seconds"), "Queued start retained the old 60-second duration.");
                        phase++;
                    } else if (phase == 4 && enabled(stage, "broadcast-stop")) {
                        require(((StatusLight) stage.getRoot().findActor("broadcast-indicator")).getState()
                                == StatusLight.State.ON, "Broadcast light stayed off.");
                        click(stage, "dashboard-tab");
                        phase++;
                    } else if (phase == 5 && reportCount(directory) == 2) {
                        require(notifications.size() == 1, "Expected a single notification for both rates.");
                        require(((StatusLight) stage.getRoot().findActor("broadcast-indicator")).getState()
                                == StatusLight.State.OFF, "Broadcast did not finish in the background.");
                        click(stage, "broadcast-tab");
                        require(text(stage, "broadcast-report").contains("Beta"), "Sequential queue order failed.");
                        click(stage, "broadcast-save-case");
                        phase++;
                    } else if (phase == 6 && enabled(stage, "session-save")) {
                        require(cases.load(caseId).sessionList().size() == 1, "Report missing from case.");
                        click(stage, "broadcast-tab");
                        field(stage, "broadcast-signature").setText("Stop check");
                        field(stage, "broadcast-seconds").setText("60");
                        click(stage, "broadcast-start");
                        phase++;
                    } else if (phase == 7 && enabled(stage, "broadcast-stop")) {
                        click(stage, "broadcast-stop");
                        phase++;
                    } else if (phase == 8 && text(stage, "broadcast-report").contains("Stopped")) {
                        require(notifications.size() == 1, "Manual stop triggered a completion notification.");
                        click(stage, "broadcast-save-case");
                        phase++;
                    } else if (phase == 9 && enabled(stage, "session-save")) {
                        require(cases.load(caseId).sessionList().size() == 2, "Stopped report not saved.");
                        click(stage, "broadcast-tab");
                        click(stage, "broadcast-save-case");
                        phase++;
                    } else if (phase == 10 && enabled(stage, "session-save")) {
                        require(cases.load(caseId).sessionList().size() == 2, "Duplicate report saved.");
                        click(stage, "broadcast-tab");
                        settings.setEnabled(Setting.BROADCAST_SINGLE_RATES, false);
                        settings.setEnabled(Setting.DYNAMIC_ADJUSTMENTS, true);
                        field(stage, "broadcast-signature").setText("Sulfur\nCalcarea Carbonica\nLycopodium\nPhosphorus\nPulsatilla\nArsenicum Album\nNatrum Muriaticum\nSepia");
                        click(stage, "broadcast-start");
                        phase = 11;
                        previewFrame = frames;
                        Gdx.graphics.setWindowedMode(1440, 1000);
                    } else if (phase == 11 && frames > previewFrame + 90) {
                        require(text(stage, "broadcast-current").contains("Active: 8"), "Original eight-unit broadcast mode did not start.");
                        var controls = stage.getRoot().findActor("broadcast-command-area");
                        var information = stage.getRoot().findActor("broadcast-information");
                        Label target = stage.getRoot().findActor("broadcast-target-gv");
                        require(target.isVisible() && target.getX() >= controls.getRight()
                                        && target.getRight() <= information.getX(),
                                "Target GV must appear between broadcast controls and queue status.");
                        require(information.getX() >= controls.getX() + controls.getWidth(),
                                "Broadcast status and active count did not move to the upper-right.");
                        var pixels = PixmapScreenshot.capture();
                        com.badlogic.gdx.graphics.PixmapIO.writePNG(new FileHandle(directory.resolve("broadcast-preview.png").toFile()), pixels);
                        pixels.dispose();
                        System.out.println("Broadcast preview: " + directory.resolve("broadcast-preview.png").toAbsolutePath());
                        settings.setFontSize(32);
                        phase = 12;
                        Gdx.graphics.setWindowedMode(800, 600);
                    } else if (phase == 12 && enabled(stage, "broadcast-stop")) {
                        requireAlignedInputs(stage);
                        NavigationLayoutSmokeTest.requireVisibleFooter(stage);
                        require(field(stage, "broadcast-signature").getStyle().font.getCapHeight() > 16,
                                "Broadcast input did not follow font size.");
                        settings.setEnabled(Setting.BROADCAST_EMBEDDED, false);
                        settings.setEnabled(Setting.DYNAMIC_ADJUSTMENTS, false);
                        previewFrame = frames;
                        phase = 13;
                    } else if (phase == 13 && frames > previewFrame + 8) {
                        var windows = desktopWindows();
                        require(windows.size == 9, "Expected the main window and eight rate windows.");
                        require(!stage.getRoot().findActor("broadcast-target-gv").isVisible(),
                                "Target GV stayed visible after dynamic adjustments were disabled.");
                        require(!stage.getRoot().findActor("broadcast-visual").isVisible(), "Embedded view still visible.");
                        Lwjgl3Window rate = windows.get(3);
                        require(rate.getListener() instanceof BroadcastWindow, "Missing rate window renderer.");
                        require(rate.getWindowListener().closeRequested(), "Rate window refused to close.");
                        rate.closeWindow();
                        previewFrame = frames;
                        phase = 14;
                    } else if (phase == 14 && frames > previewFrame + 5) {
                        require(desktopWindows().size == 8 && text(stage, "broadcast-current").contains("Active: 7"),
                                "Closing one window must stop only its rate.");
                        settings.setEnabled(Setting.BROADCAST_EMBEDDED, true);
                        previewFrame = frames;
                        phase = 15;
                    } else if (phase == 15 && frames > previewFrame + 5) {
                        require(desktopWindows().size == 1 && stage.getRoot().findActor("broadcast-visual").isVisible(),
                                "Switching back to embedded mode left external windows open.");
                        require(text(stage, "broadcast-current").contains("Active: 7"), "Switching views stopped rates.");
                        System.out.println("Separate broadcast windows passed.");
                        Gdx.app.exit();
                    }
                } catch (Exception exception) {
                    throw new RuntimeException(exception);
                }
            }
        }, configuration);
        require(reportCount(directory) == 11, "Closing the app did not save every stopped broadcast.");
        require(!Files.exists(directory.resolve("hotbits")), "Visual broadcast accessed hotbits.");
        System.out.println("Broadcast UI passed: validation, sequential queue, remove/clear, background timing, LED, reports, case save, stop, shutdown, font and footer.");
    }

    @SuppressWarnings("unchecked")
    private static com.badlogic.gdx.utils.Array<Lwjgl3Window> desktopWindows() throws ReflectiveOperationException {
        var field = Lwjgl3Application.class.getDeclaredField("windows");
        field.setAccessible(true);
        return (com.badlogic.gdx.utils.Array<Lwjgl3Window>) field.get(Gdx.app);
    }

    private static long reportCount(Path directory) throws Exception {
        if (!Files.isDirectory(directory.resolve("broadcasts"))) {
            return 0;
        }
        try (var files = Files.list(directory.resolve("broadcasts"))) {
            return files.filter(path -> path.toString().endsWith(".json")).count();
        }
    }

    private static boolean enabled(Stage stage, String id) {
        TextButton button = stage.getRoot().findActor(id);
        return button != null && !button.isDisabled();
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

    private static void requireAlignedInputs(Stage stage) {
        TextField rate = field(stage, "broadcast-signature");
        TextField seconds = field(stage, "broadcast-seconds");
        TextField multiplier = field(stage, "broadcast-intensity");
        require(rate.getParent() == seconds.getParent() && rate.getParent() == multiplier.getParent(),
                "Broadcast inputs must share one row.");
        require(Math.abs(rate.getY() - seconds.getY()) < 1 && Math.abs(rate.getY() - multiplier.getY()) < 1
                        && Math.abs(rate.getHeight() - seconds.getHeight()) < 1
                        && Math.abs(rate.getHeight() - multiplier.getHeight()) < 1,
                "Rate, Seconds, and Multiplier are not aligned.");
        require(rate.getWidth() > 80, "Compact numeric controls leave no room for the rate field.");
    }

    private static class PixmapScreenshot {
        static com.badlogic.gdx.graphics.Pixmap capture() {
            int width = Gdx.graphics.getBackBufferWidth();
            int height = Gdx.graphics.getBackBufferHeight();
            var source = com.badlogic.gdx.graphics.Pixmap.createFromFrameBuffer(0, 0, width, height);
            var image = new com.badlogic.gdx.graphics.Pixmap(width, height, com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888);
            for (int y = 0; y < height; y++) {
                image.drawPixmap(source, 0, height - 1 - y, width, 1, 0, y, width, 1);
            }
            source.dispose();
            return image;
        }
    }
}
