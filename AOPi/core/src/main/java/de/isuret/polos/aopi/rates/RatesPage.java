package de.isuret.polos.aopi.rates;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.Disposable;

import java.util.function.Consumer;

public final class RatesPage extends WidgetGroup implements Disposable {

    private static final Color GOLD = Color.valueOf("E6BD77");
    private final RateGrid grid;
    private final Skin skin;
    private final KnobGrid knobs = new KnobGrid();
    private final MasterDial master = new MasterDial();
    private final ScrollPane viewport;
    private final Table controls = new Table();
    private final TextButton fewerColumns;
    private final TextButton fewerRows;
    private final TextButton moreColumns;
    private final TextButton moreRows;
    private DialArtwork artwork;

    public RatesPage(Skin skin, RateGrid grid, Runnable settingsChanged, Consumer<String> broadcast) {
        this.skin = skin;
        this.grid = grid;
        grid.onChange(settingsChanged);
        setName("rates-page");
        viewport = new ScrollPane(knobs, skin);
        viewport.setFadeScrollBars(false);
        viewport.setOverscroll(false, false);
        viewport.setFlickScroll(false);
        addActor(viewport);
        addActor(master);
        addActor(controls);
        controls.setTransform(true);
        configureStyle();

        Table dimensions = new Table();
        dimensions.defaults().pad(3).fill();
        moreColumns = resizeButton("columns", 1, 0);
        fewerColumns = resizeButton("columns", -1, 0);
        moreRows = resizeButton("rows", 0, 1);
        fewerRows = resizeButton("rows", 0, -1);
        dimensions.add(moreColumns);
        dimensions.add(fewerColumns);
        dimensions.add(label("Horizontal")).padLeft(8).row();
        dimensions.add(moreRows);
        dimensions.add(fewerRows);
        dimensions.add(label("Vertical")).padLeft(8);
        updateLimits();

        Table scales = new Table();
        scales.defaults().pad(3).fill();
        ButtonGroup<TextButton> bases = new ButtonGroup<>();
        for (int base : new int[]{10, 44, 100}) {
            TextButton choice = button("Base " + base, "base-" + base, () -> grid.setBase(base));
            bases.add(choice);
            if (grid.base() == base) {
                choice.setChecked(true);
            }
            scales.add(choice);
            if (base == 44) {
                scales.row();
            }
        }
        controls.add(dimensions).padRight(18);
        controls.add(scales).row();
        Table actions = new Table();
        actions.defaults().pad(5).growX().minWidth(120);
        actions.add(button("RESET", "reset", grid::reset));
        actions.add(button("BROADCAST", "broadcast", () -> broadcast.accept(grid.signature())));
        controls.add(actions).colspan(2).growX().padTop(7);
    }

    private void configureStyle() {
        var style = new TextButton.TextButtonStyle(skin.get(TextButton.TextButtonStyle.class));
        style.fontColor = GOLD;
        style.up = skin.newDrawable("white", Color.valueOf("273437"));
        style.over = skin.newDrawable("white", Color.valueOf("405155"));
        style.down = skin.newDrawable("white", Color.valueOf("815B28"));
        style.checked = skin.newDrawable("white", Color.valueOf("D89134"));
        style.checkedFontColor = Color.valueOf("12191B");
        skin.add("rates", style);
    }

    private Label label(String text) {
        Label label = new Label(text, skin);
        label.setColor(GOLD);
        return label;
    }

