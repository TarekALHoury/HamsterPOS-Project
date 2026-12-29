package edu.csc320.pos.stock;

import static edu.csc320.pos.common.Models.*;

import edu.csc320.pos.database.CheckoutData;
import edu.csc320.pos.database.Database;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;

/** Inventory persistence is separate from restaurant orders and sales payments. */
public final class InventoryStore {
    public static final String PURCHASE = "Purchase Supplier",
            RETURN = "Return Supplier",
            TRANSFER = "Transfer";

    /** A supplier or location (id and name). */
    public record Named(int id, String name) {
        /** Shows the name. */
        public String toString() {
            return name;
        }
    }

    /** A stock document being prepared: purchase, return or transfer. */
    public static final class Ticket {
        public int id, location = 1;
        public Integer supplier, destination;
        public LocalDate date = LocalDate.now();
        public String reason = PURCHASE, document = "", status = "HELD", cashier = "";
        public final List<CartItem> lines = new ArrayList<>();
        public double discount;
        public boolean affectsRegister;

        /** Value before discounts. */
        public double subtotal() {
            return lines.stream().mapToDouble(CartItem::subtotal).sum();
        }

        /** Sum of line discounts. */
        public double itemDiscounts() {
            return lines.stream().mapToDouble(CartItem::discount).sum();
        }

        /** Value to pay. */
        public double total() {
            return Math.max(0, subtotal() - itemDiscounts() - discount);
        }

        /** Number of units. */
        public int quantity() {
            return lines.stream().mapToInt(CartItem::quantity).sum();
        }

        /** Short description for lists. */
        public String toString() {
            return "#" + id + " · " + date + " · " + reason + " · " + document;
        }
    }

    private final Database db;
    private final Connection c;

    /** Works on the shared database connection. */
    public InventoryStore(Database db) {
        this.db = db;
        c = db.connection();
    }

