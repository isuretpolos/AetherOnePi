package de.isuret.polos.aopi.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import de.isuret.polos.aopi.AopiApplication;
import de.isuret.polos.aopi.settings.SettingsRepository;

import java.nio.file.Files;
import java.nio.file.Path;

public final class RatesUiSmokeTest {

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory(Path.of("lwjgl3/build"), "rates-ui-");
        System.setProperty("aopi.dataDirectory", directory.toAbsolutePath().toString());
        var repository = new SettingsRepository(new FileHandle(directory.toFile()));
        var settings = repository.load();
        var controller = new DesktopWindowController(settings);
        var configuration = new Lwjgl3ApplicationConfiguration();
        controller.configure(configuration);
        configuration.setWindowedMode(1440, 960);
        configuration.setForegroundFPS(30);
        new Lwjgl3Application(new AopiApplication(settings, repository, controller, false) {
            private int frames;

            @Override
            public void render() {
                super.render();
                Stage stage = (Stage) ((InputMultiplexer) Gdx.input.getInputProcessor()).getProcessors().get(1);
                switch (++frames) {
                    case 5 -> click(stage, "rates-tab");
                    case 8 -> {
                        click(stage, "rates-grid");
                        click(stage, "rates-master", 0.5f, 0.8f);
                    }
                    case 11 -> {
                        capture(directory, "rates");
                        click(stage, "rates-base-44");
                    }
                    case 14 -> click(stage, "rates-broadcast");
                    case 17 -> {
                        TextField signature = stage.getRoot().findActor("broadcast-signature");
                        Label current = stage.getRoot().findActor("broadcast-current");
                        String expected = "0.0 ".repeat(12) + "22.0" + " 0.0".repeat(12);
                        if (!expected.equals(signature.getText()) || !current.getText().toString().contains("Active: 1")) {
                            throw new AssertionError("Unexpected broadcast: " + signature.getText() + " " + current.getText());
                        }
                        click(stage, "broadcast-stop-all");
                        click(stage, "rates-tab");
                    }
                    case 20 -> {
                        click(stage, "rates-reset");
                        click(stage, "rates-columns-plus");
                        click(stage, "rates-rows-plus");
                    }
                    case 23 -> {
                        for (int i = 0; i < 5; i++) {
                            click(stage, "rates-columns-minus");
                            click(stage, "rates-rows-minus");
                        }
                    }
                    case 26 -> {
                        TextButton columns = stage.getRoot().findActor("rates-columns-minus");
                        TextButton rows = stage.getRoot().findActor("rates-rows-minus");
                        if (!columns.isDisabled() || !rows.isDisabled()) {
                            throw new AssertionError("Grid minimum not enforced.");
                        }
                        settings.setFontSize(32);
                        Gdx.graphics.setWindowedMode(800, 600);
                    }
                    case 32 -> {
                        capture(directory, "compact");
                        click(stage, "rates-broadcast");
                    }
                    case 65 -> {
                        var saved = new SettingsRepository(new FileHandle(directory.toFile())).load().getRateGrid().toJson();
                        if (saved.getInt("base") != 44 || saved.get("positions").size != 1
                                || saved.get("positions").child.size != 2) {
                            throw new AssertionError("Rates controls did not automatically save the grid.");
                        }
                        TextField signature = stage.getRoot().findActor("broadcast-signature");
                        if (!"0.0 0.0".equals(signature.getText())) {
                            throw new AssertionError("Unexpected minimum grid: " + signature.getText());
                        }
                        System.out.println("Rates UI passed: " + directory);
                        Gdx.app.exit();
                    }
                }
            }
        }, configuration);
    }

    private static void click(Stage stage, String name) {
        click(stage, name, 0.5f, 0.5f);
    }

    private static void click(Stage stage, String name, float x, float y) {
        Actor actor = stage.getRoot().findActor(name);
        Vector2 point = actor.localToScreenCoordinates(new Vector2(actor.getWidth() * x, actor.getHeight() * y));
        stage.touchDown(Math.round(point.x), Math.round(point.y), 0, 0);
        stage.touchUp(Math.round(point.x), Math.round(point.y), 0, 0);
    }

    private static void capture(Path directory, String name) {
        Pixmap pixels = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        PixmapIO.writePNG(new FileHandle(directory.resolve(name + ".png").toFile()), pixels, -1, true);
        pixels.dispose();
    }
}
