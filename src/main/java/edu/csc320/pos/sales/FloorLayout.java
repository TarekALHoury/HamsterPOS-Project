package edu.csc320.pos.sales;

import edu.csc320.pos.maintenance.MaintenanceStore;

import java.util.*;

/**
 * Where table cards go: rows of five slots. Shared by the Sales screen and the floor plan editor.
 */
public final class FloorLayout {
    public static final int WIDTH = 185, HEIGHT = 135, GAP = 16, PADDING = 8, COLUMNS = 5;

    /** A slot given by column and row. */
    public record Spot(int column, int row) {
        /** Screen position from the column. */
        public double x() {
            return PADDING + column * (WIDTH + GAP);
        }

        /** Screen position from the row. */
        public double y() {
            return PADDING + row * (HEIGHT + GAP);
        }
    }

    /** Not meant to be created. */
    private FloorLayout() {}

    /** The slot a dragged card should snap to. */
    public static Spot nearest(double x, double y) {
        return new Spot(
                (int) Math.max(0, Math.min(COLUMNS - 1, Math.round((x - PADDING) / (WIDTH + GAP)))),
                (int) Math.max(0, Math.round((y - PADDING) / (HEIGHT + GAP))));
    }

    /**
     * Gives every table a slot: unsaved moves first, then saved positions, then the first free
     * slots.
     */
    public static Map<Integer, Spot> arrange(
            List<MaintenanceStore.Table> tables, Map<Integer, Spot> moved) {
        Map<Integer, Spot> placed = new LinkedHashMap<>();
        Set<Spot> used = new HashSet<>();
        for (var t : tables) {
            Spot spot = moved.getOrDefault(t.id(), t.x() == null ? null : new Spot(t.x(), t.y()));
            if (spot != null && spot.column() < COLUMNS && used.add(spot)) placed.put(t.id(), spot);
        }
        int next = 0;
        for (var t : tables)
            if (!placed.containsKey(t.id())) {
                Spot spot;
                do {
                    spot = new Spot(next % COLUMNS, next / COLUMNS);
                    next++;
                } while (!used.add(spot));
                placed.put(t.id(), spot);
            }
        return placed;
    }
}
