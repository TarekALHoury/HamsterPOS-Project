package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

/** Paid tickets: history, receipts, corrections, refunds and voids. */
public final class HistoryData {
    private final Database db;

    /** Works on the shared database connection. */
    public HistoryData(Database db) {
        this.db = db;
    }

    /** The current items of a paid ticket, using the latest correction if it was edited. */
    public List<CartItem> ticketCart(int orderId) {
        int revision = latestTicketRevision(orderId);
        return revision == 0
                ? db.orderData().loadCart(orderId)
                : db.orderData()
                        .cartLines(
                                "SELECT"
                                    + " oi.*,p.category_id,p.price,p.stock,p.low_stock_at,p.active,p.track_stock"
                                    + " FROM ticket_revision_lines oi JOIN products p ON"
                                    + " p.id=oi.product_id WHERE revision_id=?",
                                revision);
    }

    /** Id of the newest correction of a ticket, or 0 if never edited. */
    private int latestTicketRevision(int orderId) {
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT COALESCE(MAX(id),0) FROM ticket_revisions WHERE"
                                        + " order_id=?")) {
            p.setInt(1, orderId);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getInt(1) : 0;
            }
        } catch (Exception ex) {
            throw db.failure(ex);
        }
    }

    /** Paid, refunded and voided tickets for Order History, filtered by the search text. */
    public List<SaleSummary> sales(String search) {
        List<SaleSummary> out = new ArrayList<>();
        String q = "%" + search.toLowerCase() + "%";
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT o.id,o.completed_at,u.name cashier,COALESCE(t.name,'Fast"
                                    + " Sale') table_name,COALESCE(c.name,'')"
                                    + " customer,o.total,o.status,COALESCE(t.floor,'') floor FROM"
                                    + " orders o JOIN users u ON u.id=o.user_id LEFT JOIN"
                                    + " dining_tables t ON t.id=o.table_id LEFT JOIN customers c ON"
                                    + " c.id=o.customer_id WHERE o.status<>'OPEN' AND (CAST(o.id AS"
                                    + " TEXT) LIKE ? OR lower(COALESCE(t.name,'')) LIKE ? OR"
                                    + " lower(COALESCE(c.name,'')) LIKE ?) ORDER BY o.id DESC")) {
            p.setString(1, q);
            p.setString(2, q);
            p.setString(3, q);
            try (ResultSet r = p.executeQuery()) {
                while (r.next())
                    out.add(
                            new SaleSummary(
                                    r.getInt(1),
                                    LocalDateTime.parse(r.getString(2), Database.TIME),
                                    r.getString(3),
                                    r.getString(4),
                                    r.getString(5),
                                    r.getDouble(6),
                                    r.getString(7),
                                    r.getString(8)));
            }
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** The money figures printed on a receipt. */
    public record ReceiptTotals(
            double subtotal,
            double discount,
            String method,
            Double received,
            Double paymentAmount,
            Double change) {}

    /** Totals for one receipt, taking corrections into account. */
    public ReceiptTotals receiptTotals(int orderId) {
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT"
                                    + " subtotal,discount,payment_method,amount_received,payment_amount,change_amount"
                                    + " FROM orders WHERE id=?")) {
            p.setInt(1, orderId);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next())
                    throw new IllegalArgumentException("This order is no longer available.");
                double subtotal = r.getDouble(1), discount = r.getDouble(2);
                try (PreparedStatement revision =
                        db.connection()
                                .prepareStatement(
                                        "SELECT corrected_subtotal,corrected_discount FROM"
                                            + " ticket_revisions WHERE order_id=? ORDER BY id DESC"
                                            + " LIMIT 1")) {
                    revision.setInt(1, orderId);
                    try (ResultSet current = revision.executeQuery()) {
                        if (current.next()) {
                            subtotal = current.getDouble(1);
                            discount = current.getDouble(2);
                        }
                    }
                }
                return new ReceiptTotals(
                        subtotal,
                        discount,
                        r.getString(3),
                        nullableAmount(r, 4),
                        nullableAmount(r, 5),
                        nullableAmount(r, 6));
            }
        } catch (SQLException e) {
            throw db.failure(e);
        }
    }

    /** Reads a number column that may be empty. */
    private Double nullableAmount(ResultSet r, int column) throws SQLException {
        double value = r.getDouble(column);
        return r.wasNull() ? null : value;
    }

    /** The lines shown on a receipt. */
    public List<SaleLine> saleLines(int orderId) {
        List<SaleLine> out = new ArrayList<>();
        int revision = latestTicketRevision(orderId);
        String sql =
                revision == 0
                        ? "SELECT product_name,quantity,unit_price,options,discount FROM"
                                + " order_items WHERE order_id=?"
                        : "SELECT product_name,quantity,unit_price,options,discount FROM"
                                + " ticket_revision_lines WHERE revision_id=?";
        try (PreparedStatement p = db.connection().prepareStatement(sql)) {
            p.setInt(1, revision == 0 ? orderId : revision);
            try (ResultSet r = p.executeQuery()) {
                while (r.next())
                    out.add(
                            new SaleLine(
                                    r.getString(1),
                                    r.getInt(2),
                                    r.getDouble(3),
                                    r.getString(4),
                                    r.getDouble(5)));
            }
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /**
     * Saves an edit of a paid ticket as a new revision and adjusts stock. The original sale and
     * payment are never overwritten.
     */
    public void correctPaidTicket(
            int orderId, User editor, List<CartItem> corrected, double orderDiscount) {
        if (corrected.isEmpty())
            throw new IllegalArgumentException("A ticket needs at least one product.");
        if (editor == null) throw new IllegalStateException("Sign in before editing a ticket.");
        try {
            db.connection().setAutoCommit(false);
            double originalTotal;
            try (PreparedStatement p =
                    db.connection()
                            .prepareStatement("SELECT total,status FROM orders WHERE id=?")) {
                p.setInt(1, orderId);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next() || !"COMPLETED".equals(r.getString("status")))
                        throw new IllegalStateException("Only paid tickets can be edited.");
                    originalTotal = r.getDouble("total");
                }
            }
            double subtotal = db.orderData().subtotal(corrected),
                    itemDiscounts = db.orderData().itemDiscounts(corrected);
            if (!Double.isFinite(orderDiscount)
                    || orderDiscount < 0
                    || orderDiscount > subtotal - itemDiscounts + 0.0001)
                throw new IllegalArgumentException("Enter a valid order discount.");
            double revisedTotal = Math.max(0, subtotal - itemDiscounts - orderDiscount);
            if (Math.abs(revisedTotal - originalTotal) > 0.005)
                throw new IllegalArgumentException(
                        "The corrected total must match the paid amount. Refund the original and"
                                + " make a new sale for a price change.");
            int revisionId;
            try (PreparedStatement p =
                    db.connection()
                            .prepareStatement(
                                    "INSERT INTO"
                                        + " ticket_revisions(order_id,user_id,changed_at,corrected_subtotal,corrected_discount)"
                                        + " VALUES(?,?,?,?,?)",
                                    Statement.RETURN_GENERATED_KEYS)) {
                p.setInt(1, orderId);
                p.setInt(2, editor.id());
                p.setString(3, db.now());
                p.setDouble(4, subtotal);
                p.setDouble(5, orderDiscount);
                p.executeUpdate();
                try (ResultSet r = p.getGeneratedKeys()) {
                    if (!r.next())
                        throw new SQLException("Could not record the ticket correction.");
                    revisionId = r.getInt(1);
                }
            }
            try (PreparedStatement p =
                    db.connection()
                            .prepareStatement(
                                    "INSERT INTO"
                                        + " ticket_revision_lines(revision_id,product_id,product_name,quantity,unit_price,options,discount,option_prices,unit_cost)"
                                        + " VALUES(?,?,?,?,?,?,?,?,COALESCE((SELECT unit_cost FROM"
                                        + " order_items WHERE order_id=? AND product_id=? LIMIT"
                                        + " 1),(SELECT cost_price FROM products WHERE id=?)))")) {
                for (CartItem item : corrected) {
                    p.setInt(1, revisionId);
                    p.setInt(2, item.product().id());
                    p.setString(3, item.product().name());
                    p.setInt(4, item.quantity());
                    p.setDouble(5, item.unitPrice());
                    p.setString(6, item.optionText());
                    p.setDouble(7, item.discount());
                    p.setString(8, item.optionPrices());
                    p.setInt(9, orderId);
                    p.setInt(10, item.product().id());
                    p.setInt(11, item.product().id());
                    p.addBatch();
                }
                p.executeBatch();
            }
            Map<Integer, Integer> changes = new HashMap<>();
            int previousRevision = 0;
            try (PreparedStatement p =
                    db.connection()
                            .prepareStatement(
                                    "SELECT id FROM ticket_revisions WHERE order_id=? AND id<?"
                                            + " ORDER BY id DESC LIMIT 1")) {
                p.setInt(1, orderId);
                p.setInt(2, revisionId);
                try (ResultSet r = p.executeQuery()) {
                    if (r.next()) previousRevision = r.getInt(1);
                }
            }
            String previousSql =
                    previousRevision == 0
                            ? "SELECT oi.product_id,oi.quantity,p.track_stock FROM order_items oi"
                                    + " JOIN products p ON p.id=oi.product_id WHERE oi.order_id=?"
                            : "SELECT oi.product_id,oi.quantity,p.track_stock FROM"
                                    + " ticket_revision_lines oi JOIN products p ON"
                                    + " p.id=oi.product_id WHERE oi.revision_id=?";
            try (PreparedStatement p = db.connection().prepareStatement(previousSql)) {
                p.setInt(1, previousRevision == 0 ? orderId : previousRevision);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next())
                        if (r.getBoolean(3)) changes.merge(r.getInt(1), r.getInt(2), Integer::sum);
                }
            }
            for (CartItem item : corrected)
                if (item.product().trackStock())
                    changes.merge(item.product().id(), -item.quantity(), Integer::sum);
            for (var entry : changes.entrySet())
                if (entry.getValue() != 0) {
                    try (PreparedStatement p =
                            db.connection()
                                    .prepareStatement(
                                            "UPDATE products SET stock=stock+? WHERE id=? AND (?>=0"
                                                    + " OR stock+?>=0)")) {
                        p.setInt(1, entry.getValue());
                        p.setInt(2, entry.getKey());
                        p.setInt(
                                3,
                                db.productData().canOversell(entry.getKey())
                                        ? 0
                                        : entry.getValue());
                        p.setInt(4, entry.getValue());
                        if (p.executeUpdate() != 1)
                            throw new IllegalStateException(
                                    "Not enough stock to correct this ticket.");
                    }
                    db.execute(
                            "INSERT INTO"
                                + " inventory_movements(product_id,change_amount,reason,created_at)"
                                + " VALUES(?,?,?,?)",
                            entry.getKey(),
                            entry.getValue(),
                            "Ticket #" + orderId + " correction",
                            db.now());
                }
            db.connection().commit();
        } catch (Exception ex) {
            db.rollback();
            throw db.failure(ex);
        } finally {
            db.autoCommit();
        }
    }

    /** Refund without a user. Used by tests only. */
    public void refund(int orderId, String reason) {
        refund(orderId, reason, null);
    }

    /** Marks a sale refunded. The screens use OrderReversalStore instead. */
    public void refund(int orderId, String reason, User user) {
        try {
            db.connection().setAutoCommit(false);
            double amount;
            try (PreparedStatement p =
                    db.connection()
                            .prepareStatement("SELECT total,status FROM orders WHERE id=?")) {
                p.setInt(1, orderId);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next() || !r.getString("status").equals("COMPLETED"))
                        throw new IllegalStateException("Only completed sales can be refunded.");
                    amount = r.getDouble("total");
                }
            }
            db.execute(
                    "INSERT INTO refunds(order_id,amount,created_at,reason,register_id,user_id)"
                            + " VALUES(?,?,?,?,?,?)",
                    orderId,
                    amount,
                    db.now(),
                    reason,
                    db.registers().activeId(),
                    user == null ? null : user.id());
            db.execute("UPDATE orders SET status='REFUNDED' WHERE id=?", orderId);
            db.connection().commit();
        } catch (Exception e) {
            db.rollback();
            throw db.failure(e);
        } finally {
            db.autoCommit();
        }
    }

    /** Marks a sale voided. The screens use OrderReversalStore instead. */
    public void voidSale(int orderId) {
        db.execute("UPDATE orders SET status='VOIDED' WHERE id=? AND status='COMPLETED'", orderId);
    }

    /** Quantity and amount sold per product. */
    public List<ProductSales> productSales() {
        List<ProductSales> out = new ArrayList<>();
        try (Statement s = db.connection().createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT"
                                    + " oi.product_name,SUM(oi.quantity),SUM(oi.quantity*oi.unit_price-oi.discount)"
                                    + " FROM current_order_items oi JOIN orders o ON"
                                    + " o.id=oi.order_id WHERE o.status='COMPLETED' GROUP BY"
                                    + " oi.product_name ORDER BY 3 DESC")) {
            while (r.next()) out.add(new ProductSales(r.getString(1), r.getInt(2), r.getDouble(3)));
            return out;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }
}
