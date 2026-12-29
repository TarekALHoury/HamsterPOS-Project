package edu.csc320.pos.history;

import edu.csc320.pos.common.CashPayout;
import edu.csc320.pos.common.Models;
import edu.csc320.pos.database.Database;
import edu.csc320.pos.database.PayoutData;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.*;
import java.util.*;

/** Atomic, once-only payout and optional stock return for a paid ticket. */
public final class OrderReversalStore {
    private final Database db;

    /** Works on the shared database connection. */
    public OrderReversalStore(Database db) {
        this.db = db;
    }

    /** Refund or void without a reason. */
    public void reverse(int id, boolean refund, boolean restock, String method, Models.User user) {
        reverse(id, refund, restock, method, user, "");
    }

    /** How a refund is divided between cash and card, in USD. */
    public record Split(double cash, double card) {}

    /** Works out the cash and card parts for the chosen payout method. */
    public Split split(int id, String method) {
        if (!List.of("Original methods", "Cash", "Card").contains(method))
            throw new IllegalArgumentException("Choose a payout method.");
        double total, change;
        String original;
        try (var p =
                db.connection()
                        .prepareStatement(
                                "SELECT total,change_amount,payment_method FROM orders WHERE id=?"
                                        + " AND status='COMPLETED'")) {
            p.setInt(1, id);
            try (var r = p.executeQuery()) {
                if (!r.next())
                    throw new IllegalStateException("Only a completed order can be reversed once.");
                total = r.getDouble(1);
                change = r.getDouble(2);
                original = r.getString(3);
            }
        } catch (SQLException e) {
            throw db.failure(e);
        }
        if (method.equals("Cash")) return new Split(total, 0);
        if (method.equals("Card")) return new Split(0, total);
        var payments = db.checkoutData().salePayments(id);
        if (payments.isEmpty()) {
            if ("CARD".equals(original)) return new Split(0, total);
            if ("MIXED".equals(original))
                throw new IllegalStateException(
                        "Original split is unavailable; choose Cash or Card.");
            return new Split(total, 0);
        }
        double card =
                Math.min(
                        total,
                        payments.stream()
                                .filter(p -> p.method().equals("CARD"))
                                .mapToDouble(p -> p.baseAmount().doubleValue())
                                .sum());
        return new Split(total - card, card);
    }

    /** Refunds or voids without recording which currency was handed back. */
    public void reverse(
            int id,
            boolean refund,
            boolean restock,
            String method,
            Models.User user,
            String reason) {
        reverse(id, refund, restock, method, user, reason, null, null);
    }

    /**
     * Refunds or voids a paid ticket exactly once: records the money paid back, optionally returns
     * the stock and changes the status, all in one transaction. The handed-out cash must add up to
     * the cash part at the ticket's saved rate; fallbackRate is used only if none was saved.
     */
    public void reverse(
            int id,
            boolean refund,
            boolean restock,
            String method,
            Models.User user,
            String reason,
            CashPayout handedOut,
            BigDecimal fallbackRate) {
        Connection c = db.connection();
        try {
            c.setAutoCommit(false);
            Split split = split(id, method);
            double cash = split.cash(), card = split.card();
            double total = cash + card;
            if (handedOut != null) {
                BigDecimal saved = db.payoutData().savedRate(id);
                db.payoutData()
                        .record(
                                id,
                                PayoutData.Kind.REFUND,
                                handedOut,
                                BigDecimal.valueOf(cash).setScale(6, RoundingMode.HALF_UP),
                                saved != null ? saved : fallbackRate);
            }
            int register = db.registers().activeId();
            try (var p =
                    c.prepareStatement(
                            "INSERT INTO"
                                + " order_reversals(order_id,kind,register_id,cash,card,restocked,method,created_at,reason,user_id)"
                                + " VALUES(?,?,?,?,?,?,?,?,?,?)")) {
                p.setInt(1, id);
                p.setString(2, refund ? "REFUND" : "VOID");
                p.setInt(3, register);
                p.setDouble(4, cash);
                p.setDouble(5, card);
                p.setBoolean(6, restock);
                p.setString(7, method);
                p.setString(8, java.time.LocalDateTime.now().withNano(0).toString());
                p.setString(9, reason);
                p.setInt(10, user.id());
                p.executeUpdate();
            }
            if (refund)
                try (var p =
                        c.prepareStatement(
                                "INSERT INTO"
                                    + " refunds(order_id,amount,created_at,reason,register_id,user_id)"
                                    + " VALUES(?,?,datetime('now','localtime'),?,?,?)")) {
                    p.setInt(1, id);
                    p.setDouble(2, total);
                    p.setString(
                            3,
                            "Full refund · "
                                    + method
                                    + " · "
                                    + (restock ? "Restocked" : "No restock")
                                    + (reason.isBlank() ? "" : " · " + reason));
                    p.setInt(4, register);
                    p.setInt(5, user.id());
                    p.executeUpdate();
                }
            if (restock)
                for (var line : db.historyData().ticketCart(id))
                    if (line.product().trackStock()) {
                        try (var p =
                                c.prepareStatement(
                                        "UPDATE products SET stock=stock+? WHERE id=?")) {
                            p.setInt(1, line.quantity());
                            p.setInt(2, line.product().id());
                            p.executeUpdate();
                        }
                        try (var p =
                                c.prepareStatement(
                                        "INSERT INTO"
                                            + " inventory_movements(product_id,change_amount,reason,created_at)"
                                            + " VALUES(?,?,?,datetime('now','localtime'))")) {
                            p.setInt(1, line.product().id());
                            p.setInt(2, line.quantity());
                            p.setString(3, (refund ? "Refund" : "Void") + " #" + id + " restock");
                            p.executeUpdate();
                        }
                    }
            try (var p = c.prepareStatement("UPDATE orders SET status=? WHERE id=?")) {
                p.setString(1, refund ? "REFUNDED" : "VOIDED");
                p.setInt(2, id);
                p.executeUpdate();
            }
            c.commit();
        } catch (Exception ex) {
            try {
                c.rollback();
            } catch (SQLException ignored) {
            }
            throw new IllegalStateException("Reversal failed: " + ex.getMessage(), ex);
        } finally {
            try {
                c.setAutoCommit(true);
            } catch (SQLException ignored) {
            }
        }
    }
}
