package edu.csc320.pos.register;

import edu.csc320.pos.common.Models;
import edu.csc320.pos.database.Database;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

/** Persistent cash register sessions and their historical reporting data. */
public final class RegisterStore {
    private final Database db;

    /** The database connection. */
    private Connection c() {
        return db.connection();
    }

    /** Works on the shared database connection. */
    public RegisterStore(Database db) {
        this.db = db;
    }

    /** One register from opening to closing. */
    public record Session(
            int number,
            String openedAt,
            String closedAt,
            int closedBy,
            double openingUsd,
            double openingLbp,
            double sales,
            double cashUsd,
            double cashLbp,
            double card,
            double refunds,
            double stockIn,
            double stockOut,
            int voids) {}

    /** A name and an amount. */
    public record AmountRow(String name, double amount) {}

    /** A product's quantity and amount. */
    public record ProductRow(int id, String name, int quantity, double amount) {}

    /** The totals of a register. */
    public record Summary(
            int transactionsIn,
            int transactionsOut,
            int sales,
            double total,
            double cashUsd,
            double cashLbp,
            int lineVoids,
            double cashSales,
            double cardSales,
            double refunds,
            double stockIn,
            double stockOut) {}

    /** Creates the register tables and makes sure one register is open. */
    public void initialize() throws SQLException {
        try (Statement s = c().createStatement()) {
            s.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS register_sessions(number INTEGER PRIMARY"
                        + " KEY,opened_at TEXT NOT NULL,closed_at TEXT,closed_by INTEGER REFERENCES"
                        + " users(id),opening_usd REAL NOT NULL DEFAULT 0,opening_lbp REAL NOT NULL"
                        + " DEFAULT 0,sales REAL,cash_usd REAL,cash_lbp REAL,card REAL,refunds"
                        + " REAL,stock_in REAL,stock_out REAL,line_voids INTEGER)");
            s.executeUpdate(
                    "CREATE UNIQUE INDEX IF NOT EXISTS one_open_register ON register_sessions((1))"
                            + " WHERE closed_at IS NULL");
            s.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS ticket_line_voids(id INTEGER PRIMARY"
                            + " KEY,register_id INTEGER NOT NULL REFERENCES"
                            + " register_sessions(number),user_id INTEGER REFERENCES"
                            + " users(id),created_at TEXT NOT NULL,product_id INTEGER REFERENCES"
                            + " products(id),action TEXT NOT NULL)");
        }
        column("orders", "register_id", "INTEGER REFERENCES register_sessions(number)");
        column("refunds", "register_id", "INTEGER REFERENCES register_sessions(number)");
        column("refunds", "user_id", "INTEGER REFERENCES users(id)");
        column(
                "inventory_settlements",
                "cash_register_id",
                "INTEGER REFERENCES register_sessions(number)");
        column("register_sessions", "transactions_in", "INTEGER NOT NULL DEFAULT 0");
        column("register_sessions", "transactions_out", "INTEGER NOT NULL DEFAULT 0");
        column("register_sessions", "sales_count", "INTEGER NOT NULL DEFAULT 0");
        column("register_sessions", "cash_sales", "REAL NOT NULL DEFAULT 0");
        try (Statement s = c().createStatement();
                ResultSet r = s.executeQuery("SELECT COUNT(*) FROM register_sessions")) {
            if (r.next() && r.getInt(1) == 0) {
                try (PreparedStatement p =
                        c().prepareStatement(
                                        "INSERT INTO"
                                                + " register_sessions(number,opened_at,opening_usd)"
                                                + " VALUES(1,?,?)")) {
                    p.setString(1, LocalDateTime.now().withNano(0).toString());
                    p.setDouble(2, opening());
                    p.executeUpdate();
                }
            }
        }
    }

    /** Opening cash from the settings. */
    private double opening() {
        double amount = Double.parseDouble(db.settings().setting("opening_cash"));
        if (!Double.isFinite(amount) || amount < 0)
            throw new IllegalArgumentException("Opening cash must be zero or positive.");
        return amount;
    }

