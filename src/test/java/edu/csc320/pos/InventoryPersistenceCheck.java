package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;
import static edu.csc320.pos.stock.InventoryStore.*;

import edu.csc320.pos.database.CheckoutData;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.stock.InventoryStore;

import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;

/** Run from an empty temporary directory, never against a restaurant database. */
public final class InventoryPersistenceCheck {
    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static void rejects(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected validation failure");
    }

    static CheckoutData.SalePayment payment(
            String method, String currency, String amount, String base) {
        return new CheckoutData.SalePayment(
                method,
                currency,
                new BigDecimal(amount),
                new BigDecimal(base),
                new BigDecimal("89500"));
    }

    static Ticket ticket(Product p, int qty, double price) {
        Ticket t = new Ticket();
        t.supplier = 1;
        t.lines.add(new CartItem(p, qty, List.of(), price));
        return t;
    }

    public static void main(String[] args) throws Exception {
        if (Files.exists(Path.of("data/restaurant-pos.db")))
            throw new IllegalStateException("Use an empty temporary directory");
        Database db = new Database();
        db.initialize();
        InventoryStore store = new InventoryStore(db);
        User user = db.userData().authenticate("1234");
        Product product = db.productData().products(false).get(0);
        int initial = product.stock();
        double initialCost = db.productData().productDetails(product.id()).costPrice();
        check(store.quantities(1).get(product.id()) == initial, "Migration preserves stock");
        store.saveName(true, null, "Kitchen");
        store.saveName(false, null, "Test Supplier");
        Ticket held = ticket(product, 4, 2.5);
        held.document = "INV-123";
        held.lines.get(0).setDiscount(1);
        held.discount = 1;
        store.hold(held, user);
        int id = held.id;
        check(
                db.productData().productDetails(product.id()).stock() == initial,
                "Hold must not change stock");
        db.close();
        db = new Database();
        db.initialize();
        store = new InventoryStore(db);
        Ticket restored = store.tickets(false).get(0);
        check(
                restored.id == id
                        && restored.total() == 8
                        && restored.lines.get(0).quantity() == 4
                        && restored.document.equals("INV-123"),
                "Held values survive restart");
        restored.affectsRegister = true;
        store.settle(
                restored,
                user,
                List.of(payment("CASH", "USD", "5", "5"), payment("CARD", "LBP", "268500", "3")));
        check(
                db.cashData().stockPaymentsToday("OUT", true) == 5
                        && db.cashData().stockPaymentsToday("OUT", false) == 8,
                "Only register cash affects drawer; full payment reported separately");
        check(
                db.productData().productDetails(product.id()).stock() == initial + 4,
                "Purchase increases stock");
        check(
                db.productData().productDetails(product.id()).costPrice() == initialCost,
                "Transaction price never overwrites Buy Price");
        InventoryStore s = store;
        rejects(() -> s.settle(restored, user, List.of(payment("CASH", "USD", "8", "8"))));
        Ticket transfer = ticket(product, 3, 0);
        transfer.reason = TRANSFER;
        transfer.destination = 2;
        transfer.supplier = null;
        store.settle(transfer, user, List.of());
        check(
                store.quantities(1).get(product.id()) == initial + 1
                        && store.quantities(2).get(product.id()) == 3,
                "Transfer updates both locations");
        check(
                db.productData().productDetails(product.id()).stock() == initial + 4,
                "Transfer preserves aggregate");
        Ticket returned = ticket(product, 2, 2);
        returned.reason = RETURN;
        returned.location = 2;
        store.settle(returned, user, List.of(payment("CASH", "USD", "10", "10")));
        check(
                store.quantities(2).get(product.id()) == 1
                        && db.productData().productDetails(product.id()).stock() == initial + 2,
                "Return decreases selected location");
        check(
                db.cashData().stockPaymentsToday("IN", true) == 0
                        && db.cashData().stockPaymentsToday("IN", false) == 4,
                "External refund excluded from register");
        Ticket excess = ticket(product, 2, 2);
        excess.reason = RETURN;
        excess.location = 2;
        rejects(() -> s.settle(excess, user, List.of(payment("CASH", "USD", "4", "4"))));
        check(
                store.quantities(2).get(product.id()) == 1 && excess.id == 0,
                "Rejected return leaves no partial changes");
        Ticket insufficient = ticket(product, 1, 10);
        rejects(() -> s.settle(insufficient, user, List.of(payment("CASH", "USD", "5", "5"))));
        Ticket invalidTransfer = ticket(product, 1, 0);
        invalidTransfer.reason = TRANSFER;
        invalidTransfer.destination = 1;
        rejects(() -> s.settle(invalidTransfer, user, List.of()));
        Ticket discard = ticket(product, 1, 1);
        store.hold(discard, user);
        store.delete(discard.id);
        check(store.tickets(false).isEmpty(), "Held deletion works");
        check(store.tickets(true).size() == 3, "Completed history excludes held/deleted tickets");
        try (var stmt = db.connection().createStatement();
                var r =
                        stmt.executeQuery(
                                "SELECT (SELECT count(*) FROM orders),(SELECT count(*) FROM"
                                        + " sale_payments),(SELECT count(*) FROM"
                                        + " inventory_payments)")) {
            r.next();
            check(
                    r.getInt(1) == 0 && r.getInt(2) == 0 && r.getInt(3) == 3,
                    "Inventory payments are separate from revenue");
        }
        // A normal restaurant sale still reduces aggregate stock and is allocated to Main Stock.
        Product fresh =
                db.productData().products(false).stream()
                        .filter(p -> p.id() == product.id())
                        .findFirst()
                        .orElseThrow();
        db.checkoutData()
                .completeSale(
                        user,
                        null,
                        List.of(new CartItem(fresh, 1, List.of())),
                        null,
                        List.of(payment("CASH", "USD", "100", "100")),
                        0,
                        null);
        check(
                store.quantities(1).get(product.id()) == initial
                        && store.quantities(2).get(product.id()) == 1,
                "Sales stock stays synchronized without losing location stock");
        db.close();
        System.out.println(
                "PASS: migration, held restart, discounts, purchase, mixed currencies,"
                    + " return/change, transfer, rollback, duplicate settlement, history, revenue"
                    + " isolation and sales stock");
    }
}
