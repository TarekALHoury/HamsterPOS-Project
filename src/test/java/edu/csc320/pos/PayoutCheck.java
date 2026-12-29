package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.CashPayout;
import edu.csc320.pos.database.CheckoutData.SalePayment;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.database.PayoutData.Kind;
import edu.csc320.pos.history.OrderReversalStore;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.*;
import java.util.List;

/** Change and refund currencies: the #32 scenario, mixed payouts and older tickets. */
public class PayoutCheck {
    private static final BigDecimal RATE = BigDecimal.valueOf(90000);

    public static void main(String[] args) throws Exception {
        require(!Files.exists(Path.of("data/restaurant-pos.db")), "Use an empty directory.");
        try (Database db = new Database()) {
            db.initialize();
            User user = db.userData().authenticate("1234");
            Product product = db.productData().products(true).get(0);
            List<CartItem> cart = List.of(new CartItem(product, 1, List.of(), 5.0));
            // $2 cash plus 500,000 LBP cash for a $5 sale: 230,000 LBP change.
            List<SalePayment> tender =
                    List.of(
                            new SalePayment(
                                    "CASH", "USD", new BigDecimal("2"), new BigDecimal("2"), RATE),
                            new SalePayment(
                                    "CASH",
                                    "LBP",
                                    new BigDecimal("500000"),
                                    new BigDecimal("500000").divide(RATE, 12, RoundingMode.HALF_UP),
                                    RATE));
            int register = db.registers().activeId();
            double before = db.registers().summary(register).cashUsd();
            int orders = count(db, "orders");

            rejected(
                    () ->
                            db.checkoutData()
                                    .completeSale(
                                            user,
                                            null,
                                            cart,
                                            null,
                                            tender,
                                            0,
                                            null,
                                            CashPayout.parse("", "200000")));
            require(count(db, "orders") == orders, "Rejected change still saved a sale");

            int id =
                    db.checkoutData()
                            .completeSale(
                                    user,
                                    null,
                                    cart,
                                    null,
                                    tender,
                                    0,
                                    null,
                                    CashPayout.parse("", "230000"));
            var change = db.payoutData().find(id, Kind.CHANGE);
            require(change.payout().lbp().intValueExact() == 230000, "LBP change not saved");
            require(change.payout().usd().signum() == 0, "Unexpected USD change");
            require(
                    near(db.registers().summary(register).cashUsd(), before + 5),
                    "Cash after sale");

            OrderReversalStore store = new OrderReversalStore(db);
            rejected(
                    () ->
                            store.reverse(
                                    id,
                                    true,
                                    true,
                                    "Original methods",
                                    user,
                                    "",
                                    CashPayout.parse("5", "90000"),
                                    null));
            require(count(db, "order_reversals") == 0, "Rejected refund was saved");
            // Mixed refund; the saved rate wins over the fallback.
            store.reverse(
                    id,
                    true,
                    true,
                    "Original methods",
                    user,
                    "",
                    CashPayout.parse("2", "270000"),
                    BigDecimal.ONE);
            var refund = db.payoutData().find(id, Kind.REFUND);
            require(refund.payout().describe().equals("$2.00 + 270,000 LBP"), "Refund split");
            require(refund.rate().compareTo(RATE) == 0, "Saved rate was not used");
            require(near(db.registers().summary(register).cashUsd(), before), "Cash after refund");
            require(near(db.registers().summary(register).refunds(), 5), "Refund total");
            require(
                    db.scalar("SELECT cash FROM order_reversals WHERE order_id=" + id) == 5,
                    "Aggregate refund changed");

            // Mixed change on another sale.
            int mixed =
                    db.checkoutData()
                            .completeSale(
                                    user,
                                    null,
                                    cart,
                                    null,
                                    tender,
                                    0,
                                    null,
                                    CashPayout.parse("2", "50000"));
            require(
                    db.payoutData().find(mixed, Kind.CHANGE).payout().usd().intValueExact() == 2,
                    "Mixed change not saved");

            // An older sale has no payout row, so its currency stays unknown.
            int legacy = db.checkoutData().completeSale(user, null, cart, null, tender, 0, null);
            store.reverse(legacy, true, false, "Original methods", user);
            require(db.payoutData().find(legacy, Kind.CHANGE) == null, "Invented legacy change");
            require(db.payoutData().find(legacy, Kind.REFUND) == null, "Invented legacy refund");
        }
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 0.0001;
    }

    private static int count(Database db, String table) throws Exception {
        try (var s = db.connection().createStatement();
                var r = s.executeQuery("SELECT COUNT(*) FROM " + table)) {
            return r.getInt(1);
        }
    }

    private static void rejected(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException expected) {
            return;
        }
        throw new AssertionError("A wrong payout was accepted");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
