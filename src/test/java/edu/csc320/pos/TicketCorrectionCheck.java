package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.database.CheckoutData;
import edu.csc320.pos.database.Database;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

/** Manual financial-history check. Run only in an empty temporary directory. */
public class TicketCorrectionCheck {
    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    private static double scalar(Database db, String sql) throws Exception {
        try (Statement s = db.connection().createStatement();
                ResultSet r = s.executeQuery(sql)) {
            return r.next() ? r.getDouble(1) : 0;
        }
    }

    public static void main(String[] args) throws Exception {
        require(
                !Files.exists(Path.of("data/restaurant-pos.db")),
                "Use an empty temporary directory.");
        try (Database db = new Database()) {
            db.initialize();
            User user = db.userData().authenticate("1234");
            Product first = db.productData().products(true).get(0),
                    second = db.productData().products(true).get(1);
            CartItem original = new CartItem(first, 1, List.of());
            double due = original.total();
            int id =
                    db.checkoutData()
                            .completeSale(
                                    user,
                                    null,
                                    List.of(original),
                                    null,
                                    List.of(
                                            new CheckoutData.SalePayment(
                                                    "CARD",
                                                    "USD",
                                                    BigDecimal.valueOf(due),
                                                    BigDecimal.valueOf(due),
                                                    BigDecimal.valueOf(89500))),
                                    0,
                                    null);
            int closedRegister = db.registers().activeId();
            db.registers().close(user);
            double closedTotal = db.registers().summary(closedRegister).total();
            double oldStock = scalar(db, "SELECT stock FROM products WHERE id=" + first.id());
            double registerTotal = scalar(db, "SELECT total FROM orders WHERE id=" + id);
            CartItem changed = new CartItem(first, 2, List.of());
            changed.setDiscount(due);
            db.historyData().correctPaidTicket(id, user, List.of(changed), 0);
            require(
                    db.historyData().saleLines(id).get(0).quantity() == 2,
                    "Receipt did not show corrected quantity");
            require(
                    scalar(db, "SELECT quantity FROM order_items WHERE order_id=" + id) == 1,
                    "Original paid lines changed");
            require(
                    scalar(db, "SELECT COUNT(*) FROM sale_payments WHERE order_id=" + id) == 1,
                    "Payment rows changed");
            require(
                    scalar(db, "SELECT total FROM orders WHERE id=" + id) == registerTotal,
                    "Paid total changed");
            require(
                    db.registers().summary(closedRegister).total() == closedTotal,
                    "Closed register total changed");
            require(
                    scalar(db, "SELECT stock FROM products WHERE id=" + first.id()) == oldStock - 1,
                    "Stock delta was not applied");
            require(
                    db.historyData().receiptTotals(id).subtotal() == changed.subtotal(),
                    "Corrected subtotal missing");
            require(
                    db.historyData().ticketCart(id).get(0).quantity() == 2,
                    "Editor did not load latest revision");
            boolean rejected = false;
            try {
                db.historyData()
                        .correctPaidTicket(
                                id, user, List.of(new CartItem(second, 1, List.of())), 0);
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
            require(rejected, "Amount-changing correction was accepted");
            require(
                    scalar(db, "SELECT COUNT(*) FROM ticket_revisions WHERE order_id=" + id) == 1,
                    "Rejected edit created a revision");
            require(
                    scalar(db, "SELECT stock FROM products WHERE id=" + first.id()) == oldStock - 1,
                    "Rejected edit changed stock");
            db.historyData().refund(id, "Test", user);
            require(
                    db.historyData().sales("").stream()
                            .anyMatch(s -> s.id() == id && s.status().equals("REFUNDED")),
                    "Refund status missing");
            rejected = false;
            try {
                db.historyData().correctPaidTicket(id, user, List.of(changed), 0);
            } catch (IllegalStateException expected) {
                rejected = true;
            }
            require(rejected, "Refunded ticket was edited");
        }
        System.out.println(
                "PASS: corrected lines, immutable payment and order history, stock delta, rejection"
                        + " and refund state");
    }
}
