package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.register.RegisterStore;
import edu.csc320.pos.stock.CustomizationStore;
import edu.csc320.pos.stock.InventoryStore;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * The single connection to the SQLite file data/restaurant-pos.db. It creates the tables, upgrades
 * older databases and hands out one data class per topic (users(), products, orders...). Screens
 * reach it through app.db().
 */
public final class Database implements AutoCloseable {
    public Connection connection;

    /**
     * The lines of every order as they stand now: the latest correction if the ticket was edited,
     * otherwise the original lines. Reports read this instead of order_items.
     */
    public static final String CURRENT_ITEMS_VIEW =
            """
            CREATE VIEW current_order_items AS
            SELECT order_id,product_id,product_name,quantity,unit_price,options,option_prices,
                   discount,unit_cost
            FROM order_items i
            WHERE NOT EXISTS(SELECT 1 FROM ticket_revisions WHERE order_id=i.order_id)
            UNION ALL
            SELECT r.order_id,l.product_id,l.product_name,l.quantity,l.unit_price,l.options,
                   l.option_prices,l.discount,
                   COALESCE(l.unit_cost,(SELECT unit_cost FROM order_items o
                       WHERE o.order_id=r.order_id AND o.product_id=l.product_id LIMIT 1))
            FROM ticket_revisions r JOIN ticket_revision_lines l ON l.revision_id=r.id
            WHERE r.id=(SELECT MAX(id) FROM ticket_revisions WHERE order_id=r.order_id)
            """;

    /** The open JDBC connection, used by the data classes to run their SQL. */
    public Connection connection() {
        return connection;
    }

