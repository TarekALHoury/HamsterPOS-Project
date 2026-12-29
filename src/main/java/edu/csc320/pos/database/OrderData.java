package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import java.sql.*;
import java.util.*;

/** Unpaid orders: table orders, held fast sales and their lines. */
public final class OrderData {
    private final Database db;

    public OrderData(Database db) {
        this.db = db;
    }

    public int saveOpenOrder(
            User user,
            DiningTable table,
            List<CartItem> cart,
            Integer orderId,
            double orderDiscount,
            Integer customerId) {
        db.productData().validateStock(cart);
        if (cart.isEmpty()) throw new IllegalStateException("The order is empty.");
        try {
            db.connection().setAutoCommit(false);
            int id = orderId == null ? insertOrder(user, table) : orderId;
            db.execute("DELETE FROM order_items WHERE order_id=?", id);
            insertLines(id, cart);
            double subtotal = subtotal(cart),
                    discount =
                            Math.min(
                                    Math.max(0, orderDiscount),
                                    Math.max(0, subtotal - itemDiscounts(cart)));
            updateOrderTotals(id, subtotal, discount, customerId);
            if (table != null)
                db.execute(
                        "UPDATE dining_tables SET occupied=1,open_order_id=? WHERE id=?",
                        id,
                        table.id());
            db.connection().commit();
            return id;
        } catch (Exception e) {
            db.rollback();
            throw db.failure(e);
        } finally {
            db.autoCommit();
        }
    }

    public int insertOrder(User user, DiningTable table) throws SQLException {
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "INSERT INTO orders(user_id,table_id,created_at) VALUES(?,?,?)",
                                Statement.RETURN_GENERATED_KEYS)) {
            p.setInt(1, user.id());
            if (table == null) p.setNull(2, Types.INTEGER);
            else p.setInt(2, table.id());
            p.setString(3, db.now());
            p.executeUpdate();
            try (ResultSet r = p.getGeneratedKeys()) {
                if (r.next()) return r.getInt(1);
            }
            throw new SQLException("No order id");
        }
    }

    public void insertLines(int id, List<CartItem> cart) throws SQLException {
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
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
                db.scalar("SELECT COALESCE(SUM(discount),0) FROM order_items WHERE order_id=" + id);
        double total = Math.max(0, subtotal - itemDiscounts - orderDiscount);
        db.execute(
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

    public List<CartItem> cartLines(String sql, int id) {
        List<CartItem> out = new ArrayList<>();
        try (PreparedStatement p = db.connection().prepareStatement(sql)) {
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
            throw db.failure(e);
        }
    }

    /** A fast sale that was put on hold: an open order without a table. */
    public record HeldSale(int id, String heldAt, int items, double total, String customer) {}

    public List<HeldSale> heldSales() {
        List<HeldSale> out = new ArrayList<>();
        try (Statement s = db.connection().createStatement();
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
            throw db.failure(e);
        }
    }

    /** Remembers what was in the order when SEND was pressed. */
    public void markSent(int orderId) {
        StringBuilder sent = new StringBuilder();
        lineQuantities(orderId)
                .forEach(
                        (line, quantity) ->
                                sent.append(quantity).append('\t').append(line).append('\n'));
        db.execute("UPDATE orders SET sent_items=? WHERE id=?", sent.toString(), orderId);
    }

    /** Open tables with nothing added since their last SEND. */
    public Set<Integer> sentTableIds() {
        Set<Integer> tables = new HashSet<>();
        try (Statement s = db.connection().createStatement();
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
            throw db.failure(e);
        }
    }

    private Map<String, Integer> lineQuantities(int orderId) {
        Map<String, Integer> lines = new HashMap<>();
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT product_id,COALESCE(options,''),quantity FROM order_items"
                                        + " WHERE order_id=?")) {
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
            throw db.failure(e);
        }
    }

    public OrderState loadOrderState(int orderId) {
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT o.discount,c.id,c.name,c.phone FROM orders o LEFT JOIN"
                                        + " customers c ON c.id=o.customer_id WHERE o.id=?")) {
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
            throw db.failure(e);
        }
    }

    public void cancelOpenOrder(int orderId, int tableId) {
        try {
            db.connection().setAutoCommit(false);
            db.execute("DELETE FROM order_items WHERE order_id=?", orderId);
            db.execute("DELETE FROM orders WHERE id=? AND status='OPEN'", orderId);
            db.execute(
                    "UPDATE dining_tables SET occupied=0,open_order_id=NULL WHERE id=?", tableId);
            db.connection().commit();
        } catch (Exception e) {
            db.rollback();
            throw db.failure(e);
        } finally {
            db.autoCommit();
        }
    }

    public double subtotal(List<CartItem> c) {
        return c.stream().mapToDouble(CartItem::subtotal).sum();
    }

    public double itemDiscounts(List<CartItem> c) {
        return c.stream().mapToDouble(CartItem::discount).sum();
    }
}
