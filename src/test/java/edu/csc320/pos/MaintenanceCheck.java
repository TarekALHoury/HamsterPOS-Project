package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.ReportDateFilter;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.history.OrderReversalStore;
import edu.csc320.pos.maintenance.MaintenanceStore;

import java.nio.file.*;
import java.time.LocalDate;
import java.util.List;

/**
 * Run from an empty temporary directory: users, roles, floors, tables, reasons and user reports.
 */
public final class MaintenanceCheck {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static void rejects(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException e) {
            return;
        }
        throw new AssertionError(message);
    }

    public static void main(String[] args) {
        if (Files.exists(Path.of("data/restaurant-pos.db")))
            throw new IllegalStateException("Use an empty temporary directory.");
        try (Database db = new Database()) {
            db.initialize();
            var store = new MaintenanceStore(db);
            User admin = db.userData().authenticate("1234");
            check(admin.role().equals("Admin"), "First user is Admin");
            db.userData().createUser("Sam", "Cashier", "5555");
            User sam = db.userData().authenticate("5555");
            rejects(() -> db.userData().createUser("Kim", "Cashier", "5555"), "Duplicate PIN");
            rejects(
                    () -> db.userData().updateUser(admin.id(), "Boss", "Cashier", ""),
                    "Last Admin kept");
            rejects(() -> store.deactivate(admin.id(), admin), "Cannot remove yourself");
            db.userData().updateUser(sam.id(), "Samir", "Cashier", "6666");
            check(
                    db.userData().authenticate("5555") == null
                            && db.userData().authenticate("6666").name().equals("Samir"),
                    "PIN changed");
            check(
                    db.userData().canOpen(admin, "Maintenance")
                            && db.userData().canOpen(sam, "Close Cash")
                            && !db.userData().canOpen(sam, "Reports"),
                    "Default access");
            db.userData().saveCashierAccess(List.of("Reports", "Maintenance"));
            check(
                    db.userData().canOpen(sam, "Reports")
                            && !db.userData().canOpen(sam, "Close Cash")
                            && !db.userData().canOpen(sam, "Maintenance"),
                    "Saved access");

            store.addFloor("Roof");
            store.saveTable(0, "Roof", "R1", 2);
            rejects(() -> store.deleteFloor("Roof"), "Floor with tables");
            store.renameFloor("Roof", "Rooftop");
            var table =
                    store.tables().stream()
                            .filter(t -> t.name().equals("R1"))
                            .findFirst()
                            .orElseThrow();
            check(table.floor().equals("Rooftop"), "Rename moves tables");
            store.deleteTable(table.id());
            store.deleteFloor("Rooftop");
            check(!db.tableData().floors().contains("Rooftop"), "Floor deleted");
            check(
                    db.tableData().tables("Main Floor").size() == 10
                            && db.tableData().tables("Terrace").size() == 10,
                    "Ten tables on each floor");
            var first = store.tables().getFirst();
            store.deleteTable(first.id());

            store.saveReason(0, "Spilled");
            rejects(() -> store.saveReason(0, "spilled"), "Duplicate reason");

            Product product = db.productData().products(true).getFirst();
            double price = product.price();
            db.checkoutData()
                    .completeSale(
                            sam,
                            null,
                            List.of(new CartItem(product, 1, List.of())),
                            null,
                            price,
                            0,
                            null,
                            "CASH");
            int voided =
                    db.checkoutData()
                            .completeSale(
                                    sam,
                                    null,
                                    List.of(new CartItem(product, 1, List.of())),
                                    null,
                                    price,
                                    0,
                                    null,
                                    "CARD");
            new OrderReversalStore(db)
                    .reverse(voided, false, true, "Original methods", admin, "Spilled");
            var today = new ReportDateFilter.Period(LocalDate.now(), LocalDate.now());
            var sales = store.salesByUser(today).getFirst();
            check(
                    sales.user().equals("Samir")
                            && sales.sales() == 1
                            && Math.abs(sales.total() - price) < 0.001,
                    "Sales by user");
            var entry = store.voidsByUser(today).getFirst();
            check(
                    entry.type().equals("Void")
                            && entry.user().equals(admin.name())
                            && entry.details().equals("Spilled"),
                    "Voids by user");
            var paid = store.paymentsByUser(today).getFirst();
            check(Math.abs(paid.cash() - price) < 0.001 && paid.card() == 0, "Payments by user");
            store.deactivate(sam.id(), admin);
            check(db.userData().authenticate("6666") == null, "Removed user cannot sign in");
        }
        try (Database db = new Database()) {
            db.initialize();
            var store = new MaintenanceStore(db);
            check(store.tables().size() == 19, "Deleted table stays deleted after restart");
        }
        System.out.println("PASS: users, roles, floors, tables, reasons and user reports");
    }
}
