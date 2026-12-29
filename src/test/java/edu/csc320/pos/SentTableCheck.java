package edu.csc320.pos;

import static edu.csc320.pos.Models.*;

import java.nio.file.*;
import java.util.List;

/** Run from an empty temporary directory: when a table counts as sent. */
public final class SentTableCheck {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        if (Files.exists(Path.of("data/restaurant-pos.db")))
            throw new IllegalStateException("Use an empty temporary directory.");
        try (Database db = new Database()) {
            db.initialize();
            User user = db.authenticate("1234");
            DiningTable table = db.tables("Main Floor").getFirst();
            Product product = db.products(true).getFirst();
            var options = db.addOnsForProduct(product.id());
            var cart =
                    new java.util.ArrayList<>(
                            List.of(
                                    new CartItem(
                                            product,
                                            1,
                                            options.isEmpty()
                                                    ? List.of()
                                                    : List.of(options.getFirst()))));
            int order = db.saveOpenOrder(user, table, cart, null, 0, null);
            check(!db.sentTableIds().contains(table.id()), "Not sent yet");
            db.markSent(order);
            check(db.sentTableIds().contains(table.id()), "Sent");
            // Reopening the table and saving it unchanged must stay sent.
            db.saveOpenOrder(user, table, db.loadCart(order), order, 0, null);
            check(db.sentTableIds().contains(table.id()), "Still sent after reopening");
            var more = db.loadCart(order);
            more.getFirst().setQuantity(2);
            db.saveOpenOrder(user, table, more, order, 0, null);
            check(!db.sentTableIds().contains(table.id()), "Added items are unsent");
            more.getFirst().setQuantity(1);
            db.saveOpenOrder(user, table, more, order, 0, null);
            check(
                    db.sentTableIds().contains(table.id()),
                    "Removing the addition leaves only sent items");
            db.completeSale(user, table, more, order, more.getFirst().total(), 0, null, "CASH");
            check(db.sentTableIds().isEmpty(), "Paid table is free");
        }
        System.out.println("PASS: sent tables");
    }
}