    public static final DateTimeFormatter TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    /**
     * Runs once at startup: opens the database, creates any missing table or column, then adds the
     * starting data.
     */
    public void initialize() {
        try {
            Files.createDirectories(Path.of("data"));
            connection = DriverManager.getConnection("jdbc:sqlite:data/restaurant-pos.db");
            // Foreign keys are off by default in SQLite, so switch them on for this connection.
            try (Statement s = connection.createStatement()) {
                s.execute("PRAGMA foreign_keys=ON");
                s.execute("PRAGMA journal_mode=WAL");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS users(id INTEGER PRIMARY KEY, name TEXT NOT"
                                + " NULL, role TEXT NOT NULL, pin_hash TEXT NOT NULL, salt TEXT NOT"
                                + " NULL, active INTEGER DEFAULT 1)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS categories(id INTEGER PRIMARY KEY, name TEXT"
                                + " UNIQUE NOT NULL, active INTEGER DEFAULT 1)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS products(id INTEGER PRIMARY KEY, category_id"
                            + " INTEGER REFERENCES categories(id), name TEXT NOT NULL, price REAL"
                            + " NOT NULL CHECK(price>=0), stock INTEGER DEFAULT 0, low_stock_at"
                            + " INTEGER DEFAULT 5, active INTEGER DEFAULT 1)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS addons(id INTEGER PRIMARY KEY, group_name TEXT"
                                + " NOT NULL, name TEXT NOT NULL, price REAL DEFAULT 0, required"
                                + " INTEGER DEFAULT 0, active INTEGER DEFAULT 1)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS product_addons(product_id INTEGER REFERENCES"
                                + " products(id), addon_id INTEGER REFERENCES addons(id), PRIMARY"
                                + " KEY(product_id,addon_id))");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS dining_tables(id INTEGER PRIMARY KEY, floor"
                            + " TEXT NOT NULL, name TEXT NOT NULL, seats INTEGER NOT NULL, occupied"
                            + " INTEGER DEFAULT 0, open_order_id INTEGER)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS orders(id INTEGER PRIMARY KEY, user_id INTEGER"
                                + " REFERENCES users(id), table_id INTEGER REFERENCES"
                                + " dining_tables(id), created_at TEXT NOT NULL, completed_at TEXT,"
                                + " subtotal REAL DEFAULT 0, total REAL DEFAULT 0, amount_received"
                                + " REAL, status TEXT DEFAULT 'OPEN')");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS order_items(id INTEGER PRIMARY KEY, order_id"
                                + " INTEGER REFERENCES orders(id), product_id INTEGER REFERENCES"
                                + " products(id), product_name TEXT NOT NULL, quantity INTEGER NOT"
                                + " NULL, unit_price REAL NOT NULL, options TEXT DEFAULT '')");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS refunds(id INTEGER PRIMARY KEY, order_id"
                                + " INTEGER REFERENCES orders(id), amount REAL NOT NULL, created_at"
                                + " TEXT NOT NULL, reason TEXT)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS inventory_movements(id INTEGER PRIMARY KEY,"
                            + " product_id INTEGER REFERENCES products(id), change_amount INTEGER"
                            + " NOT NULL, reason TEXT NOT NULL, created_at TEXT NOT NULL)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS cash_closes(id INTEGER PRIMARY KEY, close_date"
                            + " TEXT UNIQUE NOT NULL, closed_at TEXT NOT NULL, user_id INTEGER,"
                            + " opening_cash REAL, sales REAL, refunds REAL, expected_cash REAL)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS settings(key TEXT PRIMARY KEY, value TEXT NOT"
                                + " NULL)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS customers(id INTEGER PRIMARY KEY, name TEXT NOT"
                                + " NULL, phone TEXT NOT NULL DEFAULT '', active INTEGER NOT NULL"
                                + " DEFAULT 1)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS sale_payments(id INTEGER PRIMARY KEY, order_id"
                            + " INTEGER NOT NULL REFERENCES orders(id), method TEXT NOT NULL"
                            + " CHECK(method IN ('CASH','CARD')), currency TEXT NOT NULL"
                            + " CHECK(currency IN ('USD','LBP')), amount TEXT NOT NULL, base_amount"
                            + " TEXT NOT NULL, exchange_rate TEXT NOT NULL)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS ticket_revisions(id INTEGER PRIMARY KEY,"
                            + " order_id INTEGER NOT NULL REFERENCES orders(id), user_id INTEGER"
                            + " REFERENCES users(id), changed_at TEXT NOT NULL, corrected_subtotal"
                            + " REAL NOT NULL, corrected_discount REAL NOT NULL)");
                s.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS ticket_revision_lines(id INTEGER PRIMARY KEY,"
                            + " revision_id INTEGER NOT NULL REFERENCES ticket_revisions(id),"
                            + " product_id INTEGER REFERENCES products(id), product_name TEXT NOT"
                            + " NULL, quantity INTEGER NOT NULL, unit_price REAL NOT NULL, options"
                            + " TEXT, discount REAL NOT NULL)");
            }
            addColumnIfMissing("categories", "display_order", "INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing("products", "description", "TEXT NOT NULL DEFAULT ''");
            addColumnIfMissing("products", "barcode", "TEXT NOT NULL DEFAULT ''");
            addColumnIfMissing("products", "cost_price", "REAL NOT NULL DEFAULT 0");
            addColumnIfMissing("products", "track_stock", "INTEGER NOT NULL DEFAULT 1");
            addColumnIfMissing("products", "image_path", "TEXT NOT NULL DEFAULT ''");
            addColumnIfMissing("orders", "discount", "REAL NOT NULL DEFAULT 0");
            addColumnIfMissing("orders", "customer_id", "INTEGER REFERENCES customers(id)");
            addColumnIfMissing("orders", "payment_method", "TEXT");
            addColumnIfMissing("orders", "payment_amount", "REAL");
            addColumnIfMissing("orders", "change_amount", "REAL");
            addColumnIfMissing("order_items", "discount", "REAL NOT NULL DEFAULT 0");
            addColumnIfMissing("orders", "sent_items", "TEXT");
            addColumnIfMissing("order_items", "unit_cost", "REAL");
            // What each add-on cost when it was sold, in the same order as the names.
            addColumnIfMissing("order_items", "option_prices", "TEXT");
            addColumnIfMissing("ticket_revision_lines", "option_prices", "TEXT");
            addColumnIfMissing("ticket_revision_lines", "unit_cost", "REAL");
            // Rebuilt on every start, so it always matches the code.
            execute("DROP VIEW IF EXISTS current_order_items");
            execute(CURRENT_ITEMS_VIEW);
            addColumnIfMissing("products", "max_stock", "INTEGER");
            addColumnIfMissing("products", "oversell", "TEXT NOT NULL DEFAULT 'DEFAULT'");
            addColumnIfMissing("dining_tables", "active", "INTEGER NOT NULL DEFAULT 1");
            addColumnIfMissing("dining_tables", "pos_x", "INTEGER");
            addColumnIfMissing("dining_tables", "pos_y", "INTEGER");
            execute("CREATE TABLE IF NOT EXISTS floors(name TEXT PRIMARY KEY)");
            execute(
                    "CREATE TABLE IF NOT EXISTS cancel_reasons(id INTEGER PRIMARY KEY,name TEXT NOT"
                            + " NULL,active INTEGER NOT NULL DEFAULT 1)");
            try (Statement s = connection.createStatement()) {
                s.executeUpdate("UPDATE categories SET display_order=id WHERE display_order=0");
            }
            new SeedData(this).seedData();
            execute(
                    "CREATE TABLE IF NOT EXISTS order_reversals(order_id INTEGER PRIMARY KEY"
                            + " REFERENCES orders(id),kind TEXT NOT NULL,register_id INTEGER NOT"
                            + " NULL,cash REAL NOT NULL,card REAL NOT NULL,restocked INTEGER NOT"
                            + " NULL,method TEXT NOT NULL,created_at TEXT NOT NULL)");
            addColumnIfMissing("order_reversals", "reason", "TEXT");
            addColumnIfMissing("order_reversals", "user_id", "INTEGER REFERENCES users(id)");
            execute(
                    "CREATE TABLE IF NOT EXISTS cash_payouts(order_id INTEGER NOT NULL REFERENCES"
                            + " orders(id),kind TEXT NOT NULL CHECK(kind IN ('CHANGE','REFUND')),"
                            + "usd TEXT NOT NULL,lbp TEXT NOT NULL,rate TEXT NOT NULL,PRIMARY"
                            + " KEY(order_id,kind))");
            new InventoryStore(this).initialize();
            new CustomizationStore(this).initialize();
            new RegisterStore(this).initialize();
        } catch (Exception e) {
            throw new IllegalStateException("Could not initialize the local database", e);
        }
    }

    /**
     * Upgrades an existing database by adding a column only when the table does not have it yet.
     */
    public void addColumnIfMissing(String table, String column, String definition)
            throws SQLException {
        boolean found = false;
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (r.next())
                if (r.getString("name").equals(column)) {
                    found = true;
                    break;
                }
        }
        if (!found)
            try (Statement s = connection.createStatement()) {
                s.executeUpdate(
                        "ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
            }
    }

    /** Cash register sessions (kept with the register screens). */
    public RegisterStore registers() {
        return new RegisterStore(this);
    }

    /** Runs a query that returns one number, such as a COUNT or a SUM. */
    public double scalar(String sql) {
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery(sql)) {
            return r.next() ? r.getDouble(1) : 0;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    /**
     * Runs an INSERT, UPDATE or DELETE. Values replace the ? marks in order, which prevents SQL
     * injection.
     */
    public void execute(String sql, Object... values) {
        try (PreparedStatement p = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) p.setObject(i + 1, values[i]);
            p.executeUpdate();
        } catch (Exception e) {
            throw failure(e);
        }
    }

    /** The current date and time as text, the format all tables store. */
    public String now() {
        return LocalDateTime.now().withNano(0).format(TIME);
    }

    /** Turns a checked database exception into an unchecked one with a readable message. */
    public RuntimeException failure(Exception e) {
        return e instanceof RuntimeException r
                ? r
                : new IllegalStateException("Database operation failed: " + e.getMessage(), e);
    }

    /** Undoes the current transaction after an error. */
    public void rollback() {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    /** Ends transaction mode, so each statement is saved immediately again. */
    public void autoCommit() {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException ignored) {
        }
    }

    /** Closes the connection when the app exits. */
    @Override
    public void close() {
        try {
            if (connection != null) connection.close();
        } catch (SQLException ignored) {
        }
    }

    /** Saved settings. */
    public SettingsData settings() {
        return new SettingsData(this);
    }

    /** Users, PINs and roles. */
    public UserData userData() {
        return new UserData(this);
    }

    /** Product categories. */
    public CategoryData categoryData() {
        return new CategoryData(this);
    }

    /** Products and stock. */
    public ProductData productData() {
        return new ProductData(this);
    }

    /** Product add-ons. */
    public AddOnData addOnData() {
        return new AddOnData(this);
    }

    /** Tables and floors. */
    public TableData tableData() {
        return new TableData(this);
    }

    /** Customers. */
    public CustomerData customerData() {
        return new CustomerData(this);
    }

    /** Open and held orders. */
    public OrderData orderData() {
        return new OrderData(this);
    }

    /** Payments. */
    public CheckoutData checkoutData() {
        return new CheckoutData(this);
    }

    /** Paid tickets, refunds and voids. */
    public HistoryData historyData() {
        return new HistoryData(this);
    }

    /** Currencies handed out as change and refunds. */
    public PayoutData payoutData() {
        return new PayoutData(this);
    }

    /** Today's cash totals. */
    public CashData cashData() {
        return new CashData(this);
    }
}