    /** Runs an SQL change with ? values. */
    private void sql(String text, Object... args) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(text)) {
            for (int i = 0; i < args.length; i++) p.setObject(i + 1, args[i]);
            p.executeUpdate();
        }
    }

    /** Creates the inventory tables, locations and suppliers. */
    public void initialize() throws SQLException {
        sql(
                "CREATE TABLE IF NOT EXISTS stock_locations(id INTEGER PRIMARY KEY,name TEXT NOT"
                        + " NULL UNIQUE)");
        sql(
                "CREATE TABLE IF NOT EXISTS suppliers(id INTEGER PRIMARY KEY,name TEXT NOT NULL"
                        + " UNIQUE)");
        sql("INSERT OR IGNORE INTO stock_locations(id,name) VALUES(1,'Main Stock')");
        sql("INSERT OR IGNORE INTO suppliers(id,name) VALUES(1,'Default Supplier')");
        sql(
                "CREATE TABLE IF NOT EXISTS location_stock(product_id INTEGER REFERENCES"
                    + " products(id),location_id INTEGER REFERENCES stock_locations(id),quantity"
                    + " INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(product_id,location_id))");
        sql(
                "CREATE TABLE IF NOT EXISTS inventory_tickets(id INTEGER PRIMARY KEY,date TEXT NOT"
                    + " NULL,reason TEXT NOT NULL,location_id INTEGER REFERENCES"
                    + " stock_locations(id),destination_id INTEGER REFERENCES"
                    + " stock_locations(id),supplier_id INTEGER REFERENCES suppliers(id),document"
                    + " TEXT,discount REAL NOT NULL,total REAL NOT NULL,status TEXT NOT"
                    + " NULL,user_id INTEGER REFERENCES users(id))");
        sql(
                "CREATE TABLE IF NOT EXISTS inventory_ticket_lines(ticket_id INTEGER REFERENCES"
                    + " inventory_tickets(id) ON DELETE CASCADE,product_id INTEGER REFERENCES"
                    + " products(id),name TEXT,quantity INTEGER,unit_price REAL,discount REAL)");
        sql(
                "CREATE TABLE IF NOT EXISTS inventory_payments(ticket_id INTEGER REFERENCES"
                        + " inventory_tickets(id),method TEXT,currency TEXT,amount TEXT,base_amount"
                        + " TEXT,exchange_rate TEXT)");
        sql(
                "CREATE TABLE IF NOT EXISTS inventory_settlements(ticket_id INTEGER PRIMARY KEY"
                    + " REFERENCES inventory_tickets(id),direction TEXT NOT NULL,settled_at TEXT"
                    + " NOT NULL,user_id INTEGER REFERENCES users(id),register_id TEXT,net_cash"
                    + " REAL NOT NULL,total REAL NOT NULL)");
        for (String column : List.of("stock_cash_in", "stock_cash_out")) {
            boolean found = false;
            try (Statement s = c.createStatement();
                    ResultSet r = s.executeQuery("PRAGMA table_info(cash_closes)")) {
                while (r.next()) if (column.equals(r.getString("name"))) found = true;
            }
            if (!found)
                sql("ALTER TABLE cash_closes ADD COLUMN " + column + " REAL NOT NULL DEFAULT 0");
        }
        reconcile();
    }

    /** Makes the per-location quantities add up to each product's total stock. */
    private void reconcile() throws SQLException {
        for (Product p : db.productData().products(false)) {
            Map<Integer, Integer> quantities = new LinkedHashMap<>();
            int sum = 0;
            try (PreparedStatement s =
                    c.prepareStatement(
                            "SELECT location_id,quantity FROM location_stock WHERE product_id=?"
                                    + " ORDER BY location_id")) {
                s.setInt(1, p.id());
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        quantities.put(r.getInt(1), r.getInt(2));
                        sum += r.getInt(2);
                    }
                }
            }
            int delta = p.stock() - sum;
            if (delta >= 0) change(p.id(), 1, delta);
            else {
                int remaining = -delta;
                for (var entry : quantities.entrySet()) {
                    int take = Math.min(remaining, Math.max(0, entry.getValue()));
                    change(p.id(), entry.getKey(), -take);
                    remaining -= take;
                    if (remaining == 0) break;
                }
                if (remaining > 0) change(p.id(), 1, -remaining);
            }
        }
    }

    /** All locations (true) or suppliers (false). */
    public List<Named> names(boolean locations) {
        List<Named> out = new ArrayList<>();
        try (Statement s = c.createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT id,name FROM "
                                        + (locations ? "stock_locations" : "suppliers")
                                        + " ORDER BY id")) {
            while (r.next()) out.add(new Named(r.getInt(1), r.getString(2)));
            return out;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Adds or renames a location or supplier. */
    public void saveName(boolean locations, Integer id, String name) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Name is required.");
        try {
            String table = locations ? "stock_locations" : "suppliers";
            if (id == null) sql("INSERT INTO " + table + "(name) VALUES(?)", name.trim());
            else sql("UPDATE " + table + " SET name=? WHERE id=?", name.trim(), id);
        } catch (SQLException e) {
            throw new IllegalArgumentException("This name is already in use.", e);
        }
    }

    /** Stock of each product at one location. */
    public Map<Integer, Integer> quantities(int location) {
        try {
            reconcile();
            Map<Integer, Integer> out = new HashMap<>();
            try (PreparedStatement p =
                    c.prepareStatement(
                            "SELECT product_id,quantity FROM location_stock WHERE location_id=?")) {
                p.setInt(1, location);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) out.put(r.getInt(1), r.getInt(2));
                }
            }
            return out;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Adds or removes stock at a location. */
    private void change(int product, int location, int delta) throws SQLException {
        sql(
                "INSERT INTO location_stock(product_id,location_id,quantity) VALUES(?,?,?) ON"
                        + " CONFLICT(product_id,location_id) DO UPDATE SET"
                        + " quantity=quantity+excluded.quantity",
                product,
                location,
                delta);
    }

    /** Checks a ticket before it is saved. */
    public void validate(Ticket t) {
        if (t.lines.isEmpty())
            throw new IllegalArgumentException("Add products to the ticket first.");
        if (t.date == null || !List.of(PURCHASE, RETURN, TRANSFER).contains(t.reason))
            throw new IllegalArgumentException("Choose a date and reason.");
        if (names(true).stream().noneMatch(n -> n.id() == t.location))
            throw new IllegalArgumentException("Choose a stock location.");
        if (TRANSFER.equals(t.reason)) {
            if (t.destination == null
                    || t.destination == t.location
                    || names(true).stream().noneMatch(n -> n.id() == t.destination))
                throw new IllegalArgumentException("Choose a different destination location.");
            if (t.discount != 0 || t.itemDiscounts() != 0)
                throw new IllegalArgumentException("Transfers cannot have financial discounts.");
        } else if (t.supplier == null || names(false).stream().noneMatch(n -> n.id() == t.supplier))
            throw new IllegalArgumentException("Choose a supplier.");
        if (!Double.isFinite(t.discount)
                || t.discount < 0
                || t.discount > t.subtotal() - t.itemDiscounts())
            throw new IllegalArgumentException("Invalid ticket discount.");
        Set<Integer> ids = new HashSet<>();
        for (CartItem line : t.lines)
            if (!ids.add(line.product().id())
                    || line.quantity() <= 0
                    || !Double.isFinite(line.unitPrice())
                    || line.unitPrice() < 0)
                throw new IllegalArgumentException("Invalid product quantity or price.");
    }

    /** Saves a ticket to finish later; stock does not change. */
    public void hold(Ticket t, User user) {
        save(t, user, List.of(), false);
    }

    /** Completes a ticket: moves the stock and records the payment. */
    public void settle(Ticket t, User user, List<CheckoutData.SalePayment> payments) {
        save(t, user, payments, true);
    }

    /** Shared by hold and settle, all in one transaction. */
    private void save(
            Ticket t, User user, List<CheckoutData.SalePayment> payments, boolean complete) {
        validate(t);
        int originalId = t.id;
        if (TRANSFER.equals(t.reason) && !payments.isEmpty())
            throw new IllegalArgumentException("Transfers cannot have payments.");
        try {
            c.setAutoCommit(false);
            reconcile();
            if (t.id != 0) {
                try (PreparedStatement p =
                        c.prepareStatement("SELECT status FROM inventory_tickets WHERE id=?")) {
                    p.setInt(1, t.id);
                    try (ResultSet r = p.executeQuery()) {
                        if (!r.next() || !r.getString(1).equals("HELD"))
                            throw new IllegalArgumentException(
                                    "This ticket is no longer editable.");
                    }
                }
            }
            if (complete && !PURCHASE.equals(t.reason)) {
                Map<Integer, Integer> stock = quantities(t.location);
                for (CartItem line : t.lines)
                    if (line.quantity() > stock.getOrDefault(line.product().id(), 0))
                        throw new IllegalArgumentException(
                                "Insufficient stock: " + line.product().name());
            }
            if (complete && !TRANSFER.equals(t.reason)) validatePayments(t.total(), payments);
            if (t.id == 0) {
                sql(
                        "INSERT INTO inventory_tickets(date,reason,discount,total,status)"
                                + " VALUES(?,?,0,0,'HELD')",
                        t.date.toString(),
                        t.reason);
                try (Statement s = c.createStatement();
                        ResultSet r = s.executeQuery("SELECT last_insert_rowid()")) {
                    r.next();
                    t.id = r.getInt(1);
                }
            }
            sql(
                    "UPDATE inventory_tickets SET"
                        + " date=?,reason=?,location_id=?,destination_id=?,supplier_id=?,document=?,discount=?,total=?,status=?,user_id=?"
                        + " WHERE id=?",
                    t.date.toString(),
                    t.reason,
                    t.location,
                    TRANSFER.equals(t.reason) ? t.destination : null,
                    TRANSFER.equals(t.reason) ? null : t.supplier,
                    t.document,
                    t.discount,
                    t.total(),
                    complete ? "COMPLETED" : "HELD",
                    user.id(),
                    t.id);
            sql("DELETE FROM inventory_ticket_lines WHERE ticket_id=?", t.id);
            for (CartItem line : t.lines) {
                int product = line.product().id(), q = line.quantity();
                sql(
                        "INSERT INTO inventory_ticket_lines VALUES(?,?,?,?,?,?)",
                        t.id,
                        product,
                        line.product().name(),
                        q,
                        line.unitPrice(),
                        line.discount());
                if (complete) {
                    int delta = PURCHASE.equals(t.reason) ? q : -q;
                    change(product, t.location, delta);
                    if (TRANSFER.equals(t.reason)) change(product, t.destination, q);
                    else sql("UPDATE products SET stock=stock+? WHERE id=?", delta, product);
                    sql(
                            "INSERT INTO"
                                + " inventory_movements(product_id,change_amount,reason,created_at)"
                                + " VALUES(?,?,?,?)",
                            product,
                            TRANSFER.equals(t.reason) ? 0 : delta,
                            t.reason + " #" + t.id,
                            java.time.LocalDateTime.now().toString());
                }
            }
            if (complete)
                for (var p : payments)
                    sql(
                            "INSERT INTO inventory_payments VALUES(?,?,?,?,?,?)",
                            t.id,
                            p.method(),
                            p.currency(),
                            p.amount().toPlainString(),
                            p.baseAmount().toPlainString(),
                            p.exchangeRate().toPlainString());
            if (complete && !TRANSFER.equals(t.reason)) {
                double tendered =
                        payments.stream().mapToDouble(p -> p.baseAmount().doubleValue()).sum();
                double cash =
                        payments.stream()
                                .filter(p -> p.method().equals("CASH"))
                                .mapToDouble(p -> p.baseAmount().doubleValue())
                                .sum();
                double netCash = Math.max(0, cash - Math.max(0, tendered - t.total()));
                if (t.affectsRegister) {
                    try (PreparedStatement p =
                            c.prepareStatement("SELECT 1 FROM cash_closes WHERE close_date=?")) {
                        p.setString(1, LocalDate.now().toString());
                        try (ResultSet r = p.executeQuery()) {
                            if (r.next())
                                throw new IllegalArgumentException(
                                        "Today's register is closed. Record this payment outside"
                                                + " the register.");
                        }
                    }
                }
                sql(
                        "INSERT INTO"
                            + " inventory_settlements(ticket_id,direction,settled_at,user_id,register_id,net_cash,total,cash_register_id)"
                            + " VALUES(?,?,?,?,?,?,?,?)",
                        t.id,
                        PURCHASE.equals(t.reason) ? "OUT" : "IN",
                        java.time.LocalDateTime.now().toString(),
                        user.id(),
                        t.affectsRegister ? "MAIN" : null,
                        netCash,
                        t.total(),
                        db.registers().activeId());
            }
            c.commit();
            t.status = complete ? "COMPLETED" : "HELD";
        } catch (Exception e) {
            try {
                c.rollback();
            } catch (SQLException ignored) {
            }
            t.id = originalId;
            throw new IllegalArgumentException(e.getMessage(), e);
        } finally {
            try {
                c.setAutoCommit(true);
            } catch (SQLException ignored) {
            }
        }
    }

    /** Checks the payments cover the ticket total. */
    private void validatePayments(double total, List<CheckoutData.SalePayment> payments) {
        BigDecimal paid = BigDecimal.ZERO, cash = BigDecimal.ZERO;
        for (var p : payments) {
            if (!List.of("CASH", "CARD").contains(p.method())
                    || !List.of("USD", "LBP").contains(p.currency())
                    || p.amount().signum() <= 0
                    || p.exchangeRate().signum() <= 0)
                throw new IllegalArgumentException("Invalid payment.");
            BigDecimal base =
                    p.currency().equals("USD")
                            ? p.amount()
                            : p.amount()
                                    .divide(
                                            p.exchangeRate(),
                                            p.baseAmount().scale() == 2 ? 2 : 12,
                                            java.math.RoundingMode.HALF_UP);
            if (base.compareTo(p.baseAmount()) != 0)
                throw new IllegalArgumentException("Invalid conversion.");
            paid = paid.add(base);
            if (p.method().equals("CASH")) cash = cash.add(base);
        }
        BigDecimal due = BigDecimal.valueOf(total).setScale(2, java.math.RoundingMode.HALF_UP),
                extra = paid.subtract(due);
        if (extra.signum() < 0 || extra.compareTo(cash) > 0)
            throw new IllegalArgumentException(
                    "Payments must cover the total; only cash can produce change.");
    }

    /** Deletes a held ticket (completed ones are kept). */
    public void delete(int id) {
        try {
            sql(
                    "DELETE FROM inventory_ticket_lines WHERE ticket_id IN (SELECT id FROM"
                            + " inventory_tickets WHERE id=? AND status='HELD')",
                    id);
            sql("DELETE FROM inventory_tickets WHERE id=? AND status='HELD'", id);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Held or completed tickets. */
    public List<Ticket> tickets(boolean completed) {
        List<Ticket> out = new ArrayList<>();
        try (PreparedStatement p =
                c.prepareStatement(
                        "SELECT t.*,u.name cashier FROM inventory_tickets t LEFT JOIN users u ON"
                                + " u.id=t.user_id WHERE status=? ORDER BY t.id DESC")) {
            p.setString(1, completed ? "COMPLETED" : "HELD");
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Ticket t = new Ticket();
                    t.id = r.getInt("id");
                    t.date = LocalDate.parse(r.getString("date"));
                    t.reason = r.getString("reason");
                    t.location = r.getInt("location_id");
                    t.destination = (Integer) r.getObject("destination_id");
                    t.supplier = (Integer) r.getObject("supplier_id");
                    t.document = r.getString("document");
                    t.discount = r.getDouble("discount");
                    t.status = r.getString("status");
                    t.cashier = r.getString("cashier");
                    loadLines(t);
                    out.add(t);
                }
            }
            return out;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Reads the product lines of a ticket. */
    private void loadLines(Ticket t) throws SQLException {
        Map<Integer, Product> products = new HashMap<>();
        db.productData().products(false).forEach(p -> products.put(p.id(), p));
        try (PreparedStatement p =
                c.prepareStatement("SELECT * FROM inventory_ticket_lines WHERE ticket_id=?")) {
            p.setInt(1, t.id);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Product live = products.get(r.getInt("product_id"));
                    Product snapshot =
                            new Product(
                                    live.id(),
                                    live.categoryId(),
                                    r.getString("name"),
                                    live.price(),
                                    live.stock(),
                                    live.lowStockAt(),
                                    live.active(),
                                    live.trackStock());
                    t.lines.add(
                            new CartItem(
                                    snapshot,
                                    r.getInt("quantity"),
                                    List.of(),
                                    r.getDouble("unit_price"),
                                    r.getDouble("discount")));
                }
            }
        }
    }
}
