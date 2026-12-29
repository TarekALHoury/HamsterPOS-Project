package edu.csc320.pos.maintenance;

import edu.csc320.pos.common.Models;
import edu.csc320.pos.common.ReportDateFilter;
import edu.csc320.pos.database.Database;

import java.sql.*;
import java.util.*;

/** Users, roles, floors, tables, cancel reasons and the per-user reports behind Maintenance. */
public final class MaintenanceStore {
    /** A user in the list. */
    public record Account(int id, String name, String role, boolean active) {}

    /** A floor and how many tables it has. */
    public record Floor(String name, int tables) {}

    /** A table and its place on the floor plan. */
    public record Table(
            int id, String floor, String name, int seats, boolean occupied, Integer x, Integer y) {}

    /** A cancel reason. */
    public record Reason(int id, String text) {}

    /** Sales of one user. */
    public record UserSales(String user, int sales, double total) {
        /** Average sale. */
        public double average() {
            return sales == 0 ? 0 : total / sales;
        }
    }

    /** One refund, void or removed item. */
    public record VoidEntry(
            String when, String user, String type, String item, Double amount, String details) {}

    /** Money taken by one user. */
    public record UserPayments(String user, double cash, double card) {
        /** Cash plus card. */
        public double total() {
            return cash + card;
        }
    }

    private final Database db;

    /** Works on the shared database connection. */
    public MaintenanceStore(Database db) {
        this.db = db;
    }

    /** All users, active first. */
    public List<Account> users() {
        return query(
                "SELECT id,name,role,active FROM users ORDER BY active DESC,name",
                r -> new Account(r.getInt(1), r.getString(2), r.getString(3), r.getBoolean(4)));
    }

    /** Removes a user but keeps their history. */
    public void deactivate(int id, Models.User current) {
        if (current != null && current.id() == id)
            throw new IllegalArgumentException(
                    "You cannot remove the account you are signed in with.");
        if (number("SELECT COUNT(*) FROM users WHERE active=1 AND role='Admin' AND id<>?", id) == 0)
            throw new IllegalArgumentException("Keep at least one Admin.");
        update("UPDATE users SET active=0 WHERE id=?", id);
    }

    /** Floors with table counts. */
    public List<Floor> floorList() {
        return query(
                "SELECT f.name,COUNT(t.id) FROM floors f LEFT JOIN dining_tables t ON"
                        + " t.floor=f.name AND t.active=1 GROUP BY f.name ORDER BY f.name",
                r -> new Floor(r.getString(1), r.getInt(2)));
    }

    /** Creates a floor. */
    public void addFloor(String name) {
        String floor = required(name, "Floor name");
        if (number("SELECT COUNT(*) FROM floors WHERE lower(name)=lower(?)", floor) > 0)
            throw new IllegalArgumentException("That floor already exists.");
        update("INSERT INTO floors(name) VALUES(?)", floor);
    }

    /** Renames a floor and moves its tables with it. */
    public void renameFloor(String old, String name) {
        String floor = required(name, "Floor name");
        if (number("SELECT COUNT(*) FROM floors WHERE lower(name)=lower(?) AND name<>?", floor, old)
                > 0) throw new IllegalArgumentException("That floor already exists.");
        transaction(
                () -> {
                    update("UPDATE floors SET name=? WHERE name=?", floor, old);
                    update("UPDATE dining_tables SET floor=? WHERE floor=?", floor, old);
                });
    }

    /** Deletes an empty floor. */
    public void deleteFloor(String name) {
        if (number("SELECT COUNT(*) FROM dining_tables WHERE active=1 AND floor=?", name) > 0)
            throw new IllegalArgumentException("Move or delete this floor's tables first.");
        update("DELETE FROM floors WHERE name=?", name);
    }

    /** All tables in number order. */
    public List<Table> tables() {
        return query(
                "SELECT id,floor,name,seats,occupied,pos_x,pos_y FROM dining_tables WHERE active=1"
                        + " ORDER BY floor,CAST(replace(name,'Table ','') AS INTEGER),id",
                r -> {
                    int x = r.getInt(6);
                    boolean unplaced = r.wasNull();
                    int y = r.getInt(7);
                    unplaced |= r.wasNull();
                    return new Table(
                            r.getInt(1),
                            r.getString(2),
                            r.getString(3),
                            r.getInt(4),
                            r.getBoolean(5),
                            unplaced ? null : x,
                            unplaced ? null : y);
                });
    }

