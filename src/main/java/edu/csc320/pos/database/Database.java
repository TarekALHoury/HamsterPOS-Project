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

/** Opens the SQLite file, creates the tables and hands out one data class per topic. */
public final class Database implements AutoCloseable {
    public Connection connection;

    public Connection connection() {
        return connection;
    }

    public static final DateTimeFormatter TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    public void initialize() {
        try {
            Files.createDirectories(Path.of("data"));
            connection = DriverManager.getConnection("jdbc:sqlite:data/restaurant-pos.db");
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
            new InventoryStore(this).initialize();
            new CustomizationStore(this).initialize();
            new RegisterStore(this).initialize();
        } catch (Exception e) {
            throw new IllegalStateException("Could not initialize the local database", e);
        }
    }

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

    public RegisterStore registers() {
        return new RegisterStore(this);
    }

    public double scalar(String sql) {
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery(sql)) {
            return r.next() ? r.getDouble(1) : 0;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public void execute(String sql, Object... values) {
        try (PreparedStatement p = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) p.setObject(i + 1, values[i]);
            p.executeUpdate();
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public String now() {
        return LocalDateTime.now().withNano(0).format(TIME);
    }

    public RuntimeException failure(Exception e) {
        return e instanceof RuntimeException r
                ? r
                : new IllegalStateException("Database operation failed: " + e.getMessage(), e);
    }

    public void rollback() {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    public void autoCommit() {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException ignored) {
        }
    }

    @Override
    public void close() {
        try {
            if (connection != null) connection.close();
        } catch (SQLException ignored) {
        }
    }

    public SettingsData settings() {
        return new SettingsData(this);
    }

    public UserData userData() {
        return new UserData(this);
    }

    public CategoryData categoryData() {
        return new CategoryData(this);
    }

    public ProductData productData() {
        return new ProductData(this);
    }

    public AddOnData addOnData() {
        return new AddOnData(this);
    }

    public TableData tableData() {
        return new TableData(this);
    }

    public CustomerData customerData() {
        return new CustomerData(this);
    }

    public OrderData orderData() {
        return new OrderData(this);
    }

    public CheckoutData checkoutData() {
        return new CheckoutData(this);
    }

    public HistoryData historyData() {
        return new HistoryData(this);
    }

    public CashData cashData() {
        return new CashData(this);
    }
}
