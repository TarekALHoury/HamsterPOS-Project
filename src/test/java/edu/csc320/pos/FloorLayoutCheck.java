package edu.csc320.pos;

import edu.csc320.pos.database.Database;
import edu.csc320.pos.maintenance.MaintenanceStore;
import edu.csc320.pos.sales.FloorLayout;

import java.nio.file.*;
import java.util.*;

/** Run from an empty temporary directory: table numbering, slots and saved positions. */
public final class FloorLayoutCheck {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static List<MaintenanceStore.Table> floor(MaintenanceStore store, String name) {
        return store.tables().stream().filter(t -> t.floor().equals(name)).toList();
    }

    public static void main(String[] args) {
        if (Files.exists(Path.of("data/restaurant-pos.db")))
            throw new IllegalStateException("Use an empty temporary directory.");
        try (Database db = new Database()) {
            db.initialize();
            var store = new MaintenanceStore(db);
            var terrace = floor(store, "Terrace");
            var spots = FloorLayout.arrange(terrace, Map.of());
            for (int i = 0; i < 10; i++) {
                check(
                        terrace.get(i).name().equals("Table " + (11 + i)),
                        "Terrace is numbered 11 to 20 in order");
                check(
                        spots.get(terrace.get(i).id()).equals(new FloorLayout.Spot(i % 5, i / 5)),
                        "Two rows of five");
            }
            var first = terrace.getFirst();
            store.setPosition(first.id(), 3, 4);
            check(
                    FloorLayout.arrange(floor(store, "Terrace"), Map.of())
                            .get(first.id())
                            .equals(new FloorLayout.Spot(3, 4)),
                    "Saved slot");
            store.saveTable(first.id(), "Terrace", first.name(), 8);
            check(
                    floor(store, "Terrace").stream()
                                    .filter(t -> t.id() == first.id())
                                    .findFirst()
                                    .orElseThrow()
                                    .x()
                            == 3,
                    "Editing keeps the slot");
            store.saveTable(first.id(), "Main Floor", first.name(), 8);
            check(
                    floor(store, "Main Floor").getLast().x() == null,
                    "Changing floor clears the slot");
            check(
                    FloorLayout.nearest(FloorLayout.PADDING + 205, FloorLayout.PADDING + 140)
                            .equals(new FloorLayout.Spot(1, 1)),
                    "Drop snaps to the nearest slot");
        }
        System.out.println("PASS: table numbering, slots and saved positions");
    }
}