    /** Adds (id 0) or updates a table. */
    public void saveTable(int id, String floor, String name, int seats) {
        if (floor == null || floor.isBlank()) throw new IllegalArgumentException("Choose a floor.");
        String table = required(name, "Table name");
        if (seats < 1) throw new IllegalArgumentException("Seats must be at least 1.");
        if (number(
                        "SELECT COUNT(*) FROM dining_tables WHERE active=1 AND floor=? AND"
                                + " lower(name)=lower(?) AND id<>?",
                        floor,
                        table,
                        id)
                > 0)
            throw new IllegalArgumentException("That floor already has a table with this name.");
        if (id == 0)
            update(
                    "INSERT INTO dining_tables(floor,name,seats) VALUES(?,?,?)",
                    floor,
                    table,
                    seats);
        else
            update(
                    "UPDATE dining_tables SET pos_x=CASE WHEN floor=? THEN pos_x END,pos_y=CASE"
                            + " WHEN floor=? THEN pos_y END,floor=?,name=?,seats=? WHERE id=?",
                    floor,
                    floor,
                    floor,
                    table,
                    seats,
                    id);
    }

    /** Adds several numbered tables at once. */
    public void addTables(String floor, int count, int seats, int firstNumber) {
        if (count < 1 || count > 50)
            throw new IllegalArgumentException("Add between 1 and 50 tables at a time.");
        transaction(
                () -> {
                    for (int i = 0; i < count; i++)
                        saveTable(0, floor, "Table " + (firstNumber + i), seats);
                });
    }

    /** Saves where a table sits. */
    public void setPosition(int id, Integer x, Integer y) {
        update("UPDATE dining_tables SET pos_x=?,pos_y=? WHERE id=?", x, y, id);
    }

    /** Hides a table, so old tickets keep its name. */
    public void deleteTable(int id) {
        if (number("SELECT COUNT(*) FROM dining_tables WHERE id=? AND occupied=1", id) > 0)
            throw new IllegalArgumentException(
                    "This table has an open order. Finish or cancel it first.");
        update("UPDATE dining_tables SET active=0 WHERE id=?", id);
    }

    /** Cancel reasons. */
    public List<Reason> reasons() {
        return query(
                "SELECT id,name FROM cancel_reasons WHERE active=1 ORDER BY name",
                r -> new Reason(r.getInt(1), r.getString(2)));
    }

    /** Adds or renames a reason. */
    public void saveReason(int id, String text) {
        String reason = required(text, "Reason");
        if (number(
                        "SELECT COUNT(*) FROM cancel_reasons WHERE active=1 AND"
                                + " lower(name)=lower(?) AND id<>?",
                        reason,
                        id)
                > 0) throw new IllegalArgumentException("That reason already exists.");
        if (id == 0) update("INSERT INTO cancel_reasons(name) VALUES(?)", reason);
        else update("UPDATE cancel_reasons SET name=? WHERE id=?", reason, id);
    }

    /** Hides a reason. */
    public void deleteReason(int id) {
        update("UPDATE cancel_reasons SET active=0 WHERE id=?", id);
    }

    /** Completed sales per user. */
    public List<UserSales> salesByUser(ReportDateFilter.Period period) {
        return query(
                "SELECT COALESCE(u.name,'Not recorded'),COUNT(*),SUM(o.total) FROM orders o LEFT"
                        + " JOIN users u ON u.id=o.user_id WHERE o.status='COMPLETED' AND "
                        + period.sql("o.completed_at")
                        + " GROUP BY o.user_id ORDER BY 3 DESC",
                r -> new UserSales(r.getString(1), r.getInt(2), r.getDouble(3)));
    }