    /** Adds a column to an older database if missing. */
    private void column(String table, String name, String definition) throws SQLException {
        try (Statement s = c().createStatement();
                ResultSet r = s.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (r.next()) if (name.equals(r.getString("name"))) return;
        }
        try (Statement s = c().createStatement()) {
            s.executeUpdate("ALTER TABLE " + table + " ADD COLUMN " + name + " " + definition);
        }
    }

    /** Number of the open register. */
    public int activeId() throws SQLException {
        try (Statement s = c().createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT number FROM register_sessions WHERE closed_at IS NULL")) {
            if (r.next()) return r.getInt(1);
        }
        throw new SQLException("No open register.");
    }

    /** One register by number. */
    public Session session(int number) {
        try (PreparedStatement p =
                c().prepareStatement("SELECT * FROM register_sessions WHERE number=?")) {
            p.setInt(1, number);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next())
                    throw new IllegalArgumentException("Register " + number + " does not exist.");
                return new Session(
                        number,
                        r.getString("opened_at"),
                        r.getString("closed_at"),
                        r.getInt("closed_by"),
                        r.getDouble("opening_usd"),
                        r.getDouble("opening_lbp"),
                        r.getDouble("sales"),
                        r.getDouble("cash_usd"),
                        r.getDouble("cash_lbp"),
                        r.getDouble("card"),
                        r.getDouble("refunds"),
                        r.getDouble("stock_in"),
                        r.getDouble("stock_out"),
                        r.getInt("line_voids"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The open register. */
    public Session active() {
        try {
            return session(activeId());
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Numbers of the closed registers. */
    public List<Integer> closedRegisters() {
        List<Integer> numbers = new ArrayList<>();
        try (Statement s = c().createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT number FROM register_sessions WHERE closed_at IS NOT NULL"
                                        + " ORDER BY number DESC")) {
            while (r.next()) numbers.add(r.getInt(1));
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load previous registers.", e);
        }
        return numbers;
    }

    /** Records that an item was reduced or removed from an order, and by whom. */
    public void lineVoid(Models.User user, Models.Product product, String action) {
        try (PreparedStatement p =
                c().prepareStatement(
                                "INSERT INTO"
                                    + " ticket_line_voids(register_id,user_id,created_at,product_id,action)"
                                    + " VALUES(?,?,?,?,?)")) {
            p.setInt(1, activeId());
            p.setInt(2, user.id());
            p.setString(3, LocalDateTime.now().withNano(0).toString());
            p.setInt(4, product.id());
            p.setString(5, action);
            p.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Totals of a register: calculated live while open, read back once closed. */
    public Summary summary(int register) {
        try {
            Session session = session(register);
            if (session.closedAt() != null) return closedSummary(session);
            double total =
                    scalar(
                            "SELECT COALESCE(SUM(total),0) FROM orders WHERE register_id=?",
                            register);
            int sales = (int) scalar("SELECT COUNT(*) FROM orders WHERE register_id=?", register);
            int voids =
                    (int)
                            scalar(
                                    "SELECT COUNT(*) FROM ticket_line_voids WHERE register_id=?",
                                    register);
            double refunds =
                    scalar(
                            "SELECT COALESCE(SUM(amount),0) FROM refunds WHERE register_id=?",
                            register);
            double cashOut =
                    scalar(
                                    "SELECT COALESCE(SUM(cash),0) FROM order_reversals WHERE"
                                            + " register_id=?",
                                    register)
                            + scalar(
                                    "SELECT COALESCE(SUM(amount),0) FROM refunds WHERE"
                                        + " register_id=? AND NOT EXISTS(SELECT 1 FROM"
                                        + " order_reversals x WHERE x.order_id=refunds.order_id)",
                                    register);
            double card =
                    scalar(
                            "SELECT COALESCE(SUM(CAST(base_amount AS REAL)),0) FROM sale_payments p"
                                    + " JOIN orders o ON o.id=p.order_id WHERE o.register_id=? AND"
                                    + " p.method='CARD'",
                            register);
            double cash =
                    scalar(
                            "SELECT COALESCE(SUM(CAST(base_amount AS REAL)),0) FROM sale_payments p"
                                    + " JOIN orders o ON o.id=p.order_id WHERE o.register_id=? AND"
                                    + " p.method='CASH'",
                            register);
            cash +=
                    scalar(
                            "SELECT COALESCE(SUM(payment_amount),0) FROM orders o WHERE"
                                + " o.register_id=? AND NOT EXISTS(SELECT 1 FROM sale_payments p"
                                + " WHERE p.order_id=o.id) AND"
                                + " COALESCE(o.payment_method,'CASH')='CASH'",
                            register);
            card +=
                    scalar(
                            "SELECT COALESCE(SUM(payment_amount),0) FROM orders o WHERE"
                                + " o.register_id=? AND NOT EXISTS(SELECT 1 FROM sale_payments p"
                                + " WHERE p.order_id=o.id) AND o.payment_method='CARD'",
                            register);
            double change =
                    scalar(
                            "SELECT COALESCE(SUM(change_amount),0) FROM orders WHERE register_id=?",
                            register);
            double stockIn =
                    scalar(
                            "SELECT COALESCE(SUM(total),0) FROM inventory_settlements WHERE"
                                    + " cash_register_id=? AND direction='IN'",
                            register);
            double stockOut =
                    scalar(
                            "SELECT COALESCE(SUM(total),0) FROM inventory_settlements WHERE"
                                    + " cash_register_id=? AND direction='OUT'",
                            register);
            double stockCashIn =
                    scalar(
                            "SELECT COALESCE(SUM(net_cash),0) FROM inventory_settlements WHERE"
                                + " cash_register_id=? AND direction='IN' AND register_id='MAIN'",
                            register);
            double stockCashOut =
                    scalar(
                            "SELECT COALESCE(SUM(net_cash),0) FROM inventory_settlements WHERE"
                                + " cash_register_id=? AND direction='OUT' AND register_id='MAIN'",
                            register);
            int salePaymentCount =
                    (int)
                            scalar(
                                    "SELECT COUNT(*) FROM sale_payments p JOIN orders o ON"
                                            + " o.id=p.order_id WHERE o.register_id=?",
                                    register);
            salePaymentCount +=
                    (int)
                            scalar(
                                    "SELECT COUNT(*) FROM orders o WHERE o.register_id=? AND NOT"
                                            + " EXISTS(SELECT 1 FROM sale_payments p WHERE"
                                            + " p.order_id=o.id)",
                                    register);
            int in =
                    salePaymentCount
                            + (int)
                                    scalar(
                                            "SELECT COUNT(*) FROM inventory_payments p JOIN"
                                                    + " inventory_settlements s ON"
                                                    + " s.ticket_id=p.ticket_id WHERE"
                                                    + " s.cash_register_id=? AND s.direction='IN'",
                                            register);
            int out =
                    (int) scalar("SELECT COUNT(*) FROM refunds WHERE register_id=?", register)
                            + (int)
                                    scalar(
                                            "SELECT COUNT(*) FROM inventory_payments p JOIN"
                                                    + " inventory_settlements s ON"
                                                    + " s.ticket_id=p.ticket_id WHERE"
                                                    + " s.cash_register_id=? AND s.direction='OUT'",
                                            register);
            return new Summary(
                    in,
                    out,
                    sales,
                    total,
                    session.openingUsd() + cash - change - cashOut + stockCashIn - stockCashOut,
                    session.openingLbp(),
                    voids,
                    cash - change,
                    card,
                    refunds,
                    stockIn,
                    stockOut);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The totals saved when a register was closed. */
    private Summary closedSummary(Session s) {
        try (PreparedStatement p =
                c().prepareStatement(
                                "SELECT transactions_in,transactions_out,sales_count,cash_sales"
                                        + " FROM register_sessions WHERE number=?")) {
            p.setInt(1, s.number());
            try (ResultSet r = p.executeQuery()) {
                r.next();
                return new Summary(
                        r.getInt(1),
                        r.getInt(2),
                        r.getInt(3),
                        s.sales(),
                        s.cashUsd(),
                        s.cashLbp(),
                        s.voids(),
                        r.getDouble(4),
                        s.card(),
                        s.refunds(),
                        s.stockIn(),
                        s.stockOut());
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A query that returns one number for a register. */
    private double scalar(String sql, int id) throws SQLException {
        try (PreparedStatement p = c().prepareStatement(sql)) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getDouble(1) : 0;
            }
        }
    }

    /** Saves the totals, closes the register and opens the next one in one transaction. */
    public boolean close(Models.User user) {
        try {
            c().setAutoCommit(false);
            int id = activeId();
            Summary s = summary(id);
            try (PreparedStatement p =
                    c().prepareStatement(
                                    "UPDATE register_sessions SET"
                                        + " closed_at=?,closed_by=?,sales=?,cash_usd=?,cash_lbp=?,card=?,refunds=?,stock_in=?,stock_out=?,line_voids=?,transactions_in=?,transactions_out=?,sales_count=?,cash_sales=?"
                                        + " WHERE number=? AND closed_at IS NULL")) {
                p.setString(1, LocalDateTime.now().withNano(0).toString());
                p.setInt(2, user.id());
                p.setDouble(3, s.total());
                p.setDouble(4, s.cashUsd());
                p.setDouble(5, s.cashLbp());
                p.setDouble(6, s.cardSales());
                p.setDouble(7, s.refunds());
                p.setDouble(8, s.stockIn());
                p.setDouble(9, s.stockOut());
                p.setInt(10, s.lineVoids());
                p.setInt(11, s.transactionsIn());
                p.setInt(12, s.transactionsOut());
                p.setInt(13, s.sales());
                p.setDouble(14, s.cashSales());
                p.setInt(15, id);
                if (p.executeUpdate() != 1) throw new SQLException("Register was already closed.");
            }
            try (PreparedStatement p =
                    c().prepareStatement(
                                    "INSERT INTO register_sessions(number,opened_at,opening_usd)"
                                            + " VALUES(?,?,?)")) {
                p.setInt(1, id + 1);
                p.setString(2, LocalDateTime.now().withNano(0).toString());
                p.setDouble(3, opening());
                p.executeUpdate();
            }
            c().commit();
            return true;
        } catch (Exception e) {
            try {
                c().rollback();
            } catch (SQLException ignored) {
            }
            throw new IllegalStateException("Could not close register: " + e.getMessage(), e);
        } finally {
            try {
                c().setAutoCommit(true);
            } catch (SQLException ignored) {
            }
        }
    }

    /** Sales per category. */
    public List<AmountRow> categories(int register) {
        return categorySimple(register);
    }

    /** The query behind the category totals. */
    private List<AmountRow> categorySimple(int register) {
        List<AmountRow> rows = new ArrayList<>();
        try (PreparedStatement p =
                c().prepareStatement(
                                "SELECT"
                                    + " COALESCE(c.name,'Uncategorized'),SUM((i.quantity*i.unit_price-i.discount)*CASE"
                                    + " WHEN o.subtotal>0 THEN"
                                    + " (o.total/(o.subtotal-COALESCE((SELECT SUM(discount) FROM"
                                    + " order_items WHERE order_id=o.id),0))) ELSE 0 END) amount"
                                    + " FROM order_items i JOIN orders o ON o.id=i.order_id LEFT"
                                    + " JOIN products p ON p.id=i.product_id LEFT JOIN categories c"
                                    + " ON c.id=p.category_id WHERE o.register_id=? GROUP BY c.id"
                                    + " ORDER BY amount DESC")) {
            p.setInt(1, register);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) rows.add(new AmountRow(r.getString(1), r.getDouble(2)));
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return rows;
    }

    /** Sales per product. */
    public List<ProductRow> products(int register) {
        List<ProductRow> rows = new ArrayList<>();
        try (PreparedStatement p =
                c().prepareStatement(
                                "SELECT"
                                    + " i.product_id,i.product_name,SUM(i.quantity),SUM((i.quantity*i.unit_price-i.discount)*CASE"
                                    + " WHEN o.subtotal>0 THEN"
                                    + " (o.total/(o.subtotal-COALESCE((SELECT SUM(discount) FROM"
                                    + " order_items WHERE order_id=o.id),0))) ELSE 0 END) amount"
                                    + " FROM order_items i JOIN orders o ON o.id=i.order_id WHERE"
                                    + " o.register_id=? GROUP BY i.product_id ORDER BY amount"
                                    + " DESC")) {
            p.setInt(1, register);
            try (ResultSet r = p.executeQuery()) {
                while (r.next())
                    rows.add(
                            new ProductRow(
                                    r.getInt(1), r.getString(2), r.getInt(3), r.getDouble(4)));
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return rows;
    }
}
