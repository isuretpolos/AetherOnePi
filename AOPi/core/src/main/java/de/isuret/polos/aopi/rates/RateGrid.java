package de.isuret.polos.aopi.rates;

import com.badlogic.gdx.utils.JsonValue;

import java.util.Arrays;
import java.util.StringJoiner;

/** Positions are fractions of the dial sweep, independent of the selected scale. */
public final class RateGrid {

    private double[][] positions = new double[5][5];
    private int row;
    private int column;
    private int base = 10;
    private Runnable changed = () -> { };

    void onChange(Runnable changed) {
        this.changed = changed;
    }

    int base() {
        return base;
    }

    public JsonValue toJson() {
        JsonValue data = new JsonValue(JsonValue.ValueType.object);
        data.addChild("base", new JsonValue(base));
        data.addChild("selectedRow", new JsonValue(row));
        data.addChild("selectedColumn", new JsonValue(column));
        JsonValue lines = new JsonValue(JsonValue.ValueType.array);
        for (double[] line : positions) {
            JsonValue values = new JsonValue(JsonValue.ValueType.array);
            for (double position : line) {
                values.addChild(new JsonValue(position));
            }
            lines.addChild(values);
        }
        data.addChild("positions", lines);
        return data;
    }

    public void restore(JsonValue data) {
        if (data == null || !data.isObject()) {
            return;
        }
        JsonValue lines = data.get("positions");
        if (lines == null || !lines.isArray() || lines.size == 0 || !canResize(lines.child.size, lines.size)) {
            return;
        }
        double[][] restored = new double[lines.size][lines.child.size];
        int y = 0;
        for (JsonValue line : lines) {
            if (!line.isArray() || line.size != restored[y].length) {
                return;
            }
            int x = 0;
            for (JsonValue value : line) {
                if (!value.isNumber() || !Double.isFinite(value.asDouble()) || value.asDouble() < 0 || value.asDouble() > 1) {
                    return;
                }
                restored[y][x++] = value.asDouble();
            }
            y++;
        }
        int scale = data.getInt("base", 10);
        int selectedRow = data.getInt("selectedRow", 0);
        int selectedColumn = data.getInt("selectedColumn", 0);
        positions = restored;
        base = scale == 44 || scale == 100 ? scale : 10;
        row = Math.clamp(selectedRow, 0, rows() - 1);
        column = Math.clamp(selectedColumn, 0, columns() - 1);
    }

    int rows() {
        return positions.length;
    }

    int columns() {
        return positions[0].length;
    }

    boolean canResize(int columns, int rows) {
        // A broadcast signature fits 20,000 characters, including spaces between values up to 100.0.
        return columns >= 2 && rows >= 1 && (long) columns * rows <= 20000 / 6;
    }

    void resize(int columns, int rows) {
        if (!canResize(columns, rows)) {
            return;
        }
        double[][] resized = new double[rows][columns];
        for (int y = 0; y < Math.min(rows, rows()); y++) {
            System.arraycopy(positions[y], 0, resized[y], 0, Math.min(columns, columns()));
        }
        positions = resized;
        row = Math.min(row, rows - 1);
        column = Math.min(column, columns - 1);
        changed.run();
    }

    void select(int x, int y) {
        column = x;
        row = y;
        changed.run();
    }

    boolean selected(int x, int y) {
        return x == column && y == row;
    }

    double position(int x, int y) {
        return positions[y][x];
    }

    double selectedPosition() {
        return position(column, row);
    }

    void setBase(int base) {
        this.base = base;
        changed.run();
    }

    void turn(double x, double y) {
        double angle = Math.toDegrees(Math.atan2(y, x));
        if (angle < -90) {
            angle += 360;
        }
        setPosition((225 - angle) / 270);
    }

    void step(int tenths) {
        setPosition(selectedPosition() + tenths / (base * 10.0));
    }

    private void setPosition(double fraction) {
        int steps = base * 10;
        double position = Math.round(Math.clamp(fraction, 0, 1) * steps) / (double) steps;
        if (position != selectedPosition()) {
            positions[row][column] = position;
            changed.run();
        }
    }

    void reset() {
        for (double[] line : positions) {
            Arrays.fill(line, 0);
        }
        changed.run();
    }

    String value(double position) {
        int tenths = (int) Math.round(position * base * 10);
        return tenths / 10 + "." + tenths % 10;
    }

    String signature() {
        StringJoiner signature = new StringJoiner(" ");
        for (double[] line : positions) {
            for (double position : line) {
                signature.add(value(position));
            }
        }
        return signature.toString();
    }
}
