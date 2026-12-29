package edu.csc320.pos;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.database.CheckoutData;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.history.OrderReversalStore;

import java.util.List;

/** Run in an isolated temporary directory. */
public class ReversalPersistenceCheck {
    public static void main(String[] args) throws Exception {
        try (Database db = new Database()) {
            db.initialize();
            var user = db.userData().authenticate("1234");
            var p = db.productData().products(true).getFirst();
            var cart = List.of(new CartItem(p, 1, List.of()));
            var amount = java.math.BigDecimal.valueOf(cart.getFirst().total()).setScale(2);
            var half =
                    amount.divide(java.math.BigDecimal.valueOf(2), 2, java.math.RoundingMode.DOWN);
            var payments =
                    List.of(
                            new CheckoutData.SalePayment(
                                    "CASH", "USD", half, half, java.math.BigDecimal.valueOf(90000)),
                            new CheckoutData.SalePayment(
                                    "CARD",
                                    "USD",
                                    amount.subtract(half),
                                    amount.subtract(half),
                                    java.math.BigDecimal.valueOf(90000)));
            int id = db.checkoutData().completeSale(user, null, cart, null, payments, 0, null);
            double before = db.registers().summary(db.registers().active().number()).cashUsd();
            new OrderReversalStore(db).reverse(id, true, true, "Original methods", user);
            double after = db.registers().summary(db.registers().active().number()).cashUsd();
            require(
                    Math.abs(before - after - half.doubleValue()) < .00001,
                    "Cash refund allocation");
            require(
                    db.productData().productDetails(p.id()).stock() == p.stock(),
                    "Restock quantity");
            boolean rejected = false;
            try {
                new OrderReversalStore(db).reverse(id, true, true, "Cash", user);
            } catch (IllegalStateException e) {
                rejected = true;
            }
            require(rejected, "Duplicate reversal");
            require(
                    db.productData().productDetails(p.id()).stock() == p.stock(),
                    "Duplicate stock restoration");
            int voidId = db.checkoutData().completeSale(user, null, cart, null, payments, 0, null);
            before = db.registers().summary(db.registers().active().number()).cashUsd();
            new OrderReversalStore(db).reverse(voidId, false, false, "Card", user);
            require(
                    Math.abs(
                                    db.registers()
                                                    .summary(db.registers().active().number())
                                                    .cashUsd()
                                            - before)
                            < .00001,
                    "Card void must not deduct cash");
            require(
                    db.productData().productDetails(p.id()).stock() == p.stock() - 1,
                    "No-restock void");
            var exactLbp = new java.math.BigDecimal("200000");
            var rate = new java.math.BigDecimal("90000");
            var base = exactLbp.divide(rate, 12, java.math.RoundingMode.HALF_UP);
            var due = new java.math.BigDecimal("2.00");
            require(
                    base.subtract(due)
                                    .multiply(rate)
                                    .setScale(0, java.math.RoundingMode.HALF_UP)
                                    .intValueExact()
                            == 20000,
                    "LBP change");
            rejected = false;
            try {
                db.productData().validateStock(List.of(new CartItem(p, p.stock() + 1, List.of())));
            } catch (IllegalArgumentException e) {
                rejected = true;
            }
            require(rejected, "Overselling");
            rejected = false;
            try {
                db.settings().saveSetting("opening_cash", "-1");
            } catch (IllegalArgumentException e) {
                rejected = true;
            }
            require(rejected, "Negative opening");
            db.settings().saveSetting("opening_cash", "0");
            db.registers().close(user);
            require(db.registers().closedRegisters().size() == 1, "Previous register");
            System.out.println(
                    "PASS: mixed refund, restock, duplicate reversal, stock and opening validation,"
                            + " previous registers");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
