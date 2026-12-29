package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.common.CashPayout;

import java.sql.*;
import java.util.*;

/** Taking payment: turns an order into a completed sale. */
public final class CheckoutData {
    private final Database db;

    /** Works on the shared database connection. */
    public CheckoutData(Database db) {
        this.db = db;
    }

    /** Short form of cash payment, used by tests. */
    public int completeSale(
            User user,
            DiningTable table,
            List<CartItem> cart,
            Integer orderId,
            double received,
            double orderDiscount,
            Integer customerId) {
        return completeSale(
                user, table, cart, orderId, received, orderDiscount, customerId, "CASH");
    }

    /**
     * Single-method payment (all cash or all card). Used by tests; the Pay screen uses the version
     * with a payment list.
     */
    public int completeSale(
            User user,
            DiningTable table,
            List<CartItem> cart,
            Integer orderId,
            double received,
            double orderDiscount,
            Integer customerId,
            String method) {
        db.productData().validateStock(cart);
        if (!"CASH".equals(method) && !"CARD".equals(method))
            throw new IllegalArgumentException("Choose Cash or Card.");
        if (cart.isEmpty()) throw new IllegalArgumentException("The order is empty.");
        if (!Double.isFinite(received) || received < 0)
            throw new IllegalArgumentException("Enter a valid received amount.");
        if (orderId != null
                && db.scalar("SELECT COUNT(*) FROM orders WHERE status='OPEN' AND id=" + orderId)
                        != 1) throw new IllegalStateException("This order is already completed.");
        double subtotal = db.orderData().subtotal(cart),
                discount =
                        Math.min(
                                Math.max(0, orderDiscount),
                                Math.max(0, subtotal - db.orderData().itemDiscounts(cart))),
                total = Math.max(0, subtotal - db.orderData().itemDiscounts(cart) - discount);
        if ("CARD".equals(method)) received = total;
        if (received + 0.0001 < total)
            throw new IllegalArgumentException("Amount received is less than the total.");
        try {
            db.connection().setAutoCommit(false);
            int id = orderId == null ? db.orderData().insertOrder(user, table) : orderId;
            if (orderId != null) db.execute("DELETE FROM order_items WHERE order_id=?", id);
            db.orderData().insertLines(id, cart);
            db.execute(
                    "UPDATE orders SET"
                        + " subtotal=?,discount=?,total=?,customer_id=?,amount_received=?,payment_method=?,payment_amount=?,change_amount=?,completed_at=?,status='COMPLETED',register_id=?"
                        + " WHERE id=?",
                    subtotal,
                    discount,
                    total,
                    customerId,
                    method.equals("CASH") ? received : null,
                    method,
                    total,
                    method.equals("CASH") ? Math.max(0, received - total) : 0,
                    db.now(),
                    db.registers().activeId(),
                    id);
            for (CartItem i : cart)
                if (i.product().trackStock()) {
                    db.execute(
                            "UPDATE products SET stock=stock-? WHERE id=?",
                            i.quantity(),
                            i.product().id());
                    db.execute(
                            "INSERT INTO"
                                + " inventory_movements(product_id,change_amount,reason,created_at)"
                                + " VALUES(?,?,?,?)",
                            i.product().id(),
                            -i.quantity(),
                            "Sale #" + id,
                            db.now());
                }
            if (table != null)
                db.execute(
                        "UPDATE dining_tables SET occupied=0,open_order_id=NULL WHERE id=?",
                        table.id());
            db.connection().commit();
            return id;
        } catch (Exception e) {
            db.rollback();
            throw db.failure(e);
        } finally {
            db.autoCommit();
        }
    }

    /** One payment on a sale: cash or card, USD or LBP, with the exchange rate used. */
    public record SalePayment(
            String method,
            String currency,
            java.math.BigDecimal amount,
            java.math.BigDecimal baseAmount,
            java.math.BigDecimal exchangeRate) {}

