package de.isuret.polos.aopi.rates;

import java.util.Arrays;
import java.util.StringJoiner;

/** Positions are fractions of the dial sweep, independent of the selected scale. */
final class RateGrid {

    private double[][] positions = new double[5][5];
    private int row;
    private int column;
    private int base = 10;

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
    }

    void select(int x, int y) {
        column = x;
        row = y;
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
        positions[row][column] = Math.round(Math.clamp(fraction, 0, 1) * steps) / (double) steps;
    }

    void reset() {
        for (double[] line : positions) {
            Arrays.fill(line, 0);
        }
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