    /** Refunds, voids and removed items. */
    public List<VoidEntry> voidsByUser(ReportDateFilter.Period period) {
        String sql =
                "SELECT v.created_at,COALESCE(u.name,ru.name,'Not recorded'),CASE v.kind WHEN"
                    + " 'REFUND' THEN 'Refund' ELSE 'Void' END,'Order"
                    + " #'||v.order_id,o.total,COALESCE(v.reason,'') FROM order_reversals v JOIN"
                    + " orders o ON o.id=v.order_id LEFT JOIN users u ON u.id=v.user_id LEFT JOIN"
                    + " refunds f ON f.order_id=v.order_id LEFT JOIN users ru ON ru.id=f.user_id"
                    + " WHERE "
                        + period.sql("v.created_at")
                        + " UNION ALL SELECT l.created_at,COALESCE(u.name,'Not recorded'),'Item"
                        + " change',COALESCE(p.name,'Deleted product'),NULL,l.action FROM"
                        + " ticket_line_voids l LEFT JOIN users u ON u.id=l.user_id LEFT JOIN"
                        + " products p ON p.id=l.product_id WHERE "
                        + period.sql("l.created_at")
                        + " ORDER BY 1 DESC";
        return query(
                sql,
                r -> {
                    double amount = r.getDouble(5);
                    boolean none = r.wasNull();
                    String when = r.getString(1).replace('T', ' ');
                    return new VoidEntry(
                            when.length() > 16 ? when.substring(0, 16) : when,
                            r.getString(2),
                            r.getString(3),
                            r.getString(4),
                            none ? null : amount,
                            r.getString(6));
                });
    }

    /** Cash and card totals per user. */
    public List<UserPayments> paymentsByUser(ReportDateFilter.Period period) {
        String sql =
                "SELECT COALESCE(u.name,'Not recorded'),o.total,o.payment_method,(SELECT COUNT(*)"
                        + " FROM sale_payments WHERE order_id=o.id),(SELECT"
                        + " COALESCE(SUM(CAST(base_amount AS REAL)),0) FROM sale_payments WHERE"
                        + " order_id=o.id AND method='CARD') FROM orders o LEFT JOIN users u ON"
                        + " u.id=o.user_id WHERE o.status='COMPLETED' AND "
                        + period.sql("o.completed_at");
        Map<String, double[]> totals = new TreeMap<>();
        query(
                sql,
                r -> {
                    double total = r.getDouble(2),
                            card =
                                    r.getInt(4) > 0
                                            ? Math.min(total, r.getDouble(5))
                                            : "CARD".equals(r.getString(3)) ? total : 0;
                    double[] sums = totals.computeIfAbsent(r.getString(1), k -> new double[2]);
                    sums[0] += total - card;
                    sums[1] += card;
                    return null;
                });
        return totals.entrySet().stream()
                .map(e -> new UserPayments(e.getKey(), e.getValue()[0], e.getValue()[1]))
                .toList();
    }

    /** Turns a database row into an object. */
    private interface Mapper<T> {
        /** Reads one row. */
        T map(ResultSet r) throws SQLException;
    }

    /** Runs a query and collects the objects. */
    private <T> List<T> query(String sql, Mapper<T> mapper) {
        List<T> out = new ArrayList<>();
        try (var s = db.connection().createStatement();
                var r = s.executeQuery(sql)) {
            while (r.next()) out.add(mapper.map(r));
            return out;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load: " + e.getMessage(), e);
        }
    }

    /** A statement with its ? values filled in. */
    private PreparedStatement prepare(String sql, Object... values) throws SQLException {
        var p = db.connection().prepareStatement(sql);
        for (int i = 0; i < values.length; i++) p.setObject(i + 1, values[i]);
        return p;
    }

    /** A query that returns one number. */
    private int number(String sql, Object... values) {
        try (var p = prepare(sql, values);
                var r = p.executeQuery()) {
            return r.next() ? r.getInt(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    /** Runs an SQL change. */
    private void update(String sql, Object... values) {
        try (var p = prepare(sql, values)) {
            p.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Could not save: " + e.getMessage(), e);
        }
    }

    /** Runs several changes so they all succeed or all fail. */
    private void transaction(Runnable work) {
        Connection c = db.connection();
        try {
            c.setAutoCommit(false);
            try {
                work.run();
                c.commit();
            } catch (RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not save: " + e.getMessage(), e);
        }
    }

    /** Rejects an empty value. */
    private static String required(String value, String label) {
        if (value == null || value.isBlank())
            throw new IllegalArgumentException(label + " is required.");
        return value.trim();
    }
}