    private TextButton button(String text, String name, Runnable action) {
        TextButton button = new TextButton(text, skin, "rates");
        button.setName("rates-" + name);
        button.pad(7, 13, 7, 13);
        button.setProgrammaticChangeEvents(false);
        button.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                if (button.getButtonGroup() == null) {
                    button.setChecked(false);
                } else if (!button.isChecked()) {
                    return;
                }
                action.run();
            }
        });
        return button;
    }

    private TextButton resizeButton(String axis, int dx, int dy) {
        boolean increase = dx + dy > 0;
        return button(increase ? "+" : "-", axis + (increase ? "-plus" : "-minus"), () -> {
            grid.resize(grid.columns() + dx, grid.rows() + dy);
            knobs.invalidateHierarchy();
            updateLimits();
        });
    }

    private void updateLimits() {
        fewerColumns.setDisabled(grid.columns() == 2);
        fewerRows.setDisabled(grid.rows() == 1);
        moreColumns.setDisabled(!grid.canResize(grid.columns() + 1, grid.rows()));
        moreRows.setDisabled(!grid.canResize(grid.columns(), grid.rows() + 1));
    }

    @Override
    public void layout() {
        float width = getWidth();
        float height = getHeight();
        controls.pack();
        if (height < 310) {
            float scale = Math.max(0.01f, Math.min((height - 10) / controls.getHeight(),
                    width * 0.43f / controls.getWidth()));
            float controlWidth = controls.getWidth() * scale;
            float diameter = Math.max(0, Math.min(height - 8, width * 0.27f));
            float x = width - controlWidth - 10;
            controls.setScale(scale);
            controls.setPosition(x, (height - controls.getHeight() * scale) / 2);
            master.setBounds(x - diameter - 10, (height - diameter) / 2, diameter, diameter);
            viewport.setBounds(4, 4, Math.max(0, master.getX() - 10), Math.max(0, height - 8));
            return;
        }
        float right = Math.min(width * 0.56f, Math.max(width * 0.46f, controls.getPrefWidth() + 20));
        viewport.setBounds(6, 6, Math.max(0, width - right - 12), Math.max(0, height - 12));
        float scale = Math.min(1.35f, Math.min((right - 16) / controls.getWidth(), height * 0.4f / controls.getHeight()));
        scale = Math.max(0.01f, scale);
        controls.setScale(scale);
        float center = width - right / 2;
        float available = height - controls.getHeight() * scale - 18;
        float diameter = Math.max(0, Math.min(right - 12, available));
        float bottom = (available - diameter) / 2 + 6;
        controls.setPosition(center - controls.getWidth() * scale / 2, bottom);
        master.setBounds(center - diameter / 2, bottom + controls.getHeight() * scale + 6, diameter, diameter);
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        if (artwork == null) {
            artwork = new DialArtwork(skin.get("white", Texture.class));
        }
        batch.setColor(0.065f, 0.09f, 0.095f, parentAlpha);
        batch.draw(skin.get("white", Texture.class), getX(), getY(), getWidth(), getHeight());
        batch.setColor(Color.WHITE);
        super.draw(batch, parentAlpha);
    }

    private final class KnobGrid extends Widget {
        KnobGrid() {
            setName("rates-grid");
            addListener(new InputListener() {
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    if (button != Input.Buttons.LEFT) {
                        return false;
                    }
                    float size = cellSize();
                    float column = (x - left()) / size;
                    float row = (getHeight() - top() - y) / size;
                    if (column < 0 || column >= grid.columns() || row < 0 || row >= grid.rows()) {
                        return false;
                    }
                    grid.select((int) column, (int) row);
                    return true;
                }
            });
        }

        private float cellSize() {
            return Math.min(getWidth() / grid.columns(), getHeight() / grid.rows());
        }

        private float left() {
            return (getWidth() - grid.columns() * cellSize()) / 2;
        }

        private float top() {
            return (getHeight() - grid.rows() * cellSize()) / 2;
        }

        @Override
        public float getPrefWidth() {
            return grid.columns() * 78;
        }

        @Override
        public float getPrefHeight() {
            return grid.rows() * 78;
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            float size = cellSize();
            float startX = getX() + left() + size * 0.02f;
            float startY = getY() + getHeight() - top() + size * 0.02f;
            for (int row = 0; row < grid.rows(); row++) {
                float y = startY - (row + 1) * size;
                if (y + size < 0 || y > viewport.getHeight()) {
                    continue;
                }
                for (int column = 0; column < grid.columns(); column++) {
                    float x = startX + column * size;
                    if (x + size < 0 || x > viewport.getWidth()) {
                        continue;
                    }
                    double position = grid.position(column, row);
                    artwork.draw(batch, x, y, size * 0.96f, position, grid.value(position), false, grid.selected(column, row));
                }
            }
        }
    }

    private final class MasterDial extends Widget {
        MasterDial() {
            setName("rates-master");
            addListener(new InputListener() {
                @Override
                public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                    getStage().setScrollFocus(null);
                }

                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    if (button != Input.Buttons.LEFT || Math.hypot(x - getWidth() / 2, y - getHeight() / 2) > getWidth() / 2) {
                        return false;
                    }
                    touchDragged(event, x, y, pointer);
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer) {
                    float dx = x - getWidth() / 2;
                    float dy = y - getHeight() / 2;
                    if (Math.hypot(dx, dy) > getWidth() * 0.035) {
                        grid.turn(dx, dy);
                    }
                }

                @Override
                public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                    grid.step(-Math.round(amountY));
                    return true;
                }
            });
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            double position = grid.selectedPosition();
            artwork.draw(batch, getX(), getY(), getWidth(), position, grid.value(position), true, false);
        }
    }

    @Override
    public void dispose() {
        if (artwork != null) {
            artwork.dispose();
        }
    }
}
