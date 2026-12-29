package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.database.Database;
import edu.csc320.pos.reports.CurrentStockStore;

import java.nio.file.*;
import java.util.List;

/** Run from an empty temporary directory: stock limits, history and oversell rules. */
public final class CurrentStockCheck {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static CurrentStockStore.Row with(
            CurrentStockStore.Row r, int quantity, Integer max, String oversell) {
        return new CurrentStockStore.Row(
                r.id(), r.name(), r.price(), quantity, r.min(), max, oversell, r.tracked());
    }

    static boolean sellable(Database db, Product p) {
        try {
            db.productData().validateStock(List.of(new CartItem(p, 1, List.of())));
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public static void main(String[] args) {
        if (Files.exists(Path.of("data/restaurant-pos.db")))
            throw new IllegalStateException("Use an empty temporary directory.");
        try (Database db = new Database()) {
            db.initialize();
            var store = new CurrentStockStore(db);
            User user = db.userData().authenticate("1234");
            var row = store.rows().getFirst();
            Product product =
                    db.productData().products(true).stream()
                            .filter(p -> p.id() == row.id())
                            .findFirst()
                            .orElseThrow();
            store.save(List.of(with(row, 0, 50, "DEFAULT")));
            var saved = store.rows().getFirst();
            check(
                    saved.quantity() == 0 && saved.max() == 50 && saved.low() && !saved.over(),
                    "Saved levels");
            check(
                    store.history(row.id()).getFirst().change() == -row.quantity(),
                    "History records the adjustment");
            check(!sellable(db, product), "Default blocks without stock");
            db.settings().saveSetting("oversell_all", "true");
            check(sellable(db, product), "Oversell all allows Default");
            store.save(List.of(with(saved, 0, null, "BLOCK")));
            check(!sellable(db, product), "Block wins over Oversell all");
            db.settings().saveSetting("oversell_all", "false");
            store.save(List.of(with(saved, 0, null, "ALLOW")));
            check(sellable(db, product), "Allow sells without stock");
            db.checkoutData()
                    .completeSale(
                            user,
                            null,
                            List.of(new CartItem(product, 2, List.of())),
                            null,
                            product.price() * 2,
                            0,
                            null,
                            "CASH");
            var negative = store.rows().getFirst();
            check(negative.quantity() == -2, "Oversold quantity");
            store.save(List.of(with(negative, -2, null, "BLOCK")));
            boolean rejected = false;
            try {
                store.save(List.of(with(negative, -5, null, "ALLOW")));
            } catch (IllegalArgumentException e) {
                rejected = true;
            }
            check(rejected, "Typing a negative quantity is rejected");
            rejected = false;
            try {
                store.save(List.of(with(negative, 10, -1, "ALLOW")));
            } catch (IllegalArgumentException e) {
                rejected = true;
            }
            check(
                    rejected && store.rows().getFirst().quantity() == -2,
                    "Invalid Max leaves the row unchanged");
        }
        System.out.println("PASS: stock limits, history and oversell rules");
    }
}
