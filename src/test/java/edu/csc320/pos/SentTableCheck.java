package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.database.Database;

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
            User user = db.userData().authenticate("1234");
            DiningTable table = db.tableData().tables("Main Floor").getFirst();
            Product product = db.productData().products(true).getFirst();
            var options = db.addOnData().addOnsForProduct(product.id());
            var cart =
                    new java.util.ArrayList<>(
                            List.of(
                                    new CartItem(
                                            product,
                                            1,
                                            options.isEmpty()
                                                    ? List.of()
                                                    : List.of(options.getFirst()))));
            int order = db.orderData().saveOpenOrder(user, table, cart, null, 0, null);
            check(!db.orderData().sentTableIds().contains(table.id()), "Not sent yet");
            db.orderData().markSent(order);
            check(db.orderData().sentTableIds().contains(table.id()), "Sent");
            // Reopening the table and saving it unchanged must stay sent.
            db.orderData()
                    .saveOpenOrder(user, table, db.orderData().loadCart(order), order, 0, null);
            check(db.orderData().sentTableIds().contains(table.id()), "Still sent after reopening");
            var more = db.orderData().loadCart(order);
            more.getFirst().setQuantity(2);
            db.orderData().saveOpenOrder(user, table, more, order, 0, null);
            check(!db.orderData().sentTableIds().contains(table.id()), "Added items are unsent");
            more.getFirst().setQuantity(1);
            db.orderData().saveOpenOrder(user, table, more, order, 0, null);
            check(
                    db.orderData().sentTableIds().contains(table.id()),
                    "Removing the addition leaves only sent items");
            db.checkoutData()
                    .completeSale(
                            user, table, more, order, more.getFirst().total(), 0, null, "CASH");
            check(db.orderData().sentTableIds().isEmpty(), "Paid table is free");
        }
        System.out.println("PASS: sent tables");
    }
}
