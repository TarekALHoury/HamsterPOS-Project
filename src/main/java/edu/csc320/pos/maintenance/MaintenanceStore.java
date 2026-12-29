package edu.csc320.pos.maintenance;

import edu.csc320.pos.common.Models;
import edu.csc320.pos.common.ReportDateFilter;
import edu.csc320.pos.database.Database;

import java.sql.*;
import java.util.*;

/** Users, roles, floors, tables, cancel reasons and the per-user reports behind Maintenance. */
public final class MaintenanceStore {
    public record Account(int id, String name, String role, boolean active) {}

    public record Floor(String name, int tables) {}

    public record Table(
            int id, String floor, String name, int seats, boolean occupied, Integer x, Integer y) {}

    public record Reason(int id, String text) {}

    public record UserSales(String user, int sales, double total) {
        public double average() {
            return sales == 0 ? 0 : total / sales;
        }
    }

    public record VoidEntry(
            String when, String user, String type, String item, Double amount, String details) {}

    public record UserPayments(String user, double cash, double card) {
        public double total() {
            return cash + card;
        }
    }

    private final Database db;

    public MaintenanceStore(Database db) {
        this.db = db;
    }

    public List<Account> users() {
        return query(
                "SELECT id,name,role,active FROM users ORDER BY active DESC,name",
                r -> new Account(r.getInt(1), r.getString(2), r.getString(3), r.getBoolean(4)));
    }

    public void deactivate(int id, Models.User current) {
        if (current != null && current.id() == id)
            throw new IllegalArgumentException(
                    "You cannot remove the account you are signed in with.");
        if (number("SELECT COUNT(*) FROM users WHERE active=1 AND role='Admin' AND id<>?", id) == 0)
            throw new IllegalArgumentException("Keep at least one Admin.");
        update("UPDATE users SET active=0 WHERE id=?", id);
    }

    public List<Floor> floorList() {
        return query(
                "SELECT f.name,COUNT(t.id) FROM floors f LEFT JOIN dining_tables t ON"
                        + " t.floor=f.name AND t.active=1 GROUP BY f.name ORDER BY f.name",
                r -> new Floor(r.getString(1), r.getInt(2)));
    }

    public void addFloor(String name) {
        String floor = required(name, "Floor name");
        if (number("SELECT COUNT(*) FROM floors WHERE lower(name)=lower(?)", floor) > 0)
            throw new IllegalArgumentException("That floor already exists.");
        update("INSERT INTO floors(name) VALUES(?)", floor);
    }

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

    public void deleteFloor(String name) {
        if (number("SELECT COUNT(*) FROM dining_tables WHERE active=1 AND floor=?", name) > 0)
            throw new IllegalArgumentException("Move or delete this floor's tables first.");
        update("DELETE FROM floors WHERE name=?", name);
    }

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

    /** Creates the table when id is 0; moving it to another floor clears its position. */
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

    public void addTables(String floor, int count, int seats, int firstNumber) {
        if (count < 1 || count > 50)
            throw new IllegalArgumentException("Add between 1 and 50 tables at a time.");
        transaction(
                () -> {
                    for (int i = 0; i < count; i++)
                        saveTable(0, floor, "Table " + (firstNumber + i), seats);
                });
    }

    public void setPosition(int id, Integer x, Integer y) {
        update("UPDATE dining_tables SET pos_x=?,pos_y=? WHERE id=?", x, y, id);
    }

    /** Hidden rather than removed, so old tickets still show the table name. */
    public void deleteTable(int id) {
        if (number("SELECT COUNT(*) FROM dining_tables WHERE id=? AND occupied=1", id) > 0)
            throw new IllegalArgumentException(
                    "This table has an open order. Finish or cancel it first.");
        update("UPDATE dining_tables SET active=0 WHERE id=?", id);
    }

    public List<Reason> reasons() {
        return query(
                "SELECT id,name FROM cancel_reasons WHERE active=1 ORDER BY name",
                r -> new Reason(r.getInt(1), r.getString(2)));
    }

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

    public void deleteReason(int id) {
        update("UPDATE cancel_reasons SET active=0 WHERE id=?", id);
    }

    public List<UserSales> salesByUser(ReportDateFilter.Period period) {
        return query(
                "SELECT COALESCE(u.name,'Not recorded'),COUNT(*),SUM(o.total) FROM orders o LEFT"
                        + " JOIN users u ON u.id=o.user_id WHERE o.status='COMPLETED' AND "
                        + period.sql("o.completed_at")
                        + " GROUP BY o.user_id ORDER BY 3 DESC",
                r -> new UserSales(r.getString(1), r.getInt(2), r.getDouble(3)));
    }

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

    private interface Mapper<T> {
        T map(ResultSet r) throws SQLException;
    }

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

    private PreparedStatement prepare(String sql, Object... values) throws SQLException {
        var p = db.connection().prepareStatement(sql);
        for (int i = 0; i < values.length; i++) p.setObject(i + 1, values[i]);
        return p;
    }

    private int number(String sql, Object... values) {
        try (var p = prepare(sql, values);
                var r = p.executeQuery()) {
            return r.next() ? r.getInt(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    private void update(String sql, Object... values) {
        try (var p = prepare(sql, values)) {
            p.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Could not save: " + e.getMessage(), e);
        }
    }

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

    private static String required(String value, String label) {
        if (value == null || value.isBlank())
            throw new IllegalArgumentException(label + " is required.");
        return value.trim();
    }
}
