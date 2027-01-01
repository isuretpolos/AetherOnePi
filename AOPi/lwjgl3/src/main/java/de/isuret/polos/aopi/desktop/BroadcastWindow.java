package de.isuret.polos.aopi.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowAdapter;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowConfiguration;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.ScreenUtils;
import de.isuret.polos.aopi.broadcast.BroadcastService;
import de.isuret.polos.aopi.broadcast.BroadcastVisual;
import de.isuret.polos.aopi.settings.WindowPlacement.DisplayArea;

/** Each native window samples the shared textures painted by the main window. */
final class BroadcastWindow extends ApplicationAdapter {

    private final String id;
    private final int slot;
    private final BroadcastVisual visual;
    private Lwjgl3Window window;
    private SpriteBatch batch;
    private String title = "";
    private boolean closing;

    BroadcastWindow(String id, int slot, BroadcastVisual visual) {
        this.id = id;
        this.slot = slot;
        this.visual = visual;
    }

    String id() {
        return id;
    }

    int slot() {
        return slot;
    }

    void open(DisplayArea area, Runnable stopRate) {
        int columns = area.width() >= 1400 ? 4 : 3;
        int rows = (8 + columns - 1) / columns;
        int width = Math.min(480, Math.min(area.width() / columns - 18, (area.height() / rows - 54) * 16 / 9));
        int height = width * 9 / 16;
        var config = new Lwjgl3WindowConfiguration();
        DesktopIcons.configure(config);
        config.setTitle("AOPi Broadcast");
        config.setWindowedMode(width, height);
        config.setWindowPosition(area.x() + 8 + slot % columns * (width + 16),
                area.y() + 40 + slot / columns * (height + 52));
        config.useVsync(false);
        config.setWindowListener(new Lwjgl3WindowAdapter() {
            @Override
            public boolean closeRequested() {
                if (!closing) {
                    closing = true;
                    stopRate.run();
                }
                return true;
            }
        });
        window = ((Lwjgl3Application) Gdx.app).newWindow(this, config);
    }

    void updateTitle(BroadcastService.Unit unit, BroadcastService service) {
        int remaining = (int) Math.ceil(Math.max(0, unit.request().seconds() - service.elapsedSeconds(unit)));
        String timer = service.checkingVitality(unit) ? "Checking GV" : remaining + " s";
        String gv = unit.lastGv() == null ? "" : " | GV " + unit.lastGv() + " / " + unit.request().targetGv();
        String next = timer + gv + " | " + unit.request().signature().replace('\n', ' ');
        if (!title.equals(next)) {
            title = next;
            if (batch != null && !closing) {
                window.setTitle(title);
            }
        }
    }

    @Override
    public void create() {
        if (closing) {
            window.closeWindow();
            return;
        }
        window.setTitle(title);
        batch = new SpriteBatch();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, 320, 180);
    }

    @Override
    public void render() {
        if (closing) {
            return;
        }
        ScreenUtils.clear(0.03f, 0.02f, 0.06f, 1);
        int width = Gdx.graphics.getBackBufferWidth();
        int height = Gdx.graphics.getBackBufferHeight();
        int imageWidth = Math.min(width, height * 16 / 9);
        int imageHeight = imageWidth * 9 / 16;
        Gdx.gl.glViewport((width - imageWidth) / 2, (height - imageHeight) / 2, imageWidth, imageHeight);
        batch.begin();
        visual.drawRate(batch, id);
        batch.end();
    }

    void close() {
        if (!closing) {
            closing = true;
            if (batch != null) {
                window.closeWindow();
            }
        }
    }

    @Override
    public void dispose() {
        closing = true;
        if (batch != null) {
            batch.dispose();
        }
    }
}
