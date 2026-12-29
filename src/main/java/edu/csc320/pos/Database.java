package edu.csc320.pos;

import static edu.csc320.pos.Models.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** SQLite data layer. Every user value is sent through a prepared statement. */
public class Database implements AutoCloseable {
    private Connection connection;

    public double stockPaymentsToday(String direction, boolean registerCash) {
        String sql =
                "SELECT COALESCE(SUM("
                        + (registerCash ? "net_cash" : "total")
                        + "),0) FROM inventory_settlements WHERE direction=? AND"
                        + " substr(settled_at,1,10)=?"
                        + (registerCash ? " AND register_id='MAIN'" : "");
        try (PreparedStatement p = connection.prepareStatement(sql)) {
            p.setString(1, direction);
            p.setString(2, LocalDate.now().toString());
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getDouble(1) : 0;
            }
        } catch (SQLException e) {
            throw failure(e);
        }
    }

    Connection connection() {
        return connection;
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    public void deleteProduct(int id) {
        try {
            connection.setAutoCommit(false);
            execute("DELETE FROM product_addons WHERE product_id=?", id);
            // Current quantities per location are not history; history rows still block the delete.
            execute("DELETE FROM location_stock WHERE product_id=?", id);
            execute("DELETE FROM products WHERE id=?", id);
            connection.commit();
        } catch (Exception e) {
            rollback();
            throw new IllegalStateException(
                    "Could not delete this product. Products referenced by sales or stock history"
                        + " must be kept; you can mark them inactive instead.",
                    e);
        } finally {
            autoCommit();
        }
    }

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
            seedData();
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

    private void addColumnIfMissing(String table, String column, String definition)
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

    private void seedData() throws Exception {
        if (count("users") == 0) createUser("Demo Cashier", "Admin", "1234");
        if (count("categories") == 0) {
            String[] categories = {"Burgers", "Pizza", "Salads", "Drinks", "Desserts"};
            for (String name : categories) addCategory(name);
            addProduct(categoryId("Burgers"), "Classic Burger", 8.50, 30);
            addProduct(categoryId("Burgers"), "Cedar Chicken Burger", 9.25, 24);
            addProduct(categoryId("Pizza"), "Margherita Pizza", 10.00, 18);
            addProduct(categoryId("Pizza"), "Pepperoni Pizza", 12.50, 15);
            addProduct(categoryId("Salads"), "Fattoush", 6.50, 20);
            addProduct(categoryId("Salads"), "Caesar Salad", 7.75, 16);
            addProduct(categoryId("Drinks"), "Fresh Lemonade", 3.25, 40);
            addProduct(categoryId("Drinks"), "Sparkling Water", 2.00, 50);
            addProduct(categoryId("Desserts"), "Chocolate Cake", 5.50, 10);
            addProduct(categoryId("Desserts"), "Cheesecake", 5.75, 8);
        }
        if (count("addons") == 0) {
            int large = addAddOn("Size", "Large", 2.0, true);
            int regular = addAddOn("Size", "Regular", 0, true);
            int cheese = addAddOn("Extras", "Extra cheese", 1.0, false);
            int bacon = addAddOn("Extras", "Bacon", 1.5, false);
            for (Product p : products(false))
                if (p.categoryId() == categoryId("Burgers")
                        || p.categoryId() == categoryId("Pizza")) {
                    assignAddOn(p.id(), regular);
                    assignAddOn(p.id(), large);
                    assignAddOn(p.id(), cheese);
                    if (p.categoryId() == categoryId("Burgers")) assignAddOn(p.id(), bacon);
                }
        }
        int tableCount = count("dining_tables");
        // Seed tables only once, so tables deleted in Maintenance stay deleted.
        if (tableCount == 0
                && scalar("SELECT COUNT(*) FROM settings WHERE key='tables_seeded'") == 0) {
            for (int i = 1; i <= 20; i++)
                addTable(i <= 10 ? "Main Floor" : "Terrace", "Table " + i, i % 5 == 0 ? 6 : 4);
        }
        setDefault("tables_seeded", "true");
        // Positions used to be fine grid cells; they are now card slots, so arrange those floors
        // afresh.
        if (scalar("SELECT COUNT(*) FROM settings WHERE key='layout_slots'") == 0) {
            execute("UPDATE dining_tables SET pos_x=NULL,pos_y=NULL");
            setDefault("layout_slots", "true");
        }
        execute(
                "INSERT OR IGNORE INTO floors(name) SELECT DISTINCT floor FROM dining_tables WHERE"
                    + " active=1");
        if (scalar("SELECT COUNT(*) FROM settings WHERE key='reasons_seeded'") == 0) {
            for (String reason :
                    List.of(
                            "Customer changed their mind",
                            "Wrong item entered",
                            "Quality issue",
                            "Duplicate order"))
                execute("INSERT INTO cancel_reasons(name) VALUES(?)", reason);
            setDefault("reasons_seeded", "true");
        }
        // There must always be someone who can open Maintenance.
        execute(
                "UPDATE users SET role='Admin' WHERE id=(SELECT MIN(id) FROM users WHERE active=1)"
                    + " AND NOT EXISTS(SELECT 1 FROM users WHERE active=1 AND role='Admin')");
        setDefault("currency", "USD");
        setDefault("currency_usd_enabled", "true");
        setDefault("currency_lbp_enabled", "true");
        setDefault("usd_lbp_rate", "89500");
        setDefault("restaurant_name", "Hamster");
        setDefault("opening_cash", "100.00");
        execute(
                "UPDATE settings SET value='Hamster' WHERE key='restaurant_name' AND value IN"
                    + " ('Cedar Table','Hamster POS','HAMSTER POS')");
        execute(
                "UPDATE products SET name='Hamster Chicken Burger' WHERE name='Cedar Chicken"
                    + " Burger'");
    }

    private int count(String table) throws SQLException {
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery("SELECT COUNT(*) FROM " + table)) {
            return r.next() ? r.getInt(1) : 0;
        }
    }

    private int categoryId(String name) throws SQLException {
        try (PreparedStatement p =
                connection.prepareStatement("SELECT id FROM categories WHERE name=?")) {
            p.setString(1, name);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getInt(1) : 0;
            }
        }
    }

    private void setDefault(String key, String value) throws SQLException {
        try (PreparedStatement p =
                connection.prepareStatement(
                        "INSERT OR IGNORE INTO settings(key,value) VALUES(?,?)")) {
            p.setString(1, key);
            p.setString(2, value);
            p.executeUpdate();
        }
    }

    public User authenticate(String pin) {
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT id,name,role,pin_hash,salt FROM users WHERE active=1")) {
            try (ResultSet r = p.executeQuery()) {
                while (r.next())
                    if (hash(pin, Base64.getDecoder().decode(r.getString("salt")))
                            .equals(r.getString("pin_hash")))
                        return new User(r.getInt("id"), r.getString("name"), r.getString("role"));
            }
            return null;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    /** Screens a cashier can be given. Sales is always available and Maintenance never is. */
    public static final List<String> CASHIER_AREAS =
            List.of("Order History", "Close Cash", "Stock", "Reports");

    public Set<String> cashierAccess() {
        String saved =
                scalar("SELECT COUNT(*) FROM settings WHERE key='cashier_access'") == 0
                        ? "Order History,Close Cash"
                        : setting("cashier_access");
        return new HashSet<>(Arrays.asList(saved.split(",")));
    }

    public void saveCashierAccess(List<String> areas) {
        saveSetting("cashier_access", String.join(",", areas));
    }

    public boolean canOpen(User user, String area) {
        return user != null
                && ("Admin".equals(user.role())
                        || CASHIER_AREAS.contains(area) && cashierAccess().contains(area));
    }

    /** PINs identify the user at sign in, so two active users cannot share one. */
    private void checkPin(String pin, int ownerId) {
        if (!pin.matches("\\d{4,8}"))
            throw new IllegalArgumentException("PIN must contain 4 to 8 digits.");
        User owner = authenticate(pin);
        if (owner != null && owner.id() != ownerId)
            throw new IllegalArgumentException("Choose a different PIN.");
    }

    public void updateUser(int id, String name, String role, String pin) {
        if (name == null || name.isBlank())
            throw new IllegalArgumentException("User name is required.");
        boolean newPin = pin != null && !pin.isEmpty();
        if (newPin) checkPin(pin, id);
        if (!"Admin".equals(role)
                && scalar(
                                "SELECT COUNT(*) FROM users WHERE active=1 AND role='Admin' AND"
                                    + " id<>"
                                        + id)
                        == 0) throw new IllegalArgumentException("Keep at least one Admin.");
        execute("UPDATE users SET name=?,role=? WHERE id=?", name.trim(), role, id);
        if (newPin)
            try {
                byte[] salt = new byte[16];
                new SecureRandom().nextBytes(salt);
                execute(
                        "UPDATE users SET pin_hash=?,salt=? WHERE id=?",
                        hash(pin, salt),
                        Base64.getEncoder().encodeToString(salt),
                        id);
            } catch (Exception e) {
                throw failure(e);
            }
    }

    public void createUser(String name, String role, String pin) {
        checkPin(pin, 0);
        try {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            try (PreparedStatement p =
                    connection.prepareStatement(
                            "INSERT INTO users(name,role,pin_hash,salt) VALUES(?,?,?,?)")) {
                p.setString(1, name);
                p.setString(2, role);
                p.setString(3, hash(pin, salt));
                p.setString(4, Base64.getEncoder().encodeToString(salt));
                p.executeUpdate();
            }
        } catch (Exception e) {
            throw failure(e);
        }
    }

    private String hash(String pin, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 65_536, 256);
        return Base64.getEncoder()
                .encodeToString(
                        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                                .generateSecret(spec)
                                .getEncoded());
    }

    public List<Category> categories(boolean activeOnly) {
        List<Category> out = new ArrayList<>();
        String sql =
                "SELECT * FROM categories"
                        + (activeOnly ? " WHERE active=1" : "")
                        + " ORDER BY display_order,name";
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery(sql)) {
            while (r.next())
                out.add(
                        new Category(
                                r.getInt("id"),
                                r.getString("name"),
                                r.getBoolean("active"),
                                r.getInt("display_order")));
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public void addCategory(String name) {
        saveCategory(null, name, nextCategoryOrder());
    }

    public void renameCategory(int id, String name) {
        Category current =
                categories(false).stream().filter(c -> c.id() == id).findFirst().orElseThrow();
        saveCategory(id, name, current.displayOrder());
    }

    public void saveCategory(Integer id, String name, int order) {
        if (name == null || name.isBlank())
            throw new IllegalArgumentException("Category name is required.");
        if (order < 1)
            throw new IllegalArgumentException("Display order must be a positive integer.");
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT COUNT(*) FROM categories WHERE display_order=? AND (? IS NULL OR"
                            + " id<>?)")) {
            p.setInt(1, order);
            if (id == null) {
                p.setNull(2, Types.INTEGER);
                p.setNull(3, Types.INTEGER);
            } else {
                p.setInt(2, id);
                p.setInt(3, id);
            }
            try (ResultSet r = p.executeQuery()) {
                if (r.next() && r.getInt(1) > 0)
                    throw new IllegalArgumentException(
                            "Display order " + order + " is already used.");
            }
            if (id == null)
                execute(
                        "INSERT INTO categories(name,display_order) VALUES(?,?)",
                        name.trim(),
                        order);
            else
                execute(
                        "UPDATE categories SET name=?,display_order=? WHERE id=?",
                        name.trim(),
                        order,
                        id);
        } catch (SQLException e) {
            throw failure(e);
        }
    }

    public int nextCategoryOrder() {
        try (Statement s = connection.createStatement();
                ResultSet r =
                        s.executeQuery("SELECT COALESCE(MAX(display_order),0)+1 FROM categories")) {
            return r.next() ? r.getInt(1) : 1;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public void deleteCategory(int id) {
        try (PreparedStatement check =
                connection.prepareStatement("SELECT COUNT(*) FROM products WHERE category_id=?")) {
            check.setInt(1, id);
            try (ResultSet r = check.executeQuery()) {
                if (r.next() && r.getInt(1) > 0)
                    throw new IllegalStateException(
                            "This category contains products and cannot be deleted.");
            }
            execute("DELETE FROM categories WHERE id=?", id);
        } catch (SQLException e) {
            throw failure(e);
        }
    }

    public List<Product> products(boolean activeOnly) {
        List<Product> out = new ArrayList<>();
        String sql =
                "SELECT * FROM products" + (activeOnly ? " WHERE active=1" : "") + " ORDER BY name";
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery(sql)) {
            while (r.next()) out.add(product(r));
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public List<Product> productsByCategory(int categoryId, String search) {
        List<Product> out = new ArrayList<>();
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT * FROM products WHERE active=1 AND (?=0 OR category_id=?) AND"
                            + " lower(name) LIKE ? ORDER BY name")) {
            p.setInt(1, categoryId);
            p.setInt(2, categoryId);
            p.setString(3, "%" + search.toLowerCase() + "%");
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) out.add(product(r));
            }
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    private Product product(ResultSet r) throws SQLException {
        return new Product(
                r.getInt("id"),
                r.getInt("category_id"),
                r.getString("name"),
                r.getDouble("price"),
                r.getInt("stock"),
                r.getInt("low_stock_at"),
                r.getBoolean("active"),
                r.getBoolean("track_stock"));
    }

    public void addProduct(int categoryId, String name, double price, int stock) {
        execute(
                "INSERT INTO products(category_id,name,price,stock) VALUES(?,?,?,?)",
                categoryId,
                name.trim(),
                price,
                stock);
    }

    public void updateProduct(Product p) {
        execute(
                "UPDATE products SET category_id=?,name=?,price=?,active=? WHERE id=?",
                p.categoryId(),
                p.name(),
                p.price(),
                p.active() ? 1 : 0,
                p.id());
    }

    public List<ProductDetails> productDetailsList(String search) {
        List<ProductDetails> out = new ArrayList<>();
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT * FROM products WHERE lower(name) LIKE ? OR lower(barcode) LIKE ?"
                            + " ORDER BY name")) {
            String q = "%" + (search == null ? "" : search.toLowerCase()) + "%";
            p.setString(1, q);
            p.setString(2, q);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) out.add(productDetails(r));
            }
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public ProductDetails productDetails(int id) {
        try (PreparedStatement p =
                connection.prepareStatement("SELECT * FROM products WHERE id=?")) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? productDetails(r) : null;
            }
        } catch (Exception e) {
            throw failure(e);
        }
    }

    private ProductDetails productDetails(ResultSet r) throws SQLException {
        return new ProductDetails(
                r.getInt("id"),
                r.getInt("category_id"),
                r.getString("name"),
                r.getString("description"),
                r.getString("barcode"),
                r.getDouble("price"),
                r.getDouble("cost_price"),
                r.getBoolean("track_stock"),
                r.getInt("stock"),
                r.getBoolean("active"),
                r.getString("image_path"));
    }

    public int saveProduct(ProductDetails d) {
        if (d.name() == null || d.name().isBlank())
            throw new IllegalArgumentException("Product name is required.");
        if (d.price() < 0 || d.costPrice() < 0)
            throw new IllegalArgumentException("Prices cannot be negative.");
        try {
            if (d.id() == 0) {
                try (PreparedStatement p =
                        connection.prepareStatement(
                                "INSERT INTO"
                                    + " products(category_id,name,description,barcode,price,cost_price,track_stock,stock,active,image_path)"
                                    + " VALUES(?,?,?,?,?,?,?,?,?,?)",
                                Statement.RETURN_GENERATED_KEYS)) {
                    setProductDetails(p, d, false);
                    p.executeUpdate();
                    try (ResultSet r = p.getGeneratedKeys()) {
                        return r.next() ? r.getInt(1) : 0;
                    }
                }
            }
            try (PreparedStatement p =
                    connection.prepareStatement(
                            "UPDATE products SET"
                                + " category_id=?,name=?,description=?,barcode=?,price=?,cost_price=?,track_stock=?,stock=?,active=?,image_path=?"
                                + " WHERE id=?")) {
                setProductDetails(p, d, true);
                p.executeUpdate();
                return d.id();
            }
        } catch (Exception e) {
            throw failure(e);
        }
    }

    private void setProductDetails(PreparedStatement p, ProductDetails d, boolean includeId)
            throws SQLException {
        p.setInt(1, d.categoryId());
        p.setString(2, d.name().trim());
        p.setString(3, d.description() == null ? "" : d.description().trim());
        p.setString(4, d.barcode() == null ? "" : d.barcode().trim());
        p.setDouble(5, d.price());
        p.setDouble(6, d.costPrice());
        p.setInt(7, d.trackStock() ? 1 : 0);
        p.setInt(8, d.stock());
        p.setInt(9, d.active() ? 1 : 0);
        p.setString(10, d.imagePath() == null ? "" : d.imagePath());
        if (includeId) p.setInt(11, d.id());
    }

    public List<AddOn> addOnsForProduct(int productId) {
        List<AddOn> out = new ArrayList<>();
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT a.* FROM addons a JOIN product_addons pa ON pa.addon_id=a.id WHERE"
                            + " pa.product_id=? AND a.active=1 ORDER BY group_name,name")) {
            p.setInt(1, productId);
            try (ResultSet r = p.executeQuery()) {
                while (r.next())
                    out.add(
                            new AddOn(
                                    r.getInt("id"),
                                    r.getString("group_name"),
                                    r.getString("name"),
                                    r.getDouble("price"),
                                    r.getBoolean("required")));
            }
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public List<AddOn> allAddOns() {
        List<AddOn> out = new ArrayList<>();
        try (Statement s = connection.createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT * FROM addons WHERE active=1 ORDER BY group_name,name")) {
            while (r.next())
                out.add(
                        new AddOn(
                                r.getInt("id"),
                                r.getString("group_name"),
                                r.getString("name"),
                                r.getDouble("price"),
                                r.getBoolean("required")));
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public int addAddOn(String group, String name, double price, boolean required) {
        try (PreparedStatement p =
                connection.prepareStatement(
                        "INSERT INTO addons(group_name,name,price,required) VALUES(?,?,?,?)",
                        Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1, group);
            p.setString(2, name);
            p.setDouble(3, price);
            p.setInt(4, required ? 1 : 0);
            p.executeUpdate();
            try (ResultSet r = p.getGeneratedKeys()) {
                return r.next() ? r.getInt(1) : 0;
            }
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public void assignAddOn(int productId, int addOnId) {
        execute(
                "INSERT OR IGNORE INTO product_addons(product_id,addon_id) VALUES(?,?)",
                productId,
                addOnId);
    }

    public List<String> addOnGroups() {
        List<String> out = new ArrayList<>();
        try (Statement s = connection.createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT DISTINCT group_name FROM addons WHERE active=1 ORDER BY"
                                    + " group_name")) {
            while (r.next()) out.add(r.getString(1));
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public Set<String> assignedAddOnGroups(int productId) {
        Set<String> out = new LinkedHashSet<>();
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT DISTINCT a.group_name FROM addons a JOIN product_addons pa ON"
                            + " pa.addon_id=a.id WHERE pa.product_id=?")) {
            p.setInt(1, productId);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) out.add(r.getString(1));
            }
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public void setProductAddOnGroups(int productId, Set<String> groups) {
        try {
            connection.setAutoCommit(false);
            execute("DELETE FROM product_addons WHERE product_id=?", productId);
            try (PreparedStatement p =
                    connection.prepareStatement(
                            "INSERT INTO product_addons(product_id,addon_id) SELECT ?,id FROM"
                                + " addons WHERE group_name=? AND active=1")) {
                for (String group : groups) {
                    p.setInt(1, productId);
                    p.setString(2, group);
                    p.addBatch();
                }
                p.executeBatch();
            }
            connection.commit();
        } catch (Exception e) {
            rollback();
            throw failure(e);
        } finally {
            autoCommit();
        }
    }

    public List<DiningTable> tables(String floor) {
        List<DiningTable> out = new ArrayList<>();
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT * FROM dining_tables WHERE active=1 AND (?='' OR floor=?) ORDER BY"
                            + " id")) {
            p.setString(1, floor);
            p.setString(2, floor);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Integer order = (Integer) r.getObject("open_order_id");
                    out.add(
                            new DiningTable(
                                    r.getInt("id"),
                                    r.getString("floor"),
                                    r.getString("name"),
                                    r.getInt("seats"),
                                    r.getBoolean("occupied"),
                                    order));
                }
            }
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public List<String> floors() {
        List<String> out = new ArrayList<>();
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery("SELECT name FROM floors ORDER BY name")) {
            while (r.next()) out.add(r.getString(1));
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public void addTable(String floor, String name, int seats) {
        execute("INSERT OR IGNORE INTO floors(name) VALUES(?)", floor);
        execute("INSERT INTO dining_tables(floor,name,seats) VALUES(?,?,?)", floor, name, seats);
    }

    public int saveOpenOrder(
            User user,
            DiningTable table,
            List<CartItem> cart,
            Integer orderId,
            double orderDiscount,
            Integer customerId) {
        validateStock(cart);
        if (cart.isEmpty()) throw new IllegalStateException("The order is empty.");
        try {
            connection.setAutoCommit(false);
            int id = orderId == null ? insertOrder(user, table) : orderId;
            execute("DELETE FROM order_items WHERE order_id=?", id);
            insertLines(id, cart);
            double subtotal = subtotal(cart),
                    discount =
                            Math.min(
                                    Math.max(0, orderDiscount),
                                    Math.max(0, subtotal - itemDiscounts(cart)));
            updateOrderTotals(id, subtotal, discount, customerId);
            if (table != null)
                execute(
                        "UPDATE dining_tables SET occupied=1,open_order_id=? WHERE id=?",
                        id,
                        table.id());
            connection.commit();
            return id;
        } catch (Exception e) {
            rollback();
            throw failure(e);
        } finally {
            autoCommit();
        }
    }

    private int insertOrder(User user, DiningTable table) throws SQLException {
        try (PreparedStatement p =
                connection.prepareStatement(
                        "INSERT INTO orders(user_id,table_id,created_at) VALUES(?,?,?)",
                        Statement.RETURN_GENERATED_KEYS)) {
            p.setInt(1, user.id());
            if (table == null) p.setNull(2, Types.INTEGER);
            else p.setInt(2, table.id());
            p.setString(3, now());
            p.executeUpdate();
            try (ResultSet r = p.getGeneratedKeys()) {
                if (r.next()) return r.getInt(1);
            }
            throw new SQLException("No order id");
        }
    }

    private void insertLines(int id, List<CartItem> cart) throws SQLException {
        try (PreparedStatement p =
                connection.prepareStatement(
                        "INSERT INTO"
                            + " order_items(order_id,product_id,product_name,quantity,unit_price,options,discount,unit_cost)"
                            + " VALUES(?,?,?,?,?,?,?,(SELECT cost_price FROM products WHERE"
                            + " id=?))")) {
            for (CartItem i : cart) {
                p.setInt(8, i.product().id());
                p.setInt(1, id);
                p.setInt(2, i.product().id());
                p.setString(3, i.product().name());
                p.setInt(4, i.quantity());
                p.setDouble(5, i.unitPrice());
                p.setString(6, i.optionText());
                p.setDouble(7, i.discount());
                p.addBatch();
            }
            p.executeBatch();
        }
    }

    private void updateOrderTotals(
            int id, double subtotal, double orderDiscount, Integer customerId) {
        double itemDiscounts =
                scalar("SELECT COALESCE(SUM(discount),0) FROM order_items WHERE order_id=" + id);
        double total = Math.max(0, subtotal - itemDiscounts - orderDiscount);
        execute(
                "UPDATE orders SET subtotal=?,discount=?,total=?,customer_id=? WHERE id=?",
                subtotal,
                orderDiscount,
                total,
                customerId,
                id);
    }

    public List<CartItem> loadCart(int orderId) {
        return cartLines(
                "SELECT oi.*,p.category_id,p.price,p.stock,p.low_stock_at,p.active,p.track_stock"
                    + " FROM order_items oi JOIN products p ON p.id=oi.product_id WHERE order_id=?",
                orderId);
    }

    public List<CartItem> ticketCart(int orderId) {
        int revision = latestTicketRevision(orderId);
        return revision == 0
                ? loadCart(orderId)
                : cartLines(
                        "SELECT"
                            + " oi.*,p.category_id,p.price,p.stock,p.low_stock_at,p.active,p.track_stock"
                            + " FROM ticket_revision_lines oi JOIN products p ON p.id=oi.product_id"
                            + " WHERE revision_id=?",
                        revision);
    }

    private List<CartItem> cartLines(String sql, int id) {
        List<CartItem> out = new ArrayList<>();
        try (PreparedStatement p = connection.prepareStatement(sql)) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Product product =
                            new Product(
                                    r.getInt("product_id"),
                                    r.getInt("category_id"),
                                    r.getString("product_name"),
                                    r.getDouble("price"),
                                    r.getInt("stock"),
                                    r.getInt("low_stock_at"),
                                    r.getBoolean("active"),
                                    r.getBoolean("track_stock"));
                    List<AddOn> selected = new ArrayList<>();
                    String optionText = r.getString("options");
                    if (optionText != null && !optionText.isBlank())
                        for (String name : optionText.split(", "))
                            selected.add(new AddOn(0, "", name, 0, false));
                    out.add(
                            new CartItem(
                                    product,
                                    r.getInt("quantity"),
                                    selected,
                                    r.getDouble("unit_price"),
                                    r.getDouble("discount")));
                }
            }
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    private int latestTicketRevision(int orderId) {
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT COALESCE(MAX(id),0) FROM ticket_revisions WHERE order_id=?")) {
            p.setInt(1, orderId);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getInt(1) : 0;
            }
        } catch (Exception ex) {
            throw failure(ex);
        }
    }

    /** A fast sale that was put on hold: an open order without a table. */
    public record HeldSale(int id, String heldAt, int items, double total, String customer) {}

    public List<HeldSale> heldSales() {
        List<HeldSale> out = new ArrayList<>();
        try (Statement s = connection.createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT o.id,o.created_at,(SELECT COALESCE(SUM(quantity),0) FROM"
                                    + " order_items WHERE"
                                    + " order_id=o.id),o.total,COALESCE(c.name,'') FROM orders o"
                                    + " LEFT JOIN customers c ON c.id=o.customer_id WHERE"
                                    + " o.status='OPEN' AND o.table_id IS NULL ORDER BY o.id")) {
            while (r.next())
                out.add(
                        new HeldSale(
                                r.getInt(1),
                                r.getString(2),
                                r.getInt(3),
                                r.getDouble(4),
                                r.getString(5)));
            return out;
        } catch (SQLException e) {
            throw failure(e);
        }
    }

    /** Remembers what was in the order when SEND was pressed. */
    public void markSent(int orderId) {
        StringBuilder sent = new StringBuilder();
        lineQuantities(orderId)
                .forEach(
                        (line, quantity) ->
                                sent.append(quantity).append('\t').append(line).append('\n'));
        execute("UPDATE orders SET sent_items=? WHERE id=?", sent.toString(), orderId);
    }

    /** Open tables with nothing added since their last SEND. */
    public Set<Integer> sentTableIds() {
        Set<Integer> tables = new HashSet<>();
        try (Statement s = connection.createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT table_id,id,sent_items FROM orders WHERE status='OPEN' AND"
                                    + " table_id IS NOT NULL AND sent_items IS NOT NULL")) {
            while (r.next()) {
                Map<String, Integer> sent = new HashMap<>();
                for (String row : r.getString(3).split("\n")) {
                    String[] part = row.split("\t", 2);
                    if (part.length == 2) sent.put(part[1], Integer.parseInt(part[0]));
                }
                if (lineQuantities(r.getInt(2)).entrySet().stream()
                        .allMatch(e -> e.getValue() <= sent.getOrDefault(e.getKey(), 0)))
                    tables.add(r.getInt(1));
            }
            return tables;
        } catch (SQLException e) {
            throw failure(e);
        }
    }

    private Map<String, Integer> lineQuantities(int orderId) {
        Map<String, Integer> lines = new HashMap<>();
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT product_id,COALESCE(options,''),quantity FROM order_items WHERE"
                            + " order_id=?")) {
            p.setInt(1, orderId);
            try (ResultSet r = p.executeQuery()) {
                while (r.next())
                    lines.merge(
                            r.getInt(1) + "|" + r.getString(2).replaceAll("[\t\n]", " "),
                            r.getInt(3),
                            Integer::sum);
            }
            return lines;
        } catch (SQLException e) {
            throw failure(e);
        }
    }

    public OrderState loadOrderState(int orderId) {
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT o.discount,c.id,c.name,c.phone FROM orders o LEFT JOIN customers c"
                            + " ON c.id=o.customer_id WHERE o.id=?")) {
            p.setInt(1, orderId);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) return new OrderState(0, null);
                Customer c =
                        r.getObject(2) == null
                                ? null
                                : new Customer(r.getInt(2), r.getString(3), r.getString(4));
                return new OrderState(r.getDouble(1), c);
            }
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public void cancelOpenOrder(int orderId, int tableId) {
        try {
            connection.setAutoCommit(false);
            execute("DELETE FROM order_items WHERE order_id=?", orderId);
            execute("DELETE FROM orders WHERE id=? AND status='OPEN'", orderId);
            execute("UPDATE dining_tables SET occupied=0,open_order_id=NULL WHERE id=?", tableId);
            connection.commit();
        } catch (Exception e) {
            rollback();
            throw failure(e);
        } finally {
            autoCommit();
        }
    }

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

    /** Monetary payment values are stored in the same USD base units as order totals. */
    public int completeSale(
            User user,
            DiningTable table,
            List<CartItem> cart,
            Integer orderId,
            double received,
            double orderDiscount,
            Integer customerId,
            String method) {
        validateStock(cart);
        if (!"CASH".equals(method) && !"CARD".equals(method))
            throw new IllegalArgumentException("Choose Cash or Card.");
        if (cart.isEmpty()) throw new IllegalArgumentException("The order is empty.");
        if (!Double.isFinite(received) || received < 0)
            throw new IllegalArgumentException("Enter a valid received amount.");
        if (orderId != null
                && scalar("SELECT COUNT(*) FROM orders WHERE status='OPEN' AND id=" + orderId) != 1)
            throw new IllegalStateException("This order is already completed.");
        double subtotal = subtotal(cart),
                discount =
                        Math.min(
                                Math.max(0, orderDiscount),
                                Math.max(0, subtotal - itemDiscounts(cart))),
                total = Math.max(0, subtotal - itemDiscounts(cart) - discount);
        if ("CARD".equals(method)) received = total;
        if (received + 0.0001 < total)
            throw new IllegalArgumentException("Amount received is less than the total.");
        try {
            connection.setAutoCommit(false);
            int id = orderId == null ? insertOrder(user, table) : orderId;
            if (orderId != null) execute("DELETE FROM order_items WHERE order_id=?", id);
            insertLines(id, cart);
            execute(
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
                    now(),
                    registers().activeId(),
                    id);
            for (CartItem i : cart)
                if (i.product().trackStock()) {
                    execute(
                            "UPDATE products SET stock=stock-? WHERE id=?",
                            i.quantity(),
                            i.product().id());
                    execute(
                            "INSERT INTO"
                                + " inventory_movements(product_id,change_amount,reason,created_at)"
                                + " VALUES(?,?,?,?)",
                            i.product().id(),
                            -i.quantity(),
                            "Sale #" + id,
                            now());
                }
            if (table != null)
                execute(
                        "UPDATE dining_tables SET occupied=0,open_order_id=NULL WHERE id=?",
                        table.id());
            connection.commit();
            return id;
        } catch (Exception e) {
            rollback();
            throw failure(e);
        } finally {
            autoCommit();
        }
    }

    public record SalePayment(
            String method,
            String currency,
            java.math.BigDecimal amount,
            java.math.BigDecimal baseAmount,
            java.math.BigDecimal exchangeRate) {}

    public List<SalePayment> salePayments(int orderId) {
        List<SalePayment> payments = new ArrayList<>();
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT method,currency,amount,base_amount,exchange_rate FROM sale_payments"
                            + " WHERE order_id=? ORDER BY id")) {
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
            throw failure(e);
        }
    }

    public int completeSale(
            User user,
            DiningTable table,
            List<CartItem> cart,
            Integer orderId,
            List<SalePayment> payments,
            double orderDiscount,
            Integer customerId) {
        validateStock(cart);
        if (cart.isEmpty() || payments.isEmpty())
            throw new IllegalArgumentException("Add a payment to complete the sale.");
        if (orderId != null
                && scalar("SELECT COUNT(*) FROM orders WHERE status='OPEN' AND id=" + orderId) != 1)
            throw new IllegalStateException("This order is already completed.");
        double subtotal = subtotal(cart),
                discount =
                        Math.min(
                                Math.max(0, orderDiscount),
                                Math.max(0, subtotal - itemDiscounts(cart))),
                total = Math.max(0, subtotal - itemDiscounts(cart) - discount);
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
        if (paid.compareTo(due) < 0)
            throw new IllegalArgumentException("Payments do not cover the total.");
        if (paid.compareTo(due) > 0 && cash.signum() == 0)
            throw new IllegalArgumentException("Card payments cannot create cash change.");
        try {
            connection.setAutoCommit(false);
            int id = orderId == null ? insertOrder(user, table) : orderId;
            if (orderId != null) execute("DELETE FROM order_items WHERE order_id=?", id);
            insertLines(id, cart);
            String method =
                    payments.stream().allMatch(p -> p.method().equals(payments.get(0).method()))
                            ? payments.get(0).method()
                            : "MIXED";
            execute(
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
                    now(),
                    registers().activeId(),
                    id);
            try (PreparedStatement p =
                    connection.prepareStatement(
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
            for (CartItem i : cart)
                if (i.product().trackStock()) {
                    execute(
                            "UPDATE products SET stock=stock-? WHERE id=?",
                            i.quantity(),
                            i.product().id());
                    execute(
                            "INSERT INTO"
                                + " inventory_movements(product_id,change_amount,reason,created_at)"
                                + " VALUES(?,?,?,?)",
                            i.product().id(),
                            -i.quantity(),
                            "Sale #" + id,
                            now());
                }
            if (table != null)
                execute(
                        "UPDATE dining_tables SET occupied=0,open_order_id=NULL WHERE id=?",
                        table.id());
            connection.commit();
            return id;
        } catch (Exception e) {
            rollback();
            throw failure(e);
        } finally {
            autoCommit();
        }
    }

    private double subtotal(List<CartItem> c) {
        return c.stream().mapToDouble(CartItem::subtotal).sum();
    }

    private double itemDiscounts(List<CartItem> c) {
        return c.stream().mapToDouble(CartItem::discount).sum();
    }

    public List<SaleSummary> sales(String search) {
        List<SaleSummary> out = new ArrayList<>();
        String q = "%" + search.toLowerCase() + "%";
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT o.id,o.completed_at,u.name cashier,COALESCE(t.name,'Fast Sale')"
                            + " table_name,COALESCE(c.name,'')"
                            + " customer,o.total,o.status,COALESCE(t.floor,'') floor FROM orders o"
                            + " JOIN users u ON u.id=o.user_id LEFT JOIN dining_tables t ON"
                            + " t.id=o.table_id LEFT JOIN customers c ON c.id=o.customer_id WHERE"
                            + " o.status<>'OPEN' AND (CAST(o.id AS TEXT) LIKE ? OR"
                            + " lower(COALESCE(t.name,'')) LIKE ? OR lower(COALESCE(c.name,''))"
                            + " LIKE ?) ORDER BY o.id DESC")) {
            p.setString(1, q);
            p.setString(2, q);
            p.setString(3, q);
            try (ResultSet r = p.executeQuery()) {
                while (r.next())
                    out.add(
                            new SaleSummary(
                                    r.getInt(1),
                                    LocalDateTime.parse(r.getString(2), TIME),
                                    r.getString(3),
                                    r.getString(4),
                                    r.getString(5),
                                    r.getDouble(6),
                                    r.getString(7),
                                    r.getString(8)));
            }
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    /** Read-only receipt values, including older sales without individual payment rows. */
    public record ReceiptTotals(
            double subtotal,
            double discount,
            String method,
            Double received,
            Double paymentAmount,
            Double change) {}

    public ReceiptTotals receiptTotals(int orderId) {
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT"
                            + " subtotal,discount,payment_method,amount_received,payment_amount,change_amount"
                            + " FROM orders WHERE id=?")) {
            p.setInt(1, orderId);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next())
                    throw new IllegalArgumentException("This order is no longer available.");
                double subtotal = r.getDouble(1), discount = r.getDouble(2);
                try (PreparedStatement revision =
                        connection.prepareStatement(
                                "SELECT corrected_subtotal,corrected_discount FROM ticket_revisions"
                                    + " WHERE order_id=? ORDER BY id DESC LIMIT 1")) {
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
            throw failure(e);
        }
    }

    private Double nullableAmount(ResultSet r, int column) throws SQLException {
        double value = r.getDouble(column);
        return r.wasNull() ? null : value;
    }

    public List<SaleLine> saleLines(int orderId) {
        List<SaleLine> out = new ArrayList<>();
        int revision = latestTicketRevision(orderId);
        String sql =
                revision == 0
                        ? "SELECT product_name,quantity,unit_price,options,discount FROM"
                              + " order_items WHERE order_id=?"
                        : "SELECT product_name,quantity,unit_price,options,discount FROM"
                              + " ticket_revision_lines WHERE revision_id=?";
        try (PreparedStatement p = connection.prepareStatement(sql)) {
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
            throw failure(e);
        }
    }

    /** Correct paid ticket contents without changing its total, payments, or original register. */
    public void correctPaidTicket(
            int orderId, User editor, List<CartItem> corrected, double orderDiscount) {
        if (corrected.isEmpty())
            throw new IllegalArgumentException("A ticket needs at least one product.");
        if (editor == null) throw new IllegalStateException("Sign in before editing a ticket.");
        try {
            connection.setAutoCommit(false);
            double originalTotal;
            try (PreparedStatement p =
                    connection.prepareStatement("SELECT total,status FROM orders WHERE id=?")) {
                p.setInt(1, orderId);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next() || !"COMPLETED".equals(r.getString("status")))
                        throw new IllegalStateException("Only paid tickets can be edited.");
                    originalTotal = r.getDouble("total");
                }
            }
            double subtotal = subtotal(corrected), itemDiscounts = itemDiscounts(corrected);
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
                    connection.prepareStatement(
                            "INSERT INTO"
                                + " ticket_revisions(order_id,user_id,changed_at,corrected_subtotal,corrected_discount)"
                                + " VALUES(?,?,?,?,?)",
                            Statement.RETURN_GENERATED_KEYS)) {
                p.setInt(1, orderId);
                p.setInt(2, editor.id());
                p.setString(3, now());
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
                    connection.prepareStatement(
                            "INSERT INTO"
                                + " ticket_revision_lines(revision_id,product_id,product_name,quantity,unit_price,options,discount)"
                                + " VALUES(?,?,?,?,?,?,?)")) {
                for (CartItem item : corrected) {
                    p.setInt(1, revisionId);
                    p.setInt(2, item.product().id());
                    p.setString(3, item.product().name());
                    p.setInt(4, item.quantity());
                    p.setDouble(5, item.unitPrice());
                    p.setString(6, item.optionText());
                    p.setDouble(7, item.discount());
                    p.addBatch();
                }
                p.executeBatch();
            }
            Map<Integer, Integer> changes = new HashMap<>();
            int previousRevision = 0;
            try (PreparedStatement p =
                    connection.prepareStatement(
                            "SELECT id FROM ticket_revisions WHERE order_id=? AND id<? ORDER BY id"
                                + " DESC LIMIT 1")) {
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
            try (PreparedStatement p = connection.prepareStatement(previousSql)) {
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
                            connection.prepareStatement(
                                    "UPDATE products SET stock=stock+? WHERE id=? AND (?>=0 OR"
                                        + " stock+?>=0)")) {
                        p.setInt(1, entry.getValue());
                        p.setInt(2, entry.getKey());
                        p.setInt(3, canOversell(entry.getKey()) ? 0 : entry.getValue());
                        p.setInt(4, entry.getValue());
                        if (p.executeUpdate() != 1)
                            throw new IllegalStateException(
                                    "Not enough stock to correct this ticket.");
                    }
                    execute(
                            "INSERT INTO"
                                + " inventory_movements(product_id,change_amount,reason,created_at)"
                                + " VALUES(?,?,?,?)",
                            entry.getKey(),
                            entry.getValue(),
                            "Ticket #" + orderId + " correction",
                            now());
                }
            connection.commit();
        } catch (Exception ex) {
            rollback();
            throw failure(ex);
        } finally {
            autoCommit();
        }
    }

    public void refund(int orderId, String reason) {
        refund(orderId, reason, null);
    }

    public void refund(int orderId, String reason, User user) {
        try {
            connection.setAutoCommit(false);
            double amount;
            try (PreparedStatement p =
                    connection.prepareStatement("SELECT total,status FROM orders WHERE id=?")) {
                p.setInt(1, orderId);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next() || !r.getString("status").equals("COMPLETED"))
                        throw new IllegalStateException("Only completed sales can be refunded.");
                    amount = r.getDouble("total");
                }
            }
            execute(
                    "INSERT INTO refunds(order_id,amount,created_at,reason,register_id,user_id)"
                        + " VALUES(?,?,?,?,?,?)",
                    orderId,
                    amount,
                    now(),
                    reason,
                    registers().activeId(),
                    user == null ? null : user.id());
            execute("UPDATE orders SET status='REFUNDED' WHERE id=?", orderId);
            connection.commit();
        } catch (Exception e) {
            rollback();
            throw failure(e);
        } finally {
            autoCommit();
        }
    }

    public RegisterStore registers() {
        return new RegisterStore(this);
    }

    public void voidSale(int orderId) {
        execute("UPDATE orders SET status='VOIDED' WHERE id=? AND status='COMPLETED'", orderId);
    }

    public void adjustStock(int productId, int change, String reason) {
        try {
            connection.setAutoCommit(false);
            execute("UPDATE products SET stock=MAX(0,stock+?) WHERE id=?", change, productId);
            execute(
                    "INSERT INTO inventory_movements(product_id,change_amount,reason,created_at)"
                        + " VALUES(?,?,?,?)",
                    productId,
                    change,
                    reason,
                    now());
            connection.commit();
        } catch (Exception e) {
            rollback();
            throw failure(e);
        } finally {
            autoCommit();
        }
    }

    public List<StockMovement> movements() {
        List<StockMovement> out = new ArrayList<>();
        try (Statement s = connection.createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT m.created_at,p.name,m.change_amount,m.reason FROM"
                                    + " inventory_movements m JOIN products p ON p.id=m.product_id"
                                    + " ORDER BY m.id DESC LIMIT 100")) {
            while (r.next())
                out.add(
                        new StockMovement(
                                LocalDateTime.parse(r.getString(1), TIME),
                                r.getString(2),
                                r.getInt(3),
                                r.getString(4)));
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public List<ProductSales> productSales() {
        List<ProductSales> out = new ArrayList<>();
        try (Statement s = connection.createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT"
                                    + " oi.product_name,SUM(oi.quantity),SUM(oi.quantity*oi.unit_price-oi.discount)"
                                    + " FROM order_items oi JOIN orders o ON o.id=oi.order_id WHERE"
                                    + " o.status='COMPLETED' GROUP BY oi.product_name ORDER BY 3"
                                    + " DESC")) {
            while (r.next()) out.add(new ProductSales(r.getString(1), r.getInt(2), r.getDouble(3)));
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public List<Customer> customers(String search) {
        List<Customer> out = new ArrayList<>();
        try (PreparedStatement p =
                connection.prepareStatement(
                        "SELECT id,name,phone FROM customers WHERE active=1 AND (lower(name) LIKE ?"
                            + " OR phone LIKE ?) ORDER BY name")) {
            String q = "%" + (search == null ? "" : search.toLowerCase()) + "%";
            p.setString(1, q);
            p.setString(2, q);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) out.add(new Customer(r.getInt(1), r.getString(2), r.getString(3)));
            }
            return out;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public Customer addCustomer(String name, String phone) {
        if (name == null || name.isBlank())
            throw new IllegalArgumentException("Customer name is required.");
        try (PreparedStatement p =
                connection.prepareStatement(
                        "INSERT INTO customers(name,phone) VALUES(?,?)",
                        Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1, name.trim());
            p.setString(2, phone == null ? "" : phone.trim());
            p.executeUpdate();
            try (ResultSet r = p.getGeneratedKeys()) {
                if (r.next())
                    return new Customer(
                            r.getInt(1), name.trim(), phone == null ? "" : phone.trim());
            }
            throw new SQLException("No customer id");
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public double completedSalesToday() {
        return scalar(
                "SELECT COALESCE(SUM(total),0) FROM orders WHERE status='COMPLETED' AND"
                    + " date(completed_at)=date('now','localtime')");
    }

    public double refundsToday() {
        return scalar(
                "SELECT COALESCE(SUM(amount),0) FROM refunds WHERE"
                    + " date(created_at)=date('now','localtime')");
    }

    private double scalar(String sql) {
        try (Statement s = connection.createStatement();
                ResultSet r = s.executeQuery(sql)) {
            return r.next() ? r.getDouble(1) : 0;
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public boolean closeCash(User user, double opening) {
        String date = LocalDate.now().toString();
        double sales = completedSalesToday(), refunds = refundsToday();
        try {
            execute(
                    "INSERT INTO"
                        + " cash_closes(close_date,closed_at,user_id,opening_cash,sales,refunds,expected_cash,stock_cash_in,stock_cash_out)"
                        + " VALUES(?,?,?,?,?,?,?,?,?)",
                    date,
                    now(),
                    user.id(),
                    opening,
                    sales,
                    refunds,
                    opening
                            + sales
                            - refunds
                            + stockPaymentsToday("IN", true)
                            - stockPaymentsToday("OUT", true),
                    stockPaymentsToday("IN", true),
                    stockPaymentsToday("OUT", true));
            return true;
        } catch (RuntimeException e) {
            if (e.getCause() instanceof SQLException sql && sql.getMessage().contains("UNIQUE"))
                return false;
            throw e;
        }
    }

    public String setting(String key) {
        try (PreparedStatement p =
                connection.prepareStatement("SELECT value FROM settings WHERE key=?")) {
            p.setString(1, key);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getString(1) : "";
            }
        } catch (Exception e) {
            throw failure(e);
        }
    }

    public void validateStock(List<CartItem> cart) {
        Map<Integer, Integer> quantities = new HashMap<>();
        for (CartItem item : cart)
            quantities.merge(item.product().id(), item.quantity(), Integer::sum);
        for (var entry : quantities.entrySet()) {
            ProductDetails product = productDetails(entry.getKey());
            if (product == null || !product.active())
                throw new IllegalArgumentException("Product is no longer available.");
            if (product.trackStock()
                    && entry.getValue() > product.stock()
                    && !canOversell(entry.getKey()))
                throw new IllegalArgumentException(
                        product.name()
                                + ": only "
                                + product.stock()
                                + " in stock; requested "
                                + entry.getValue()
                                + ". Reduce the quantity.");
        }
    }

    /**
     * Allow always sells past zero, Block never does, Default follows the "Oversell all" switch.
     */
    public boolean canOversell(int productId) {
        try (PreparedStatement p =
                connection.prepareStatement("SELECT oversell FROM products WHERE id=?")) {
            p.setInt(1, productId);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) return false;
                return switch (r.getString(1)) {
                    case "ALLOW" -> true;
                    case "BLOCK" -> false;
                    default -> "true".equals(setting("oversell_all"));
                };
            }
        } catch (SQLException e) {
            throw failure(e);
        }
    }

    public void saveSetting(String key, String value) {
        if (key.equals("opening_cash")) {
            double amount = Double.parseDouble(value);
            if (!Double.isFinite(amount) || amount < 0)
                throw new IllegalArgumentException("Opening cash must be zero or positive.");
        }
        execute(
                "INSERT INTO settings(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET"
                    + " value=excluded.value",
                key,
                value);
    }

    private void execute(String sql, Object... values) {
        try (PreparedStatement p = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) p.setObject(i + 1, values[i]);
            p.executeUpdate();
        } catch (Exception e) {
            throw failure(e);
        }
    }

    private String now() {
        return LocalDateTime.now().withNano(0).format(TIME);
    }

    private RuntimeException failure(Exception e) {
        return e instanceof RuntimeException r
                ? r
                : new IllegalStateException("Database operation failed: " + e.getMessage(), e);
    }

    private void rollback() {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private void autoCommit() {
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
}