    /** The payments recorded for an order. */
    public List<SalePayment> salePayments(int orderId) {
        List<SalePayment> payments = new ArrayList<>();
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT method,currency,amount,base_amount,exchange_rate FROM"
                                        + " sale_payments WHERE order_id=? ORDER BY id")) {
            p.setInt(1, orderId);
            try (ResultSet r = p.executeQuery()) {
                while (r.next())
                    payments.add(
                            new SalePayment(
                                    r.getString(1),
                                    r.getString(2),
                                    new java.math.BigDecimal(r.getString(3)),
                                    new java.math.BigDecimal(r.getString(4)),
                                    new java.math.BigDecimal(r.getString(5))));
            }
            return payments;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Saves a sale without recording which currency the change was given in. */
    public int completeSale(
            User user,
            DiningTable table,
            List<CartItem> cart,
            Integer orderId,
            List<SalePayment> payments,
            double orderDiscount,
            Integer customerId) {
        return completeSale(
                user, table, cart, orderId, payments, orderDiscount, customerId, (CashPayout) null);
    }

    /**
     * Used by the Pay screen. Checks the payments cover the total, saves the sale, takes the stock
     * and frees the table, all in one transaction so it either fully happens or not at all.
     */
    public int completeSale(
            User user,
            DiningTable table,
            List<CartItem> cart,
            Integer orderId,
            List<SalePayment> payments,
            double orderDiscount,
            Integer customerId,
            CashPayout changeGiven) {
        db.productData().validateStock(cart);
        if (cart.isEmpty() || payments.isEmpty())
            throw new IllegalArgumentException("Add a payment to complete the sale.");
        if (orderId != null
                && db.scalar("SELECT COUNT(*) FROM orders WHERE status='OPEN' AND id=" + orderId)
                        != 1) throw new IllegalStateException("This order is already completed.");
        double subtotal = db.orderData().subtotal(cart),
                discount =
                        Math.min(
                                Math.max(0, orderDiscount),
                                Math.max(0, subtotal - db.orderData().itemDiscounts(cart))),
                total = Math.max(0, subtotal - db.orderData().itemDiscounts(cart) - discount);
        java.math.BigDecimal
                due =
                        java.math.BigDecimal.valueOf(total)
                                .setScale(2, java.math.RoundingMode.HALF_UP),
                paid = java.math.BigDecimal.ZERO,
                cash = java.math.BigDecimal.ZERO;
        for (SalePayment payment : payments) {
            if (!List.of("CASH", "CARD").contains(payment.method())
                    || !List.of("USD", "LBP").contains(payment.currency())
                    || payment.amount() == null
                    || payment.baseAmount() == null
                    || payment.exchangeRate() == null
                    || payment.amount().signum() <= 0
                    || payment.baseAmount().signum() <= 0
                    || payment.exchangeRate().signum() <= 0)
                throw new IllegalArgumentException("Invalid payment.");
            java.math.BigDecimal expected =
                    payment.currency().equals("USD")
                            ? payment.amount()
                            : payment.amount()
                                    .divide(
                                            payment.exchangeRate(),
                                            payment.baseAmount().scale() == 2 ? 2 : 12,
                                            java.math.RoundingMode.HALF_UP);
            if (expected.compareTo(payment.baseAmount()) != 0)
                throw new IllegalArgumentException(
                        "Payment conversion does not match its exchange rate.");
            paid = paid.add(payment.baseAmount());
            if (payment.method().equals("CASH")) cash = cash.add(payment.baseAmount());
        }
        // Money checks use BigDecimal, which does not have the rounding errors of double.
        if (paid.compareTo(due) < 0)
            throw new IllegalArgumentException("Payments do not cover the total.");
        if (paid.compareTo(due) > 0 && cash.signum() == 0)
            throw new IllegalArgumentException("Card payments cannot create cash change.");
        try {
            db.connection().setAutoCommit(false);
            int id = orderId == null ? db.orderData().insertOrder(user, table) : orderId;
            if (orderId != null) db.execute("DELETE FROM order_items WHERE order_id=?", id);
            db.orderData().insertLines(id, cart);
            String method =
                    payments.stream().allMatch(p -> p.method().equals(payments.get(0).method()))
                            ? payments.get(0).method()
                            : "MIXED";
            db.execute(
                    "UPDATE orders SET"
                        + " subtotal=?,discount=?,total=?,customer_id=?,amount_received=?,payment_method=?,payment_amount=?,change_amount=?,completed_at=?,status='COMPLETED',register_id=?"
                        + " WHERE id=?",
                    subtotal,
                    discount,
                    total,
                    customerId,
                    cash.signum() > 0 ? cash.doubleValue() : null,
                    method,
                    due.doubleValue(),
                    paid.subtract(due).doubleValue(),
                    db.now(),
                    db.registers().activeId(),
                    id);
            try (PreparedStatement p =
                    db.connection()
                            .prepareStatement(
                                    "INSERT INTO"
                                        + " sale_payments(order_id,method,currency,amount,base_amount,exchange_rate)"
                                        + " VALUES(?,?,?,?,?,?)")) {
                for (SalePayment payment : payments) {
                    p.setInt(1, id);
                    p.setString(2, payment.method());
                    p.setString(3, payment.currency());
                    p.setString(4, payment.amount().toPlainString());
                    p.setString(5, payment.baseAmount().toPlainString());
                    p.setString(6, payment.exchangeRate().toPlainString());
                    p.addBatch();
                }
                p.executeBatch();
            }
            if (changeGiven != null)
                db.payoutData()
                        .record(
                                id,
                                PayoutData.Kind.CHANGE,
                                changeGiven,
                                paid.subtract(due),
                                payments.get(0).exchangeRate());
            for (CartItem i : cart)
                if (i.product().trackStock()) {
                    db.execute(
                            "UPDATE products SET stock=stock-? WHERE id=?",
                            i.quantity(),
                            i.product().id());
                    db.execute(
                            "INSERT INTO"
                                + " inventory_movements(product_id,change_amount,reason,created_at)"
                                + " VALUES(?,?,?,?)",
                            i.product().id(),
                            -i.quantity(),
                            "Sale #" + id,
                            db.now());
                }
            if (table != null)
                db.execute(
                        "UPDATE dining_tables SET occupied=0,open_order_id=NULL WHERE id=?",
                        table.id());
            db.connection().commit();
            return id;
        } catch (Exception e) {
            db.rollback();
            throw db.failure(e);
        } finally {
            db.autoCommit();
        }
    }
}
