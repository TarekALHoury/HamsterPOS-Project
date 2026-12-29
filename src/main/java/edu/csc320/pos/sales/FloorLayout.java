package edu.csc320.pos.sales;

import edu.csc320.pos.maintenance.MaintenanceStore;

import java.util.*;

/** Table slots shared by the floor plan editor and the Sales screen. */
public final class FloorLayout {
    public static final int WIDTH = 185, HEIGHT = 135, GAP = 16, PADDING = 8, COLUMNS = 5;

    public record Spot(int column, int row) {
        public double x() {
            return PADDING + column * (WIDTH + GAP);
        }

        public double y() {
            return PADDING + row * (HEIGHT + GAP);
        }
    }

    private FloorLayout() {}

    /** The slot nearest to a dragged card's top-left corner. */
    public static Spot nearest(double x, double y) {
        return new Spot(
                (int) Math.max(0, Math.min(COLUMNS - 1, Math.round((x - PADDING) / (WIDTH + GAP)))),
                (int) Math.max(0, Math.round((y - PADDING) / (HEIGHT + GAP))));
    }

    /** Unsaved moves win, then saved slots; other tables fill the first free slot in order. */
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
