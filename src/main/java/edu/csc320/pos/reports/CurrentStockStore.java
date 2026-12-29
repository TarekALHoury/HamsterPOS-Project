package edu.csc320.pos.reports;

import edu.csc320.pos.database.Database;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

/** Stock levels, limits and history for the Current stock report. */
public final class CurrentStockStore {
    /** A product's stock settings. */
    public record Row(
            int id,
            String name,
            double price,
            int quantity,
            int min,
            Integer max,
            String oversell,
            boolean tracked) {
        /** Below the minimum. */
        public boolean low() {
            return tracked && quantity < min;
        }

        /** Above the maximum. */
        public boolean over() {
            return tracked && max != null && quantity > max;
        }
    }

    /** One stock change. */
    public record Movement(String when, int change, String reason) {}

    private final Database db;

    /** Works on the shared database connection. */
    public CurrentStockStore(Database db) {
        this.db = db;
    }

    /** All active products with their stock. */
    public List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        try (var s = db.connection().createStatement();
                var r =
                        s.executeQuery(
                                "SELECT"
                                    + " id,name,price,stock,low_stock_at,max_stock,oversell,track_stock"
                                    + " FROM products WHERE active=1 ORDER BY name")) {
            while (r.next()) {
                int max = r.getInt(6);
                boolean noMax = r.wasNull();
                rows.add(
                        new Row(
                                r.getInt(1),
                                r.getString(2),
                                r.getDouble(3),
                                r.getInt(4),
                                r.getInt(5),
                                noMax ? null : max,
                                r.getString(7),
                                r.getBoolean(8)));
            }
            return rows;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load stock.", e);
        }
    }

    /** Saves the edited rows together and records quantity changes. */
    public void save(List<Row> edited) {
        for (Row row : edited) {
            if (row.min() < 0)
                throw new IllegalArgumentException(row.name() + ": Min cannot be negative.");
            if (row.max() != null && row.max() < row.min())
                throw new IllegalArgumentException(row.name() + ": Max cannot be below Min.");
            if (!List.of("DEFAULT", "ALLOW", "BLOCK").contains(row.oversell()))
                throw new IllegalArgumentException("Choose an oversell rule.");
        }
        Connection c = db.connection();
        try {
            c.setAutoCommit(false);
            for (Row row : edited) {
                int current;
                try (var p = c.prepareStatement("SELECT stock FROM products WHERE id=?")) {
                    p.setInt(1, row.id());
                    try (var r = p.executeQuery()) {
                        if (!r.next())
                            throw new IllegalArgumentException(row.name() + " no longer exists.");
                        current = r.getInt(1);
                    }
                }
                if (row.quantity() < 0 && row.quantity() != current)
                    throw new IllegalArgumentException(
                            row.name() + ": Quantity cannot be negative.");
                try (var p =
                        c.prepareStatement(
                                "UPDATE products SET stock=?,low_stock_at=?,max_stock=?,oversell=?"
                                        + " WHERE id=?")) {
                    p.setInt(1, row.quantity());
                    p.setInt(2, row.min());
                    p.setObject(3, row.max());
                    p.setString(4, row.oversell());
                    p.setInt(5, row.id());
                    p.executeUpdate();
                }
                if (row.quantity() != current)
                    try (var p =
                            c.prepareStatement(
                                    "INSERT INTO"
                                        + " inventory_movements(product_id,change_amount,reason,created_at)"
                                        + " VALUES(?,?,?,?)")) {
                        p.setInt(1, row.id());
                        p.setInt(2, row.quantity() - current);
                        p.setString(3, "Manual adjustment");
                        p.setString(4, LocalDateTime.now().withNano(0).toString());
                        p.executeUpdate();
                    }
            }
            c.commit();
        } catch (SQLException e) {
            rollback(c);
            throw new IllegalStateException("Could not save stock: " + e.getMessage(), e);
        } catch (RuntimeException e) {
            rollback(c);
            throw e;
        } finally {
            try {
                c.setAutoCommit(true);
            } catch (SQLException ignored) {
            }
        }
    }

    /** Undoes the transaction. */
    private void rollback(Connection c) {
        try {
            c.rollback();
        } catch (SQLException ignored) {
        }
    }

    /** Stock changes of one product. */
    public List<Movement> history(int productId) {
        List<Movement> history = new ArrayList<>();
        try (var p =
                db.connection()
                        .prepareStatement(
                                "SELECT created_at,change_amount,reason FROM inventory_movements"
                                        + " WHERE product_id=? ORDER BY id DESC")) {
            p.setInt(1, productId);
            try (var r = p.executeQuery()) {
                while (r.next()) {
                    String when = r.getString(1).replace('T', ' ');
                    history.add(
                            new Movement(
                                    when.length() > 16 ? when.substring(0, 16) : when,
                                    r.getInt(2),
                                    r.getString(3)));
                }
            }
            return history;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load stock history.", e);
        }
    }
}
