package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.AppState;
import edu.csc320.pos.database.Database;

import javafx.application.Platform;
import javafx.stage.Stage;

import java.nio.file.*;
import java.util.List;
import java.util.concurrent.*;

/** Run from an empty temporary directory: holding, retrieving, editing and paying fast sales. */
public final class HeldSaleCheck {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        if (Files.exists(Path.of("data/restaurant-pos.db")))
            throw new IllegalStateException("Use an empty temporary directory.");
        var done = new CompletableFuture<Void>();
        Platform.startup(
                () -> {
                    try {
                        run();
                        done.complete(null);
                    } catch (Throwable t) {
                        done.completeExceptionally(t);
                    }
                });
        try {
            done.get(60, TimeUnit.SECONDS);
            System.out.println("PASS: hold, retrieve, edit and pay fast sales");
        } finally {
            Platform.exit();
        }
    }

    private static void run() {
        try (Database db = new Database()) {
            db.initialize();
            AppState app = new AppState(new Stage(), db);
            app.setUser(db.userData().authenticate("1234"));
            var products = db.productData().products(true);
            int stock = products.getFirst().stock();
            app.startOrder(null);
            app.cart().add(new CartItem(products.getFirst(), 2, List.of()));
            app.persistCurrentTableOrder();
            check(db.orderData().heldSales().isEmpty(), "A fast sale is not saved until held");
            app.holdSale();
            check(
                    app.cart().isEmpty()
                            && db.orderData().heldSales().size() == 1
                            && db.orderData().heldSales().getFirst().items() == 2,
                    "Held");
            check(
                    db.productData().products(true).getFirst().stock() == stock,
                    "Holding takes no stock");
            int first = db.orderData().heldSales().getFirst().id();
            app.cart().add(new CartItem(products.get(1), 1, List.of()));
            app.retrieveSale(first);
            check(
                    app.orderId() == first
                            && app.cart().size() == 1
                            && app.cart().getFirst().quantity() == 2,
                    "Retrieved");
            check(db.orderData().heldSales().size() == 2, "The sale on screen was held, not lost");
            app.cart().getFirst().setQuantity(3);
            app.persistCurrentTableOrder();
            check(
                    db.orderData().heldSales().getFirst().items() == 3,
                    "Changes to a retrieved sale are saved");
            double total = app.total();
            db.checkoutData()
                    .completeSale(
                            app.user(), null, app.cart(), app.orderId(), total, 0, null, "CASH");
            app.clearOrder();
            check(
                    db.orderData().heldSales().size() == 1
                            && db.productData().products(true).getFirst().stock() == stock - 3,
                    "Paying a retrieved sale completes it once");
            app.retrieveSale(db.orderData().heldSales().getFirst().id());
            app.cart().clear();
            app.persistCurrentTableOrder();
            check(
                    db.orderData().heldSales().isEmpty() && app.orderId() == null,
                    "Emptying a retrieved sale removes it");
        }
    }
}
